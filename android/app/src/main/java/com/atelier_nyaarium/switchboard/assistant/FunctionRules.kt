package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.proto.Automation
import com.atelier_nyaarium.switchboard.proto.AutomationAction
import com.atelier_nyaarium.switchboard.issueCountsLine
import com.atelier_nyaarium.switchboard.proto.AutomationPlaceholderSpan
import com.atelier_nyaarium.switchboard.proto.AutomationIssue
import com.atelier_nyaarium.switchboard.proto.AutomationFunctionRow
import com.atelier_nyaarium.switchboard.proto.AutomationFunctionServes
import com.atelier_nyaarium.switchboard.proto.AutomationRow
import com.atelier_nyaarium.switchboard.proto.AutomationSaveRefusal
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationSaveResult
import com.atelier_nyaarium.switchboard.proto.FunctionParam
import com.atelier_nyaarium.switchboard.proto.FunctionStep
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.AutomationSaveRecord
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.AutomationSaveRefusalCode
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.FunctionParamType
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.GivenType
import com.atelier_nyaarium.switchboard.proto.FunctionReads

/** What a Gateway holds of functions. */
internal data class FunctionOffer(val served: AutomationFunctionServes, val rows: List<AutomationFunctionRow>) {
	fun row(id: String): AutomationFunctionRow? = rows.firstOrNull { it.id == id }
}

/** How a value's type is named. */
internal sealed interface TypeWord {
	/** A crossing's measure. */
	data class Measure(val measure: String) : TypeWord

	data class Given(val type: GivenType) : TypeWord

	/** A declared type's wire word. */
	data class Declared(val type: String) : TypeWord
}

internal sealed interface ValueSource {
	data object FromTrigger : ValueSource

	data class Set(val text: String) : ValueSource

	data object Unset : ValueSource

	data class Mismatch(val gets: GivenType, val wants: String) : ValueSource
}

internal data class ValueRow(
	val name: String,
	val type: TypeWord,
	val source: ValueSource,
	val param: FunctionParam? = null,
	val index: Int? = null,
	val issue: ParamIssue? = null,
	/** Its argument's note. */
	val note: RunsNote? = null,
	/** A save's refusal here. */
	val refused: String? = null,
	val key: String? = null,
)

internal data class DeviceChoice(val device: String, val label: String, val reference: FunctionParamReference? = null)

internal fun deviceChoices(functionParams: List<FunctionParamDraft>, offer: AutomationOffer): List<DeviceChoice> =
	functionParams
		.filter { it.param.type == FunctionParamType.DEVICE.wire && it.param.name.isNotBlank() }
		.map { DeviceChoice(it.key, "${it.param.name} (parameter)", FunctionParamReference(it.key, it.param.name)) } +
		offer.devices.map { DeviceChoice(it.device, it.name) }

internal fun storeDeviceChoice(action: ActionDraft, param: String, choice: DeviceChoice): ActionDraft =
	choice.reference?.let { withReference(action, param, it) } ?: withValue(action, param, choice.device)

internal enum class ParamIssue { EMPTY, INVALID, DUPLICATE }

/** Names a crossing gives in its measure. */
private val MEASURED = setOf("reading", "threshold")

/** `measure` is a crossing's; null otherwise. */
internal fun givenWord(name: String, type: GivenType, measure: String?): TypeWord = when {
	measure != null && type == GivenType.NUMBER && name in MEASURED -> TypeWord.Measure(measure)
	else -> TypeWord.Given(type)
}

