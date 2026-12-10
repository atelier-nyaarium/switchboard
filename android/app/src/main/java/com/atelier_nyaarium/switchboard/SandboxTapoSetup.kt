package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.DeviceCandidate
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The emulator's camera in setup mode, answering the real V3 crypto. */
internal class SandboxTapoSetup(
	private val mac: String = CAMERA_MAC,
	private val paceMs: Long = 200L,
	private val onAdminChange: () -> Unit = {},
	admin: String = TAPO_FACTORY_PASSWORD,
) {
	private var joining = false

	/** The admin password's hash, as a change request carries it. */
	private var hashed = TapoCrypto.sha256Hex(admin)
	var joinDeclines = false

	/** The camera refuses the join request, as a wrong password makes it. */
	var connectRefuses = false

	/** The camera joins without answering. */
	var connectSilent = false

	/** Logins get no challenge. */
	var loginRefuses = false

	var mediaRefuses = false

	/** An earlier join still holds it. */
	var stuck = false

	var adminChanges = 0
		private set

	/** What the hand told the camera its zone is. */
	var zoneId: String? = null
		private set

	var zoneOffset: String? = null
		private set

	fun holds(password: String): Boolean = TapoCrypto.sha256Hex(password) == hashed

	/** On the network once a hand took. */
	fun joined(): DeviceCandidate? = if (!joining) null else DeviceCandidate(
		mac = mac,
		address = "192.0.2.30",
		alias = "Sandbox camera",
		model = "C216(US)",
		hardware = "1.0",
		firmware = "1.0.4 Build 250208",
		driver = "tapo",
	)

	suspend fun join(networkPrefix: String): TapoLink? {
		delay(paceMs * 3)
		if (joining || joinDeclines) return null
		return object : TapoLink {
			private val cnonce = TapoSetupProtocol.newCnonce()
			private var session: Pair<TapoCrypto.LoginPlan, String>? = null
			private var seq = 446

			private fun bytes(hex: String): ByteArray =
				ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

			private fun encrypt(plan: TapoCrypto.LoginPlan, value: String): String {
				val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
				cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(bytes(plan.lsk), "AES"), IvParameterSpec(bytes(plan.ivb)))
				return Base64.getEncoder().encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)))
			}

			private fun decrypt(plan: TapoCrypto.LoginPlan, value: String): String {
				val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
				cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(bytes(plan.lsk), "AES"), IvParameterSpec(bytes(plan.ivb)))
				return String(cipher.doFinal(Base64.getDecoder().decode(value)), Charsets.UTF_8)
			}

			private fun rowOf(inner: String, result: String, errorCode: Int = 0): String {
				val payload = encrypt(
					(session ?: error("no session")).first,
					"""{"result":{"responses":[{"result":$result,"error_code":$errorCode}]},"error_code":0}""",
				)
				return """{"seq":$seq,"result":{"response":"$payload"},"error_code":0}"""
			}

			override suspend fun post(path: String, body: String, headers: Map<String, String>): String {
				delay(paceMs)
				val parsed = Json.parseToJsonElement(body).jsonObject
				if (path == "/" && parsed["method"]?.jsonPrimitive?.content == "login") {
					val params = parsed["params"]?.jsonObject ?: return """{"error_code":-40209}"""
					if (loginRefuses) return """{"error_code":-40401}"""
					val sentCnonce = params["cnonce"]?.jsonPrimitive?.content.orEmpty()
					if (params["digest_passwd"] == null) {
						val plan = TapoCrypto.loginPlanOfHash(hashed, sentCnonce, NONCE)
						return """{"result":{"data":{"code":-40401,"time":9,"max_time":10,""" +
							""""encrypt_type":["3"],"nonce":"$NONCE","device_confirm":"${plan.hashedKey}$NONCE$sentCnonce"}},""" +
							""""error_code":-40413}"""
					}
					val plan = TapoCrypto.loginPlanOfHash(hashed, sentCnonce, NONCE)
					if (params["digest_passwd"]?.jsonPrimitive?.content != plan.digestPassword) {
						return """{"error_code":-40401}"""
					}
					session = plan to sentCnonce
					seq += 1
					return """{"result":{"user_group":"root","stok":"SANDBOX_STOK","start_seq":$seq},"error_code":0}"""
				}
				if (path.startsWith("/stok=")) {
					val held = session ?: return """{"error_code":-40401}"""
					if (headers["seq"] != seq.toString()) return """{"error_code":-40405}"""
					seq += 1
					val inner = decrypt(held.first, parsed["params"]?.jsonObject?.get("request")?.jsonPrimitive?.content ?: "")
					val requests = inner.substringAfter("\"requests\":[").substringBeforeLast("]")
					return when {
						inner.contains("\"method\":\"getDeviceInfo\"") -> rowOf(
							inner,
							"""{"device_info":{"basic_info":{"device_model":"C216(US) 1.0",""" +
								""""sw_version":"1.0.4 Build 250208","device_alias":"Tapo_Camera",""" +
								""""mac":"${mac.uppercase().replace(':', '-')}"}}}""",
						)
						inner.contains("\"method\":\"changeAdminPassword\"") -> {
							val change = changeOf(inner)
							val next = change?.get("passwd")?.jsonPrimitive?.content
							if (change?.get("old_passwd")?.jsonPrimitive?.content != hashed || next.isNullOrEmpty()) {
								return rowOf(inner, "{}", -40210)
							}
							adminChanges += 1
							hashed = next
							onAdminChange()
							rowOf(inner, "{}")
						}
						inner.contains("\"method\":\"setAccountEnabled\"") || inner.contains("\"method\":\"changeThirdAccount\"") ->
							if (mediaRefuses) rowOf(inner, "{}", -40210) else rowOf(inner, "{}")
						inner.contains("\"method\":\"setTimezone\"") -> {
							zoneId = Regex("\"zone_id\":\"([^\"]*)\"").find(inner)?.groupValues?.get(1)
							zoneOffset = Regex("\"timezone\":\"([^\"]*)\"").find(inner)?.groupValues?.get(1)
							rowOf(inner, "{}")
						}
						else -> rowOf(inner, "{}", -40210)
					}
				}
				return when {
					body.contains("\"scanApList\"") ->
						"""{"result":{"onboarding":{"scan":{"wpa3_supported":"false","ap_list":[""" +
							"""{"ssid":"Sandbox Home","bssid":"58-07-F8-E8-91-64","auth":4,"encryption":3,"rssi":3},""" +
							"""{"ssid":"Neighbor","bssid":"A8-70-5D-FF-6A-2B","auth":4,"encryption":3,"rssi":1}]}}},"error_code":0}"""
					body.contains("\"getConnectStatus\"") ->
						"""{"result":{"onboarding":{"get_connect_status":{"status":${if (stuck || joining) 1 else 0}}}},"error_code":0}"""
					body.contains("\"connectAp\"") -> {
						if (connectRefuses) {
							"""{"error_code":-40101}"""
						} else if (connectSilent) {
							joining = true
							error("no answer")
						} else {
							joining = true
							"""{"result":{"onboarding":{"connect":{"status":0}}},"error_code":0}"""
						}
					}
					else -> """{"error_code":-40209}"""
				}
			}

			override fun close() = Unit
		}
	}

	private fun changeOf(inner: String): JsonObject? = runIsolated {
		Json.parseToJsonElement(inner).jsonObject["params"]?.jsonObject?.get("requests")?.jsonArray?.firstOrNull()
			?.jsonObject?.get("params")?.jsonObject?.get("user_management")?.jsonObject?.get("change_admin_password")?.jsonObject
	}.getOrNull()

	companion object {
		const val CAMERA_MAC = "aa:bb:cc:dd:ee:31"
		const val NONCE = "1F9B3B8F4E4ACD1D"
	}
}
