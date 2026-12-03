package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.ValueLine
import com.atelier_nyaarium.switchboard.ValueType
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleAssist
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleCompletion
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleStringPart
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleToken
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleTokenKind
import com.atelier_nyaarium.switchboard.liveconsole.PaintSpan
import com.atelier_nyaarium.switchboard.liveconsole.VariableShape
import com.atelier_nyaarium.switchboard.liveconsole.applyTo
import com.atelier_nyaarium.switchboard.liveconsole.consoleAssist
import com.atelier_nyaarium.switchboard.liveconsole.consoleScriptAssist
import com.atelier_nyaarium.switchboard.liveconsole.consoleScriptPaint
import com.atelier_nyaarium.switchboard.liveconsole.consolePaint
import com.atelier_nyaarium.switchboard.liveconsole.consoleTextAssist
import com.atelier_nyaarium.switchboard.liveconsole.consoleTextPaint
import com.atelier_nyaarium.switchboard.liveconsole.lexConsoleText
import com.atelier_nyaarium.switchboard.liveconsole.placeholderIn
import com.atelier_nyaarium.switchboard.proto.AutomationPreviewVariable
import com.atelier_nyaarium.switchboard.proto.ConsoleDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleIds
import com.atelier_nyaarium.switchboard.proto.FunctionStep
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.FunctionParamType
import com.atelier_nyaarium.switchboard.valueTypeNamed
import com.atelier_nyaarium.switchboard.valueTypeOf

/** Text slot by its card's key and parameter. */
internal data class TextRef(val key: String, val param: String) {
	companion object {
		/** No card holds a blank key. */
		val TRIGGER_SOURCE = TextRef("", "source")
	}
}

/** The expression, when the ref names its source. */
internal fun triggerSourceAt(draft: AutomationDraft, ref: TextRef): TriggerDraft.Expression? =
	(draft.trigger as? TriggerDraft.Expression)?.takeIf { ref == TextRef.TRIGGER_SOURCE }

/** Refused in a trigger source. */
private const val AUTOMATIONS_ENTITY = "automations"

/** A trigger source's vocabulary. */
internal fun sourceDescription(description: ConsoleDescription?): ConsoleDescription? =
	description?.let { held -> held.copy(entities = held.entities.filterNot { it.name == AUTOMATIONS_ENTITY }) }

/** Clamped issue span. */
internal fun sourceSpan(text: String, said: ExpressionSaid?): IntRange? = (said as? ExpressionSaid.Issue)?.let { spanOf(text, it.start, it.end) }

/** Gateway step parameter names. */
internal const val CONDITION = "condition"
internal const val MINUTES = "minutes"
internal const val SUBJECT = "subject"
internal const val NAME = "name"
internal const val VALUE = "value"
internal const val TASK = "task"
internal const val AS = "as"
internal const val TEXT = "text"
internal const val LIST = "list"
internal const val INIT = "init"
internal const val INCREMENT = "increment"

internal enum class TextMode { TEMPLATE, EXPRESSION, SCRIPT }

internal fun conditionAt(draft: AutomationDraft, ref: TextRef): String? = when (val step = draft.stepAt(ref.key)) {
	is StepDraft.If -> step.condition
	is StepDraft.Loop -> step.condition.orEmpty()
	else -> null
}?.takeIf { ref.param == CONDITION }

internal fun AutomationDraft.withCondition(key: String, text: String): AutomationDraft = withStep(key) { held ->
	when (held) {
		is StepDraft.If -> held.copy(condition = text)
		is StepDraft.Loop -> held.copy(condition = text)
		else -> held
	}
}

/** Expression page, no preview. */
internal data class ExpressionAt(val title: String, val text: String)

internal fun expressionAt(draft: AutomationDraft, ref: TextRef): ExpressionAt? = when (val step = draft.stepAt(ref.key)) {
	is StepDraft.Switch -> ExpressionAt("Subject", step.subject).takeIf { ref.param == SUBJECT }
	is StepDraft.Variable -> ExpressionAt("Value", step.value).takeIf { ref.param == VALUE }
	is StepDraft.Await -> ExpressionAt("Task", step.task).takeIf { ref.param == TASK }
	is StepDraft.Loop -> when (ref.param) {
		LIST -> ExpressionAt("List", step.list.orEmpty())
		INIT -> ExpressionAt("Initializer", step.init?.text.orEmpty())
		INCREMENT -> ExpressionAt("Increment", step.increment?.text.orEmpty())
		else -> null
	}
	else -> null
}