internal fun valueRows(
	params: List<FunctionParam>,
	given: TriggerGiven,
	values: Map<String, String>,
	measure: String?,
	reads: FunctionReads? = null,
): List<ValueRow> {
	val declared = params.map { it.name }.toSet()
	val readRows = reads?.names.orEmpty().filter { it !in declared }.map { name ->
		val gets = given.names.firstOrNull { it.name == name }?.type
		ValueRow(name, gets?.let { givenWord(name, it, measure) } ?: TypeWord.Declared("text"), if (gets == null) ValueSource.Unset else ValueSource.FromTrigger)
	}
	val issues = paramIssues(params, given)
	val paramRows = params.mapIndexed { index, param ->
		val gets = given.names.firstOrNull { it.name == param.name }?.type
		when {
			gets != null && gets == paramType(param.type) -> ValueRow(param.name, givenWord(param.name, gets, measure), ValueSource.FromTrigger, param, index, issues.getOrNull(index))
			gets != null -> ValueRow(param.name, TypeWord.Declared(param.type), ValueSource.Mismatch(gets, param.type), param, index, issues.getOrNull(index))
			values[param.name].isNullOrBlank() -> ValueRow(param.name, TypeWord.Declared(param.type), ValueSource.Unset, param, index, issues.getOrNull(index))
			else -> ValueRow(param.name, TypeWord.Declared(param.type), ValueSource.Set(values.getValue(param.name)), param, index, issues.getOrNull(index))
		}
	}
	return readRows + paramRows
}

private fun paramType(type: String): GivenType? = GivenType.entries.firstOrNull { it.wire == type }

internal fun functionParamTypeText(type: String): String = when (type) {
	FunctionParamType.DEVICE.wire -> "Device"
	FunctionParamType.TEXT.wire -> "Text"
	FunctionParamType.NUMBER.wire -> "Number"
	else -> type
}

internal enum class ValueIssue { UNKNOWN_DEVICE, NOT_A_NUMBER }

internal fun valueIssue(param: FunctionParam, text: String, offer: AutomationOffer): ValueIssue? = when (param.type) {
	FunctionParamType.DEVICE.wire -> ValueIssue.UNKNOWN_DEVICE.takeIf { offer.devices.none { it.device == text } }
	FunctionParamType.NUMBER.wire -> ValueIssue.NOT_A_NUMBER.takeIf { functionArgOf(param, text) == null }
	else -> null
}

/** Write blockers only. */
internal sealed interface RunsIssue {
	data object NoSteps : RunsIssue

	/** The card at `key` cannot be a function's step. */
	data class NotAStep(val key: String) : RunsIssue

	/** Requires a named function. */
	data class NeedsName(val key: String) : RunsIssue

	data class InCallee(val name: String) : RunsIssue

	data object NameWithParams : RunsIssue

	data class BadParam(val name: String, val issue: ParamIssue) : RunsIssue

	data object TooManyParams : RunsIssue

	/** Its name was cleared while others run it. */
	data class SharedName(val users: Int) : RunsIssue

	data class NameTooLong(val max: Int) : RunsIssue
}

/** Never blocks Save. */
internal sealed interface RunsNote {
	data class Unset(val name: String) : RunsNote

	data class BadValue(val name: String, val issue: ValueIssue) : RunsNote
}

private fun nameIssue(name: String): RunsIssue? =
	RunsIssue.NameTooLong(Protocol.Wire.FUNCTION_NAME_MAX).takeIf { name.trim().length > Protocol.Wire.FUNCTION_NAME_MAX }

/** A typed argument its type cannot read. */
internal fun argIssue(step: StepDraft.RunFunction, calleeParams: CalleeParams): String? {
	val params = calleeParams(step.function).orEmpty().associateBy { it.name }
	return step.args.entries.firstNotNullOfOrNull { (name, arg) ->
		val param = params[name] ?: return@firstNotNullOfOrNull null
		"$name is a number".takeIf { arg is FunctionArg.Typed && arg.text.isNotBlank() && functionArgOf(param, arg.text) == null }
	}
}

private fun notPlain(steps: List<StepDraft>): StepDraft? =
	everyStep(steps).firstOrNull { step -> !(step is StepDraft.Action && step.action is ActionDraft.Filled) }

/** Statements need functions. */
private fun flatIssue(steps: List<StepDraft>, offer: AutomationOffer): RunsIssue? {
	if (offer.functions == null || flatActions(steps, offer) != null) return null
	if (!unnamedServed(offer)) notPlain(steps)?.let { return RunsIssue.NeedsName(it.key) }
	return unwritable(steps, offer, emptyList())?.let { RunsIssue.NotAStep(it.key) }
}

