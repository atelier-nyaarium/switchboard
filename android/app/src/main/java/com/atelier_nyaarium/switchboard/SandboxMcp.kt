package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.ConsoleMcpConnectionRemoveResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpConnectionResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpListResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpToolsResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpWatchReadResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpWatchRemoveResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpWatchResult
import com.atelier_nyaarium.switchboard.proto.McpConnection
import com.atelier_nyaarium.switchboard.proto.McpConnectionRow
import com.atelier_nyaarium.switchboard.proto.McpFailure
import com.atelier_nyaarium.switchboard.proto.McpTool
import com.atelier_nyaarium.switchboard.proto.McpWatch
import com.atelier_nyaarium.switchboard.proto.McpWatchRow
import com.atelier_nyaarium.switchboard.proto.Protocol
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MCP_ROUND_TRIP_MS = 500L
private const val MINUTE_MS = 60_000L
private const val CONNECTION = "sandbox-mcp"
internal const val SANDBOX_LOCKED_CONNECTION = "sandbox-locked"
internal const val SANDBOX_WATCH = "sandbox-queues"
internal const val SANDBOX_FAILING_WATCH = "sandbox-deploys"

private val TOOLS = listOf(
	McpTool(
		name = "queue_status",
		description = "Reads every queue in a region.\n\nAnswers each queue's backlog, whether it is paused, and the build that serves it. " +
			"Counts are up to a minute old. A region with no queues answers an empty list, and a paused queue keeps its backlog.",
		inputSchema = Json.parseToJsonElement(
			"""{"type":"object","required":["region"],"properties":{"region":{"enum":["eu","us"],"description":"Where the queues run."},"limit":{"type":"integer"},""" +
				""""paused":{"type":"boolean"},"filter":{"type":"object"}}}""",
		),
		readOnly = true,
		destructive = false,
	),
	McpTool(name = "deploy_status", readOnly = true, destructive = false),
	McpTool(
		name = "retry_job",
		description = "Puts a queue's failed jobs back in line.",
		inputSchema = Json.parseToJsonElement(
			"""{"type":"object","required":["queue"],"properties":{"queue":{"type":"string","description":"The queue's name, as queue_status lists it."},"tries":{"type":"integer"},""" +
				""""force":{"type":"boolean"}}}""",
		),
		readOnly = false,
		destructive = false,
	),
	McpTool(name = "purge_queue", readOnly = false, destructive = true),
)

private val RESULT = Json.parseToJsonElement(
	"""{"severity":"ok","healthy":true,"queues":[{"name":"orders","backlog":12,"paused":false},""" +
		"""{"name":"emails","backlog":3,"paused":true}],"build info":{"version":"4.2.0"}}""",
)

