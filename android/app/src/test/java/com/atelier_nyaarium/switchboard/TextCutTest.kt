package com.atelier_nyaarium.switchboard

import org.junit.Assert.assertEquals
import org.junit.Test

class TextCutTest {
	@Test
	fun aCutPastTheCapNeverEndsOnHalfASurrogatePair() {
		val face = "\uD83D\uDE00"

		assertEquals("abc", takeText("abcdef", 3))
		assertEquals("ab", takeText("ab$face", 3))
		assertEquals("a", takeText("a$face", 2))
		assertEquals("a$face", takeText("a$face", 3))
		assertEquals("", takeText(face, 1))
	}
}
