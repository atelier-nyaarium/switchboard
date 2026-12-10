package com.atelier_nyaarium.switchboard

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** One plug's setup network, held until closed. */
internal interface PlugLink : AutoCloseable {
	/** Throws when the plug does not answer. */
	suspend fun request(json: String): String

	override fun close()
}

internal object KasaSetupCommands {
	const val SYSINFO = """{"system":{"get_sysinfo":{}}}"""
	const val SCAN = """{"netif":{"get_scaninfo":{"refresh":1}}}"""

	fun alias(name: String): String = buildJsonObject {
		putJsonObject("system") { putJsonObject("set_dev_alias") { put("alias", name) } }
	}.toString()

	fun join(home: HomeNetwork, password: String): String = buildJsonObject {
		putJsonObject("netif") {
			putJsonObject("set_stainfo") {
				put("ssid", home.ssid)
				put("password", password)
				put("key_type", home.keyType)
			}
		}
	}.toString()
}

private fun moduleAnswer(json: String, module: String, method: String): JsonObject? {
	val answer = Json.parseToJsonElement(json).jsonObject[module]?.jsonObject?.get(method)?.jsonObject ?: return null
	return answer.takeIf { (it["err_code"]?.jsonPrimitive?.intOrNull ?: 0) == 0 }
}

/** Null when the answer is not a plug's sysinfo. */
internal fun plugFactsOf(json: String): SetupDevice? = runIsolated {
	val info = moduleAnswer(json, "system", "get_sysinfo") ?: return@runIsolated null
	val mac = info["mac"]?.jsonPrimitive?.content ?: info["mic_mac"]?.jsonPrimitive?.content ?: return@runIsolated null
	SetupDevice(
		mac = canonicalMac(mac),
		model = info["model"]?.jsonPrimitive?.content.orEmpty(),
		alias = info["alias"]?.jsonPrimitive?.content.orEmpty(),
	)
}.getOrNull()

/** Named networks, once each. */
internal fun homeNetworksOf(json: String): List<HomeNetwork> = runIsolated {
	val list = moduleAnswer(json, "netif", "get_scaninfo")?.get("ap_list")?.jsonArray ?: return@runIsolated emptyList()
	list.mapNotNull { element ->
		val ap = element.jsonObject
		val ssid = ap["ssid"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
		HomeNetwork(ssid, ap["key_type"]?.jsonPrimitive?.int ?: 0)
	}.distinctBy { it.ssid }
}.getOrNull() ?: emptyList()

internal class KasaSetupDriver(private val link: suspend (networkPrefix: String) -> PlugLink?) : SetupDriver {
	override suspend fun join(networkPrefix: String): SetupSession? = link(networkPrefix)?.let(::KasaSetupSession)
}

private class KasaSetupSession(private val link: PlugLink) : SetupSession {
	override suspend fun identify(): SetupDevice? = plugFactsOf(link.request(KasaSetupCommands.SYSINFO))

	override suspend fun homes(): List<HomeNetwork> = homeNetworksOf(link.request(KasaSetupCommands.SCAN))

	override suspend fun hand(hand: SetupHand, hold: (SetupCredential) -> Unit): Handed {
		runCatchingCancellable { link.request(KasaSetupCommands.alias(hand.name)) }
		// The plug may leave before it answers.
		runCatchingCancellable { link.request(KasaSetupCommands.join(hand.home, hand.password)) }
		return Handed.Took
	}

	override fun close() = link.close()
}
