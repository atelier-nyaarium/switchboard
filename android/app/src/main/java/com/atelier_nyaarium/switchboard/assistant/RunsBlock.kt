package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.atelier_nyaarium.switchboard.EXACT_KEYBOARD
import com.atelier_nyaarium.switchboard.FUNCTION_CHANGED_LINE
import com.atelier_nyaarium.switchboard.PickMenu
import com.atelier_nyaarium.switchboard.REACHES_HEADER
import com.atelier_nyaarium.switchboard.UNIQUE_LINE
import com.atelier_nyaarium.switchboard.FUNCTION_UNLISTED
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.proto.Protocol.Wire.FunctionParamType
import com.atelier_nyaarium.switchboard.runsIssueLine
import com.atelier_nyaarium.switchboard.runsNoteLine
import com.atelier_nyaarium.switchboard.paramIssueLine
import com.atelier_nyaarium.switchboard.typeWordText
import com.atelier_nyaarium.switchboard.usedByLine

internal val FUNCTION_MARK = Char(0x0192).toString()

/** The mark, the name, a count when shared. */
@Composable
internal fun FunctionName(name: String, count: Int?) {
	Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
		Text(FUNCTION_MARK, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
		Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
		count?.let { Text("$it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
	}
}

/** The Runs block. */
@Composable
internal fun RunsBlock(
	draft: AutomationDraft,
	view: RunsView,
	offer: AutomationOffer,
	enabled: Boolean,
	edit: ((AutomationDraft) -> AutomationDraft) -> Unit,
	onReload: () -> Unit,
) {
	val dim = MaterialTheme.colorScheme.onSurfaceVariant
	var open by remember { mutableStateOf<String?>(null) }
	val table = paramTable(view)
	OutlinedCard(Modifier.fillMaxWidth()) {
		Column {
			Row(
				Modifier.fillMaxWidth().padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(FUNCTION_MARK, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
				if (view.unlisted) {
					Text(FUNCTION_UNLISTED, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = dim)
				} else {
					OutlinedTextField(
						value = view.name,
						onValueChange = { typed -> edit { it.withFunctionName(typed, offer.functions) } },
						placeholder = { Text("Name") },
						singleLine = true,
						enabled = enabled && view.nameEditable,
						modifier = Modifier.weight(1f),
					)
				}
				view.usedBy?.let { Text(usedByLine(it), style = MaterialTheme.typography.labelMedium, color = dim) }
				IconButton(onClick = hapticClick { edit { it.copy(picking = true) } }, enabled = enabled) {
					Icon(Icons.Default.ArrowDropDown, contentDescription = "Run another function")
				}
			}
			if (view.changed) {
				Column(Modifier.padding(horizontal = 14.dp)) {
					Text(FUNCTION_CHANGED_LINE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
					TextButton(onClick = hapticClick(onReload), enabled = enabled) { Text("Reload") }
				}
			}
			view.invalid?.let { Text(it, Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
			if (table.header) {
				HorizontalDivider()
				Row(
					Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Text("Parameter", Modifier.width(96.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
					Text(
						"Type",
						Modifier.width(104.dp),
						style = MaterialTheme.typography.labelSmall,
						color = MaterialTheme.colorScheme.outline,
						maxLines = 1,
						softWrap = false,
						overflow = TextOverflow.Ellipsis,
					)
					Text("Argument", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
				}
			}
			for (row in table.rows) {
				HorizontalDivider()
				when (row) {
					is ParamRow.Given -> Row(
						Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Text(row.name, Modifier.width(96.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
						Text(
							typeWordText(row.type),
							Modifier.width(104.dp),
							style = MaterialTheme.typography.bodySmall,
							color = dim,
							maxLines = 1,
							softWrap = false,
							overflow = TextOverflow.Ellipsis,
						)
						Text("from the trigger", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = dim, fontStyle = FontStyle.Italic)
					}
					is ParamRow.Param -> ParamRowView(row, offer, enabled, open == row.key, edit) {
						open = if (open == row.key) null else row.key
					}
				}
			}
			if (table.add) {
				HorizontalDivider()
				TextButton(
					onClick = hapticClick {
						val next = draft.plusFunctionParam()
						edit { _ -> next }
						open = addedParamKey(next)
					},
					enabled = enabled,
					modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
					contentPadding = PaddingValues(start = 14.dp, top = 6.dp, end = 12.dp, bottom = 6.dp),
				) { Text("+ Add parameter") }
			}
		}
	}
	if (view.makeUnique || view.unique) {
		OutlinedCard(Modifier.fillMaxWidth()) {
			Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
				if (view.unique) {
					Text(UNIQUE_LINE, style = MaterialTheme.typography.bodySmall, color = dim)
				} else {
					if (view.reachHeader) Text(REACHES_HEADER, style = MaterialTheme.typography.bodySmall, color = dim)
					for (sentence in view.reach) Text(sentence, style = MaterialTheme.typography.bodyMedium)
					TextButton(onClick = hapticClick { edit { it.madeUnique(offer) } }, enabled = enabled) { Text("Make unique") }
				}
			}
		}
	}
	view.issue?.let { Text(runsIssueLine(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
	for (issue in view.issues) CardIssueLine(issue)
}

/** One declared parameter row. */
@Composable
private fun ParamRowView(
	row: ParamRow.Param,
	offer: AutomationOffer,
	enabled: Boolean,
	open: Boolean,
	edit: ((AutomationDraft) -> AutomationDraft) -> Unit,
	onToggle: () -> Unit,
) {
	val dim = MaterialTheme.colorScheme.onSurfaceVariant
	val tint = if (open) Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)) else Modifier
	Column(Modifier.fillMaxWidth().then(tint)) {
		Row(
			Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Text(
				row.name,
				Modifier.width(96.dp).clickable(enabled = enabled, onClick = hapticClick(onToggle)),
				fontFamily = FontFamily.Monospace,
				style = MaterialTheme.typography.bodyMedium,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			Text(
				typeWordText(row.type),
				Modifier.width(104.dp).clickable(enabled = enabled, onClick = hapticClick(onToggle)),
				style = MaterialTheme.typography.bodySmall,
				color = dim,
				maxLines = 1,
				softWrap = false,
				overflow = TextOverflow.Ellipsis,
			)
			Box(Modifier.weight(1f)) {
				when (val arg = row.arg) {
					ParamArg.FromTrigger -> Text(
						"from the trigger",
						Modifier.fillMaxWidth(),
						style = MaterialTheme.typography.bodySmall,
						color = dim,
						fontStyle = FontStyle.Italic,
					)
					is ParamArg.Mismatch -> Text(
						"Trigger gives ${typeWordText(TypeWord.Given(arg.gets)).lowercase()}; needs ${arg.wants}.",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.error,
					)
					is ParamArg.Own -> when (row.param.type) {
						FunctionParamType.DEVICE.wire -> PickMenu(
							label = "Device",
							choices = offer.devices,
							picked = offer.devices.find { it.device == arg.text },
							labelOf = { it.name },
							onPick = { picked -> edit { it.withFunctionArg(row.key, picked.device) } },
							enabled = enabled,
							placeholder = "Pick a device",
						)
						else -> OutlinedTextField(
							value = arg.text,
							onValueChange = { typed -> edit { it.withFunctionArg(row.key, typed) } },
							singleLine = true,
							keyboardOptions = EXACT_KEYBOARD,
							enabled = enabled,
							modifier = Modifier.fillMaxWidth(),
						)
					}
				}
			}
		}
		if (open) {
			Row(
				Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, bottom = 8.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				OutlinedTextField(
					value = row.param.name,
					onValueChange = { typed -> edit { it.withFunctionParam(row.key, row.param.copy(name = typed)) } },
					placeholder = { Text("name") },
					singleLine = true,
					isError = row.line is ParamLine.Issue,
					enabled = enabled,
					modifier = Modifier.weight(1f),
				)
				Box(Modifier.width(130.dp)) {
					PickMenu(
						label = "Type",
						choices = FunctionParamType.entries,
						picked = FunctionParamType.entries.find { it.wire == row.param.type },
						labelOf = { functionParamTypeText(it.wire) },
						onPick = { type -> edit { it.withFunctionParam(row.key, row.param.copy(type = type.wire)) } },
						enabled = enabled,
					)
				}
				IconButton(onClick = hapticClick { edit { it.withoutFunctionParam(row.key) } }, enabled = enabled) {
					Icon(Icons.Default.Close, contentDescription = "Remove parameter")
				}
			}
		}
		when (val line = row.line) {
			null -> Unit
			is ParamLine.Issue -> Text(
				paramIssueLine(line.issue),
				Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.error,
			)
			is ParamLine.Note -> Text(
				runsNoteLine(line.note),
				Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.error,
			)
		}
		row.refused?.let {
			Text(
				it,
				Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.error,
			)
		}
	}
}

/** "Run a function": a fresh body, then what fits. */
@Composable
internal fun FunctionPicker(
	subtitle: String?,
	choices: List<PickerRow>,
	onBack: () -> Unit,
	onFresh: () -> Unit,
	onPick: (PickerRow) -> Unit,
) {
	AssistantPageScaffold("Run a function", onBack) {
		subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
		TextButton(onClick = hapticClick(onFresh)) { Text("+ New function") }
		HorizontalDivider()
		for (choice in choices) {
			val highlight = if (choice.current) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier
			Row(
				Modifier.fillMaxWidth().then(highlight).clickable(onClick = hapticClick { onPick(choice) }).padding(vertical = 8.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Text(FUNCTION_MARK, color = MaterialTheme.colorScheme.primary)
				Column(Modifier.weight(1f)) {
					Text(choice.function.function.name, style = MaterialTheme.typography.bodyLarge)
					Text(
						choice.signature.joinToString(", ", "(", ")") { (name, type) -> "$name: ${typeWordText(type)}" },
						style = MaterialTheme.typography.bodySmall,
						fontFamily = FontFamily.Monospace,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
					choice.invalid?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
				}
				Text(
					"${choice.count}",
					style = MaterialTheme.typography.labelMedium,
					color = if (choice.current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
				)
			}
		}
	}
}
