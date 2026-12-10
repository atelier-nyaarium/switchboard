package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.DeviceCandidate
import com.atelier_nyaarium.switchboard.proto.DeviceRecord
import com.atelier_nyaarium.switchboard.proto.DeviceSchedule
import com.atelier_nyaarium.switchboard.proto.DeviceScheduleRule
import com.atelier_nyaarium.switchboard.proto.KasaClock
import com.atelier_nyaarium.switchboard.proto.Protocol
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlin.math.abs
import kotlin.math.roundToLong

internal val DAY_INITIALS = listOf("S", "M", "T", "W", "T", "F", "S")
private val DAY_NAMES = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")

internal data class ScheduleDraft(val enabled: Boolean, val rules: List<DeviceScheduleRule>) {
	fun toSchedule() = DeviceSchedule(enabled = enabled, rules = rules)

	val full: Boolean get() = rules.size >= Protocol.DEVICE_MAX_RULES

	fun added(): ScheduleDraft =
		if (full) this else copy(rules = rules + DeviceScheduleRule(days = List(7) { true }, time = "18:00", action = "on", enabled = true))

	fun removed(index: Int): ScheduleDraft = copy(rules = rules.filterIndexed { at, _ -> at != index })

	fun edited(index: Int, change: (DeviceScheduleRule) -> DeviceScheduleRule): ScheduleDraft =
		copy(rules = rules.mapIndexed { at, rule -> if (at == index) change(rule) else rule })

	fun dayToggled(index: Int, day: Int): ScheduleDraft =
		edited(index) { rule -> rule.copy(days = rule.days.mapIndexed { at, on -> if (at == day) !on else on }) }

	fun withAction(index: Int, action: String): ScheduleDraft = edited(index) { it.copy(action = action) }

	val savable: Boolean get() = rules.all { rule -> rule.days.any { it } }
}

internal fun scheduleDraftOf(schedule: DeviceSchedule) = ScheduleDraft(schedule.enabled, schedule.rules)

internal fun daysText(days: List<Boolean>): String {
	val on = days.indices.filter { days[it] }
	return when (on) {
		(0..6).toList() -> "Every day"
		(1..5).toList() -> "Weekdays"
		listOf(0, 6) -> "Weekends"
		emptyList<Int>() -> "No days"
		else -> on.joinToString(" ") { DAY_NAMES[it] }
	}
}

/** Null while reading; the spinner says it. */
internal fun liveLine(live: DeviceLive?): String? {
	val state = when (live?.state ?: return null) {
		Protocol.Wire.DeviceState.ON -> "On"
		Protocol.Wire.DeviceState.OFF -> "Off"
		Protocol.Wire.DeviceState.UNREACHABLE -> "Not answering"
		else -> "Unknown"
	}
	return if (live.stale) "$state · last known" else state
}

internal fun clockLine(clock: KasaClock, readAt: Long): String {
	val plugAt = try {
		OffsetDateTime.parse(clock.time).toInstant().toEpochMilli()
	} catch (_: DateTimeParseException) {
		return "Clock: ${clock.time} (${clock.zone})"
	}
	val minutes = ((plugAt - readAt) / 60_000.0).roundToLong()
	val drift = when {
		minutes == 0L -> "in sync"
		abs(minutes) < 120 -> "${abs(minutes)} min ${if (minutes > 0) "ahead" else "behind"}"
		else -> "${abs(minutes) / 60} h ${if (minutes > 0) "ahead" else "behind"}"
	}
	return "Clock: $drift (${clock.zone})"
}

internal fun nameReady(name: String): Boolean = name.trim().let { it.isNotEmpty() && it.length <= 64 }

internal fun renameReady(name: String, record: DeviceRecord): Boolean = nameReady(name) && name.trim() != record.name

internal fun DeviceListView.retryable(): Boolean = this is DeviceListView.Unavailable

internal fun deviceRecord(view: DevicesView, id: String): DeviceRecord? =
	(view.list as? DeviceListView.Listed)?.records?.find { it.id == id }

internal fun DevicesView.liveOf(id: String): DeviceLive? = devices[id]?.live

internal fun DevicesView.cameraOf(id: String): CameraHeld? = devices[id]?.camera

