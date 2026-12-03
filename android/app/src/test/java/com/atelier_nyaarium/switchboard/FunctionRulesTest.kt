package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.ActionDraft
import com.atelier_nyaarium.switchboard.assistant.AutomationDraft
import com.atelier_nyaarium.switchboard.assistant.FunctionLine
import com.atelier_nyaarium.switchboard.assistant.FunctionParamDraft
import com.atelier_nyaarium.switchboard.assistant.DeviceOffer
import com.atelier_nyaarium.switchboard.assistant.RunsView
import com.atelier_nyaarium.switchboard.assistant.ValueRow
import com.atelier_nyaarium.switchboard.assistant.canAddParam
import com.atelier_nyaarium.switchboard.assistant.functionParamTypeText
import com.atelier_nyaarium.switchboard.assistant.deviceChoices
import com.atelier_nyaarium.switchboard.assistant.storeDeviceChoice
import com.atelier_nyaarium.switchboard.assistant.PointMode
import com.atelier_nyaarium.switchboard.assistant.ParamIssue
import com.atelier_nyaarium.switchboard.assistant.RunsDraft
import com.atelier_nyaarium.switchboard.assistant.StepDraft
import com.atelier_nyaarium.switchboard.assistant.RunsIssue
import com.atelier_nyaarium.switchboard.assistant.SaveAnswer
import com.atelier_nyaarium.switchboard.assistant.TypeWord
import com.atelier_nyaarium.switchboard.assistant.ValueIssue
import com.atelier_nyaarium.switchboard.assistant.ValueSource
import com.atelier_nyaarium.switchboard.assistant.automationDeleteTakes
import com.atelier_nyaarium.switchboard.assistant.automationDraftOf
import com.atelier_nyaarium.switchboard.assistant.functionLine
import com.atelier_nyaarium.switchboard.assistant.functionSaveOf
import com.atelier_nyaarium.switchboard.assistant.offerOf
import com.atelier_nyaarium.switchboard.assistant.paramTable
import com.atelier_nyaarium.switchboard.assistant.ParamArg
import com.atelier_nyaarium.switchboard.assistant.ParamLine
import com.atelier_nyaarium.switchboard.assistant.ParamRow
import com.atelier_nyaarium.switchboard.assistant.ParamTable
import com.atelier_nyaarium.switchboard.assistant.pickerChoices
import com.atelier_nyaarium.switchboard.assistant.pointedAt
import com.atelier_nyaarium.switchboard.assistant.pointedTo
import com.atelier_nyaarium.switchboard.assistant.plusFunctionParam
import com.atelier_nyaarium.switchboard.assistant.reachLine
import com.atelier_nyaarium.switchboard.assistant.RunsNote
import com.atelier_nyaarium.switchboard.assistant.runsIssue
import com.atelier_nyaarium.switchboard.assistant.runsView
import com.atelier_nyaarium.switchboard.assistant.saveAnswerOf
import com.atelier_nyaarium.switchboard.assistant.triggerGiven
import com.atelier_nyaarium.switchboard.assistant.valueIssue
import com.atelier_nyaarium.switchboard.assistant.valueNote
import com.atelier_nyaarium.switchboard.assistant.valueRows
import com.atelier_nyaarium.switchboard.assistant.argsByName
import com.atelier_nyaarium.switchboard.assistant.wireParams
import com.atelier_nyaarium.switchboard.assistant.withFunctionParam
import com.atelier_nyaarium.switchboard.assistant.withFunctionArg
import com.atelier_nyaarium.switchboard.assistant.withFunctionName
import com.atelier_nyaarium.switchboard.assistant.written
import com.atelier_nyaarium.switchboard.assistant.EditContext
import com.atelier_nyaarium.switchboard.assistant.SourceFields
import com.atelier_nyaarium.switchboard.proto.Automation
import com.atelier_nyaarium.switchboard.proto.AutomationAction
import com.atelier_nyaarium.switchboard.proto.AutomationFunction
import com.atelier_nyaarium.switchboard.proto.AutomationFunctionRow
import com.atelier_nyaarium.switchboard.proto.AutomationRow
import com.atelier_nyaarium.switchboard.proto.AutomationSaveFunction
import com.atelier_nyaarium.switchboard.proto.AutomationSaveRefusal
import com.atelier_nyaarium.switchboard.proto.AutomationTrigger
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationSaveResult
import com.atelier_nyaarium.switchboard.proto.FunctionParam
import com.atelier_nyaarium.switchboard.proto.FunctionReads
import com.atelier_nyaarium.switchboard.proto.FunctionStep
import com.atelier_nyaarium.switchboard.proto.StepArg
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.AutomationSaveRecord
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.AutomationSaveRefusalCode
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.GivenType
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.wireJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import com.atelier_nyaarium.switchboard.assistant.AutomationOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal val FN_OFFER = offerOf(SANDBOX_SERVES, away = false)

