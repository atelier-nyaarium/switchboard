package com.atelier_nyaarium.switchboard

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** The factory credential an unconfigured camera answers; it never survives setup. */
internal const val TAPO_FACTORY_PASSWORD = "TPL075526460603"

internal const val TAPO_MEDIA_USERNAME = "switchboard"

/** Static key of the legacy onboarding path. */
internal const val TAPO_THIRD_ACCOUNT_KEY_B64 =
	"MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQC4D6i0oD/Ga5qb//RfSe8MrPVI" +
		"rMIGecCxkcGWGj9kxxk74qQNq8XUuXoy2PczQ30BpiRHrlkbtBEPeWLpq85tfubT" +
		"UjhBz1NPNvWrC88uaYVGvzNpgzZOqDC35961uPTuvdUa8vztcUQjEZy16WbmetRj" +
		"URFIiWJgFCmemyYVbQIDAQAB"

private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }.uppercase()

private fun bytes(hex: String): ByteArray = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

private fun md5Hex(value: String): String =
	hex(MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8)))

/** A network the camera's own radio sees; the row connectAp wants back. */
internal data class TapoApRow(val ssid: String, val bssid: String, val auth: Int, val encryption: Int, val rssi: Int)

/** The phone's own zone, in the camera's words: an Olson id and its offset. */
internal data class TapoZone(val id: String, val offset: String)

internal fun phoneZone(timeZone: java.util.TimeZone = java.util.TimeZone.getDefault(), at: Long = System.currentTimeMillis()): TapoZone {
	val minutes = timeZone.getOffset(at) / 60_000
	val sign = if (minutes < 0) "-" else "+"
	val absolute = kotlin.math.abs(minutes)
	return TapoZone(
		id = timeZone.id,
		offset = "UTC%s%02d:%02d".format(sign, absolute / 60, absolute % 60),
	)
}

internal data class TapoFacts(val mac: String, val model: String, val alias: String, val firmware: String)

internal object TapoSetupProtocol {
	private fun thirdAccountKey() = KeyFactory.getInstance("RSA").generatePublic(
		X509EncodedKeySpec(Base64.getDecoder().decode(TAPO_THIRD_ACCOUNT_KEY_B64)),
	)