internal fun calleeIssue(callee: CalleeDraft, offer: AutomationOffer): RunsIssue? = when {
	callee.steps.isEmpty() -> RunsIssue.NoSteps
	else -> unwritable(callee.steps, offer, callee.params)?.let { RunsIssue.NotAStep(it.key) }
}

/** Unwritable, not merely broken. */
private fun unwritable(steps: List<StepDraft>, offer: AutomationOffer, params: List<FunctionParamDraft>): StepDraft? =
	everyStep(steps).firstOrNull { step ->
		when (step) {
			is StepDraft.Action -> stepOf(step.action, offer, params) == null
			is StepDraft.RunFunction -> step.function.isBlank()
			is StepDraft.Variable -> !nameFits(step.name)
			is StepDraft.Start -> step.name.isNotBlank() && !nameFits(step.name)
			is StepDraft.Await -> step.task.isBlank() || (step.name.isNotBlank() && !nameFits(step.name))
			is StepDraft.If, is StepDraft.Try, is StepDraft.Switch, is StepDraft.Wait, is StepDraft.Return, is StepDraft.Comment,
			is StepDraft.Parallel, is StepDraft.Throw, is StepDraft.ScriptOnly -> false
		}
	}

private fun paramIssues(params: List<FunctionParam>, given: TriggerGiven): List<ParamIssue?> {
	val nameCounts = params.filter { it.name.isNotBlank() }.groupingBy { it.name }.eachCount()
	return params.map { param ->
		when {
			param.name.isBlank() -> ParamIssue.EMPTY
			param.name.length > Protocol.Wire.FUNCTION_PARAM_NAME_MAX ||
				!Regex(Protocol.Wire.FUNCTION_PARAM_NAME_PATTERN).matches(param.name) -> ParamIssue.INVALID
			nameCounts[param.name] != 1 -> ParamIssue.DUPLICATE
			else -> null
		}
	}
}

internal fun runsIssue(runs: RunsDraft, selfId: String, given: TriggerGiven, offer: AutomationOffer): RunsIssue? =
	when (runs) {
		is RunsDraft.Unlisted -> null
		is RunsDraft.Flat -> if (runs.steps.isEmpty()) RunsIssue.NoSteps else flatIssue(runs.steps, offer)
		is RunsDraft.Pointing -> if (runs.steps.isEmpty()) RunsIssue.NoSteps else pointingIssue(runs, selfId, given, offer)
	}

/** Its argument's note. */
internal fun valueNote(param: FunctionParam, source: ValueSource, offer: AutomationOffer): RunsNote? {
	if (param.name.isBlank()) return null
	return when (source) {
		ValueSource.Unset -> RunsNote.Unset(param.name)
		is ValueSource.Set -> valueIssue(param, source.text, offer)?.let { RunsNote.BadValue(param.name, it) }
		ValueSource.FromTrigger, is ValueSource.Mismatch -> null
	}
}

private fun pointingIssue(
	runs: RunsDraft.Pointing,
	selfId: String,
	given: TriggerGiven,
	offer: AutomationOffer,
): RunsIssue? {
	if (runs.name.isBlank()) {
		val others = othersOf(runs, selfId, offer.functions)
		if (sharedName(runs, others)) return RunsIssue.SharedName(others.size + 1)
		val params = runs.params.isNotEmpty() || actionCards(runs.steps).any { (it.action as? ActionDraft.Filled)?.references?.isNotEmpty() == true }
		if (params && !unnamedServed(offer)) return RunsIssue.NameWithParams
		if (!unnamedServed(offer)) return notPlain(runs.steps)?.let { RunsIssue.NotAStep(it.key) }
		return unwritable(runs.steps, offer, runs.params)?.let { RunsIssue.NotAStep(it.key) }
	}
	nameIssue(runs.name)?.let { return it }
	val wireParams = runs.wireParams()
	unwritable(runs.steps, offer, runs.params)?.let { return RunsIssue.NotAStep(it.key) }
	if (runs.params.size > Protocol.Wire.FUNCTION_PARAMS_MAX) return RunsIssue.TooManyParams
	val paramIssues = paramIssues(wireParams, given)
	paramIssues.forEachIndexed { index, issue -> if (issue != null) return RunsIssue.BadParam(wireParams.getOrNull(index)?.name.orEmpty(), issue) }
	return null
}

