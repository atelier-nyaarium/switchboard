package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.ChangedFunction
import com.atelier_nyaarium.switchboard.proto.AutomationFunction
import com.atelier_nyaarium.switchboard.proto.AutomationFunctionRow
import com.atelier_nyaarium.switchboard.proto.FunctionParam

internal data class TargetDraft(
	val id: String,
	/** `0` means new. */
	val base: Long,
	val name: String,
	val params: List<FunctionParamDraft>,
	val steps: List<StepDraft>,
	val original: AutomationFunction?,
	/** Opened cards without keys. */
	val opened: List<StepDraft>,
	val script: ScriptEdit? = null,
	/** Shown as script. */
	val scripted: Boolean = false,
) {
	fun edited(): Boolean = base == 0L || unkeyed(steps) != opened || script?.unread() == true

	/** A re-read of its row would drop it. */
	fun heldOverRow(): Boolean = edited() || script?.typed() == true

	/** An empty new one holds none. */
	fun holdsWork(): Boolean = edited() && !(base == 0L && steps.isEmpty())
}

/** Changes when an answer, not typing, replaces bodies. */
internal fun mirrorKey(draft: AutomationDraft): Any =
	Triple(draft.revision, (draft.runsDraft() as? RunsDraft.Pointing)?.base, draft.targets.mapValues { it.value.base })

/** Functions run, script-only cards included. */
internal fun runTargets(steps: List<StepDraft>): List<String> = everyStep(steps).flatMap { step ->
	when (step) {
		is StepDraft.RunFunction -> listOf(step.function)
		is StepDraft.ScriptOnly -> functionsRunIn(listOf(step.step))
		is StepDraft.Action, is StepDraft.If, is StepDraft.Try, is StepDraft.Switch, is StepDraft.Wait, is StepDraft.Return,
		is StepDraft.Comment, is StepDraft.Variable, is StepDraft.Parallel, is StepDraft.Start, is StepDraft.Await, is StepDraft.Throw,
		is StepDraft.Loop, is StepDraft.Break, is StepDraft.Continue -> emptyList()
	}
}.filter { it.isNotBlank() }

/** The one target reader. */
internal sealed interface FunctionSource {
	val params: List<FunctionParam>
	val runs: List<String>

	/** Own cards, or an edited target's. */
	data class Cards(override val params: List<FunctionParam>, val steps: List<StepDraft>, val target: TargetDraft?) : FunctionSource {
		override val runs get() = runTargets(steps)
	}

	/** Else the listed row; never an untouched copy. */
	data class Listed(val row: AutomationFunctionRow) : FunctionSource {
		override val params get() = row.function.params
		override val runs get() = functionsRunBy(row.function)
	}
}

internal fun functionSource(draft: AutomationDraft, offer: AutomationOffer, id: String): FunctionSource? {
	if (id == functionHere(draft, null)) {
		val params = (draft.runs as? RunsHead.Points)?.pointing?.params?.map { it.param }.orEmpty()
		return FunctionSource.Cards(params, draft.steps, null)
	}
	draft.targets[id]?.takeIf { it.edited() }?.let { return FunctionSource.Cards(it.params.map { value -> value.param }, it.steps, it) }
	return offer.functions?.row(id)?.let(FunctionSource::Listed)
}

/** Starts included. */
internal fun AutomationDraft.reached(starts: Collection<String>, offer: AutomationOffer): Set<String> =
	reachOver(starts) { id -> functionSource(this, offer, id)?.runs.orEmpty() }

/** Edited targets the automation still reaches. */
internal fun sentTargets(draft: AutomationDraft, offer: AutomationOffer): List<TargetDraft> {
	val reached = draft.reachedTargets(offer)
	return draft.targets.values.filter { it.id in reached && it.edited() }
}

internal fun targetParamsOf(draft: AutomationDraft, offer: AutomationOffer): TargetParams = { id -> functionSource(draft, offer, id)?.params }

