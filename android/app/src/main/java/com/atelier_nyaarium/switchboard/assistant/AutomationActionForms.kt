package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.atelier_nyaarium.switchboard.EXACT_KEYBOARD
import com.atelier_nyaarium.switchboard.PickMenu
import com.atelier_nyaarium.switchboard.ValueLineText
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.ActionParamKind

@Composable
internal fun ActionFields(
	key: String,
	action: ActionDraft,
	offer: AutomationOffer,
	devices: List<DeviceChoice>,
	paramKeys: Set<String>,
	enabled: Boolean,
	said: AutomationSaid?,
	/** Null asks nothing. */
	textRead: @Composable (String?) -> PreviewRead,
	asked: Boolean,
	edit: ((AutomationDraft) -> AutomationDraft) -> Unit,
	calls: CallTools,
	/** Variables in scope here. */
	variables: List<String>,
	/** Null: its row gives nothing. */
	result: String?,
) {
	val set: (String, String) -> Unit = { param, value -> edit { it.withAction(key) { held -> withValue(held, param, value) } } }
	val row = offer.action(action.kind)
	val pick: (ParamOffer, String) -> Unit = { param, value ->
		if (row != null) edit { it.withAction(key) { held -> withPicked(held, row, param, value) } }
	}
	when (action) {
		is ActionDraft.Filled -> for (field in actionFields(action, offer)) {
			val param = field.param
			val value = field.value
			if (param == null) {
				StrayValue(field, enabled) { edit { it.withAction(key) { held -> withoutValue(held, field.name) } } }
				continue
			}
			when (param.paramKind) {
				ActionParamKind.CHOICE -> ChoiceRow(
					choices = param.options,
					picked = param.options.find { it.value == value },
					labelOf = { it.label },
					enabledOf = { enabled },
					onPick = { picked -> set(param.name, picked.value) },
				)
				ActionParamKind.DEVICE -> PickMenu(
					label = param.label,
					choices = devices,
					picked = action.references[param.name]?.let { reference ->
						devices.firstOrNull { it.reference?.key == reference.key } ?: DeviceChoice(reference.key, "${reference.name} (parameter)", reference)
					} ?: devices.firstOrNull { it.reference == null && it.device == value },
					labelOf = { it.label },
					onPick = { picked -> edit { it.withAction(key) { held -> storeDeviceChoice(held, param.name, picked) } } },
					enabled = enabled,
				)
				ActionParamKind.TEXT -> TemplateField(
					label = param.label,
					value = value,
					multiline = param.lines,
					enabled = enabled,
					preview = textPreviewOf(value, asked, textRead(previewText(value).takeIf { asked })),
					refused = refusedPlaceholder(said, key, param.name, value),
					onOpen = { edit { it.copy(text = TextRef(key, param.name)) } },
				)
				ActionParamKind.WORD -> OutlinedTextField(
					value = value,
					onValueChange = { typed -> set(param.name, typed) },
					label = { Text(param.label) },
					singleLine = true,
					keyboardOptions = EXACT_KEYBOARD,
					enabled = enabled,
					modifier = Modifier.fillMaxWidth(),
				)
				ActionParamKind.CONNECTION -> ConnectionPick(param.label, value, offer, enabled) { pick(param, it) }
				ActionParamKind.TOOL -> ToolPick(param.label, connectionOf(action, offer), value, calls, enabled) { pick(param, it) }
				ActionParamKind.RECORD -> if (argsShown(action, offer, value)) {
					CallArgsBlock(param.label, callArgsView(toolSchemaOf(action, offer, calls), value), variables, enabled) { set(param.name, it) }
				}
				ActionParamKind.FUNCTION, ActionParamKind.ARGS, null -> Unit
			}
			IssueLine(refusedField(said, SaidAt.Card(key, param.name), value))
		}
		is ActionDraft.Unsupported -> Text(
			"This app cannot edit this action.",
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
		)
	}
	if (result != null) {
		VariableField(result, "Result", enabled) { typed -> edit { it.withResult(key, typed) } }
	}
	if (offer.confirms(action.kind)) {
		Text("Asks for confirmation when saved.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
	}
	IssueLine(actionWarning(action, offer))
}

/** A value its row no longer names. */
@Composable
private fun StrayValue(field: ParamView, enabled: Boolean, onClear: () -> Unit) {
	Row(verticalAlignment = Alignment.CenterVertically) {
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text("${field.name}: ${field.value}", style = MaterialTheme.typography.bodyMedium)
			Text("No longer a parameter of this action", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
		}
		TextButton(onClick = hapticClick(onClear), enabled = enabled) { Text("Clear") }
	}
}

/** Edited on its own page. */
@Composable
private fun TemplateField(
	label: String,
	value: String,
	multiline: Boolean,
	enabled: Boolean,
	preview: TextPreview,
	refused: AutomationSaid.Placeholder?,
	onOpen: () -> Unit,
) {
	Box {
		OutlinedTextField(
			value = value,
			onValueChange = {},
			readOnly = true,
			label = { Text(label) },
			singleLine = !multiline,
			minLines = if (multiline) 2 else 1,
			maxLines = if (multiline) 6 else 1,
			enabled = enabled,
			isError = refused != null || preview is TextPreview.Refused,
			modifier = Modifier.fillMaxWidth(),
		)
		Box(Modifier.matchParentSize().clickable(enabled = enabled, onClick = hapticClick(onOpen)))
	}
	TextPreviewBlock(value, preview, refused)
}

/** Gateway read or refusal. */
@Composable
internal fun TextPreviewBlock(value: String, preview: TextPreview, refused: AutomationSaid.Placeholder?) {
	val dim = MaterialTheme.colorScheme.onSurfaceVariant
	when (preview) {
		TextPreview.Plain, TextPreview.Asking, TextPreview.Unread -> Unit
		is TextPreview.Filled -> Card(Modifier.fillMaxWidth()) {
			Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
				Text("Preview", style = MaterialTheme.typography.labelSmall, color = dim)
				ValueLineText(preview.line, MaterialTheme.typography.bodyMedium, MaterialTheme.colorScheme.onSurface)
			}
		}
		is TextPreview.Refused -> IssueLine(placeholderLine(value, preview.line, preview.start, preview.end))
	}
	if (preview !is TextPreview.Refused) IssueLine(refused?.let { placeholderLine(value, it.line, it.start, it.end) })
}