/** What the Runs block draws. */
internal data class RunsView(
	/** Typed name; blank shows the placeholder. */
	val name: String,
	val nameEditable: Boolean,
	val usedBy: Int?,
	val values: List<ValueRow>,
	/** Other users' sentences. */
	val reach: List<String>,
	val unique: Boolean,
	val makeUnique: Boolean,
	val unlisted: Boolean,
	val issue: RunsIssue?,
	/** Its function's invalid line. */
	val invalid: String? = null,
	val changed: Boolean = false,
	/** Named, or unnamed where held. */
	val paramsAllowed: Boolean = false,
	val issues: List<CardIssue> = emptyList(),
) {
	/** No empty header. */
	val reachHeader: Boolean get() = reach.isNotEmpty()
}

internal fun canAddParam(view: RunsView): Boolean =
	!view.unlisted && view.paramsAllowed && view.values.count { it.param != null } < Protocol.Wire.FUNCTION_PARAMS_MAX

/** Parameters as one table. */
internal data class ParamTable(
	/** False: the head alone. */
	val header: Boolean,
	val rows: List<ParamRow>,
	/** "+ Add parameter" shows. */
	val add: Boolean,
)

/** One table row. */
internal sealed interface ParamRow {
	/** Its name cell. */
	val name: String

	/** Its type cell. */
	val type: TypeWord

	/** A declared parameter. */
	data class Param(
		override val name: String,
		override val type: TypeWord,
		/** The Argument column. */
		val arg: ParamArg,
		val param: FunctionParam,
		/** Its edit line's key. */
		val key: String,
		/** Issue first, note second. */
		val line: ParamLine?,
		/** A save's refusal here. */
		val refused: String?,
	) : ParamRow

	/** A trigger-given read. */
	data class Given(override val name: String, override val type: TypeWord) : ParamRow
}

/** The Argument column. */
internal sealed interface ParamArg {
	data object FromTrigger : ParamArg

	/** The type-mismatch line. */
	data class Mismatch(val gets: GivenType, val wants: String) : ParamArg

	/** This automation's own value. */
	data class Own(val text: String) : ParamArg
}

/** A row's one line. */
internal sealed interface ParamLine {
	data class Issue(val issue: ParamIssue) : ParamLine

	data class Note(val note: RunsNote) : ParamLine
}

/** Table or head alone. */
internal fun paramTable(view: RunsView): ParamTable {
	val table = view.name.isNotBlank() || view.values.any { it.param != null }
	if (!table) return ParamTable(false, emptyList(), false)
	val params = view.values.mapNotNull { value ->
		val param = value.param ?: return@mapNotNull null
		ParamRow.Param(
			value.name,
			value.type,
			arg = when (val source = value.source) {
				ValueSource.FromTrigger -> ParamArg.FromTrigger
				is ValueSource.Mismatch -> ParamArg.Mismatch(source.gets, source.wants)
				ValueSource.Unset -> ParamArg.Own("")
				is ValueSource.Set -> ParamArg.Own(source.text)
			},
			param = param,
			key = value.key.orEmpty(),
			line = value.issue?.let(ParamLine::Issue) ?: value.note?.let(ParamLine::Note),
			refused = value.refused,
		)
	}
	val given = view.values.mapNotNull { value ->
		ParamRow.Given(value.name, value.type).takeIf { value.param == null && value.source == ValueSource.FromTrigger }
	}
	return ParamTable(true, params + given, add = canAddParam(view))
}

/** Rows draw their own. */
private fun blockIssue(issue: RunsIssue?): RunsIssue? = when (issue) {
	null, RunsIssue.NoSteps, is RunsIssue.BadParam -> null
	is RunsIssue.NotAStep,
	is RunsIssue.NeedsName,
	is RunsIssue.InCallee,
	RunsIssue.NameWithParams,
	is RunsIssue.BadParam,
	is RunsIssue.SharedName,
	is RunsIssue.NameTooLong,
	RunsIssue.TooManyParams,
	-> issue
}

