package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.AutomationSaved
import com.atelier_nyaarium.switchboard.GATEWAY_UNREACHABLE
import com.atelier_nyaarium.switchboard.FUNCTION_CHANGED_LINE
import com.atelier_nyaarium.switchboard.automationSavedOf
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationCheckResult
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationSaveResult
import com.atelier_nyaarium.switchboard.proto.ConsoleOp
import com.atelier_nyaarium.switchboard.proto.FunctionReads
import com.atelier_nyaarium.switchboard.proto.Protocol

/** A refusal blocks; a change elsewhere too. */
internal fun saveAllowedAfterCheck(checkSaid: AutomationSaid?, said: AutomationSaid?, draft: AutomationDraft, offer: AutomationOffer): Boolean =
	checkSaid == null && !changedFor(said, draft.runsDraft()) && changedTarget(said, draft, offer) == null

/** Drawn as an error. */
internal fun saidRefuses(said: AutomationSaid?): Boolean = said != null && said !is AutomationSaid.Note

/** Changed functions stay selected. */
internal fun changedFor(said: AutomationSaid?, runs: RunsDraft): Boolean =
	said is AutomationSaid.FunctionChanged && said.functionId == reloadable(runs)

/** Null retains held check. */
internal fun checkAfter(held: CheckRead, asked: ConsoleOp.AutomationSave, answer: ConsoleAutomationCheckResult?): CheckRead =
	answer?.let { CheckRead(asked, it) } ?: held

internal sealed interface AutomationSaid {
	val line: String

	data class Line(override val line: String) : AutomationSaid

	/** Told, not refused. */
	data class Note(override val line: String) : AutomationSaid

	/** Actions to confirm. */
	data class Confirm(val labels: List<String>) : AutomationSaid {
		override val line get() = "Needs your confirmation: ${labels.joinToString(", ")}"
	}

	/** Refused template placeholder. */
	data class Placeholder(
		/** The card's key. */
		val key: String,
		val param: String,
		val start: Int,
		val end: Int,
		override val line: String,
		/** As it was sent. */
		val text: String,
	) : AutomationSaid

	/** Under its row or field. */
	data class Field(
		val at: SaidAt,
		override val line: String,
		/** As it was sent. */
		val text: String,
	) : AutomationSaid

	data class FunctionChanged(val functionId: String) : AutomationSaid {
		override val line get() = FUNCTION_CHANGED_LINE
	}
}

internal data class CheckRead(
	val op: ConsoleOp.AutomationSave? = null,
	val answer: ConsoleAutomationCheckResult? = null,
)

internal fun checkedFor(read: CheckRead, op: ConsoleOp.AutomationSave?): ConsoleAutomationCheckResult? =
	read.answer?.takeIf { op != null && read.op == op }

internal fun checkedReads(read: CheckRead, functionId: String): FunctionReads? {
	val automation = read.op?.automation ?: return null
	return read.answer?.reads?.takeIf { pointerOf(automation) == functionId }
}

/** Only matching op's issues. */
internal fun checkIssuesOf(read: CheckRead, op: ConsoleOp.AutomationSave?, draft: AutomationDraft, offer: AutomationOffer): DrawnIssues? {
	val sent = op ?: return null
	val check = checkedFor(read, sent)?.takeIf { it.ready } ?: return null
	return drawnIssuesOf(check.issues.orEmpty(), draft, flat = pointerOf(sent.automation) == null, offer)
}

/** Issues alone refuse nothing. */
internal fun checkSaidOf(check: ConsoleAutomationCheckResult?, draft: AutomationDraft, context: EditContext): AutomationSaid? {
	if (check == null || check.ready) return null
	val refusal = check.refusal ?: return null
	if (refusal.code == Protocol.Wire.AutomationSaveRefusalCode.CONFIRM.wire) return null
	if (
		refusal.code == Protocol.Wire.AutomationSaveRefusalCode.CHANGED.wire &&
		refusal.record == Protocol.Wire.AutomationSaveRecord.AUTOMATION.wire
	) return null
	val saved = automationSavedOf(
		ConsoleAutomationSaveResult(stored = false, refusal = refusal),
		draft.id,
	)
	return when (val outcome = outcomeOf(saved, draft, deleting = false, context)) {
		is AutomationOutcome.Said -> outcome.said
		AutomationOutcome.Done, is AutomationOutcome.Offer -> null
	}
}

/** Where a refusal lands. */
internal sealed interface SaidAt {
	/** A function value's row. */
	data class Value(val param: String) : SaidAt

	/** A card's field, by the card's key. */
	data class Card(val key: String, val param: String) : SaidAt
}

/** Null for a step no card holds. */
internal fun saidAtOf(at: RefusedAt, draft: AutomationDraft): SaidAt? = when (at) {
	is RefusedAt.Value -> SaidAt.Value(at.param)
	is RefusedAt.Step -> draft.cardsOf(at.function)?.let { keyAt(it, at.path) }?.let { SaidAt.Card(it, at.param) }
}

internal sealed interface AutomationOutcome {
	data object Done : AutomationOutcome
	data class Offer(val draft: AutomationDraft, val line: String) : AutomationOutcome
	data class Said(val said: AutomationSaid) : AutomationOutcome {
		constructor(reason: String) : this(AutomationSaid.Line(reason))
	}
}

internal fun outcomeOf(
	saved: AutomationSaved,
	draft: AutomationDraft,
	deleting: Boolean,
	context: EditContext,
): AutomationOutcome =
	when (saved) {
		is AutomationSaved.Stored -> AutomationOutcome.Done
		AutomationSaved.Unreachable -> AutomationOutcome.Said(GATEWAY_UNREACHABLE)
		is AutomationSaved.Refused -> {
			val held = saved.heldRow?.takeIf { it.id == draft.id && it.revision != draft.revision && editable(it, context.offer) }
			val placeholder = saved.placeholder?.let { refused -> draft.cardsOf(refused.function)?.let { keyAt(it, refused.path) }?.let { key -> key to refused } }
			val at = saved.at?.let { saidAtOf(it, draft) }
			val changed = saved.functionChanged?.let { changedIdOf(it, draft) }
			when {
				changed != null -> AutomationOutcome.Said(AutomationSaid.FunctionChanged(changed))
				saved.confirm.isNotEmpty() -> AutomationOutcome.Said(AutomationSaid.Confirm(saved.confirm))
				at != null -> AutomationOutcome.Said(AutomationSaid.Field(at, saved.reason, saidText(draft, at)))
				placeholder != null -> AutomationOutcome.Said(
					AutomationSaid.Placeholder(
						placeholder.first,
						placeholder.second.param,
						placeholder.second.start,
						placeholder.second.end,
						saved.reason,
						saidText(draft, SaidAt.Card(placeholder.first, placeholder.second.param)),
					),
				)
				held == null -> AutomationOutcome.Said(saved.reason)
				deleting -> AutomationOutcome.Offer(
					automationDraftOf(held, context, draft.display) ?: draft,
					"Changed elsewhere. This is it now; delete again to delete it.",
				)
				else -> AutomationOutcome.Offer(
					draft.copy(revision = held.revision, original = held.automation, enabled = held.automation.enabled),
					"Changed elsewhere. Save again to replace it.",
				)
			}
		}
	}
