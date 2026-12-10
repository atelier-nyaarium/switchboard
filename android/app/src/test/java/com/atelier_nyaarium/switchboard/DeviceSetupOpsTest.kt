package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.DeviceCandidate
import com.atelier_nyaarium.switchboard.proto.IntegrationSetupProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PLUG = "aa:bb:cc:dd:ee:10"
private const val CAM = "aa:bb:cc:dd:ee:30"
private const val CAM_B = "aa:bb:cc:dd:ee:31"

private val plugAsk = SetupAsk(IntegrationSetupProtocol.KASA, "TP-LINK_Smart Plug_")
private val cameraAsk = SetupAsk(IntegrationSetupProtocol.TAPO_CAMERA, "Tapo_Cam_")

private class FakePlatform(var stored: SetupMemory = SetupMemory(ssid = "Home", wifiEntry = "wifi-key")) : SetupPlatform {
	/** The phone's scan; null without location. */
	var scan: List<HeardNetwork>? = null
	private var held = listOf<PendingSetup>()

	override fun memory() = stored

	override fun remember(memory: SetupMemory) {
		stored = memory
	}

	/** The phone cannot write. */
	var holdFails = false

	override fun heard() = scan

	override fun pending() = held

	override fun hold(pending: PendingSetup) {
		check(!holdFails) { "not written" }
		held = held.filterNot { it.mac == pending.mac } + pending
	}

	override fun drop(mac: String) {
		held = held.filterNot { it.mac == mac }
	}
}

/** Joins its home only with `goodPassword`. */
private class FakePlug(var goodPassword: String = "right", var mac: String = PLUG.uppercase()) {
	val sent = mutableListOf<String>()
	var joins = 0
	var declines = false
	var onNetwork = false

	/** The picker stays up, unanswered. */
	var pickerWaits = false
	var released = 0

	/** Holds the hand's first write. */
	var handGate: CompletableDeferred<Unit>? = null

	fun candidate(): DeviceCandidate? =
		if (onNetwork) DeviceCandidate(canonicalMac(mac), "192.0.2.10", "", "HS103(US)", "3.0", "1.0.3") else null

	suspend fun join(networkPrefix: String): PlugLink? {
		joins += 1
		if (pickerWaits) {
			try {
				awaitCancellation()
			} finally {
				released += 1
			}
		}
		if (declines || onNetwork) return null
		return object : PlugLink {
			override suspend fun request(json: String): String {
				sent += json
				return when {
					json.contains("get_sysinfo") ->
						"""{"system":{"get_sysinfo":{"mac":"$mac","model":"HS103(US)","alias":"","err_code":0}}}"""
					json.contains("get_scaninfo") ->
						"""{"netif":{"get_scaninfo":{"ap_list":[{"ssid":"Far","key_type":3},{"ssid":"Home","key_type":3},{"ssid":"","key_type":0}],"err_code":0}}}"""
					json.contains("set_stainfo") -> {
						onNetwork = json.contains("\"password\":\"$goodPassword\"")
						"""{"netif":{"set_stainfo":{"err_code":0}}}"""
					}
					else -> {
						handGate?.await()
						"""{"system":{"set_dev_alias":{"err_code":0}}}"""
					}
				}
			}

			override fun close() = Unit
		}
	}
}

private data class Added(val mac: String, val name: String, val credential: SetupCredential?)

private class FakeGateway(private val present: () -> DeviceCandidate?, var paired: Boolean = false) : SetupGateway {
	val added = mutableListOf<Added>()
	var refuseAdd = false
	var network: String? = null

	/** Answers an add in place of storing it. */
	var interject: (suspend () -> SetupAdded)? = null

	override suspend fun scan(gatewayId: String) = Unit

	override fun arrived(gatewayId: String, mac: String): DeviceCandidate? = present()?.takeIf { it.mac == mac }

	override suspend fun add(gatewayId: String, candidate: DeviceCandidate, name: String, credential: SetupCredential?): SetupAdded {
		interject?.let { return it() }
		if (refuseAdd) return SetupAdded.REFUSED
		added += Added(candidate.mac, name, credential)
		paired = true
		return SetupAdded.STORED
	}

