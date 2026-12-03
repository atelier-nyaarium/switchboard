package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.AssistantHome
import com.atelier_nyaarium.switchboard.EditStanding
import com.atelier_nyaarium.switchboard.waitingLine
import com.atelier_nyaarium.switchboard.Lookup
import com.atelier_nyaarium.switchboard.GatewayList
import com.atelier_nyaarium.switchboard.GatewayRegistry
import com.atelier_nyaarium.switchboard.ListEmpty
import com.atelier_nyaarium.switchboard.groupedView
import com.atelier_nyaarium.switchboard.listedGroups
import com.atelier_nyaarium.switchboard.openingDraft
import com.atelier_nyaarium.switchboard.proto.AssistantFieldSpec
import com.atelier_nyaarium.switchboard.proto.AssistantSource
import com.atelier_nyaarium.switchboard.proto.Automation
import com.atelier_nyaarium.switchboard.proto.AutomationCondition
import com.atelier_nyaarium.switchboard.proto.AutomationRow
import com.atelier_nyaarium.switchboard.RunState
import com.atelier_nyaarium.switchboard.runLine
import com.atelier_nyaarium.switchboard.proto.AutomationAction
import com.atelier_nyaarium.switchboard.proto.AutomationTrigger
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationPreviewResult
import com.atelier_nyaarium.switchboard.proto.ConsoleOp
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.GivenType

internal sealed interface AutomationSlot {
	data class Held(val id: String) : AutomationSlot

	data class New(
		/** Sensor to cross. */
		val sensor: String? = null,
		val expression: ExpressionStart? = null,
	) : AutomationSlot
}

/** Opens an Expression trigger. */
internal data class ExpressionStart(val source: String, val type: ExpressionType)

