package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.ConsoleOp
import com.atelier_nyaarium.switchboard.proto.ConsoleRadioSettingsPutResult
import com.atelier_nyaarium.switchboard.proto.ConsoleRadioSettingsResult

internal class ConsoleRadioGateway(private val client: ConsoleClient) : RadioGateway {
	override suspend fun settings(gatewayId: String): ConsoleCall<ConsoleRadioSettingsResult> =
		client.consoleCall(gatewayId, ConsoleOp.RadioSettings)

	override suspend fun put(gatewayId: String, restart: Boolean, entryId: String?, baseRevision: Long): ConsoleCall<ConsoleRadioSettingsPutResult> =
		client.consoleCall(gatewayId, ConsoleOp.RadioSettingsPut(restart = restart, entryId = entryId, baseRevision = baseRevision))
}