	override fun pairedName(gatewayId: String, mac: String): String? = "Paired".takeIf { paired }

	override suspend fun homeNetwork(gatewayId: String): String? = network
}

private fun setupOps(
	platform: FakePlatform,
	gateway: SetupGateway,
	plug: FakePlug? = null,
	camera: SandboxTapoSetup? = null,
	vault: () -> List<SetupCredential> = { emptyList() },
	zone: () -> TapoZone = { TapoZone("America/Los_Angeles", "UTC-08:00") },
) = DeviceSetupOps(
	platform = platform,
	gateway = gateway,
	driverOf = setupDrivers(
		plug = { prefix -> plug?.join(prefix) },
		camera = { prefix -> camera?.join(prefix) },
		held = { platform.pending().map { it.credential } + vault() },
		zone = zone,
	),
	waitMs = 20L,
	gatewayEveryMs = 1L,
)

private class PlugRig(memory: SetupMemory = SetupMemory(ssid = "Home", wifiEntry = "wifi-key"), paired: Boolean = false) {
	val platform = FakePlatform(memory)
	val plug = FakePlug()
	val gateway = FakeGateway({ plug.candidate() }, paired)
	val setup = setupOps(platform, gateway, plug = plug)
}

/** The sandbox camera, speaking the real V3 crypto. */
private class CameraRig(
	mac: String = CAM,
	paired: Boolean = false,
	admin: String = TAPO_FACTORY_PASSWORD,
	vault: List<SetupCredential> = emptyList(),
) {
	val platform = FakePlatform(SetupMemory(ssid = "Sandbox Home"))

	/** What the phone held when the camera's password changed. */
	val heldAtChange = mutableListOf<String?>()
	val camera = SandboxTapoSetup(
		mac = mac,
		paceMs = 0L,
		onAdminChange = { heldAtChange += platform.pending().heldFor("g1", mac)?.admin },
		admin = admin,
	)
	val gateway = FakeGateway({ camera.joined() }, paired)
	val setup = setupOps(platform, gateway, camera = camera, vault = { vault })

	suspend fun setUp(wifi: String = "wifi-password") {
		setup.start("g1", cameraAsk)
		setup.hand("Doorway", wifi, null)
	}
}

class DeviceSetupOpsTest {
	private suspend fun until(check: () -> Boolean) = withTimeout(2_000) { while (!check()) delay(2) }

	@Test
	fun `a fresh plug is read on its own network, handed the home WiFi, and added once it answers the Gateway`() = runBlocking {
		val rig = PlugRig()

		rig.setup.start("sakura", plugAsk)
		val ready = rig.setup.view.value!!
		rig.setup.hand("On-Air Sign", "right", "wifi-key")
		val done = rig.setup.view.value!!

		assertEquals(SetupStage.READY, ready.stage)
		assertEquals(PLUG, ready.device?.mac)
		assertEquals(listOf("Far", "Home"), ready.homes.map { it.ssid })
		assertNull(ready.signals)
		assertEquals("Home", ready.home?.ssid)
		assertEquals("", ready.name)
		assertEquals(SetupStage.DONE, done.stage)
		assertEquals(PLUG, done.deviceId)
		assertEquals(listOf(Added(PLUG, "On-Air Sign", null)), rig.gateway.added)
		assertTrue(KasaSetupCommands.alias("On-Air Sign") in rig.plug.sent)
		assertTrue(KasaSetupCommands.join(HomeNetwork("Home", 3), "right") in rig.plug.sent)
		assertEquals(SetupMemory(ssid = "Home", wifiEntry = "wifi-key"), rig.platform.stored)
		assertTrue(rig.platform.pending().isEmpty())
	}

	@Test
	fun `a plug that never joins asks for the password, and a typed one rejoins the same plug and adds it`() = runBlocking {
		val rig = PlugRig()

		rig.setup.start("sakura", plugAsk)
		rig.setup.hand("Sign", "wrong", "wifi-key")
		val asked = rig.setup.view.value!!
		rig.setup.hand("Sign", "right", null)

		assertEquals(SetupStage.ASK_PASSWORD, asked.stage)
		assertEquals(SetupSaid.NOT_SEEN, asked.said)
		assertEquals(2, rig.plug.joins)
		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals("wifi-key", rig.platform.stored.wifiEntry)
	}