/** What removing a wired device leaves behind. */
internal fun removeDeviceLine(kind: String, dropsVault: Boolean): String = when (kind) {
	Protocol.Wire.DeviceKind.CAMERA ->
		if (dropsVault) {
			"Switchboard stops reading it. The camera keeps its password, so reset it before setting it up again."
		} else {
			"Switchboard stops reading it. The camera keeps its password, which stays in your vault."
		}
	else -> "Switchboard stops controlling it. Its own schedule stays on the device."
}

/** The vault entry a removal takes with it: only once the Gateway let the device go. */
internal fun vaultEntryToDrop(record: DeviceRecord, drop: Boolean, removed: DeviceSaved): String? =
	record.credential?.takeIf { drop && removed is DeviceSaved.Stored }

/** On means the lens is covered. */
internal fun cameraPrivacyLine(state: String): String = when (state) {
	Protocol.Wire.DeviceState.ON -> "Lens covered"
	Protocol.Wire.DeviceState.OFF -> "Watching"
	else -> "Not read"
}

internal fun DevicesView.detailOf(id: String): DeviceDetail? {
	val plug = devices[id] ?: return null
	val schedule = plug.schedule.held ?: return null
	return DeviceDetail(schedule, plug.settings.held, plug.settings.readAt)
}

internal fun DevicesView.busy(id: String): Boolean = work[id]?.busy == true

internal fun DevicesView.saidOf(id: String): String? = work[id]?.said

internal fun DevicesView.editOf(id: String): ScheduleEdit? = devices[id]?.schedule?.edit

internal fun DeviceLive?.switchOn(): Boolean = knownOn() == true

internal fun DeviceLive?.knownOn(): Boolean? = this?.pending ?: when (this?.state) {
	Protocol.Wire.DeviceState.ON -> true
	Protocol.Wire.DeviceState.OFF -> false
	else -> null
}

internal sealed interface PowerSlot {
	data class Switch(val on: Boolean) : PowerSlot

	data object Reading : PowerSlot

	/** The state is unknown. */
	data object Hidden : PowerSlot
}

internal fun powerSlot(live: DeviceLive?): PowerSlot =
	live.knownOn()?.let(PowerSlot::Switch) ?: if (live == null) PowerSlot.Reading else PowerSlot.Hidden

internal fun DevicesView.alert(id: String): String? =
	saidOf(id) ?: liveOf(id)?.failed ?: devices[id]?.schedule?.failed?.takeIf { detailOf(id) == null }

internal fun DevicesView.detailRetry(id: String): Boolean = detailOf(id) == null && devices[id]?.schedule?.failed != null

internal fun DevicesView.scheduleBase(id: String): DeviceSchedule? = editOf(id)?.base ?: devices[id]?.schedule?.held

internal fun DevicesView.scheduleDraft(id: String): ScheduleDraft? =
	editOf(id)?.draft ?: devices[id]?.schedule?.held?.let(::scheduleDraftOf)

internal fun DevicesView.scheduleSavable(id: String): Boolean {
	val draft = editOf(id)?.draft ?: return false
	val held = devices[id]?.schedule?.held ?: return false
	return !busy(id) && draft.savable && draft != scheduleDraftOf(held)
}

/** Everything the last scan found, once the list says what is paired. */
internal fun DevicesView.scanned(): List<DeviceCandidate>? {
	val found = scan as? ScanView.Found ?: return null
	return found.candidates.takeIf { list is DeviceListView.Listed }
}

internal fun DevicesView.addable(): List<DeviceCandidate>? {
	val found = scanned() ?: return null
	return unpaired(found, (list as? DeviceListView.Listed)?.records.orEmpty())
}

internal fun DevicesView.paired(mac: String): Boolean = deviceRecord(this, mac) != null

internal fun pairedAcross(views: Collection<DevicesView>): Set<String> =
	views.flatMap { (it.list as? DeviceListView.Listed)?.records.orEmpty() }.map { it.id }.toSet()

internal fun DeviceSaved.keepsDraft(): Boolean =
	this is DeviceSaved.Unanswered || (this is DeviceSaved.Refused && code != Protocol.Wire.DeviceRefusalCode.STALE)
