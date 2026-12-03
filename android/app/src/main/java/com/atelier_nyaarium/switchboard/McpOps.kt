package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.liveconsole.refusalLine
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/** Gateway calls. */
internal interface McpGateway {
	/** One row: both lists. */
	suspend fun list(gatewayId: String): ListAnswer<ConsoleMcpListResult>

	suspend fun putConnection(
		gatewayId: String,
		id: String,
		connection: McpConnection,
		baseRevision: Long,
		entryId: String?,
	): ConsoleCall<ConsoleMcpConnectionResult>

	suspend fun removeConnection(gatewayId: String, id: String, baseRevision: Long): ConsoleCall<ConsoleMcpConnectionRemoveResult>

	suspend fun tools(gatewayId: String, id: String): ConsoleCall<ConsoleMcpToolsResult>

	suspend fun putWatch(gatewayId: String, id: String, watch: McpWatch, baseRevision: Long): ConsoleCall<ConsoleMcpWatchResult>

	suspend fun removeWatch(gatewayId: String, id: String, baseRevision: Long): ConsoleCall<ConsoleMcpWatchRemoveResult>

	suspend fun readWatch(gatewayId: String, id: String, poll: Boolean): ConsoleCall<ConsoleMcpWatchReadResult>
}

internal interface McpHost {
	val gateway: McpGateway?
	val generation: ProvisionFence
}

/** Null id: a new watch. */
internal data class WatchKey(val gatewayId: String, val connectionId: String, val id: String?)

internal sealed interface ToolsRead {
	data object Reading : ToolsRead

	data class Read(val tools: List<McpTool>, val failure: McpFailure? = null) : ToolsRead

	data object Unreachable : ToolsRead
}

/** Null `result`: none landed. */
internal data class ResultRead(val result: JsonElement? = null, val reading: Boolean = false, val said: String? = null)

internal data class McpView(
	val tools: Map<String, ToolsRead> = emptyMap(),
	val results: Map<String, ResultRead> = emptyMap(),
	val drafts: Map<String, ConnectionDraft> = emptyMap(),
	val work: Map<String, Work> = emptyMap(),
)

/** Where answers land. */
internal sealed interface McpSlot<S> : Slot<McpView, S> {
	data class Tools(val id: String) : McpSlot<ToolsRead> {
		override fun read(view: McpView) = view.tools[id] ?: ToolsRead.Reading

		override fun write(view: McpView, part: ToolsRead) = view.copy(tools = view.tools + (id to part))
	}

	data class Result(val id: String) : McpSlot<ResultRead> {
		override fun read(view: McpView) = view.results[id] ?: ResultRead()

		override fun write(view: McpView, part: ResultRead) = view.copy(results = view.results + (id to part))
	}

	data class Form(val id: String) : McpSlot<ConnectionDraft?> {
		override fun read(view: McpView) = view.drafts[id]

		override fun write(view: McpView, part: ConnectionDraft?) =
			view.copy(drafts = if (part == null) view.drafts - id else view.drafts + (id to part))
	}

	data class Writing(val id: String) : McpSlot<Work> {
		override fun read(view: McpView) = view.work[id] ?: Work()

		override fun write(view: McpView, part: Work) = view.copy(work = view.work + (id to part))
	}
}

private fun <T> ListAnswer<ConsoleMcpListResult>.each(of: (ConsoleMcpListResult) -> List<T>): ListAnswer<T> = when (this) {
	is ListAnswer.Listed -> ListAnswer.Listed(rows.flatMap(of))
	ListAnswer.NotServed -> ListAnswer.NotServed
	ListAnswer.Unreachable -> ListAnswer.Unreachable
}

/** Null when it landed. */
private fun <T> ConsoleCall<T>.refusedLine(landed: (T) -> Boolean, refusal: (T) -> String?): String? = when (this) {
	is ConsoleCall.Answered -> if (landed(value)) null else mcpRefusalLine(refusal(value))
	is ConsoleCall.Refused -> refusalLine(reason)
	ConsoleCall.Unreachable -> GATEWAY_UNREACHABLE
}

