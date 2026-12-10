package com.atelier_nyaarium.switchboard

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.PatternMatcher
import android.os.SystemClock
import java.io.DataInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** The phone's WiFi, through Android's network picker, and what setup keeps on it. */
internal class AndroidPlugSetupPlatform(private val context: Context) : SetupPlatform {
	private val connectivity get() = context.getSystemService(ConnectivityManager::class.java)
	private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
	private val wifi get() = context.getSystemService(WifiManager::class.java)

	suspend fun joinPlug(networkPrefix: String): PlugLink? {
		refreshScan()
		return joinNetwork(networkPrefix)?.let { (callback, network) -> AndroidPlugLink(connectivity, callback, network) }
	}

	/** The same picker, answering the HTTPS link a camera speaks. */
	suspend fun joinCamera(networkPrefix: String): TapoLink? {
		refreshScan()
		return joinNetwork(networkPrefix)?.let { (callback, network) -> AndroidTapoLink(connectivity, callback, network) }
	}

	/** A cancelled wait releases the request. */
	private suspend fun joinNetwork(networkPrefix: String): Pair<ConnectivityManager.NetworkCallback, Network>? {
		val asked = SystemClock.elapsedRealtime()
		val waited = { SystemClock.elapsedRealtime() - asked }
		return suspendCancellableCoroutine { waiting ->
			val specifier = WifiNetworkSpecifier.Builder()
				.setSsidPattern(PatternMatcher(networkPrefix, PatternMatcher.PATTERN_PREFIX))
				.build()
			val request = NetworkRequest.Builder()
				.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
				.removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
				.setNetworkSpecifier(specifier)
				.build()
			val callback = object : ConnectivityManager.NetworkCallback() {
				override fun onAvailable(network: Network) {
					DebugLog.log(LOG, "join available after ${waited()}ms")
					// A wait that ended meanwhile releases it.
					if (waiting.isActive) waiting.resume(this to network) { _, _, _ -> release(this) }
				}

				override fun onUnavailable() {
					DebugLog.log(LOG, "join unavailable after ${waited()}ms")
					if (waiting.isActive) waiting.resume(null)
				}
			}
			DebugLog.log(LOG, "join asked for $networkPrefix")
			val refused = runIsolated { connectivity.requestNetwork(request, callback, JOIN_TIMEOUT_MS) }.exceptionOrNull()
			if (refused != null) {
				DebugLog.log(LOG, "join refused: ${refused.javaClass.simpleName}")
				waiting.resume(null)
				return@suspendCancellableCoroutine
			}
			waiting.invokeOnCancellation {
				DebugLog.log(LOG, "join released after ${waited()}ms")
				release(callback)
			}
		}
	}

	private fun release(callback: ConnectivityManager.NetworkCallback) {
		runIsolated { connectivity.unregisterNetworkCallback(callback) }
	}

	override fun memory(): SetupMemory =
		SetupMemory(ssid = prefs.getString(KEY_SSID, null), wifiEntry = prefs.getString(KEY_ENTRY, null))

	override fun remember(memory: SetupMemory) {
		prefs.edit().putString(KEY_SSID, memory.ssid).putString(KEY_ENTRY, memory.wifiEntry).apply()
	}

	override fun heard(): List<HeardNetwork>? {
		if (phoneLocation(context) != PhoneLocation.ON) return null
		val now = SystemClock.elapsedRealtime()
		return runIsolated {
			wifi.scanResults.mapNotNull { result ->
				val ssid = result.wifiSsid?.bytes?.decodeToString() ?: return@mapNotNull null
				HeardNetwork(ssid, result.frequency, result.level, ageMs = now - result.timestamp / 1_000)
			}
		}.getOrNull()
	}

	private val store = PendingStore(object : PendingCells {
		override fun list(): String? = prefs.getString(KEY_PENDING, null)

		override fun legacy(): SetupCredential? = legacyMint()

		override fun write(list: String, clearLegacy: Boolean): Boolean {
			val edit = prefs.edit().putString(KEY_PENDING, list)
			if (clearLegacy) edit.remove(KEY_MINT_ADMIN).remove(KEY_MINT_MEDIA)
			return edit.commit()
		}
	})

	override fun pending(): List<PendingSetup> = store.pending()

	override fun hold(pending: PendingSetup) = store.hold(pending)

	override fun drop(mac: String) = store.drop(mac)

	// skew:setup-global-mint: drop, with both keys.
	/** One camera's mint, held under no MAC; its camera claims it at its next hand. */
	private fun legacyMint(): SetupCredential? {
		val admin = prefs.getString(KEY_MINT_ADMIN, null) ?: return null
		val media = prefs.getString(KEY_MINT_MEDIA, null)?.let { SetupAccount(TAPO_MEDIA_USERNAME, it) }
		return SetupCredential(admin, media)
	}

