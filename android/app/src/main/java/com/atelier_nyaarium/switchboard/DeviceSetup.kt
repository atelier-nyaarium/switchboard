package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.DeviceCameraCredential
import com.atelier_nyaarium.switchboard.proto.IntegrationSetup
import com.atelier_nyaarium.switchboard.proto.IntegrationSetupProtocol
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A network the device sees. */
internal data class HomeNetwork(val ssid: String, val keyType: Int)

internal data class HeardNetwork(val ssid: String, val frequencyMhz: Int, val rssi: Int, val ageMs: Long)

private const val FRESH_SCAN_MS = 120_000L

/** Fresh 2.4 GHz signal per listed network; null when none heard. */
internal fun phoneSignals(homes: List<HomeNetwork>, heard: List<HeardNetwork>?): Map<String, Int>? {
	val listed = homes.mapTo(HashSet()) { it.ssid }
	return heard.orEmpty()
		.filter { it.ssid in listed && it.frequencyMhz in 2400..2500 && it.ageMs <= FRESH_SCAN_MS }
		.groupBy { it.ssid }
		.mapValues { (_, same) -> same.maxOf { it.rssi } }
		.takeIf { it.isNotEmpty() }
}

/** Strongest first, else the device's order. */
internal fun strongestFirst(homes: List<HomeNetwork>, signals: Map<String, Int>?): List<HomeNetwork> =
	if (signals == null) homes else homes.sortedByDescending { signals[it.ssid] ?: Int.MIN_VALUE }

/** Bars null draws a radio. */
internal data class HomeRow(val home: HomeNetwork, val picked: Boolean, val bars: Int?)

internal fun homeRows(run: SetupRun): List<HomeRow> = run.homes.map { home ->
	HomeRow(home, picked = run.home == home, bars = barsOf(run, home))
}

private fun barsOf(run: SetupRun, home: HomeNetwork): Int? = run.signals?.let { signalBars(it[home.ssid]) ?: 0 }

internal sealed interface WifiLine {
	data class Picked(val ssid: String, val bars: Int?) : WifiLine

	/** Your WiFi, out of the device's reach. */
	data class Unseen(val ssid: String) : WifiLine

	data object Blank : WifiLine
}

/** An open list shows the pick itself. */
internal fun wifiLine(run: SetupRun, open: Boolean): WifiLine {
	val home = run.home
	val yours = run.yours
	return when {
		home != null -> if (open) WifiLine.Blank else WifiLine.Picked(home.ssid, barsOf(run, home))
		yours != null -> WifiLine.Unseen(yours)
		else -> WifiLine.Blank
	}
}

/** Open until a network is picked. */
internal fun wifiListOpen(run: SetupRun, changing: Boolean): Boolean = changing || run.home == null

internal enum class PasswordSource { TYPED, VAULT }

internal fun defaultSource(memory: SetupMemory): PasswordSource =
	if (memory.wifiEntry != null) PasswordSource.VAULT else PasswordSource.TYPED

/** Set up waits for every value. */
internal fun setupReady(run: SetupRun, name: String, source: PasswordSource, typed: String, entry: String?): Boolean =
	run.home != null && nameReady(name) && when (source) {
		PasswordSource.TYPED -> typed.isNotEmpty()
		PasswordSource.VAULT -> entry != null
	}

/** Out of three; null when unknown. */
internal fun signalBars(rssi: Int?): Int? = when {
	rssi == null -> null
	rssi >= -60 -> 3
	rssi >= -72 -> 2
	else -> 1
}

/** Who answered on a setup network. */
internal data class SetupDevice(val mac: String, val model: String, val alias: String)

/** What the phone keeps between setups; no secret. */
internal data class SetupMemory(val ssid: String? = null, val wifiEntry: String? = null)

internal enum class SetupStage { JOINING, READY, HANDING, WAITING, ASK_PASSWORD, DONE, FAILED }

internal enum class SetupOpen { RESUME, ASK_AGAIN, START }

/** New device returns to its run past the join, asks again for one joining, else starts. */
internal fun setupOpen(standing: SetupRun?, gatewayId: String, ask: SetupAsk): SetupOpen {
	val same = standing?.takeIf { it.gatewayId == gatewayId && it.ask == ask } ?: return SetupOpen.START
	return when (same.stage) {
		SetupStage.JOINING -> SetupOpen.ASK_AGAIN
		SetupStage.READY, SetupStage.HANDING, SetupStage.WAITING, SetupStage.ASK_PASSWORD -> SetupOpen.RESUME
		SetupStage.DONE, SetupStage.FAILED -> SetupOpen.START
	}
}

/** A hand in flight is never cut, by a start or a cancel. */
internal fun setupKeeps(stage: SetupStage): Boolean = when (stage) {
	SetupStage.HANDING -> true
	SetupStage.JOINING, SetupStage.READY, SetupStage.WAITING, SetupStage.ASK_PASSWORD, SetupStage.DONE, SetupStage.FAILED -> false
}

