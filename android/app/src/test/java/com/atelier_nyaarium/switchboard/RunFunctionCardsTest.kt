package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.AutomationOffer
import com.atelier_nyaarium.switchboard.assistant.AutomationOutcome
import com.atelier_nyaarium.switchboard.assistant.AutomationSaid
import com.atelier_nyaarium.switchboard.assistant.EditContext
import com.atelier_nyaarium.switchboard.assistant.FunctionArg
import com.atelier_nyaarium.switchboard.assistant.FunctionChoice
import com.atelier_nyaarium.switchboard.assistant.IssueCount
import com.atelier_nyaarium.switchboard.assistant.RefusedAt
import com.atelier_nyaarium.switchboard.assistant.RunFunctionLine
import com.atelier_nyaarium.switchboard.assistant.RunsIssue
import com.atelier_nyaarium.switchboard.assistant.SaidAt
import com.atelier_nyaarium.switchboard.assistant.Slot
import com.atelier_nyaarium.switchboard.assistant.SourceFields
import com.atelier_nyaarium.switchboard.assistant.StepDraft
import com.atelier_nyaarium.switchboard.assistant.ValueSource
import com.atelier_nyaarium.switchboard.assistant.automationDraftOf
import com.atelier_nyaarium.switchboard.assistant.functionChoices
import com.atelier_nyaarium.switchboard.assistant.runFunctionLine
import com.atelier_nyaarium.switchboard.assistant.canRemove
import com.atelier_nyaarium.switchboard.assistant.draftRunsIssue
import com.atelier_nyaarium.switchboard.assistant.drawnIssuesOf
import com.atelier_nyaarium.switchboard.proto.AutomationIssue
import com.atelier_nyaarium.switchboard.assistant.functionSaveOf
import com.atelier_nyaarium.switchboard.assistant.droppedEdits
import com.atelier_nyaarium.switchboard.assistant.RunsDraft
import com.atelier_nyaarium.switchboard.assistant.mirrorKey
import com.atelier_nyaarium.switchboard.assistant.freshened
import com.atelier_nyaarium.switchboard.assistant.openedTarget
import com.atelier_nyaarium.switchboard.assistant.reloadedTarget
import com.atelier_nyaarium.switchboard.assistant.withNewTarget
import com.atelier_nyaarium.switchboard.assistant.pointedTo
import com.atelier_nyaarium.switchboard.assistant.offerOf
import com.atelier_nyaarium.switchboard.assistant.outcomeOf
import com.atelier_nyaarium.switchboard.assistant.stepOfDraft
import com.atelier_nyaarium.switchboard.assistant.treeOf
import com.atelier_nyaarium.switchboard.proto.Automation
import com.atelier_nyaarium.switchboard.proto.AutomationAction
import com.atelier_nyaarium.switchboard.proto.AutomationRow
import com.atelier_nyaarium.switchboard.proto.AutomationSaveRefusal
import com.atelier_nyaarium.switchboard.proto.FunctionParam
import com.atelier_nyaarium.switchboard.proto.FunctionStep
import com.atelier_nyaarium.switchboard.proto.StepArg
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunFunctionCardsTest {
	private val none = SourceFields(emptyList())

	private fun arg(value: StepArg) = wireJson.encodeToJsonElement(StepArg.serializer(), value)

	private fun runFunction(function: String, vararg args: Pair<String, StepArg>) =
		FunctionStep.RunFunction(function, JsonObject(args.associate { (name, value) -> name to arg(value) }).takeIf { args.isNotEmpty() })

	private val chime = functionRow(
		"chime",
		"Chime",
		emptyList(),
		params = listOf(FunctionParam("count", "number"), FunctionParam("label", "text")),
		steps = listOf(plugStep("on")),
	).copy(runBy = listOf("warm-up"))
	private val warmUp = functionRow("warm-up", "Warm up", listOf("mine"), steps = listOf(runFunction("chime", "count" to StepArg.Literal(JsonPrimitive(2)))))
	private val offer = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime))
	private val pointer = Automation(enabled = true, trigger = CROSSING, actions = listOf(AutomationAction.RunFunction(function = "warm-up")))

	private fun opened(using: AutomationOffer = offer) =
		automationDraftOf(AutomationRow("mine", 2L, pointer, "Thermometer above 26 °C"), EditContext(using, emptyList()))!!

	private fun callKey(draft: com.atelier_nyaarium.switchboard.assistant.AutomationDraft) =
		draft.steps.single { it is StepDraft.RunFunction }.key

	@Test
	fun aRunFunctionReadsItsArgsAsTypedOrReadAndWritesThemBackByTheTargetsTypes() {
		val stored = runFunction(
			"chime",
			"count" to StepArg.Literal(JsonPrimitive(3)),
			"label" to StepArg.Literal(JsonPrimitive("hall")),
			"room" to StepArg.Expression("device"),
		)
		val card = treeOf(stored, offer) as StepDraft.RunFunction

		assertEquals(
			mapOf("count" to FunctionArg.Typed("3"), "label" to FunctionArg.Typed("hall"), "room" to FunctionArg.Read("device")),
			card.args,
		)
		assertEquals(stored, stepOfDraft(card, offer, targetParams = listed(offer)))
		assertTrue(treeOf(runFunction("chime", "count" to StepArg.Literal(JsonPrimitive(true))), offer) is StepDraft.ScriptOnly)
		// Blank typed args are dropped.
		assertEquals(runFunction("chime"), stepOfDraft(card.copy(args = mapOf("count" to FunctionArg.Typed(" "))), offer, targetParams = listed(offer)))
	}

	@Test
	fun aSaveSendsTheTargetsItStillReachesAndChangedEachWithTheBaseItRead() {
		val draft = opened()
		val target = draft.openedTarget("chime", offer)
		val edited = target.plusStep(Slot(null, null, 1), StepDraft.Return("stop"), tree = "chime")
		val made = edited.withNewTarget(callKey(edited), "Bell")
		val bell = made.targets.values.single { it.name == "Bell" }.id
		val ringing = made.plusStep(Slot(null, null, 0), StepDraft.Action("ring", plugDraft(SANDBOX_DEVICE, "toggle")), tree = bell)

		assertNull(functionSaveOf(target, none, offer, false)!!.runFunctions)
		assertEquals(listOf("chime" to 3L), functionSaveOf(edited, none, offer, false)!!.runFunctions!!.map { it.id to it.base })
		// The card now runs Bell, so Chime is no longer reached.
		val sent = functionSaveOf(ringing, none, offer, false)!!.runFunctions!!
		assertEquals(listOf(bell to 0L), sent.map { it.id to it.base })
		assertEquals("Bell", sent.single().body.name)
	}

	@Test
	fun aTargetWithNothingToRunIsNamedOnTheAutomationsPage() {
		val made = opened().let { it.withNewTarget(callKey(it), "Bell") }

		assertEquals(RunsIssue.InTarget("Bell"), draftRunsIssue(made, none, offer))
		assertNull(functionSaveOf(made, none, offer, false))
	}

	@Test
	fun theFunctionPickerLeavesOutItsOwnFunctionWhatRunsBackAndUnnamedOnes() {
		val unnamed = functionRow("own", "", listOf("other"))
		val calledBack = functionRow("back", "Back", listOf("other"), steps = listOf(runFunction("warm-up")))
		val wide = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime, unnamed, calledBack))
		val draft = opened(wide)

		assertEquals(
			listOf(FunctionChoice.Existing("chime", "Chime"), FunctionChoice.New),
			functionChoices(draft, wide, tree = null),
		)
	}

	@Test
	fun aTargetCardsAreEditedMovedAndRemovedInItsOwnTreeAndSavedThatWay() {
		val draft = opened().openedTarget("chime", offer)
		val top = draft.stepsOf("chime").single().key
		val added = draft.plusStep(Slot(null, null, 1), StepDraft.Comment("n", "hello"), tree = "chime")
		val renamed = added.movedTo("n", Slot(null, null, 0)).withStep("n") { (it as StepDraft.Comment).copy(text = "bye") }
		fun saved(of: com.atelier_nyaarium.switchboard.assistant.AutomationDraft) =
			functionSaveOf(of, none, offer, false)!!.runFunctions?.single()?.body?.let { com.atelier_nyaarium.switchboard.assistant.written(it) }

		assertEquals(listOf(FunctionStep.Comment("bye"), plugStep("on")), saved(renamed))
		assertEquals(functionSaveOf(draft, none, offer, false)!!.function, functionSaveOf(renamed, none, offer, false)!!.function)
		assertEquals(listOf(true, false), listOf(canRemove(added, top, offer), canRemove(draft, top, offer)))
		assertNull(saved(renamed.minusStep("n")))
	}

	@Test
	fun aRefusalNamingARunFunctionLandsOnItsCard() {
		val draft = opened().openedTarget("chime", offer)
		val targetCard = draft.stepsOf("chime").single().key
		val refused = AutomationSaved.Refused("invalid", at = RefusedAt.Step("0", "device", "chime"))

		val said = (outcomeOf(refused, draft, deleting = false, draft.context) as AutomationOutcome.Said).said as AutomationSaid.Field
		assertEquals(SaidAt.Card(targetCard, "device"), said.at)
	}

	@Test
	fun backClosesTheTextPageThenThePickerThenTheInnermostTarget() {
		val deep = opened().openedTarget("chime", offer).copy(picking = true)
		val withText = deep.copy(text = com.atelier_nyaarium.switchboard.assistant.TextRef("k", "message"))
		val first = AUTOMATION_PAGES.close(withText)
		val second = AUTOMATION_PAGES.close(first)
		val third = AUTOMATION_PAGES.close(second)

		assertEquals(listOf(null, true, listOf("chime")), listOf(first.text, first.picking, first.inside))
		assertEquals(listOf(false, listOf("chime")), listOf(second.picking, second.inside))
		assertEquals(emptyList<String>(), third.inside)
	}

	@Test
	fun aTargetCardReadsTheTargetsParamsAndTheAutomationsReadItsOwn() {
		val draft = opened().openedTarget("chime", offer)
		val targetCard = draft.stepsOf("chime").single().key

		assertEquals(listOf("count", "label"), com.atelier_nyaarium.switchboard.assistant.scopeAt(draft, targetCard)!!.params.map { it.name })
		assertEquals(emptyList<String>(), com.atelier_nyaarium.switchboard.assistant.scopeAt(draft, callKey(draft))!!.params.map { it.name })
		val variables = com.atelier_nyaarium.switchboard.assistant.variablesAt(draft, offer, targetCard, null).map { it.name }
		assertTrue(variables.containsAll(listOf("count", "label")))
	}

	@Test
	fun aChangedRefusalNamingATargetOffersThatTargetsReloadAndBlocksSave() {
		val draft = opened().openedTarget("chime", offer)
		fun said(id: String?) = outcomeOf(
			AutomationSaved.Refused("changed", functionChanged = ChangedFunction(id)),
			draft,
			deleting = false,
			draft.context,
		)

		assertEquals(AutomationOutcome.Said(AutomationSaid.FunctionChanged("chime")), said("chime"))
		assertEquals(AutomationOutcome.Said(AutomationSaid.FunctionChanged("warm-up")), said(null))
		assertEquals(AutomationOutcome.Said("changed"), said("elsewhere"))
		val changed = AutomationSaid.FunctionChanged("chime")
		assertEquals(false, com.atelier_nyaarium.switchboard.assistant.saveAllowedAfterCheck(null, changed, draft, offer))
		assertEquals(RunFunctionLine.Changed("chime"), runFunctionLine(draft, offer, changed, "chime"))
	}

	@Test
	fun aRunFunctionCardSaysWhenItsTargetHoldsARefusalOrAProblem() {
		val draft = opened().openedTarget("chime", offer)
		val targetCard = draft.stepsOf("chime").single().key
		val inTarget = AutomationSaid.Field(SaidAt.Card(targetCard, "device"), "invalid", "")
		val atCall = AutomationSaid.Field(SaidAt.Card(callKey(draft), "count"), "invalid", "")
		val broken = draft.plusStep(Slot(null, null, 1), StepDraft.RunFunction("c2", "", emptyMap()), tree = "chime")

		assertEquals(RunFunctionLine.CannotSave, runFunctionLine(draft, offer, inTarget, "chime"))
		assertEquals(null, runFunctionLine(draft, offer, atCall, "chime"))
		assertEquals(RunFunctionLine.CannotSave, runFunctionLine(broken, offer, null, "chime"))
		assertEquals(null, runFunctionLine(draft, offer, null, "chime"))
	}

	@Test
	fun aTargetsIssueLandsOnItsOwnCardAndMarksTheRunFunctionCard() {
		val draft = opened().openedTarget("chime", offer)
		val issue = AutomationIssue(level = "error", record = "function", id = "chime", step = "0", param = "device", line = "no such plug")
		val drawn = drawnIssuesOf(listOf(issue), draft, flat = false, offer)
		val unopened = drawnIssuesOf(listOf(issue), opened(), flat = false, offer)

		assertEquals(listOf(draft.stepsOf("chime").single().key), drawn.cards.keys.toList())
		assertEquals(RunFunctionLine.Issues(IssueCount(1, 0)), runFunctionLine(draft, offer, null, "chime", drawn.functions))
		assertEquals(null, runFunctionLine(draft, offer, null, "chime"))
		// Unopened: named, no card.
		assertEquals(listOf("Chime: no such plug"), unopened.rest.map { it.text })
	}

	@Test
	fun aTargetTheAutomationNoLongerRunsNeitherBlocksSaveNorCountsAsAChange() {
		val draft = opened()
		val orphaned = draft.plusStep(Slot(null, null, 1), StepDraft.RunFunction("c2", "", emptyMap()))
			.let { it.withNewTarget("c2", "Bell") }
			.minusStep("c2")

		assertEquals(null, draftRunsIssue(orphaned, none, offer))
		assertEquals(functionSaveOf(draft, none, offer, false), functionSaveOf(orphaned, none, offer, false))
		assertEquals(false, orphaned.changedFrom(draft))
	}

	@Test
	fun thePickerAndTheCardsLineReadTheDraftAsEdited() {
		val plain = functionRow("warm-up", "Warm up", listOf("mine"), steps = listOf(plugStep("on")))
		val bell = functionRow("bell", "Bell", emptyList(), steps = listOf(plugStep("off")))
		val edited = offerOf(SANDBOX_SERVES, away = false, functions = listOf(plain, chime, bell))
		val draft = opened(edited)
			.plusStep(Slot(null, null, 1), StepDraft.RunFunction("c", "chime", emptyMap()))
			.openedTarget("chime", edited)
			.plusStep(Slot(null, null, 1), StepDraft.RunFunction("c3", "bell", emptyMap()), tree = "chime")
			.openedTarget("bell", edited)

		assertEquals(false, functionChoices(draft, edited, tree = "chime").contains(FunctionChoice.Existing("warm-up", "Warm up")))
		assertEquals(RunFunctionLine.Changed("bell"), runFunctionLine(draft, edited, AutomationSaid.FunctionChanged("bell"), "chime"))
	}

	@Test
	fun anArgTheTriggerGivesIsShownAsGivenAndOthersAreTyped() {
		val given = functionRow(
			"chime",
			"Chime",
			emptyList(),
			params = listOf(FunctionParam("reading", "number"), FunctionParam("label", "text")),
		)
		val draft = opened(offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, given)))

		assertEquals(
			listOf(ValueSource.FromTrigger, ValueSource.Unset),
			com.atelier_nyaarium.switchboard.assistant.argRows(draft, draft.context.offer, none, "chime")!!.map { it.source },
		)
	}

	@Test
	fun aTargetsPageNamesTheOtherAutomationsItsEditsReach() {
		val shared = warmUp.copy(users = listOf("mine", "theirs"))
		val wide = offerOf(SANDBOX_SERVES, away = false, functions = listOf(shared, chime))
		val rows = listOf(AutomationRow("theirs", 1L, pointer, "Every hour"))

		assertEquals(listOf("Every hour"), com.atelier_nyaarium.switchboard.assistant.alsoRunBy(opened(wide), wide, rows, "chime"))
		assertEquals(emptyList<String>(), com.atelier_nyaarium.switchboard.assistant.alsoRunBy(opened(), offer, rows, "chime"))
	}

	@Test
	fun aChangedTargetTheAutomationNoLongerRunsLeavesSaveAlone() {
		val draft = opened().openedTarget("chime", offer)
		val unhooked = draft.withStep(callKey(draft)) { (it as StepDraft.RunFunction).copy(function = "") }
		val changed = AutomationSaid.FunctionChanged("chime")

		assertEquals(false, com.atelier_nyaarium.switchboard.assistant.saveAllowedAfterCheck(null, changed, draft, offer))
		assertEquals(true, com.atelier_nyaarium.switchboard.assistant.saveAllowedAfterCheck(null, changed, unhooked, offer))
	}

	@Test
	fun theFreshListDecidesReachAndAListedInvalidTargetMarksItsCard() {
		val bell = functionRow("bell", "Bell", emptyList(), steps = listOf(plugStep("off")))
		val draft = opened(offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime, bell)))
		val callsBack = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime, bell.copy(function = bell.function.copy(steps = listOf(runFunction("warm-up"))))))
		val broken = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime.copy(invalid = "broken"), bell))

		assertEquals(false, functionChoices(draft, callsBack, tree = null).contains(FunctionChoice.Existing("bell", "Bell")))
		assertEquals(RunFunctionLine.Issues(IssueCount(1, 0)), runFunctionLine(draft, broken, null, "chime"))
		assertEquals(null, runFunctionLine(draft, offer, null, "chime"))
	}

	@Test
	fun anAnswerThatReplacesATargetRebuildsTheEditorsCopyAndTypingDoesNot() {
		val draft = opened().openedTarget("chime", offer)
		val typed = draft.plusStep(Slot(null, null, 1), StepDraft.Return("x"), tree = "chime")
		val reloaded = typed.reloadedTarget(chime.copy(revision = 9L), offer).first

		assertEquals(mirrorKey(draft), mirrorKey(typed))
		assertEquals(false, mirrorKey(typed) == mirrorKey(reloaded))
	}

	@Test
	fun aFunctionPointedAtHoldsTheRunsItsEditsAddedSoThePickerSeesTheLoop() {
		val bell = functionRow("bell", "Bell", emptyList(), steps = listOf(plugStep("off")))
		val wide = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime, bell))
		val draft = opened(wide)
			.openedTarget("chime", wide)
			.plusStep(Slot(null, null, 1), StepDraft.RunFunction("cb", "bell", emptyMap()), tree = "chime")
			.openedTarget("bell", wide)
			.pointedTo(chime, wide)

		assertEquals(false, functionChoices(draft, wide, tree = "bell").contains(FunctionChoice.Existing("chime", "Chime")))
	}

	@Test
	fun pointingAtAnOpenedTargetDropsItsCopySoARefusalLandsOnTheCardsShown() {
		val draft = opened().openedTarget("chime", offer).pointedTo(chime, offer)
		val refused = AutomationSaved.Refused("invalid", at = RefusedAt.Step("0", "device", "chime"))
		val said = (outcomeOf(refused, draft, deleting = false, draft.context) as AutomationOutcome.Said).said as AutomationSaid.Field

		assertEquals(listOf(false, emptyList<String>()), listOf("chime" in draft.targets, draft.inside))
		assertEquals(SaidAt.Card(draft.steps.single().key, "device"), said.at)
	}

	@Test
	fun anArgTypedThenErasedLeavesTheRunFunctionAsItWas() {
		val held = mapOf("count" to FunctionArg.Typed("2"))

		assertEquals(emptyMap<String, FunctionArg>(), com.atelier_nyaarium.switchboard.assistant.withArg(held, "count", FunctionArg.Typed(" ")))
		assertEquals(held, com.atelier_nyaarium.switchboard.assistant.withArg(emptyMap(), "count", FunctionArg.Typed("2")))
	}

	@Test
	fun anArgItsFunctionNoLongerDeclaresIsDrawnAndSavedForTheGatewayToJudge() {
		val draft = opened()
		val stray = draft.withStep(callKey(draft)) { (it as StepDraft.RunFunction).copy(args = mapOf("room" to FunctionArg.Typed("hall"))) }
		val unpicked = draft.withStep(callKey(draft)) { (it as StepDraft.RunFunction).copy(function = "") }

		assertEquals(listOf("room"), com.atelier_nyaarium.switchboard.assistant.strayArgs(stray.steps.single() as StepDraft.RunFunction, chime.function.params))
		assertNull(draftRunsIssue(stray, none, offer))
		val sent = functionSaveOf(stray, none, offer, false)!!.function as com.atelier_nyaarium.switchboard.proto.AutomationSaveFunction.Edit
		assertEquals(listOf("room"), (com.atelier_nyaarium.switchboard.assistant.written(sent.body).single() as FunctionStep.RunFunction).args!!.keys.toList())
		// No function: unwritable.
		assertEquals(RunsIssue.NotAStep(callKey(draft)), draftRunsIssue(unpicked, none, offer))
		assertNull(functionSaveOf(unpicked, none, offer, false))
	}

	@Test
	fun aRefusalByPathNamesItsFunctionAndARunFunctionCardsFieldIsNotSaidTwice() {
		val refusal = AutomationSaveRefusal(code = "invalid", record = "function", id = "chime", step = "0", param = "device")
		val draft = opened()
		val said = AutomationSaid.Field(SaidAt.Card(callKey(draft), "count"), "invalid", "")

		assertEquals(RefusedAt.Step("0", "device", "chime"), com.atelier_nyaarium.switchboard.assistant.refusedAtOf(refusal))
		assertNull(com.atelier_nyaarium.switchboard.assistant.generalLine(said, draft, offer))
	}

	@Test
	fun anUntouchedTargetIsReadFromItsListedRowEverywhere() {
		val bell = functionRow("bell", "Bell", emptyList(), steps = listOf(plugStep("off")))
		val first = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime, bell))
		val opened = opened(first).openedTarget("bell", first).copy(inside = emptyList()).openedTarget("chime", first).copy(inside = emptyList())
		val callsBack = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime, bell.copy(function = bell.function.copy(steps = listOf(runFunction("warm-up"))))))
		val narrowed = chime.copy(revision = 4L, function = chime.function.copy(params = listOf(FunctionParam("count", "number"))))
		val fewer = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, narrowed, bell))
		val labelled = opened.withStep(callKey(opened)) { (it as StepDraft.RunFunction).copy(args = mapOf("label" to FunctionArg.Typed("hall"))) }
		val gone = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, bell))

		assertEquals(false, functionChoices(opened, callsBack, tree = null).contains(FunctionChoice.Existing("bell", "Bell")))
		assertEquals(listOf("count"), com.atelier_nyaarium.switchboard.assistant.targetParams(opened, fewer, "chime")!!.map { it.name })
		assertNull(draftRunsIssue(labelled, none, fewer))
		assertNull(com.atelier_nyaarium.switchboard.assistant.targetParams(opened, gone, "chime"))
		assertEquals(4L, opened.openedTarget("chime", fewer).targets.getValue("chime").base)
	}

	@Test
	fun aSaveSendsAnEditedTargetReachedThroughALiveRowNotThroughAStaleCopy() {
		val bell = functionRow("bell", "Bell", emptyList(), steps = listOf(plugStep("off")))
		val first = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime, bell))
		val ringing = chime.copy(revision = 4L, function = chime.function.copy(steps = listOf(runFunction("bell"))))
		val now = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, ringing, bell))
		val draft = opened(first).openedTarget("chime", first).copy(inside = emptyList())
			.openedTarget("bell", first)
			.plusStep(Slot(null, null, 1), StepDraft.Return("stop"), tree = "bell")

		assertEquals(listOf("bell"), functionSaveOf(draft, none, now, false)!!.runFunctions!!.map { it.id })
		assertNull(functionSaveOf(draft, none, first, false)!!.runFunctions)
	}

	@Test
	fun aListThatChangedReReadsUntouchedCopiesAndEditsNothingRunsAreSaidToBeLeft() {
		val bell = functionRow("bell", "Bell", emptyList(), steps = listOf(plugStep("off")))
		val ringing = chime.copy(function = chime.function.copy(steps = listOf(runFunction("bell"))))
		val first = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, ringing, bell))
		val draft = opened(first).openedTarget("chime", first).openedTarget("bell", first)
			.plusStep(Slot(null, null, 1), StepDraft.Return("stop"), tree = "bell")
		val quiet = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warmUp, chime.copy(revision = 4L), bell))
		val fresh = draft.freshened(quiet)

		assertEquals(4L, fresh.targets.getValue("chime").base)
		assertEquals(draft.targets.getValue("bell"), fresh.targets.getValue("bell"))
		assertEquals(emptyList<String>(), droppedEdits(draft, first).map { it.name })
		assertEquals(listOf("Bell"), droppedEdits(fresh, quiet).map { it.name })
		assertEquals(true, fresh.changedFrom(opened(first)))
	}

	@Test
	fun aRunFunctionCardSaysWhenATypedArgCannotBeRead() {
		val step = StepDraft.RunFunction("c", "chime", mapOf("count" to FunctionArg.Typed("2,5")))

		assertEquals("count expects a Number", com.atelier_nyaarium.switchboard.assistant.cardHint(step, offer, emptySet(), listed(offer)))
		assertNull(com.atelier_nyaarium.switchboard.assistant.cardHint(step.copy(args = mapOf("count" to FunctionArg.Typed("2"))), offer, emptySet(), listed(offer)))
	}

	@Test
	fun pointingAtAnEditedTargetCarriesItsEditsAndTheBaseItRead() {
		val draft = opened().openedTarget("chime", offer).plusStep(Slot(null, null, 1), StepDraft.Return("stop"), tree = "chime")
		val pointing = draft.pointedTo(chime, offer).runsDraft() as RunsDraft.Pointing

		assertEquals(chime.revision, pointing.base)
		assertEquals(listOf(plugStep("on"), FunctionStep.Return), pointing.steps.map { stepOfDraft(it, offer, pointing.params, listed(offer)) })
	}

	@Test
	fun openingATargetChangesNothingAndEditingItDoes() {
		val draft = opened()
		val target = draft.openedTarget("chime", offer)

		assertEquals(false, target.changedFrom(draft))
		assertEquals(true, target.plusStep(Slot(null, null, 0), StepDraft.Return("x"), tree = "chime").changedFrom(draft))
	}
}