internal fun AutomationDraft.withExpression(ref: TextRef, text: String): AutomationDraft = withStep(ref.key) { held ->
	when {
		held is StepDraft.Switch && ref.param == SUBJECT -> held.copy(subject = text)
		held is StepDraft.Variable && ref.param == VALUE -> held.copy(value = text)
		held is StepDraft.Await && ref.param == TASK -> held.copy(task = text)
		held is StepDraft.Loop && ref.param == LIST -> held.copy(list = text)
		held is StepDraft.Loop && ref.param == INIT -> held.copy(init = AssignDraft(text, held.init?.read))
		held is StepDraft.Loop && ref.param == INCREMENT -> held.copy(increment = AssignDraft(text, held.increment?.read))
		else -> held
	}
}

/** Catch error name. */
private const val ERROR_NAME = "e"

/** Variables set above a step; `e` in a catch. */
internal fun setVariablesHere(steps: List<StepDraft>, key: String): List<VariableHere> {
	val set = everyStep(steps).flatMap { step ->
		when (step) {
			is StepDraft.Variable -> listOf(step.name to "Variable")
			is StepDraft.Action -> listOf(step.result to "Variable")
			is StepDraft.Await -> listOf(step.name to "Variable")
			is StepDraft.Start -> listOf(step.name to "Task")
			is StepDraft.Loop -> loopVariables(step).map { it to "Variable" }
			is StepDraft.ScriptOnly -> listOfNotNull(
				when (val held = step.step) {
					is FunctionStep.Variable -> held.name
					is FunctionStep.Action -> held.`as`
					else -> null
				}?.let { it to "Variable" },
			)
			else -> emptyList()
		}
	}.filter { (name, _) -> name.isNotBlank() }.distinctBy { it.first }
	val error = if (insideCatch(steps, key)) listOf(VariableHere(ERROR_NAME, "Error", null)) else emptyList()
	return set.map { (name, kind) -> VariableHere(name, kind, null) } + error
}

private fun insideCatch(steps: List<StepDraft>, key: String): Boolean =
	everyStep(steps).any { held -> sidesOf(held).any { (side, list) -> side == Side.Catch && findStep(list, key) != null } }

internal fun textPaint(mode: TextMode, text: String, entities: Set<String>, variables: Set<String>): List<PaintSpan> = when (mode) {
	TextMode.TEMPLATE -> placeholderPaint(text, entities, variables)
	TextMode.EXPRESSION -> consolePaint(text, entities, variables)
	TextMode.SCRIPT -> consoleScriptPaint(text, entities, variables)
}

internal fun textAssist(
	mode: TextMode,
	text: String,
	cursor: Int,
	description: ConsoleDescription?,
	ids: ConsoleIds?,
	variables: Map<String, VariableShape?>,
): ConsoleAssist = when (mode) {
	TextMode.TEMPLATE -> placeholderAssist(text, cursor, description, ids, variables)
	TextMode.EXPRESSION -> consoleAssist(text, cursor, description, ids, variables, noSlow = true)
	TextMode.SCRIPT -> consoleScriptAssist(text, cursor, description, ids, variables)
}

internal fun variableInserted(mode: TextMode, text: String, cursor: Int, name: String): Pair<String, Int> = when (mode) {
	TextMode.TEMPLATE -> withName(text, cursor, name)
	TextMode.EXPRESSION, TextMode.SCRIPT -> inserted(text, cursor, name)
}

internal fun entityInserted(mode: TextMode, text: String, cursor: Int, name: String): Pair<String, Int> = when (mode) {
	TextMode.TEMPLATE -> withEntity(text, cursor, name)
	TextMode.EXPRESSION, TextMode.SCRIPT -> inserted(text, cursor, "$name.")
}

