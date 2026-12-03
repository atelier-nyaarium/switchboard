package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.atelier_nyaarium.switchboard.ChatRepository
import com.atelier_nyaarium.switchboard.ChatState
import com.atelier_nyaarium.switchboard.ConfirmDialog
import com.atelier_nyaarium.switchboard.EXACT_KEYBOARD
import com.atelier_nyaarium.switchboard.GATEWAY_UNREACHABLE
import com.atelier_nyaarium.switchboard.MCP_SERVER
import com.atelier_nyaarium.switchboard.McpView
import com.atelier_nyaarium.switchboard.MirroredDraft
import com.atelier_nyaarium.switchboard.PickMenu
import com.atelier_nyaarium.switchboard.RemoveMenu
import com.atelier_nyaarium.switchboard.ShellPage
import com.atelier_nyaarium.switchboard.ShownEditor
import com.atelier_nyaarium.switchboard.ToolsRead
import com.atelier_nyaarium.switchboard.WatchKey
import com.atelier_nyaarium.switchboard.connectionDraft
import com.atelier_nyaarium.switchboard.connectionDraftOf
import com.atelier_nyaarium.switchboard.connectionEdited
import com.atelier_nyaarium.switchboard.connectionIssues
import com.atelier_nyaarium.switchboard.connectionSavable
import com.atelier_nyaarium.switchboard.editStanding
import com.atelier_nyaarium.switchboard.foundRow
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.keyChoices
import com.atelier_nyaarium.switchboard.mcpFailureLine
import com.atelier_nyaarium.switchboard.proto.McpConnectionRow
import com.atelier_nyaarium.switchboard.proto.McpTool
import com.atelier_nyaarium.switchboard.removeConnectionLine
import com.atelier_nyaarium.switchboard.toolTags
import com.atelier_nyaarium.switchboard.waitingLine
import com.atelier_nyaarium.switchboard.watchLine
import com.atelier_nyaarium.switchboard.watchesOf