	@Test
	fun `a retry that picks a different plug hands it nothing`() = runBlocking {
		val rig = PlugRig()

		rig.setup.start("sakura", plugAsk)
		rig.setup.hand("Sign", "wrong", null)
		rig.plug.mac = "AA:BB:CC:DD:EE:11"
		val before = rig.plug.sent.count { it.contains("set_stainfo") }
		rig.setup.hand("Sign", "right", null)

		assertEquals(SetupSaid.OTHER_DEVICE, rig.setup.view.value?.said)
		assertEquals(before, rig.plug.sent.count { it.contains("set_stainfo") })
	}

	@Test
	fun `a timed-out wait offers Keep waiting, which takes a plug that joined late without rejoining, once`() = runBlocking {
		val rig = PlugRig()

		rig.setup.start("sakura", plugAsk)
		rig.setup.hand("Sign", "wrong", null)
		val asked = rig.setup.view.value!!
		rig.plug.onNetwork = true
		rig.setup.watchAgain()
		rig.setup.watchAgain()

		assertTrue(setupWatches(asked))
		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(1, rig.plug.joins)
		assertEquals(1, rig.gateway.added.size)
	}

	@Test
	fun `a paired plug set up again keeps its paired name and is done, with no add, only once the scan finds it`() = runBlocking {
		val rig = PlugRig(paired = true)

		rig.setup.start("sakura", plugAsk)
		val ready = rig.setup.view.value!!
		rig.setup.hand("Sign", "wrong", null)
		val unseen = rig.setup.view.value!!
		rig.setup.hand("Sign", "right", null)

		assertEquals("Paired", ready.name)
		assertEquals(SetupStage.ASK_PASSWORD to SetupSaid.NOT_SEEN, unseen.stage to unseen.said)
		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertTrue(rig.gateway.added.isEmpty())
	}

	@Test
	fun `a second tap of Set up while the first hands runs nothing after it`() = runBlocking {
		val rig = PlugRig()
		rig.plug.handGate = CompletableDeferred()
		rig.setup.start("sakura", plugAsk)

		val first = launch { rig.setup.hand("Sign", "right", null) }
		val second = launch { rig.setup.hand("Sign", "right", null) }
		until { rig.plug.sent.any { it.contains("set_dev_alias") } }
		rig.plug.handGate?.complete(Unit)
		first.join()
		second.join()

		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(1, rig.plug.joins)
		assertEquals(1, rig.plug.sent.count { it.contains("set_stainfo") })
		assertEquals(1, rig.gateway.added.size)
	}

	@Test
	fun `a start on another Gateway while a hand is in flight cuts nothing, and the run's device opens only on its own Gateway`() = runBlocking {
		val rig = PlugRig()
		rig.plug.handGate = CompletableDeferred()
		rig.setup.start("sakura", plugAsk)
		val handing = launch { rig.setup.hand("Sign", "right", null) }
		until { rig.plug.sent.any { it.contains("set_dev_alias") } }

		rig.setup.open("mikan", plugAsk)
		val during = rig.setup.view.value!!
		rig.plug.handGate?.complete(Unit)
		handing.join()
		val done = rig.setup.view.value!!

		assertEquals("sakura" to SetupStage.HANDING, during.gatewayId to during.stage)
		assertEquals(1, rig.plug.joins)
		assertEquals(SetupStage.DONE, done.stage)
		assertEquals(PLUG, setupDeviceOn(done, "sakura"))
		assertNull(setupDeviceOn(done, "mikan"))
	}

