package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.ExpressionStart
import com.atelier_nyaarium.switchboard.assistant.ExpressionType
import com.atelier_nyaarium.switchboard.proto.McpConnection
import com.atelier_nyaarium.switchboard.proto.McpConnectionRow
import com.atelier_nyaarium.switchboard.proto.McpFailure
import com.atelier_nyaarium.switchboard.proto.McpTool
import com.atelier_nyaarium.switchboard.proto.McpWatch
import com.atelier_nyaarium.switchboard.proto.McpWatchRow
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.vault.VaultEntryView
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private fun json(text: String) = Json.parseToJsonElement(text)

private fun key(name: String) = TreeStep.Key(name)

private fun at(index: Int) = TreeStep.At(index)

private fun tool(name: String, schema: String?, readOnly: Boolean = true) =
	McpTool(name = name, inputSchema = schema?.let(::json), readOnly = readOnly, destructive = !readOnly)

private fun watch(id: String, users: List<String> = emptyList(), connection: String = "ops", args: String = "{}", tool: String = "status") =
	McpWatchRow(id, 3L, McpWatch(id, connection, tool, json(args) as JsonObject, 5L), stale = false, users = users)

private val OPS = McpConnectionRow("ops", 2L, McpConnection("Ops", "https://ops.example/mcp", "Authorization", "Bearer"), entryId = "key")

private fun entry(id: String, gateways: List<String>? = null) = VaultEntryView(
	id = id,
	revision = 1L,
	createdBy = "console",
	createdAt = 0L,
	updatedAt = 0L,
	publicTitle = "$id title",
	publicDescription = null,
	privateTitle = null,
	privateDescription = null,
	gateways = gateways,
	gatewaysUnreadable = false,
	hasValue = true,
)

class McpTreeTest {
	private val result = json(
		"""{"queues":[{"name":"orders","backlog":12,"paused":false},{"name":"a \"b\" {c}","backlog":3,"paused":true}],""" +
			""""build info":{"version":"4.2"},"first":[1,2],"rows":[{"n":7},{"n":8}],"same":[{"n":7},{"n":7.0}],"mixed":[{"id":1},2],"none":null}""",
	)

	private fun reach(vararg path: TreeStep) = watchExpression("Queues", result, path.toList())

	@Test
	fun aTappedValueReadsByKeyByNamedRecordOrByIndex() {
		assertEquals("""watches.result("Queues")""", reach())
		assertEquals("""watches.result("Queues")["build info"].version""", reach(key("build info"), key("version")))
		assertEquals(
			"""watches.result("Queues").queues.where("name", "orders").first().backlog""",
			reach(key("queues"), at(0), key("backlog")),
		)
		// The Console's own escapes.
		assertEquals(
			"""watches.result("Queues").queues.where("name", "a \"b\" \{c\}").first()""",
			reach(key("queues"), at(1)),
		)
		assertEquals("""watches.result("Queues").first[1]""", reach(key("first"), at(1)))
		assertEquals("""watches.result("Queues").rows.where("n", 8).first().n""", reach(key("rows"), at(1), key("n")))
		assertEquals("""watches.result("Queues").same[1].n""", reach(key("same"), at(1), key("n")))
		assertEquals("""watches.result("Queues").mixed[0]""", reach(key("mixed"), at(0)))
	}

	@Test
	fun aListIsNamedByItsNameThenItsTextThenItsNumber() {
		val named = { text: String -> namingField(json(text) as JsonArray) }

		assertEquals("id", named("""[{"host":"a","id":1},{"host":"b","id":2}]"""))
		assertEquals("host", named("""[{"load":3,"host":"a"},{"load":4,"host":"b"}]"""))
		assertEquals("load", named("""[{"load":3,"host":"a"},{"load":4,"host":"a"}]"""))
		assertNull(named("""[{"host":"a"},{"other":"b"}]"""))
		assertNull(named("[]"))
	}

	@Test
	fun onlyANumberOrABooleanStartsAnAutomation() {
		val start = { path: List<TreeStep> -> triggerStart("x", result, path)?.type }
		val orders = listOf(key("queues"), at(0))

		assertEquals(ExpressionStart("x", ExpressionType.NUMBER), triggerStart("x", result, orders + key("backlog")))
		assertEquals(ExpressionType.BOOLEAN, start(orders + key("paused")))
		assertEquals(listOf(null, null, null, null), listOf(orders + key("name"), orders, listOf(key("none")), listOf(key("gone"))).map(start))
	}

