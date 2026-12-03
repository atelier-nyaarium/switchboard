package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.AssignDraft
import com.atelier_nyaarium.switchboard.assistant.CardRow
import com.atelier_nyaarium.switchboard.assistant.EditContext
import com.atelier_nyaarium.switchboard.assistant.automationDraftOf
import com.atelier_nyaarium.switchboard.assistant.LoopMode
import com.atelier_nyaarium.switchboard.assistant.Side
import com.atelier_nyaarium.switchboard.assistant.Slot
import com.atelier_nyaarium.switchboard.assistant.StepDraft
import com.atelier_nyaarium.switchboard.assistant.assignOf
import com.atelier_nyaarium.switchboard.assistant.cardsDraw
import com.atelier_nyaarium.switchboard.assistant.lastLineOf
import com.atelier_nyaarium.switchboard.assistant.pathsOf
import com.atelier_nyaarium.switchboard.assistant.setVariablesHere
import com.atelier_nyaarium.switchboard.assistant.slotOffers
import com.atelier_nyaarium.switchboard.assistant.stepOfDraft
import com.atelier_nyaarium.switchboard.assistant.treeOf
import com.atelier_nyaarium.switchboard.liveconsole.assignParts
import com.atelier_nyaarium.switchboard.proto.Automation
import com.atelier_nyaarium.switchboard.proto.AutomationAction
import com.atelier_nyaarium.switchboard.proto.AutomationLastStep
import com.atelier_nyaarium.switchboard.proto.AutomationRow
import com.atelier_nyaarium.switchboard.proto.FunctionStep
import com.atelier_nyaarium.switchboard.proto.LoopAssign
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.StepArg
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class LoopCardsTest {
	private fun read(json: String) = treeOf(wireJson.decodeFromString(FunctionStep.serializer(), json), FN_OFFER)

	private fun written(step: StepDraft): String? =
		stepOfDraft(step, FN_OFFER, targetParams = listed(FN_OFFER))?.let { wireJson.encodeToString(FunctionStep.serializer(), it) }

	/** Each mode keeps the fields it does not read. */
	private val stored = listOf(
		"""{"kind":"loop","mode":"while","condition":"count < 3","list":"[1]","steps":[{"kind":"break"}]}""",
		"""{"kind":"loop","mode":"do_while","condition":"more","name":"item","steps":[{"kind":"continue"}]}""",
		"""{"kind":"loop","mode":"for","condition":"i < 3","init":{"name":"i","value":{"kind":"literal","value":0}},""" +
			""""increment":{"name":"i","value":{"kind":"expression","text":"i + 1"}},"steps":[{"kind":"comment","text":"x"}]}""",
		"""{"kind":"loop","mode":"each","condition":"kept","init":{"name":"s","value":{"kind":"literal","value":"a = b"}},"name":"item","list":"queues"}""",
	)

	private fun loop(mode: LoopMode, steps: List<StepDraft> = emptyList(), init: String? = null) =
		StepDraft.Loop("L", mode, "c", init?.let { AssignDraft(it) }, null, "item", "list", steps)

	@Test
	fun everyModeOpensAsALoopAndWritesBackByteForByte() {
		val cards = stored.map(::read)

		assertEquals(LoopMode.entries.toList(), cards.map { (it as StepDraft.Loop).mode })
		assertEquals(stored, cards.map(::written))
		assertEquals(listOf("i = 0", "s = \"a = b\""), listOf(cards[2], cards[3]).map { (it as StepDraft.Loop).init?.text })
		// A mode switch keeps every field.
		val switched = (cards[2] as StepDraft.Loop).copy(mode = LoopMode.WHILE)
		assertEquals(stored[2].replace("\"for\"", "\"while\""), written(switched))
		assertEquals(StepDraft.ScriptOnly::class, read("""{"kind":"loop","mode":"until"}""")::class)
	}

	@Test
	fun anAssignSplitsAtTheFirstAssignTokenAndTypesItsValue() {
		assertEquals(
			listOf("i" to "i + 1", "s" to "\"x = y\"", "a" to "b == c", null, null),
			listOf("i = i + 1", "s = \"x = y\"", "a = b == c", "a == b", "\"=\"").map(::assignParts),
		)
		assertEquals(
			listOf(
				LoopAssign("i", StepArg.Literal(JsonPrimitive(0))),
				LoopAssign("r", StepArg.Literal(JsonPrimitive(1.5.toBigDecimal()))),
				LoopAssign("s", StepArg.Literal(JsonPrimitive("a = b"))),
				LoopAssign("i", StepArg.Expression("i + 1")),
				LoopAssign("t", StepArg.Expression("true")),
				null,
				null,
			),
			listOf("i = 0", "r = 1.5", "s = \"a = b\"", "i = i + 1", "t = true", "two words = 1", "i =").map { assignOf(AssignDraft(it)) },
		)
		// A held value stands while it shows.
		val held = LoopAssign("i", StepArg.Literal(JsonPrimitive(0.0)))
		assertEquals(held, assignOf(AssignDraft("i = 0.0", held)))
		assertEquals(null, written(loop(LoopMode.FOR, init = "i")))
		assertEquals(true, written(loop(LoopMode.FOR, init = " ")) != null)
	}

	@Test
	fun breakAndContinueAreOfferedOnlyWhereAPassCanEndAndStartNowhereInALoop() {
		val inner = StepDraft.If("I", "x", emptyList(), emptyList())
		val parallel = StepDraft.Parallel("P", emptyList())
		val steps = listOf(loop(LoopMode.WHILE, listOf(inner, parallel)))
		val row = AutomationRow("mine", 2L, Automation(enabled = true, trigger = CROSSING, actions = listOf(AutomationAction.DeviceSet(SANDBOX_DEVICE, "on"))), "s")
		val draft = automationDraftOf(row, EditContext(FN_OFFER, emptyList()))!!.copy(steps = steps)
		fun kinds(slot: Slot): List<String> =
			slotOffers(draft, FN_OFFER, CardRow.AddSlot(slot, 1, full = false)).statements.map { it.kind }
				.filter { it in setOf("break", "continue", "start") }

		assertEquals(listOf("start"), kinds(Slot(null, null, 1)))
		assertEquals(listOf("break", "continue"), kinds(Slot("L", Side.Body, 0)))
		assertEquals(listOf("break", "continue"), kinds(Slot("I", Side.Then, 0)))
		assertEquals(emptyList<String>(), kinds(Slot("P", Side.Body, 0)))
	}

	@Test
	fun aLoopsHeaderVariablesAreInScopeForItsMode() {
		val forLoop = loop(LoopMode.FOR, init = "i = 0").copy(increment = AssignDraft("j = j + 1"))
		fun names(step: StepDraft) = setVariablesHere(listOf(step), "").map { it.name }

		assertEquals(listOf("i", "j"), names(forLoop))
		assertEquals(listOf("item"), names(loop(LoopMode.EACH)))
		assertEquals(emptyList<String>(), names(loop(LoopMode.WHILE)))
	}

	@Test
	fun theBodyDrawsInsideTheCardAndTheLastRunCountsItsPasses() {
		val body = listOf(StepDraft.Break("B"))
		val rows = cardsDraw(listOf(loop(LoopMode.WHILE, body)), { null }, null, pointing = false)
		val done = Protocol.Wire.RunOutcome.DONE.wire

		assertEquals(mapOf("L" to "0", "B" to "0.0.0"), pathsOf(listOf(loop(LoopMode.WHILE, body))))
		assertEquals(listOf(0, 1, 1, 0), rows.map { it.depth })
		assertEquals(emptyList<CardRow>(), rows.filterIsInstance<CardRow.SideLabel>())
		assertEquals(
			listOf("Last run looped: 14 times", "Last run looped: 1 time"),
			listOf(14L, 1L).map { lastLineOf(loop(LoopMode.WHILE), AutomationLastStep("0", "loop", outcome = done, passes = it))!!.text },
		)
	}
}