	/** RSA PKCS#1 v1.5, base64: the legacy onboarding path's password form. */
	fun publicKeyEncode(value: String): String {
		val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
		cipher.init(Cipher.ENCRYPT_MODE, thirdAccountKey())
		return Base64.getEncoder().encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)))
	}

	/** The vault keeps it, not this file. */
	fun mintWords(): () -> String = {
		val alphabet = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
		val random = SecureRandom()
		String(CharArray(24) { alphabet[random.nextInt(alphabet.length)] })
	}

	fun loginOne(cnonce: String): String = buildJsonObject {
		put("method", "login")
		putJsonObject("params") {
			put("cnonce", cnonce)
			put("encrypt_type", "3")
			put("username", "admin")
		}
	}.toString()

	fun loginTwo(cnonce: String, digestPassword: String): String = buildJsonObject {
		put("method", "login")
		putJsonObject("params") {
			put("cnonce", cnonce)
			put("encrypt_type", "3")
			put("digest_passwd", digestPassword)
			put("username", "admin")
		}
	}.toString()

	private fun multipleRequest(method: String, params: JsonObject): String = buildJsonObject {
		put("method", "multipleRequest")
		putJsonObject("params") {
			put("requests", JsonArray(listOf(buildJsonObject {
				put("method", method)
				put("params", params)
			})))
		}
	}.toString()

	fun deviceInfo(): String =
		multipleRequest(
			"getDeviceInfo",
			buildJsonObject { putJsonObject("device_info") { put("name", JsonArray(listOf(JsonPrimitive("basic_info")))) } },
		)

	fun scanApList(): String = buildJsonObject {
		put("method", "scanApList")
		putJsonObject("params") { putJsonObject("onboarding") { put("scan", JsonObject(emptyMap())) } }
	}.toString()

	fun connectStatus(): String = buildJsonObject {
		put("method", "getConnectStatus")
		putJsonObject("params") { putJsonObject("onboarding") { put("get_connect_status", JsonObject(emptyMap())) } }
	}.toString()

	fun connectAp(row: TapoApRow, wifiPassword: String): String = buildJsonObject {
		put("method", "connectAp")
		putJsonObject("params") {
			putJsonObject("onboarding") {
				putJsonObject("connect") {
					put("ssid", row.ssid)
					put("bssid", row.bssid)
					put("auth", row.auth)
					put("encryption", row.encryption)
					put("rssi", row.rssi)
					put("unique_key", 1)
					put("password", publicKeyEncode(wifiPassword))
				}
			}
		}
	}.toString()

	fun changeAdminPassword(current: String, minted: String): String = multipleRequest(
		"changeAdminPassword",
		buildJsonObject {
			putJsonObject("user_management") {
				putJsonObject("change_admin_password") {
					put("encrypt_type", "3")
					put("secname", "root")
					put("passwd", TapoCrypto.sha256Hex(minted))
					put("old_passwd", TapoCrypto.sha256Hex(current))
					put("ciphertext", publicKeyEncode(minted))
					put("username", "admin")
				}
			}
		},
	)

	fun thirdAccount(minted: String): String = buildJsonObject {		put("method", "multipleRequest")
		putJsonObject("params") {
			put(
				"requests",
				JsonArray(
					listOf(
						buildJsonObject {
							put("method", "setAccountEnabled")
							putJsonObject("params") {
								putJsonObject("user_management") {
									putJsonObject("set_account_enabled") {
										put("enabled", "on")
										put("secname", "third_account")
									}
								}
							}
						},
						buildJsonObject {
							put("method", "changeThirdAccount")
							putJsonObject("params") {
								putJsonObject("user_management") {
									putJsonObject("change_third_account") {
										put("secname", "third_account")
										put("passwd", md5Hex(minted))
										put("old_passwd", "")
										put("ciphertext", publicKeyEncode(minted))
										put("username", TAPO_MEDIA_USERNAME)
									}
								}
							}
						},
					),
				),
			)
		}
	}.toString()

	fun challengeOf(answer: String): Pair<String, String>? = runIsolated {
		val data = Json.parseToJsonElement(answer).jsonObject["result"]?.jsonObject?.get("data")?.jsonObject
			?: return@runIsolated null
		val nonce = data["nonce"]?.jsonPrimitive?.content ?: return@runIsolated null
		val confirm = data["device_confirm"]?.jsonPrimitive?.content ?: return@runIsolated null
		nonce to confirm
	}.getOrNull()

	fun confirmMatches(password: String, cnonce: String, nonce: String, deviceConfirm: String): Boolean {
		val plan = TapoCrypto.loginPlan(password, cnonce, nonce)
		return plan.hashedKey + nonce + cnonce == deviceConfirm
	}

	/** The session token and its first sequence; null when phase two refused. */
	fun stokOf(answer: String): Pair<String, Int>? = runIsolated {
		val result = Json.parseToJsonElement(answer).jsonObject["result"]?.jsonObject ?: return@runIsolated null
		val stok = result["stok"]?.jsonPrimitive?.content ?: return@runIsolated null
		val seq = result["start_seq"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@runIsolated null
		stok to seq
	}.getOrNull()

	fun factsOf(answer: String): TapoFacts? = runIsolated {
		val info = Json.parseToJsonElement(answer).jsonObject["result"]?.jsonObject?.get("device_info")
			?.jsonObject?.get("basic_info")?.jsonObject ?: return@runIsolated null
		val mac = info["mac"]?.jsonPrimitive?.content ?: return@runIsolated null
		TapoFacts(
			mac = canonicalMac(mac),
			model = info["device_model"]?.jsonPrimitive?.content.orEmpty(),
			alias = info["device_alias"]?.jsonPrimitive?.content.orEmpty(),
			firmware = info["sw_version"]?.jsonPrimitive?.content.orEmpty(),
		)
	}.getOrNull()

	/** Named networks, once each. */
	fun apRowsOf(answer: String): List<TapoApRow> = runIsolated {
		val scan = Json.parseToJsonElement(answer).jsonObject["result"]?.jsonObject?.get("onboarding")?.jsonObject
			?.get("scan")?.jsonObject ?: return@runIsolated emptyList()
		val rows = scan["ap_list"]?.jsonArray ?: return@runIsolated emptyList()
		rows.mapNotNull { row ->
			val ap = row.jsonObject
			val ssid = ap["ssid"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
			TapoApRow(
				ssid = ssid,
				bssid = ap["bssid"]?.jsonPrimitive?.content.orEmpty(),
				auth = ap["auth"]?.jsonPrimitive?.intOrNull() ?: 0,
				encryption = ap["encryption"]?.jsonPrimitive?.intOrNull() ?: 0,
				rssi = ap["rssi"]?.jsonPrimitive?.intOrNull() ?: 0,
			)
		}.distinctBy { it.ssid }
	}.getOrNull() ?: emptyList()

	/** The camera's own join state; null when the answer is not one. */
	fun connectStatusOf(answer: String): Int? = runIsolated {
		Json.parseToJsonElement(answer).jsonObject["result"]?.jsonObject?.get("onboarding")?.jsonObject
			?.get("get_connect_status")?.jsonObject?.get("status")?.jsonPrimitive?.content?.toIntOrNull()
	}.getOrNull()

	/** Null when the camera took the join request. */
	fun connectRefusalOf(answer: String): String? = runIsolated {
		val root = Json.parseToJsonElement(answer).jsonObject
		val code = root["error_code"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
		if (code != 0) return@runIsolated "error $code"
		val connect = root["result"]?.jsonObject?.get("onboarding")?.jsonObject?.get("connect")?.jsonObject
			?: return@runIsolated "no answer"
		val status = connect["status"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
		if (status != 0) return@runIsolated "status $status"
		null
	}.getOrNull()

	/** The app sets the zone at onboarding; the camera's own is a factory default. */
	fun timezone(zone: TapoZone): String = multipleRequest(
		"setTimezone",
		buildJsonObject {
			putJsonObject("system") {
				putJsonObject("basic") {
					put("timing_mode", "ntp")
					put("timezone", zone.offset)
					put("zone_id", zone.id)
				}
			}
		},
	)

	/** Each row's error code that is not zero; a blank answer is one refusal. */
	fun refusedCodes(rows: List<JsonObject>): List<Int> =
		if (rows.isEmpty()) listOf(-1) else rows.mapNotNull { row ->
			(row["error_code"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0).takeIf { it != 0 }
		}

	fun newCnonce(): String {
		val random = ByteArray(8).also { SecureRandom().nextBytes(it) }
		return random.joinToString("") { "%02x".format(it.toInt() and 0xff) }.uppercase()
	}
}

private fun JsonPrimitive.intOrNull(): Int? = content.toIntOrNull()

/** One camera's setup network, held until closed; the camera is at 192.168.191.1. */
internal interface TapoLink : AutoCloseable {
	suspend fun post(path: String, body: String, headers: Map<String, String>): String
}

/** Wrapped calls ride securePassthrough. */
internal class TapoSession private constructor(
	private val post: suspend (path: String, body: String, headers: Map<String, String>) -> String,
	private val plan: TapoCrypto.LoginPlan,
	private val cnonce: String,
	val stok: String,
	private var seq: Int,
) {
	/** One wrapped call; answers its first response row as text. */
	suspend fun call(innerBody: String): String = (rows(innerBody).firstOrNull() ?: error("no responses")).toString()

	/** One wrapped call; answers every response row. */
	suspend fun rows(innerBody: String): List<JsonObject> {
		val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
		cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(bytes(plan.lsk), "AES"), IvParameterSpec(bytes(plan.ivb)))
		val payload = Base64.getEncoder().encodeToString(cipher.doFinal(innerBody.toByteArray(Charsets.UTF_8)))
		val body = buildJsonObject {
			put("method", "securePassthrough")
			putJsonObject("params") { put("request", payload) }
		}.toString()
		val headers = mapOf("tapo_tag" to TapoCrypto.tag(plan.hashedPassword, cnonce, body, seq), "seq" to seq.toString())
		seq += 1
		val answer = post("/stok=$stok/ds", body, headers)
		val response = Json.parseToJsonElement(answer).jsonObject["result"]?.jsonObject?.get("response")
			?.jsonPrimitive?.content ?: error("no securePassthrough response")
		val decipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
		decipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(bytes(plan.lsk), "AES"), IvParameterSpec(bytes(plan.ivb)))
		val plain = String(decipher.doFinal(Base64.getDecoder().decode(response)), Charsets.UTF_8)
		return Json.parseToJsonElement(plain).jsonObject["result"]?.jsonObject?.get("responses")?.jsonArray
			?.map { it.jsonObject }.orEmpty()
	}

	companion object {
		/** Only a candidate the camera's confirm proves is sent, so no wrong password is tried. */
		suspend fun login(
			post: suspend (path: String, body: String, headers: Map<String, String>) -> String,
			candidates: List<String>,
			cnonce: String,
		): Pair<TapoSession, String>? {
			val phaseOne = post("/", TapoSetupProtocol.loginOne(cnonce), emptyMap())
			val challenge = TapoSetupProtocol.challengeOf(phaseOne) ?: return null
			val (nonce, confirm) = challenge
			val password = candidates.firstOrNull { TapoSetupProtocol.confirmMatches(it, cnonce, nonce, confirm) } ?: return null
			val plan = TapoCrypto.loginPlan(password, cnonce, nonce)
			val phaseTwo = post("/", TapoSetupProtocol.loginTwo(cnonce, plan.digestPassword), emptyMap())
			val session = TapoSetupProtocol.stokOf(phaseTwo) ?: return null
			val (stok, seq) = session
			return TapoSession(post, plan, cnonce, stok, seq) to password
		}
	}
}

/** A Tapo camera on its own network; `held` is what earlier hands left. */
internal class TapoSetupDriver(
	private val link: suspend (networkPrefix: String) -> TapoLink?,
	private val held: () -> List<SetupCredential>,
	private val mintWords: () -> String = TapoSetupProtocol.mintWords(),
	private val zone: () -> TapoZone = { phoneZone() },
) : SetupDriver {
	override suspend fun join(networkPrefix: String): SetupSession? =
		link(networkPrefix)?.let { TapoSetupSession(it, held, mintWords, zone) }
}

private class TapoSetupSession(
	private val link: TapoLink,
	private val held: () -> List<SetupCredential>,
	private val mintWords: () -> String,
	private val zone: () -> TapoZone,
) : SetupSession {
	private var rows: List<TapoApRow> = emptyList()

	/** The session and the password the camera holds. */
	private suspend fun login(candidates: List<String>): Pair<TapoSession, String>? =
		TapoSession.login(link::post, candidates, TapoSetupProtocol.newCnonce())

	private fun known(): List<String> = (held().map { it.admin } + TAPO_FACTORY_PASSWORD).distinct()

	override suspend fun identify(): SetupDevice? {
		val (session, _) = login(known()) ?: return null
		val facts = TapoSetupProtocol.factsOf(session.call(TapoSetupProtocol.deviceInfo())) ?: return null
		return SetupDevice(facts.mac, facts.model, facts.alias)
	}

	override suspend fun homes(): List<HomeNetwork> {
		rows = TapoSetupProtocol.apRowsOf(link.post("/", TapoSetupProtocol.scanApList(), emptyMap()))
		return rows.map { HomeNetwork(it.ssid, it.auth) }
	}

	/** One shot: after the admin change only the mint logs in, so `hold` takes it first. */
	override suspend fun hand(hand: SetupHand, hold: (SetupCredential) -> Unit): Handed {
		val row = rows.find { it.ssid == hand.home.ssid }
			?: runCatchingCancellable { homes() }.getOrNull().let { rows.find { it.ssid == hand.home.ssid } }
			?: return Handed.Unlisted
		// A join already accepted makes the camera ignore the next.
		val status = runCatchingCancellable {
			TapoSetupProtocol.connectStatusOf(link.post("/", TapoSetupProtocol.connectStatus(), emptyMap()))
		}.getOrNull()
		if (status == 1) return Handed.Stuck
		val (first, password) = login(known()) ?: return Handed.NotRead
		// A held credential the camera answers: its change already landed.
		val landed = held().find { it.admin == password }
		val mint = landed ?: SetupCredential(mintWords(), SetupAccount(TAPO_MEDIA_USERNAME, mintWords()))
		hold(mint)
		val session = if (landed != null) {
			first
		} else {
			val answered = runCatchingCancellable {
				TapoSetupProtocol.refusedCodes(first.rows(TapoSetupProtocol.changeAdminPassword(password, mint.admin)))
			}.getOrNull()
			DebugLog.log(LOG, "camera admin change answered ${answered ?: "nothing"}")
			login(listOf(mint.admin))?.first ?: return Handed.Failed
		}
		val media = mint.media
		if (media != null) {
			val refused = runCatchingCancellable {
				TapoSetupProtocol.refusedCodes(session.rows(TapoSetupProtocol.thirdAccount(media.password)))
			}.getOrNull()
			DebugLog.log(LOG, "camera media account answered ${refused ?: "nothing"}")
			// A fresh account the camera refused is not handed on; a resumed hand's may have landed before.
			if (landed == null && (refused == null || refused.isNotEmpty())) hold(mint.copy(media = null))
		}
		// Post setup: the camera's own zone is a factory default, so it takes the phone's.
		val phone = zone()
		val zoneRefused = runCatchingCancellable {
			TapoSetupProtocol.refusedCodes(session.rows(TapoSetupProtocol.timezone(phone)))
		}.getOrNull()
		DebugLog.log(LOG, "camera timezone ${phone.id} ${phone.offset} answered ${zoneRefused ?: "nothing"}")
		val connect = runCatchingCancellable {
			link.post("/", TapoSetupProtocol.connectAp(row, hand.password), emptyMap())
		}.getOrNull()
			// The camera may leave before it answers.
			?: return Handed.Took
		val refusal = TapoSetupProtocol.connectRefusalOf(connect)
		return if (refusal == null) Handed.Took else Handed.Refused(refusal)
	}

	override fun close() = link.close()

	private companion object {
		const val LOG = "DeviceSetup"
	}
}
