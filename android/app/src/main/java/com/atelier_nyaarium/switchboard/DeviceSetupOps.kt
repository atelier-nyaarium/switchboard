package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.DeviceCandidate
import com.atelier_nyaarium.switchboard.proto.IntegrationSetupProtocol
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** `BUSY`: another add of it is in flight. */
internal enum class SetupAdded { STORED, REFUSED, BUSY }

internal interface SetupGateway {
	suspend fun scan(gatewayId: String)

	/** The last scan's find at this MAC; arrival is only this. */
	fun arrived(gatewayId: String, mac: String): DeviceCandidate?

	/** A credential replaces a paired device's. */
	suspend fun add(gatewayId: String, candidate: DeviceCandidate, name: String, credential: SetupCredential?): SetupAdded

	/** Null while unpaired. */
	fun pairedName(gatewayId: String, mac: String): String?

	/** The WiFi the Gateway is on, which the device must join. */
	suspend fun homeNetwork(gatewayId: String): String?
}

internal class DeviceSetupGateway(private val devices: DeviceOps) : SetupGateway {
	override suspend fun scan(gatewayId: String) = devices.scan(gatewayId)

	override fun arrived(gatewayId: String, mac: String): DeviceCandidate? =
		(devices.view(gatewayId).scan as? ScanView.Found)?.candidates?.find { it.mac == mac }

	override suspend fun add(gatewayId: String, candidate: DeviceCandidate, name: String, credential: SetupCredential?): SetupAdded =
		when (devices.add(gatewayId, candidate, name, credential)) {
			is DeviceSaved.Stored -> SetupAdded.STORED
			DeviceSaved.Busy -> SetupAdded.BUSY
			is DeviceSaved.Refused, is DeviceSaved.Unanswered -> SetupAdded.REFUSED
		}

	override fun pairedName(gatewayId: String, mac: String): String? = deviceRecord(devices.view(gatewayId), mac)?.name

	override suspend fun homeNetwork(gatewayId: String): String? = devices.homeNetwork(gatewayId)
}

internal fun setupDrivers(
	plug: suspend (networkPrefix: String) -> PlugLink?,
	camera: suspend (networkPrefix: String) -> TapoLink?,
	held: () -> List<SetupCredential>,
	zone: () -> TapoZone = { phoneZone() },
): (IntegrationSetupProtocol) -> SetupDriver {
	val kasa = KasaSetupDriver(plug)
	val tapo = TapoSetupDriver(camera, held, zone = zone)
	return { protocol ->
		when (protocol) {
			IntegrationSetupProtocol.KASA -> kasa
			IntegrationSetupProtocol.TAPO_CAMERA -> tapo
		}
	}
}