	@Test
	fun theTreeOpensAndClosesByPathAndPagesALongList() {
		val long = JsonArray((0 until TREE_PAGE + 5).map { json("$it") })
		val labels = { open: TreeOpen -> treeRows(result, open).map { (it as TreeRow.Value).label } }
		val queues = listOf<TreeStep>(key("queues"))
		val opened = toggledTree(TREE_ROOT, queues)

		assertEquals(listOf(null, "queues", "build info", "first", "rows", "same", "mixed", "none"), labels(TREE_ROOT))
		assertEquals(listOf(null, "queues", "[0]", "[1]", "build info"), labels(opened).take(5))
		assertEquals(labels(TREE_ROOT), labels(toggledTree(opened, queues)))
		// Scalars carry their JSON kind.
		val typed = treeRows(json("""{"a":"x","b":2,"c":true,"d":null,"e":[1]}"""), TREE_ROOT).map { (it as TreeRow.Value).type }
		assertEquals(listOf(null, ValueType.TEXT, ValueType.NUMBER, ValueType.BOOLEAN, ValueType.NOTHING, null), typed)
		assertEquals(ValueLine("[1]"), (treeRows(json("""[[1]]"""), TREE_ROOT)[1] as TreeRow.Value).line)
		assertEquals(TreeRow.More(emptyList(), 5), treeRows(long, TREE_ROOT).last())
		assertEquals(TREE_PAGE + 6, treeRows(long, moreOfTree(TREE_ROOT, emptyList())).size)
	}
}

class McpArgsTest {
	private val status = tool(
		"status",
		"""{"type":"object","required":["region"],"properties":{"region":{"enum":["eu","us"]},"limit":{"type":"integer"},""" +
			""""ratio":{"type":"number"},"paused":{"type":"boolean"},"text":{"type":"string"},"filter":{"type":"object"}}}""",
	)
	private val tools = listOf(status, tool("bare", null), tool("plain", """{"type":"object"}"""), tool("purge", null, readOnly = false))
	private val draft = WatchDraft(id = "w", name = " Queues ", tool = "status")

	@Test
	fun argumentsAreTypedByTheirSchemaAndTheRestAsJson() {
		val typed = draft.withArg("region", "\"eu\"").withArg("limit", " 5 ").withArg("ratio", "0.5").withArg("paused", "true")
			.withArg("text", "a b").withArg("filter", """{"a":[1]}""")

		assertEquals(
			json("""{"region":"eu","limit":5,"ratio":0.5,"paused":true,"text":"a b","filter":{"a":[1]}}"""),
			argsOf(typed, tools),
		)
		assertEquals("Queues", watchOf(typed, "ops", tools)?.name)
		// Region is required.
		assertNull(argsOf(draft, tools))
		assertEquals(json("""{"region":"us"}"""), argsOf(draft.withArg("region", "\"us\"").withArg("limit", "5").withArg("limit", ""), tools))
		val bad = listOf("limit" to "5.5", "ratio" to "+1x", "paused" to "yes", "filter" to "{a", "filter" to "word")
		assertEquals(bad.map { null }, bad.map { (name, text) -> argsOf(draft.withArg("region", "\"eu\"").withArg(name, text), tools) })
	}

	@Test
	fun aToolWithNoUsableSchemaTakesOneJsonObject() {
		val bare = draft.withTool("bare")

		assertEquals(listOf(ArgsForm.Raw, ArgsForm.Fields(emptyList())), listOf("bare", "plain").map { watchForm(draft.withTool(it), tools) })
		assertEquals(
			listOf("""{"anyOf":[]}""", """{"additionalProperties":true}""", "[]").map { ArgsForm.Raw },
			listOf("""{"anyOf":[]}""", """{"additionalProperties":true}""", "[]").map { argsFormOf(json(it)) },
		)
		assertEquals(json("{}"), argsOf(bare, tools))
		assertEquals(json("""{"a":1}"""), argsOf(bare.copy(json = """{"a":1}"""), tools))
		assertEquals(listOf(null, null), listOf("[1]", "{").map { argsOf(bare.copy(json = it), tools) })
	}

	@Test
	fun aStoredWatchOpensAndSavesTheArgumentsItHeld() {
		val stored = listOf("""{"region":"eu","limit":5}""", """{"region":"eu","unknown":1}""", """{"region":"eu","limit":"five"}""", """{"region":"eu","text":""}""")
		val opened = stored.map { watchDraftOf(watch("w", args = it), tools) }

		assertEquals(stored.map(::json), opened.map { argsOf(it, tools) })
		assertEquals(listOf(true, false, false, false), opened.map { it.json == null })
		assertEquals(3L, opened.first().revision)
	}