@Composable
internal fun McpConnectionPage(
	repo: ChatRepository,
	state: ChatState,
	page: ShellPage.Connection,
	onWatch: (String) -> Unit,
	onBack: () -> Unit,
) {
	val gatewayId = page.gatewayId
	val id = page.connectionId
	val views by repo.mcpOps.views.collectAsState()
	val view = views[gatewayId] ?: McpView()
	val lookup = state.gateways.mcpConnectionOn(gatewayId, id)
	val row = foundRow(lookup)
	val work = view.work[id]
	val busy = work?.busy == true
	var removing by remember { mutableStateOf(false) }
	val read = { repo.command { mcpOps.readTools(gatewayId, id) } }
	LaunchedEffect(page, state.gateways.entry(gatewayId)?.incarnation) { if (!page.fresh) read() }

	AssistantPageScaffold(
		row?.connection?.name ?: MCP_SERVER,
		onBack,
		actions = {
			if (row != null) {
				IconButton(onClick = hapticClick { read() }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
				RemoveMenu("Remove connection", enabled = !busy) { removing = true }
			}
		},
	) {
		if (row == null && !page.fresh) {
			waitingLine(editStanding(lookup))?.let { Text(it, style = MaterialTheme.typography.bodyLarge) } ?: CircularProgressIndicator()
			return@AssistantPageScaffold
		}
		Text(gatewayId, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
		row?.failure?.let { IssueLine(mcpFailureLine(it)) }
		ConnectionForm(repo, gatewayId, id, row, busy, work?.said)
		if (row == null) return@AssistantPageScaffold
		HorizontalDivider()
		Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
			Text("Watches", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
			TextButton(onClick = hapticClick { repo.editors.show(ShownEditor.Watch(WatchKey(gatewayId, id, null))) }) { Text("New watch") }
		}
		for (watch in watchesOf(state.gateways.listOn(gatewayId) { it.mcpWatches }, id).orEmpty()) {
			SourceRow(watch.watch.name, watchLine(watch, ::agoText), watch.failure != null) { onWatch(watch.id) }
		}
		HorizontalDivider()
		Text("Tools", style = MaterialTheme.typography.labelLarge)
		when (val tools = view.tools[id]) {
			null, ToolsRead.Reading -> CircularProgressIndicator()
			ToolsRead.Unreachable -> IssueLine(GATEWAY_UNREACHABLE)
			is ToolsRead.Read -> for (tool in tools.tools) ToolRow(tool)
		}
	}
	if (removing && row != null) {
		ConfirmDialog(
			title = "Remove ${row.connection.name}?",
			body = removeConnectionLine(watchesOf(state.gateways.listOn(gatewayId) { it.mcpWatches }, id)),
			confirmText = "Remove",
			onConfirm = {
				removing = false
				repo.command { if (mcpOps.removeConnection(gatewayId, row)) automationOps.refresh(gatewayId) }
			},
			onDismiss = { removing = false },
		)
	}
}

@Composable
private fun ConnectionForm(repo: ChatRepository, gatewayId: String, id: String, row: McpConnectionRow?, busy: Boolean, said: String?) {
	// A moved row reseeds.
	val typed = remember(gatewayId, id, row?.revision, row?.entryId) {
		MirroredDraft(connectionDraft(repo.mcpOps.view(gatewayId).drafts[id], row)) { next -> repo.mcpOps.editConnection(gatewayId, id, next) }
	}
	var draft by typed
	val vaultRevision by repo.vault.revision
	val keys = remember(vaultRevision, gatewayId, draft.entryId) { keyChoices(repo.vaultOps.views(), gatewayId, draft.entryId) }

	val issues = connectionIssues(draft)

	Field("Name", draft.name, issues.name, !busy) { draft = draft.copy(name = it) }
	Field("URL", draft.url, issues.url, !busy) { draft = draft.copy(url = it) }
	PickMenu(
		label = "API key",
		choices = keys,
		picked = keys.find { it.entryId == draft.entryId },
		labelOf = { it.label },
		onPick = { draft = draft.copy(entryId = it.entryId) },
		trailingOf = { if (it.offered) null else "not allowed on this Gateway" },
		enabled = !busy,
	)
	Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		Field("Header", draft.header, issues.header, !busy, Modifier.weight(1f)) { draft = draft.copy(header = it) }
		Field("Scheme", draft.scheme, issues.scheme, !busy, Modifier.weight(1f)) { draft = draft.copy(scheme = it) }
	}
	IssueLine(said)
	Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
		Button(
			onClick = hapticClick {
				val sent = draft
				repo.command { mcpOps.saveConnection(gatewayId, id, sent) }
			},
			enabled = !busy && connectionSavable(draft, row),
		) { Text(if (row == null) "Connect" else "Save") }
		if (row != null && connectionEdited(draft, row)) {
			TextButton(onClick = hapticClick { draft = connectionDraftOf(row) }, enabled = !busy) { Text("Discard") }
		}
		if (busy) CircularProgressIndicator()
	}
}

@Composable
private fun Field(
	label: String,
	value: String,
	issue: String?,
	enabled: Boolean,
	modifier: Modifier = Modifier.fillMaxWidth(),
	onTyped: (String) -> Unit,
) {
	OutlinedTextField(
		value = value,
		onValueChange = onTyped,
		label = { Text(label) },
		isError = issue != null,
		supportingText = issue?.let { line -> { Text(line) } },
		singleLine = true,
		enabled = enabled,
		keyboardOptions = EXACT_KEYBOARD,
		modifier = modifier,
	)
}

@Composable
private fun ToolRow(tool: McpTool) {
	Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
		Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
			Text(tool.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
			for (tag in toolTags(tool)) {
				Text(tag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
			}
		}
		ServerDescription(tool.description, lines = 1)
	}
}