internal data class AutomationDraft(
	val id: String,
	val trigger: TriggerDraft,
	/** The cards, each by its key. */
	val steps: List<StepDraft>,
	val enabled: Boolean,
	val revision: Long,
	/** Survives a restart. */
	val context: EditContext,
	val original: Automation? = null,
	/** Triggers swapped away, newest first. */
	val stash: List<TriggerDraft> = emptyList(),
	/** The text open on its own page. */
	val text: TextRef? = null,
	/** Unit its numbers are typed in. */
	val display: String? = null,
	/** Its own, or a function's head; `steps` are the cards. */
	val runs: RunsHead = RunsHead.Unnamed,
	/** Function ID survives edits. */
	val newFunctionId: String? = null,
	/** The function picker is open. */
	val picking: Boolean = false,
	/** Blank uses Gateway default. */
	val retryForMin: String = "",
	val targets: Map<String, TargetDraft> = emptyMap(),
	/** Innermost page last. */
	val inside: List<String> = emptyList(),
	val script: ScriptEdit? = null,
	/** Own script mode. */
	val scripted: Boolean = false,
	/** Open script page. */
	val scriptPage: ScriptPage? = null,
	/** Blank names none. */
	val label: String = "",
) {
	fun runsDraft(): RunsDraft = runsOf(runs, steps)

	/** Same tree, edited: its script state stays. */
	fun withRuns(next: RunsDraft): AutomationDraft = headOf(next).let { (head, cards) -> copy(runs = head, steps = cards) }

	/**
	 * The one swap of its own tree for another body. Script state comes from the new cards unless
	 * `carried`, and a page open into the old tree closes.
	 */
	fun swappedRuns(next: RunsDraft, carried: ScriptEdit? = null, carriedScripted: Boolean = false): AutomationDraft {
		val (head, cards) = headOf(next)
		val script = carried ?: scriptOfCards(cards)
		return copy(
			runs = head,
			steps = cards,
			script = script,
			scripted = if (carried != null) carriedScripted else script != null,
			text = text?.takeIf { findStep(steps, it.key) == null },
			scriptPage = scriptPage?.takeIf { it.tree != null },
		)
	}

	private val event: TriggerDraft.Event? get() = trigger as? TriggerDraft.Event

	/** Blank unless an event triggers it. */
	val source: String get() = event?.source.orEmpty()

	val conditionDrafts: List<ConditionDraft> get() = event?.conditions.orEmpty()

	val conditions: List<AutomationCondition> get() = conditionDrafts.map { it.condition }

	private fun onEvent(change: (TriggerDraft.Event) -> TriggerDraft.Event): AutomationDraft =
		event?.let { copy(trigger = change(it)) } ?: this

	fun withCondition(fields: SourceFields): AutomationDraft {
		if (conditions.size >= MAX_CONDITIONS) return this
		val spec = fields.specs.firstOrNull { operatorsOf(it).isNotEmpty() } ?: return this
		val operator = operatorsOf(spec).first()
		return onEvent { it.copy(conditions = it.conditions + ConditionDraft(freshKey(), conditionOf(spec.field, operator, emptyList()))) }
	}

	fun withField(key: String, field: String, fields: SourceFields): AutomationDraft {
		val held = conditionDrafts.firstOrNull { it.key == key }?.condition ?: return this
		if (field == held.field) return this
		val was = fields.specOf(held.field)
		val now = fields.specOf(field)
		val textToText = was is AssistantFieldSpec.Text && now is AssistantFieldSpec.Text
		val operator = held.operator.takeIf { it in operatorsOf(now) } ?: operatorsOf(now).firstOrNull() ?: held.operator
		return changed(key, field = field, operator = { operator }, values = { if (textToText) it else emptyList() })
	}

	fun withoutCondition(key: String): AutomationDraft =
		onEvent { it.copy(conditions = it.conditions.filter { held -> held.key != key }) }

	fun changed(
		key: String,
		field: String? = null,
		operator: (String) -> String = { it },
		values: (List<String>) -> List<String> = { it },
	): AutomationDraft = onEvent { event ->
		event.copy(
			conditions = event.conditions.map { draft ->
				val held = draft.condition
				if (draft.key == key) draft.copy(condition = conditionOf(field ?: held.field, operator(held.operator), values(valuesOf(held)))) else draft
			},
		)
	}

	fun withSource(source: String): AutomationDraft = onEvent { it.copy(source = source, conditions = emptyList()) }

	/** A clock has no gate. */
	fun withGate(change: (GateDraft) -> GateDraft): AutomationDraft = copy(
		trigger = when (val held = trigger) {
			is TriggerDraft.Event -> held.copy(gate = change(held.gate))
			is TriggerDraft.Crossing -> held.copy(gate = change(held.gate))
			is TriggerDraft.Expression -> held.copy(gate = change(held.gate))
			is TriggerDraft.Time, is TriggerDraft.Interval -> held
		},
	)

	fun withBand(change: (BandDraft) -> BandDraft): AutomationDraft = copy(
		trigger = when (val held = trigger) {
			is TriggerDraft.Crossing -> held.copy(band = change(held.band))
			is TriggerDraft.Expression -> held.copy(band = change(held.band))
			is TriggerDraft.Event, is TriggerDraft.Time, is TriggerDraft.Interval -> held
		},
	)

	fun onExpression(change: (TriggerDraft.Expression) -> TriggerDraft.Expression): AutomationDraft =
		(trigger as? TriggerDraft.Expression)?.let { copy(trigger = change(it)) } ?: this

	/** A kind swapped away comes back as it was left. */
	fun swapped(kinds: Set<String>, fresh: () -> TriggerDraft?): AutomationDraft {
		if (trigger.kind in kinds) return this
		val next = stash.firstOrNull { it.kind in kinds } ?: fresh() ?: return this
		return copy(trigger = next, stash = listOf(trigger) + stash.filter { it.kind != trigger.kind && it.kind != next.kind })
	}

	fun onCrossing(change: (TriggerDraft.Crossing) -> TriggerDraft.Crossing): AutomationDraft =
		(trigger as? TriggerDraft.Crossing)?.let { copy(trigger = change(it)) } ?: this

	fun onTime(change: (TriggerDraft.Time) -> TriggerDraft.Time): AutomationDraft =
		(trigger as? TriggerDraft.Time)?.let { copy(trigger = change(it)) } ?: this

	fun onInterval(change: (TriggerDraft.Interval) -> TriggerDraft.Interval): AutomationDraft =
		(trigger as? TriggerDraft.Interval)?.let { copy(trigger = change(it)) } ?: this

	/** Keys span all trees. */
	fun stepAt(key: String): StepDraft? =
		findStep(steps, key) ?: targets.values.firstNotNullOfOrNull { findStep(it.steps, key) }

	fun cardsOf(function: String?): List<StepDraft>? = when (function) {
		null, functionHere(this, null) -> steps
		else -> targets[function]?.steps
	}

	/** Null selects own cards. */
	fun stepsOf(tree: String?): List<StepDraft> = if (tree == null) steps else targets[tree]?.steps.orEmpty()

	/** Null: root or missing. */
	fun treeHolding(key: String): String? = targets.values.firstOrNull { findStep(it.steps, key) != null }?.id

	private fun withTree(tree: String?, list: List<StepDraft>): AutomationDraft =
		if (tree == null) copy(steps = list) else targets[tree]?.let { copy(targets = targets + (tree to it.copy(steps = list))) } ?: this

	/** The card at `key` changed. */
	fun withStep(key: String, change: (StepDraft) -> StepDraft): AutomationDraft = copy(
		steps = replacedStep(steps, key, change),
		targets = targets.mapValues { (_, target) -> target.copy(steps = replacedStep(target.steps, key, change)) },
	)

	/** The action of the card at `key` changed. */
	fun withAction(key: String, change: (ActionDraft) -> ActionDraft): AutomationDraft =
		withStep(key) { step -> if (step is StepDraft.Action) step.copy(action = change(step.action)) else step }

	fun withSwitch(key: String, change: (StepDraft.Switch) -> StepDraft.Switch?): AutomationDraft =
		withStep(key) { step -> (step as? StepDraft.Switch)?.let(change) ?: step }

	/** Statements and calls mint function IDs. */
	fun plusStep(slot: Slot, step: StepDraft, tree: String? = null): AutomationDraft {
		val into = if (slot.parent != null) treeHolding(slot.parent) else tree
		val placed = insertedStep(stepsOf(into), slot, step) ?: return this
		if (into != null) return withTree(into, placed)
		val flat = step is StepDraft.Action && context.offer.action(step.action.kind)?.stepOnly != true
		val minted = if (flat) newFunctionId else newFunctionId ?: freshFunctionId()
		return copy(steps = placed, newFunctionId = minted)
	}

	/** A named result needs a function. */
	fun withResult(key: String, name: String): AutomationDraft =
		withStep(key) { step -> (step as? StepDraft.Action)?.copy(result = name) ?: step }
			.let { if (name.isBlank()) it else it.copy(newFunctionId = it.newFunctionId ?: freshFunctionId()) }

	fun plusAction(action: ActionDraft): AutomationDraft = plusStep(Slot(null, null, steps.size), StepDraft.Action(freshKey(), action))

	fun minusStep(key: String): AutomationDraft = copy(
		steps = removedStep(steps, key),
		targets = targets.mapValues { (_, target) -> target.copy(steps = removedStep(target.steps, key)) },
	)

	fun plusElseIf(head: String): AutomationDraft {
		val tree = treeHolding(head)
		return withElseIf(stepsOf(tree), head)?.let { withTree(tree, it) } ?: this
	}

	fun minusLink(link: String): AutomationDraft {
		val tree = treeHolding(link)
		return withTree(tree, withoutLink(stepsOf(tree), link))
	}

	fun movedTo(key: String, slot: Slot): AutomationDraft {
		val tree = treeHolding(key)
		return movedStep(stepsOf(tree), key, slot)?.let { withTree(tree, it) } ?: this
	}

	fun builtTrigger(offer: AutomationOffer): AutomationTrigger? {
		val built = triggerOf(trigger, offer, display) ?: return null
		val unfit = built is AutomationTrigger.Event && built.conditions.any { condition ->
			valuesOf(condition).let { values -> values.size > MAX_VALUES || values.any { it.length > MAX_VALUE_LEN } }
		}
		return built.takeUnless { unfit }
	}

	/** Null while the trigger or an action cannot be saved. */
	fun toAutomation(offer: AutomationOffer): Automation? {
		val built = builtTrigger(offer) ?: return null
		val actions = steps.map { (it as? StepDraft.Action)?.action ?: return null }
		if (actions.isEmpty() || actions.any { actionIssue(it, offer) != null }) return null
		val written = actions.map { actionOf(it, offer) ?: return null }
		return automationOf(built, written)
	}

	/** Null for invalid settings. */
	fun automationOf(trigger: AutomationTrigger, actions: List<AutomationAction>): Automation? {
		if (settingsIssue(this) != null) return null
		return Automation(
			label = savedLabel(),
			enabled = enabled,
			trigger = trigger,
			actions = actions,
			retryForMin = savedRetry(),
		)
	}

	/** Saved label. */
	private fun savedLabel(): String? = label.trim().takeIf { it.isNotEmpty() }

	/** Parsed retry. */
	private fun savedRetry(): Long? = retryForMin.trim().toLongOrNull()

	fun changedFrom(opened: AutomationDraft): Boolean =
		!sameTrigger(trigger, opened.trigger) ||
			unkeyed(steps) != unkeyed(opened.steps) ||
			enabled != opened.enabled ||
			runs != opened.runs ||
			savedRetry() != opened.savedRetry() ||
			savedLabel() != opened.savedLabel() ||
			script?.unread() == true ||
			targets.values.any { it.holdsWork() }
}

