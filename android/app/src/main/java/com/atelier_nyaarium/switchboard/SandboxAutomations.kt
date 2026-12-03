package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.SourceFields
import com.atelier_nyaarium.switchboard.assistant.ExpressionType
import com.atelier_nyaarium.switchboard.assistant.TRIGGER_EVENT
import com.atelier_nyaarium.switchboard.assistant.UnfollowedFunction
import com.atelier_nyaarium.switchboard.assistant.WalkAction
import com.atelier_nyaarium.switchboard.assistant.WalkEntry
import com.atelier_nyaarium.switchboard.assistant.WalkStep
import com.atelier_nyaarium.switchboard.assistant.fitOf
import com.atelier_nyaarium.switchboard.assistant.kindOf
import com.atelier_nyaarium.switchboard.assistant.movesWithHome
import com.atelier_nyaarium.switchboard.assistant.pointerOf
import com.atelier_nyaarium.switchboard.assistant.triggerGiven
import kotlinx.serialization.json.JsonElement
import com.atelier_nyaarium.switchboard.proto.AutomationFunction
import com.atelier_nyaarium.switchboard.proto.AutomationFunctionRow
import com.atelier_nyaarium.switchboard.proto.AutomationFunctionServes
import com.atelier_nyaarium.switchboard.proto.AutomationStatementOffer
import com.atelier_nyaarium.switchboard.proto.AutomationSaveFunction
import com.atelier_nyaarium.switchboard.proto.AutomationSaveRefusal
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationSaveResult
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationCheckResult
import com.atelier_nyaarium.switchboard.proto.ConsoleOp
import com.atelier_nyaarium.switchboard.proto.ConsoleDescribeResult
import com.atelier_nyaarium.switchboard.proto.ConsoleScriptParseResult
import com.atelier_nyaarium.switchboard.proto.ConsoleScriptPrintResult
import com.atelier_nyaarium.switchboard.proto.ScriptIssue
import com.atelier_nyaarium.switchboard.proto.ScriptStatement
import com.atelier_nyaarium.switchboard.proto.ShownValue
import com.atelier_nyaarium.switchboard.assistant.stepsOf
import com.atelier_nyaarium.switchboard.assistant.written
import com.atelier_nyaarium.switchboard.proto.FunctionParam
import com.atelier_nyaarium.switchboard.proto.FunctionReads
import com.atelier_nyaarium.switchboard.proto.FunctionStep
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.StepArg
import com.atelier_nyaarium.switchboard.proto.SwitchCase
import kotlinx.serialization.json.JsonObject
import com.atelier_nyaarium.switchboard.assistant.reached
import com.atelier_nyaarium.switchboard.assistant.functionsRunBy
import com.atelier_nyaarium.switchboard.assistant.reachOver
import com.atelier_nyaarium.switchboard.proto.Automation
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleStringPart
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleToken
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleTokenKind
import com.atelier_nyaarium.switchboard.liveconsole.everyToken
import com.atelier_nyaarium.switchboard.liveconsole.lexConsole
import com.atelier_nyaarium.switchboard.liveconsole.lexConsoleText
import com.atelier_nyaarium.switchboard.proto.AutomationAction
import com.atelier_nyaarium.switchboard.proto.AutomationActionOffer
import com.atelier_nyaarium.switchboard.proto.AutomationActionOption
import com.atelier_nyaarium.switchboard.proto.AutomationActionParam
import com.atelier_nyaarium.switchboard.assistant.conditionOf
import com.atelier_nyaarium.switchboard.assistant.valuesOf
import com.atelier_nyaarium.switchboard.proto.AutomationConditionServes
import com.atelier_nyaarium.switchboard.proto.AutomationGateServes
import com.atelier_nyaarium.switchboard.proto.FieldTypes
import com.atelier_nyaarium.switchboard.proto.AutomationPlaceholderSpan
import com.atelier_nyaarium.switchboard.proto.AutomationIssue
import com.atelier_nyaarium.switchboard.proto.AutomationNumberOffer
import com.atelier_nyaarium.switchboard.proto.AutomationDeviceOffer
import com.atelier_nyaarium.switchboard.proto.AutomationConditionIssue
import com.atelier_nyaarium.switchboard.proto.AutomationPreviewCondition
import com.atelier_nyaarium.switchboard.proto.AutomationLastRun
import com.atelier_nyaarium.switchboard.proto.AutomationLastStep
import com.atelier_nyaarium.switchboard.proto.AutomationPreviewPlaceholder
import com.atelier_nyaarium.switchboard.proto.AutomationExpressionIssue
import com.atelier_nyaarium.switchboard.proto.AutomationExpressionPreview
import com.atelier_nyaarium.switchboard.proto.ExpressionBand
import com.atelier_nyaarium.switchboard.proto.AutomationPreviewMatch
import com.atelier_nyaarium.switchboard.proto.AutomationPreviewVariable
import com.atelier_nyaarium.switchboard.proto.AutomationRow
import com.atelier_nyaarium.switchboard.proto.AutomationServes
import com.atelier_nyaarium.switchboard.proto.AutomationTrigger
import com.atelier_nyaarium.switchboard.proto.AutomationTriggerVariable
import com.atelier_nyaarium.switchboard.proto.AutomationTriggerOffer
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationDeleteResult
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationPreviewResult
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationPutResult
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.util.Locale

private const val AUTOMATION_ROUND_TRIP_MS = 400L
private const val OLDER_GATEWAY = "unknown op automation_put"

private const val SANDBOX_UNFIT = "It does not fit its function."
private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
internal const val SANDBOX_SENSOR = "ce:1c:44:06:3c:5d"
internal const val SANDBOX_DEVICE = "aa:bb:cc:dd:ee:01"
private const val SANDBOX_BACKLOG = "watches.result(\"Queues\").queues.max(\"backlog\")"

/** Changes on first check. */
internal const val SANDBOX_CHANGING_FUNCTION = "night-lamp"

private fun choice(name: String, label: String, vararg options: Pair<String, String>) =
	AutomationActionParam(name, label, "choice", options = options.map { (value, shown) -> AutomationActionOption(value, shown) })

private fun trigger(kind: String, vararg variables: Pair<String, String>) =
	AutomationTriggerOffer(kind, variables.map { (name, description) -> AutomationTriggerVariable(name, description) })

