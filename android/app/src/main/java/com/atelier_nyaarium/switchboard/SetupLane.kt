package com.atelier_nyaarium.switchboard

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One setup run at a time. Ending one cancels its pending join and closes its link. */
internal class SetupLane<L : AutoCloseable> {
	private val runs = Mutex()
	private val lock = Any()
	private var generation = 0L
	private var flight: Job? = null
	private var link: L? = null

	/** Runs nothing while the standing run `keeps`. */
	suspend fun fresh(keeps: () -> Boolean = { false }, block: suspend (began: Long) -> Unit) {
		val began = ended(keeps) {} ?: return
		runs.withLock { fly(began, block) }
	}

	suspend fun more(block: suspend (began: Long) -> Unit) {
		val began = synchronized(lock) { generation }
		runs.withLock { fly(began, block) }
	}

	/** Ends the standing run unless it `keeps`; `then` runs before any later landing. */
	fun end(keeps: () -> Boolean = { false }, then: () -> Unit = {}) {
		ended(keeps, then)
	}

	/** The new generation; null when kept. */
	private fun ended(keeps: () -> Boolean, then: () -> Unit): Long? {
		val job: Job?
		val held: L?
		val next: Long
		synchronized(lock) {
			if (keeps()) return null
			generation += 1
			next = generation
			job = flight
			flight = null
			held = link
			link = null
			then()
		}
		job?.cancel()
		held?.let { runIsolated { it.close() } }
		return next
	}

	/** Lands a change only while its run stands. */
	fun land(began: Long, change: () -> Unit) = synchronized(lock) {
		if (generation == began) change()
	}

	fun held(): L? = synchronized(lock) { link }

	/** False closes a link whose run ended. */
	fun hold(began: Long, joined: L): Boolean {
		val stands = synchronized(lock) {
			(generation == began).also { if (it) link = joined }
		}
		if (!stands) runIsolated { joined.close() }
		return stands
	}

	fun close() {
		val held = synchronized(lock) { link.also { link = null } }
		held?.let { runIsolated { it.close() } }
	}

	private suspend fun fly(began: Long, block: suspend (began: Long) -> Unit) = coroutineScope {
		val job = launch(start = CoroutineStart.LAZY) { block(began) }
		val stands = synchronized(lock) {
			(generation == began).also { if (it) flight = job }
		}
		// Ended before it flew.
		if (!stands) job.cancel()
		try {
			job.join()
		} finally {
			synchronized(lock) { if (flight === job) flight = null }
		}
	}
}