/** Null where functions are not served. */
internal fun runsView(
	draft: AutomationDraft,
	fields: SourceFields,
	offer: AutomationOffer,
	rows: List<AutomationRow>,
	said: AutomationSaid? = null,
	read: CheckRead = CheckRead(),
	drawn: DrawnIssues? = null,
): RunsView? {
	val functions = offer.functions ?: return null
	val issue = blockIssue(draftRunsIssue(draft, fields, offer))
	val issues = drawn?.rest.orEmpty()
	return when (val runs = draft.runsDraft()) {
		is RunsDraft.Flat -> RunsView("", true, null, emptyList(), emptyList(), unique = false, makeUnique = false, unlisted = false, issue = issue, issues = issues)
		is RunsDraft.Unlisted -> RunsView("", false, null, emptyList(), emptyList(), unique = false, makeUnique = false, unlisted = true, issue = null, issues = issues)
		is RunsDraft.Pointing -> {
			val others = othersOf(runs, draft.id, functions)
			val shared = sharedName(runs, others)
			val row = functions.row(runs.functionId)
			val reads = checkedReads(read, runs.functionId) ?: row?.reads
			RunsView(
				name = runs.name,
				nameEditable = true,
				usedBy = if (shared) others.size + 1 else null,
				values = valueRows(runs.wireParams(), givenOf(draft, fields), runs.argsByName(), measureOf(draft), reads).map { value ->
					val at = SaidAt.Value(value.name)
					value.copy(
						note = value.param?.let { valueNote(it, value.source, offer) }?.takeIf { drawn == null },
						refused = refusedField(said, at, saidText(draft, at)),
						key = value.index?.let { runs.params.getOrNull(it)?.key },
					)
				},
				reach = if (shared && row != null) reachLine(row, draft.id, rows, functions.rows) else emptyList(),
				unique = runs.mode == PointMode.UNIQUE,
				makeUnique = shared,
				unlisted = false,
				issue = issue,
				invalid = row?.invalid,
				changed = changedFor(said, runs),
				paramsAllowed = runs.name.isNotBlank() || unnamedServed(offer),
				issues = issues,
			)
		}
	}
}

/** The list row's function, under its trigger. */
internal sealed interface FunctionLine {
	/** `count` only when shared. */
	data class Named(val name: String, val count: Int?) : FunctionLine

	/** Its function is not listed. */
	data object Unlisted : FunctionLine
}

/** Null draws no line. */
internal fun functionLine(row: AutomationRow, functions: List<AutomationFunctionRow>?, offer: AutomationOffer): FunctionLine? {
	val pointer = pointerOf(row.automation) ?: return null
	val held = functions?.firstOrNull { it.id == pointer } ?: return FunctionLine.Unlisted
	if (held.function.name.isBlank()) return null
	return FunctionLine.Named(held.function.name, usersCount(held))
}

internal const val SCRIPT_ERRORS_LINE = "Its script has errors. It will not run."

internal fun rowErrorsLine(row: AutomationRow): String? =
	row.errors?.takeIf { it > 0 }?.let { issueCountsLine(it.toInt(), 0) }

internal fun rowScriptErrors(row: AutomationRow, served: Served): Boolean {
	val rows = when (served) {
		is Served.Known -> served.offer.functions?.rows
		is Served.Unknown -> null
	} ?: return false
	val pointer = pointerOf(row.automation) ?: return false
	val reached = reachOver(listOf(pointer)) { id -> rows.firstOrNull { it.id == id }?.let { functionsRunBy(it.function) }.orEmpty() }
	return rows.any { it.id in reached && written(it.function).singleOrNull() is FunctionStep.Unparsed }
}

/** Null where nothing draws. */
internal fun rowFunction(row: AutomationRow, served: Served): FunctionLine? = when (served) {
	is Served.Known -> served.offer.functions?.let { functionLine(row, it.rows, served.offer) }
	is Served.Unknown -> null
}

/** Shown only above one. */
internal fun usersCount(function: AutomationFunctionRow): Int? = function.users.size.takeIf { it > 1 }