/** Crossing of the sensor's first number. */
private fun sensorTrigger(device: String, offer: AutomationOffer, zone: String): TriggerDraft? {
	val read = offer.copy(numbers = offer.numbers.filter { it.device == device })
	if (!offersChoice(read, TriggerChoice.CROSSING, sources = false)) return null
	return freshTrigger(TriggerChoice.CROSSING, read, null, zone)
}

/** Null when nothing starts. */
internal fun newAutomationDraft(
	context: EditContext,
	zone: String = "",
	sensor: String? = null,
	display: String? = null,
	expression: ExpressionStart? = null,
): AutomationDraft? {
	val offer = context.offer
	val sources = context.sources
	val firstSource = sources.firstOrNull { it.triggers }?.id
	val trigger = when {
		expression != null ->
			TriggerDraft.Expression(expression.source, expression.type).takeIf { offersChoice(offer, TriggerChoice.EXPRESSION, sources = false) }
		sensor != null -> sensorTrigger(sensor, offer, zone)
		else ->
			TriggerChoice.entries
				.filter { offersChoice(offer, it, firstSource != null) }
				.firstNotNullOfOrNull { freshTrigger(it, offer, firstSource, zone) }
	} ?: return null
	val action = addableActions(offer, emptyList()).firstNotNullOfOrNull { freshAction(it.kind, offer) } ?: return null
	return AutomationDraft(
		id = "auto-${java.util.UUID.randomUUID()}",
		trigger = trigger,
		steps = listOf(StepDraft.Action(freshKey(), action)),
		enabled = true,
		revision = 0L,
		context = context,
		display = display,
	)
}

