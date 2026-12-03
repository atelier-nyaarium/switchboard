package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.assistant.TextPreview
import com.atelier_nyaarium.switchboard.assistant.waitIssue
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.GivenType
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class ValueLineTest {
	@Test
	fun aValueIsPaintedByTheTypeItWasServedWithAndNeverByItsSpelling() {
		assertEquals(
			listOf(ValueType.BOOLEAN, ValueType.NUMBER, ValueType.TEXT, ValueType.NOTHING, ValueType.UNTYPED, ValueType.UNTYPED),
			listOf("Boolean", "Number", "Text", "Nothing", "List", null).map(::valueTypeNamed),
		)
		// A string that spells a number is text.
		assertEquals(listOf(ValueType.TEXT, ValueType.NUMBER), listOf(JsonPrimitive("12"), JsonPrimitive(12)).map(::valueTypeOf))
		assertEquals(listOf(ValueType.NUMBER, ValueType.TEXT, ValueType.UNTYPED), listOf(GivenType.NUMBER, GivenType.TEXT, GivenType.DEVICE).map(::valueTypeOf))
		assertEquals(listOf(CodeToken.KEYWORD, CodeToken.NUMBER, CodeToken.STRING, null), listOf(ValueType.BOOLEAN, ValueType.NUMBER, ValueType.TEXT, ValueType.UNTYPED).map { it.token })
	}

	@Test
	fun aLineReadsAsItsWordsThenItsValueThenItsTail() {
		assertEquals("Evaluates to: 12 (Number)", ValueLine("Evaluates to: ", "12", ValueType.NUMBER, " (Number)").text)
		assertEquals("Running now", ValueLine("Running now").text)
		assertEquals(ValueLine("", "Hi Sam", ValueType.TEXT), TextPreview.Filled("Hi Sam").line)
	}

	@Test
	fun onlyALoneValueWithALineBreakIsABlock() {
		val filled = listOf("Hi Sam", "Hi Sam\nBye").map { TextPreview.Filled(it).line.block }
		assertEquals(listOf(false, true), filled)
		assertEquals(false, ValueLine("Evaluates to: ", "a\nb", ValueType.TEXT).block)
	}

	@Test
	fun aMismatchNamesBothTypesAndAWaitSaysItsRange() {
		assertEquals("Type mismatch: expected Number, but the trigger gives Text.", paramMismatchLine("number", GivenType.TEXT))
		assertEquals("count: type mismatch, expected Number, but the trigger gives Text.", argMismatchLine("count", "number", GivenType.TEXT))
		assertEquals(listOf("Type the minutes as a number", "A wait is 0 to 1440 minutes", null), listOf("x", "2000", "5").map(::waitIssue))
	}
}
