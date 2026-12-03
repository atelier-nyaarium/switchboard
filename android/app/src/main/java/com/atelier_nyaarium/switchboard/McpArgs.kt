package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.McpTool
import com.atelier_nyaarium.switchboard.proto.McpWatch
import com.atelier_nyaarium.switchboard.proto.McpWatchRow
import com.atelier_nyaarium.switchboard.proto.Protocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal sealed interface ArgKind {
	data object Text : ArgKind

	data object Integer : ArgKind

	data object Number : ArgKind

	/** Enum and boolean. */
	data class Choice(val options: List<JsonPrimitive>) : ArgKind

	data object Raw : ArgKind
}

internal data class ArgField(val name: String, val type: String, val kind: ArgKind, val required: Boolean) {
	val label: String get() = "$name${if (required) "" else "?"}: $type"
}

internal sealed interface ArgsForm {
	data class Fields(val fields: List<ArgField>) : ArgsForm

	/** One JSON text. */
	data object Raw : ArgsForm
}

private val BOOLEANS = listOf(JsonPrimitive(true), JsonPrimitive(false))
private val COMPOSED = listOf("\$ref", "allOf", "anyOf", "oneOf", "patternProperties")

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun argField(name: String, schema: JsonElement, required: Boolean): ArgField {
	val held = schema as? JsonObject ?: JsonObject(emptyMap())
	val type = held.text("type")
	val enum = (held["enum"] as? JsonArray)?.map { it as? JsonPrimitive }?.takeIf { options -> options.isNotEmpty() && options.all { it != null && it !is JsonNull } }
	return when {
		enum != null -> ArgField(name, "enum", ArgKind.Choice(enum.filterNotNull()), required)
		"enum" in held -> ArgField(name, "JSON", ArgKind.Raw, required)
		type == "string" -> ArgField(name, type, ArgKind.Text, required)
		type == "integer" -> ArgField(name, type, ArgKind.Integer, required)
		type == "number" -> ArgField(name, type, ArgKind.Number, required)
		type == "boolean" -> ArgField(name, type, ArgKind.Choice(BOOLEANS), required)
		else -> ArgField(name, "JSON", ArgKind.Raw, required)
	}
}

