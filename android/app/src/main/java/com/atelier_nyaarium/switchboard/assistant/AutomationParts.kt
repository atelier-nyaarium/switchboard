package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.displayedUnit
import com.atelier_nyaarium.switchboard.formatDecimal
import com.atelier_nyaarium.switchboard.fromDisplay
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleStringPart
import com.atelier_nyaarium.switchboard.liveconsole.lexConsoleText
import com.atelier_nyaarium.switchboard.parseDecimal
import com.atelier_nyaarium.switchboard.proto.Automation
import com.atelier_nyaarium.switchboard.proto.AutomationCondition
import com.atelier_nyaarium.switchboard.proto.AutomationConditionServes
import com.atelier_nyaarium.switchboard.proto.AutomationGateServes
import com.atelier_nyaarium.switchboard.proto.AutomationFunctionRow
import com.atelier_nyaarium.switchboard.proto.AutomationServes
import com.atelier_nyaarium.switchboard.proto.AutomationTrigger
import com.atelier_nyaarium.switchboard.proto.AutomationTriggerName
import com.atelier_nyaarium.switchboard.proto.ConsoleOp
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationPreviewResult
import com.atelier_nyaarium.switchboard.proto.FieldTypes
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.CrossingDirection
import com.atelier_nyaarium.switchboard.roundTo
import com.atelier_nyaarium.switchboard.suffixOf
import com.atelier_nyaarium.switchboard.toDisplay

internal const val TRIGGER_EVENT = "event"
internal const val TRIGGER_CROSSING = "crossing"
internal const val TRIGGER_TIME = "time"
internal const val TRIGGER_INTERVAL = "interval"
private const val MAX_COOL_DOWN_MIN = Protocol.Wire.AUTOMATION_COOL_DOWN_MAX_SEC / 60L
private const val MAX_HOLD_MIN = Protocol.Wire.AUTOMATION_HOLD_MAX_SEC / 60L
internal const val QUIET_ISSUE = "Can't be higher than cool-down"

/** An unset time reads 0. */
internal const val UNSET_MIN = "0"
private val LEADING_ZEROS = Regex("^0+(?=[0-9])")

/** Typing after the unset 0. */
internal fun minutesInput(typed: String): String = typed.replace(LEADING_ZEROS, "")
private const val MINUTE_SEC = 60L
private const val COOL_DOWN_DECIMALS = 2
private val MAX_INTERVAL_MIN = Protocol.Wire.AUTOMATION_INTERVAL_MAX_MIN.toLong()
private const val FRESH_DEAD_ZONE = "0.5"
private val CLOCK = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")

internal data class NumberOffer(val device: String, val measure: String, val label: String, val unit: String?, val decimals: Int)

internal data class DeviceOffer(val device: String, val name: String)

/** A trigger kind and the names its texts may use. */
internal data class TriggerOffer(val kind: String, val names: List<AutomationTriggerName>)

internal data class AutomationOffer(
	val triggers: List<TriggerOffer>,
	val actions: List<ActionOffer>,
	val numbers: List<NumberOffer> = emptyList(),
	val devices: List<DeviceOffer> = emptyList(),
	/** Not the assistant's home: no event arrives, and an action that needs the home does nothing. */
	val away: Boolean,
	/** Null: this Gateway holds no functions. */
	val functions: FunctionOffer? = null,
	val conditions: AutomationConditionServes,
	/** Null: an older Gateway. */
	val gate: AutomationGateServes? = null,
) {
	val offersHold: Boolean get() = gate?.hold == true
	val offersQuiet: Boolean get() = gate?.quiet == true

	fun action(kind: String): ActionOffer? = actions.find { it.kind == kind }

	fun holds(kind: String): Boolean = triggers.any { it.kind == kind }

	fun names(kind: String): List<AutomationTriggerName> = triggers.find { it.kind == kind }?.names.orEmpty()

	fun number(device: String, measure: String): NumberOffer? = numbers.find { it.device == device && it.measure == measure }

	fun confirms(kind: String): Boolean = actions.any { it.kind == kind && it.confirm }

	fun labelOf(kind: String): String = actions.find { it.kind == kind }?.label ?: kind

	/** A statement's label, else an action's. */
	fun statementLabel(kind: String): String = functions?.served?.statements?.firstOrNull { it.kind == kind }?.label ?: labelOf(kind)
}

