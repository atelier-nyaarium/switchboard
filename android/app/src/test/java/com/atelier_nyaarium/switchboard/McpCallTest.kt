package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.ActionDraft
import com.atelier_nyaarium.switchboard.assistant.CallArgsView
import com.atelier_nyaarium.switchboard.assistant.CallConnection
import com.atelier_nyaarium.switchboard.assistant.FunctionArg
import com.atelier_nyaarium.switchboard.assistant.StepDraft
import com.atelier_nyaarium.switchboard.assistant.callArgsView
import com.atelier_nyaarium.switchboard.assistant.callArgsSource
import com.atelier_nyaarium.switchboard.assistant.callArgIssue
import com.atelier_nyaarium.switchboard.assistant.flatActions
import com.atelier_nyaarium.switchboard.assistant.lastLineOf
import com.atelier_nyaarium.switchboard.assistant.offerOf
import com.atelier_nyaarium.switchboard.assistant.resultShown
import com.atelier_nyaarium.switchboard.assistant.stepOfDraft
import com.atelier_nyaarium.switchboard.assistant.treeOf
import com.atelier_nyaarium.switchboard.assistant.setVariablesHere
import com.atelier_nyaarium.switchboard.assistant.withCallArg
import com.atelier_nyaarium.switchboard.assistant.withPicked
import com.atelier_nyaarium.switchboard.liveconsole.RecordEntry
import com.atelier_nyaarium.switchboard.liveconsole.consoleAssist
import com.atelier_nyaarium.switchboard.liveconsole.recordEntries
import com.atelier_nyaarium.switchboard.liveconsole.recordSource
import com.atelier_nyaarium.switchboard.proto.AutomationLastStep
import com.atelier_nyaarium.switchboard.proto.FunctionStep
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.ShownValue
import com.atelier_nyaarium.switchboard.proto.StepArg
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class McpCallTest {
	private val schema = Json.parseToJsonElement(
		"""{"type":"object","required":["job"],"properties":{"job":{"type":"string"},"tries":{"type":"integer"},""" +
			""""mode":{"enum":["fast","safe"]},"force":{"type":"boolean"},"filter":{"type":"object"}}}""",
	)
	private val offer = offerOf(SANDBOX_SERVES, away = false).copy(connections = listOf(CallConnection("ops", "Ops")))

	private fun arg(text: StepArg) = wireJson.encodeToJsonElement(StepArg.serializer(), text)

	private val call = FunctionStep.Action(
		action = "mcp_call",
		args = JsonObject(
			mapOf(
				"connection" to arg(StepArg.Literal(kotlinx.serialization.json.JsonPrimitive("ops"))),
				"tool" to arg(StepArg.Literal(kotlinx.serialization.json.JsonPrimitive("retry_job"))),
				"args" to arg(StepArg.Expression("{job: name, tries: 2}")),
			),
		),
		`as` = "found",
	)

	@Test
	fun aRecordSplitsAtItsTopLevelCommasAndComposesBackAsWritten() {
		val awkward = listOf(
			RecordEntry("job", "\"a, \\\"b\\\" {c}\""),
			RecordEntry("nested", "{x: [1, {y: \"}\"}], z: f(a, b)}"),
			RecordEntry("odd key", "-2.5"),
			RecordEntry("list", "[\"x,y\", null, true]"),
		)
		val source = recordSource(awkward)

		assertEquals(awkward, recordEntries(source))
		assertEquals(emptyList<RecordEntry>(), recordEntries(""))
		assertEquals("", recordSource(emptyList()))
		assertEquals(
			listOf(null, null, null, null),
			listOf("name", "{a: 1} + {b: 2}", "{a 1}", "{a: 1, a: 2}").map(::recordEntries),
		)
	}

	@Test
	fun eachArgumentIsTypedOrReadAndNothingIsLostWhenItCannotBeFields() {
		val stored = """{job: "orders, \"x\"", tries: 3, mode: "safe", force: true, filter: {since: 1}}"""
		val view = callArgsView(schema, stored) as CallArgsView.Fields

		assertEquals(
			mapOf(
				"job" to FunctionArg.Typed("orders, \"x\""),
				"tries" to FunctionArg.Typed("3"),
				"mode" to FunctionArg.Typed("\"safe\""),
				"force" to FunctionArg.Typed("true"),
				"filter" to FunctionArg.Read("{since: 1}"),
			),
			view.args,
		)
		assertEquals(stored, callArgsSource(view.fields, view.args))
		// A name is read; a typed value is quoted.
		assertEquals("""{job: name, tries: 3, mode: "safe", force: true, filter: {since: 1}}""", withCallArg(view, "job", FunctionArg.Read("name")))
		assertEquals("""{tries: 3, mode: "safe", force: true, filter: {since: 1}}""", withCallArg(view, "job", null))
		assertEquals("Expected integer", callArgIssue(view.fields.first { it.name == "tries" }, FunctionArg.Typed("2.5")))
		// Whole when a field would drop something.
		assertEquals(
			listOf(CallArgsView.Whole("{other: 1}"), CallArgsView.Whole("args"), CallArgsView.Whole("{job: 1}")),
			listOf(callArgsView(schema, "{other: 1}"), callArgsView(schema, "args"), callArgsView(null, "{job: 1}")),
		)
	}

	@Test
	fun aCallReadsBackAsItsCardWithItsResultNameAndIsNeverFlat() {
		val card = treeOf(call, offer) as StepDraft.Action

		assertEquals("found", card.result)
		assertEquals("found", resultShown(card, offer))
		assertEquals(call, stepOfDraft(card, offer, targetParams = listed(offer)))
		assertNull(stepOfDraft(card.copy(result = "Bad name"), offer, targetParams = listed(offer)))
		assertEquals(listOf("found"), setVariablesHere(listOf(card), "").map { it.name })
		assertNull(flatActions(listOf(card.copy(result = "")), offer))
		// A row that gives nothing names nothing.
		val told = StepDraft.Action("t", ActionDraft.Filled("tell_assistant", mapOf("when" to "now", "message" to "")))
		assertNull(resultShown(told, offer))
		assertNull(stepOfDraft(told.copy(result = "x"), offer, targetParams = listed(offer)))
	}

	@Test
	fun aDraftHoldingACallSavesAsAnUnnamedFunction() {
		val fresh = com.atelier_nyaarium.switchboard.assistant.newAutomationDraft(
			com.atelier_nyaarium.switchboard.assistant.EditContext(offer, emptyList()),
			"America/Los_Angeles",
		)!!
		val called = StepDraft.Action(
			"c",
			ActionDraft.Filled("mcp_call", mapOf("connection" to "ops", "tool" to "retry_job", "args" to "{queue: \"orders\", tries: 3}")),
			"found",
		)
		val timed = fresh.copy(trigger = com.atelier_nyaarium.switchboard.assistant.TriggerDraft.Time("18:00", setOf(1), "UTC"))
		val draft = timed.plusStep(com.atelier_nyaarium.switchboard.assistant.Slot(null, null, timed.steps.size), called)
		val none = com.atelier_nyaarium.switchboard.assistant.SourceFields(emptyList())
		val op = com.atelier_nyaarium.switchboard.assistant.functionSaveOf(draft, none, offer, false)

		val body = when (val function = op?.function) {
			is com.atelier_nyaarium.switchboard.proto.AutomationSaveFunction.Edit -> function.body
			is com.atelier_nyaarium.switchboard.proto.AutomationSaveFunction.Copy -> function.body
			null -> null
		}
		val stored = call.copy(args = JsonObject(call.args + ("args" to arg(StepArg.Expression("{queue: \"orders\", tries: 3}")))))
		assertEquals(stored, body?.let { com.atelier_nyaarium.switchboard.assistant.written(it).last() })
	}

	@Test
	fun aNewConnectionDropsItsToolAndArgumentsAndANewToolDropsItsArguments() {
		val row = offer.action("mcp_call")!!
		val held = ActionDraft.Filled("mcp_call", mapOf("connection" to "ops", "tool" to "retry_job", "args" to "{job: x}"))
		val values = { draft: ActionDraft -> (draft as ActionDraft.Filled).values }

		assertEquals(mapOf("connection" to "other", "tool" to "", "args" to ""), values(withPicked(held, row, row.param("connection")!!, "other")))
		assertEquals(mapOf("connection" to "ops", "tool" to "purge", "args" to ""), values(withPicked(held, row, row.param("tool")!!, "purge")))
		assertEquals(held, withPicked(held, row, row.param("tool")!!, "retry_job"))
	}

	@Test
	fun theScriptOffersConnectionsThenThatConnectionsToolsThenItsArgumentNames() {
		val labels = { source: String -> consoleAssist(source, source.length, SANDBOX_DESCRIPTION, SANDBOX_IDS, emptyMap()).completions.map { it.label } }

		assertEquals(listOf("Ops"), labels("mcp.call("))
		assertEquals(listOf("queue_status", "deploy_status", "retry_job", "purge_queue"), labels("mcp.call(\"Ops\", "))
		assertEquals(listOf("queue", "tries", "force"), labels("mcp.call(\"Ops\", \"retry_job\", {"))
		assertEquals(listOf("tries", "force"), labels("mcp.call(\"Ops\", \"retry_job\", {queue: \"a, b\", "))
		// A value's place offers names, not keys.
		assertEquals(false, "tries" in labels("mcp.call(\"Ops\", \"retry_job\", {queue: "))
		assertEquals("mcp.call", consoleAssist("mcp.call(\"Ops\", \"retry_job\", {", 30, SANDBOX_DESCRIPTION, SANDBOX_IDS, emptyMap()).hint?.name)
	}

	@Test
	fun aStepsServedValueIsDrawnByItsType() {
		val done = Protocol.Wire.RunOutcome.DONE.wire
		val waited = AutomationLastStep("0", "wait", outcome = done, value = ShownValue("7", "Number"))
		val set = AutomationLastStep("0", "variable", outcome = done, value = ShownValue("orders", "Text"))

		assertEquals(ValueLine("Last run waited: ", "7", ValueType.NUMBER, " min"), lastLineOf(StepDraft.Wait("w", "7"), waited))
		assertEquals(ValueLine("Last run evaluated: ", "\"orders\"", ValueType.TEXT), lastLineOf(StepDraft.Variable("v", "q", "\"orders\""), set))
		assertEquals("Last run: Done", lastLineOf(StepDraft.Variable("v", "q", "1"), set.copy(value = null))?.text)
	}

	@Test
	fun aRefusedToggleNeverShowsTheStoresOwnWords() {
		val row = sandboxRow()
		val lost = AutomationSaved.Refused("revision 3 is stored", heldRow = row.copy(revision = 3L))

		assertEquals(TOGGLE_CHANGED, toggleLine(lost, base = 2L))
		assertEquals("Not stored", toggleLine(AutomationSaved.Refused("not stored"), base = 2L))
	}

	private fun sandboxRow() = com.atelier_nyaarium.switchboard.proto.AutomationRow(
		"a",
		2L,
		com.atelier_nyaarium.switchboard.proto.Automation(
			enabled = true,
			trigger = com.atelier_nyaarium.switchboard.proto.AutomationTrigger.Interval(60L),
			actions = emptyList(),
		),
		"Every hour",
	)
}
