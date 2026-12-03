package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.quietFits
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class AutomationGateVectorsTest {
	private val vectors =
		Json.parseToJsonElement(
			javaClass.classLoader!!.getResourceAsStream("automation-gate/vectors.json")!!.bufferedReader().readText(),
		).jsonObject

	@Test
	fun aQuietPeriodFitsOnlyUnderItsCoolDown() {
		val bounds = vectors["bounds"]!!.jsonArray
		assertEquals(true, bounds.isNotEmpty())
		for (bound in bounds) {
			val o = bound.jsonObject
			val coolDownSec = o["coolDownSec"]!!.jsonPrimitive.content.toLong()
			val quietSec = o["quietSec"]!!.jsonPrimitive.content.toLong()
			val fits = o["fits"]!!.jsonPrimitive.content.toBoolean()

			assertEquals(o.toString(), fits, quietFits(coolDownSec, quietSec))
		}
	}
}