/** Null draws a spinner. */
internal fun unopenedLine(slot: AutomationSlot, standing: EditStanding): String? = when {
	standing != EditStanding.READY -> waitingLine(standing)
	slot is AutomationSlot.New -> "This Gateway has nothing an automation could start from."
	else -> "This app cannot edit this automation."
}

/** Null for a trigger the editor does not draw. */
internal fun automationDraftOf(row: AutomationRow, context: EditContext, display: String? = null): AutomationDraft? {
	val offer = context.offer
	val trigger = triggerDraftOf(row.automation.trigger, offer, display) ?: return null
	val draft = AutomationDraft(
		id = row.id,
		trigger = trigger,
		steps = written(row.automation).map { action -> StepDraft.Action(freshKey(), actionDraftOf(action, offer)) },
		enabled = row.automation.enabled,
		revision = row.revision,
		context = context,
		original = row.automation,
		display = display,
		retryForMin = row.automation.retryForMin?.toString().orEmpty(),
		label = row.automation.label.orEmpty(),
	)
	// Functions only where served.
	val functions = offer.functions ?: return draft
	return draft.swappedRuns(runsDraftOf(row.id, row.automation, functions.rows, offer))
}

/** The draft's source's fields. */
internal fun fieldsOf(draft: AutomationDraft, sources: List<AssistantSource>): SourceFields =
	SourceFields(sources.find { it.id == draft.source }?.fieldSpecs.orEmpty())

/** Wire parse only. */
internal fun fittingAutomation(draft: AutomationDraft, offer: AutomationOffer): Automation? = draft.toAutomation(offer)

