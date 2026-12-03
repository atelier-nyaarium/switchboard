package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.ValueLine
import com.atelier_nyaarium.switchboard.ValueType
import com.atelier_nyaarium.switchboard.displayedUnit
import com.atelier_nyaarium.switchboard.valueTypeNamed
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
import com.atelier_nyaarium.switchboard.proto.AutomationExpressionPreview
import com.atelier_nyaarium.switchboard.proto.AutomationTrigger
import com.atelier_nyaarium.switchboard.proto.AutomationTriggerVariable
import com.atelier_nyaarium.switchboard.proto.ConsoleOp
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationPreviewResult
import com.atelier_nyaarium.switchboard.proto.ExpressionBand
import com.atelier_nyaarium.switchboard.proto.FieldTypes
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.CrossingDirection
import com.atelier_nyaarium.switchboard.roundTo
import com.atelier_nyaarium.switchboard.suffixOf
import com.atelier_nyaarium.switchboard.toDisplay

internal const val TRIGGER_EVENT = "event"
internal const val TRIGGER_CROSSING = "crossing"
internal const val TRIGGER_EXPRESSION = "expression"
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

/** A trigger kind and the variables its texts may use. */
internal data class TriggerOffer(val kind: String, val variables: List<AutomationTriggerVariable>)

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
	/** Null while unread. */
	val connections: List<CallConnection>? = null,
) {
	val offersHold: Boolean get() = gate?.hold == true
	val offersQuiet: Boolean get() = gate?.quiet == true

	fun action(kind: String): ActionOffer? = actions.find { it.kind == kind }

	fun holds(kind: String): Boolean = triggers.any { it.kind == kind }

	fun variables(kind: String): List<AutomationTriggerVariable> = triggers.find { it.kind == kind }?.variables.orEmpty()

	fun number(device: String, measure: String): NumberOffer? = numbers.find { it.device == device && it.measure == measure }

	fun confirms(kind: String): Boolean = actions.any { it.kind == kind && it.confirm }

	fun labelOf(kind: String): String = actions.find { it.kind == kind }?.label ?: kind

	/** A statement's label, else an action's. */
	fun statementLabel(kind: String): String = functions?.served?.statements?.firstOrNull { it.kind == kind }?.label ?: labelOf(kind)
}

/** An MCP connection a call can name. */
internal data class CallConnection(val id: String, val name: String)

/** `functions` from the same listing as `serves`. */
internal fun offerOf(serves: AutomationServes, away: Boolean, functions: List<AutomationFunctionRow>? = null): AutomationOffer =
	AutomationOffer(
		triggers = serves.triggers.map { TriggerOffer(it.kind, it.variables.orEmpty()) },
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
	if (number.device != device || number.measure != measure) return picked.copy(band = band.copy(threshold = "", deadZone = FRESH_DEAD_ZONE))
	val stored = parseDecimal(band.threshold.trim())
	val width = parseDecimal(band.deadZone.trim())
	return picked.copy(
		band = band.copy(
			threshold = stored?.let { typedOf(it, number.unit, number.decimals, display) } ?: band.threshold,
			deadZone = width?.let { typedWidthOf(it, number.unit, number.decimals, display) } ?: band.deadZone,
		),
	)
}

/** Hold, cool-down and quiet period, in minutes as typed. */
internal data class GateDraft(
	/** Zero or blank: none. */
	val holdMin: String = UNSET_MIN,
	val coolDownMin: String = UNSET_MIN,
	/** Zero or blank: none. */
	val quietMin: String = UNSET_MIN,
)

internal enum class GateKind(val holds: Boolean, val coolDownRequired: Boolean) {
	/** No hold. */
	EVENT(holds = false, coolDownRequired = false),
	WATCHED(holds = true, coolDownRequired = true),
}

internal data class GateSec(val holdSec: Long?, val coolDownSec: Long?, val quietSec: Long?)

internal fun gateDraftOf(holdSec: Long?, coolDownSec: Long?, quietSec: Long?): GateDraft =
	GateDraft(minutesTyped(holdSec), minutesTyped(coolDownSec), minutesTyped(quietSec))

