package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.liveconsole.refusalLine
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpConnectionResult
import com.atelier_nyaarium.switchboard.proto.McpConnection
import com.atelier_nyaarium.switchboard.proto.Protocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val FULL = "sakura"

class McpOpsTest {
	private val state = MutableStateFlow(ChatState(gateways = testRegistry(FULL, SECOND_SANDBOX_GATEWAY)))
	private val shelf = SandboxMcpGateway(pause = {})
	private var gateway: McpGateway = shelf
	private val provision = ProvisionFence()
	private val ops = McpOps(
		state,
		object : McpHost {
			override val gateway get() = this@McpOpsTest.gateway
			override val generation = provision
		},
	)

	private fun connections() = state.value.gateways.entry(FULL)!!.mcpConnections

	private fun names(): List<String> = when (val list = connections()) {
		is GatewayList.Listed -> list.rows.map { it.connection.name }
		GatewayList.Unread, GatewayList.Unreachable, GatewayList.NotServed -> emptyList()
	}

	private val draft = ConnectionDraft(name = "New", url = "https://new.example")

	/** Lands unanswered. */
	private class Losing(private val held: McpGateway) : McpGateway by held {
		override suspend fun putConnection(
			gatewayId: String,
			id: String,
			connection: McpConnection,
			baseRevision: Long,
			entryId: String?,
		): ConsoleCall<ConsoleMcpConnectionResult> {
			held.putConnection(gatewayId, id, connection, baseRevision, entryId)
			return ConsoleCall.Unreachable
		}
	}

	@Test
	fun bothListsLandTogetherAndAnOlderGatewayServesNeither() = runBlocking {
		ops.refreshAll()

		assertEquals(listOf("Ops", "Billing"), names())
		assertEquals(Lookup.Gone, state.value.gateways.mcpWatchOn(FULL, "gone"))
		val older = state.value.gateways.entry(SECOND_SANDBOX_GATEWAY)!!
		assertEquals(GatewayList.NotServed to GatewayList.NotServed, older.mcpConnections to older.mcpWatches)
		assertEquals(listOf(FULL), mcpGateways(state.value.gateways))
	}

	@Test
	fun aRefusedSaveKeepsTheDraftAndSaysWhyAndAStoredOneDropsIt() = runBlocking {
		ops.editConnection(FULL, "new", draft.copy(url = "http://plain"))
		ops.saveConnection(FULL, "new", draft.copy(url = "http://plain"))
		assertEquals(draft.copy(url = "http://plain") to mcpRefusalLine("bad_url"), ops.view(FULL).drafts["new"] to ops.view(FULL).work["new"]?.said)

		ops.saveConnection(FULL, "new", draft)

		assertNull(ops.view(FULL).drafts["new"])
		assertEquals(Work(), ops.view(FULL).work["new"])
		assertEquals(listOf("Ops", "Billing", "New"), names())
	}

	@Test
	fun aSaveItsGatewayRefusesSaysTheGatewaysReason() = runBlocking {
		ops.saveConnection(SECOND_SANDBOX_GATEWAY, "new", draft)

		assertEquals(refusalLine(Protocol.Wire.OP_REASON_NOT_SERVED), ops.view(SECOND_SANDBOX_GATEWAY).work["new"]?.said)
	}

	@Test
	fun aFailedToolReadKeepsItsFailure() = runBlocking {
		ops.readTools(FULL, SANDBOX_LOCKED_CONNECTION)
		ops.readTools(FULL, "sandbox-mcp")

		assertEquals(
			listOf("Unauthorized", null),
			listOf(SANDBOX_LOCKED_CONNECTION, "sandbox-mcp").map { ops.view(FULL).toolsFailureLine(it) },
		)
	}

	@Test
	fun aSaveWhoseAnswerWasLostButLandedReadsAsStored() = runBlocking {
		gateway = Losing(shelf)

		ops.saveConnection(FULL, "new", draft)

		assertEquals(Work(), ops.view(FULL).work["new"])
		assertEquals(listOf("Ops", "Billing", "New"), names())
	}

	@Test
	fun aWatchSavesThroughItsEditorAndReadsItsResult() = runBlocking {
		ops.readTools(FULL, "sandbox-mcp")
		val key = WatchKey(FULL, "sandbox-mcp", null)
		ops.edits.show(key)
		val opening = ops.edits.open(key, WatchDraft(id = "w", name = "Queues", tool = "queue_status", args = mapOf("region" to "\"eu\"")))!!

		assertEquals(EditOutcome.Stays<WatchDraft, SaveSaid>(SaveSaid(mcpRefusalLine("name_taken"))), ops.commit(key, opening))
		ops.edits.edit(key, opening) { it.copy(name = "Other") }
		assertEquals(EditOutcome.Done, ops.commit(key, opening))
		ops.readWatch(FULL, "w", poll = true)

		assertEquals(true, ops.view(FULL).results["w"]?.result != null)
		// Failing, so nothing landed.
		ops.readWatch(FULL, SANDBOX_FAILING_WATCH, poll = true)
		assertEquals(ResultRead(), ops.view(FULL).results[SANDBOX_FAILING_WATCH])
	}

	@Test
	fun removingAConnectionTakesItsWatches() = runBlocking {
		ops.refresh(FULL)
		val row = foundRow(state.value.gateways.mcpConnectionOn(FULL, "sandbox-mcp"))!!

		assertEquals(false, ops.removeConnection(FULL, row.copy(revision = 9L)))
		assertEquals(mcpRefusalLine("changed"), ops.view(FULL).work[row.id]?.said)
		assertEquals(true, ops.removeConnection(FULL, row))
		assertEquals(Lookup.Gone, state.value.gateways.mcpWatchOn(FULL, SANDBOX_WATCH))
	}

	@Test
	fun aSecondSaveWhileOneIsOutSendsNothingAndAReprovisionDropsALateResult() = runBlocking {
		val gate = CompletableDeferred<Unit>()
		var sent = 0
		gateway = object : McpGateway by shelf {
			override suspend fun putConnection(gatewayId: String, id: String, connection: McpConnection, baseRevision: Long, entryId: String?): ConsoleCall<ConsoleMcpConnectionResult> {
				sent++
				gate.await()
				return shelf.putConnection(gatewayId, id, connection, baseRevision, entryId)
			}

			override suspend fun readWatch(gatewayId: String, id: String, poll: Boolean) = run {
				gate.await()
				shelf.readWatch(gatewayId, id, poll)
			}
		}
		val first = async { ops.saveConnection(FULL, "new", draft) }
		val late = async { ops.readWatch(FULL, SANDBOX_WATCH, poll = false) }
		yield()
		ops.saveConnection(FULL, "new", draft)
		assertEquals(1, sent)

		provision.reprovision { ops.clearInMemory() }
		gate.complete(Unit)
		first.await()
		late.await()

		assertNull(ops.view(FULL).results[SANDBOX_WATCH]?.result)
	}

	@Test
	fun aWatchFormWaitsForItsToolsAndItsRow() {
		val read = ToolsRead.Read(emptyList())

		assertEquals(
			listOf(EditStanding.READY, EditStanding.READING, EditStanding.READING, EditStanding.UNREACHABLE, EditStanding.GONE),
			listOf(
				watchStanding(null, read),
				watchStanding(null, null),
				watchStanding(Lookup.Reading, read),
				watchStanding(null, ToolsRead.Unreachable),
				watchStanding(Lookup.Gone, read),
			),
		)
	}
}