internal val CROSSING = AutomationTrigger.Crossing(SANDBOX_SENSOR, "temperature", "above", 26.0, 0.5, 1_800L)

internal fun literal(text: String) = buildJsonObject {
	put("kind", "literal")
	put("value", text)
}

internal fun plugStep(verb: String) = FunctionStep.Action(
	action = "device_set",
	args = JsonObject(mapOf("device" to literal(SANDBOX_DEVICE), "verb" to literal(verb))),
)

/** Listed rows only. */
internal fun listed(offer: AutomationOffer): com.atelier_nyaarium.switchboard.assistant.TargetParams =
	{ id -> offer.functions?.row(id)?.function?.params }

internal fun functionRow(
	id: String,
	name: String,
	users: List<String>,
	params: List<FunctionParam> = emptyList(),
	reads: FunctionReads = FunctionReads(emptyList(), emptyList()),
	steps: List<FunctionStep> = listOf(plugStep("on")),
	revision: Long = 3L,
) = AutomationFunctionRow(id, revision, AutomationFunction(name, params, steps), users, moves = false, reads = reads)

internal fun automationRow(id: String, sentence: String, actions: List<AutomationAction>) =
	AutomationRow(id, 2L, Automation(enabled = true, trigger = CROSSING, actions = actions), sentence)

class FunctionRulesTest {
	private val given = triggerGiven("crossing")
	private val tooWarm = functionRow("too-warm", "Too warm", listOf("mine", "downstairs"))
	private val frost = functionRow("frost", "Frost warning", listOf("outside"))
	private val rows = listOf(
		automationRow("mine", "My room thermometer above 26 °C", listOf(AutomationAction.RunFunction(function = "too-warm"))),
		automationRow("downstairs", "Downstairs thermometer above 26 °C", listOf(AutomationAction.RunFunction(function = "too-warm"))),
		automationRow("outside", "Outside below 2 °C", listOf(AutomationAction.RunFunction(function = "frost"))),
		automationRow("plain", "Every day at 18:00", listOf(AutomationAction.DeviceSet(SANDBOX_DEVICE, "on"))),
		automationRow("lost", "A newer build's", listOf(AutomationAction.RunFunction(function = "unread"))),
	)
	private fun argsByName(runs: RunsDraft.Pointing, args: Map<String, String>): Map<String, String> =
		runs.params.mapNotNull { row -> args[row.param.name]?.let { row.key to it } }.toMap()

	@Test
	fun eachValueSaysWhereItComesFromAndHowItsTypeReads() {
		val params = listOf(
			FunctionParam("reading", "number"),
			FunctionParam("device", "device"),
			FunctionParam("room", "text"),
			FunctionParam("times", "number"),
		)
		val shown = valueRows(params, given, mapOf("room" to "Bedroom", "times" to " "), measure = "temperature")

		assertEquals(
			listOf(
				TypeWord.Measure("temperature") to ValueSource.FromTrigger,
				TypeWord.Declared("device") to ValueSource.Mismatch(GivenType.TEXT, "device"),
				TypeWord.Declared("text") to ValueSource.Set("Bedroom"),
				TypeWord.Declared("number") to ValueSource.Unset,
			),
			shown.map { it.type to it.source },
		)
		// Sensor reads text.
		assertEquals(GivenType.TEXT, given.names.single { it.name == "device" }.type)
		assertEquals(listOf("reason", "id", "title", "url"), triggerGiven("event", eventFields = listOf("reason", "id")).eventFields)
		// No measure known: the type's own word.
		assertEquals(TypeWord.Given(GivenType.NUMBER), valueRows(params.take(1), given, emptyMap(), measure = null).single().type)
		assertEquals(ValueIssue.UNKNOWN_DEVICE, valueIssue(FunctionParam("lamp", "device"), "ff:ff", FN_OFFER))
		assertNull(valueIssue(FunctionParam("lamp", "device"), SANDBOX_DEVICE, FN_OFFER))
		assertEquals(ValueIssue.NOT_A_NUMBER, valueIssue(FunctionParam("times", "number"), "two", FN_OFFER))
		assertNull(valueIssue(FunctionParam("times", "number"), "3", FN_OFFER))
		assertEquals(listOf(ValueIssue.NOT_A_NUMBER, ValueIssue.NOT_A_NUMBER), listOf("NaN", "Infinity").map { valueIssue(FunctionParam("times", "number"), it, FN_OFFER) })
	}