/** Second Gateway serves none. */
internal class SandboxMcpGateway(
	private val now: () -> Long = System::currentTimeMillis,
	private val pause: suspend () -> Unit = { delay(MCP_ROUND_TRIP_MS) },
) : McpGateway {
	private class Shelf(val connections: LinkedHashMap<String, McpConnectionRow>, val watches: LinkedHashMap<String, McpWatchRow>)

	private val shelves = mutableMapOf<String, Shelf>()

	private fun watch(id: String, name: String, tool: String, args: JsonObject, every: Long) =
		McpWatchRow(id, 1L, McpWatch(name, CONNECTION, tool, args, every), stale = false, users = emptyList())

	private fun shelf(gatewayId: String): Shelf = shelves.getOrPut(gatewayId) {
		val shelf = Shelf(linkedMapOf(), linkedMapOf())
		if (gatewayId == EMPTY_GATEWAY) return@getOrPut shelf
		val connection = McpConnection("Ops", "https://mcp.sandbox.invalid/mcp", "Authorization", "Bearer")
		shelf.connections[CONNECTION] = McpConnectionRow(CONNECTION, 1L, connection, toolCount = TOOLS.size.toLong())
		shelf.connections[SANDBOX_LOCKED_CONNECTION] = McpConnectionRow(
			SANDBOX_LOCKED_CONNECTION,
			1L,
			McpConnection("Billing", "https://billing.sandbox.invalid/mcp", "Authorization", "Bearer"),
			failure = McpFailure(Protocol.Wire.McpFailureCode.UNAUTHORIZED.wire, 401L),
		)
		shelf.watches[SANDBOX_WATCH] =
			watch(SANDBOX_WATCH, "Queues", "queue_status", JsonObject(mapOf("region" to JsonPrimitive("eu"))), 5L)
				.copy(at = now() - 2 * MINUTE_MS, users = listOf("queue-backlog"))
		shelf.watches[SANDBOX_FAILING_WATCH] =
			watch(SANDBOX_FAILING_WATCH, "Deploys", "deploy_status", JsonObject(emptyMap()), 10L)
				.copy(failure = McpFailure(Protocol.Wire.McpFailureCode.STATUS.wire, 503L), failingSince = now() - 25 * MINUTE_MS)
		shelf
	}

	private suspend fun <T> answered(gatewayId: String, answer: (Shelf) -> T): ConsoleCall<T> {
		pause()
		return when (gatewayId) {
			SANDBOX_NEVER_REGISTERED -> ConsoleCall.Unreachable
			SECOND_SANDBOX_GATEWAY -> ConsoleCall.Refused(Protocol.Wire.OP_REASON_NOT_SERVED)
			else -> ConsoleCall.Answered(answer(shelf(gatewayId)))
		}
	}

	override suspend fun list(gatewayId: String): ListAnswer<ConsoleMcpListResult> =
		when (val answer = answered(gatewayId) { ConsoleMcpListResult(it.connections.values.toList(), it.watches.values.toList()) }) {
			is ConsoleCall.Answered -> ListAnswer.Listed(listOf(answer.value))
			is ConsoleCall.Refused -> ListAnswer.NotServed
			ConsoleCall.Unreachable -> ListAnswer.Unreachable
		}

	private fun refusalOf(held: Long?, base: Long, taken: Boolean): String? = when {
		taken -> Protocol.Wire.McpRefusal.NAME_TAKEN.wire
		held == null && base > 0 -> Protocol.Wire.McpRefusal.GONE.wire
		(held ?: 0L) != base -> Protocol.Wire.McpRefusal.CHANGED.wire
		else -> null
	}

	override suspend fun putConnection(gatewayId: String, id: String, connection: McpConnection, baseRevision: Long, entryId: String?) =
		answered(gatewayId) { shelf ->
			val taken = shelf.connections.values.any { it.id != id && it.connection.name == connection.name }
			val bad = Protocol.Wire.McpRefusal.BAD_URL.wire.takeUnless { connection.url.startsWith("https://") }
			val refusal = bad ?: refusalOf(shelf.connections[id]?.revision, baseRevision, taken)
			if (refusal != null) return@answered ConsoleMcpConnectionResult(stored = false, refusal = refusal)
			val row = McpConnectionRow(id, baseRevision + 1, connection, entryId, TOOLS.size.toLong())
			shelf.connections[id] = row
			ConsoleMcpConnectionResult(stored = true, row = row)
		}

	override suspend fun removeConnection(gatewayId: String, id: String, baseRevision: Long) = answered(gatewayId) { shelf ->
		val refusal = refusalOf(shelf.connections[id]?.revision, baseRevision, taken = false)
		if (refusal == null) {
			shelf.connections.remove(id)
			shelf.watches.values.removeAll { it.watch.connection == id }
		}
		ConsoleMcpConnectionRemoveResult(removed = refusal == null, refusal = refusal)
	}

	override suspend fun tools(gatewayId: String, id: String) = answered(gatewayId) { shelf ->
		val failure = shelf.connections[id]?.failure
		ConsoleMcpToolsResult(if (failure == null) TOOLS else emptyList(), failure)
	}

	override suspend fun putWatch(gatewayId: String, id: String, watch: McpWatch, baseRevision: Long) = answered(gatewayId) { shelf ->
		val held = shelf.watches[id]
		val refusal = refusalOf(held?.revision, baseRevision, shelf.watches.values.any { it.id != id && it.watch.name == watch.name })
		if (refusal != null) return@answered ConsoleMcpWatchResult(stored = false, refusal = refusal)
		val row = McpWatchRow(id, baseRevision + 1, watch, at = now(), stale = false, users = held?.users.orEmpty())
		shelf.watches[id] = row
		ConsoleMcpWatchResult(stored = true, row = row)
	}

	override suspend fun removeWatch(gatewayId: String, id: String, baseRevision: Long) = answered(gatewayId) { shelf ->
		val refusal = refusalOf(shelf.watches[id]?.revision, baseRevision, taken = false)
		if (refusal == null) shelf.watches.remove(id)
		ConsoleMcpWatchRemoveResult(removed = refusal == null, refusal = refusal)
	}

	override suspend fun readWatch(gatewayId: String, id: String, poll: Boolean) = answered(gatewayId) { shelf ->
		val held = shelf.watches[id]
		if (poll && held != null && held.failure == null) shelf.watches[id] = held.copy(at = now())
		val row = shelf.watches[id]
		ConsoleMcpWatchReadResult(row = row, result = RESULT.takeIf { row?.at != null })
	}
}