/** `functions` from the same listing as `serves`. */
internal fun offerOf(serves: AutomationServes, away: Boolean, functions: List<AutomationFunctionRow>? = null): AutomationOffer =
	AutomationOffer(
		triggers = serves.triggers.map { TriggerOffer(it.kind, it.names) },
		actions = serves.actions.map(::actionOfferOf),
		numbers = serves.numbers.map { NumberOffer(it.device, it.measure, it.label, it.unit, it.decimals.toInt()) },
		devices = serves.devices.map { DeviceOffer(it.device, it.name) },
		away = away,
		functions = serves.functions?.let { FunctionOffer(it, functions.orEmpty()) },
		conditions = serves.conditions,
		gate = serves.gate,
	)

/** Stored text, minted while its unit was unknown. */
private fun TriggerDraft.Crossing.raw(offer: AutomationOffer): Boolean =
	unit == null && offer.number(device, measure).let { it == null || it.unit != null }

/** Raw text converts for its own number and clears for another. */
internal fun TriggerDraft.Crossing.picked(number: NumberOffer, offer: AutomationOffer, display: String?): TriggerDraft.Crossing {
	val picked = copy(device = number.device, measure = number.measure, unit = number.unit)
	if (!raw(offer)) return picked
	if (number.device != device || number.measure != measure) return picked.copy(threshold = "", deadZone = FRESH_DEAD_ZONE)
	val stored = parseDecimal(threshold.trim())
	val width = parseDecimal(deadZone.trim())
	return picked.copy(
		threshold = stored?.let { typedOf(it, number.unit, number.decimals, display) } ?: threshold,
		deadZone = width?.let { typedWidthOf(it, number.unit, number.decimals, display) } ?: deadZone,
	)
}

internal fun movesWithHome(automation: Automation): Boolean = automation.trigger is AutomationTrigger.Event

internal enum class IntervalUnit(val minutes: Long, val label: String) {
	MINUTES(1, "minutes"),
	HOURS(60, "hours"),
	DAYS(1_440, "days"),
}

/** Key minted once. */
internal data class ConditionDraft(val key: String, val condition: AutomationCondition)

internal fun conditionDraftsOf(conditions: List<AutomationCondition>): List<ConditionDraft> =
	conditions.map { ConditionDraft(freshKey(), it) }

/** A trigger as the editor holds it: numbers as typed, in the owner's unit. */
internal sealed interface TriggerDraft {
	val kind: String

	data class Event(
		val source: String,
		val conditions: List<ConditionDraft>,
		/** Zero or blank: none. */
		val coolDownMin: String = UNSET_MIN,
		/** Zero or blank: none. */
		val quietMin: String = UNSET_MIN,
	) : TriggerDraft {
		override val kind get() = TRIGGER_EVENT
	}

	data class Crossing(
		val device: String,
		val measure: String,
		val direction: String,
		val threshold: String,
		val deadZone: String,
		val coolDownMin: String,
		/** Stored unit. */
		val unit: String?,
		/** Zero or blank: none. */
		val holdMin: String = UNSET_MIN,
		/** Zero or blank: none. */
		val quietMin: String = UNSET_MIN,
	) : TriggerDraft {
		override val kind get() = TRIGGER_CROSSING
	}

	data class Time(val time: String, val weekdays: Set<Int>, val zone: String) : TriggerDraft {
		override val kind get() = TRIGGER_TIME
	}

	data class Interval(val every: String, val unit: IntervalUnit) : TriggerDraft {
		override val kind get() = TRIGGER_INTERVAL
	}
}

internal enum class TriggerChoice(val label: String, val kinds: Set<String>) {
	EVENT("Event", setOf(TRIGGER_EVENT)),
	CROSSING("Crossing", setOf(TRIGGER_CROSSING)),
	SCHEDULE("Schedule", setOf(TRIGGER_TIME, TRIGGER_INTERVAL)),
}

