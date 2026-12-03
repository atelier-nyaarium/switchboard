package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.atelier_nyaarium.switchboard.AssistantRead
import com.atelier_nyaarium.switchboard.ChatRepository
import com.atelier_nyaarium.switchboard.ChatState
import com.atelier_nyaarium.switchboard.GatewayPickSheet
import com.atelier_nyaarium.switchboard.MCP_SERVER
import com.atelier_nyaarium.switchboard.addGroups
import com.atelier_nyaarium.switchboard.groupTitle
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.mcpGateways

@Composable
internal fun IntegrationAddPage(
	repo: ChatRepository,
	state: ChatState,
	home: String,
	onEntry: (String, String) -> Unit,
	/** Takes the chosen Gateway. */
	onMcp: (String) -> Unit,
	onBack: () -> Unit,
) {
	val read = state.gateways.assistantRead(home)
	var query by rememberSaveable(home) { mutableStateOf("") }
	val mcp = mcpGateways(state.gateways)
	var picking by remember { mutableStateOf(false) }
	LaunchedEffect(state.gateways.incarnations()) { repo.command { mcpOps.refreshAll() } }

	AssistantPageScaffold("Add", onBack) {
		val groups = when (read) {
			is AssistantRead.Answered -> addGroups(read.state.offered, query, mcp.isNotEmpty())
			AssistantRead.Reading, AssistantRead.Refused -> {
				UnreadLine(repo, read, home)
				return@AssistantPageScaffold
			}
		}
		OutlinedTextField(
			value = query,
			onValueChange = { query = it },
			placeholder = { Text("Search") },
			leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
			singleLine = true,
			modifier = Modifier.fillMaxWidth(),
		)
		groups.forEachIndexed { at, group ->
			if (at > 0) HorizontalDivider()
			Text(groupTitle(group.group), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
			for (entry in group.entries) EntryRow(entry.label) { onEntry(home, entry.id) }
			if (group.mcp) EntryRow(MCP_SERVER) { if (mcp.size > 1) picking = true else mcp.firstOrNull()?.let(onMcp) }
		}
	}
	if (picking) GatewayPickSheet(MCP_SERVER, mcp, onMcp) { picking = false }
}

@Composable
private fun EntryRow(label: String, onOpen: () -> Unit) {
	Row(
		Modifier.fillMaxWidth().clickable(onClick = hapticClick(onOpen)).padding(vertical = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
		Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
	}
}
