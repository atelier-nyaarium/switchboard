package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.liveconsole.ConsoleCompletion
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleVariable
import com.atelier_nyaarium.switchboard.liveconsole.variableShapes
import kotlinx.serialization.json.Json
import com.atelier_nyaarium.switchboard.liveconsole.VariableShape
import com.atelier_nyaarium.switchboard.liveconsole.applyTo
import com.atelier_nyaarium.switchboard.liveconsole.consoleAssist
import com.atelier_nyaarium.switchboard.proto.ConsoleBuiltinDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleBuiltinParam
import com.atelier_nyaarium.switchboard.proto.ConsoleDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleDeviceIds
import com.atelier_nyaarium.switchboard.proto.ConsoleEntityDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleIds
import com.atelier_nyaarium.switchboard.proto.ConsoleMemberDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleParamDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class ConsoleAssistTest {
	private fun param(name: String, description: String, completes: String? = null) =
		ConsoleParamDescription(name, "Text", description, false, completes)

	private fun method(name: String, vararg params: ConsoleParamDescription) =
		ConsoleMemberDescription(name, "method", "Sensor", "", params.toList(), false)

	private val description =
		ConsoleDescription(
			builtins =
				listOf(
					ConsoleBuiltinDescription("take", "list", listOf(ConsoleBuiltinParam("n", "Number")), "List", "The first n items."),
					ConsoleBuiltinDescription("first", "list", emptyList(), "Item or none", "The first item."),
				),
			entities =
				listOf(
					ConsoleEntityDescription(
						"sensors",
						"Paired sensors.",
						false,
						listOf(
							ConsoleMemberDescription("list", "property", "List<Sensor>", "", emptyList(), false),
							method("read", param("device", "Id or name.", "sensors")),
							method("extremes", param("device", "Id or name.", "devices"), param("key", "Reading key.", "readings")),
						),
					),
					ConsoleEntityDescription(
						"definitions",
						"Definitions.",
						true,
						listOf(method("get", param("key", "Definition key.", "definitions")), method("match", param("advert", "An advert."))),
					),
				),
		)

	private val ids =
		ConsoleIds(
			devices =
				listOf(
					ConsoleDeviceIds("ce:1c", "Freezer", listOf("temperature", "battery")),
					ConsoleDeviceIds("d5:9f", "Fridge", listOf("humidity")),
				),
			fields = emptyList(),
			automations = emptyList(),
			sources = emptyList(),
			definitions = listOf("govee-h5110"),
		)

	private fun at(source: String, variables: Map<String, VariableShape?> = emptyMap(), cursor: Int = source.length) =
		consoleAssist(source, cursor, description, ids, variables)

	private fun labels(source: String, variables: Map<String, VariableShape?> = emptyMap()) =
		at(source, variables).completions.map { it.label }

	private val saved =
		mapOf(
			"outside" to VariableShape(listOf("name", "readings"), list = false),
			"runs" to VariableShape(emptyList(), list = true),
			"n" to null,
		)

	@Test
	fun variablesAtTheStartAreOfferedThenEntities() {
		assertEquals(listOf("n", "outside", "runs", "sensors", "definitions"), labels("", saved))
		assertEquals(listOf(ConsoleCompletion("sensors", "sensors", 0, 3)), at("sen").completions)
		assertEquals(listOf("outside"), labels("1 + ou", saved))
		assertEquals(listOf("name", "readings"), labels("outside.", saved))
		val odd = variableShapes(mapOf("x" to ConsoleVariable(Json.parseToJsonElement("""{"bad-key":1,"good":2,"true":3}"""), null)))
		assertEquals(listOf("good", "true"), labels("x.", odd))
		assertEquals(listOf("take", "first"), labels("runs.", saved))
		assertEquals(emptyList<String>(), labels("n.", saved))
	}

	@Test
	fun aDotOffersTheEntitysMembersOrTheBuiltins() {
		assertEquals(listOf("list", "read", "extremes"), labels("sensors."))
		assertEquals(listOf(ConsoleCompletion("read", "read(", 8, 10)), at("sensors.re").completions)
		assertEquals("sensors.read(" to 13, at("sensors.re").completions.single().applyTo("sensors.re"))
		assertEquals(listOf("list", "read(", "extremes("), at("sensors.").completions.map { it.insert })
		assertEquals(listOf("take"), labels("sensors.list.ta"))
	}

	@Test
	fun aCallHintsItsParameterAndOffersLiveIds() {
		val open = at("sensors.read(")
		assertEquals("sensors.read", open.hint?.name)
		assertEquals(0, open.hint?.active)
		assertEquals(listOf("\"Freezer\"", "\"Fridge\""), open.completions.map { it.insert })

		val typed = at("sensors.read(\"Fr")
		assertEquals(listOf(ConsoleCompletion("Freezer", "\"Freezer\"", 13, 16), ConsoleCompletion("Fridge", "\"Fridge\"", 13, 16)), typed.completions)

		val second = at("sensors.extremes(\"Freezer\", ")
		assertEquals(1, second.hint?.active)
		assertEquals("key: Reading key.", second.hint?.note)
		assertEquals(listOf("temperature", "battery"), second.completions.map { it.label })

		val plugged = ids.copy(devices = ids.devices + ConsoleDeviceIds("10.0.0.5", "Lamp", emptyList()))
		assertEquals(
			listOf("Freezer", "Fridge"),
			consoleAssist("sensors.read(", 13, description, plugged, emptyMap()).completions.map { it.label },
		)
		assertEquals(listOf("govee-h5110"), labels("definitions.get("))
		assertEquals(listOf("sensors", "definitions"), labels("definitions.match("))
		assertEquals("take", at("sensors.list.take(").hint?.name)
	}

	@Test
	fun aFreeBuiltinIsOfferedWhereAnExpressionStartsAndHintsItsParameters() {
		val free =
			description.copy(
				builtins =
					description.builtins +
						listOf(
							ConsoleBuiltinDescription(
								"round",
								"none",
								listOf(ConsoleBuiltinParam("x", "Number"), ConsoleBuiltinParam("digits", "Number", optional = true)),
								"Number",
								"Rounds x.",
							),
							ConsoleBuiltinDescription("if", "none", listOf(ConsoleBuiltinParam("when", "Any")), "Any", "Picks one."),
						),
			)
		val assist = { source: String -> consoleAssist(source, source.length, free, ids, saved) }
		val names = listOf("n", "outside", "runs", "sensors", "definitions", "round", "if")

		assertEquals(names, assist("").completions.map { it.label })
		assertEquals(names, assist("round(").completions.map { it.label })
		assertEquals("1 + round(" to 10, assist("1 + ro").completions.single().applyTo("1 + ro"))
		assertEquals(listOf("take", "first"), assist("runs.").completions.map { it.label })
		val open = assist("round(n, ")
		assertEquals(Triple("round", listOf("x: Number", "digits?: Number"), 1), Triple(open.hint?.name, open.hint?.params, open.hint?.active))
		assertNull(assist("runs.round(").hint)
		assertNull(assist("take(").hint)
	}

	/** `|` marks the cursor. */
	private fun picked(marked: String, label: String): String {
		val cursor = marked.indexOf('|')
		val source = marked.removeRange(cursor, cursor + 1)
		val (text, at) = at(source, cursor = cursor).completions.first { it.label == label }.applyTo(source)
		return text.substring(0, at) + "|" + text.substring(at)
	}

	@Test
	fun aCompletionReplacesTheTokenTheCursorTouches() {
		val rows =
			listOf(
				Triple("sen|", "sensors", "sensors|"),
				Triple("sensors.li|st", "list", "sensors.list|"),
				Triple("sensors.|list", "read", "sensors.read(|"),
				Triple("sensors.re|ad(\"x\")", "read", "sensors.read(|\"x\")"),
				Triple("sensors.|(\"x\")", "read", "sensors.read(|\"x\")"),
				Triple("sensors.read(\"Free|zer\")", "Freezer", "sensors.read(\"Freezer\"|)"),
				Triple("sensors.read(|\"Fr\")", "Freezer", "sensors.read(\"Freezer\"|)"),
				Triple("sensors.read(|x)", "Fridge", "sensors.read(\"Fridge\"|)"),
				// Open strings consume the remainder.
				Triple("sensors.read(\"Fr|); x", "Freezer", "sensors.read(\"Freezer\"|); x"),
				Triple("x; sensors.re|", "read", "x; sensors.read(|"),
			)
		for ((marked, label, result) in rows) assertEquals(marked, result, picked(marked, label))
	}

	@Test
	fun eachStatementCompletesOnItsOwnAndSeesEarlierSaves() {
		assertEquals(listOf("cold", "sensors", "definitions"), labels("cold = sensors.list; "))
		assertEquals(listOf("list", "read", "extremes"), labels("cold = 1; sensors."))
		assertEquals("sensors.read", at("x = [1, 2]; sensors.read(").hint?.name)
		assertEquals(listOf("take", "first"), labels("cold = sensors.list; cold."))
		assertEquals(listOf("name", "readings"), labels("outside = outside.", saved))
		assertEquals(listOf("n", "outside", "runs", "sensors", "definitions"), labels("fresh = ", saved))
	}

	@Test
	fun aSharedDeviceNameCompletesAsItsId() {
		val twins = ids.copy(devices = ids.devices + ConsoleDeviceIds("aa:bb", "Fridge", listOf("humidity")))
		val offered = consoleAssist("sensors.read(", 13, description, twins, emptyMap()).completions
		assertEquals(listOf("\"Freezer\"", "\"d5:9f\"", "\"aa:bb\""), offered.map { it.insert })
		assertEquals("Fridge · d5:9f", offered[1].label)
		val typed = consoleAssist("sensors.read(\"Fr", 16, description, twins, emptyMap()).completions
		assertEquals(listOf("Freezer", "Fridge · d5:9f", "Fridge · aa:bb"), typed.map { it.label })
	}

	@Test
	fun aNameWithAnEscapeCompletesByWhatItDecodesTo() {
		val escaped = ids.copy(devices = listOf(ConsoleDeviceIds("aa:01", "Cold\\Box", listOf("temperature"))))
		val source = "sensors.read(\"Cold\\\\"
		val offered = consoleAssist(source, source.length, description, escaped, emptyMap()).completions
		assertEquals("sensors.read(\"Cold\\\\Box\"", offered.single().applyTo(source).first)
	}

	@Test
	fun aStringPlaceholderUsesCodeHintsAndCompletions() {
		val source = "sensors.read(\"prefix {sensors.re"
		val offered = at(source).completions
		assertEquals(listOf("read"), offered.map { it.label })
		// The name under the cursor is what a pick replaces.
		assertEquals(source.lastIndexOf("re"), offered.single().start)
		assertEquals("sensors.read(\"prefix {sensors.read(", offered.single().applyTo(source).first)

		val call = "sensors.read(\"prefix {sensors.read("
		assertEquals("sensors.read", at(call).hint?.name)
		assertEquals(listOf("Freezer", "Fridge"), at(call).completions.map { it.label })
	}

	@Test
	fun aWordOperatorJustTypedIsANameHalfTypedAndNothingIsGluedOntoIt() {
		val held = mapOf("android" to null, "outside" to null)

		assertEquals(emptyList<String>(), labels("outside and"))
		assertEquals(listOf("android"), labels("and", held))
		assertEquals("android", at("and", held).completions.single().applyTo("and").first)
		assertTrue("outside" in labels("outside and ", held))
	}

	@Test
	fun aStringRunOffersStringCompletionsBesideAPlaceholder() {
		val source = "sensors.read(\"Fr{event}\")"
		val cursor = source.indexOf('{')
		val offered = at(source, cursor = cursor).completions
		assertEquals(listOf("Freezer", "Fridge"), offered.map { it.label })
		assertEquals("sensors.read(\"Freezer\")", offered.first().applyTo(source).first)
	}

	@Test
	fun aFinishedValueOffersNothing() {
		val closed = at("sensors.read(\"Freezer\")")
		assertNull(closed.hint)
		assertEquals(emptyList<ConsoleCompletion>(), closed.completions)
		assertEquals(emptyList<ConsoleCompletion>(), at("sensors.list ").completions)
		assertEquals(emptyList<ConsoleCompletion>(), at("1 == 2", cursor = 3).completions)
		assertEquals(emptyList<ConsoleCompletion>(), at("1", cursor = 0).completions)
		assertEquals(emptyList<ConsoleCompletion>(), at("sensors.read(1", cursor = 13).completions)
		assertEquals(emptyList<ConsoleCompletion>(), consoleAssist("sen", 3, null, ids, emptyMap()).completions)
	}
}
