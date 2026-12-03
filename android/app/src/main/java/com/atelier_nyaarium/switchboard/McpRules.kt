package com.atelier_nyaarium.switchboard

import com.atelier_nyaarium.switchboard.proto.McpConnection
import com.atelier_nyaarium.switchboard.proto.McpConnectionRow
import com.atelier_nyaarium.switchboard.proto.McpTool
import com.atelier_nyaarium.switchboard.proto.McpWatchRow
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.vault.VaultEntryView
import com.atelier_nyaarium.switchboard.vault.grantableOn

internal const val MCP_SERVER = "MCP server"
private const val MCP_SERVICE = "mcp:"
private const val BLUETOOTH_SERVICE = "bluetooth"

internal fun freshMcpId(): String = java.util.UUID.randomUUID().toString()

internal data class ConnectionDraft(
	val name: String = "",
	val url: String = "",
	/** Null: no key. */
	val entryId: String? = null,
	val header: String = "Authorization",
	val scheme: String = "Bearer",
	/** Revision it began from. */
	val revision: Long = 0L,
) {
	fun same(other: ConnectionDraft): Boolean = copy(revision = 0L) == other.copy(revision = 0L)

	fun toConnection() = McpConnection(name = name.trim(), url = url.trim(), header = header.trim(), scheme = scheme.trim())
}

internal fun connectionDraftOf(row: McpConnectionRow): ConnectionDraft =
	row.connection.let { ConnectionDraft(it.name, it.url, row.entryId, it.header, it.scheme, row.revision) }

private fun storedDraft(row: McpConnectionRow?): ConnectionDraft = row?.let(::connectionDraftOf) ?: ConnectionDraft()

/** Unchanged drafts follow the row. */
internal fun connectionDraft(held: ConnectionDraft?, row: McpConnectionRow?): ConnectionDraft {
	val stored = storedDraft(row)
	return held?.takeUnless { it.same(stored) } ?: stored
}

internal fun connectionEdited(draft: ConnectionDraft, row: McpConnectionRow?): Boolean = !draft.same(storedDraft(row))

/** Blank is not refused. */
internal data class ConnectionIssues(val name: String?, val url: String?, val header: String?, val scheme: String?) {
	val none: Boolean get() = listOfNotNull(name, url, header, scheme).isEmpty()
}

private fun lengthIssue(text: String, max: Int): String? = "Max $max characters".takeIf { text.trim().length > max }

internal fun mcpNameIssue(name: String): String? = lengthIssue(name, Protocol.Wire.MCP_NAME_MAX)

private fun patternIssue(text: String, pattern: String): String? =
	pattern.removeSurrounding("^", "$").takeUnless { text.isBlank() || Regex(pattern).matches(text.trim()) }

internal fun connectionIssues(draft: ConnectionDraft) = ConnectionIssues(
	name = mcpNameIssue(draft.name),
	url = lengthIssue(draft.url, Protocol.Wire.MCP_URL_MAX),
	header = patternIssue(draft.header, Protocol.Wire.MCP_HEADER_PATTERN),
	scheme = patternIssue(draft.scheme, Protocol.Wire.MCP_SCHEME_PATTERN),
)

internal fun connectionSavable(draft: ConnectionDraft, row: McpConnectionRow?): Boolean =
	listOf(draft.name, draft.url, draft.header).all { it.isNotBlank() } && connectionIssues(draft).none && connectionEdited(draft, row)

internal data class KeyChoice(val entryId: String?, val label: String, val offered: Boolean = true)

/** None comes first. */
internal fun keyChoices(entries: List<VaultEntryView>, gatewayId: String, held: String?): List<KeyChoice> {
	val offered = entries.grantableOn(gatewayId).map { KeyChoice(it.id, it.title) }
	val kept = held?.takeIf { id -> offered.none { it.entryId == id } }
		?.let { id -> KeyChoice(id, entries.find { it.id == id }?.title ?: id, offered = false) }
	return listOf(KeyChoice(null, "None")) + listOfNotNull(kept) + offered
}

/** Reachable Gateways serving MCP. */
internal fun mcpGateways(registry: GatewayRegistry): List<String> =
	registry.gateways.listedGroups { it.mcpConnections }.map { it.gatewayId }.filter(registry::reachable)

/** Gateways holding connections. */
internal fun mcpServers(registry: GatewayRegistry): Map<String, List<McpConnectionRow>> =
	registry.gateways.listedGroups { it.mcpConnections }.filter { it.rows.isNotEmpty() }.associate { it.gatewayId to it.rows }

/** Null until tools arrive. */
internal fun connectionLine(row: McpConnectionRow): String? =
	row.failure?.let(::mcpFailureLine) ?: row.toolCount?.let { "$it ${plural(it, "tool")}" }

/** Null where none is served. */
internal fun describedText(text: String?, open: Boolean): String? = if (open) text?.trim()?.takeIf { it.isNotEmpty() } else oneLine(text)

internal fun toolTags(tool: McpTool): List<String> =
	listOfNotNull("readOnly".takeIf { tool.readOnly }, "destructive".takeIf { tool.destructive })

/** Null while unlisted. */
internal fun watchesOf(list: GatewayList<McpWatchRow>, connectionId: String): List<McpWatchRow>? = when (list) {
	is GatewayList.Listed -> list.rows.filter { it.watch.connection == connectionId }
	GatewayList.Unread, GatewayList.Unreachable, GatewayList.NotServed -> null
}

internal fun watchFailureLine(row: McpWatchRow, ago: (Long) -> String): String? {
	val failure = row.failure ?: return null
	return listOfNotNull(mcpFailureLine(failure), row.failingSince?.let { "started ${ago(it)}" }).joinToString(" · ")
}

internal fun landedLine(row: McpWatchRow, ago: (Long) -> String): String =
	listOfNotNull(row.at?.let(ago) ?: "Not read yet", "stale".takeIf { row.stale }).joinToString(" · ")

internal fun watchLine(row: McpWatchRow, ago: (Long) -> String): String = watchFailureLine(row, ago) ?: landedLine(row, ago)

internal fun removeWatchLine(users: Int): String? = when (users) {
	0 -> null
	1 -> "1 automation uses it."
	else -> "$users automations use it."
}

/** Each automation counts once. */
internal fun removeConnectionLine(watches: List<McpWatchRow>?): String? = when (watches?.size) {
	null -> "Its watches are removed too."
	0 -> null
	else -> {
		val users = watches.flatMap { it.users }.distinct().size
		val removed = if (watches.size == 1) "1 watch is removed too" else "${watches.size} watches are removed too"
		if (users == 0) "$removed." else "$removed, used by $users ${plural(users, "automation")}."
	}
}

/** A grant's service holder. */
internal fun serviceName(registry: GatewayRegistry, gatewayId: String, serviceId: String): String {
	if (serviceId == BLUETOOTH_SERVICE) return "Bluetooth restart"
	if (!serviceId.startsWith(MCP_SERVICE)) return "Service $serviceId"
	return foundRow(registry.mcpConnectionOn(gatewayId, serviceId.removePrefix(MCP_SERVICE)))?.connection?.name ?: "MCP connection"
}