	@Test
	fun deviceChoicesPutDeviceParamsBeforeDevicesAndStoreReferencesByKey() {
		val fn = functionRow(
			"choices",
			"Choices",
			listOf("mine"),
			params = listOf(FunctionParam("lamp", "device"), FunctionParam("room", "text"), FunctionParam("fan", "device")),
			steps = listOf(
				FunctionStep.Action(action = "device_set", args = JsonObject(mapOf("device" to literal("plug-a"), "verb" to literal("on")))),
			),
		)
		val offer = offerOf(SANDBOX_SERVES, away = false, functions = listOf(fn))
			.copy(devices = listOf(DeviceOffer("plug-a", "Plug A"), DeviceOffer("plug-b", "Plug B")))
		val stored = automationRow(
			"mine",
			"s",
			listOf(AutomationAction.RunFunction(function = "choices", args = buildJsonObject { put("lamp", "plug-a") })),
		)
		val draft = automationDraftOf(stored, EditContext(offer, emptyList()))!!
		val card = draft.steps.single() as StepDraft.Action
		val pointing = draft.runsDraft() as RunsDraft.Pointing
		val choices = deviceChoices(pointing.params, offer)

		assertEquals(listOf("lamp (parameter)", "fan (parameter)", "Plug A", "Plug B"), choices.map { it.label })
		val picked = draft
			.withAction(card.key) { storeDeviceChoice(card.action, "device", choices.first()) }
			.withFunctionParam(pointing.params.single { it.param.name == "lamp" }.key, FunctionParam("porch", "device"))
		val op = functionSaveOf(picked, SourceFields(emptyList()), offer, confirmed = false)!!
		val savedStep = written((op.function as AutomationSaveFunction.Edit).body).single() as FunctionStep.Action

		assertEquals(StepArg.Expression("porch"), wireJson.decodeFromJsonElement(StepArg.serializer(), savedStep.args.getValue("device")))
		assertEquals(
			buildJsonObject { put("porch", "plug-a") },
			(written(op.automation).single() as AutomationAction.RunFunction).args,
		)
	}

	@Test
	fun addParamNeedsAFunctionThatHoldsParamsBelowItsCap() {
		val empty = RunsView("", true, null, emptyList(), emptyList(), unique = false, makeUnique = false, unlisted = false, issue = null)
		val named = empty.copy(name = "Notify", paramsAllowed = true)
		val full = named.copy(values = (1..Protocol.Wire.FUNCTION_PARAMS_MAX).map { index ->
			ValueRow("v$index", TypeWord.Declared("text"), ValueSource.Unset, FunctionParam("v$index", "text"))
		})

		assertFalse(canAddParam(empty))
		assertTrue(canAddParam(named))
		assertFalse(canAddParam(full))
		assertFalse(canAddParam(named.copy(unlisted = true)))
	}

	@Test
	fun functionTypeWordsUseTheirDisplayLabels() {
		assertEquals(listOf("Device", "Text", "Number"), listOf("device", "text", "number").map(::functionParamTypeText))
	}