	@Suppress("DEPRECATION")
	private fun refreshScan() {
		if (phoneLocation(context) == PhoneLocation.ON) runIsolated { wifi.startScan() }
	}

	private companion object {
		const val PREFS = "plug_setup"
		const val KEY_SSID = "ssid"
		const val KEY_ENTRY = "wifi_entry"
		const val KEY_PENDING = "pending"
		const val KEY_MINT_ADMIN = "tapo_mint_admin"
		const val KEY_MINT_MEDIA = "tapo_mint_media"
		const val JOIN_TIMEOUT_MS = 120_000
		const val LOG = "DeviceSetup"
	}
}

private class AndroidPlugLink(
	private val connectivity: ConnectivityManager,
	private val callback: ConnectivityManager.NetworkCallback,
	private val network: Network,
) : PlugLink {
	private val host: InetAddress by lazy {
		connectivity.getLinkProperties(network)?.dhcpServerAddress ?: InetAddress.getByName(SETUP_HOST)
	}

	override suspend fun request(json: String): String = withContext(Dispatchers.IO) {
		network.socketFactory.createSocket().use { socket ->
			socket.soTimeout = ANSWER_TIMEOUT_MS
			socket.connect(InetSocketAddress(host, KASA_PORT), CONNECT_TIMEOUT_MS)
			socket.getOutputStream().apply {
				write(KasaCodec.frame(json))
				flush()
			}
			val input = DataInputStream(socket.getInputStream())
			val length = input.readInt()
			require(length in 0..MAX_ANSWER_BYTES) { "Kasa answer is too large" }
			val body = ByteArray(length)
			input.readFully(body)
			KasaCodec.decrypt(body)
		}
	}

	override fun close() {
		runIsolated { connectivity.unregisterNetworkCallback(callback) }
	}

	private companion object {
		const val SETUP_HOST = "192.168.0.1"
		const val KASA_PORT = 9999
		const val CONNECT_TIMEOUT_MS = 5_000
		const val ANSWER_TIMEOUT_MS = 8_000
		const val MAX_ANSWER_BYTES = 64 * 1024
	}
}

/** HTTPS to the camera; the login's confirm binds the password. */
private class AndroidTapoLink(
	private val connectivity: ConnectivityManager,
	private val callback: ConnectivityManager.NetworkCallback,
	private val network: Network,
) : TapoLink {
	/** The camera is the DHCP server on its own network. */
	private val host: InetAddress by lazy {
		connectivity.getLinkProperties(network)?.dhcpServerAddress ?: InetAddress.getByName(SETUP_HOST)
	}

	override suspend fun post(path: String, body: String, headers: Map<String, String>): String = withContext(Dispatchers.IO) {
		val connection = network.openConnection(URL("https", host.hostAddress, PORT, path)) as HttpsURLConnection
		try {
			connection.sslSocketFactory = trustAllFactory
			connection.hostnameVerifier = HostnameVerifier { _, _ -> true }
			connection.connectTimeout = CONNECT_TIMEOUT_MS
			connection.readTimeout = ANSWER_TIMEOUT_MS
			connection.requestMethod = "POST"
			connection.setRequestProperty("Content-Type", "application/json")
			connection.setRequestProperty("User-Agent", "Tapo CameraClient Android")
			for ((name, value) in headers) connection.setRequestProperty(name, value)
			connection.doOutput = true
			connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
			(if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream)
				?.use(::readBounded).orEmpty()
		} finally {
			connection.disconnect()
		}
	}

	override fun close() {
		runIsolated { connectivity.unregisterNetworkCallback(callback) }
	}

	private companion object {
		const val SETUP_HOST = "192.168.191.1"
		const val PORT = 443
		const val CONNECT_TIMEOUT_MS = 5_000
		const val ANSWER_TIMEOUT_MS = 8_000
	}
}

/** The camera's certificate is self-signed. */
private val trustAllFactory: SSLSocketFactory = SSLContext.getInstance("TLS").apply {
	init(null, arrayOf<TrustManager>(object : X509TrustManager {
		override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
		override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
		override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
	}), SecureRandom())
}.socketFactory

/** Bounded like the Kasa link's answer read. */
private fun readBounded(stream: java.io.InputStream): String {
	val bytes = java.io.ByteArrayOutputStream()
	val buffer = ByteArray(4 * 1024)
	while (true) {
		val read = stream.read(buffer)
		if (read < 0) break
		require(bytes.size() + read <= MAX_ANSWER_BYTES) { "Tapo answer is too large" }
		bytes.write(buffer, 0, read)
	}
	return bytes.toString("UTF-8")
}

private const val MAX_ANSWER_BYTES = 256 * 1024