/** What the full sandbox Gateway says it holds. */
internal val SANDBOX_SERVES = AutomationServes(
	triggers = listOf(
		trigger("event", "event" to "The event; its fields by name", "source" to "The source's name"),
		trigger("value", "value" to "The value it became", "field" to "The field's name"),
		trigger(
			"crossing",
			"reading" to "The reading now",
			"device" to "The device's name",
			"measure" to "What it measures",
			"threshold" to "The threshold",
		),
		trigger("expression", "value" to "The expression's value", "threshold" to "A number's threshold"),
		trigger("time", "time" to "The time it fired"),
		trigger("interval", "time" to "The time it fired"),
	),
	actions = listOf(
		AutomationActionOffer(
			"tell_assistant",
			"Tell the assistant",
			confirm = false,
			home = true,
			params = listOf(
				choice("when", "When", "now" to "Now", "quietly" to "Quietly"),
				AutomationActionParam("message", "Message", "text", max = 1_000L, lines = true, optional = true),
			),
		),
		AutomationActionOffer(
			"device_set",
			"Set device",
			confirm = false,
			home = false,
			params = listOf(
				AutomationActionParam("device", "Device", "device"),
				choice("verb", "Set", "on" to "On", "off" to "Off", "toggle" to "Toggle"),
			),
		),
		AutomationActionOffer(
			"ifttt_trigger",
			"Send to IFTTT",
			confirm = true,
			home = true,
			params = listOf(AutomationActionParam("event", "Event name", "word", max = 80L)) +
				(1..3).map { AutomationActionParam("value$it", "Value $it", "text", max = 500L, optional = true) },
		),
		AutomationActionOffer(
			"mcp_call",
			"Call MCP tool",
			confirm = true,
			home = false,
			params = listOf(
				AutomationActionParam("connection", "Connection", "connection"),
				AutomationActionParam("tool", "Tool", "tool", max = 128L),
				AutomationActionParam("args", "Arguments", "record", optional = true),
			),
			gives = "json",
		),
		AutomationActionOffer(
			"run_function",
			"Run function",
			confirm = false,
			home = false,
			params = listOf(
				AutomationActionParam("function", "Function", "function"),
				AutomationActionParam("args", "Arguments", "args", optional = true),
			),
		),
	),
	functions = AutomationFunctionServes(
		max = Protocol.Wire.FUNCTIONS_MAX.toLong(),
		steps = listOf("tell_assistant", "device_set", "ifttt_trigger", "mcp_call"),
		paramTypes = listOf("device", "text", "number"),
		statements = listOf(
			AutomationStatementOffer("action", "Action"),
			AutomationStatementOffer("if", "If"),
			AutomationStatementOffer("switch", "Switch"),
			AutomationStatementOffer("loop", "Loop"),
			AutomationStatementOffer("variable", "Variable"),
			AutomationStatementOffer("run_function", "Run function"),
			AutomationStatementOffer("wait", "Wait"),
			AutomationStatementOffer("try", "Try"),
			AutomationStatementOffer("throw", "Throw"),
			AutomationStatementOffer("parallel", "Parallel"),
			AutomationStatementOffer("start", "Start task"),
			AutomationStatementOffer("await", "Await task"),
			AutomationStatementOffer("break", "Break"),
			AutomationStatementOffer("continue", "Continue"),
			AutomationStatementOffer("return", "Return"),
			AutomationStatementOffer("comment", "Comment"),
			AutomationStatementOffer("unparsed", "Script with errors"),
		),
		unnamed = true,
		script = true,
	),
	conditions = AutomationConditionServes(FieldTypes.OPERATOR_LABELS.keys.toList(), Protocol.Wire.CONDITION_VALUES_MAX.toLong()),
	gate = AutomationGateServes(hold = true, quiet = true),
	numbers = listOf(
		AutomationNumberOffer(SANDBOX_SENSOR, "temperature", "Outside thermometer temperature", "C", 1L),
		AutomationNumberOffer(SANDBOX_SENSOR, "humidity", "Outside thermometer humidity", "%", 0L),
	),
	devices = listOf(AutomationDeviceOffer(SANDBOX_DEVICE, "Desk lamp")),
)

private const val SANDBOX_SCRIPT = "assistant.tell(\"quietly\", \"It is {reading}.\")\ndevices.set(\"Desk lamp\", \"on\")"

private const val SANDBOX_SCRIPT_ONLY = "The emulator reads only its own script."

private const val SANDBOX_RETRY_FUNCTION = "fn-retry"

private const val SANDBOX_RETRY_SCRIPT = "queue = \"orders\"\nwhile (true) {\n\tretried = mcp.call(\"Ops\", \"retry_job\", {queue: queue, tries: 2})\n" +
	"\tif (retried.count == 0) {\n\t\tbreak\n\t}\n\twait(1)\n}\nassistant.tell(\"now\", \"Retried {retried.count} jobs in {queue}.\")"

/** One shelf for both hosts. */
internal val sandboxAutomations by lazy { SandboxAutomationGateway() }

private const val KIND = "kind"

private const val IFTTT = "ifttt_trigger"
private const val MCP_CALL = "mcp_call"

private fun fahrenheit(celsius: Double): String = String.format(Locale.ROOT, "%.1f", celsius * 9 / 5 + 32)

private fun literalOf(arg: JsonElement): JsonElement? =
	(runIsolated { wireJson.decodeFromJsonElement(StepArg.serializer(), arg) }.getOrNull() as? StepArg.Literal)?.value

private fun isDot(token: ConsoleToken?): Boolean = token?.kind == ConsoleTokenKind.PUNCT && token.text == "."

private fun variablesRead(tokens: List<ConsoleToken>, variables: MutableSet<String>, fields: MutableSet<String>) {
	for ((at, token) in tokens.withIndex()) {
		placeholdersRead(token.parts.orEmpty(), variables, fields)
		val key = tokens.getOrNull(at + 1)?.let { it.kind == ConsoleTokenKind.PUNCT && it.text == ":" } == true
		if (token.kind != ConsoleTokenKind.IDENT || isDot(tokens.getOrNull(at - 1)) || key) continue
		variables += token.text
		val member = tokens.getOrNull(at + 2)?.takeIf { isDot(tokens.getOrNull(at + 1)) && it.kind == ConsoleTokenKind.IDENT }
		if (token.text == "event" && member != null) fields += member.text
	}
}

private fun placeholdersOf(text: String): List<ConsoleStringPart.Placeholder> =
	lexConsoleText(text).filterIsInstance<ConsoleStringPart.Placeholder>()

private fun ConsoleStringPart.Placeholder.name(): String? =
	tokens.singleOrNull()?.takeIf { it.kind == ConsoleTokenKind.IDENT }?.text

private fun ConsoleStringPart.Placeholder.root(): String? =
	tokens.firstOrNull()?.takeIf { it.kind == ConsoleTokenKind.IDENT }?.text

private fun ConsoleStringPart.Placeholder.written(text: String): String =
	text.substring(start + 1, if (closed) end - 1 else end).trim()

private fun placeholdersRead(parts: List<ConsoleStringPart>, variables: MutableSet<String>, fields: MutableSet<String>) {
	for (part in parts) if (part is ConsoleStringPart.Placeholder) variablesRead(part.tokens, variables, fields)
}