/** Edited targets a save leaves behind. */
internal fun droppedEdits(draft: AutomationDraft, offer: AutomationOffer): List<TargetDraft> {
	val reached = draft.reachedTargets(offer)
	return draft.targets.values.filter { it.holdsWork() && it.id !in reached }
}

internal fun droppedLine(dropped: List<TargetDraft>): String? =
	dropped.takeIf { it.isNotEmpty() }?.let { list -> "${list.joinToString(", ") { it.name }} is no longer run by this automation. Your edits to it won't be saved." }

/** Automation's reached targets. */
internal fun AutomationDraft.reachedTargets(offer: AutomationOffer): Set<String> =
	reached(runTargets(steps), offer).filterTo(mutableSetOf()) { it in targets }

/** The one swap of a target's body; a page open into the old one closes. */
internal fun AutomationDraft.swappedTarget(next: TargetDraft): AutomationDraft = copy(
	targets = targets + (next.id to next),
	text = text?.takeIf { treeHolding(it.key) != next.id },
	scriptPage = scriptPage?.takeIf { it.tree != next.id },
)

/** Read target once. */
internal fun AutomationDraft.openedTarget(id: String, offer: AutomationOffer): AutomationDraft {
	val row = offer.functions?.row(id)
	val held = targets[id]
	// An untouched copy follows its row.
	if (held != null && (held.heldOverRow() || row == null || row.revision == held.base)) return copy(inside = inside + id)
	row ?: return this
	return swappedTarget(targetOf(row, offer)).let { it.copy(inside = it.inside + id) }
}

/** Untouched copies whose row changed, read again. */
internal fun AutomationDraft.freshened(offer: AutomationOffer): AutomationDraft {
	val changed = targets.values.mapNotNull { held ->
		offer.functions?.row(held.id)?.takeIf { !held.heldOverRow() && it.revision != held.base }
	}
	return changed.fold(this) { draft, row -> draft.swappedTarget(targetOf(row, offer)) }
}

/** True means edits dropped. */
internal fun AutomationDraft.reloadedTarget(row: AutomationFunctionRow, offer: AutomationOffer): Pair<AutomationDraft, Boolean> {
	val held = targets[row.id] ?: return this to false
	return swappedTarget(targetOf(row, offer)) to held.edited()
}

internal fun AutomationDraft.withNewTarget(key: String, name: String): AutomationDraft {
	val id = freshFunctionId()
	val target = TargetDraft(id, 0L, name.trim(), emptyList(), emptyList(), null, emptyList())
	return copy(targets = targets + (id to target)).withStep(key) { step ->
		(step as? StepDraft.RunFunction)?.copy(function = id, args = emptyMap()) ?: step
	}
}

internal fun targetOf(row: AutomationFunctionRow, offer: AutomationOffer): TargetDraft {
	val params = row.function.params.map { FunctionParamDraft(java.util.UUID.randomUUID().toString(), it) }
	val cards = written(row.function).map { treeOf(it, offer, params) }
	val script = scriptOfCards(cards)
	return TargetDraft(row.id, row.revision, row.function.name, params, cards, row.function, unkeyed(cards), script, script != null)
}

internal fun changedTarget(said: AutomationSaid?, draft: AutomationDraft, offer: AutomationOffer): String? =
	(said as? AutomationSaid.FunctionChanged)?.functionId?.takeIf { it in draft.reachedTargets(offer) }

/** Pointer or target ID. */
internal fun changedIdOf(changed: ChangedFunction, draft: AutomationDraft): String? {
	val pointed = reloadable(draft.runsDraft())
	return when {
		changed.id == null || changed.id == pointed -> pointed
		changed.id in draft.targets -> changed.id
		else -> null
	}
}

/** The function Reload replaces. */
internal fun reloadable(runs: RunsDraft): String? =
	(runs as? RunsDraft.Pointing)?.takeIf { it.mode == PointMode.SHARED || it.mode == PointMode.UNIQUE }?.functionId