	@Test
	fun `Ask again during a retry's rejoin asks the picker once more and keeps the same-device check`() = runBlocking {
		val rig = PlugRig()
		rig.setup.start("sakura", plugAsk)
		rig.setup.hand("Sign", "wrong", null)
		rig.plug.pickerWaits = true
		val retry = launch { rig.setup.hand("Sign", "right", null) }
		until { rig.plug.joins == 2 }

		rig.plug.pickerWaits = false
		rig.plug.mac = "AA:BB:CC:DD:EE:11"
		rig.setup.open("sakura", plugAsk)
		retry.join()

		assertEquals(1, rig.plug.released)
		assertEquals(3, rig.plug.joins)
		assertEquals(SetupStage.ASK_PASSWORD to SetupSaid.OTHER_DEVICE, rig.setup.view.value?.let { it.stage to it.said })
		assertEquals(0, rig.plug.sent.count { it.contains("\"password\":\"right\"") })
	}

	@Test
	fun `with location, the networks list strongest first by the phone's own signal, in three bars`() = runBlocking {
		val rig = PlugRig()
		rig.platform.scan = listOf(
			HeardNetwork("Home", 2437, -50, ageMs = 1_000),
			HeardNetwork("Home", 5180, -30, ageMs = 1_000),
			HeardNetwork("Far", 2412, -85, ageMs = 1_000),
			HeardNetwork("Far", 2462, -75, ageMs = 1_000),
			HeardNetwork("Far", 2437, -40, ageMs = 600_000),
			HeardNetwork("Elsewhere", 2412, -40, ageMs = 1_000),
		)

		rig.setup.start("sakura", plugAsk)
		val ready = rig.setup.view.value!!

		assertEquals(mapOf("Home" to -50, "Far" to -75), ready.signals)
		assertEquals(
			listOf(HomeRow(HomeNetwork("Home", 3), picked = true, bars = 3), HomeRow(HomeNetwork("Far", 3), picked = false, bars = 1)),
			homeRows(ready),
		)
		assertEquals(WifiLine.Picked("Home", 3), wifiLine(ready, open = false))
		assertEquals(listOf(3, 2, 1, null), listOf(-55, -70, -90, null).map(::signalBars))
	}

	@Test
	fun `a declined join and a refused add each say why, and cancel ends the run`() = runBlocking {
		val declined = PlugRig().apply { plug.declines = true }
		declined.setup.start("sakura", plugAsk)
		assertEquals(SetupStage.FAILED to SetupSaid.NOT_JOINED, declined.setup.view.value?.let { it.stage to it.said })

		val adding = PlugRig().apply { gateway.refuseAdd = true }
		adding.setup.start("sakura", plugAsk)
		adding.setup.hand("Sign", "right", null)
		assertEquals(SetupStage.FAILED to SetupSaid.NOT_ADDED, adding.setup.view.value?.let { it.stage to it.said })

		adding.setup.cancel()
		assertNull(adding.setup.view.value)
	}

	@Test
	fun `Cancel does not cut a hand in flight, and ends a retry that waits on the picker again`() = runBlocking {
		val rig = PlugRig()
		rig.plug.handGate = CompletableDeferred()
		rig.setup.start("sakura", plugAsk)
		val handing = launch { rig.setup.hand("Sign", "wrong", null) }
		until { rig.plug.sent.any { it.contains("set_dev_alias") } }

		rig.setup.cancel()
		val during = rig.setup.view.value?.stage
		rig.plug.handGate?.complete(Unit)
		handing.join()
		val asked = rig.setup.view.value?.stage

		rig.plug.pickerWaits = true
		val retry = launch { rig.setup.hand("Sign", "right", null) }
		until { rig.plug.joins == 2 }
		val rejoining = rig.setup.view.value?.stage
		rig.setup.cancel()
		retry.join()

		assertEquals(SetupStage.HANDING, during)
		assertEquals(SetupStage.ASK_PASSWORD, asked)
		assertEquals(SetupStage.JOINING, rejoining)
		assertEquals(1, rig.plug.released)
		assertNull(rig.setup.view.value)
		assertTrue(rig.gateway.added.isEmpty())
	}

