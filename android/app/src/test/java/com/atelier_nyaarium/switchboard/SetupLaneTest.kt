package com.atelier_nyaarium.switchboard

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupLaneTest {
	private class Link : AutoCloseable {
		var closed = false

		override fun close() {
			closed = true
		}
	}

	private suspend fun until(check: () -> Boolean) = withTimeout(2_000) { while (!check()) delay(2) }

	@Test
	fun `a fresh run ends the one waiting, releases what it asked for, and runs at once`() = runBlocking {
		val lane = SetupLane<Link>()
		val held = Link()
		var released = 0
		val landed = mutableListOf<String>()
		val first = launch {
			lane.fresh { began ->
				lane.hold(began, held)
				try {
					awaitCancellation()
				} finally {
					released += 1
					lane.land(began) { landed += "first" }
				}
			}
		}
		until { lane.held() === held }

		lane.fresh { began -> lane.land(began) { landed += "second" } }
		first.join()

		assertEquals(1, released)
		assertTrue(held.closed)
		assertEquals(listOf("second"), landed)
	}

	@Test
	fun `a fresh run the standing one keeps runs nothing and leaves that run and its link alone`() = runBlocking {
		val lane = SetupLane<Link>()
		val held = Link()
		val landed = mutableListOf<String>()
		val first = launch {
			lane.fresh { began ->
				lane.hold(began, held)
				delay(30)
				lane.land(began) { landed += "first" }
			}
		}
		until { lane.held() === held }

		lane.fresh(keeps = { true }) { landed += "second" }
		first.join()

		assertEquals(listOf("first"), landed)
		assertSame(held, lane.held())
		assertFalse(held.closed)
	}

	@Test
	fun `an ended run lands nothing, holds no link, and its end is ordered before any later landing`() = runBlocking {
		val lane = SetupLane<Link>()
		val order = mutableListOf<String>()
		var began = 0L
		lane.fresh { began = it }

		lane.end { order += "ended" }
		val late = Link()
		val kept = lane.hold(began, late)
		lane.land(began) { order += "late" }

		assertFalse(kept)
		assertTrue(late.closed)
		assertNull(lane.held())
		assertEquals(listOf("ended"), order)
	}

	@Test
	fun `more of a run waits for the work in flight, keeps its link, and a run ended before its turn never runs`() = runBlocking {
		val lane = SetupLane<Link>()
		val link = Link()
		val order = mutableListOf<String>()
		val reading = launch {
			lane.fresh { began ->
				lane.hold(began, link)
				delay(30)
				order += "read"
			}
		}
		until { lane.held() === link }
		val handing = launch { lane.more { order += "hand" } }
		reading.join()
		handing.join()

		assertEquals(listOf("read", "hand"), order)
		assertSame(link, lane.held())
		assertFalse(link.closed)

		val waiting = launch { lane.more { awaitCancellation() } }
		delay(10)
		val skipped = launch { lane.more { order += "skipped" } }
		delay(10)
		lane.end()
		waiting.join()
		skipped.join()

		assertEquals(listOf("read", "hand"), order)
		assertTrue(link.closed)
	}
}