internal fun choiceOf(trigger: TriggerDraft): TriggerChoice = TriggerChoice.entries.first { trigger.kind in it.kinds }

internal fun offersChoice(offer: AutomationOffer, choice: TriggerChoice, sources: Boolean): Boolean = when (choice) {
	TriggerChoice.EVENT -> offer.holds(TRIGGER_EVENT) && sources && !offer.away
	TriggerChoice.CROSSING -> offer.holds(TRIGGER_CROSSING) && offer.numbers.isNotEmpty()
	TriggerChoice.SCHEDULE -> choice.kinds.any(offer::holds)
}

/** The clock kinds a Gateway holds, a time first. */
internal fun clockKinds(offer: AutomationOffer): List<String> = listOf(TRIGGER_TIME, TRIGGER_INTERVAL).filter(offer::holds)

internal fun numberSuffix(unit: String?, display: String?): String =
	unit?.let { suffixOf(displayedUnit(it, display)) }.orEmpty()

/** Raw text reads in its stored unit. */
internal fun crossingSuffix(unit: String?, offered: String?, display: String?): String =
	if (unit != null) numberSuffix(unit, display) else numberSuffix(offered, null)

private fun scaleOf(unit: String?, display: String?): Double =
	FieldTypes.UNIT_DISPLAYS.find { it.unit == unit && it.display == display }?.scale ?: 1.0

private fun typedOf(value: Double, unit: String?, decimals: Int, display: String?): String {
	val shown = if (unit != null && display != null) toDisplay(value, unit, display).value else value
	return formatDecimal(shown, decimals)
}

/** Stored precision, trimmed. */
private fun rawTyped(value: Double): String =
	formatDecimal(value, FieldTypes.CONVERTED_DECIMALS).trimEnd('0').trimEnd('.')

/** A width scales without the unit's offset. */
private fun typedWidthOf(value: Double, unit: String?, decimals: Int, display: String?): String =
	formatDecimal(value * scaleOf(unit, display), decimals)

/** Whole minutes plain, else to two places, which reads back to the same second. */
internal fun coolDownTyped(seconds: Long): String =
	if (seconds % MINUTE_SEC == 0L) (seconds / MINUTE_SEC).toString()
	else formatDecimal(seconds.toDouble() / MINUTE_SEC, COOL_DOWN_DECIMALS).trimEnd('0')

/** Null outside 0 to a day. */
internal fun coolDownSecOf(typed: String): Long? = minuteSecOf(typed, MAX_COOL_DOWN_MIN)

/** Null outside hold bounds. */
internal fun holdSecOf(typed: String): Long? = minuteSecOf(typed, MAX_HOLD_MIN)

private fun minuteSecOf(typed: String, maxMin: Long): Long? {
	val minutes = parseDecimal(typed.trim())?.takeIf { it in 0.0..maxMin.toDouble() } ?: return null
	return Math.round(minutes * MINUTE_SEC)
}

/** Quiet never outlasts cool-down. */
fun quietFits(coolDownSec: Long?, quietSec: Long?): Boolean = (quietSec ?: 0) <= (coolDownSec ?: 0)

/** Detects valid quiet mismatches. */
internal fun quietRefused(coolDownMin: String, quietMin: String): Boolean {
	if (quietMin.isBlank()) return false
	val quiet = coolDownSecOf(quietMin) ?: return false
	val coolDown = if (coolDownMin.isBlank()) 0L else coolDownSecOf(coolDownMin) ?: return false
	return !quietFits(coolDown, quiet)
}

/** Minutes text; zero unset. */
private fun minutesTyped(seconds: Long?): String = seconds?.takeIf { it != 0L }?.let(::coolDownTyped) ?: UNSET_MIN

/** Zero or blank: absent. */
private fun minutesOf(typed: String): Long? =
	typed.takeIf { it.isNotBlank() }?.let { coolDownSecOf(it) }?.takeIf { it != 0L }

