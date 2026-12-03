package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.ArgField
import com.atelier_nyaarium.switchboard.ArgKind
import com.atelier_nyaarium.switchboard.ArgsForm
import com.atelier_nyaarium.switchboard.argOf
import com.atelier_nyaarium.switchboard.argsFormOf
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleLiteral
import com.atelier_nyaarium.switchboard.liveconsole.RecordEntry
import com.atelier_nyaarium.switchboard.liveconsole.literalOf
import com.atelier_nyaarium.switchboard.liveconsole.quoteConsoleString
import com.atelier_nyaarium.switchboard.liveconsole.recordEntries
import com.atelier_nyaarium.switchboard.liveconsole.recordSource
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** How a call's arguments draw. */
internal sealed interface CallArgsView {
	/** One row per schema property. */
	data class Fields(val fields: List<ArgField>, val args: Map<String, FunctionArg>) : CallArgsView

	/** One expression, kept whole. */
	data class Whole(val source: String) : CallArgsView
}

/** Fields only when nothing is lost. */
internal fun callArgsView(schema: JsonElement?, source: String): CallArgsView {
	val fields = when (val form = argsFormOf(schema)) {
		is ArgsForm.Fields -> form.fields
		ArgsForm.Raw -> return CallArgsView.Whole(source)
	}
	val entries = recordEntries(source) ?: return CallArgsView.Whole(source)
	val byName = fields.associateBy { it.name }
	if (entries.any { it.key !in byName }) return CallArgsView.Whole(source)
	return CallArgsView.Fields(fields, entries.associate { entry -> entry.key to argOfSource(byName.getValue(entry.key), entry.value) })
}

private fun choiceOf(literal: ConsoleLiteral): JsonPrimitive = when (literal) {
	is ConsoleLiteral.Text -> JsonPrimitive(literal.value)
	is ConsoleLiteral.Number -> JsonPrimitive(literal.text.toBigDecimal())
	is ConsoleLiteral.Word -> JsonPrimitive(literal.value)
}

/** Typed when it is a constant of the field's kind; a raw field is always read. */
internal fun typedText(field: ArgField, source: String): String? = when (val kind = field.kind) {
	ArgKind.Raw -> null
	ArgKind.Text -> (literalOf(source) as? ConsoleLiteral.Text)?.value
	ArgKind.Integer, ArgKind.Number -> (literalOf(source) as? ConsoleLiteral.Number)?.text?.takeIf { argOf(it, kind) != null }
	is ArgKind.Choice -> literalOf(source)?.let(::choiceOf)?.let { read -> kind.options.find { it.content == read.content && it.isString == read.isString } }?.toString()
}

internal fun argOfSource(field: ArgField, source: String): FunctionArg =
	typedText(field, source)?.let { FunctionArg.Typed(it) } ?: FunctionArg.Read(source)

/** Null leaves it out. */
internal fun sourceOf(field: ArgField, arg: FunctionArg): String? = when (arg) {
	is FunctionArg.Read -> arg.expression.trim().ifEmpty { null }
	is FunctionArg.Typed -> arg.text.takeIf { it.isNotBlank() }?.let { text ->
		when (val kind = field.kind) {
			ArgKind.Raw -> text
			ArgKind.Text -> quoteConsoleString(text)
			ArgKind.Integer, ArgKind.Number -> text.trim()
			is ArgKind.Choice -> kind.options.find { it.toString() == text }?.let { if (it.isString) quoteConsoleString(it.content) else it.content } ?: text
		}
	}
}

/** In the schema's order. */
internal fun callArgsSource(fields: List<ArgField>, args: Map<String, FunctionArg>): String =
	recordSource(fields.mapNotNull { field -> args[field.name]?.let { sourceOf(field, it) }?.let { RecordEntry(field.name, it) } })

internal fun withCallArg(view: CallArgsView.Fields, name: String, arg: FunctionArg?): String =
	callArgsSource(view.fields, if (arg == null) view.args - name else view.args + (name to arg))

/** A typed value its kind cannot read. */
internal fun callArgIssue(field: ArgField, arg: FunctionArg?): String? {
	val typed = (arg as? FunctionArg.Typed)?.text?.takeIf { it.isNotBlank() } ?: return null
	return when (val kind = field.kind) {
		ArgKind.Integer, ArgKind.Number -> "Expected ${field.type}".takeIf { argOf(typed, kind) == null }
		ArgKind.Text, is ArgKind.Choice, ArgKind.Raw -> null
	}
}
