package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import com.atelier_nyaarium.switchboard.ArgField
import com.atelier_nyaarium.switchboard.ArgKind
import com.atelier_nyaarium.switchboard.ArgsForm
import com.atelier_nyaarium.switchboard.ChatRepository
import com.atelier_nyaarium.switchboard.ChatState
import com.atelier_nyaarium.switchboard.EXACT_KEYBOARD
import com.atelier_nyaarium.switchboard.EXACT_TEXT_KEYBOARD
import com.atelier_nyaarium.switchboard.EditStanding
import com.atelier_nyaarium.switchboard.EditorScaffold
import com.atelier_nyaarium.switchboard.EditorWaiting
import com.atelier_nyaarium.switchboard.McpView
import com.atelier_nyaarium.switchboard.MirroredDraft
import com.atelier_nyaarium.switchboard.PickMenu
import com.atelier_nyaarium.switchboard.WatchDraft
import com.atelier_nyaarium.switchboard.WatchKey
import com.atelier_nyaarium.switchboard.argIssue
import com.atelier_nyaarium.switchboard.argsSizeIssue
import com.atelier_nyaarium.switchboard.freshMcpId
import com.atelier_nyaarium.switchboard.intervalIssue
import com.atelier_nyaarium.switchboard.jsonIssue
import com.atelier_nyaarium.switchboard.mcpNameIssue
import com.atelier_nyaarium.switchboard.openingDraft
import com.atelier_nyaarium.switchboard.rememberEdit
import com.atelier_nyaarium.switchboard.toolChoices
import com.atelier_nyaarium.switchboard.toolTags
import com.atelier_nyaarium.switchboard.toolsFailureLine
import com.atelier_nyaarium.switchboard.toolsOf
import com.atelier_nyaarium.switchboard.watchDraftOf
import com.atelier_nyaarium.switchboard.watchForm
import com.atelier_nyaarium.switchboard.watchOf
import com.atelier_nyaarium.switchboard.watchStanding

private val MINUTE_KEYS = KeyboardOptions(keyboardType = KeyboardType.Number)

@Composable
internal fun McpWatchEditor(repo: ChatRepository, state: ChatState, key: WatchKey) {
	val edits = repo.mcpOps.edits
	val views by repo.mcpOps.views.collectAsState()
	val view = views[key.gatewayId] ?: McpView()
	val tools = view.toolsOf(key.connectionId)
	val lookup = key.id?.let { state.gateways.mcpWatchOn(key.gatewayId, it) }
	val standing = watchStanding(lookup, view.tools[key.connectionId])
	if (standing != EditStanding.READY) {
		LaunchedEffect(key) { repo.command { mcpOps.readTools(key.gatewayId, key.connectionId) } }
	}
	val fresh = remember(key, lookup, tools) { openingDraft(lookup, { WatchDraft(id = freshMcpId()) }) { watchDraftOf(it, tools) } }
	val title = if (key.id == null) "New watch" else "Edit watch"
	val open = rememberEdit(edits, key, standing, fresh) { EditorWaiting(title, it, edits::hide) } ?: return
	val session = open.session
	val typed = remember(key, open.opening) { MirroredDraft(session.draft) { next -> edits.edit(key, open.opening) { next } } }
	var draft by typed
	// Typed during its save.
	LaunchedEffect(session.busy) { if (!session.busy) edits.edit(key, open.opening) { draft } }

	EditorScaffold(
		title = title,
		saving = session.busy,
		canSave = watchOf(draft, key.connectionId, tools) != null,
		onSave = {
			edits.edit(key, open.opening) { draft }
			repo.command { mcpOps.commit(key, open.opening) }
		},
		onBack = { repo.editors.askLeave() },
		leaving = open.leaving,
	) {
		IssueLine(session.said?.reason)
		OutlinedTextField(
			value = draft.name,
			onValueChange = { draft = draft.copy(name = it) },
			label = { Text("Name") },
			isError = mcpNameIssue(draft.name) != null,
			supportingText = mcpNameIssue(draft.name)?.let { line -> { Text(line) } },
			singleLine = true,
			modifier = Modifier.fillMaxWidth(),
		)
		val choices = toolChoices(tools, draft.tool)
		PickMenu(
			label = "Tool",
			choices = choices,
			picked = choices.find { it.name == draft.tool },
			labelOf = { it.name },
			onPick = { draft = draft.withTool(it.name) },
			trailingOf = { toolTags(it).joinToString(" ").ifEmpty { null } },
			enabledOf = { it.readOnly },
		)
		IssueLine(view.toolsFailureLine(key.connectionId))
		if (draft.tool.isNotBlank()) {
			when (val form = watchForm(draft, tools)) {
				is ArgsForm.Fields -> {
					if (form.fields.isNotEmpty()) Text("Arguments", style = MaterialTheme.typography.labelLarge)
					for (field in form.fields) ArgEntry(field, draft) { draft = draft.withArg(field.name, it) }
				}
				ArgsForm.Raw -> JsonEntry("Arguments: JSON", draft.json.orEmpty(), jsonIssue(draft)) { draft = draft.copy(json = it) }
			}
			IssueLine(argsSizeIssue(draft, tools))
		}
		OutlinedTextField(
			value = draft.everyMin,
			onValueChange = { draft = draft.copy(everyMin = it) },
			label = { Text("Interval") },
			isError = intervalIssue(draft) != null,
			supportingText = intervalIssue(draft)?.let { line -> { Text(line) } },
			suffix = { Text("min") },
			singleLine = true,
			keyboardOptions = MINUTE_KEYS,
			modifier = Modifier.fillMaxWidth(),
		)
	}
}

@Composable
private fun ArgEntry(field: ArgField, draft: WatchDraft, onTyped: (String) -> Unit) {
	val text = draft.args[field.name].orEmpty()
	when (val kind = field.kind) {
		is ArgKind.Choice -> PickMenu(
			label = field.label,
			choices = kind.options.map { it.toString() } + listOfNotNull("".takeUnless { field.required }),
			picked = text.takeIf { it.isNotEmpty() },
			labelOf = { it.ifEmpty { "None" } },
			onPick = onTyped,
		)
		ArgKind.Raw -> JsonEntry(field.label, text, argIssue(field, draft), onTyped)
		ArgKind.Text, ArgKind.Integer, ArgKind.Number -> OutlinedTextField(
			value = text,
			onValueChange = onTyped,
			label = { Text(field.label) },
			singleLine = true,
			isError = argIssue(field, draft) != null,
			supportingText = argIssue(field, draft)?.let { line -> { Text(line) } },
			keyboardOptions = if (kind == ArgKind.Text) EXACT_KEYBOARD else NUMBER_KEYS,
			modifier = Modifier.fillMaxWidth(),
		)
	}
}

@Composable
private fun JsonEntry(label: String, text: String, issue: String?, onTyped: (String) -> Unit) {
	OutlinedTextField(
		value = text,
		onValueChange = onTyped,
		label = { Text(label) },
		isError = issue != null,
		supportingText = issue?.let { line -> { Text(line) } },
		keyboardOptions = EXACT_TEXT_KEYBOARD,
		textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
		modifier = Modifier.fillMaxWidth(),
	)
}