/** Zero or blank: absent. */
private fun holdOf(typed: String): Long? =
	typed.takeIf { it.isNotBlank() }?.let { holdSecOf(it) }?.takeIf { it != 0L }

/** Null for a kind the editor does not draw. */
internal fun triggerDraftOf(trigger: AutomationTrigger, offer: AutomationOffer, display: String?): TriggerDraft? = when (trigger) {
	is AutomationTrigger.Event -> TriggerDraft.Event(
		trigger.source,
		conditionDraftsOf(trigger.conditions),
		minutesTyped(trigger.coolDownSec),
		minutesTyped(trigger.quietSec),
	)
	is AutomationTrigger.Crossing -> {
		val number = offer.number(trigger.device, trigger.measure)
		val decimals = number?.decimals ?: 1
		TriggerDraft.Crossing(
			device = trigger.device,
			measure = trigger.measure,
			direction = trigger.direction,
			threshold = if (number == null) rawTyped(trigger.threshold) else typedOf(trigger.threshold, number.unit, decimals, display),
			deadZone = if (number == null) rawTyped(trigger.deadZone) else typedWidthOf(trigger.deadZone, number.unit, decimals, display),
			coolDownMin = coolDownTyped(trigger.coolDownSec),
			unit = number?.unit,
			holdMin = minutesTyped(trigger.holdSec),
			quietMin = minutesTyped(trigger.quietSec),
		)
	}
	is AutomationTrigger.Time -> TriggerDraft.Time(trigger.time, trigger.weekdays.map { it.toInt() }.toSet(), trigger.zone)
	is AutomationTrigger.Interval -> {
		val unit = IntervalUnit.entries.last { trigger.everyMin % it.minutes == 0L }
		TriggerDraft.Interval((trigger.everyMin / unit.minutes).toString(), unit)
	}
	is AutomationTrigger.Value, is AutomationTrigger.Unknown -> null
}

internal fun unkeyed(trigger: TriggerDraft): TriggerDraft = when (trigger) {
	is TriggerDraft.Event -> trigger.copy(
		conditions = trigger.conditions.map { it.copy(key = "") },
		coolDownMin = trigger.coolDownMin.ifBlank { UNSET_MIN },
		quietMin = trigger.quietMin.ifBlank { UNSET_MIN },
	)
	is TriggerDraft.Crossing -> trigger.copy(holdMin = trigger.holdMin.ifBlank { UNSET_MIN }, quietMin = trigger.quietMin.ifBlank { UNSET_MIN })
	is TriggerDraft.Time, is TriggerDraft.Interval -> trigger
}

/** An event's time fields alone. */
internal fun eventTimesIssue(event: TriggerDraft.Event): String? = when {
	event.coolDownMin.isNotBlank() && coolDownSecOf(event.coolDownMin) == null -> "The cool-down is 0 to $MAX_COOL_DOWN_MIN minutes"
	event.quietMin.isNotBlank() && coolDownSecOf(event.quietMin) == null -> "The quiet period is 0 to $MAX_COOL_DOWN_MIN minutes"
	!quietFits(minutesOf(event.coolDownMin), minutesOf(event.quietMin)) -> QUIET_ISSUE
	else -> null
}