	@Test
	fun readOnlyToolsComeFirstAndAHeldOneStays() {
		val offered = { held: String -> toolChoices(tools, held).map { it.name to it.readOnly } }
		val listed = listOf("status" to true, "bare" to true, "plain" to true, "purge" to false)
		assertEquals(listOf(listed, listed, listOf("gone" to false) + listed), listOf("", "purge", "gone").map(offered))
		val ready = draft.withTool("plain")
		assertEquals(
			listOf(true, false, false, false),
			listOf(ready, ready.copy(everyMin = "0"), ready.copy(name = " "), ready.copy(tool = "")).map { watchOf(it, "ops", tools) != null },
		)
	}
}

class McpRulesTest {
	@Test
	fun aValuePastItsLimitOrPatternNamesItsFieldAndBlocksTheSave() {
		val good = ConnectionDraft(name = "n".repeat(Protocol.Wire.MCP_NAME_MAX), url = "u".repeat(Protocol.Wire.MCP_URL_MAX), scheme = "")
		val bad = listOf(
			good.copy(name = good.name + "n"),
			good.copy(url = good.url + "u"),
			good.copy(header = "X Key"),
			good.copy(scheme = "a:b"),
		)
		val fields = { draft: ConnectionDraft -> connectionIssues(draft).let { listOf(it.name, it.url, it.header, it.scheme).map { line -> line != null } } }

		assertEquals(true to ConnectionIssues(null, null, null, null), connectionSavable(good, null) to connectionIssues(good))
		assertEquals(List(4) { at -> List(4) { it == at } }, bad.map(fields))
		assertEquals(bad.map { false }, bad.map { connectionSavable(it, null) })
		assertEquals(true, connectionIssues(ConnectionDraft(header = "")).none)
	}

	@Test
	fun aServersDescriptionsReachItsFieldsAndAnAbsentOneDrawsNothing() {
		val schema = json("""{"type":"object","properties":{"a":{"type":"string","description":"First"},"b":{"enum":["x"]}}}""")
		val fields = argsFormOf(schema) as ArgsForm.Fields

		assertEquals(listOf("First", null), fields.fields.map { it.description })
		assertEquals(listOf("One Two", "One\n\nTwo"), listOf(false, true).map { describedText(" One\n\nTwo ", it) })
		assertEquals(listOf(null, null, null), listOf(describedText(null, false), describedText(" ", false), describedText("\n", true)))
	}

	@Test
	fun aWatchPastItsLimitsSaysSoAndIsNotSent() {
		val watch = WatchDraft(id = "w", name = "Queues", tool = "bare")
		val most = Protocol.Wire.MCP_INTERVAL_MAX_MIN
		val sized = { count: Int -> watch.copy(json = """{"a":"${"x".repeat(count)}"}""") }
		val fits = Protocol.Wire.MCP_ARGS_MAX_BYTES - 8
		val saves = { draft: WatchDraft -> watchOf(draft, "ops", emptyList()) != null }

		val limit = ArgField("limit", "integer", ArgKind.Integer, required = false)
		assertEquals(listOf(null, null, "Expected integer"), listOf("", "3", "1.5").map { argIssue(limit, watch.withArg("limit", it)) })
		assertEquals(listOf(true, true, false), listOf("", "{}", "[1]").map { jsonIssue(watch.copy(json = it)) == null })
		assertEquals(listOf(true, false, false), listOf("$most", "${most + 1}", "0").map { intervalIssue(watch.copy(everyMin = it)) == null })
		assertEquals(listOf(true, false), listOf(fits, fits + 1).map { argsSizeIssue(sized(it), emptyList()) == null })
		assertEquals(
			listOf(true, true, false, false, false),
			listOf(watch, sized(fits), sized(fits + 1), watch.copy(everyMin = "${most + 1}"), watch.copy(name = "n".repeat(Protocol.Wire.MCP_NAME_MAX + 1))).map(saves),
		)
	}

	@Test
	fun aConnectionDraftOutlivesARowThatMovedAndAnUntouchedOneFollowsIt() {
		val newer = OPS.copy(revision = 5L, connection = OPS.connection.copy(url = "https://new.example"))
		val typed = connectionDraftOf(OPS).copy(name = "Mine")

		assertEquals(typed, connectionDraft(typed, newer))
		assertEquals(connectionDraftOf(newer), connectionDraft(null, newer))
		// Lost answer, landed write.
		assertEquals(2L, connectionDraft(connectionDraftOf(OPS).copy(revision = 0L), OPS).revision)
		assertEquals(listOf(true, false, false), listOf(typed, connectionDraftOf(OPS), typed.copy(url = " ")).map { connectionSavable(it, OPS) })
		assertEquals(false, connectionSavable(ConnectionDraft(), null))
	}

