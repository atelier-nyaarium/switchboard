package com.atelier_nyaarium.switchboard.liveconsole

import com.atelier_nyaarium.switchboard.CodeToken
import com.atelier_nyaarium.switchboard.ConsoleEntryState
import com.atelier_nyaarium.switchboard.ConsoleVocabulary
import com.atelier_nyaarium.switchboard.GATEWAY_UNREACHABLE
import com.atelier_nyaarium.switchboard.GatewayRegistry
import com.atelier_nyaarium.switchboard.ViewScope
import com.atelier_nyaarium.switchboard.addressOf
import com.atelier_nyaarium.switchboard.proto.ConsoleDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleEntityDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleIssue
import com.atelier_nyaarium.switchboard.proto.ConsoleMemberDescription
import com.atelier_nyaarium.switchboard.proto.Protocol
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Session scope ignores picks. */
internal fun consoleGatewayOf(scope: ViewScope, roster: GatewayRegistry, picked: String?, home: String? = null): String? =
	when (scope) {
		is ViewScope.Session -> addressOf(scope.team)?.gateway
		ViewScope.Everything -> {
			val reachable = roster.reachableIds()
			// The assistant's home holds the devices.
			picked?.takeIf { roster.has(it) } ?: home?.takeIf { it in reachable } ?: reachable.firstOrNull() ?: roster.ids().firstOrNull()
		}
	}

/** Reachable Gateways, and the chosen one. */
internal fun consoleGateways(roster: GatewayRegistry, chosen: String): List<String> =
	roster.ids().filter { it == chosen || it in roster.reachableIds() }

internal data class PaintSpan(val start: Int, val end: Int, val token: CodeToken)

internal fun consolePaint(source: String, entities: Set<String>, variables: Set<String>): List<PaintSpan> =
	paintTokens(lexConsole(source), entities, variables)

internal fun consoleTextPaint(text: String, entities: Set<String>, variables: Set<String>): List<PaintSpan> =
	paintParts(lexConsoleText(text), null, entities, variables)

/** Statement words as keywords. */
internal fun consoleScriptPaint(source: String, entities: Set<String>, variables: Set<String>): List<PaintSpan> =
	paintTokens(lexScript(source), entities, variables, Protocol.Wire.SCRIPT_RESERVED)

private fun paintParts(
	parts: List<ConsoleStringPart>,
	run: CodeToken?,
	entities: Set<String>,
	variables: Set<String>,
): List<PaintSpan> =
	parts.flatMap { part ->
		when (part) {
			is ConsoleStringPart.Text -> listOfNotNull(run?.let { PaintSpan(part.start, part.end, it) })
			is ConsoleStringPart.Escape -> listOf(PaintSpan(part.start, part.end, CodeToken.ESCAPE))
			is ConsoleStringPart.Placeholder ->
				buildList {
					add(PaintSpan(part.start, part.start + 1, CodeToken.PUNCTUATION))
					addAll(paintTokens(part.tokens, entities, variables))
					if (part.closed) add(PaintSpan(part.end - 1, part.end, CodeToken.PUNCTUATION))
				}
		}
	}

private fun paintTokens(
	tokens: List<ConsoleToken>,
	entities: Set<String>,
	variables: Set<String>,
	words: Set<String> = emptySet(),
): List<PaintSpan> =
	tokens.flatMapIndexed { at, token ->
		val parts = token.parts
		if (parts != null && parts.any { it !is ConsoleStringPart.Text }) {
			return@flatMapIndexed buildList {
				add(PaintSpan(token.start, token.start + 1, CodeToken.STRING))
				addAll(paintParts(parts, CodeToken.STRING, entities, variables))
				if (token.closed == true) add(PaintSpan(token.end - 1, token.end, CodeToken.STRING))
			}
		}
		val afterDot = tokens.getOrNull(at - 1)?.let { it.kind == ConsoleTokenKind.PUNCT && it.text == "." } == true
		val called = tokens.getOrNull(at + 1)?.let { it.kind == ConsoleTokenKind.PUNCT && it.text == "(" } == true
		val paint =
			when (token.kind) {
				ConsoleTokenKind.IDENT ->
					when {
						afterDot -> CodeToken.FUNCTION
						token.text in words -> CodeToken.KEYWORD
						// A held name shadows an entity.
						token.text in variables -> CodeToken.VARIABLE
						token.text in entities -> CodeToken.TYPE
						called -> CodeToken.FUNCTION
						else -> CodeToken.PROPERTY
					}
				ConsoleTokenKind.NUMBER -> CodeToken.NUMBER
				ConsoleTokenKind.STRING -> CodeToken.STRING
				ConsoleTokenKind.KEYWORD -> CodeToken.KEYWORD
				ConsoleTokenKind.OP -> CodeToken.OPERATOR
				ConsoleTokenKind.PUNCT -> CodeToken.PUNCTUATION
				ConsoleTokenKind.ERROR -> CodeToken.DELETION
				ConsoleTokenKind.COMMENT -> CodeToken.COMMENT
				ConsoleTokenKind.NEWLINE -> CodeToken.CODE
			}
		listOf(PaintSpan(token.start, token.end, paint))
	}