/** What its trigger gives a function. */
internal fun givenOf(draft: AutomationDraft, fields: SourceFields): TriggerGiven {
	val trigger = draft.trigger
	val type = (trigger as? TriggerDraft.Expression)?.let { if (it.type == ExpressionType.NUMBER) GivenType.NUMBER else GivenType.TEXT }
	val given = triggerGiven(trigger.kind, fieldType = type, eventFields = fields.specs.map { it.field })
	val lacked = variablesLacked(trigger)
	return given.copy(variables = given.variables.filterNot { it.name in lacked })
}

/** A crossing's measure; null otherwise. */
internal fun measureOf(draft: AutomationDraft): String? = (draft.trigger as? TriggerDraft.Crossing)?.measure?.takeIf { it.isNotBlank() }

internal fun draftRunsIssue(draft: AutomationDraft, fields: SourceFields, offer: AutomationOffer): RunsIssue? {
	if (offer.functions == null) return null
	runsIssue(draft.runsDraft(), draft.id, givenOf(draft, fields), offer)?.let { return it }
	return sentTargets(draft, offer).firstOrNull { targetIssue(it, offer) != null }?.let { RunsIssue.InTarget(it.name) }
}

/** The save op; null when unservable or unwritable. */
internal fun functionSaveOf(
	draft: AutomationDraft,
	fields: SourceFields,
	offer: AutomationOffer,
	confirmed: Boolean,
): ConsoleOp.AutomationSave? {
	if (offer.functions == null) return null
	val built = draft.builtTrigger(offer) ?: return null
	if (draftRunsIssue(draft, fields, offer) != null) return null
	return saveOpOf(draft.id, draft.revision, draft.runsDraft(), offer, confirmed, draft.newFunctionId, sentTargets(draft, offer), targetParamsOf(draft, offer)) { actions ->
		draft.automationOf(built, actions)
	}
}

private val RETRY_FOR = Protocol.Wire.RETRY_FOR_MIN_MIN..Protocol.Wire.RETRY_FOR_MIN_MAX

internal fun settingsIssue(draft: AutomationDraft): String? {
	val typed = draft.retryForMin.trim()
	if (typed.isEmpty()) return null
	return "Retry for is ${RETRY_FOR.first} to ${RETRY_FOR.last} minutes".takeIf { typed.toIntOrNull() !in RETRY_FOR }
}

/** A function id as the editor mints one. */
internal fun freshFunctionId(): String = "fn-${java.util.UUID.randomUUID()}"

/** The trigger a preview asks about; null while it could not be saved here. */
internal fun askedTrigger(
	draft: AutomationDraft,
	fields: SourceFields,
	sources: List<AssistantSource>,
	offer: AutomationOffer,
): AutomationTrigger? =
	draft.builtTrigger(offer)?.takeIf {
		triggerOffered(draft, sources, offer) && draft.conditions.all(fields::fits)
	}

/** The trigger's own preview. */
internal fun previewTrigger(
	draft: AutomationDraft,
	fields: SourceFields,
	sources: List<AssistantSource>,
	offer: AutomationOffer,
): AutomationTrigger? = when (val trigger = draft.trigger) {
	is TriggerDraft.Expression -> expressionAsk(trigger, offer)
	is TriggerDraft.Event, is TriggerDraft.Crossing, is TriggerDraft.Time, is TriggerDraft.Interval -> askedTrigger(draft, fields, sources, offer)
}

internal fun openedDraft(
	slot: AutomationSlot,
	held: Lookup<AutomationRow>?,
	context: EditContext,
	display: String? = null,
	zone: String = "",
): AutomationDraft? = when (slot) {
	is AutomationSlot.Held ->
		openingDraft(held, { null }) { row -> row.takeIf { editable(it, context.offer) }?.let { automationDraftOf(it, context, display) } }
	is AutomationSlot.New -> newAutomationDraft(context, zone, slot.sensor, display, slot.expression)
}

/** Held source stays first. */
internal fun sourceChoices(sources: List<AssistantSource>, held: String): List<String> {
	val offered = sources.filter { it.triggers }.map { it.id }
	return if (held.isBlank() || held in offered) offered else listOf(held) + offered
}

internal data class AutomationEditing(val edit: Boolean, val save: Boolean, val delete: Boolean)