	@Test
	fun `a picker left waiting is asked again by New device, released by cancel, and New device returns to a run past it`() = runBlocking {
		val rig = PlugRig()
		rig.plug.pickerWaits = true

		val first = launch { rig.setup.open("sakura", plugAsk) }
		until { rig.plug.joins == 1 }
		rig.setup.open("sakura", plugAsk)
		until { rig.plug.joins == 2 }
		val asking = rig.setup.view.value?.stage
		val releasedByAsk = rig.plug.released

		rig.setup.cancel()
		first.join()
		val releasedByCancel = rig.plug.released
		val cancelled = rig.setup.view.value

		rig.plug.pickerWaits = false
		rig.setup.open("sakura", plugAsk)
		rig.setup.open("sakura", plugAsk)

		assertEquals(SetupStage.JOINING, asking)
		assertEquals(1, releasedByAsk)
		assertEquals(2, releasedByCancel)
		assertNull(cancelled)
		assertEquals(SetupStage.READY, rig.setup.view.value?.stage)
		assertEquals(3, rig.plug.joins)
	}

	@Test
	fun `the Gateway's own network is your WiFi, over the one the last setup used`() = runBlocking {
		val rig = PlugRig(memory = SetupMemory(ssid = "Far"))
		rig.gateway.network = "Home"

		rig.setup.start("sakura", plugAsk)
		val ready = rig.setup.view.value!!

		assertEquals("Home", ready.yours)
		assertEquals("Home", ready.home?.ssid)
	}

	@Test
	fun `a first setup offers no WiFi until the owner picks one`() = runBlocking {
		val rig = PlugRig(memory = SetupMemory())

		rig.setup.start("sakura", plugAsk)
		val ready = rig.setup.view.value!!
		rig.setup.hand("Sign", "right", null)
		val unpicked = rig.setup.view.value!!
		rig.setup.pickHome(ready.homes.first { it.ssid == "Home" })
		rig.setup.hand("Sign", "right", null)

		assertNull(ready.home)
		assertEquals(SetupStage.READY, unpicked.stage)
		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals("Home", rig.platform.stored.ssid)
	}

	@Test
	fun `the phone's own zone is read in the camera's words, offset and all`() {
		val losAngeles = java.util.TimeZone.getTimeZone("America/Los_Angeles")
		assertEquals(TapoZone("America/Los_Angeles", "UTC-08:00"), phoneZone(losAngeles, at = 1_735_689_600_000L))
		assertEquals(TapoZone("America/Los_Angeles", "UTC-07:00"), phoneZone(losAngeles, at = 1_751_328_000_000L))
		assertEquals("UTC+05:30", phoneZone(java.util.TimeZone.getTimeZone("Asia/Kolkata"), at = 1_735_689_600_000L).offset)
	}

	@Test
	fun `a fresh camera is read through its login, handed a credential held before its password changes, and added with it`() = runBlocking {
		val rig = CameraRig()

		rig.setup.start("g1", cameraAsk)
		val ready = rig.setup.view.value!!
		rig.setup.hand("Doorway", "wifi-password", null)

		val credential = rig.gateway.added.single().credential
		assertEquals(SetupStage.READY, ready.stage)
		assertEquals(SetupDevice(CAM, "C216(US) 1.0", "Tapo_Camera"), ready.device)
		assertEquals(listOf("Sandbox Home", "Neighbor"), ready.homes.map { it.ssid })
		assertEquals("Sandbox Home", ready.home?.ssid)
		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(listOf(credential?.admin), rig.heldAtChange)
		assertTrue(rig.camera.holds(credential!!.admin))
		assertEquals(TAPO_MEDIA_USERNAME, credential.media?.username)
		assertEquals("America/Los_Angeles", rig.camera.zoneId)
		assertEquals("UTC-08:00", rig.camera.zoneOffset)
		assertTrue(rig.platform.pending().isEmpty())
	}

	@Test
	fun `an adopt that wins the race to add leaves the run waiting, then done with the one credential`() = runBlocking {
		val rig = CameraRig()
		rig.gateway.interject = {
			rig.gateway.interject = null
			rig.setup.adopt("g1", rig.camera.joined()!!, "Doorway")
			SetupAdded.BUSY
		}

		rig.setUp()

		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(rig.heldAtChange.single(), rig.gateway.added.single().credential?.admin)
		assertTrue(rig.setup.held.value.isEmpty())
	}

