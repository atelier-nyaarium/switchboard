package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.AssistantIntegration
import com.atelier_nyaarium.switchboard.proto.DeviceCandidate
import com.atelier_nyaarium.switchboard.proto.DeviceCapability
import com.atelier_nyaarium.switchboard.proto.DeviceRecord
import com.atelier_nyaarium.switchboard.proto.DeviceSettingPut
import com.atelier_nyaarium.switchboard.proto.DeviceSettings
import com.atelier_nyaarium.switchboard.proto.INTEGRATIONS
import com.atelier_nyaarium.switchboard.proto.IntegrationGroup
import com.atelier_nyaarium.switchboard.proto.KasaClock
import com.atelier_nyaarium.switchboard.proto.KasaSettingPut
import com.atelier_nyaarium.switchboard.vault.VaultEntryView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationRulesTest {
	private fun entry(id: String, title: String, gateways: List<String>? = null) = VaultEntryView(
		id = id,
		revision = 1,
		createdBy = "owner",
		createdAt = 1,
		updatedAt = 1,
		publicTitle = title,
		publicDescription = null,
		privateTitle = null,
		privateDescription = null,
		gateways = gateways,
		gatewaysUnreadable = false,
		hasValue = true,
	)

	private fun plug(id: String, name: String, driver: String = "kasa") =
		DeviceRecord(id = id, name = name, kind = "switch", driver = driver, address = "192.168.1.$id", revision = 1)

	@Test
	fun `the Add page lists what the Gateway offers, grouped in declared order, and an older Gateway offers nothing`() {
		val all = addGroups(INTEGRATIONS.map { it.id }, "")

		assertEquals(listOf(IntegrationGroup.SERVICE, IntegrationGroup.BRAND), all.map { it.group })
		assertEquals(listOf("kasa"), addGroups(listOf("kasa", "unknown"), "").flatMap { group -> group.entries.map { it.id } })
		assertTrue(addGroups(null, "").isEmpty())
		assertEquals(listOf("ifttt"), addGroups(INTEGRATIONS.map { it.id }, "ift").flatMap { group -> group.entries.map { it.id } })
		assertTrue(addGroups(INTEGRATIONS.map { it.id }, "zigbee").isEmpty())
	}

	@Test
	fun `a service is added once it holds a grant, labelled by the catalogue, and its entry offers only usable vault entries`() {
		val entries = listOf(entry("key", "Hook key"), entry("other", "Elsewhere", gateways = listOf("another")))
		val services = listOf(
			AssistantIntegration("ifttt", "IFTTT webhook", listOf("key")),
			AssistantIntegration("later", "Later", emptyList()),
		)

		val rows = serviceRows(services, entries)
		val ifttt = INTEGRATIONS.first { it.id == "ifttt" }
		val answered = AssistantRead.Answered(assistantState(integrations = services))
		val page = serviceEntryOf(answered, ifttt, entries, "gateway")

		assertEquals(listOf("ifttt" to "IFTTT"), rows.map { it.id to it.label })
		assertTrue(rows.single().grantedLine.contains("Hook key"))
		assertEquals(listOf("key"), page?.offered?.map { it.id })
		assertEquals(listOf("key"), page?.grants)
		assertNull(serviceEntryOf(answered, INTEGRATIONS.first { it.id == "kasa" }, entries, "gateway"))
	}

	@Test
	fun `a service's entry offers no key until its Gateway's grants are read`() {
		val ifttt = INTEGRATIONS.first { it.id == "ifttt" }
		val entries = listOf(entry("key", "Hook key"))

		assertNull(serviceEntryOf(AssistantRead.Reading, ifttt, entries, "gateway"))
		assertNull(serviceEntryOf(AssistantRead.Refused, ifttt, entries, "gateway"))
		val older = serviceEntryOf(AssistantRead.Answered(assistantState()), ifttt, entries, "gateway")
		assertEquals(emptyList<String>(), older?.grants)
	}

	@Test
	fun `a device row names its brand and shows a status line only while the switch cannot say the state`() {
		val record = plug("aa:bb:cc:dd:ee:01", "Light")

		assertEquals("Kasa", brandLine(record))
		assertEquals("acme", brandLine(record.copy(driver = "acme")))
		assertNull(troubleLine(DeviceLive("on")))
		assertEquals("On · last known", troubleLine(DeviceLive("on", stale = true)))
		assertEquals("Not answering", troubleLine(DeviceLive("unreachable")))
		assertNull(troubleLine(null))
		assertEquals(listOf(DeviceCapability.SWITCH), capabilitiesOf(record.copy(driver = "acme")))
		assertTrue(DeviceCapability.CLOUD in capabilitiesOf(record))
	}

	@Test
	fun `a brand's page lists what a hand left something for, paired or not, and an unpaired driverless device on Kasa's`() {
		fun found(mac: String, driver: String?) = DeviceCandidate(mac, "192.0.2.1", "", "model", "1.0", "1.0", driver)
		val bare = found("aa:bb:cc:dd:ee:10", null)
		val pairedBare = found("aa:bb:cc:dd:ee:11", null)
		val held = found("aa:bb:cc:dd:ee:30", "tapo")
		val unheld = found("aa:bb:cc:dd:ee:31", "tapo")
		val pairedHeld = found("aa:bb:cc:dd:ee:32", "tapo")
		val scan = DevicesView(scan = ScanView.Found(listOf(bare, pairedBare, held, unheld, pairedHeld)))
		val all = scan.copy(list = DeviceListView.Listed(emptyList(), 1L)).scanned().orEmpty()
		val paired = setOf(pairedBare.mac, pairedHeld.mac)
		val holds = { mac: String -> mac == held.mac || mac == pairedHeld.mac }

		assertNull(scan.scanned())
		assertEquals(listOf(bare), foundFor("kasa", all, paired, holds))
		assertEquals(listOf(held, pairedHeld), foundFor("tapo", all, paired, holds))
		assertEquals(listOf(false, true, false), listOf(true to true, true to false, false to false).map { (p, h) -> addSettled(p, h) })
	}

	@Test
	fun `the cloud act carries its write and is offered only while the plug is bound`() {
		val cloud = INTEGRATIONS.flatMap { it.acts }.single { it.key == ACT_CLOUD_DISCONNECT }
		val bound = DeviceSettings.Kasa(led = true, clock = KasaClock(time = "2026-11-02T18:00:00-08:00", zone = "PST8PDT"), cloud = "bound")

		assertEquals(DeviceSettingPut.Kasa(KasaSettingPut.Cloud("disconnected")), cloud.put)
		assertTrue(actOffered(ACT_CLOUD_DISCONNECT, bound))
		assertEquals(false, actOffered(ACT_CLOUD_DISCONNECT, bound.copy(cloud = "disconnected")))
		assertEquals(false, actOffered(ACT_CLOUD_DISCONNECT, null))
	}
}