/** An unfit draft stays editable. */
internal fun automationEditing(
	slot: AutomationSlot,
	draft: AutomationDraft,
	fields: SourceFields,
	offered: Boolean,
	busy: Boolean,
	gone: Boolean,
	offer: AutomationOffer,
	checkSaid: AutomationSaid? = null,
	said: AutomationSaid? = null,
): AutomationEditing {
	val standing = !busy && !gone
	val edit = standing && !holdsUnserved(draft.steps, offer)
	return AutomationEditing(
		edit = edit,
		save = edit && offered && !scriptPending(draft, offer) && !errorsRefused(draft, offer) &&
			saveAllowedAfterCheck(checkSaid, said, draft, offer) && if (offer.functions != null) {
			functionSaveOf(draft, fields, offer, confirmed = false) != null
		} else {
			fittingAutomation(draft, offer) != null
		},
		delete = standing && slot is AutomationSlot.Held,
	)
}

internal fun runOffered(slot: AutomationSlot, gone: Boolean, draft: AutomationDraft, opened: AutomationDraft, busy: Boolean, state: RunState?): Boolean =
	slot is AutomationSlot.Held && !gone && !busy && state != RunState.Asking && !draft.changedFrom(opened)

internal fun runShown(state: RunState?, opening: Long): String? = when (state) {
	null -> null
	RunState.Asking -> "Starting"
	is RunState.Said -> runLine(state.ran).takeIf { state.opening == opening }
}

/** An event needs its source; other kinds need the Gateway to hold them. */
internal fun triggerOffered(draft: AutomationDraft, sources: List<AssistantSource>, offer: AutomationOffer): Boolean =
	when (val trigger = draft.trigger) {
		is TriggerDraft.Event -> sources.any { it.id == trigger.source && it.triggers }
		else -> offer.holds(trigger.kind)
	}


internal data class AutomationGroup(
	val gatewayId: String,
	val assistant: Boolean,
	val rows: List<AutomationRow>,
	val context: AutomationContext,
)

internal fun automationGroups(registry: GatewayRegistry, home: AssistantHome): List<AutomationGroup> =
	registry.gateways
		.listedGroups { it.automations }
		.map {
			val context = automationContext(registry, home, it.gatewayId)
			AutomationGroup(it.gatewayId, placedOn(home) == it.gatewayId, it.rows, context)
		}
		.sortedByDescending { it.assistant }

/** Gateways with a run in flight. */
internal fun runningOn(groups: List<AutomationGroup>): List<String> =
	groups.filter { group -> group.rows.any { it.lastRun?.running == true } }.map { it.gatewayId }

private fun placedOn(home: AssistantHome): String? = when (home) {
	AssistantHome.Unread -> null
	is AssistantHome.Read -> home.record?.gatewayId
}

/** Null while a group is drawn; the home's build outranks the rest. */
internal fun automationsEmpty(registry: GatewayRegistry, home: String?): ListEmpty? {
	val empty = groupedView(registry, registry.gateways) { it.automations }.empty ?: return null
	val notServed = home != null && registry.entry(home)?.automations == GatewayList.NotServed
	return if (registry.loaded && notServed) ListEmpty.NotServed(listOf(home!!)) else empty
}

/** Needs a trigger the Gateway holds; undrawable actions stay. */
internal fun editable(row: AutomationRow, offer: AutomationOffer): Boolean {
	val trigger = triggerDraftOf(row.automation.trigger, offer, null) ?: return false
	return offer.holds(trigger.kind)
}

/** A clock's next slot outranks its last run. */
internal fun ranText(row: AutomationRow, ago: (Long) -> String, until: (Long) -> String = { "soon" }): String =
	row.nextRunAt?.let { "Next ${until(it)}" } ?: row.lastRanAt?.let { "Ran ${ago(it)}" } ?: "Never ran"

internal fun usesText(count: Int): String = when (count) {
	0 -> "No automation uses this source"
	1 -> "1 automation uses this source"
	else -> "$count automations use this source"
}

/** "reason, type, repository". */
internal fun producesText(specs: List<AssistantFieldSpec>): String =
	specs.joinToString(", ") { spec -> spec.label.replaceFirstChar { it.lowercase() } }

/** Null for no recent events. */
internal fun previewHead(preview: ConsoleAutomationPreviewResult): String? =
	if (preview.of == 0L) null else "Would have matched ${preview.matched} of the last ${preview.of}"
