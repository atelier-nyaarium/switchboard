package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.atelier_nyaarium.switchboard.AutomationDraftKey
import com.atelier_nyaarium.switchboard.ValueLineText
import com.atelier_nyaarium.switchboard.ChatRepository
import com.atelier_nyaarium.switchboard.ChatState
import com.atelier_nyaarium.switchboard.ConfirmDialog
import com.atelier_nyaarium.switchboard.McpView
import com.atelier_nyaarium.switchboard.MenuAction
import com.atelier_nyaarium.switchboard.RemoveMenu
import com.atelier_nyaarium.switchboard.ResultRead
import com.atelier_nyaarium.switchboard.ShownEditor
import com.atelier_nyaarium.switchboard.TREE_ROOT
import com.atelier_nyaarium.switchboard.TreeRow
import com.atelier_nyaarium.switchboard.TreeStep
import com.atelier_nyaarium.switchboard.WatchKey
import com.atelier_nyaarium.switchboard.copyToClipboard
import com.atelier_nyaarium.switchboard.editStanding
import com.atelier_nyaarium.switchboard.foundRow
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.landedLine
import com.atelier_nyaarium.switchboard.moreOfTree
import com.atelier_nyaarium.switchboard.removeWatchLine
import com.atelier_nyaarium.switchboard.toggledTree
import com.atelier_nyaarium.switchboard.treeRows
import com.atelier_nyaarium.switchboard.triggerStart
import com.atelier_nyaarium.switchboard.waitingLine
import com.atelier_nyaarium.switchboard.watchExpression
import com.atelier_nyaarium.switchboard.watchFailureLine
import kotlinx.serialization.json.JsonElement

@Composable
internal fun McpWatchPage(repo: ChatRepository, state: ChatState, gatewayId: String, watchId: String, onBack: () -> Unit) {
	val views by repo.mcpOps.views.collectAsState()
	val view = views[gatewayId] ?: McpView()
	val lookup = state.gateways.mcpWatchOn(gatewayId, watchId)
	val row = foundRow(lookup)
	val read = view.results[watchId] ?: ResultRead(reading = true)
	val busy = view.work[watchId]?.busy == true
	var removing by remember { mutableStateOf(false) }
	var picked by remember(watchId) { mutableStateOf<List<TreeStep>?>(null) }
	// Edits drop the result.
	LaunchedEffect(gatewayId, watchId, row?.revision, state.gateways.entry(gatewayId)?.incarnation) {
		repo.command { mcpOps.readWatch(gatewayId, watchId, poll = false) }
	}

	AssistantPageScaffold(
		row?.watch?.name ?: "Watch",
		onBack,
		actions = {
			if (row != null) {
				val edit = MenuAction("Edit", !busy) {
					repo.editors.show(ShownEditor.Watch(WatchKey(gatewayId, row.watch.connection, watchId)))
				}
				RemoveMenu("Remove watch", enabled = !busy, actions = listOf(edit)) { removing = true }
			}
		},
	) {
		if (row == null) {
			waitingLine(editStanding(lookup))?.let { Text(it, style = MaterialTheme.typography.bodyLarge) } ?: CircularProgressIndicator()
			return@AssistantPageScaffold
		}
		val dim = MaterialTheme.colorScheme.onSurfaceVariant
		Text("${row.watch.tool} · $gatewayId", style = MaterialTheme.typography.bodySmall, color = dim)
		IssueLine(view.work[watchId]?.said)
		IssueLine(watchFailureLine(row, ::agoText))
		Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
			Column(Modifier.weight(1f)) {
				Text("Result", style = MaterialTheme.typography.labelLarge)
				Text(landedLine(row, ::agoText), style = MaterialTheme.typography.bodySmall, color = dim)
			}
			OutlinedButton(
				onClick = hapticClick { repo.command { mcpOps.readWatch(gatewayId, watchId, poll = true) } },
				enabled = !read.reading,
			) { if (read.reading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Poll now") }
		}
		IssueLine(read.said)
		read.result?.let { ResultTree(it) { path -> picked = path } }
		HorizontalDivider()
		UsesSection(repo, state, gatewayId, "watch", null) { rows -> rows.filter { it.id in row.users } }
	}
	val path = picked
	val result = read.result
	if (path != null && row != null && result != null) {
		ExpressionSheet(repo, state, gatewayId, watchExpression(row.watch.name, result, path), result, path) { picked = null }
	}
	if (removing && row != null) {
		ConfirmDialog(
			title = "Remove ${row.watch.name}?",
			body = removeWatchLine(row.users.size),
			confirmText = "Remove",
			onConfirm = {
				removing = false
				repo.command { if (mcpOps.removeWatch(gatewayId, row)) automationOps.refresh(gatewayId) }
			},
			onDismiss = { removing = false },
		)
	}
}

@Composable
private fun ResultTree(result: JsonElement, onPick: (List<TreeStep>) -> Unit) {
	var open by remember { mutableStateOf(TREE_ROOT) }
	val rows = remember(result, open) { treeRows(result, open) }
	Column(Modifier.fillMaxWidth()) {
		for (row in rows) {
			Row(Modifier.fillMaxWidth().padding(start = (row.path.size * 12).dp), verticalAlignment = Alignment.CenterVertically) {
				when (row) {
					is TreeRow.Value -> ValueRow(row, onToggle = { open = toggledTree(open, row.path) }, onPick = { onPick(row.path) })
					is TreeRow.More -> TextButton(onClick = hapticClick { open = moreOfTree(open, row.path) }) { Text("${row.left} more") }
				}
			}
		}
	}
}

@Composable
private fun RowScope.ValueRow(row: TreeRow.Value, onToggle: () -> Unit, onPick: () -> Unit) {
	val open = row.open
	if (open == null) {
		Spacer(Modifier.size(32.dp))
	} else {
		IconButton(onClick = hapticClick(onToggle), modifier = Modifier.size(32.dp)) {
			Icon(
				if (open) Icons.Default.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight,
				contentDescription = if (open) "Collapse" else "Expand",
				modifier = Modifier.size(18.dp),
			)
		}
	}
	Row(
		Modifier.weight(1f).clickable(onClick = hapticClick(onPick)).padding(vertical = 6.dp),
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		val mono = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
		row.label?.let { Text(it, style = mono, color = MaterialTheme.colorScheme.primary) }
		ValueLineText(row.line, mono, MaterialTheme.colorScheme.onSurface, maxLines = 1)
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpressionSheet(
	repo: ChatRepository,
	state: ChatState,
	gatewayId: String,
	source: String,
	result: JsonElement,
	path: List<TreeStep>,
	onDismiss: () -> Unit,
) {
	val context = LocalContext.current
	val start = triggerStart(source, result, path)?.let { AutomationSlot.New(expression = it) }
	ModalBottomSheet(onDismissRequest = onDismiss) {
		Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
			Text(source, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				OutlinedButton(
					onClick = hapticClick {
						copyToClipboard(context, "expression", source)
						onDismiss()
					},
				) { Text("Copy") }
				if (start != null && offersNew(start, automationContext(state.gateways, state.assistantHome, gatewayId))) {
					OutlinedButton(
						onClick = hapticClick {
							onDismiss()
							repo.editors.show(ShownEditor.Automation(AutomationDraftKey(gatewayId, start)))
						},
					) { Text("New automation") }
				}
			}
		}
	}
}
