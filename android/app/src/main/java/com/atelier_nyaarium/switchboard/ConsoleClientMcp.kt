package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.ConsoleMcpConnectionRemoveResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpConnectionResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpListResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpToolsResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpWatchReadResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpWatchRemoveResult
import com.atelier_nyaarium.switchboard.proto.ConsoleMcpWatchResult
import com.atelier_nyaarium.switchboard.proto.ConsoleOp
import com.atelier_nyaarium.switchboard.proto.McpConnection
import com.atelier_nyaarium.switchboard.proto.McpWatch

internal class ConsoleMcpGateway(private val client: ConsoleClient) : McpGateway {
	override suspend fun list(gatewayId: String): ListAnswer<ConsoleMcpListResult> =
		client.listAnswer<ConsoleMcpListResult, _>(gatewayId, ConsoleOp.McpList) { listOf(it) }

	override suspend fun putConnection(
		gatewayId: String,
		id: String,
		connection: McpConnection,
		baseRevision: Long,
		entryId: String?,
	): ConsoleCall<ConsoleMcpConnectionResult> = client.consoleCall(
		gatewayId,
		ConsoleOp.McpConnectionPut(id = id, connection = connection, baseRevision = baseRevision, entryId = entryId),
	)

	override suspend fun removeConnection(gatewayId: String, id: String, baseRevision: Long): ConsoleCall<ConsoleMcpConnectionRemoveResult> =
		client.consoleCall(gatewayId, ConsoleOp.McpConnectionRemove(id = id, baseRevision = baseRevision))

	override suspend fun tools(gatewayId: String, id: String): ConsoleCall<ConsoleMcpToolsResult> =
		client.consoleCall(gatewayId, ConsoleOp.McpTools(id = id))

	override suspend fun putWatch(gatewayId: String, id: String, watch: McpWatch, baseRevision: Long): ConsoleCall<ConsoleMcpWatchResult> =
		client.consoleCall(gatewayId, ConsoleOp.McpWatchPut(id = id, watch = watch, baseRevision = baseRevision))

	override suspend fun removeWatch(gatewayId: String, id: String, baseRevision: Long): ConsoleCall<ConsoleMcpWatchRemoveResult> =
		client.consoleCall(gatewayId, ConsoleOp.McpWatchRemove(id = id, baseRevision = baseRevision))

	override suspend fun readWatch(gatewayId: String, id: String, poll: Boolean): ConsoleCall<ConsoleMcpWatchReadResult> =
		client.consoleCall(gatewayId, ConsoleOp.McpWatchRead(id = id, poll = poll))
}