data class ConsoleVariable(val value: JsonElement, val type: String?)

/** Send candidates; Gateway resolves references. */
fun variablesFor(expr: String, held: Map<String, ConsoleVariable>): JsonObject? {
	val named = everyToken(lexConsole(expr)).filter { it.kind == ConsoleTokenKind.IDENT }.map { it.text }.toSet()
	val sent = held.filterKeys { it in named }
	if (sent.isEmpty()) return null
	return buildJsonObject {
		for ((name, variable) in sent) {
			put(
				name,
				buildJsonObject {
					put("value", variable.value)
					variable.type?.let { put("type", it) }
				},
			)
		}
	}
}

/** Margin under the Gateway's cap. */
private const val VARIABLES_BYTES = Protocol.Wire.CONSOLE_VARIABLES_BYTES / 4 * 3

private fun sizeOf(variable: ConsoleVariable): Int = variable.value.toString().toByteArray(Charsets.UTF_8).size

/** Evict oldest by count and size. */
fun withVariable(held: Map<String, ConsoleVariable>, name: String, variable: ConsoleVariable): Map<String, ConsoleVariable> {
	val kept = ((held - name) + (name to variable)).entries.toList().takeLast(Protocol.Wire.CONSOLE_VARIABLES_MAX).toMutableList()
	while (kept.size > 1 && kept.sumOf { sizeOf(it.value) } > VARIABLES_BYTES) kept.removeAt(0)
	return kept.associate { it.key to it.value }
}

fun variableLabel(variable: ConsoleVariable): String =
	variable.type ?: when (val value = variable.value) {
		is JsonArray -> if (value.size == 1) "1 item" else "${value.size} items"
		is JsonObject -> "record"
		is JsonNull -> "none"
		is JsonPrimitive -> value.content.take(16)
	}

data class VariableShape(val fields: List<String>, val list: Boolean)

fun variableShapes(held: Map<String, ConsoleVariable>): Map<String, VariableShape?> =
	held.mapValues { (_, variable) ->
		when (val value = variable.value) {
			// A dot takes only a name.
			is JsonObject -> VariableShape(value.keys.filter(::isMemberName), list = false)
			is JsonArray -> VariableShape(emptyList(), list = true)
			else -> null
		}
	}

internal fun vocabularyLine(vocabulary: ConsoleVocabulary): String =
	when (vocabulary) {
		ConsoleVocabulary.Loading, ConsoleVocabulary.Ready -> "Loading"
		ConsoleVocabulary.Unreachable -> GATEWAY_UNREACHABLE
		// An older Gateway refuses in a schema dump.
		is ConsoleVocabulary.Refused -> "This Gateway does not serve the console. It may need updating."
	}

private const val REFUSAL_MAX = 160

/** One line, cut. */
internal fun refusalLine(reason: String): String =
	oneLine(reason).let { if (it.length > REFUSAL_MAX) it.take(REFUSAL_MAX) + "..." else it }

/** The code, unless the message opens with it. */
internal fun failedLine(issue: ConsoleIssue): String =
	if (issue.message.startsWith(issue.code)) issue.message else "${issue.code}: ${issue.message}"

/** A dot takes a keyword too. */
internal fun isMemberName(key: String): Boolean =
	lexConsole(key).singleOrNull()?.let {
		(it.kind == ConsoleTokenKind.IDENT || it.kind == ConsoleTokenKind.KEYWORD) && it.text == key
	} == true

internal const val CONSOLE_RECALL_SHOWN = 20

/** Whole-view scope only. */
internal fun picksGateway(scope: ViewScope, roster: GatewayRegistry): Boolean =
	scope == ViewScope.Everything && roster.ids().size > 1

internal fun noGatewayLine(roster: GatewayRegistry): String = if (roster.loaded) "No Gateway" else "No roster yet"

internal fun canRun(draft: String): Boolean = draft.isNotBlank()

internal sealed interface EntryDrawn {
	data object Running : EntryDrawn

	data class Said(val line: String) : EntryDrawn

	data class Cards(val cards: List<ConsoleDrawn>) : EntryDrawn
}

internal fun entryDrawn(state: ConsoleEntryState, description: ConsoleDescription?, now: Long): EntryDrawn =
	when (state) {
		ConsoleEntryState.Running -> EntryDrawn.Running
		ConsoleEntryState.Unreachable -> EntryDrawn.Said(GATEWAY_UNREACHABLE)
		is ConsoleEntryState.Refused -> EntryDrawn.Said(refusalLine(state.reason))
		is ConsoleEntryState.Answered -> EntryDrawn.Cards(cardsOf(state.result, description, now))
	}