/** Roster entries hold rows. */
internal class McpOps(
	private val state: MutableStateFlow<ChatState>,
	private val host: McpHost,
) : ClearsOnReprovision {
	val edits = EditorSessions<WatchKey, WatchDraft, SaveSaid>(
		unattended = { left -> state.update { it.withNotice(leftLine(left.draft.name, "Watch", left.said?.reason.orEmpty())) } },
	)

	private val reads = GatewayReadFence()

	private val slots = SlotViews<String, McpView>(host.generation, ::McpView)

	val views: StateFlow<Map<String, McpView>> get() = slots.all

	fun view(gatewayId: String): McpView = slots.of(gatewayId) ?: McpView()

	override suspend fun clearInMemory() {
		reads.clear()
		slots.clear()
		edits.clear()
	}

	suspend fun refreshAll() = refreshEach(state.value.gateways.ids(), ::refresh)

	suspend fun refresh(gatewayId: String) {
		val client = host.gateway
		val answer = reads.list(TAG, gatewayId, client?.let { held -> suspend { held.list(gatewayId) } }) ?: return
		state.update { held ->
			held.copy(
				gateways = held.gateways.withEntry(gatewayId) { entry ->
					entry.copy(
						mcpConnections = entry.mcpConnections.after(answer.each { it.connections }),
						mcpWatches = entry.mcpWatches.after(answer.each { it.watches }),
					)
				},
			)
		}
	}

	/** Silent where MCP is not served. */
	suspend fun refreshServed(gatewayId: String) = when (state.value.gateways.entry(gatewayId)?.mcpWatches) {
		null, GatewayList.NotServed -> Unit
		GatewayList.Unread, GatewayList.Unreachable, is GatewayList.Listed -> refresh(gatewayId)
	}

	/** Reads its server again. */
	suspend fun readTools(gatewayId: String, connectionId: String) {
		val ticket = slots.begin(gatewayId, McpSlot.Tools(connectionId))
		val answer = ask(gatewayId) { it.tools(gatewayId, connectionId) }
		slots.land(ticket) { held ->
			when (answer) {
				is ConsoleCall.Answered -> ToolsRead.Read(answer.value.tools, answer.value.failure)
				is ConsoleCall.Refused, ConsoleCall.Unreachable -> if (held is ToolsRead.Read) held else ToolsRead.Unreachable
			}
		}
		refresh(gatewayId)
	}

	fun editConnection(gatewayId: String, connectionId: String, draft: ConnectionDraft) {
		slots.land(slots.begin(gatewayId, McpSlot.Form(connectionId))) { draft }
	}

	suspend fun saveConnection(gatewayId: String, connectionId: String, draft: ConnectionDraft) {
		val sent = draft.toConnection()
		val saved = write(gatewayId, connectionId) {
			val answer = ask(gatewayId) { it.putConnection(gatewayId, connectionId, sent, draft.revision, draft.entryId) }
			refresh(gatewayId)
			val line = answer.refusedLine({ it.stored }, { it.refusal })
				.unlessHeld(state.value.gateways.mcpConnectionOn(gatewayId, connectionId)) { it.holds(sent, draft.entryId) }
			if (line == null) slots.land(slots.begin(gatewayId, McpSlot.Form(connectionId))) { null }
			line
		}
		// New: its page reads.
		if (saved && draft.revision > 0) readTools(gatewayId, connectionId)
	}

	suspend fun removeConnection(gatewayId: String, row: McpConnectionRow): Boolean = write(gatewayId, row.id) {
		val answer = ask(gatewayId) { it.removeConnection(gatewayId, row.id, row.revision) }
		refresh(gatewayId)
		answer.refusedLine({ it.removed }, { it.refusal })
	}

	suspend fun removeWatch(gatewayId: String, row: McpWatchRow): Boolean = write(gatewayId, row.id) {
		val answer = ask(gatewayId) { it.removeWatch(gatewayId, row.id, row.revision) }
		refresh(gatewayId)
		answer.refusedLine({ it.removed }, { it.refusal })
	}

	suspend fun readWatch(gatewayId: String, watchId: String, poll: Boolean) {
		val ticket = slots.begin(gatewayId, McpSlot.Result(watchId))
		slots.land(ticket) { it.copy(reading = true, said = null) }
		val answer = ask(gatewayId) { it.readWatch(gatewayId, watchId, poll) }
		slots.land(ticket) { held ->
			when (answer) {
				is ConsoleCall.Answered -> ResultRead(answer.value.landed())
				is ConsoleCall.Refused -> held.copy(reading = false, said = refusalLine(answer.reason))
				ConsoleCall.Unreachable -> held.copy(reading = false, said = GATEWAY_UNREACHABLE)
			}
		}
		refresh(gatewayId)
	}

	suspend fun commit(key: WatchKey, opening: Long) = edits.send(key, opening) { draft ->
		val watch = watchOf(draft, key.connectionId, view(key.gatewayId).toolsOf(key.connectionId))
			?: return@send EditOutcome.Stays(SaveSaid(mcpRefusalLine(Protocol.Wire.McpRefusal.INVALID.wire)))
		val answer = ask(key.gatewayId) { it.putWatch(key.gatewayId, draft.id, watch, draft.revision) }
		refresh(key.gatewayId)
		val line = answer.refusedLine({ it.stored }, { it.refusal })
			.unlessHeld(state.value.gateways.mcpWatchOn(key.gatewayId, draft.id)) { it.watch == watch }
		if (line == null) EditOutcome.Done else EditOutcome.Stays(SaveSaid(line))
	}

	/** Unanswered writes may land. */
	private fun <T> String?.unlessHeld(held: Lookup<T>, same: (T) -> Boolean): String? =
		takeUnless { this == GATEWAY_UNREACHABLE && foundRow(held)?.let(same) == true }

	private fun McpConnectionRow.holds(sent: McpConnection, sentEntry: String?): Boolean = connection == sent && entryId == sentEntry

	/** Null decodes as absent. */
	private fun ConsoleMcpWatchReadResult.landed(): JsonElement? = result ?: JsonNull.takeIf { row?.at != null }

	/** Null `call`: it landed. */
	private suspend fun write(gatewayId: String, id: String, call: suspend () -> String?): Boolean {
		val ticket = slots.begin(gatewayId, McpSlot.Writing(id))
		if (!slots.claim(ticket, take = { !it.busy }, taken = { Work(busy = true) })) return false
		var said: String? = null
		try {
			said = call()
			return said == null
		} finally {
			slots.land(ticket) { Work(said = said) }
		}
	}

	private suspend fun <T> ask(gatewayId: String, call: suspend (McpGateway) -> ConsoleCall<T>): ConsoleCall<T> {
		val client = host.gateway?.takeIf { state.value.gateways.has(gatewayId) } ?: return ConsoleCall.Unreachable
		return gatewayAttempt(TAG) { call(client) } ?: ConsoleCall.Unreachable
	}

	private companion object {
		const val TAG = "Mcp"
	}
}

/** Empty until read. */
internal fun McpView.toolsOf(connectionId: String): List<McpTool> = when (val read = tools[connectionId]) {
	is ToolsRead.Read -> read.tools
	ToolsRead.Reading, ToolsRead.Unreachable, null -> emptyList()
}

internal fun McpView.toolsFailureLine(connectionId: String): String? = when (val read = tools[connectionId]) {
	is ToolsRead.Read -> read.failure?.let(::mcpFailureLine)
	ToolsRead.Reading, ToolsRead.Unreachable, null -> null
}

/** Forms need their tools. */
internal fun watchStanding(held: Lookup<McpWatchRow>?, read: ToolsRead?): EditStanding {
	val record = editStanding(held)
	return when {
		record != EditStanding.READY -> record
		read == ToolsRead.Unreachable -> EditStanding.UNREACHABLE
		read == null || read == ToolsRead.Reading -> EditStanding.READING
		else -> EditStanding.READY
	}
}