/** Cancel is offered. */
internal fun setupCancels(stage: SetupStage): Boolean = when (stage) {
	SetupStage.JOINING, SetupStage.READY, SetupStage.WAITING, SetupStage.ASK_PASSWORD, SetupStage.FAILED -> true
	SetupStage.HANDING, SetupStage.DONE -> false
}

/** Set up and Try again. */
internal fun setupHands(stage: SetupStage): Boolean = when (stage) {
	SetupStage.READY, SetupStage.ASK_PASSWORD -> true
	SetupStage.JOINING, SetupStage.HANDING, SetupStage.WAITING, SetupStage.DONE, SetupStage.FAILED -> false
}

internal data class SetupAsk(val protocol: IntegrationSetupProtocol, val networkPrefix: String)

internal fun setupAsk(setup: IntegrationSetup): SetupAsk = SetupAsk(setup.protocol, setup.networkPrefix)

internal enum class SetupSaid {
	NOT_JOINED,
	NOT_READ,
	OTHER_DEVICE,
	NOT_LISTED,
	NOT_HELD,
	NOT_HANDED,
	STUCK,
	WIFI_REFUSED,
	NOT_SEEN,
	NOT_ADDED,
}

internal data class SetupRun(
	val gatewayId: String,
	val ask: SetupAsk,
	val stage: SetupStage,
	val device: SetupDevice? = null,
	val homes: List<HomeNetwork> = emptyList(),
	val home: HomeNetwork? = null,
	val name: String? = null,
	val said: SetupSaid? = null,
	/** The device's own word for a refusal. */
	val detail: String? = null,
	/** The device id once it is on the network. */
	val deviceId: String? = null,
	/** Your WiFi, when known. */
	val yours: String? = null,
	val signals: Map<String, Int>? = null,
)

internal fun setupNoun(protocol: IntegrationSetupProtocol): String = when (protocol) {
	IntegrationSetupProtocol.KASA -> "plug"
	IntegrationSetupProtocol.TAPO_CAMERA -> "camera"
}

internal fun setupSaidLine(said: SetupSaid, detail: String?, noun: String): String = when (said) {
	SetupSaid.NOT_JOINED -> "Could not connect to the $noun's setup network"
	SetupSaid.NOT_READ -> "The $noun did not answer on its setup network"
	SetupSaid.OTHER_DEVICE -> "That was a different $noun; pick the same one again"
	SetupSaid.NOT_LISTED -> "The $noun no longer sees that network; nothing was changed"
	SetupSaid.NOT_HELD -> "The phone could not save the $noun's new password; try again"
	SetupSaid.NOT_HANDED -> "The $noun did not take the setup; hold its reset and try again"
	SetupSaid.STUCK -> "The $noun is stuck on an earlier try; unplug it for ten seconds, then start over"
	SetupSaid.WIFI_REFUSED -> "The $noun refused the WiFi; the password was probably wrong" + detail?.let { " ($it)" }.orEmpty()
	SetupSaid.NOT_SEEN -> "The $noun has not shown up on your network yet. If its light blinks again, it could not join: check the WiFi password."
	SetupSaid.NOT_ADDED -> "The $noun joined your network, but the Gateway did not add it"
}

/** Keep waiting: a handed device may still arrive. */
internal fun setupWatches(run: SetupRun): Boolean = run.device != null && when (run.stage) {
	SetupStage.FAILED, SetupStage.ASK_PASSWORD -> when (run.said) {
		SetupSaid.NOT_SEEN, SetupSaid.NOT_ADDED -> true
		null,
		SetupSaid.NOT_JOINED,
		SetupSaid.NOT_READ,
		SetupSaid.OTHER_DEVICE,
		SetupSaid.NOT_LISTED,
		SetupSaid.NOT_HELD,
		SetupSaid.NOT_HANDED,
		SetupSaid.STUCK,
		SetupSaid.WIFI_REFUSED,
		-> false
	}
	SetupStage.JOINING, SetupStage.READY, SetupStage.HANDING, SetupStage.WAITING, SetupStage.DONE -> false
}

/** Open is for the page's own Gateway. */
internal fun setupDeviceOn(run: SetupRun, gatewayId: String): String? = run.deviceId?.takeIf { run.gatewayId == gatewayId }

/** The Gateway's own network, else the one the last setup used. */
internal fun yourWifi(gateway: String?, memory: SetupMemory): String? = gateway ?: memory.ssid

/** Your WiFi when the device sees it; with none known, the owner picks. */
internal fun preferredHome(homes: List<HomeNetwork>, yours: String?): HomeNetwork? = homes.find { it.ssid == yours }

internal fun canonicalMac(value: String): String = value.trim().lowercase().replace('-', ':')

/** The vault's value, or null to ask the owner. */
internal suspend fun setupPassword(entry: String?, reveal: suspend (String) -> String?): String? =
	entry?.let { reveal(it) }?.takeIf { it.isNotEmpty() }