	@Test
	fun `a camera that joins without answering is waited for and added`() = runBlocking {
		val rig = CameraRig()
		rig.camera.connectSilent = true

		rig.setUp()

		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(1, rig.gateway.added.size)
	}

	@Test
	fun `a network the camera no longer sees, a refused login, a stuck camera, or a phone that cannot keep the mint stops the hand with nothing changed`() = runBlocking {
		val unlisted = CameraRig()
		unlisted.setup.start("g1", cameraAsk)
		unlisted.setup.pickHome(HomeNetwork("Gone", 4))
		unlisted.setup.hand("Doorway", "wifi-password", null)

		val unread = CameraRig()
		unread.setup.start("g1", cameraAsk)
		unread.camera.loginRefuses = true
		unread.setup.hand("Doorway", "wifi-password", null)

		val stuck = CameraRig()
		stuck.camera.stuck = true
		stuck.setUp()

		val unheld = CameraRig()
		unheld.platform.holdFails = true
		unheld.setUp()

		val rigs = listOf(unlisted, unread, stuck, unheld)
		val stopped = rigs.map { rig -> rig.setup.view.value!!.let { it.stage to it.said } }
		assertEquals(
			listOf(SetupSaid.NOT_LISTED, SetupSaid.NOT_READ, SetupSaid.STUCK, SetupSaid.NOT_HELD).map { SetupStage.FAILED to it },
			stopped,
		)
		assertEquals(listOf(0, 0, 0, 0), rigs.map { it.camera.adminChanges })
		assertTrue(stuck.platform.pending().isEmpty())
		assertTrue(rigs.all { it.gateway.added.isEmpty() && !setupWatches(it.setup.view.value!!) })
	}

	@Test
	fun `the pending store keeps one list, never writes over one it cannot read, and throws when a hold did not land`() {
		class Cells(var saved: String?, var legacy: SetupCredential? = null, val writes: Boolean = true) : PendingCells {
			var written = 0

			override fun list() = saved

			override fun legacy() = legacy

			override fun write(list: String, clearLegacy: Boolean): Boolean {
				if (!writes) return false
				written += 1
				saved = list
				if (clearLegacy) legacy = null
				return true
			}
		}
		val camera = PendingSetup(CAM, "g1", SetupCredential("first"))

		val unreadable = Cells("not json")
		val unread = PendingStore(unreadable)
		val unreadHold = runIsolated { unread.hold(camera) }.isFailure
		unread.drop(CAM)

		val refusing = PendingStore(Cells(null, writes = false))
		val refusedHold = runIsolated { refusing.hold(camera) }.isFailure

		val legacy = SetupCredential("legacy-admin")
		val store = PendingStore(Cells(null, legacy = legacy))
		val before = store.pending()
		store.hold(PendingSetup(CAM_B, "g1", legacy))
		store.hold(camera)
		store.drop(CAM_B)

		assertTrue(unreadHold)
		assertEquals("not json" to 0, unreadable.saved to unreadable.written)
		assertTrue(unread.pending().isEmpty())
		assertTrue(refusedHold)
		assertTrue(refusing.pending().isEmpty())
		assertEquals(listOf(PendingSetup("", "", legacy)), before)
		assertEquals(listOf(camera), store.pending())
	}

	@Test
	fun `a refused add keeps the camera's credential, and watching again adds the same one`() = runBlocking {
		val rig = CameraRig()
		rig.gateway.refuseAdd = true

		rig.setUp()
		val refused = rig.setup.view.value!!
		val kept = rig.platform.pending().heldFor("g1", CAM)
		rig.gateway.refuseAdd = false
		rig.setup.watchAgain()

		assertEquals(SetupStage.FAILED to SetupSaid.NOT_ADDED, refused.stage to refused.said)
		assertNotNull(kept)
		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(kept, rig.gateway.added.single().credential)
		assertTrue(rig.platform.pending().isEmpty())
	}