	@Test
	fun keysOfferNoneThenWhatThisGatewayMayUseAndKeepAHeldOne() {
		val entries = listOf(entry("here"), entry("elsewhere", listOf("mikan")))

		assertEquals(listOf(null, "here"), keyChoices(entries, "sakura", "here").map { it.entryId })
		assertEquals(listOf(null to true, "elsewhere" to false, "here" to true), keyChoices(entries, "sakura", "elsewhere").map { it.entryId to it.offered })
	}

	@Test
	fun removingAConnectionCountsItsWatchesAndEachAutomationOnce() {
		val rows = listOf(watch("a", listOf("x", "y")), watch("b", listOf("x")), watch("c", listOf("z"), connection = "other"))
		val held = watchesOf(GatewayList.Listed(rows), "ops")

		assertEquals("2 watches are removed too, used by 2 automations.", removeConnectionLine(held))
		assertEquals("1 watch is removed too.", removeConnectionLine(listOf(watch("a"))))
		assertNull(removeConnectionLine(emptyList()))
		// Unread is not none.
		assertEquals(true, removeConnectionLine(watchesOf(GatewayList.Unread, "ops")) != null)
	}

	@Test
	fun aGrantNamesItsConnectionOnceItsGatewayAnswered() {
		val registry = testRegistry("sakura")
		val read = registry.withEntry("sakura") { it.copy(mcpConnections = GatewayList.Listed(listOf(OPS))) }

		assertEquals(
			listOf("MCP connection", "Ops", "Service github"),
			listOf(serviceName(registry, "sakura", "mcp:ops"), serviceName(read, "sakura", "mcp:ops"), serviceName(read, "sakura", "github")),
		)
	}

	@Test
	fun aConnectionPageBecomesStoredThenLeavesWithItsRowAndAWatchPageToo() {
		val fresh = ShellPage.Connection("sakura", "ops", fresh = true)
		val stored = fresh.copy(fresh = false)
		val page = ShellPage.Watch("sakura", "w")
		val listing = { connections: List<McpConnectionRow>, watches: List<McpWatchRow> ->
			ChatState(
				gateways = testRegistry("sakura").withEntry("sakura") {
					it.copy(mcpConnections = GatewayList.Listed(connections), mcpWatches = GatewayList.Listed(watches))
				},
			)
		}
		val none = listing(emptyList(), emptyList())
		val some = listing(listOf(OPS), listOf(watch("w")))

		assertEquals(listOf(fresh, null, null), listOf(fresh, stored, page).map { it.resolved(none) })
		assertEquals(listOf(stored, stored, page), listOf(fresh, stored, page).map { it.resolved(some) })
		val unread = ChatState(gateways = testRegistry("sakura"))
		assertEquals(listOf(fresh, stored, page), listOf(fresh, stored, page).map { it.resolved(unread) })
		assertEquals(listOf(null, null, null), listOf(fresh, stored, page).map { it.resolved(ChatState(gateways = testRegistry("mikan"))) })
		assertEquals(listOf(fresh, stored, page), listOf(fresh, stored, page).map { pageOf(pageWords(it)) })
	}

	@Test
	fun aGatewayWithOnlyConnectionsGetsItsOwnGroupAndAddOffersTheServer() {
		val groups = sourceGroups(listOf("mikan", "sakura"), "sakura", emptyMap(), hasServices = true, lead = null, connected = listOf("mikan", "sakura"))

		assertEquals(listOf("sakura" to true, "mikan" to false), groups.map { it.gatewayId to it.assistant })
		assertEquals(listOf(true, false, false), listOf("mcp" to true, "zigbee" to true, "" to false).map { (query, served) -> addGroups(null, query, served).any { it.mcp } })
	}

	@Test
	fun aFailureShowsItsStatusAndAnUnknownCodeShowsItself() {
		assertEquals(listOf("HTTP 503", "odd"), listOf(McpFailure("status", 503L), McpFailure("odd")).map(::mcpFailureLine))
		assertEquals("4 tools" to "HTTP 503", connectionLine(OPS.copy(toolCount = 4L)) to connectionLine(OPS.copy(toolCount = 4L, failure = McpFailure("status", 503L))))
	}
}