internal fun triggerIssue(trigger: TriggerDraft, offer: AutomationOffer): String? = when (trigger) {
	is TriggerDraft.Event -> when {
		trigger.source.isBlank() -> "Pick a source"
		trigger.conditions.size > MAX_CONDITIONS -> "Too many conditions"
		else -> eventTimesIssue(trigger)
	}
	is TriggerDraft.Crossing -> when {
		offer.number(trigger.device, trigger.measure) == null -> "Pick a reading"
		parseDecimal(trigger.threshold.trim()) == null -> "The threshold is not a number"
		(parseDecimal(trigger.deadZone.trim()) ?: -1.0) < 0 -> "The dead zone is zero or more"
		coolDownSecOf(trigger.coolDownMin) == null -> "The cool-down is 0 to $MAX_COOL_DOWN_MIN minutes"
		trigger.holdMin.isNotBlank() && holdSecOf(trigger.holdMin) == null -> "The hold is 0 to $MAX_HOLD_MIN minutes"
		trigger.quietMin.isNotBlank() && coolDownSecOf(trigger.quietMin) == null -> "The quiet period is 0 to $MAX_COOL_DOWN_MIN minutes"
		!quietFits(coolDownSecOf(trigger.coolDownMin), minutesOf(trigger.quietMin)) -> QUIET_ISSUE
		else -> null
	}
	is TriggerDraft.Time -> when {
		!CLOCK.matches(trigger.time) -> "Pick a time"
		trigger.weekdays.isEmpty() -> "Pick a day"
		trigger.zone.isBlank() -> "No time zone"
		else -> null
	}
	is TriggerDraft.Interval -> {
		val minutes = (trigger.every.trim().toLongOrNull() ?: 0L) * trigger.unit.minutes
		if (minutes in 1..MAX_INTERVAL_MIN) null else "From 1 minute to 7 days"
	}
}

/** Silent about a field that is still blank; its other fields still say. */
internal fun triggerHint(trigger: TriggerDraft, offer: AutomationOffer): String? = when (trigger) {
	is TriggerDraft.Crossing -> triggerIssue(if (trigger.threshold.isBlank()) trigger.copy(threshold = "0") else trigger, offer)
	is TriggerDraft.Interval -> if (trigger.every.isBlank()) null else triggerIssue(trigger, offer)
	is TriggerDraft.Event, is TriggerDraft.Time -> triggerIssue(trigger, offer)
}

/** Null while `triggerIssue` names a reason. */
internal fun triggerOf(trigger: TriggerDraft, offer: AutomationOffer, display: String?): AutomationTrigger? {
	if (triggerIssue(trigger, offer) != null) return null
	return when (trigger) {
		is TriggerDraft.Event -> AutomationTrigger.Event(
			source = trigger.source,
			conditions = trigger.conditions.map { (_, held) -> conditionOf(held.field, held.operator, valuesOf(held)) },
			coolDownSec = trigger.coolDownMin.takeIf { it.isNotBlank() }?.let { coolDownSecOf(it) ?: return null }?.takeIf { it != 0L },
			quietSec = minutesOf(trigger.quietMin),
		)
		is TriggerDraft.Crossing -> {
			val typed = parseDecimal(trigger.threshold.trim()) ?: return null
			val width = parseDecimal(trigger.deadZone.trim()) ?: return null
			val unit = trigger.unit
			AutomationTrigger.Crossing(
				device = trigger.device,
				measure = trigger.measure,
				direction = trigger.direction,
				threshold = if (unit != null && display != null) fromDisplay(typed, unit, display) else typed,
				deadZone = roundTo(width / scaleOf(unit, display), FieldTypes.CONVERTED_DECIMALS),
				holdSec = holdOf(trigger.holdMin),
				coolDownSec = coolDownSecOf(trigger.coolDownMin) ?: return null,
				quietSec = minutesOf(trigger.quietMin),
			)
		}
		is TriggerDraft.Time -> AutomationTrigger.Time(trigger.time, trigger.weekdays.sorted().map { it.toLong() }, trigger.zone)
		is TriggerDraft.Interval -> AutomationTrigger.Interval((trigger.every.trim().toLongOrNull() ?: return null) * trigger.unit.minutes)
	}
}

/** What a choice starts as; null when this Gateway cannot hold it. */
internal fun freshTrigger(choice: TriggerChoice, offer: AutomationOffer, firstSource: String?, zone: String): TriggerDraft? = when (choice) {
	TriggerChoice.EVENT -> firstSource?.let { TriggerDraft.Event(it, emptyList()) }
	TriggerChoice.CROSSING -> offer.numbers.firstOrNull()?.let {
		TriggerDraft.Crossing(it.device, it.measure, "below", "", FRESH_DEAD_ZONE, "10", it.unit)
	}
	TriggerChoice.SCHEDULE -> clockKinds(offer).firstNotNullOfOrNull { freshClock(it, zone) }
}

internal val WEEKDAY_LABELS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