internal fun gateIssue(gate: GateDraft, kind: GateKind): String? = when {
	(kind.coolDownRequired || gate.coolDownMin.isNotBlank()) && coolDownSecOf(gate.coolDownMin) == null ->
		"The cool-down is 0 to $MAX_COOL_DOWN_MIN minutes"
	kind.holds && gate.holdMin.isNotBlank() && holdSecOf(gate.holdMin) == null -> "The hold is 0 to $MAX_HOLD_MIN minutes"
	gate.quietMin.isNotBlank() && coolDownSecOf(gate.quietMin) == null -> "The quiet period is 0 to $MAX_COOL_DOWN_MIN minutes"
	!quietFits(minutesOf(gate.coolDownMin), minutesOf(gate.quietMin)) -> QUIET_ISSUE
	else -> null
}

/** Null while `gateIssue` names a reason. */
internal fun gateSecOf(gate: GateDraft, kind: GateKind): GateSec? {
	if (gateIssue(gate, kind) != null) return null
	val coolDown = if (kind.coolDownRequired) coolDownSecOf(gate.coolDownMin) ?: return null else minutesOf(gate.coolDownMin)
	return GateSec(holdSec = if (kind.holds) holdOf(gate.holdMin) else null, coolDownSec = coolDown, quietSec = minutesOf(gate.quietMin))
}

/** Blank and unset compare equal. */
internal fun unkeyedGate(gate: GateDraft, kind: GateKind): GateDraft = gate.copy(
	holdMin = gate.holdMin.ifBlank { UNSET_MIN },
	coolDownMin = if (kind.coolDownRequired) gate.coolDownMin else gate.coolDownMin.ifBlank { UNSET_MIN },
	quietMin = gate.quietMin.ifBlank { UNSET_MIN },
)

internal data class BandDraft(val direction: String, val threshold: String, val deadZone: String)

internal fun bandIssue(band: BandDraft): String? = when {
	parseDecimal(band.threshold.trim()) == null -> "The threshold is not a number"
	(parseDecimal(band.deadZone.trim()) ?: -1.0) < 0 -> "The dead zone is zero or more"
	else -> null
}

/** Null while unparsed. */
private fun bandNumbers(band: BandDraft): Pair<Double, Double>? {
	val threshold = parseDecimal(band.threshold.trim()) ?: return null
	val width = parseDecimal(band.deadZone.trim()) ?: return null
	return threshold to width
}

/** Treats a blank threshold as 0. */
private fun bandHinted(band: BandDraft): BandDraft = if (band.threshold.isBlank()) band.copy(threshold = "0") else band

internal enum class ExpressionType(val wire: String, val label: String) {
	BOOLEAN("boolean", "Boolean"),
	NUMBER("number", "Number"),
}

private val FRESH_EXPRESSION_BAND = BandDraft(CrossingDirection.ABOVE.wire, "", "0")

private const val THRESHOLD_NAME = "threshold"

private fun sourceTooLong(trigger: TriggerDraft.Expression): Boolean = trigger.source.length > Protocol.Wire.TRIGGER_SOURCE_MAX

/** Variables its kind lists but it lacks. */
internal fun variablesLacked(trigger: TriggerDraft): Set<String> =
	if (trigger is TriggerDraft.Expression && trigger.type == ExpressionType.BOOLEAN) setOf(THRESHOLD_NAME) else emptySet()

/** The served variables this trigger gives. */
internal fun triggerVariables(offer: AutomationOffer, trigger: TriggerDraft): List<AutomationTriggerVariable> {
	val lacked = variablesLacked(trigger)
	return offer.variables(trigger.kind).filterNot { it.name in lacked }
}