	@Test
	fun saveWaitsOnlyForWhatCannotBeWrittenAndValueLinesNeverBlock() {
		val blink = functionRow("blink", "Blink", listOf("mine"), params = listOf(FunctionParam("lamp", "device"), FunctionParam("times", "number")))
		val offer = offerOf(SANDBOX_SERVES, away = false, functions = listOf(blink, tooWarm, frost))
		val pointing = pointedAt(RunsDraft.Flat(emptyList()), "mine", blink, offer)
		fun issue(runs: RunsDraft) = runsIssue(runs, "mine", given, offer)
		fun note(runs: RunsDraft) = (runs as? RunsDraft.Pointing)?.let { pointed ->
			valueRows(pointed.wireParams(), given, pointed.argsByName(), measure = null).map { row -> row.param?.let { valueNote(it, row.source, offer) } }
		}
		val mistyped = pointing.copy(args = argsByName(pointing, mapOf("lamp" to SANDBOX_DEVICE, "times" to "two")))
		val set = pointing.copy(args = argsByName(pointing, mapOf("lamp" to SANDBOX_DEVICE, "times" to "3")))

		assertEquals(RunsIssue.NoSteps, issue(RunsDraft.Flat(emptyList())))
		assertNull(issue(RunsDraft.Flat(listOf(StepDraft.Action("plug", ActionDraft.Filled("device_set", mapOf("device" to SANDBOX_DEVICE, "verb" to "on")))))))
		val unknown = StepDraft.Action("unknown", ActionDraft.Unsupported(AutomationAction.Unknown("chime", buildJsonObject { put("kind", "chime") })))
		assertEquals(RunsIssue.NotAStep("unknown"), issue(RunsDraft.Pointing("new", 0L, "Chime", emptyList(), listOf(unknown), emptyMap(), AutomationAction.RunFunction(function = "new"), PointMode.NEW, null)))
		assertEquals(listOf<RunsIssue?>(null, null, null), listOf(pointing, mistyped, set).map(::issue))
		assertEquals(
			listOf(
				listOf(RunsNote.Unset("lamp"), RunsNote.Unset("times")),
				listOf(null, RunsNote.BadValue("times", ValueIssue.NOT_A_NUMBER)),
				listOf(null, null),
			),
			listOf(pointing, mistyped, set).map(::note),
		)
		// Clearing a shared name waits for Make unique.
		val shared = pointedAt(RunsDraft.Flat(emptyList()), "mine", tooWarm, offer).copy(name = "")
		assertEquals(RunsIssue.SharedName(2), issue(shared))
		assertNull(issue(shared.copy(mode = PointMode.UNIQUE)))
		assertNull(runsIssue(pointedAt(RunsDraft.Flat(emptyList()), "outside", frost, offer).copy(name = ""), "outside", given, offer))
	}

	@Test
	fun theRunsBlockLaysItsParametersOutAsOneTable() {
		val warm = functionRow(
			"warm",
			"Warm up",
			listOf("mine"),
			params = listOf(FunctionParam("room", "device"), FunctionParam("degrees", "number")),
			reads = FunctionReads(listOf("reading"), emptyList()),
		)
		val readsIt = functionRow("reads-it", "Reads it", listOf("mine"), params = listOf(FunctionParam("reading", "number")), reads = FunctionReads(listOf("reading"), emptyList()))
		val bare = functionRow("bare", "Bare", listOf("mine"), reads = FunctionReads(listOf("reading"), emptyList()))
		val offer = offerOf(SANDBOX_SERVES, away = false, functions = listOf(warm, readsIt, bare))
		val none = SourceFields(emptyList())
		fun pointed(fn: AutomationFunctionRow): AutomationDraft =
			automationDraftOf(automationRow("mine", "My room above 26 °C", listOf(AutomationAction.TellAssistant("now"))), EditContext(offer, emptyList()))!!.pointedTo(fn, offer)
		fun arg(draft: AutomationDraft, name: String, text: String): AutomationDraft =
			draft.withFunctionArg((draft.runsDraft() as RunsDraft.Pointing).params.single { it.param.name == name }.key, text)

		// Named: params then read.
		val table = paramTable(runsView(arg(arg(pointed(warm), "room", SANDBOX_DEVICE), "degrees", "21"), none, offer, emptyList())!!)
		assertEquals(listOf(true, true), listOf(table.header, table.add))
		assertEquals(listOf("room", "degrees", "reading"), table.rows.map { it.name })
		assertEquals(listOf(true, true, false), table.rows.map { it is ParamRow.Param })
		assertEquals(listOf(ParamArg.Own(SANDBOX_DEVICE), ParamArg.Own("21")), table.rows.take(2).map { (it as ParamRow.Param).arg })
		assertEquals(TypeWord.Measure("temperature"), (table.rows[2] as ParamRow.Given).type)
		assertEquals(listOf(null, null), table.rows.take(2).map { (it as ParamRow.Param).line })

		// Param the trigger gives.
		val given = paramTable(runsView(pointed(readsIt), none, offer, emptyList())!!)
		assertEquals(listOf(ParamArg.FromTrigger), given.rows.map { (it as ParamRow.Param).arg })
		assertEquals(listOf(TypeWord.Measure("temperature")), given.rows.map { (it as ParamRow.Param).type })
		assertEquals(0, given.rows.count { it is ParamRow.Given })

		// Unnamed, empty: head alone.
		val cleared = runsView(pointed(bare).withFunctionName(""), none, offer, emptyList())!!
		assertEquals(true, canAddParam(cleared))
		assertEquals(ParamTable(false, emptyList(), false), paramTable(cleared))
		val flat = runsView(automationDraftOf(automationRow("flat", "s", listOf(AutomationAction.DeviceSet(SANDBOX_DEVICE, "on"))), EditContext(offer, emptyList()))!!, none, offer, emptyList())!!
		assertEquals(ParamTable(false, emptyList(), false), paramTable(flat))

		// Unnamed, still holding parameters.
		val older = offer.copy(functions = offer.functions?.let { it.copy(served = it.served.copy(unnamed = null)) })
		val held = runsView(pointed(warm).withFunctionName(""), none, older, emptyList())!!
		val heldTable = paramTable(held)
		assertEquals(listOf(true, false), listOf(heldTable.header, heldTable.add))
		assertEquals(listOf("room", "degrees", "reading"), heldTable.rows.map { it.name })
		assertEquals(RunsIssue.NameWithParams, held.issue)

		val unnamed = runsView(pointed(warm).withFunctionName(""), none, offer, emptyList())!!
		val unnamedTable = paramTable(unnamed)
		assertEquals(listOf(true, false), listOf(unnamedTable.header, unnamedTable.add))
		assertEquals(listOf("room", "degrees", "reading"), unnamedTable.rows.map { it.name })

		// Blank-name issue.
		val blank = runsView(arg(arg(pointed(warm), "room", SANDBOX_DEVICE), "degrees", "21").plusFunctionParam(), none, offer, emptyList())!!
		val blankTable = paramTable(blank)
		val blankRow = blankTable.rows[2] as ParamRow.Param
		assertEquals("", blankRow.name)
		assertEquals(ParamLine.Issue(ParamIssue.EMPTY), blankRow.line)
		assertEquals(null, blank.values.last().note)
		assertEquals(null, blank.issue)
		assertEquals(listOf(null, null), blankTable.rows.take(2).map { (it as ParamRow.Param).line })
	}