/** Variables its steps read. */
internal fun sandboxReads(function: AutomationFunction): FunctionReads {
	val variables = sortedSetOf<String>()
	val fields = sortedSetOf<String>()
	for (step in written(function)) {
		val args = (step as? FunctionStep.Action)?.args ?: continue
		for (arg in args.values) {
			when (val held = runIsolated { wireJson.decodeFromJsonElement(StepArg.serializer(), arg) }.getOrNull()) {
				is StepArg.Expression -> variablesRead(lexConsole(held.text), variables, fields)
				is StepArg.Literal -> (held.value as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { text ->
					placeholdersRead(lexConsoleText(text), variables, fields)
				}
				null -> Unit
			}
		}
	}
	// Variables its own steps set.
	variables.removeAll(setVariables(function))
	return FunctionReads(variables.toList(), fields.toList())
}

/** Variables and results its steps name. */
private fun setVariables(function: AutomationFunction): Set<String> = stepsOf(function).flatMap { step ->
	when (step) {
		is FunctionStep.Variable -> listOf(step.name)
		is FunctionStep.Action -> listOfNotNull(step.`as`)
		is FunctionStep.Loop -> listOfNotNull(step.init?.name, step.increment?.name, step.name)
		else -> emptyList()
	}
}.toSet()

/** A save keeps the held sentence. */
private fun savedSentence(automation: Automation, held: AutomationRow?): String =
	automation.label ?: held?.sentence ?: "Automation"

/** The second Gateway refuses as an older build; the empty one lists none. */
internal class SandboxAutomationGateway(
	private val now: () -> Long = System::currentTimeMillis,
	private val pause: suspend () -> Unit = { delay(AUTOMATION_ROUND_TRIP_MS) },
) : AutomationGateway {
	private val shelves = mutableMapOf<String, List<AutomationRow>>()

	private fun github(id: String, field: String, values: List<String>, ranAgoMs: Long?, sentence: String): AutomationRow {
		val automation = Automation(
			enabled = true,
			trigger = AutomationTrigger.Event("github", listOf(conditionOf(field, "is", values))),
			actions = listOf(AutomationAction.TellAssistant("now")),
		)
		return AutomationRow(id, 1L, automation, sentence, lastRanAt = ranAgoMs?.let { now() - it })
	}

	private fun crossing(id: String, direction: String, threshold: Double, enabled: Boolean, ranAgoMs: Long?, sentence: String): AutomationRow {
		val automation = Automation(
			enabled = enabled,
			trigger = AutomationTrigger.Crossing(SANDBOX_SENSOR, "temperature", direction, threshold, 0.5, coolDownSec = 600L),
			actions = listOf(AutomationAction.TellAssistant("quietly")),
		)
		return AutomationRow(id, 4L, automation, sentence, lastRanAt = ranAgoMs?.let { now() - it })
	}

	private fun backlog(): AutomationRow {
		val automation = Automation(
			enabled = true,
			trigger = AutomationTrigger.Expression(
				source = SANDBOX_BACKLOG,
				type = "number",
				band = ExpressionBand("above", 500.0, 50.0),
				coolDownSec = 3_600L,
				holdSec = 900L,
				quietSec = 600L,
			),
			actions = listOf(AutomationAction.TellAssistant("now")),
		)
		return AutomationRow("queue-backlog", 1L, automation, "$SANDBOX_BACKLOG goes above 500")
	}

	private fun evening(): AutomationRow {
		val automation = Automation(
			enabled = true,
			trigger = AutomationTrigger.Time("18:00", (1L..7L).toList(), "America/Los_Angeles"),
			actions = listOf(
				AutomationAction.DeviceSet(SANDBOX_DEVICE, "on"),
				AutomationAction.TellAssistant("quietly", "The desk lamp is on. It is {time}."),
			),
		)
		return AutomationRow(
			"evening",
			2L,
			automation,
			"Every day at 18:00",
			lastRanAt = now() - 20 * HOUR_MS,
			nextRunAt = now() + 4 * HOUR_MS,
		)
	}

	private fun pointing(id: String, trigger: AutomationTrigger, function: String, sentence: String, args: Map<String, String> = emptyMap()): AutomationRow {
		val automation = Automation(
			enabled = true,
			trigger = trigger,
			actions = listOf(
				AutomationAction.RunFunction(
					function = function,
					args = args.takeIf { it.isNotEmpty() }?.let { held -> JsonObject(held.mapValues { JsonPrimitive(it.value) }) },
				),
			),
		)
		return AutomationRow(id, 1L, automation, sentence)
	}

	private fun stepArg(arg: StepArg) = wireJson.encodeToJsonElement(StepArg.serializer(), arg)

	private fun step(action: String, vararg args: Pair<String, StepArg>) =
		FunctionStep.Action(action = action, args = JsonObject(args.associate { (name, arg) -> name to stepArg(arg) }))

	/** The seed the canned script reads as. */
	private val tooWarmSteps by lazy {
		listOf(
			step("tell_assistant", "when" to StepArg.Literal(JsonPrimitive("quietly")), "message" to StepArg.Literal(JsonPrimitive("It is {reading}."))),
			step("device_set", "device" to StepArg.Literal(JsonPrimitive(SANDBOX_DEVICE)), "verb" to StepArg.Literal(JsonPrimitive("on"))),
		)
	}

	/** A call whose result a later step reads. */
	private val retrySteps by lazy {
		listOf(
			FunctionStep.Variable("queue", StepArg.Literal(JsonPrimitive("orders"))),
			FunctionStep.Loop(
				mode = "while",
				condition = "true",
				steps = listOf(
					FunctionStep.Action(
						action = "mcp_call",
						args = JsonObject(
							mapOf(
								"connection" to stepArg(StepArg.Literal(JsonPrimitive("sandbox-mcp"))),
								"tool" to stepArg(StepArg.Literal(JsonPrimitive("retry_job"))),
								"args" to stepArg(StepArg.Expression("{queue: queue, tries: 2}")),
							),
						),
						`as` = "retried",
					),
					FunctionStep.If("retried.count == 0", steps = listOf(FunctionStep.Break)),
					FunctionStep.Wait(StepArg.Literal(JsonPrimitive(1))),
				),
			),
			step("tell_assistant", "when" to StepArg.Literal(JsonPrimitive("now")), "message" to StepArg.Literal(JsonPrimitive("Retried {retried.count} jobs in {queue}."))),
		)
	}

	/** Revision and body, by id. */
	private val functionShelves = mutableMapOf<String, MutableMap<String, Pair<Long, AutomationFunction>>>()

	private var copies = 0
	private val changedFunctionChecks = mutableSetOf<String>()

	private fun functions(gatewayId: String) = functionShelves.getOrPut(gatewayId) {
		if (gatewayId == EMPTY_GATEWAY) return@getOrPut mutableMapOf()
		mutableMapOf(
			"too-warm" to (2L to AutomationFunction(name = "Too warm", params = emptyList(), steps = tooWarmSteps)),
			SANDBOX_RETRY_FUNCTION to (1L to AutomationFunction(name = "Retry failed jobs", params = emptyList(), steps = retrySteps)),
			"blink" to (1L to AutomationFunction(
				name = "Blink",
				params = listOf(FunctionParam("lamp", "device"), FunctionParam("message", "text")),
				steps = listOf(
					step("device_set", "device" to StepArg.Expression("lamp"), "verb" to StepArg.Literal(JsonPrimitive("toggle"))),
					step("tell_assistant", "when" to StepArg.Literal(JsonPrimitive("now")), "message" to StepArg.Literal(JsonPrimitive("{message}"))),
				),
			)),
			"fn-humid" to (1L to AutomationFunction(
				name = "",
				params = emptyList(),
				steps = listOf(
					FunctionStep.If(
						condition = "reading > 60",
						steps = listOf(step("device_set", "device" to StepArg.Literal(JsonPrimitive(SANDBOX_DEVICE)), "verb" to StepArg.Literal(JsonPrimitive("on")))),
						`else` = listOf(step("tell_assistant", "when" to StepArg.Literal(JsonPrimitive("quietly")), "message" to StepArg.Literal(JsonPrimitive("Dry enough.")))),
					),
					FunctionStep.Try(
						steps = listOf(step("device_set", "device" to StepArg.Literal(JsonPrimitive(SANDBOX_DEVICE)), "verb" to StepArg.Literal(JsonPrimitive("off")))),
						catch = listOf(step("tell_assistant", "when" to StepArg.Literal(JsonPrimitive("now")), "message" to StepArg.Literal(JsonPrimitive("The lamp did not answer.")))),
					),
				),
			)),
			"fn-reason" to (1L to AutomationFunction(
				name = "",
				params = emptyList(),
				steps = listOf(
					FunctionStep.Switch(
						subject = "event.reason",
						cases = listOf(
							SwitchCase(listOf("mention"), listOf(step("tell_assistant", "when" to StepArg.Literal(JsonPrimitive("now"))))),
							SwitchCase(
								listOf("review_requested", "assign"),
								listOf(step("device_set", "device" to StepArg.Literal(JsonPrimitive(SANDBOX_DEVICE)), "verb" to StepArg.Literal(JsonPrimitive("on")))),
							),
						),
						default = listOf(
							FunctionStep.If(
								condition = "event.repository == \"switchboard\"",
								steps = listOf(step("tell_assistant", "when" to StepArg.Literal(JsonPrimitive("quietly")))),
								`else` = listOf(
									FunctionStep.If(
										condition = "event.type == \"Release\"",
										steps = listOf(step("tell_assistant", "when" to StepArg.Literal(JsonPrimitive("now")))),
									),
								),
							),
						),
					),
				),
			)),
			SANDBOX_CHANGING_FUNCTION to (1L to AutomationFunction(
				name = "Night lamp",
				params = emptyList(),
				steps = listOf(
					step("device_set", "device" to StepArg.Literal(JsonPrimitive(SANDBOX_DEVICE)), "verb" to StepArg.Literal(JsonPrimitive("off"))),
				),
			)),
		)
	}

	/** Unreferenced functions stay unlisted. */
	private fun functionRows(gatewayId: String): List<AutomationFunctionRow> = functions(gatewayId).mapNotNull { (id, held) ->
		val users = shelf(gatewayId).filter { pointerOf(it.automation) == id }
		val runBy = functions(gatewayId).filter { (other, body) -> other != id && id in functionsRunBy(body.second) }.keys.toList()
		if (users.isEmpty() && runBy.isEmpty()) return@mapNotNull null
		AutomationFunctionRow(
			id,
			held.first,
			held.second,
			users.map(AutomationRow::id),
			moves = users.any { row -> movesWithHome(row.automation) },
			reads = sandboxReads(held.second),
			runBy = runBy,
		)
	}

	private fun shelf(gatewayId: String): List<AutomationRow> = shelves.getOrPut(gatewayId) {
		if (gatewayId == EMPTY_GATEWAY) {
			emptyList()
		} else {
			listOf(
				github("reviews", "reason", listOf("review_requested"), 3 * HOUR_MS, "GitHub: reason is review requested"),
				github("mentions", "reason", listOf("mention"), null, "GitHub: reason is mention"),
				github("subscribed", "reason", listOf("subscribed"), 26 * HOUR_MS, "GitHub: reason is subscribed"),
				github("pulls", "type", listOf("PullRequest", "Release"), 40 * MINUTE_MS, "GitHub: type is any of pull request, release"),
				crossing(
					"threshold-ce1c44063c5d-temperature-low",
					"below",
					2.0,
					enabled = true,
					ranAgoMs = 26 * HOUR_MS,
					sentence = "Outside thermometer temperature goes below 35.6 °F",
				),
				crossing("outside-hot", "above", 30.0, enabled = false, ranAgoMs = null, sentence = "Outside thermometer temperature goes above 86.0 °F"),
				backlog(),
				evening(),
				pointing(
					"warm-room",
					AutomationTrigger.Crossing(SANDBOX_SENSOR, "temperature", "above", 26.0, 0.5, coolDownSec = 1_800L),
					"too-warm",
					"Outside thermometer temperature goes above 78.8 °F",
				).copy(
					lastRun = AutomationLastRun(
						at = now() - HOUR_MS,
						revision = 1L,
						steps = listOf(
							AutomationLastStep("0", "run_function", outcome = Protocol.Wire.RunOutcome.FAILED.wire, reason = "its function failed", startMs = 0, endMs = 600_000),
							AutomationLastStep("0.0", "tell_assistant", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = "too-warm", startMs = 0, endMs = 200),
							AutomationLastStep("0.1", "device_set", outcome = Protocol.Wire.RunOutcome.FAILED.wire, reason = "it could not be reached", function = "too-warm", startMs = 200, endMs = 600_000),
						),
						running = false,
					),
				),
				pointing(
					"warm-hall",
					AutomationTrigger.Crossing(SANDBOX_SENSOR, "temperature", "above", 28.0, 0.5, coolDownSec = 1_800L),
					"too-warm",
					"Outside thermometer temperature goes above 82.4 °F",
				).copy(
					lastRun = AutomationLastRun(
						at = now() - 3 * HOUR_MS,
						revision = 1L,
						steps = listOf(
							AutomationLastStep("0", "run_function", outcome = Protocol.Wire.RunOutcome.DONE.wire, startMs = 0, endMs = 900),
							AutomationLastStep("0.0", "tell_assistant", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = "too-warm", startMs = 0, endMs = 300),
							AutomationLastStep("0.1", "device_set", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = "too-warm", startMs = 300, endMs = 900),
						),
						running = false,
					),
				),
				pointing(
					"blink-evening",
					AutomationTrigger.Time("19:00", (1L..7L).toList(), "America/Los_Angeles"),
					"blink",
					"Every day at 19:00",
					mapOf("lamp" to SANDBOX_DEVICE, "message" to "Good night"),
				).copy(
					lastRun = AutomationLastRun(
						at = now() - 90_000,
						revision = 1L,
						steps = listOf(
							AutomationLastStep("0", "run_function", startMs = 0),
							AutomationLastStep("0.0", "device_set", function = "blink", startMs = 0, retrying = true),
						),
						active = "0.0",
						running = true,
					),
				),
				pointing(
					"blink-morning",
					AutomationTrigger.Time("07:00", (1L..7L).toList(), "America/Los_Angeles"),
					"blink",
					"Every day at 07:00",
					mapOf("lamp" to SANDBOX_DEVICE, "message" to "Good morning"),
				),
				pointing("retry", AutomationTrigger.Interval(60L), SANDBOX_RETRY_FUNCTION, "Every hour").copy(
					lastRun = AutomationLastRun(
						at = now() - 20 * MINUTE_MS,
						revision = 1L,
						steps = listOf(
							AutomationLastStep("0", "run_function", outcome = Protocol.Wire.RunOutcome.DONE.wire),
							AutomationLastStep("0.0", "variable", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = SANDBOX_RETRY_FUNCTION, value = ShownValue("orders", "Text")),
							AutomationLastStep("0.1", "loop", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = SANDBOX_RETRY_FUNCTION, value = ShownValue("true", "Boolean"), passes = 14L),
							AutomationLastStep("0.1.0.0", "mcp_call", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = SANDBOX_RETRY_FUNCTION),
							AutomationLastStep("0.1.0.1", "if", outcome = Protocol.Wire.RunOutcome.DONE.wire, side = "then", function = SANDBOX_RETRY_FUNCTION),
							AutomationLastStep("0.1.0.1.0.0", "break", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = SANDBOX_RETRY_FUNCTION),
							AutomationLastStep("0.1.0.2", "wait", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = SANDBOX_RETRY_FUNCTION, value = ShownValue("1", "Number")),
							AutomationLastStep("0.2", "tell_assistant", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = SANDBOX_RETRY_FUNCTION),
						),
						running = false,
					),
				),
				pointing("lamp-off", AutomationTrigger.Time("23:00", (1L..7L).toList(), "America/Los_Angeles"), SANDBOX_CHANGING_FUNCTION, "Every day at 23:00"),
				pointing("by-reason", AutomationTrigger.Event("github", emptyList()), "fn-reason", "GitHub: every event").copy(
					lastRun = AutomationLastRun(
						at = now() - 30 * MINUTE_MS,
						revision = 1L,
						steps = listOf(
							AutomationLastStep("0", "run_function", outcome = Protocol.Wire.RunOutcome.DONE.wire),
							AutomationLastStep("0.0", "switch", outcome = Protocol.Wire.RunOutcome.DONE.wire, case = 1L, function = "fn-reason", value = ShownValue("assign", "Text")),
							AutomationLastStep("0.0.1.0", "device_set", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = "fn-reason"),
						),
						running = false,
					),
				),
				pointing(
					"humid",
					AutomationTrigger.Crossing(SANDBOX_SENSOR, "humidity", "above", 60.0, 2.0, coolDownSec = 600L),
					"fn-humid",
					"Outside thermometer humidity goes above 60 %",
				).copy(
					lastRun = AutomationLastRun(
						at = now() - 2 * HOUR_MS,
						revision = 1L,
						steps = listOf(
							AutomationLastStep("0", "run_function", outcome = Protocol.Wire.RunOutcome.DONE.wire),
							AutomationLastStep("0.0", "if", outcome = Protocol.Wire.RunOutcome.DONE.wire, side = "else", function = "fn-humid"),
							AutomationLastStep("0.0.1.0", "tell_assistant", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = "fn-humid"),
							AutomationLastStep("0.1", "try", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = "fn-humid"),
							AutomationLastStep("0.1.0.0", "device_set", outcome = Protocol.Wire.RunOutcome.FAILED.wire, reason = "it was refused", function = "fn-humid"),
							AutomationLastStep("0.1.1.0", "tell_assistant", outcome = Protocol.Wire.RunOutcome.DONE.wire, function = "fn-humid"),
						),
						running = false,
					),
				),
			)
		}
	}

	override suspend fun list(gatewayId: String): AutomationListing {
		pause()
		return when (gatewayId) {
			SANDBOX_NEVER_REGISTERED -> AutomationListing(ListAnswer.Unreachable)
			SECOND_SANDBOX_GATEWAY -> AutomationListing(ListAnswer.NotServed)
			EMPTY_GATEWAY -> AutomationListing(ListAnswer.Listed(shelf(gatewayId)), SANDBOX_SERVES.copy(functions = null))
			else -> AutomationListing(ListAnswer.Listed(shelf(gatewayId).map { withErrors(gatewayId, it) }), SANDBOX_SERVES, functions = functionRows(gatewayId))
		}
	}

	private sealed interface SaveJudgment {
		data class Refused(val refusal: AutomationSaveRefusal) : SaveJudgment

		data class Ready(
			val automation: Automation,
			val revision: Long,
			val held: AutomationRow?,
			val landed: Pair<String, Pair<Long, AutomationFunction>>?,
			val copied: Boolean,
			val issues: List<AutomationIssue>,
		) : SaveJudgment
	}

	private fun spanIssue(record: String, id: String?, span: AutomationPlaceholderSpan, line: String) = AutomationIssue(
		level = Protocol.Wire.AutomationIssueLevel.ERROR.wire,
		record = record,
		id = id,
		step = span.action.toString(),
		param = span.param,
		start = span.start,
		end = span.end,
		line = line,
	)

	/** Copy id stays unwritten. */
	private fun issuesOf(automation: Automation, function: Pair<String, AutomationFunction>?, copied: Boolean = false): List<AutomationIssue> = buildList {
		unreadPlaceholder(automation)?.let { (span, line) -> add(spanIssue(Protocol.Wire.AutomationSaveRecord.AUTOMATION.wire, null, span, line)) }
		val (id, body) = function ?: return@buildList
		unreadStepPlaceholder(body)?.let { (span, line) -> add(spanIssue(Protocol.Wire.AutomationSaveRecord.FUNCTION.wire, id.takeUnless { copied }, span, line)) }
		if (!fitsFunction(automation, body)) {
			add(AutomationIssue(level = Protocol.Wire.IssueCause.UNFIT.level.wire, record = Protocol.Wire.AutomationSaveRecord.AUTOMATION.wire, line = SANDBOX_UNFIT))
		}
	}

	private fun withErrors(gatewayId: String, row: AutomationRow): AutomationRow {
		val pointer = pointerOf(row.automation)
		val function = pointer?.let { id -> functions(gatewayId)[id]?.second?.let { id to it } }
		val errors = issuesOf(row.automation, function).count { it.level == Protocol.Wire.AutomationIssueLevel.ERROR.wire }
		return row.copy(errors = errors.toLong().takeIf { it > 0 })
	}

	private fun judge(gatewayId: String, op: ConsoleOp.AutomationSave): SaveJudgment {
		fun refused(code: String, record: String? = null, revision: Long? = null) =
			SaveJudgment.Refused(AutomationSaveRefusal(code = code, record = record, revision = revision))
		val held = shelf(gatewayId).find { it.id == op.automationId }
		val revision = held?.revision ?: 0L
		if (revision != op.automationBase) return refused(Protocol.Wire.AutomationSaveRefusalCode.CHANGED.wire, Protocol.Wire.AutomationSaveRecord.AUTOMATION.wire, revision)
		val bodies = functions(gatewayId)
		var automation = op.automation
		var landed: Pair<String, Pair<Long, AutomationFunction>>? = null
		var copied = false
		if (op.function == null && op.functionBase != null) {
			val pointer = pointerOf(automation)
			if (pointer != null) {
				val stored = bodies[pointer]?.first ?: 0L
				if (stored != op.functionBase) {
					return refused(Protocol.Wire.AutomationSaveRefusalCode.CHANGED.wire, Protocol.Wire.AutomationSaveRecord.FUNCTION.wire, stored)
				}
			}
		}
		when (val function = op.function) {
			null -> Unit
			is AutomationSaveFunction.Edit -> {
				val stored = bodies[function.id]?.first ?: 0L
				if (stored != function.base) return refused(Protocol.Wire.AutomationSaveRefusalCode.CHANGED.wire, Protocol.Wire.AutomationSaveRecord.FUNCTION.wire, stored)
				landed = function.id to (stored + 1 to function.body)
			}
			is AutomationSaveFunction.Copy -> {
				val from = bodies[function.from] ?: return refused(Protocol.Wire.AutomationSaveRefusalCode.GONE.wire, Protocol.Wire.AutomationSaveRecord.FUNCTION.wire)
				if (from.first != function.fromBase) return refused(Protocol.Wire.AutomationSaveRefusalCode.CHANGED.wire, Protocol.Wire.AutomationSaveRecord.FUNCTION.wire, from.first)
				val id = "copy-${copies + 1}"
				landed = id to (1L to function.body)
				copied = true
				val pointer = written(automation).singleOrNull() as? AutomationAction.RunFunction ?: AutomationAction.RunFunction(function = id)
				automation = automation.copy(actions = listOf(pointer.copy(function = id)))
			}
		}
		val stored: (String) -> AutomationFunction? = { id -> bodies[id]?.second }
		val after: (String) -> AutomationFunction? = { id -> landed?.takeIf { it.first == id }?.second?.second ?: stored(id) }
		val pointer = pointerOf(automation)
		val function = pointer?.let(after)
		if (pointer != null && function == null) {
			return SaveJudgment.Refused(AutomationSaveRefusal(code = Protocol.Wire.AutomationSaveRefusalCode.UNKNOWN_FUNCTION.wire, id = pointer))
		}
		val asks = unconfirmed(automation, held, after, stored)
		if (asks.isNotEmpty() && op.confirmed != true) {
			return SaveJudgment.Refused(AutomationSaveRefusal(code = Protocol.Wire.AutomationSaveRefusalCode.CONFIRM.wire, labels = asks))
		}
		val issues = issuesOf(automation, pointer?.let { id -> function?.let { id to it } }, copied)
		return SaveJudgment.Ready(automation, revision, held, landed, copied, issues)
	}

	private fun functionFor(gatewayId: String, op: ConsoleOp.AutomationSave): AutomationFunction? {
		val pointer = pointerOf(op.automation) ?: return null
		return when (val function = op.function) {
			is AutomationSaveFunction.Copy -> function.body
			is AutomationSaveFunction.Edit -> if (function.id == pointer) function.body else functions(gatewayId)[pointer]?.second
			null -> functions(gatewayId)[pointer]?.second
		}
	}

	private fun changeFunctionOnFirstCheck(gatewayId: String, op: ConsoleOp.AutomationCheck) {
		if (pointerOf(op.automation) != SANDBOX_CHANGING_FUNCTION || gatewayId in changedFunctionChecks) return
		val held = functions(gatewayId)[SANDBOX_CHANGING_FUNCTION] ?: return
		val changed = held.second.copy(
			steps = listOf(
				step("device_set", "device" to StepArg.Literal(JsonPrimitive(SANDBOX_DEVICE)), "verb" to StepArg.Literal(JsonPrimitive("off"))),
				step("tell_assistant", "when" to StepArg.Literal(JsonPrimitive("quietly")), "message" to StepArg.Literal(JsonPrimitive("Lamp off for the night."))),
			),
		)
		functions(gatewayId)[SANDBOX_CHANGING_FUNCTION] = held.first + 1L to changed
		changedFunctionChecks += gatewayId
	}

	private fun saveOf(op: ConsoleOp.AutomationCheck) = ConsoleOp.AutomationSave(
		automationId = op.automationId,
		automation = op.automation,
		automationBase = op.automationBase,
		function = op.function,
		functionBase = op.functionBase,
		confirmed = op.confirmed,
	)

	override suspend fun check(gatewayId: String, op: ConsoleOp.AutomationCheck): ConsoleAutomationCheckResult? {
		pause()
		if (gatewayId == SANDBOX_NEVER_REGISTERED || gatewayId == SECOND_SANDBOX_GATEWAY) return null
		changeFunctionOnFirstCheck(gatewayId, op)
		val save = saveOf(op)
		val reads = functionFor(gatewayId, save)?.let(::sandboxReads)
		return when (val judged = judge(gatewayId, save)) {
			is SaveJudgment.Refused -> ConsoleAutomationCheckResult(ready = false, refusal = judged.refusal, reads = reads)
			is SaveJudgment.Ready -> ConsoleAutomationCheckResult(ready = true, reads = reads, issues = judged.issues.takeIf { it.isNotEmpty() })
		}
	}

	/** Both land, or neither. */
	override suspend fun save(gatewayId: String, op: ConsoleOp.AutomationSave): ConsoleAutomationSaveResult {
		pause()
		when (val judged = judge(gatewayId, op)) {
			is SaveJudgment.Refused -> return ConsoleAutomationSaveResult(stored = false, refusal = judged.refusal)
			is SaveJudgment.Ready -> {
				val bodies = functions(gatewayId)
				judged.landed?.let { (id, body) ->
					if (judged.copied) copies += 1
					bodies[id] = body
				}
				for (runFunction in op.runFunctions.orEmpty()) bodies[runFunction.id] = ((bodies[runFunction.id]?.first ?: 0L) + 1L) to runFunction.body
				val automation = judged.automation
				val revision = judged.revision
				val clocked = automation.trigger is AutomationTrigger.Time || automation.trigger is AutomationTrigger.Interval
				val row = AutomationRow(
					op.automationId,
					revision + 1,
					automation,
					savedSentence(automation, judged.held),
					lastRanAt = judged.held?.lastRanAt,
					nextRunAt = (judged.held?.nextRunAt ?: now() + HOUR_MS).takeIf { clocked && automation.enabled },
				)
				shelves[gatewayId] = if (judged.held == null) shelf(gatewayId) + row else shelf(gatewayId).map { if (it.id == op.automationId) row else it }
				val running = shelf(gatewayId).mapNotNull { pointerOf(it.automation) }.toSet()
				bodies.keys.retainAll(reachOver(running) { id -> bodies[id]?.second?.let(::functionsRunBy).orEmpty() })
				return ConsoleAutomationSaveResult(
					stored = true,
					automation = withErrors(gatewayId, row),
					function = functionRows(gatewayId).firstOrNull { it.id == pointerOf(automation) },
					issues = judged.issues.takeIf { it.isNotEmpty() },
				)
			}
		}
	}

	/** IFTTT reach asks. */
	private fun unconfirmed(
		automation: Automation,
		held: AutomationRow?,
		functionOf: (String) -> AutomationFunction?,
		heldFunctionOf: (String) -> AutomationFunction?,
	): List<String> {
		val known = held?.automation?.let { reached(it, heldFunctionOf) }.orEmpty().mapNotNull(::confirmKey).toSet()
		val asks = reached(automation, functionOf).mapNotNull(::confirmKey).any { it !in known }
		val calls = reached(automation, functionOf).mapNotNull(::callLabel).filter { it !in held?.automation?.let { held -> reached(held, heldFunctionOf) }.orEmpty().mapNotNull(::callLabel) }
		return listOfNotNull("Send to IFTTT".takeIf { asks }) + calls.distinct()
	}

	/** As the Gateway names a call. */
	private fun callLabel(entry: WalkEntry): String? {
		val step = (entry as? WalkStep)?.step as? FunctionStep.Action ?: return null
		if (step.action != MCP_CALL) return null
		val read = { name: String -> (step.args[name]?.let(::literalOf) as? JsonPrimitive)?.contentOrNull.orEmpty() }
		val connection = read("connection")
		val name = if (connection == "sandbox-mcp") "Ops" else connection
		return "Call MCP tool: ${read("tool")} on $name"
	}

	/** Keys as flat form. */
	private fun confirmKey(entry: WalkEntry): String? {
		val args = when (entry) {
			is WalkAction ->
				if (kindOf(entry.action) != IFTTT) return null
				else wireJson.encodeToJsonElement(AutomationAction.serializer(), entry.action).jsonObject.filterKeys { it != KIND }
			is WalkStep -> {
				val step = entry.step as? FunctionStep.Action ?: return null
				if (step.action != IFTTT) return null else step.args.mapValues { (_, arg) -> literalOf(arg) ?: arg }
			}
			is UnfollowedFunction -> return null
		}
		return args.toSortedMap().toString()
	}

	/** A placeholder nothing names. */
	private fun unreadStepPlaceholder(function: AutomationFunction): Pair<AutomationPlaceholderSpan, String>? {
		val variables = SANDBOX_SERVES.triggers.flatMap { it.variables.orEmpty() }.map { it.name }.toSet() + function.params.map { it.name } + setVariables(function)
		written(function).forEachIndexed { at, step ->
			val args = (step as? FunctionStep.Action)?.args ?: return@forEachIndexed
			for ((param, arg) in args) {
				val text = (literalOf(arg) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
				val placeholder = placeholdersOf(text).firstOrNull { !it.closed || it.root() !in variables } ?: continue
				return AutomationPlaceholderSpan(at.toLong(), param, placeholder.start.toLong(), placeholder.end.toLong()) to "unknown variable ${placeholder.written(text)}"
			}
		}
		return null
	}

	/** Trigger fills function. */
	private fun fitsFunction(automation: Automation, function: AutomationFunction): Boolean {
		val pointer = written(automation).singleOrNull() as? AutomationAction.RunFunction ?: return true
		val kind = (wireJson.encodeToJsonElement(AutomationTrigger.serializer(), automation.trigger).jsonObject[KIND] as? JsonPrimitive)?.content.orEmpty()
		val events = SourceFields(SANDBOX_FIELD_SPECS).fields.takeIf { kind == TRIGGER_EVENT }
		val args = pointer.args.orEmpty().mapNotNull { (name, value) -> (value as? JsonPrimitive)?.let { name to it } }.toMap()
		val given = triggerGiven(kind, eventFields = events)
		if (!fitOf(given, function.params, sandboxReads(function), args).fits) return false
		val fromTrigger = given.variables.map { it.name }.toSet()
		return function.params.filter { it.type == "device" && it.name !in fromTrigger }.all { param ->
			val device = args[param.name]?.contentOrNull ?: return@all false
			SANDBOX_SERVES.devices.any { it.device == device }
		}
	}

	override suspend fun put(
		gatewayId: String,
		automationId: String,
		automation: Automation,
		baseRevision: Long,
		confirmed: Boolean,
	): ConsoleAutomationPutResult {
		pause()
		if (gatewayId == SECOND_SANDBOX_GATEWAY) return ConsoleAutomationPutResult(stored = false, revision = 0L, reason = OLDER_GATEWAY)
		val held = shelf(gatewayId).find { it.id == automationId }
		val revision = held?.revision ?: 0L
		if (revision != baseRevision) return ConsoleAutomationPutResult(false, revision, held, "revision $revision is stored")
		val stored: (String) -> AutomationFunction? = { id -> functions(gatewayId)[id]?.second }
		val asks = unconfirmed(automation, held, stored, stored)
		if (asks.isNotEmpty() && !confirmed) {
			return ConsoleAutomationPutResult(false, revision, held, "confirm what it does without asking", confirm = asks)
		}
		unreadPlaceholder(automation)?.let { (span, reason) -> return ConsoleAutomationPutResult(false, revision, held, reason, placeholder = span) }
		val clocked = automation.trigger is AutomationTrigger.Time || automation.trigger is AutomationTrigger.Interval
		val row = AutomationRow(
			automationId,
			revision + 1,
			automation,
			savedSentence(automation, held),
			lastRanAt = held?.lastRanAt,
			nextRunAt = (held?.nextRunAt ?: now() + HOUR_MS).takeIf { clocked && automation.enabled },
		)
		shelves[gatewayId] = if (held == null) shelf(gatewayId) + row else shelf(gatewayId).map { if (it.id == automationId) row else it }
		return ConsoleAutomationPutResult(true, row.revision, row)
	}

	override suspend fun delete(gatewayId: String, automationId: String, baseRevision: Long): ConsoleAutomationDeleteResult {
		pause()
		val held = shelf(gatewayId).find { it.id == automationId } ?: return ConsoleAutomationDeleteResult(false, "not stored")
		if (held.revision != baseRevision) return ConsoleAutomationDeleteResult(false, "revision ${held.revision} is stored")
		shelves[gatewayId] = shelf(gatewayId) - held
		val running = shelf(gatewayId).mapNotNull { pointerOf(it.automation) }.toSet()
		functions(gatewayId).keys.retainAll(running)
		return ConsoleAutomationDeleteResult(true)
	}

	/** Seed's canned script. */
	private fun cannedScripts(gatewayId: String): List<Pair<List<FunctionStep>, String>> =
		if (gatewayId == EMPTY_GATEWAY) emptyList() else listOf(tooWarmSteps to SANDBOX_SCRIPT, retrySteps to SANDBOX_RETRY_SCRIPT)

	private fun statementsOf(text: String): List<ScriptStatement> {
		var start = 0
		return text.split("\n").mapIndexed { at, line -> ScriptStatement("$at", start.toLong(), (start + line.length).toLong()).also { start += line.length + 1 } }
	}

	override suspend fun scriptPrint(gatewayId: String, op: ConsoleOp.ScriptPrint): ConsoleScriptPrintResult? {
		pause()
		if (gatewayId == SANDBOX_NEVER_REGISTERED) return null
		val canned = cannedScripts(gatewayId).find { it.first == op.steps }
		if (canned == null) {
			return ConsoleScriptPrintResult("", readOnly = SANDBOX_SCRIPT_ONLY, variables = emptyList(), types = emptyList(), statements = emptyList())
		}
		return ConsoleScriptPrintResult(canned.second, variables = emptyList(), types = emptyList(), statements = statementsOf(canned.second))
	}

	override suspend fun scriptParse(gatewayId: String, op: ConsoleOp.ScriptParse): ConsoleScriptParseResult? {
		pause()
		if (gatewayId == SANDBOX_NEVER_REGISTERED) return null
		val canned = cannedScripts(gatewayId).find { it.second == op.text }
		if (canned == null) {
			val issue = ScriptIssue(0L, minOf(1, op.text.length).toLong(), SANDBOX_SCRIPT_ONLY, Protocol.Wire.AutomationIssueLevel.ERROR.wire)
			return ConsoleScriptParseResult(issues = listOf(issue), variables = emptyList(), types = emptyList(), statements = emptyList())
		}
		return ConsoleScriptParseResult(steps = canned.first, variables = emptyList(), types = emptyList(), statements = statementsOf(canned.second))
	}

	override suspend fun scriptVocabulary(gatewayId: String): ConsoleDescribeResult? {
		pause()
		return ConsoleDescribeResult(SANDBOX_DESCRIPTION, SANDBOX_HASH)
	}

	override suspend fun run(gatewayId: String, automationId: String, callId: String): AutomationRan {
		pause()
		if (gatewayId == SECOND_SANDBOX_GATEWAY) return AutomationRan.NotServed
		if (gatewayId == SANDBOX_NEVER_REGISTERED) return AutomationRan.Unreachable
		val held = shelf(gatewayId).find { it.id == automationId }
			?: return AutomationRan.Refused(Protocol.Wire.AutomationRunRefusal.GONE)
		if (!held.automation.enabled) return AutomationRan.Refused(Protocol.Wire.AutomationRunRefusal.OFF)
		val steps = written(held.automation).indices.map { AutomationLastStep("$it", "action", outcome = Protocol.Wire.RunOutcome.DONE.wire) }
		val ran = held.copy(lastRanAt = now(), lastRun = AutomationLastRun(now(), held.revision, steps, running = false))
		shelves[gatewayId] = shelf(gatewayId).map { if (it.id == automationId) ran else it }
		return AutomationRan.Started
	}

	/** The variables each kind of trigger offers a text. */
	private fun variablesOf(trigger: AutomationTrigger): List<AutomationPreviewVariable> = when (trigger) {
		is AutomationTrigger.Event -> listOf(
			AutomationPreviewVariable("event", "Review requested: split the pane reader", "Record"),
			AutomationPreviewVariable("source", "GitHub notifications", "Text"),
		)
		is AutomationTrigger.Crossing -> listOf(
			AutomationPreviewVariable("reading", "${fahrenheit(1.8)} °F", "Number"),
			AutomationPreviewVariable("device", "Outside thermometer", "Text"),
			AutomationPreviewVariable("measure", "Temperature", "Text"),
			AutomationPreviewVariable("threshold", "${trigger.threshold} °C", "Number"),
		)
		is AutomationTrigger.Expression -> sandboxExpression(trigger).let { read ->
			listOfNotNull(
				AutomationPreviewVariable("value", read.shown, read.type),
				trigger.band?.let { AutomationPreviewVariable("threshold", "${it.threshold}", "Number") },
			)
		}
		is AutomationTrigger.Time, is AutomationTrigger.Interval -> listOf(AutomationPreviewVariable("time", "18:00", "Text"))
		is AutomationTrigger.Value, is AutomationTrigger.Unknown -> emptyList()
	}

	/** Canned by last name. */
	private fun sandboxExpression(trigger: AutomationTrigger.Expression): AutomationExpressionPreview {
		val tokens = lexConsole(trigger.source)
		val last = tokens.lastOrNull()
		val depth = tokens.count { it.text == "(" } - tokens.count { it.text == ")" }
		if (last == null || last.text == "." || depth != 0) {
			val end = trigger.source.length.toLong()
			return AutomationExpressionPreview(issue = AutomationExpressionIssue((end - 1).coerceAtLeast(0), end, "unexpected end"))
		}
		val (shown, got) = when (last.text) {
			"severity", "name" -> "\"ok\"" to "Text"
			"healthy", "paused" -> "true" to "Boolean"
			else -> "12" to "Number"
		}
		val declared = ExpressionType.entries.find { it.wire == trigger.type }?.label
		return AutomationExpressionPreview(
			shown = shown,
			type = got,
			mismatch = (got != declared).takeIf { it },
		)
	}

	/** First unknown placeholder. */
	private fun unreadPlaceholder(automation: Automation): Pair<AutomationPlaceholderSpan, String>? {
		val variables = variablesOf(automation.trigger).map { it.name }
		written(automation).forEachIndexed { at, action ->
			for ((param, held) in wireJson.encodeToJsonElement(AutomationAction.serializer(), action).jsonObject) {
				val text = (held as? JsonPrimitive)?.takeIf { it.isString && param != "kind" }?.content ?: continue
				val placeholder = placeholdersOf(text).firstOrNull { !it.closed || it.name() !in variables } ?: continue
				return AutomationPlaceholderSpan(at.toLong(), param, placeholder.start.toLong(), placeholder.end.toLong()) to "unknown variable ${placeholder.written(text)}"
			}
		}
		return null
	}

	/** Matches titles; fills one-name placeholders only. */
	override suspend fun preview(gatewayId: String, ask: ConsoleOp.AutomationPreview): ConsoleAutomationPreviewResult? {
		val trigger = ask.trigger
		val text = ask.text
		val params = ask.params
		val args = ask.args
		pause()
		if (gatewayId == SANDBOX_NEVER_REGISTERED || gatewayId == SECOND_SANDBOX_GATEWAY) return null
		val variables = variablesOf(trigger) + params.orEmpty().map { param ->
			val value = (args?.get(param.name) as? JsonPrimitive)?.contentOrNull.orEmpty()
			val shown = if (param.type == "device") SANDBOX_SERVES.devices.find { it.device == value }?.name ?: value else value
			AutomationPreviewVariable(param.name, shown)
		}
		val parts = text?.let(::lexConsoleText).orEmpty()
		val unread = parts.filterIsInstance<ConsoleStringPart.Placeholder>().firstOrNull { placeholder ->
			!placeholder.closed || (variables.none { it.name == placeholder.root() } && placeholder.root() !in ask.variables.orEmpty())
		}
		val placeholder = unread?.let {
			AutomationPreviewPlaceholder(it.start.toLong(), it.end.toLong(), "unknown variable ${it.written(text.orEmpty())}")
		}
		val filled = text?.takeIf { placeholder == null }?.let {
			parts.joinToString("") { part ->
				when (part) {
					is ConsoleStringPart.Text -> part.value
					is ConsoleStringPart.Escape -> part.value
					// A run's own variables fill at run time.
					is ConsoleStringPart.Placeholder -> variables.firstOrNull { it.name == part.name() }?.shown ?: "{${part.written(text.orEmpty())}}"
				}
			}
		}
		val wanted = (trigger as? AutomationTrigger.Event)?.conditions.orEmpty().map { condition -> valuesOf(condition).map { it.replace('_', ' ') } }
		val recent = listOf(
			AutomationPreviewMatch("Review requested: split the pane reader", now() - 3 * HOUR_MS),
			AutomationPreviewMatch("Mention in the release thread", now() - 9 * HOUR_MS),
			AutomationPreviewMatch("Review requested: bump Bun to 1.4.2", now() - 26 * HOUR_MS),
		)
		val matches = recent.filter { match -> wanted.all { any -> any.isEmpty() || any.any { match.title.contains(it, ignoreCase = true) } } }
		val event = trigger is AutomationTrigger.Event
		return ConsoleAutomationPreviewResult(
			matched = if (event) matches.size.toLong() else 0L,
			of = if (event) 50L else 0L,
			matches = if (event) matches else emptyList(),
			variables = variables,
			filled = filled,
			placeholder = placeholder,
			expression = (trigger as? AutomationTrigger.Expression)?.let(::sandboxExpression),
			condition = ask.condition?.let { sandboxCondition(it, variables, ask.variables.orEmpty()) },
		)
	}
}

private data class SandboxCompare(val name: String, val operator: String, val number: Double)

private fun sandboxCompare(source: String): SandboxCompare? {
	val tokens = lexConsole(source)
	val name = tokens.getOrNull(0)?.takeIf { it.kind == ConsoleTokenKind.IDENT } ?: return null
	val operator = tokens.getOrNull(1)?.takeIf { it.kind == ConsoleTokenKind.OP && (it.text == ">" || it.text == "<") } ?: return null
	val rest = tokens.drop(2)
	val negative = rest.size == 2 && rest[0].kind == ConsoleTokenKind.OP && rest[0].text == "-"
	if (rest.size != if (negative) 2 else 1) return null
	val number = rest.last().takeIf { it.kind == ConsoleTokenKind.NUMBER }?.text?.toDoubleOrNull() ?: return null
	return SandboxCompare(name.text, operator.text, if (negative) -number else number)
}

private const val NEITHER = "the newest event makes it neither true nor false"

/** Constants and comparisons pass; bare variables warn. */
private fun sandboxCondition(condition: String, variables: List<AutomationPreviewVariable>, set: List<String>): AutomationPreviewCondition {
	val tokens = lexConsole(condition)
	if (everyToken(tokens).any { it.kind == ConsoleTokenKind.IDENT && it.text in set }) return AutomationPreviewCondition()
	val constant = tokens.singleOrNull()?.takeIf { it.kind == ConsoleTokenKind.KEYWORD && it.text != "null" }
	if (constant != null) return AutomationPreviewCondition()
	val compare = sandboxCompare(condition)
	if (compare != null && variables.any { it.name == compare.name }) return AutomationPreviewCondition()
	val read = everyToken(tokens).filter { it.kind == ConsoleTokenKind.IDENT }
	if (read.any { token -> variables.any { it.name == token.text } }) {
		return AutomationPreviewCondition(warning = NEITHER)
	}
	val unknown = read.firstOrNull()
	val start = unknown?.start ?: 0
	val end = unknown?.end ?: condition.length
	return AutomationPreviewCondition(
		issue = AutomationConditionIssue(start.toLong(), end.toLong(), "unknown variable ${unknown?.text ?: condition.trim()}"),
	)
}
