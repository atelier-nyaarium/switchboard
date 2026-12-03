package com.atelier_nyaarium.switchboard.assistant

import com.atelier_nyaarium.switchboard.GatewayList
import com.atelier_nyaarium.switchboard.ListEmpty
import com.atelier_nyaarium.switchboard.liveconsole.ConsoleTokenKind
import com.atelier_nyaarium.switchboard.liveconsole.lexConsole
import com.atelier_nyaarium.switchboard.oneGatewayLine
import com.atelier_nyaarium.switchboard.proto.AutomationRow
import com.atelier_nyaarium.switchboard.proto.AutomationTrigger

/** The rows one source's events trigger. */
internal fun triggeredBy(sourceId: String, rows: List<AutomationRow>): List<AutomationRow> =
	rows.filter { (it.automation.trigger as? AutomationTrigger.Event)?.source == sourceId }

/** Rows whose trigger reads this sensor. */
internal fun usedBy(deviceId: String, name: String, rows: List<AutomationRow>): List<AutomationRow> =
	rows.filter { readsSensor(it.automation.trigger, deviceId, name) }

/** By its id, or quoted id or name. */
internal fun readsSensor(trigger: AutomationTrigger, deviceId: String, name: String): Boolean = when (trigger) {
	is AutomationTrigger.Crossing -> trigger.device == deviceId
	is AutomationTrigger.Expression -> quotedIn(trigger.source).let { quoted -> deviceId.lowercase() in quoted || (name.isNotBlank() && name.lowercase() in quoted) }
	is AutomationTrigger.Event, is AutomationTrigger.Value, is AutomationTrigger.Time, is AutomationTrigger.Interval,
	is AutomationTrigger.Unknown -> false
}

/** Whole constant strings. */
private fun quotedIn(source: String): Set<String> =
	lexConsole(source).filter { it.kind == ConsoleTokenKind.STRING }.mapNotNull { it.value?.lowercase() }.toSet()

/** Rows, or why there are none. */
internal sealed interface UsedBy {
	data class Rows(val rows: List<AutomationRow>) : UsedBy

	data class Empty(val why: ListEmpty) : UsedBy
}

internal fun usesOf(gatewayId: String, list: GatewayList<AutomationRow>, pick: (List<AutomationRow>) -> List<AutomationRow>): UsedBy =
	when (list) {
		is GatewayList.Listed -> pick(list.rows).let { if (it.isEmpty()) UsedBy.Empty(ListEmpty.None) else UsedBy.Rows(it) }
		GatewayList.Unread -> UsedBy.Empty(ListEmpty.Reading)
		GatewayList.Unreachable -> UsedBy.Empty(ListEmpty.Unreachable)
		GatewayList.NotServed -> UsedBy.Empty(ListEmpty.NotServed(listOf(gatewayId)))
	}

/** Names automations left behind; an unread list gives no count. */
internal fun removeSensorLine(uses: UsedBy): String = when (uses) {
	is UsedBy.Rows -> when (uses.rows.size) {
		1 -> "Switchboard stops reading it. 1 automation uses it and will stop working."
		else -> "Switchboard stops reading it. ${uses.rows.size} automations use it and will stop working."
	}
	is UsedBy.Empty -> when (uses.why) {
		ListEmpty.None -> "Switchboard stops reading it."
		ListEmpty.NoRoster, ListEmpty.Reading, ListEmpty.Unreachable, is ListEmpty.NotServed, ListEmpty.NoGateway ->
			"Switchboard stops reading it. Any automation that uses it will stop working."
	}
}

/** Null while reading. */
internal fun sensorUsesLine(why: ListEmpty, thing: String = "sensor"): String? = when (why) {
	ListEmpty.Reading -> null
	ListEmpty.None -> "No automation uses this $thing."
	ListEmpty.NoRoster, ListEmpty.Unreachable, is ListEmpty.NotServed, ListEmpty.NoGateway -> oneGatewayLine(why, "automations")
}

internal fun usesLine(uses: UsedBy): String = when (uses) {
	is UsedBy.Rows -> usesText(uses.rows.size)
	is UsedBy.Empty -> when (uses.why) {
		ListEmpty.None -> usesText(0)
		ListEmpty.NoRoster, ListEmpty.Reading, ListEmpty.Unreachable, is ListEmpty.NotServed, ListEmpty.NoGateway ->
			oneGatewayLine(uses.why, "automations")
	}
}