/** The paired name, else the device's own unless it is its setup network's, else blank for the owner. */
internal fun setupName(device: SetupDevice, paired: String?, networkPrefix: String): String =
	paired ?: device.alias.takeUnless { it.isBlank() || it.startsWith(networkPrefix) }.orEmpty()

@Serializable
internal data class SetupAccount(val username: String, val password: String)

/** What a hand minted on the device; the Gateway must be given it. */
@Serializable
internal data class SetupCredential(val admin: String, val media: SetupAccount? = null)

/** The title the Gateway seals a camera's credential under. */
internal const val CAMERA_ENTRY_TITLE = "Tapo camera "

/** Credentials stored cameras hold; a camera whose WiFi alone was reset still answers one. */
internal fun vaultCameraCredentials(titles: Map<String, String?>, reveal: (String) -> String?): List<SetupCredential> =
	titles.filterValues { it?.startsWith(CAMERA_ENTRY_TITLE) == true }.keys.mapNotNull { id ->
		val value = reveal(id) ?: return@mapNotNull null
		runIsolated { wireJson.decodeFromString(DeviceCameraCredential.serializer(), value) }.getOrNull()
			?.let { SetupCredential(it.admin, it.media?.let { media -> SetupAccount(media.username, media.password) }) }
	}

/** A device a hand reached that its Gateway does not hold yet. */
@Serializable
internal data class PendingSetup(val mac: String, val gatewayId: String, val credential: SetupCredential)

internal fun List<PendingSetup>.heldFor(gatewayId: String, mac: String): SetupCredential? =
	find { it.mac == mac && it.gatewayId == gatewayId }?.credential

/** Where the pending list is kept. */
internal interface PendingCells {
	fun list(): String?

	/** An unkeyed mint an earlier build kept. */
	fun legacy(): SetupCredential?

	/** True once on disk; `clearLegacy` drops the unkeyed mint in the same write. */
	fun write(list: String, clearLegacy: Boolean): Boolean
}

private val PENDING = ListSerializer(PendingSetup.serializer())

private val pendingJson = Json { ignoreUnknownKeys = true }

/** One monitor per read-modify-write; a list it cannot read is never written over. */
internal class PendingStore(private val cells: PendingCells) {
	private val lock = Any()

	fun pending(): List<PendingSetup> = synchronized(lock) { listed().orEmpty() + listOfNotNull(legacyOf()) }

	/** Throws unless on disk. */
	fun hold(pending: PendingSetup) {
		synchronized(lock) {
			val listed = checkNotNull(listed()) { "pending setups unreadable" }
			val kept = listed.filterNot { it.mac == pending.mac } + pending
			val clearLegacy = cells.legacy()?.admin == pending.credential.admin
			check(cells.write(pendingJson.encodeToString(PENDING, kept), clearLegacy)) { "pending setup not written" }
		}
	}

	fun drop(mac: String) {
		synchronized(lock) {
			val listed = listed() ?: return
			if (listed.none { it.mac == mac }) return
			cells.write(pendingJson.encodeToString(PENDING, listed.filterNot { it.mac == mac }), clearLegacy = false)
		}
	}

	private fun legacyOf(): PendingSetup? = cells.legacy()?.let { PendingSetup(mac = "", gatewayId = "", credential = it) }

	/** Null when unreadable. */
	private fun listed(): List<PendingSetup>? {
		val raw = cells.list() ?: return emptyList()
		return runIsolated { pendingJson.decodeFromString(PENDING, raw) }.getOrNull()
	}
}

internal data class SetupHand(val home: HomeNetwork, val name: String, val password: String)

internal sealed interface Handed {
	data object Took : Handed

	data object NotRead : Handed

	/** The device no longer sees the picked network; nothing changed. */
	data object Unlisted : Handed

	/** The device's own word for it. */
	data class Refused(val detail: String) : Handed

	data object Failed : Handed

	/** An earlier join still holds the device; nothing changed. */
	data object Stuck : Handed
}

/** One device on its own setup network, held until closed. */
internal interface SetupSession : AutoCloseable {
	/** Null when it does not answer. */
	suspend fun identify(): SetupDevice?

	suspend fun homes(): List<HomeNetwork>

	/** `hold` takes what the Gateway must be given, before the device changes; its throw stops the hand. */
	suspend fun hand(hand: SetupHand, hold: (SetupCredential) -> Unit): Handed

	override fun close()
}

internal fun interface SetupDriver {
	/** Through the system picker; null when the owner declined or none came up. */
	suspend fun join(networkPrefix: String): SetupSession?
}

/** The phone's own half: its radio view and what it keeps. */
internal interface SetupPlatform {
	fun memory(): SetupMemory

	fun remember(memory: SetupMemory)

	/** Null without location. */
	fun heard(): List<HeardNetwork>?

	fun pending(): List<PendingSetup>

	/** On disk before it returns; throws otherwise. */
	fun hold(pending: PendingSetup)

	fun drop(mac: String)
}