/** Who else an edit reaches, by their sentences. */
internal fun reachLine(
	function: AutomationFunctionRow,
	selfId: String,
	rows: List<AutomationRow>,
	functions: List<AutomationFunctionRow> = emptyList(),
): List<String> =
	function.users.filter { it != selfId }.mapNotNull { id -> rows.firstOrNull { it.id == id }?.sentence } +
		function.callers.orEmpty().map { id -> "Run by ${functions.firstOrNull { it.id == id }?.function?.name?.ifBlank { null } ?: id}" }

/** The function a delete takes with it, by name. */
internal fun automationDeleteTakes(row: AutomationRow, functions: List<AutomationFunctionRow>?): String? {
	val pointer = pointerOf(row.automation) ?: return null
	return functions?.firstOrNull { it.id == pointer }?.takeIf { it.users == listOf(row.id) && it.callers.isNullOrEmpty() }?.function?.name
}

internal data class PickerRow(
	val function: AutomationFunctionRow,
	val signature: List<Pair<String, TypeWord>>,
	val count: Int,
	/** The one pointed at. */
	val current: Boolean = false,
	/** Its invalid line. */
	val invalid: String? = null,
)

/** What fits, current first. */
internal fun pickerChoices(given: TriggerGiven, functions: List<AutomationFunctionRow>, measure: String?, current: String? = null): List<PickerRow> =
	functions
		.filter { row -> row.function.name.isNotBlank() }
		.filter { row ->
			val fit = fitOf(given, row.function.params, row.reads, emptyMap())
			!fit.hidden && fit.requires.isEmpty() && fit.wrong.isEmpty()
		}
		.sortedWith(
			compareBy<AutomationFunctionRow> { it.id != current }
				.thenByDescending { it.users.size }
				.thenBy { it.function.name.lowercase() }
				.thenBy { it.id },
		)
		.map { row ->
			val params = row.function.params.associateBy { it.name }
			val names = row.reads.names + row.function.params.map { it.name }.filter { it !in row.reads.names }
			val signature = names.map { name ->
				val source = given.names.firstOrNull { it.name == name }
				val type = source?.let { givenWord(name, it.type, measure) }
					?: params[name]?.let { TypeWord.Declared(it.type) }
					?: TypeWord.Declared("text")
				name to type
			}
			PickerRow(row, signature, row.users.size, current = row.id == current, invalid = row.invalid)
		}

/** Stored sentence, trigger unchanged. */
internal fun pickerSubtitle(trigger: TriggerDraft, opened: TriggerDraft, sentence: String?): String? = sentence.takeIf { unkeyed(trigger) == unkeyed(opened) }

/** How a save came back. */
internal sealed interface SaveAnswer {
	data class Stored(
		val automation: AutomationRow?,
		val function: AutomationFunctionRow?,
		val issues: List<AutomationIssue> = emptyList(),
	) : SaveAnswer

	/** Ask once, then send with `confirmed`. */
	data class Confirm(val labels: List<String>) : SaveAnswer

	/** Lands on its field. */
	data class Placeholder(
		val record: AutomationSaveRecord?,
		val path: String?,
		val param: String?,
		val start: Long?,
		val end: Long?,
		/** Run function ID. */
		val id: String? = null,
	) : SaveAnswer

	/** `code` null for one this build does not know. */
	data class Refused(val code: AutomationSaveRefusalCode?, val refusal: AutomationSaveRefusal) : SaveAnswer
}

/** The function it points at. */
internal fun pointerOf(automation: Automation): String? = (written(automation).singleOrNull() as? AutomationAction.RunFunction)?.function

/** Where a refusal lands, as the Gateway names it; the editor maps a step's path to its card. */
internal sealed interface RefusedAt {
	data class Value(val param: String) : RefusedAt

	/** `null` means own function. */
	data class Step(val path: String, val param: String, val function: String? = null) : RefusedAt
}

/** Placeholder path and function. */
internal data class RefusedPlaceholder(val path: String, val param: String, val start: Int, val end: Int, val function: String? = null)

