package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.ConsoleRadioSettingsPutResult
import com.atelier_nyaarium.switchboard.proto.ConsoleRadioSettingsResult
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.RadioLastRepair
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

private const val HOUR_MS = 3_600_000L

class RadioSettingsTest {
	private val on = ConsoleRadioSettingsResult(restart = true, entryId = "sudo", revision = 3L)
	private val held = RadioRead.Read(on)

	private fun last(outcome: String, by: String? = null) =
		RadioLastRepair(at = 0L, event = if (outcome == "repaired") "repaired" else "frozen", by = by, silentMs = 0L, outcome = outcome)

	@Test
	fun aReadKeepsWhatWasDrawnThroughSilenceAndANotServedGatewayHasNoSection() {
		val notServed = radioReadAfter(RadioRead.Reading, ConsoleCall.Refused(Protocol.Wire.OP_REASON_NOT_SERVED))

		assertEquals(held, radioReadAfter(RadioRead.Reading, ConsoleCall.Answered(on)))
		assertEquals(listOf(held, held), listOf(ConsoleCall.Unreachable, ConsoleCall.Refused("x")).map { radioReadAfter(held, it) })
		assertEquals(RadioRead.Unreachable, radioReadAfter(RadioRead.Reading, ConsoleCall.Unreachable))
		assertEquals(
			listOf(RadioSection.Hidden, RadioSection.Offline, RadioSection.Reading, RadioSection.Offline, RadioSection.Offline),
			listOf(
				radioSection(true, RadioView(notServed), 0L),
				radioSection(true, RadioView(RadioRead.Unreachable), 0L),
				radioSection(true, RadioView(), 0L),
				radioSection(false, RadioView(), 0L),
				radioSection(false, RadioView(held), 0L),
			),
		)
		val shown = radioSection(true, RadioView(RadioRead.Read(on.copy(last = last("repaired", "scan"))), Work(busy = true)), HOUR_MS)
		assertEquals(RadioSection.Shown(true, "sudo", busy = true, said = null, last = "Last repaired 1 hour ago by restarting the scan"), shown)
	}

	@Test
	fun aSaveLandsItsAnswerAndOnlyAChangedRefusalAdoptsTheSavedSetting() {
		val newer = on.copy(restart = false, revision = 4L)
		val put = { stored: Boolean, refusal: String? -> ConsoleCall.Answered(ConsoleRadioSettingsPutResult(stored, refusal, newer)) }

		assertEquals(RadioSaved(RadioRead.Read(newer), null), radioSaved(held, put(true, null)))
		assertEquals(RadioSaved(RadioRead.Read(newer), radioRefusalLine("changed")), radioSaved(held, put(false, "changed")))
		assertEquals(RadioSaved(held, radioRefusalLine("unsaved")), radioSaved(held, put(false, "unsaved")))
		assertEquals(RadioSaved(held, GATEWAY_UNREACHABLE), radioSaved(held, ConsoleCall.Unreachable))
	}

	@Test
	fun theLastRepairSaysHowItWasRepairedOrWhyItStayedFrozen() {
		assertEquals(
			listOf(
				"Last repaired 1 hour ago by powering the adapter off and on",
				"Last repaired 1 hour ago by restarting the service",
				"Frozen 1 hour ago: no sudo password is set",
				"Frozen 1 hour ago: the sudo password was refused",
				"Frozen 1 hour ago: the host daemon did not answer",
				"Frozen 1 hour ago",
			),
			listOf(last("repaired", "adapter"), last("repaired", "service"), last("no_key"), last("wrong_password"), last("unreachable"), last("newer"))
				.map { radioLastLine(it, HOUR_MS) },
		)
	}

	@Test
	fun switchingOnSavesAtTheReadRevisionAndAStaleOneAdoptsWhatIsSaved() = runBlocking {
		val gateway = SandboxRadioGateway(now = { 0L }, pause = {})
		val ops = RadioSettingsOps(
			object : RadioHost {
				override val gateway = gateway
				override val generation = ProvisionFence()
			},
		)
		fun section() = radioSection(true, ops.views.value[EMPTY_GATEWAY] ?: RadioView(), 0L) as RadioSection.Shown

		ops.refreshAll(listOf(EMPTY_GATEWAY, SECOND_SANDBOX_GATEWAY))
		assertEquals(false, section().restart)
		assertEquals(RadioSection.Hidden, radioSection(true, ops.views.value.getValue(SECOND_SANDBOX_GATEWAY), 0L))
		ops.save(EMPTY_GATEWAY, restart = true, entryId = null)
		assertEquals(true to null, section().restart to section().entryId)
		// Saved elsewhere since.
		gateway.put(EMPTY_GATEWAY, restart = false, entryId = null, baseRevision = 1L)
		ops.save(EMPTY_GATEWAY, restart = true, entryId = "sudo")
		assertEquals(Triple(false, null, radioRefusalLine("changed")), Triple(section().restart, section().entryId, section().said))
	}

	@Test
	fun theBluetoothServiceHasItsOwnLabel() {
		assertEquals("Bluetooth restart", serviceName(testRegistry("sakura"), "sakura", "bluetooth"))
	}
}