internal fun completionPicked(mode: TextMode, text: String, completion: ConsoleCompletion, entities: Set<String>): Pair<String, Int> =
	when (mode) {
		TextMode.TEMPLATE -> pickCompletion(text, completion, entities)
		TextMode.EXPRESSION, TextMode.SCRIPT -> completion.applyTo(text)
	}

internal fun variableShown(mode: TextMode, name: String): String = when (mode) {
	TextMode.TEMPLATE -> "{$name}"
	TextMode.EXPRESSION, TextMode.SCRIPT -> name
}

private fun inserted(text: String, cursor: Int, insert: String): Pair<String, Int> {
	val at = cursor.coerceIn(0, text.length)
	return text.replaceRange(at, at, insert) to at + insert.length
}

private const val EVENT_NAME = "event"
private val EVENT_OWN = listOf("id", "title", "url")

/** Null when the action or text is gone. */
internal fun textParam(draft: AutomationDraft, ref: TextRef, offer: AutomationOffer): ParamOffer? {
	val action = (draft.stepAt(ref.key) as? StepDraft.Action)?.action as? ActionDraft.Filled ?: return null
	return offer.action(action.kind)?.param(ref.param)?.takeIf { it.kind == PARAM_TEXT }
}

/** Null where `textParam` is. */
internal fun textAt(draft: AutomationDraft, ref: TextRef, offer: AutomationOffer): String? {
	val action = (draft.stepAt(ref.key) as? StepDraft.Action)?.action as? ActionDraft.Filled ?: return null
	return textParam(draft, ref, offer)?.let { action.values[it.name].orEmpty() }
}

internal fun placeholderAt(text: String, cursor: Int): ConsoleStringPart.Placeholder? = placeholderIn(lexConsoleText(text), cursor)

/** Offsets in the whole text. */
internal fun placeholderPaint(text: String, entities: Set<String>, variables: Set<String>): List<PaintSpan> =
	consoleTextPaint(text, entities, variables)

/** A variable a text may use; `shown` once the preview answers. */
internal data class VariableHere(val name: String, val description: String, val shown: String?, val type: ValueType = ValueType.UNTYPED) {
	/** As served. */
	val says: ValueLine get() = if (shown == null) ValueLine(description) else ValueLine("$description · ", shown, type)
}

/** The trigger's own type for it. */
private fun givenTypeOf(given: TriggerDraft, name: String): ValueType = when {
	given is TriggerDraft.Expression && name == "value" ->
		if (given.type == ExpressionType.BOOLEAN) ValueType.BOOLEAN else ValueType.NUMBER
	else -> valueTypeOf(triggerGiven(given.kind).variables.find { it.name == name }?.type)
}

private fun paramTypeOf(type: String): ValueType = when (type) {
	FunctionParamType.NUMBER.wire -> ValueType.NUMBER
	FunctionParamType.TEXT.wire -> ValueType.TEXT
	else -> ValueType.UNTYPED
}

/** The served row's variables for the trigger, with what each holds once answered. */
internal fun variablesHere(
	offer: AutomationOffer,
	given: TriggerDraft,
	answered: List<AutomationPreviewVariable>?,
	params: List<com.atelier_nyaarium.switchboard.proto.FunctionParam> = emptyList(),
	args: Map<String, String> = emptyMap(),
): List<VariableHere> {
	val trigger = triggerVariables(offer, given).map { served ->
		val read = answered?.find { it.name == served.name }
		val type = read?.type?.let(::valueTypeNamed) ?: givenTypeOf(given, served.name)
		VariableHere(served.name, served.description, read?.shown, type)
	}
	val function = params.map { param ->
		val arg = args[param.name]
		val shown = if (param.type == "device") offer.devices.find { it.device == arg }?.name else arg
		VariableHere(param.name, param.type.replaceFirstChar { it.uppercase() }, shown, paramTypeOf(param.type))
	}
	return trigger + function
}

/** Placeholder variables. */
internal fun variableShapes(variables: List<VariableHere>, eventFields: List<String>): Map<String, VariableShape?> =
	variables.associate { name ->
		name.name to VariableShape((eventFields + EVENT_OWN).distinct(), list = false).takeIf { name.name == EVENT_NAME }
	}