private fun directionLabel(direction: CrossingDirection): String = when (direction) {
	CrossingDirection.ABOVE -> "Goes above"
	CrossingDirection.BELOW -> "Goes below"
}

internal val DIRECTIONS = listOf(CrossingDirection.BELOW, CrossingDirection.ABOVE).map { it.wire to directionLabel(it) }
internal val CLOCK_KINDS = mapOf(TRIGGER_TIME to "At a time", TRIGGER_INTERVAL to "Every")

internal sealed interface TextPreview {
	/** Nothing to fill, or no trigger to fill from. */
	data object Plain : TextPreview

	data object Asking : TextPreview

	data object Unread : TextPreview

	data class Filled(val text: String) : TextPreview

	data class Refused(val line: String, val start: Int, val end: Int) : TextPreview
}

internal fun hasPlaceholder(text: String): Boolean = lexConsoleText(text).any { it is ConsoleStringPart.Placeholder }

/** Null without a placeholder. */
internal fun previewText(text: String): String? = text.takeIf(::hasPlaceholder)

internal data class PreviewRead(val answer: ConsoleAutomationPreviewResult? = null, val failed: Boolean = false)

internal fun previewAsk(
	trigger: AutomationTrigger?,
	text: String?,
	scope: FunctionPreviewScope?,
	condition: String? = null,
	variables: List<String>? = null,
): ConsoleOp.AutomationPreview? = trigger?.let {
	ConsoleOp.AutomationPreview(
		trigger = it,
		text = text,
		params = scope?.params,
		args = scope?.args,
		condition = condition,
		variables = variables?.takeIf { names -> names.isNotEmpty() },
	)
}

internal fun textPreviewOf(text: String, asked: Boolean, read: PreviewRead): TextPreview {
	val answer = read.answer
	val placeholder = answer?.placeholder
	val filled = answer?.filled
	return when {
		!asked || !hasPlaceholder(text) -> TextPreview.Plain
		read.failed -> TextPreview.Unread
		answer == null -> TextPreview.Asking
		placeholder != null -> TextPreview.Refused(placeholder.message, placeholder.start.toInt(), placeholder.end.toInt())
		filled != null -> TextPreview.Filled(filled)
		else -> TextPreview.Unread
	}
}

/** A refused span quoted before its reason. */
internal fun placeholderLine(text: String, line: String, start: Int, end: Int): String {
	val from = start.coerceIn(0, text.length)
	val quoted = text.substring(from, end.coerceIn(from, text.length))
	return if (quoted.isBlank()) issueText(line) else "$quoted: $line"
}

internal fun freshClock(kind: String, zone: String): TriggerDraft? = when (kind) {
	TRIGGER_TIME -> TriggerDraft.Time("08:00", (1..7).toSet(), zone)
	TRIGGER_INTERVAL -> TriggerDraft.Interval("1", IntervalUnit.HOURS)
	else -> null
}

internal fun toggled(weekdays: Set<Int>, day: Int): Set<Int> = if (day in weekdays) weekdays - day else weekdays + day

internal fun confirmBody(labels: List<String>): String {
	val does = labels.joinToString(" and ") { it.replaceFirstChar(Char::lowercase) }
	return "Each time it runs, it will $does."
}

/** The refused placeholder, while its text stands. */
internal fun refusedPlaceholder(said: AutomationSaid?, key: String, param: String, text: String): AutomationSaid.Placeholder? =
	(said as? AutomationSaid.Placeholder)?.takeIf { it.key == key && it.param == param && it.text == text }

