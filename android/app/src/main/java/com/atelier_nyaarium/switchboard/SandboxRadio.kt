package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.ConsoleRadioSettingsPutResult
import com.atelier_nyaarium.switchboard.proto.ConsoleRadioSettingsResult
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.RadioLastRepair
import kotlinx.coroutines.delay

private const val RADIO_ROUND_TRIP_MS = 500L
private const val MINUTE_MS = 60_000L

/** Second Gateway is not served. */
internal class SandboxRadioGateway(
	private val now: () -> Long = System::currentTimeMillis,
	private val pause: suspend () -> Unit = { delay(RADIO_ROUND_TRIP_MS) },
) : RadioGateway {
	private val held = mutableMapOf<String, ConsoleRadioSettingsResult>()

	private fun settingsOf(gatewayId: String): ConsoleRadioSettingsResult = held.getOrPut(gatewayId) {
		if (gatewayId == EMPTY_GATEWAY) {
			ConsoleRadioSettingsResult(restart = false, revision = 0L)
		} else {
			ConsoleRadioSettingsResult(
				restart = true,
				revision = 1L,
				last = RadioLastRepair(at = now() - 40 * MINUTE_MS, event = "repaired", by = "adapter", silentMs = 12 * MINUTE_MS, outcome = "repaired"),
			)
		}
	}

	private suspend fun <T> answered(gatewayId: String, answer: () -> T): ConsoleCall<T> {
		pause()
		return when (gatewayId) {
			SANDBOX_NEVER_REGISTERED -> ConsoleCall.Unreachable
			SECOND_SANDBOX_GATEWAY -> ConsoleCall.Refused(Protocol.Wire.OP_REASON_NOT_SERVED)
			else -> ConsoleCall.Answered(answer())
		}
	}

	override suspend fun settings(gatewayId: String) = answered(gatewayId) { settingsOf(gatewayId) }

	override suspend fun put(gatewayId: String, restart: Boolean, entryId: String?, baseRevision: Long) = answered(gatewayId) {
		val current = settingsOf(gatewayId)
		if (current.revision != baseRevision) {
			ConsoleRadioSettingsPutResult(stored = false, refusal = "changed", settings = current)
		} else {
			val next = current.copy(restart = restart, entryId = entryId, revision = current.revision + 1)
			held[gatewayId] = next
			ConsoleRadioSettingsPutResult(stored = true, settings = next)
		}
	}
}