	@Test
	fun `a camera whose WiFi alone was reset answers the vault's credential and is handed it unchanged`() = runBlocking {
		val stored = SetupCredential("stored-admin", SetupAccount(TAPO_MEDIA_USERNAME, "stored-media"))
		val rig = CameraRig(paired = true, admin = "stored-admin", vault = listOf(SetupCredential("other-admin"), stored))

		rig.setUp()

		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(0, rig.camera.adminChanges)
		assertEquals(stored.admin, rig.gateway.added.single().credential?.admin)
	}

	@Test
	fun `vault credentials are read from camera entries alone`() {
		val values = mapOf(
			"cam" to """{"admin":"a1","media":{"username":"u","password":"p"}}""",
			"broken" to "not json",
			"wifi" to """{"admin":"never"}""",
		)
		val titles = mapOf("cam" to "${CAMERA_ENTRY_TITLE}aa:bb", "broken" to "${CAMERA_ENTRY_TITLE}cc:dd", "wifi" to "Home WiFi")
		val revealed = mutableListOf<String>()

		val read = vaultCameraCredentials(titles) { id -> values[id].also { revealed += id } }

		assertEquals(listOf(SetupCredential("a1", SetupAccount("u", "p"))), read)
		assertEquals(setOf("cam", "broken"), revealed.toSet())
	}

	@Test
	fun `a paired camera set up again hands the Gateway its new credential`() = runBlocking {
		val rig = CameraRig(paired = true)

		rig.setUp()

		val added = rig.gateway.added.single()
		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(CAM, added.mac)
		assertEquals(rig.heldAtChange.single(), added.credential?.admin)
		assertTrue(rig.platform.pending().isEmpty())
	}

	@Test
	fun `a refused WiFi offers no waiting and keeps the credential the camera now holds, which Start over reuses without changing it again`() = runBlocking {
		val rig = CameraRig()
		rig.camera.connectRefuses = true

		rig.setUp(wifi = "wrong")
		val refused = rig.setup.view.value!!
		val kept = rig.platform.pending().heldFor("g1", CAM)
		rig.setup.watchAgain()
		val unwatched = rig.setup.view.value
		rig.camera.connectRefuses = false
		rig.setUp()

		assertEquals(SetupStage.FAILED to SetupSaid.WIFI_REFUSED, refused.stage to refused.said)
		assertEquals(false, setupWatches(refused))
		assertEquals(refused, unwatched)
		assertEquals("error -40101", refused.detail)
		assertNotNull(kept)
		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(1, rig.camera.adminChanges)
		assertEquals(kept, rig.gateway.added.single().credential)
	}

	@Test
	fun `a second camera mints its own credential, never the first one's`() = runBlocking {
		val rig = CameraRig(mac = CAM_B)
		val first = PendingSetup(CAM, "g1", SetupCredential("first-admin", SetupAccount(TAPO_MEDIA_USERNAME, "first-media")))
		rig.platform.hold(first)

		rig.setUp()

		val added = rig.gateway.added.single()
		assertEquals(CAM_B, added.mac)
		assertNotEquals(first.credential.admin, added.credential?.admin)
		assertNotEquals(first.credential.media, added.credential?.media)
		assertEquals(listOf(first), rig.platform.pending())
	}

	@Test
	fun `a camera that refuses the media account is added without one`() = runBlocking {
		val rig = CameraRig()
		rig.camera.mediaRefuses = true

		rig.setUp()

		val credential = rig.gateway.added.single().credential
		assertEquals(SetupStage.DONE, rig.setup.view.value?.stage)
		assertEquals(rig.heldAtChange.single(), credential?.admin)
		assertNull(credential?.media)
	}