internal fun argsFormOf(schema: JsonElement?): ArgsForm {
	val held = schema as? JsonObject ?: return ArgsForm.Raw
	if (COMPOSED.any { it in held }) return ArgsForm.Raw
	val properties = held["properties"] as? JsonObject
	val open = held["additionalProperties"]?.let { it != JsonPrimitive(false) } == true
	if (properties.isNullOrEmpty() && open) return ArgsForm.Raw
	val required = (held["required"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
	return ArgsForm.Fields(properties.orEmpty().map { (name, schemaOf) -> argField(name, schemaOf, name in required) })
}

private val JSON_NUMBER = Regex("^-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?$")

/** The parser takes words. */
private fun sound(value: JsonElement): Boolean = when (value) {
	is JsonObject -> value.values.all(::sound)
	is JsonArray -> value.all(::sound)
	is JsonPrimitive ->
		value.isString || value is JsonNull || value.content == "true" || value.content == "false" || JSON_NUMBER.matches(value.content)
}

internal fun jsonOf(text: String): JsonElement? = runIsolated { Json.parseToJsonElement(text) }.getOrNull()?.takeIf(::sound)

/** Null for unreadable text. */
internal fun argOf(text: String, kind: ArgKind): JsonElement? = when (kind) {
	ArgKind.Text -> JsonPrimitive(text)
	ArgKind.Integer -> text.trim().toLongOrNull()?.let { JsonPrimitive(it) }
	ArgKind.Number -> text.trim().toBigDecimalOrNull()?.let { JsonPrimitive(it) }
	is ArgKind.Choice -> kind.options.find { it.toString() == text }
	ArgKind.Raw -> jsonOf(text)
}

private fun argText(value: JsonElement, kind: ArgKind): String? {
	val text = if (kind == ArgKind.Text) (value as? JsonPrimitive)?.takeIf { it.isString }?.content else value.toString()
	return text?.takeIf { it.isNotBlank() && argOf(it, kind)?.toString() == value.toString() }
}

/** Null where fields lose values. */
private fun argTexts(fields: List<ArgField>, args: JsonObject): Map<String, String>? = args.mapValues { (name, value) ->
	fields.find { it.name == name }?.let { argText(value, it.kind) } ?: return null
}

internal data class WatchDraft(
	val id: String,
	val name: String = "",
	val tool: String = "",
	/** Field texts by name. */
	val args: Map<String, String> = emptyMap(),
	/** Non-null replaces `args`. */
	val json: String? = null,
	val everyMin: String = "5",
	val revision: Long = 0L,
) {
	fun withTool(picked: String): WatchDraft = if (picked == tool) this else copy(tool = picked, args = emptyMap(), json = null)

	fun withArg(name: String, text: String): WatchDraft = copy(args = if (text.isEmpty()) args - name else args + (name to text))
}

private fun schemaForm(tool: String, tools: List<McpTool>): ArgsForm = argsFormOf(tools.find { it.name == tool }?.inputSchema)

internal fun watchDraftOf(row: McpWatchRow, tools: List<McpTool>): WatchDraft {
	val watch = row.watch
	val texts = when (val form = schemaForm(watch.tool, tools)) {
		is ArgsForm.Fields -> argTexts(form.fields, watch.args)
		ArgsForm.Raw -> null
	}
	return WatchDraft(
		id = row.id,
		name = watch.name,
		tool = watch.tool,
		args = texts.orEmpty(),
		json = if (texts == null) watch.args.toString() else null,
		everyMin = watch.everyMin.toString(),
		revision = row.revision,
	)
}

internal fun watchForm(draft: WatchDraft, tools: List<McpTool>): ArgsForm =
	if (draft.json != null) ArgsForm.Raw else schemaForm(draft.tool, tools)

/** Blank is not refused. */
internal fun argIssue(field: ArgField, draft: WatchDraft): String? {
	val text = draft.args[field.name]
	return if (text.isNullOrBlank() || argOf(text, field.kind) != null) null else "Expected ${field.type}"
}

internal fun jsonIssue(draft: WatchDraft): String? =
	if (draft.json.isNullOrBlank() || jsonOf(draft.json) is JsonObject) null else "Expected JSON object"

/** Null while one misreads. */
internal fun argsOf(draft: WatchDraft, tools: List<McpTool>): JsonObject? = when (val form = watchForm(draft, tools)) {
	ArgsForm.Raw -> if (draft.json.isNullOrBlank()) JsonObject(emptyMap()) else jsonOf(draft.json) as? JsonObject
	is ArgsForm.Fields -> {
		val typed = form.fields.filter { !draft.args[it.name].isNullOrBlank() }
		if (form.fields.any { it.required && it !in typed }) {
			null
		} else {
			JsonObject(typed.associate { field -> field.name to (argOf(draft.args.getValue(field.name), field.kind) ?: return null) })
		}
	}
}

private val INTERVALS = 1L..Protocol.Wire.MCP_INTERVAL_MAX_MIN

private fun intervalOf(typed: String): Long? = typed.trim().toLongOrNull()?.takeIf { it in INTERVALS }

internal fun intervalIssue(draft: WatchDraft): String? =
	"${INTERVALS.first} to ${INTERVALS.last}".takeUnless { draft.everyMin.isBlank() || intervalOf(draft.everyMin) != null }

internal fun argsSizeIssue(draft: WatchDraft, tools: List<McpTool>): String? {
	val bytes = argsOf(draft, tools)?.toString()?.toByteArray(Charsets.UTF_8)?.size ?: return null
	return "Max ${Protocol.Wire.MCP_ARGS_MAX_BYTES} bytes".takeIf { bytes > Protocol.Wire.MCP_ARGS_MAX_BYTES }
}

/** Null while unsavable. */
internal fun watchOf(draft: WatchDraft, connectionId: String, tools: List<McpTool>): McpWatch? {
	val args = argsOf(draft, tools) ?: return null
	val every = intervalOf(draft.everyMin) ?: return null
	if (draft.name.isBlank() || draft.tool.isBlank() || mcpNameIssue(draft.name) != null || argsSizeIssue(draft, tools) != null) return null
	return McpWatch(name = draft.name.trim(), connection = connectionId, tool = draft.tool, args = args, everyMin = every)
}

/** An unlisted held tool stays. */
internal fun toolChoices(tools: List<McpTool>, held: String): List<McpTool> {
	val gone = McpTool(name = held, readOnly = false, destructive = false).takeIf { held.isNotBlank() && tools.none { it.name == held } }
	return listOfNotNull(gone) + tools.sortedByDescending { it.readOnly }
}