/** Refused text. */
internal fun saidText(draft: AutomationDraft, at: SaidAt): String = when (at) {
	is SaidAt.Value -> (draft.runs as? RunsHead.Points)?.pointing?.let { pointing ->
		pointing.params.firstOrNull { it.param.name == at.param }?.let { pointing.args[it.key] }
	}.orEmpty()
	is SaidAt.Card -> when (val step = draft.stepAt(at.key)) {
		is StepDraft.Action -> (step.action as? ActionDraft.Filled)?.values?.get(at.param).orEmpty()
		is StepDraft.If -> step.condition.takeIf { at.param == CONDITION }.orEmpty()
		is StepDraft.Switch -> step.subject.takeIf { at.param == SUBJECT }.orEmpty()
		is StepDraft.Wait -> step.minutes.takeIf { at.param == MINUTES }.orEmpty()
		is StepDraft.RunFunction -> when (val arg = step.args[at.param]) {
			is FunctionArg.Typed -> arg.text
			is FunctionArg.Read -> arg.expression
			null -> ""
		}
		is StepDraft.Variable -> when (at.param) {
			NAME -> step.name
			VALUE -> step.value
			else -> ""
		}
		is StepDraft.Start -> step.name.takeIf { at.param == AS }.orEmpty()
		is StepDraft.Await -> when (at.param) {
			TASK -> step.task
			AS -> step.name
			else -> ""
		}
		is StepDraft.Throw -> step.text.takeIf { at.param == TEXT }.orEmpty()
		is StepDraft.Try, is StepDraft.Return, is StepDraft.Comment, is StepDraft.Parallel, is StepDraft.ScriptOnly, null -> ""
	}
}

/** Refusal while text stands. */
internal fun refusedField(said: AutomationSaid?, at: SaidAt, text: String): String? =
	(said as? AutomationSaid.Field)?.takeIf { it.at == at && it.text == text }?.line?.let(::issueText)

private fun drawsField(draft: AutomationDraft, at: SaidAt, offer: AutomationOffer): Boolean = when (at) {
	is SaidAt.Value -> offer.functions != null &&
		(draft.runs as? RunsHead.Points)?.pointing?.params?.any { it.param.name == at.param } == true
	is SaidAt.Card -> draft.runs !is RunsHead.Unlisted && when (val step = draft.stepAt(at.key)) {
		is StepDraft.Action -> (step.action as? ActionDraft.Filled)?.let { card -> actionFields(card, offer).any { it.param?.name == at.param } } == true
		is StepDraft.RunFunction -> targetParams(draft, offer, step.function).orEmpty().any { it.name == at.param }
		is StepDraft.Variable -> at.param == NAME || at.param == VALUE
		is StepDraft.Start -> at.param == AS
		is StepDraft.Await -> at.param == TASK || at.param == AS
		is StepDraft.Throw -> at.param == TEXT
		is StepDraft.If, is StepDraft.Try, is StepDraft.Switch, is StepDraft.Wait, is StepDraft.Return, is StepDraft.Comment,
		is StepDraft.Parallel, is StepDraft.ScriptOnly, null -> false
	}
}

/** A refusal held by a card no draft holds now. */
internal fun keyGone(said: AutomationSaid, draft: AutomationDraft): Boolean = when (said) {
	is AutomationSaid.Placeholder -> draft.stepAt(said.key) == null
	is AutomationSaid.Field -> (said.at as? SaidAt.Card)?.let { draft.stepAt(it.key) == null } == true
	is AutomationSaid.Line, is AutomationSaid.Note, is AutomationSaid.Confirm, is AutomationSaid.FunctionChanged -> false
}

/** Its card's tree is shown as script. */
private fun scriptedAt(draft: AutomationDraft, key: String, offer: AutomationOffer): Boolean = showsScript(draft, draft.treeHolding(key), offer)

/** What no field draws. */
internal fun generalLine(said: AutomationSaid?, draft: AutomationDraft, offer: AutomationOffer): String? = when (said) {
	null -> null
	// Its block draws it.
	is AutomationSaid.FunctionChanged -> null
	is AutomationSaid.Placeholder -> placeholderLine(said.text, said.line, said.start, said.end)
		.takeIf { textParam(draft, TextRef(said.key, said.param), offer) == null || scriptedAt(draft, said.key, offer) }
	is AutomationSaid.Field -> said.line.takeUnless {
		drawsField(draft, said.at, offer) && (said.at as? SaidAt.Card)?.let { at -> scriptedAt(draft, at.key, offer) } != true
	}
	is AutomationSaid.Line, is AutomationSaid.Note, is AutomationSaid.Confirm -> said.line
}