/** Null when the list is whole. */
internal fun moreLine(card: ConsoleCard.Rows): String? =
	if (card.more > 0) "${card.more} more; add .skip(${card.rows.size})" else null

private fun isMethod(member: ConsoleMemberDescription) = member.kind == "method"

internal fun memberSignature(member: ConsoleMemberDescription): String {
	val params = member.params.joinToString(", ") { "${it.name}${if (it.optional) "?" else ""}: ${it.type}" }
	return "${member.name}${if (isMethod(member)) "($params)" else ""} -> ${member.returns}"
}

internal fun memberInsert(entity: ConsoleEntityDescription, member: ConsoleMemberDescription): String =
	"${entity.name}.${member.name}${if (isMethod(member)) "(" else ""}"

/** One entry, its value as written. */
internal data class RecordEntry(val key: String, val value: String)

private val OPENS = setOf("(", "[", "{")
private val CLOSES = setOf(")", "]", "}")

private fun punct(token: ConsoleToken?, text: String): Boolean = token?.kind == ConsoleTokenKind.PUNCT && token.text == text

/** A string with no placeholder. */
private fun constantText(token: ConsoleToken): String? =
	token.value?.takeIf { token.kind == ConsoleTokenKind.STRING && token.closed == true && token.parts.orEmpty().none { it is ConsoleStringPart.Placeholder } }

/** Null unless one plain record; blank is empty. */
internal fun recordEntries(source: String): List<RecordEntry>? {
	val tokens = lexConsole(source)
	if (tokens.isEmpty()) return emptyList()
	if (!punct(tokens.first(), "{") || !punct(tokens.last(), "}") || tokens.any { it.kind == ConsoleTokenKind.ERROR }) return null
	val end = tokens.lastIndex
	val entries = mutableListOf<RecordEntry>()
	var at = 1
	while (at < end) {
		val key = tokens[at].let { if (it.kind == ConsoleTokenKind.IDENT) it.text else constantText(it) } ?: return null
		if (!punct(tokens.getOrNull(at + 1), ":")) return null
		at += 2
		val start = at
		var depth = 0
		while (at < end) {
			val token = tokens[at]
			if (token.kind == ConsoleTokenKind.PUNCT && token.text in OPENS) depth++
			if (token.kind == ConsoleTokenKind.PUNCT && token.text in CLOSES) depth--
			if (depth < 0) return null
			if (depth == 0 && punct(token, ",")) break
			at++
		}
		if (at == start || depth != 0) return null
		entries += RecordEntry(key, source.substring(tokens[start].start, tokens[at - 1].end))
		at++
	}
	return entries.takeIf { held -> held.map { it.key }.toSet().size == held.size }
}

/** Bare when one name. */
internal fun recordKey(key: String): String =
	if (lexConsole(key).singleOrNull()?.let { it.kind == ConsoleTokenKind.IDENT && it.text == key } == true) key else quoteConsoleString(key)

/** Empty is no record. */
internal fun recordSource(entries: List<RecordEntry>): String =
	if (entries.isEmpty()) "" else entries.joinToString(", ", "{", "}") { "${recordKey(it.key)}: ${it.value}" }

/** Name and value at the first assign. */
internal fun assignParts(source: String): Pair<String, String>? {
	val tokens = lexConsole(source)
	val at = tokens.firstOrNull { it.kind == ConsoleTokenKind.OP && it.text == "=" } ?: return null
	return source.substring(0, at.start).trim() to source.substring(at.end).trim()
}

/** A constant as written. */
internal sealed interface ConsoleLiteral {
	data class Text(val value: String) : ConsoleLiteral

	data class Number(val text: String) : ConsoleLiteral

	/** Null for `null`. */
	data class Word(val value: Boolean?) : ConsoleLiteral
}

/** Null for anything but one constant. */
internal fun literalOf(source: String): ConsoleLiteral? {
	val tokens = lexConsole(source)
	val single = tokens.singleOrNull()
	return when {
		single == null ->
			tokens.takeIf { it.size == 2 && it[0].kind == ConsoleTokenKind.OP && it[0].text == "-" && it[1].kind == ConsoleTokenKind.NUMBER }
				?.let { ConsoleLiteral.Number("-${it[1].text}") }
		single.kind == ConsoleTokenKind.NUMBER -> ConsoleLiteral.Number(single.text)
		single.kind == ConsoleTokenKind.STRING -> constantText(single)?.let { ConsoleLiteral.Text(it) }
		single.kind == ConsoleTokenKind.KEYWORD -> when (single.text) {
			"true" -> ConsoleLiteral.Word(true)
			"false" -> ConsoleLiteral.Word(false)
			"null" -> ConsoleLiteral.Word(null)
			else -> null
		}
		else -> null
	}
}