	@Test
	fun `adopt adds a found device with what a hand left for it, and a plain add otherwise`() = runBlocking {
		val platform = FakePlatform()
		val gateway = FakeGateway({ null })
		val setup = setupOps(platform, gateway)
		val credential = SetupCredential("held-admin")
		platform.hold(PendingSetup(CAM, "g1", credential))
		val camera = DeviceCandidate(CAM, "192.0.2.30", "", "C216(US)", "1.0", "1.0.4", driver = "tapo")
		val plug = DeviceCandidate(PLUG, "192.0.2.10", "", "HS103(US)", "3.0", "1.0.3")
		val held = setup.held.value
		val holds = listOf(held.heldFor("g1", CAM), held.heldFor("g1", PLUG), held.heldFor("other", CAM)).map { it != null }

		val adopted = setup.adopt("g1", camera, "Doorway") to setup.adopt("g1", plug, "Lamp")

		assertEquals(listOf(true, false, false), holds)
		assertEquals(true to true, adopted)
		assertEquals(listOf(Added(CAM, "Doorway", credential), Added(PLUG, "Lamp", null)), gateway.added)
		assertTrue(setup.held.value.isEmpty())
	}

	@Test
	fun `answers parse, an err_code refuses, and the vault value wins over asking`() = runBlocking {
		assertNull(plugFactsOf("""{"system":{"get_sysinfo":{"err_code":-1}}}"""))
		assertNull(plugFactsOf("not json"))
		assertEquals(emptyList<HomeNetwork>(), homeNetworksOf("""{"netif":{"get_scaninfo":{"err_code":-2}}}"""))
		assertEquals("vault", setupPassword("wifi-key") { "vault" })
		assertNull(setupPassword("wifi-key") { null })
		assertNull(setupPassword(null) { "unused" })
		val homes = listOf(HomeNetwork("Home", 3), HomeNetwork("Far", 3))
		assertNull(phoneSignals(homes, emptyList()))
		assertNull(phoneSignals(homes, listOf(HeardNetwork("Elsewhere", 2412, -40, ageMs = 0))))
		assertEquals(
			listOf(null, null),
			homeRows(SetupRun("sakura", plugAsk, SetupStage.READY, homes = homes, home = homes[0])).map { it.bars },
		)
		assertNull(preferredHome(homes, "Gone"))
		assertNull(preferredHome(homes, null))
		assertEquals("Gateway", yourWifi("Gateway", SetupMemory(ssid = "Last")))
		assertEquals("Last", yourWifi(null, SetupMemory(ssid = "Last")))
		assertEquals("", setupName(SetupDevice(PLUG, "HS103(US)", "TP-LINK_Smart Plug_2B0B"), null, plugAsk.networkPrefix))
		assertEquals("Lamp", setupName(SetupDevice(PLUG, "HS103(US)", "Lamp"), null, plugAsk.networkPrefix))
	}

	@Test
	fun `the list stays open until a pick, and Set up waits for a name, a network and a password or vault entry`() = runBlocking {
		val rig = PlugRig(memory = SetupMemory(ssid = "Gone"))

		rig.setup.start("sakura", plugAsk)
		val unpicked = rig.setup.view.value!!
		rig.setup.pickHome(unpicked.homes.first { it.ssid == "Far" })
		val picked = rig.setup.view.value!!

		assertEquals(true to WifiLine.Unseen("Gone"), wifiListOpen(unpicked, changing = false) to wifiLine(unpicked, open = true))
		assertEquals(false to WifiLine.Picked("Far", null), wifiListOpen(picked, changing = false) to wifiLine(picked, open = false))
		assertEquals(WifiLine.Blank, wifiLine(picked, open = wifiListOpen(picked, changing = true)))
		assertEquals(false, setupReady(unpicked, "Sign", PasswordSource.TYPED, "pw", null))
		assertEquals(false, setupReady(picked, " ", PasswordSource.TYPED, "pw", null))
		assertEquals(false, setupReady(picked, "Sign", PasswordSource.TYPED, "", "wifi-key"))
		assertEquals(false, setupReady(picked, "Sign", PasswordSource.VAULT, "pw", null))
		assertEquals(true, setupReady(picked, "Sign", PasswordSource.TYPED, "pw", null))
		assertEquals(true, setupReady(picked, "Sign", PasswordSource.VAULT, "", "wifi-key"))
		assertEquals(PasswordSource.VAULT, defaultSource(SetupMemory(wifiEntry = "wifi-key")))
		assertEquals(PasswordSource.TYPED, defaultSource(SetupMemory()))
	}
}