	@Test
	fun declaredNamesAreValidatedAndClearedParamsStayWhereUnnamedIsHeld() {
		val sole = functionRow("solo", "Solo", listOf("mine"), steps = listOf(plugStep("on")))
		val base = pointedAt(RunsDraft.Flat(emptyList()), "mine", sole, FN_OFFER)
		val older = FN_OFFER.copy(functions = FN_OFFER.functions!!.copy(served = FN_OFFER.functions!!.served.copy(unnamed = null)))
		fun issue(params: List<FunctionParam>, name: String = "Solo", offer: AutomationOffer = FN_OFFER) =
			runsIssue(base.copy(name = name, params = params.mapIndexed { index, param ->
				base.params.getOrNull(index)?.copy(param = param) ?: FunctionParamDraft("value-$index", param)
			}), "mine", given, offer)

		assertEquals(RunsIssue.BadParam("", ParamIssue.EMPTY), issue(listOf(FunctionParam("", "text"))))
		assertEquals(RunsIssue.BadParam("Lamp", ParamIssue.INVALID), issue(listOf(FunctionParam("Lamp", "text"))))
		assertEquals(RunsIssue.BadParam("lamp", ParamIssue.DUPLICATE), issue(listOf(FunctionParam("lamp", "text"), FunctionParam("lamp", "number"))))
		assertNull(issue(listOf(FunctionParam("device", "text"))))
		assertEquals(RunsIssue.TooManyParams, issue((0..Protocol.Wire.FUNCTION_PARAMS_MAX).map { FunctionParam("v$it", "text") }))
		// Unnamed params need Gateway support.
		assertNull(issue(listOf(FunctionParam("lamp", "device")), name = ""))
		assertEquals(RunsIssue.NameWithParams, issue(listOf(FunctionParam("lamp", "device")), name = "", offer = older))
	}

	@Test
	fun listedReadsComeFirstAndUseTheActualGivenType() {
		val reads = FunctionReads(listOf("device", "reading", "lamp"), emptyList())
		val values = valueRows(listOf(FunctionParam("lamp", "device")), given, mapOf("lamp" to SANDBOX_DEVICE), "temperature", reads)

		assertEquals(listOf("device", "reading", "lamp"), values.map { it.name })
		assertEquals(listOf(ValueSource.FromTrigger, ValueSource.FromTrigger), values.take(2).map { it.source })
		assertEquals(TypeWord.Given(GivenType.TEXT), values.first().type)
	}