/** What a hand mints is held on the phone until the Gateway has it. */
internal class DeviceSetupOps(
	private val platform: SetupPlatform,
	private val gateway: SetupGateway,
	private val driverOf: (IntegrationSetupProtocol) -> SetupDriver,
	private val waitMs: Long = SETUP_WAIT_MS,
	private val gatewayEveryMs: Long = 8_000L,
) {
	private val state = MutableStateFlow<SetupRun?>(null)

	val view: StateFlow<SetupRun?> = state

	private val lane = SetupLane<SetupSession>()

	/** Each bump asks the picker again. */
	private val asks = MutableStateFlow(0)

	private val heldNow by lazy { MutableStateFlow(platform.pending()) }

	/** What hands left for the Gateways. */
	val held: StateFlow<List<PendingSetup>> get() = heldNow

	fun memory(): SetupMemory = platform.memory()

	suspend fun open(gatewayId: String, ask: SetupAsk) = when (setupOpen(state.value, gatewayId, ask)) {
		SetupOpen.RESUME -> Unit
		SetupOpen.ASK_AGAIN -> askAgain()
		SetupOpen.START -> start(gatewayId, ask)
	}

	/** Re-asks a join in flight; the run, its device check included, stays. */
	fun askAgain() = asks.update { it + 1 }

	/** Keeps a hand in flight. */
	suspend fun start(gatewayId: String, ask: SetupAsk) = lane.fresh(keeps = ::keeps) { began ->
		lane.land(began) { state.value = SetupRun(gatewayId, ask, SetupStage.JOINING) }
		// Asked before the phone joins a network with no route to it.
		val yours = yourWifi(gateway.homeNetwork(gatewayId), platform.memory())
		val session = join(began, ask) ?: return@fresh fail(began, SetupSaid.NOT_JOINED)
		val device = attempt { session.identify() }
		if (device == null) {
			lane.close()
			return@fresh fail(began, SetupSaid.NOT_READ)
		}
		val listed = attempt { session.homes() }.orEmpty()
		val signals = phoneSignals(listed, platform.heard())
		val homes = strongestFirst(listed, signals)
		settle(began) {
			it.copy(
				stage = SetupStage.READY,
				device = device,
				homes = homes,
				home = preferredHome(homes, yours),
				name = setupName(device, gateway.pairedName(gatewayId, device.mac), ask.networkPrefix),
				yours = yours,
				signals = signals,
			)
		}
	}

	fun pickHome(home: HomeNetwork) = state.update { it?.copy(home = home) }

	suspend fun hand(name: String, password: String, wifiEntry: String?) {
		// A tap acts on the run it saw.
		val asked = state.value ?: return
		lane.more { began ->
			val run = state.value?.takeIf { it === asked && setupHands(it.stage) } ?: return@more
			val device = run.device ?: return@more
			val home = run.home ?: return@more
			val session = lane.held() ?: again(began, run, device, name) ?: return@more
			settle(began) { it.copy(stage = SetupStage.HANDING, name = name, said = null, detail = null) }
			var unheld = false
			val handed = attempt {
				session.hand(SetupHand(home, name, password)) { credential ->
					try {
						keep(PendingSetup(device.mac, run.gatewayId, credential))
					} catch (refused: Exception) {
						unheld = true
						throw refused
					}
				}
			}
			lane.close()
			when (handed) {
				Handed.Took -> {
					platform.remember(SetupMemory(ssid = home.ssid, wifiEntry = wifiEntry ?: platform.memory().wifiEntry))
					await(began)
				}
				Handed.NotRead -> fail(began, SetupSaid.NOT_READ)
				Handed.Unlisted -> fail(began, SetupSaid.NOT_LISTED)
				is Handed.Refused -> fail(began, SetupSaid.WIFI_REFUSED, handed.detail)
				Handed.Failed -> fail(began, SetupSaid.NOT_HANDED)
				Handed.Stuck -> fail(began, SetupSaid.STUCK)
				null -> fail(began, if (unheld) SetupSaid.NOT_HELD else SetupSaid.NOT_HANDED)
			}
		}
	}

	suspend fun watchAgain() {
		val asked = state.value ?: return
		lane.more { began ->
			if (state.value?.takeIf { it === asked && setupWatches(it) } != null) await(began)
		}
	}

	/** Ends the run where it waits, its join request included. */
	fun cancel() {
		lane.end(keeps = ::keeps) { state.value = null }
	}

	/** A found device's add; what a hand left for it goes along. */
	suspend fun adopt(gatewayId: String, candidate: DeviceCandidate, name: String): Boolean {
		val credential = platform.pending().heldFor(gatewayId, candidate.mac)
		return withContext(NonCancellable) {
			val added = gateway.add(gatewayId, candidate, name, credential)
			if (added == SetupAdded.STORED && credential != null) drop(candidate.mac)
			added == SetupAdded.STORED
		}
	}

	private fun keeps(): Boolean = state.value?.let { setupKeeps(it.stage) } == true

	private fun keep(pending: PendingSetup) {
		try {
			platform.hold(pending)
		} finally {
			heldNow.value = platform.pending()
		}
	}

	private fun drop(mac: String) {
		platform.drop(mac)
		heldNow.value = platform.pending()
	}

	/** Each Ask again ends the waiting picker and asks once more. */
	private suspend fun join(began: Long, ask: SetupAsk): SetupSession? {
		val driver = driverOf(ask.protocol)
		while (true) {
			when (val joined = joinOnce(driver, ask.networkPrefix, asks.value)) {
				is Joined.Link -> return joined.session?.takeIf { lane.hold(began, it) }
				Joined.Again -> Unit
			}
		}
	}

	private sealed interface Joined {
		data class Link(val session: SetupSession?) : Joined

		data object Again : Joined
	}

	private suspend fun joinOnce(driver: SetupDriver, networkPrefix: String, asked: Int): Joined {
		var got: SetupSession? = null
		var taken = false
		try {
			val joined = coroutineScope {
				val joining = async { attempt { driver.join(networkPrefix) }.also { got = it } }
				val again = launch {
					asks.first { it != asked }
					joining.cancel()
				}
				try {
					Joined.Link(joining.await())
				} catch (ended: CancellationException) {
					ensureActive()
					Joined.Again
				} finally {
					again.cancel()
				}
			}
			taken = joined is Joined.Link
			return joined
		} finally {
			// A link nobody took.
			if (!taken) got?.close()
		}
	}

	private suspend fun again(began: Long, run: SetupRun, device: SetupDevice, name: String): SetupSession? {
		settle(began) { it.copy(stage = SetupStage.JOINING, name = name, said = null, detail = null) }
		val session = join(began, run.ask)
		if (session == null) {
			askPassword(began, SetupSaid.NOT_JOINED)
			return null
		}
		val answered = attempt { session.identify() }
		if (answered?.mac == device.mac) return session
		lane.close()
		askPassword(began, if (answered == null) SetupSaid.NOT_READ else SetupSaid.OTHER_DEVICE)
		return null
	}

	private suspend fun await(began: Long) {
		val run = state.value ?: return
		val mac = run.device?.mac ?: return
		settle(began) { it.copy(stage = SetupStage.WAITING, said = null, detail = null) }
		var waited = 0L
		while (waited < waitMs) {
			gateway.scan(run.gatewayId)
			// An add that began settles what it holds.
			val stored = withContext(NonCancellable) { added(run, mac) }
			if (stored != null) {
				return settle(began) {
					if (stored) it.copy(stage = SetupStage.DONE, deviceId = mac) else it.copy(stage = SetupStage.FAILED, said = SetupSaid.NOT_ADDED)
				}
			}
			delay(gatewayEveryMs)
			waited += gatewayEveryMs
		}
		askPassword(began, SetupSaid.NOT_SEEN)
	}

	/** Null until the scan finds it, and while another add of it is in flight. */
	private suspend fun added(run: SetupRun, mac: String): Boolean? {
		val candidate = gateway.arrived(run.gatewayId, mac) ?: return null
		val credential = platform.pending().heldFor(run.gatewayId, mac)
		if (credential == null && gateway.pairedName(run.gatewayId, mac) != null) return true
		return when (gateway.add(run.gatewayId, candidate, run.name ?: mac, credential)) {
			SetupAdded.STORED -> {
				if (credential != null) drop(mac)
				true
			}
			SetupAdded.REFUSED -> false
			SetupAdded.BUSY -> null
		}
	}

	private suspend fun <T> attempt(block: suspend () -> T?): T? = runCatchingCancellable { block() }.getOrNull()

	private fun fail(began: Long, said: SetupSaid, detail: String? = null) =
		settle(began) { it.copy(stage = SetupStage.FAILED, said = said, detail = detail) }

	private fun askPassword(began: Long, said: SetupSaid) =
		settle(began) { it.copy(stage = SetupStage.ASK_PASSWORD, said = said, detail = null) }

	private fun settle(began: Long, change: (SetupRun) -> SetupRun) = lane.land(began) {
		state.update { it?.let(change) }
		state.value?.let { DebugLog.log(LOG, "${it.ask.protocol.wire} ${it.stage}${it.said?.let { said -> " $said" }.orEmpty()}") }
	}

	companion object {
		const val SETUP_WAIT_MS = 90_000L
		private const val LOG = "DeviceSetup"
	}
}