/** Hint and completions under cursor. */
internal fun placeholderAssist(
	text: String,
	cursor: Int,
	description: ConsoleDescription?,
	ids: ConsoleIds?,
	variables: Map<String, VariableShape?>,
): ConsoleAssist = consoleTextAssist(text, cursor, description, ids, variables, noSlow = true)

/** Closes a finished placeholder. */
internal fun pickCompletion(text: String, completion: ConsoleCompletion, entities: Set<String>): Pair<String, Int> {
	val (next, cursor) = completion.applyTo(text)
	val placeholder = placeholderIn(lexConsoleText(text), completion.start) ?: return next to cursor
	val member = placeholder.tokens.lastOrNull { it.end <= completion.start }?.let { it.kind == ConsoleTokenKind.PUNCT && it.text == "." } == true
	val written = placeholderIn(lexConsoleText(next), cursor)?.tokens.orEmpty().filter { it.end <= cursor }
	val finishes = !placeholder.closed &&
		completion.end == placeholder.end &&
		!completion.insert.endsWith("(") &&
		completion.insert !in entities &&
		!member &&
		openCalls(written) == 0
	return if (finishes) "${next.substring(0, cursor)}}${next.substring(cursor)}" to cursor + 1 else next to cursor
}

private fun openCalls(tokens: List<ConsoleToken>): Int = tokens.sumOf { token ->
	when {
		token.kind != ConsoleTokenKind.PUNCT -> 0
		token.text == "(" || token.text == "[" || token.text == "{" -> 1
		token.text == ")" || token.text == "]" || token.text == "}" -> -1
		else -> 0
	}
}

/** Never between an escape's characters. */
private fun insertPoint(text: String, cursor: Int): Int {
	val at = cursor.coerceIn(0, text.length)
	val escape = lexConsoleText(text).firstOrNull { it is ConsoleStringPart.Escape && it.start < at && at < it.end }
	return escape?.end ?: at
}

internal fun placeholderGap(text: String, at: Int): String {
	val opened = lexConsoleText(text.replaceRange(at, at, "{}")).any { it is ConsoleStringPart.Placeholder && it.start == at }
	return if (opened) "" else " "
}

/** Bare inside a placeholder, else its own placeholder. */
internal fun withName(text: String, cursor: Int, name: String): Pair<String, Int> {
	val at = insertPoint(text, cursor)
	val insert = if (placeholderAt(text, at) != null) name else "${placeholderGap(text, at)}{$name}"
	return text.replaceRange(at, at, insert) to at + insert.length
}

/** Cursor lands where a member goes. */
internal fun withEntity(text: String, cursor: Int, name: String): Pair<String, Int> {
	val at = insertPoint(text, cursor)
	val inside = placeholderAt(text, at) != null
	val insert = if (inside) "$name." else "${placeholderGap(text, at)}{$name.}"
	return text.replaceRange(at, at, insert) to at + insert.length - if (inside) 0 else 1
}

/** Refused span, clamped. */
internal fun refusedSpan(text: String, preview: TextPreview, refused: AutomationSaid.Placeholder?): IntRange? {
	val (start, end) = when {
		preview is TextPreview.Refused -> preview.start to preview.end
		refused != null -> refused.start to refused.end
		else -> return null
	}
	return spanOf(text, start, end)
}

/** Clamped expression span. */
internal fun expressionSpan(text: String, refused: AutomationSaid.Placeholder?): IntRange? = refused?.let { spanOf(text, it.start, it.end) }

internal fun conditionSpan(text: String, said: ConditionSaid, refused: AutomationSaid.Placeholder?): IntRange? {
	val (start, end) = when {
		said is ConditionSaid.Issue -> said.start to said.end
		refused != null -> refused.start to refused.end
		else -> return null
	}
	return spanOf(text, start, end)
}

private fun spanOf(text: String, start: Int, end: Int): IntRange {
	val from = start.coerceIn(0, text.length)
	val to = end.coerceIn(from, text.length)
	// Empty span still marks.
	return if (to > from) from until to else (from - 1).coerceAtLeast(0)..from.coerceAtMost(text.length - 1)
}