/** Lossless number text. */
private fun plainTyped(value: Double): String = java.math.BigDecimal(value.toString()).stripTrailingZeros().toPlainString()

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
		/** Its hold unused. */
		val gate: GateDraft = GateDraft(),
	) : TriggerDraft {
		override val kind get() = TRIGGER_EVENT
	}

	data class Crossing(
		val device: String,
		val measure: String,
		val band: BandDraft,
		val gate: GateDraft,
		/** Stored unit. */
		val unit: String?,
	) : TriggerDraft {
		override val kind get() = TRIGGER_CROSSING
	}

	data class Expression(
		val source: String,
		val type: ExpressionType,
		/** Kept, unused for a Boolean. */
		val band: BandDraft = FRESH_EXPRESSION_BAND,
		val gate: GateDraft = GateDraft(),
	) : TriggerDraft {
		override val kind get() = TRIGGER_EXPRESSION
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
	EXPRESSION("Expression", setOf(TRIGGER_EXPRESSION)),
	SCHEDULE("Schedule", setOf(TRIGGER_TIME, TRIGGER_INTERVAL)),
}

internal fun choiceOf(trigger: TriggerDraft): TriggerChoice = TriggerChoice.entries.first { trigger.kind in it.kinds }

internal fun offersChoice(offer: AutomationOffer, choice: TriggerChoice, sources: Boolean): Boolean = when (choice) {
	TriggerChoice.EVENT -> offer.holds(TRIGGER_EVENT) && sources && !offer.away
	TriggerChoice.CROSSING -> offer.holds(TRIGGER_CROSSING) && offer.numbers.isNotEmpty()
	TriggerChoice.EXPRESSION -> offer.holds(TRIGGER_EXPRESSION)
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
internal fun quietRefused(gate: GateDraft): Boolean {
	if (gate.quietMin.isBlank()) return false
	val quiet = coolDownSecOf(gate.quietMin) ?: return false
	val coolDown = if (gate.coolDownMin.isBlank()) 0L else coolDownSecOf(gate.coolDownMin) ?: return false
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
		gateDraftOf(null, trigger.coolDownSec, trigger.quietSec),
	)
	is AutomationTrigger.Crossing -> {
		val number = offer.number(trigger.device, trigger.measure)
		val decimals = number?.decimals ?: 1
		TriggerDraft.Crossing(
			device = trigger.device,
			measure = trigger.measure,
			band = BandDraft(
				direction = trigger.direction,
				threshold = if (number == null) rawTyped(trigger.threshold) else typedOf(trigger.threshold, number.unit, decimals, display),
				deadZone = if (number == null) rawTyped(trigger.deadZone) else typedWidthOf(trigger.deadZone, number.unit, decimals, display),
			),
			gate = gateDraftOf(trigger.holdSec, trigger.coolDownSec, trigger.quietSec),
			unit = number?.unit,
		)
	}
	is AutomationTrigger.Expression -> ExpressionType.entries.find { it.wire == trigger.type }?.let { type ->
		TriggerDraft.Expression(
			source = trigger.source,
			type = type,
			band = trigger.band?.let { BandDraft(it.direction, plainTyped(it.threshold), plainTyped(it.deadZone)) } ?: FRESH_EXPRESSION_BAND,
			gate = gateDraftOf(trigger.holdSec, trigger.coolDownSec, trigger.quietSec),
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
		gate = unkeyedGate(trigger.gate, GateKind.EVENT),
	)
	is TriggerDraft.Crossing -> trigger.copy(gate = unkeyedGate(trigger.gate, GateKind.WATCHED))
	is TriggerDraft.Expression -> trigger.copy(
		band = if (trigger.type == ExpressionType.NUMBER) trigger.band else FRESH_EXPRESSION_BAND,
		gate = unkeyedGate(trigger.gate, GateKind.WATCHED),
	)
	is TriggerDraft.Time, is TriggerDraft.Interval -> trigger
}

/** An expression's type follows its source. */
internal fun sameTrigger(held: TriggerDraft, opened: TriggerDraft): Boolean {
	val typed = if (held is TriggerDraft.Expression && opened is TriggerDraft.Expression) opened.copy(type = held.type) else opened
	return unkeyed(held) == unkeyed(typed)
}

/** An event's time fields alone. */
internal fun eventTimesIssue(event: TriggerDraft.Event): String? = gateIssue(event.gate, GateKind.EVENT)

internal fun triggerIssue(trigger: TriggerDraft, offer: AutomationOffer): String? = when (trigger) {
	is TriggerDraft.Event -> when {
		trigger.source.isBlank() -> "Pick a source"
		trigger.conditions.size > MAX_CONDITIONS -> "Too many conditions"
		else -> eventTimesIssue(trigger)
	}
	is TriggerDraft.Crossing -> when {
		offer.number(trigger.device, trigger.measure) == null -> "Pick a reading"
		else -> bandIssue(trigger.band) ?: gateIssue(trigger.gate, GateKind.WATCHED)
	}
	is TriggerDraft.Expression -> when {
		trigger.source.isBlank() -> "Type an expression"
		sourceTooLong(trigger) -> "Expression is too long: max ${Protocol.Wire.TRIGGER_SOURCE_MAX}"
		trigger.type == ExpressionType.NUMBER && bandIssue(trigger.band) != null -> bandIssue(trigger.band)
		else -> gateIssue(trigger.gate, GateKind.WATCHED)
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
	is TriggerDraft.Crossing -> triggerIssue(trigger.copy(band = bandHinted(trigger.band)), offer)
	is TriggerDraft.Expression -> triggerIssue(trigger.copy(source = trigger.source.ifBlank { "0" }, band = bandHinted(trigger.band)), offer)
	is TriggerDraft.Interval -> if (trigger.every.isBlank()) null else triggerIssue(trigger, offer)
	is TriggerDraft.Event, is TriggerDraft.Time -> triggerIssue(trigger, offer)
}

/** Null while `triggerIssue` names a reason. */
internal fun triggerOf(trigger: TriggerDraft, offer: AutomationOffer, display: String?): AutomationTrigger? {
	if (triggerIssue(trigger, offer) != null) return null
	return when (trigger) {
		is TriggerDraft.Event -> {
			val gate = gateSecOf(trigger.gate, GateKind.EVENT) ?: return null
			AutomationTrigger.Event(
				source = trigger.source,
				conditions = trigger.conditions.map { (_, held) -> conditionOf(held.field, held.operator, valuesOf(held)) },
				coolDownSec = gate.coolDownSec,
				quietSec = gate.quietSec,
			)
		}
		is TriggerDraft.Crossing -> {
			val (typed, width) = bandNumbers(trigger.band) ?: return null
			val gate = gateSecOf(trigger.gate, GateKind.WATCHED) ?: return null
			val unit = trigger.unit
			AutomationTrigger.Crossing(
				device = trigger.device,
				measure = trigger.measure,
				direction = trigger.band.direction,
				threshold = if (unit != null && display != null) fromDisplay(typed, unit, display) else typed,
				deadZone = roundTo(width / scaleOf(unit, display), FieldTypes.CONVERTED_DECIMALS),
				holdSec = gate.holdSec,
				coolDownSec = gate.coolDownSec ?: return null,
				quietSec = gate.quietSec,
			)
		}
		is TriggerDraft.Expression -> {
			val gate = gateSecOf(trigger.gate, GateKind.WATCHED) ?: return null
			val band = when (trigger.type) {
				ExpressionType.BOOLEAN -> null
				ExpressionType.NUMBER -> bandNumbers(trigger.band)?.let { (threshold, width) -> ExpressionBand(trigger.band.direction, threshold, width) }
					?: return null
			}
			AutomationTrigger.Expression(
				source = trigger.source,
				type = trigger.type.wire,
				band = band,
				coolDownSec = gate.coolDownSec ?: return null,
				holdSec = gate.holdSec,
				quietSec = gate.quietSec,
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
		TriggerDraft.Crossing(it.device, it.measure, BandDraft("below", "", FRESH_DEAD_ZONE), GateDraft(coolDownMin = "10"), it.unit)
	}
	TriggerChoice.EXPRESSION -> TriggerDraft.Expression("", ExpressionType.BOOLEAN)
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

	data class Filled(val text: String) : TextPreview {
		/** A template fills to text. */
		val line: ValueLine get() = ValueLine("", text, ValueType.TEXT)
	}

	data class Refused(val line: String, val start: Int, val end: Int) : TextPreview
}

internal fun hasPlaceholder(text: String): Boolean = lexConsoleText(text).any { it is ConsoleStringPart.Placeholder }

/** Null without a placeholder. */
internal fun previewText(text: String): String? = text.takeIf(::hasPlaceholder)

internal data class PreviewRead(
	val answer: ConsoleAutomationPreviewResult? = null,
	val failed: Boolean = false,
	val asked: ConsoleOp.AutomationPreview? = null,
)

/** An expression's current value or issue. */
internal sealed interface ExpressionSaid {
	data class Value(val line: ValueLine, val mismatch: String?) : ExpressionSaid

	data class Issue(val line: String, val start: Int, val end: Int) : ExpressionSaid
}

/** The trigger to preview. */
internal fun expressionAsk(trigger: TriggerDraft.Expression, offer: AutomationOffer): AutomationTrigger.Expression? {
	if (trigger.source.isBlank() || sourceTooLong(trigger) || !offer.holds(TRIGGER_EXPRESSION)) return null
	val (threshold, width) = bandNumbers(trigger.band) ?: (0.0 to 0.0)
	return triggerOf(trigger, offer, null) as? AutomationTrigger.Expression ?: AutomationTrigger.Expression(
		source = trigger.source,
		type = trigger.type.wire,
		band = ExpressionBand(trigger.band.direction, threshold, width).takeIf { trigger.type == ExpressionType.NUMBER },
		coolDownSec = 0L,
	)
}

/** Null until an answer for this source. */
private fun expressionRead(trigger: TriggerDraft.Expression, read: PreviewRead): AutomationExpressionPreview? {
	val asked = read.asked?.trigger as? AutomationTrigger.Expression
	return read.answer?.expression.takeIf { asked?.source == trigger.source && !read.failed }
}

/** The evaluated type; any other keeps the held one. */
internal fun withReadType(trigger: TriggerDraft.Expression, read: PreviewRead): TriggerDraft.Expression {
	val got = expressionRead(trigger, read)?.takeIf { it.issue == null }?.type
	return trigger.copy(type = ExpressionType.entries.find { it.label == got } ?: trigger.type)
}

/** An expression's own answer outlives its other fields' edits. */
internal fun readKept(read: PreviewRead, ask: ConsoleOp.AutomationPreview?): PreviewRead {
	val source = (ask?.trigger as? AutomationTrigger.Expression)?.source
	val kept = source != null && source == (read.asked?.trigger as? AutomationTrigger.Expression)?.source &&
		ask.text == null && read.asked.text == null && ask.condition == null && read.asked.condition == null
	return if (kept) read else PreviewRead()
}

internal fun expressionSaidOf(trigger: TriggerDraft.Expression, read: PreviewRead): ExpressionSaid? {
	val answer = expressionRead(trigger, read) ?: return null
	answer.issue?.let { return ExpressionSaid.Issue(issueText(it.message), it.start.toInt(), it.end.toInt()) }
	val shown = answer.shown ?: return null
	val got = answer.type
	val line = ValueLine("Evaluates to: ", shown, valueTypeNamed(got), got?.let { " ($it)" }.orEmpty())
	val types = ExpressionType.entries.map { it.label }
	val mismatch = "Type mismatch: expected ${types.joinToString(" or ")}, got $got".takeIf { got != null && got !in types }
	return ExpressionSaid.Value(line, mismatch)
}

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
		variables = variables?.takeIf { it.isNotEmpty() },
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
		is StepDraft.Loop -> when (at.param) {
			CONDITION -> step.condition.orEmpty()
			LIST -> step.list.orEmpty()
			NAME -> step.name.orEmpty()
			INIT -> step.init?.text.orEmpty()
			INCREMENT -> step.increment?.text.orEmpty()
			else -> ""
		}
		is StepDraft.Try, is StepDraft.Return, is StepDraft.Comment, is StepDraft.Parallel, is StepDraft.ScriptOnly, is StepDraft.Break,
		is StepDraft.Continue, null -> ""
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
		is StepDraft.Loop -> at.param in setOf(CONDITION, LIST, NAME, INIT, INCREMENT)
		is StepDraft.If, is StepDraft.Try, is StepDraft.Switch, is StepDraft.Wait, is StepDraft.Return, is StepDraft.Comment,
		is StepDraft.Parallel, is StepDraft.ScriptOnly, is StepDraft.Break, is StepDraft.Continue, null -> false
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
