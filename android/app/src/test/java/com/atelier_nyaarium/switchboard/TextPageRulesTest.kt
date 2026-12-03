package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.AutomationDraft
import com.atelier_nyaarium.switchboard.assistant.EditContext
import com.atelier_nyaarium.switchboard.assistant.AutomationSaid
import com.atelier_nyaarium.switchboard.assistant.TextPreview
import com.atelier_nyaarium.switchboard.assistant.TextRef
import com.atelier_nyaarium.switchboard.assistant.StepDraft
import com.atelier_nyaarium.switchboard.assistant.TriggerDraft
import com.atelier_nyaarium.switchboard.assistant.BandDraft
import com.atelier_nyaarium.switchboard.assistant.ExpressionType
import com.atelier_nyaarium.switchboard.assistant.GateDraft
import com.atelier_nyaarium.switchboard.assistant.sourceDescription
import com.atelier_nyaarium.switchboard.assistant.triggerVariables
import com.atelier_nyaarium.switchboard.assistant.variableShapes
import com.atelier_nyaarium.switchboard.assistant.variablesHere
import com.atelier_nyaarium.switchboard.assistant.offerOf
import com.atelier_nyaarium.switchboard.assistant.pickCompletion
import com.atelier_nyaarium.switchboard.assistant.placeholderAssist
import com.atelier_nyaarium.switchboard.assistant.placeholderAt
import com.atelier_nyaarium.switchboard.assistant.placeholderPaint
import com.atelier_nyaarium.switchboard.assistant.refusedSpan
import com.atelier_nyaarium.switchboard.assistant.textAt
import com.atelier_nyaarium.switchboard.assistant.textParam
import com.atelier_nyaarium.switchboard.assistant.withEntity
import com.atelier_nyaarium.switchboard.assistant.withName
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleCompletion
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleStringPart
import com.atelier_nyaarium.switchboard.liveconsole.applyTo
import com.atelier_nyaarium.switchboard.liveconsole.consoleAssist
import com.atelier_nyaarium.switchboard.liveconsole.lexConsoleText
import com.atelier_nyaarium.switchboard.proto.AutomationPreviewVariable
import com.atelier_nyaarium.switchboard.proto.FunctionParam
import com.atelier_nyaarium.switchboard.proto.ConsoleDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleEntityDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleMemberDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextPageRulesTest {
	private val text = "It is {reading} at {device"

	private val console = ConsoleDescription(
		builtins = emptyList(),
		entities = listOf(
			ConsoleEntityDescription(
				name = "sensors",
				description = "Paired sensors.",
				catalogue = false,
				members = listOf(
					ConsoleMemberDescription("list", "property", "List<Sensor>", "", emptyList(), slow = false),
					ConsoleMemberDescription("listen", "method", "List<Advert>", "", emptyList(), slow = true),
				),
			),
		),
	)

	private val crossing = TriggerDraft.Crossing(SANDBOX_SENSOR, "temperature", BandDraft("below", "2", "0.5"), GateDraft(), "C")

	private val variables = variablesHere(
		offerOf(SANDBOX_SERVES, away = false),
		TriggerDraft.Event("github", emptyList()),
		listOf(AutomationPreviewVariable("event", "Fix the build"), AutomationPreviewVariable("source", "GitHub")),
	)

	@Test
	fun aPickThatFinishesAnOpenPlaceholderClosesItAndOneStillBeingTypedLeavesItOpen() {
		val entities = setOf("sensors")
		val pick = { typed: String, insert: String, start: Int, end: Int -> pickCompletion(typed, ConsoleCompletion(insert, insert, start, end), entities) }
		val offered = placeholderAssist("On {sou", 7, console, null, variableShapes(variables, emptyList())).completions.single()

		assertEquals("On {source}" to 11, pickCompletion("On {sou", offered, entities))
		assertEquals("On {source}" to 10, pick("On {sou}", "source", 4, 7))
		assertEquals("{event.reason" to 13, pick("{event.re", "reason", 7, 9))
		assertEquals("{round(" to 7, pick("{rou", "round(", 1, 4))
		assertEquals("{round(source" to 13, pick("{round(sou", "source", 7, 10))
		assertEquals("{sensors" to 8, pick("{sens", "sensors", 1, 5))
		assertEquals("{source and more" to 7, pick("{sou and more", "source", 1, 4))
		assertEquals("{round(value) + source}" to 23, pick("{round(value) + sou", "source", 16, 19))
		// An open bracket leaves it open.
		assertEquals("{readings[source" to 16, pick("{readings[sou", "source", 10, 13))
		assertEquals("{readings[source]}" to 18, pick("{readings[source", "]", 16, 16))
	}

	@Test
	fun aTextMayUseTheServedRowsVariablesBeforeItsTriggerIsCompleteAndTheirValuesOnceAnswered() {
		val offer = offerOf(SANDBOX_SERVES, away = false)
		val listed = listOf("reading", "device", "measure", "threshold")
		val untyped = variablesHere(offer, crossing, null)
		val answered = variablesHere(offer, crossing, listOf(AutomationPreviewVariable("reading", "1.8 °C"), AutomationPreviewVariable("wind", "calm")))

		assertEquals(listed, untyped.map { it.name })
		assertEquals(listOf(true, true, true, true), untyped.map { it.description.isNotEmpty() && it.shown == null })
		// Absent shown: description alone.
		assertEquals(listOf(ValueLine("The reading now")), untyped.take(1).map { it.says })
		assertEquals(listOf(ValueLine("The reading now")), variablesHere(offer, crossing, listOf(AutomationPreviewVariable("reading"))).take(1).map { it.says })
		assertEquals(listed, answered.map { it.name })
		assertEquals(listOf("1.8 °C", null, null, null), answered.map { it.shown })
		// The trigger's own types.
		assertEquals(listOf(ValueType.NUMBER, ValueType.TEXT, ValueType.TEXT, ValueType.NUMBER), answered.map { it.type })
		assertEquals(ValueLine("The reading now · ", "1.8 °C", ValueType.NUMBER), answered.first { it.name == "reading" }.says)
		assertEquals(listOf("time"), variablesHere(offer, TriggerDraft.Time("18:00", setOf(1), "UTC"), null).map { it.name })
		assertEquals(emptyList<Any>(), variablesHere(offer.copy(triggers = emptyList()), crossing, null))
	}

	@Test
	fun aBooleanExpressionHasNoThresholdAndATriggerSourceCannotReadAutomations() {
		val offer = offerOf(SANDBOX_SERVES, away = false)
		val number = TriggerDraft.Expression("queues.max(\"backlog\")", ExpressionType.NUMBER)
		val boolean = number.copy(type = ExpressionType.BOOLEAN)
		val vocabulary = console.copy(entities = console.entities + console.entities.single().copy(name = "automations"))

		assertEquals(listOf("value", "threshold"), variablesHere(offer, number, null).map { it.name })
		assertEquals(listOf("value"), variablesHere(offer, boolean, null).map { it.name })
		assertEquals(listOf("value"), triggerVariables(offer, boolean).map { it.name })
		assertEquals(listOf("sensors"), sourceDescription(vocabulary)?.entities?.map { it.name })
		assertNull(sourceDescription(null))
	}

	@Test
	fun functionParamsFollowTriggerVariablesWithTheirTypeAndThisAutomationsArg() {
		val offer = offerOf(SANDBOX_SERVES, away = false)
		val variables = variablesHere(
			offer,
			crossing,
			null,
			listOf(FunctionParam("lamp", "device"), FunctionParam("message", "text"), FunctionParam("target", "number")),
			mapOf("lamp" to SANDBOX_DEVICE, "message" to "Good night", "target" to "26"),
		)

		assertEquals(listOf("reading", "device", "measure", "threshold", "lamp", "message", "target"), variables.map { it.name })
		assertEquals(listOf("Device", "Text", "Number"), variables.takeLast(3).map { it.description })
		assertEquals(listOf("Desk lamp", "Good night", "26"), variables.takeLast(3).map { it.shown })
	}

	@Test
	fun theCursorIsInAPlaceholderOnlyBetweenItsBracesAndAnOpenOneRunsToTheEnd() {
		val inside = { cursor: Int ->
			placeholderAt(text, cursor)?.let { text.substring(it.start + 1, if (it.closed) it.end - 1 else it.end) }
		}

		assertEquals(listOf(null, "reading", "reading", null), listOf(6, 7, 14, 15).map(inside))
		assertEquals(listOf(null, "device", "device"), listOf(19, 20, text.length).map(inside))
	}

	@Test
	fun aNameGoesInBareInsideAPlaceholderAndAsItsOwnOutsideAndAnEntityLeavesTheCursorAfterItsDot() {
		assertEquals("It {time}is" to 9, withName("It is", 3, "time"))
		assertEquals("{a + time}" to 9, withName("{a + }", 5, "time"))
		assertEquals("Now {sensors.}" to 13, withEntity("Now ", 4, "sensors"))
		assertEquals("{sensors.}" to 9, withEntity("{}", 1, "sensors"))
		// Odd backslash escapes the brace.
		val placeholders = { text: String -> lexConsoleText(text).count { it is ConsoleStringPart.Placeholder && it.closed } }
		val inserted = listOf(withName("C:\\", 3, "time"), withEntity("C:\\", 3, "sensors"), withName("a\\\\", 3, "time"))
		assertEquals(listOf(1, 1, 1), inserted.map { placeholders(it.first) })
		assertEquals("a\\\\{time}" to 9, inserted[2])
		// Between an escape's two characters, it goes after the escape and leaves it whole.
		assertEquals("a \\{{x}b" to 7, withName("a \\{b", 3, "x"))
		assertEquals(listOf(1, 1), listOf(withName("a \\{b", 3, "x"), withName("a \\\\b", 3, "x")).map { placeholders(it.first) })
	}

	@Test
	fun paintCoversEachPlaceholdersBracesAndExpressionAndEachEscapeAndNothingElse() {
		val painted = { source: String ->
			placeholderPaint(source, entities = setOf("sensors"), variables = setOf("value")).map { source.substring(it.start, it.end) to it.token }
		}

		assertEquals(
			listOf("{" to CodeToken.PUNCTUATION, "value" to CodeToken.VARIABLE, "}" to CodeToken.PUNCTUATION),
			painted("It is {value} out"),
		)
		assertEquals(
			listOf("{" to CodeToken.PUNCTUATION, "sensors" to CodeToken.TYPE, "." to CodeToken.PUNCTUATION, "list" to CodeToken.FUNCTION),
			painted("See {sensors.list"),
		)
		assertEquals(listOf("\\{" to CodeToken.ESCAPE, "\\\\" to CodeToken.ESCAPE), painted("a \\{b} c \\\\ d"))
		assertEquals(
			listOf("round" to CodeToken.FUNCTION, "value" to CodeToken.VARIABLE, "other" to CodeToken.PROPERTY),
			painted("{round(value) + other}").filter { it.second != CodeToken.PUNCTUATION && it.second != CodeToken.OPERATOR },
		)
		assertEquals(emptyList<Any>(), painted("plain } text"))
		// A held name shadows an entity.
		assertEquals(
			listOf("sensors" to CodeToken.VARIABLE),
			placeholderPaint("{sensors}", entities = setOf("sensors"), variables = setOf("sensors"))
				.filter { it.token != CodeToken.PUNCTUATION }
				.map { "sensors" to it.token },
		)
	}

	@Test
	fun completionsAreOfferedForThePlaceholderUnderTheCursorAndLandInTheWholeText() {
		val shapes = variableShapes(variables, eventFields = listOf("reason", "title"))
		val typed = "On {source}: {ev"

		val offered = placeholderAssist(typed, typed.length, console, null, shapes).completions
		val member = placeholderAssist("{event.re}", 9, console, null, shapes).completions

		assertEquals(listOf("event"), offered.map { it.label })
		assertEquals("On {source}: {event" to 19, offered.single().applyTo(typed))
		assertEquals(listOf("reason"), member.map { it.label })
		assertEquals(emptyList<Any>(), placeholderAssist(typed, 2, console, null, shapes).completions)
		assertEquals(listOf("list"), placeholderAssist("{sensors.}", 9, console, null, shapes).completions.map { it.label })
		assertEquals(listOf("list", "listen"), consoleAssist("sensors.", 8, console, null, shapes).completions.map { it.label })
		assertEquals(listOf("reason", "title", "id", "url"), shapes.getValue("event")?.fields)
		assertNull(shapes.getValue("source"))
	}

	@Test
	fun aRefNamesOneTextOfTheDraftWithTheLabelAndCapItsGatewayGaveIt() {
		val offer = offerOf(SANDBOX_SERVES, away = false)
		val draft = AutomationDraft(
			"a",
			TriggerDraft.Interval("1", com.atelier_nyaarium.switchboard.assistant.IntervalUnit.HOURS),
			listOf(
				StepDraft.Action("tell", toldDraft("now", "Hi")),
				StepDraft.Action("ifttt", iftttDraft("door", value2 = "two")),
				StepDraft.Action("plug", plugDraft("aa", "on")),
			),
			enabled = true,
			revision = 0L,
			EditContext(offer, emptyList()),
		)
		val at = { key: String, param: String -> textAt(draft, TextRef(key, param), offer) }
		val named = { key: String, param: String -> textParam(draft, TextRef(key, param), offer)?.let { it.label to it.max } }

		assertEquals(
			listOf("Hi", null, "two", null, null, null),
			listOf(at("tell", "message"), at("tell", "value1"), at("ifttt", "value2"), at("ifttt", "event"), at("plug", "verb"), at("missing", "message")),
		)
		assertEquals(listOf("Message" to 1_000, "Value 2" to 500, null), listOf(named("tell", "message"), named("ifttt", "value2"), named("tell", "when")))
		assertNull(textAt(draft, TextRef("tell", "message"), tellOnlyOffer()))
	}

	@Test
	fun theMarkedSpanIsThePreviewsElseTheSavesAndStaysInsideTheText() {
		val saved = AutomationSaid.Placeholder("tell", "message", 6, 13, "no", text)

		assertEquals(6 until 13, refusedSpan(text, TextPreview.Plain, saved))
		assertEquals(17 until text.length,refusedSpan(text, TextPreview.Refused("missing }", 17, 90), saved))
		assertNull(refusedSpan(text, TextPreview.Filled("x"), null))
		assertEquals(true, refusedSpan("", TextPreview.Refused("needs an expression", 0, 0), null)?.isEmpty())
	}
}
