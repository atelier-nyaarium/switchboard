package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.liveconsole.refusalLine
import com.atelier_nyaarium.switchboard.proto.ConsoleRadioSettingsPutResult
import com.atelier_nyaarium.switchboard.proto.ConsoleRadioSettingsResult
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.RadioLastRepair
import kotlinx.coroutines.flow.StateFlow

internal interface RadioGateway {
	suspend fun settings(gatewayId: String): ConsoleCall<ConsoleRadioSettingsResult>

	suspend fun put(gatewayId: String, restart: Boolean, entryId: String?, baseRevision: Long): ConsoleCall<ConsoleRadioSettingsPutResult>
}

internal interface RadioHost {
	val gateway: RadioGateway?
	val generation: ProvisionFence
}

internal sealed interface RadioRead {
	data object Reading : RadioRead

	data class Read(val settings: ConsoleRadioSettingsResult) : RadioRead

	data object NotServed : RadioRead

	data object Unreachable : RadioRead
}

internal data class RadioView(val read: RadioRead = RadioRead.Reading, val work: Work = Work())

private sealed interface RadioSlot<S> : Slot<RadioView, S> {
	data object Settings : RadioSlot<RadioRead> {
		override fun read(view: RadioView) = view.read

		override fun write(view: RadioView, part: RadioRead) = view.copy(read = part)
	}

	data object Writing : RadioSlot<Work> {
		override fun read(view: RadioView) = view.work

		override fun write(view: RadioView, part: Work) = view.copy(work = part)
	}
}

/** Silence keeps what was drawn. */
internal fun radioReadAfter(held: RadioRead, answer: ConsoleCall<ConsoleRadioSettingsResult>): RadioRead = when (answer) {
	is ConsoleCall.Answered -> RadioRead.Read(answer.value)
	is ConsoleCall.Refused -> if (answer.reason == Protocol.Wire.OP_REASON_NOT_SERVED) RadioRead.NotServed else kept(held)
	ConsoleCall.Unreachable -> kept(held)
}

private fun kept(held: RadioRead): RadioRead = if (held is RadioRead.Read) held else RadioRead.Unreachable

internal data class RadioSaved(val read: RadioRead, val said: String?)

/** A refusal adopts what is saved. */
internal fun radioSaved(held: RadioRead, answer: ConsoleCall<ConsoleRadioSettingsPutResult>): RadioSaved = when (answer) {
	is ConsoleCall.Answered -> {
		val put = answer.value
		RadioSaved(RadioRead.Read(put.settings).takeIf { put.stored || put.refusal == REFUSED_CHANGED } ?: held, if (put.stored) null else radioRefusalLine(put.refusal))
	}
	is ConsoleCall.Refused -> RadioSaved(held, refusalLine(answer.reason))
	ConsoleCall.Unreachable -> RadioSaved(held, GATEWAY_UNREACHABLE)
}

private const val REFUSED_CHANGED = "changed"

internal sealed interface RadioSection {
	/** Not served: no section. */
	data object Hidden : RadioSection

	data object Reading : RadioSection

	data object Offline : RadioSection

	data class Shown(
		val restart: Boolean,
		val entryId: String?,
		val busy: Boolean,
		val said: String?,
		val last: String?,
	) : RadioSection
}

internal fun radioSection(reachable: Boolean, view: RadioView, now: Long): RadioSection = when (val read = view.read) {
	RadioRead.NotServed -> RadioSection.Hidden
	RadioRead.Unreachable -> RadioSection.Offline
	RadioRead.Reading -> if (reachable) RadioSection.Reading else RadioSection.Offline
	is RadioRead.Read ->
		if (!reachable) {
			RadioSection.Offline
		} else {
			val settings = read.settings
			RadioSection.Shown(settings.restart, settings.entryId, view.work.busy, view.work.said, settings.last?.let { radioLastLine(it, now) })
		}
}

private fun repairStep(by: String?): String? = when (by) {
	"scan" -> "restarting the scan"
	"adapter" -> "powering the adapter off and on"
	"service" -> "restarting the service"
	else -> null
}

private fun frozenWhy(outcome: String): String? = when (outcome) {
	"off" -> "restart is switched off"
	"no_key" -> "no sudo password is set"
	"wrong_password" -> "the sudo password was refused"
	"not_allowed" -> "this user may not restart the service"
	"unsupported" -> "this host cannot restart the service"
	"failed" -> "the restart failed"
	"unreachable" -> "the host daemon did not answer"
	"restarted" -> "the service was restarted"
	else -> null
}

internal fun radioLastLine(last: RadioLastRepair, now: Long): String {
	val age = agoText(last.at, now)
	if (last.outcome == "repaired") return listOfNotNull("Last repaired $age", repairStep(last.by)?.let { "by $it" }).joinToString(" ")
	return listOfNotNull("Frozen $age", frozenWhy(last.outcome)).joinToString(": ")
}

/** Each method names its Gateway. */
internal class RadioSettingsOps(private val host: RadioHost) : ClearsOnReprovision {
	private val slots = SlotViews<String, RadioView>(host.generation, ::RadioView)

	val views: StateFlow<Map<String, RadioView>> get() = slots.all

	override suspend fun clearInMemory() = slots.clear()

	suspend fun refreshAll(gatewayIds: List<String>) = refreshEach(gatewayIds, ::refresh)

	suspend fun refresh(gatewayId: String) {
		val ticket = slots.begin(gatewayId, RadioSlot.Settings)
		val answer = ask { it.settings(gatewayId) }
		slots.land(ticket) { held -> radioReadAfter(held, answer) }
	}

	/** Saves at once, at the revision last read. */
	suspend fun save(gatewayId: String, restart: Boolean, entryId: String?) {
		val writing = slots.begin(gatewayId, RadioSlot.Writing)
		if (!slots.claim(writing, take = { !it.busy }, taken = { Work(busy = true) })) return
		var said: String? = null
		try {
			val held = slots.of(gatewayId)?.read
			val base = (held as? RadioRead.Read)?.settings?.revision ?: 0L
			val reading = slots.begin(gatewayId, RadioSlot.Settings)
			val answer = ask { it.put(gatewayId, restart, entryId, base) }
			val saved = radioSaved(held ?: RadioRead.Reading, answer)
			said = saved.said
			slots.land(reading) { saved.read }
		} finally {
			slots.land(writing) { Work(said = said) }
		}
	}

	private suspend fun <T> ask(call: suspend (RadioGateway) -> ConsoleCall<T>): ConsoleCall<T> {
		val client = host.gateway ?: return ConsoleCall.Unreachable
		return gatewayAttempt(TAG) { call(client) } ?: ConsoleCall.Unreachable
	}

	private companion object {
		const val TAG = "Radio"
	}
}
