package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import com.atelier_nyaarium.switchboard.ArgField
import com.atelier_nyaarium.switchboard.ArgKind
import com.atelier_nyaarium.switchboard.EXACT_KEYBOARD
import com.atelier_nyaarium.switchboard.EXACT_TEXT_KEYBOARD
import com.atelier_nyaarium.switchboard.GATEWAY_UNREACHABLE
import com.atelier_nyaarium.switchboard.PickMenu
import com.atelier_nyaarium.switchboard.ToolsRead
import com.atelier_nyaarium.switchboard.describedText
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.mcpFailureLine
import com.atelier_nyaarium.switchboard.proto.McpTool
import com.atelier_nyaarium.switchboard.toolChoices
import com.atelier_nyaarium.switchboard.toolTags
import kotlinx.serialization.json.JsonElement

/** A connection's tools, read on demand. */
internal class CallTools(val read: (String) -> ToolsRead?, val ask: (String) -> Unit)

private val MONO = FontFamily.Monospace

@Composable
internal fun ConnectionPick(label: String, value: String, offer: AutomationOffer, enabled: Boolean, onPick: (String) -> Unit) {
	val connections = offer.connections.orEmpty()
	val held = connections.find { it.id == value } ?: value.takeIf { it.isNotBlank() }?.let { CallConnection(it, it) }
	PickMenu(
		label = label,
		choices = listOfNotNull(held.takeIf { it !in connections }) + connections,
		picked = held,
		labelOf = { it.name },
		onPick = { onPick(it.id) },
		enabled = enabled,
	)
}

@Composable
internal fun ToolMenu(
	label: String,
	tools: List<McpTool>,
	value: String,
	enabled: Boolean = true,
	enabledOf: (McpTool) -> Boolean = { true },
	onPick: (String) -> Unit,
) {
	val choices = toolChoices(tools, value)
	val picked = choices.find { it.name == value }
	PickMenu(
		label = label,
		choices = choices,
		picked = picked,
		labelOf = { it.name },
		onPick = { onPick(it.name) },
		trailingOf = { toolTags(it).joinToString(" ").ifEmpty { null } },
		underOf = { describedText(it.description, open = false) },
		enabled = enabled,
		enabledOf = enabledOf,
	)
	ServerDescription(picked?.description)
}

/** The server's own words; tap expands. */
@Composable
internal fun ServerDescription(text: String?, lines: Int = 3) {
	var open by remember(text) { mutableStateOf(false) }
	val shown = describedText(text, open) ?: return
	Text(
		shown,
		Modifier.fillMaxWidth().clickable(onClick = hapticClick { open = !open }),
		style = MaterialTheme.typography.bodySmall,
		color = MaterialTheme.colorScheme.onSurfaceVariant,
		maxLines = if (open) Int.MAX_VALUE else lines,
		overflow = TextOverflow.Ellipsis,
	)
}

@Composable
internal fun ToolPick(label: String, connection: String, value: String, calls: CallTools, enabled: Boolean, onPick: (String) -> Unit) {
	LaunchedEffect(connection) { if (connection.isNotBlank()) calls.ask(connection) }
	val read = calls.read(connection)
	val tools = toolsOf(read)
	ToolMenu(label, tools, value, enabled && connection.isNotBlank(), onPick = onPick)
	when (read) {
		ToolsRead.Unreachable -> IssueLine(GATEWAY_UNREACHABLE)
		is ToolsRead.Read -> IssueLine(read.failure?.let(::mcpFailureLine))
		ToolsRead.Reading, null -> Unit
	}
}

/** Null until its tool is read. */
internal fun toolSchemaOf(action: ActionDraft.Filled, offer: AutomationOffer, calls: CallTools): JsonElement? =
	toolsOf(calls.read(connectionOf(action, offer))).find { it.name == toolOf(action, offer) }?.inputSchema

/** Empty until read. */
internal fun toolsOf(read: ToolsRead?): List<McpTool> = when (read) {
	is ToolsRead.Read -> read.tools
	ToolsRead.Reading, ToolsRead.Unreachable, null -> emptyList()
}

@Composable
internal fun CallArgsBlock(
	label: String,
	view: CallArgsView,
	variables: List<String>,
	enabled: Boolean,
	onSource: (String) -> Unit,
) {
	when (view) {
		is CallArgsView.Whole -> ExpressionField(label, view.source, enabled, onSource)
		is CallArgsView.Fields -> {
			if (view.fields.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelLarge)
			for (field in view.fields) {
				val arg = view.args[field.name]
				CallArgRow(field, arg, variables, enabled) { next -> onSource(withCallArg(view, field.name, next)) }
				IssueLine(callArgIssue(field, arg))
				ServerDescription(field.description)
			}
		}
	}
}

@Composable
private fun CallArgRow(field: ArgField, arg: FunctionArg?, variables: List<String>, enabled: Boolean, onChange: (FunctionArg?) -> Unit) {
	val read = arg as? FunctionArg.Read ?: FunctionArg.Read("").takeIf { field.kind == ArgKind.Raw }
	Row(verticalAlignment = Alignment.CenterVertically) {
		Box(Modifier.weight(1f)) {
			when {
				read != null -> ExpressionField(field.label, read.expression, enabled) { onChange(FunctionArg.Read(it)) }
				else -> TypedArg(field, (arg as? FunctionArg.Typed)?.text.orEmpty(), enabled) { onChange(FunctionArg.Typed(it)) }
			}
		}
		if (arg is FunctionArg.Read) {
			IconButton(onClick = hapticClick { onChange(null) }, enabled = enabled) { Icon(Icons.Default.Close, contentDescription = "Clear") }
		} else {
			VariableMenu(variables, enabled) { onChange(FunctionArg.Read(it)) }
		}
	}
}

@Composable
private fun TypedArg(field: ArgField, text: String, enabled: Boolean, onTyped: (String) -> Unit) {
	when (val kind = field.kind) {
		is ArgKind.Choice -> PickMenu(
			label = field.label,
			choices = kind.options.map { it.toString() } + listOfNotNull("".takeUnless { field.required }),
			picked = text.takeIf { it.isNotEmpty() },
			labelOf = { it.ifEmpty { "None" } },
			onPick = onTyped,
			enabled = enabled,
		)
		ArgKind.Text, ArgKind.Integer, ArgKind.Number, ArgKind.Raw -> OutlinedTextField(
			value = text,
			onValueChange = onTyped,
			label = { Text(field.label) },
			singleLine = true,
			keyboardOptions = if (kind == ArgKind.Text) EXACT_KEYBOARD else NUMBER_KEYS,
			enabled = enabled,
			modifier = Modifier.fillMaxWidth(),
		)
	}
}

@Composable
private fun ExpressionField(label: String, source: String, enabled: Boolean, onChange: (String) -> Unit) {
	OutlinedTextField(
		value = source,
		onValueChange = onChange,
		label = { Text(label) },
		textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MONO),
		keyboardOptions = EXACT_TEXT_KEYBOARD,
		enabled = enabled,
		modifier = Modifier.fillMaxWidth(),
	)
}
