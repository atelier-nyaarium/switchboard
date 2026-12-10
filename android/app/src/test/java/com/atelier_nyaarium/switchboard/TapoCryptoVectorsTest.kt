package com.atelier_nyaarium.switchboard

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Drives the crypto twin through the vectors src/__tests__/tapo-vectors.test.ts pins. */
class TapoCryptoVectorsTest {
	private val vectors =
		Json.parseToJsonElement(
			javaClass.classLoader!!.getResourceAsStream("tapo-transport/vectors.json")!!.bufferedReader().readText(),
		).jsonObject["vectors"]!!.jsonArray

	private fun text(vector: kotlinx.serialization.json.JsonObject, key: String): String =
		vector[key]!!.jsonPrimitive.content

	/** The vector's tag signs this exact body at seq 446. */
	private val signedBody = """{"method":"securePassthrough","params":{"request":"LEpNf4r//Q0pduSN"}}"""

	@Test
	fun loginPlanMatchesTheGatewayByteForByte() {
		for (element in vectors) {
			val vector = element.jsonObject
			val password = text(vector, "password")
			val cnonce = text(vector, "cnonce")
			val nonce = text(vector, "nonce")
			val plan = TapoCrypto.loginPlan(password, cnonce, nonce)
			assertEquals(text(vector, "hashedPassword"), plan.hashedPassword)
			assertEquals(text(vector, "hashedKey"), plan.hashedKey)
			assertEquals(text(vector, "digestPassword"), plan.digestPassword)
			assertEquals(text(vector, "lsk"), plan.lsk)
			assertEquals(text(vector, "ivb"), plan.ivb)
			assertTrue(TapoCrypto.confirmMatches(plan, nonce, cnonce, text(vector, "deviceConfirm")))
			assertEquals(text(vector, "tag"), TapoCrypto.tag(plan.hashedPassword, cnonce, signedBody, 446))
		}
	}

	@Test
	fun channelRoundTripMatchesTheGatewayByteForByte() {
		for (element in vectors) {
			val vector = element.jsonObject
			val lsk = text(vector, "lsk")
			val ivb = text(vector, "ivb")
			val plain = text(vector, "plain")
			assertEquals(text(vector, "cipher"), TapoCrypto.encrypt(lsk, ivb, plain))
			assertEquals(plain, TapoCrypto.decrypt(lsk, ivb, text(vector, "cipher")))
		}
	}
}