	@Test
	fun theListNamesEachRowsFunctionAndCountsOnlyAShared() {
		val functions = listOf(tooWarm, frost)

		val own = functionRow("fn-own", "", listOf("mine"), steps = listOf(FunctionStep.If(condition = "true", steps = listOf(plugStep("on"))), plugStep("off")))
		val pointing = automationRow("own", "Every day at 06:00", listOf(AutomationAction.RunFunction(function = "fn-own")))

		assertEquals(FunctionLine.Named("Too warm", 2), functionLine(rows[0], functions, FN_OFFER))
		assertEquals(FunctionLine.Named("Frost warning", null), functionLine(rows[2], functions, FN_OFFER))
		assertNull(functionLine(rows[3], functions, FN_OFFER))
		assertEquals(FunctionLine.Unlisted, functionLine(rows[4], functions, FN_OFFER))
		// Unnamed draws no line.
		assertNull(functionLine(pointing, functions + own, FN_OFFER))
		assertEquals(listOf("Downstairs thermometer above 26 °C"), reachLine(tooWarm, "mine", rows))
		assertEquals("Frost warning", automationDeleteTakes(rows[2], functions))
		assertNull(automationDeleteTakes(rows[0], functions))
		assertNull(automationDeleteTakes(rows[3], functions))
	}

	@Test
	fun thePickerListsWhatThisTriggerCouldRunMostUsedFirst() {
		val blink = functionRow("blink", "Blink", listOf("a", "b"), params = listOf(FunctionParam("lamp", "device"), FunctionParam("times", "number")))
		val notify = functionRow("notify", "Notify", listOf("c", "d"), params = listOf(FunctionParam("room", "text"), FunctionParam("reading", "number")))
		val off = functionRow("off", "Everything off", listOf("e", "f", "g"))
		val github = functionRow("wake", "Wake me", listOf("h", "i", "j", "k"), reads = FunctionReads(listOf("event"), listOf("reason")))
		val asText = functionRow("text", "Says a value", listOf("l"), params = listOf(FunctionParam("reading", "text")))
		val readsDevice = functionRow("reads-device", "Device read", listOf("m"), reads = FunctionReads(listOf("device"), emptyList()))

		val picked = pickerChoices(given, listOf(blink, notify, off, github, asText, readsDevice), measure = "temperature")

		assertEquals(listOf("off", "blink", "notify", "reads-device"), picked.map { it.function.id })
		assertEquals(listOf("room" to TypeWord.Declared("text"), "reading" to TypeWord.Measure("temperature")), picked[2].signature)
		assertEquals(3, picked[0].count)
		assertEquals(listOf("device" to TypeWord.Given(GivenType.TEXT)), picked.first { it.function.id == "reads-device" }.signature)
		// Current first, invalid marked.
		val current = pickerChoices(given, listOf(off, blink.copy(invalid = "x")), measure = null, current = "blink")
		assertEquals(listOf(Triple("blink", true, "x"), Triple("off", false, null)), current.map { Triple(it.function.id, it.current, it.invalid) })
	}

	@Test
	fun aSaveAnswerIsReadByItsCode() {
		val stored = automationRow("mine", "s", listOf(AutomationAction.RunFunction(function = "too-warm")))
		assertEquals(SaveAnswer.Stored(stored, tooWarm), saveAnswerOf(ConsoleAutomationSaveResult(stored = true, automation = stored, function = tooWarm)))
		assertEquals(
			SaveAnswer.Confirm(listOf("Send to IFTTT")),
			saveAnswerOf(ConsoleAutomationSaveResult(stored = false, refusal = AutomationSaveRefusal(code = "confirm", labels = listOf("Send to IFTTT")))),
		)
		assertEquals(
			SaveAnswer.Placeholder(AutomationSaveRecord.FUNCTION, "1", "message", 3L, 9L),
			saveAnswerOf(
				ConsoleAutomationSaveResult(
					stored = false,
					refusal = AutomationSaveRefusal(code = "placeholder", record = "function", path = "1", param = "message", start = 3L, end = 9L),
				),
			),
		)
		val changed = AutomationSaveRefusal(code = "changed", record = "function", revision = 5L)
		assertEquals(SaveAnswer.Refused(AutomationSaveRefusalCode.CHANGED, changed), saveAnswerOf(ConsoleAutomationSaveResult(stored = false, refusal = changed)))
		val later = AutomationSaveRefusal(code = "later_word")
		assertEquals(SaveAnswer.Refused(null, later), saveAnswerOf(ConsoleAutomationSaveResult(stored = false, refusal = later)))
	}
}