// skew:step-refusals
internal fun refusedPlaceholderOf(placeholder: SaveAnswer.Placeholder): RefusedPlaceholder? {
	val path = placeholder.path?.takeIf { it.isNotEmpty() } ?: return null
	return RefusedPlaceholder(
		path,
		placeholder.param ?: return null,
		placeholder.start?.toInt() ?: return null,
		placeholder.end?.toInt() ?: return null,
		placeholder.id,
	)
}

/** A put names its action by index. */
internal fun refusedPlaceholderOf(span: AutomationPlaceholderSpan): RefusedPlaceholder =
	RefusedPlaceholder("${span.action}", span.param, span.start.toInt(), span.end.toInt())

// skew:step-refusals
/** A row or field it names. */
internal fun refusedAtOf(refusal: AutomationSaveRefusal): RefusedAt? {
	if (refusal.code != AutomationSaveRefusalCode.INVALID.wire) return null
	val step = refusal.step
	val param = refusal.param
	val function = refusal.id.takeIf { refusal.record == AutomationSaveRecord.FUNCTION.wire }
	if (step != null && param != null) return RefusedAt.Step(step, param, function)
	val parts = refusal.path?.split(".") ?: return null
	return when {
		parts.size == 2 && parts[0] == ARGS -> RefusedAt.Value(parts[1])
		parts.size == 3 && parts[0] == STEPS -> parts[1].takeIf { it.toIntOrNull() != null }?.let { RefusedAt.Step(it, parts[2], function) }
		else -> null
	}
}

private const val ARGS = "args"

private const val STEPS = "steps"

/** Only the automation's own change offers its row. */
internal fun changedAutomation(refused: SaveAnswer.Refused): Boolean =
	refused.code == AutomationSaveRefusalCode.CHANGED && refused.refusal.record == AutomationSaveRecord.AUTOMATION.wire

internal fun saveAnswerOf(result: ConsoleAutomationSaveResult): SaveAnswer {
	if (result.stored) return SaveAnswer.Stored(result.automation, result.function, result.issues.orEmpty())
	val refusal = result.refusal ?: return SaveAnswer.Refused(null, AutomationSaveRefusal(code = ""))
	val code = AutomationSaveRefusalCode.entries.find { it.wire == refusal.code } ?: return SaveAnswer.Refused(null, refusal)
	return when (code) {
		AutomationSaveRefusalCode.CONFIRM -> SaveAnswer.Confirm(refusal.labels.orEmpty())
		// skew:step-refusals
		AutomationSaveRefusalCode.PLACEHOLDER -> SaveAnswer.Placeholder(
			refusal.record?.let { word -> AutomationSaveRecord.entries.find { it.wire == word } },
			refusal.path,
			refusal.param,
			refusal.start,
			refusal.end,
			refusal.id.takeIf { refusal.record == AutomationSaveRecord.FUNCTION.wire },
		)
		AutomationSaveRefusalCode.CHANGED,
		AutomationSaveRefusalCode.GONE,
		AutomationSaveRefusalCode.FULL,
		AutomationSaveRefusalCode.INVALID,
		AutomationSaveRefusalCode.UNFIT,
		AutomationSaveRefusalCode.UNKNOWN_FUNCTION,
		AutomationSaveRefusalCode.MIXED,
		AutomationSaveRefusalCode.NEWER_APP,
		AutomationSaveRefusalCode.NOT_HOME,
		AutomationSaveRefusalCode.NEWER_FUNCTION,
		AutomationSaveRefusalCode.NO_KEY,
		AutomationSaveRefusalCode.UNWRITTEN,
		AutomationSaveRefusalCode.NEWER_AUTOMATION,
		AutomationSaveRefusalCode.NO_FREE_ID,
		AutomationSaveRefusalCode.LOOP,
		AutomationSaveRefusalCode.UNNAMED,
		-> SaveAnswer.Refused(code, refusal)
	}
}

/** Undeclared arguments; none while unknown. */
internal fun strayArgs(step: StepDraft.RunFunction, params: List<FunctionParam>?): List<String> {
	val declared = params?.map { it.name }?.toSet() ?: return emptyList()
	return step.args.keys.filter { it !in declared }
}
