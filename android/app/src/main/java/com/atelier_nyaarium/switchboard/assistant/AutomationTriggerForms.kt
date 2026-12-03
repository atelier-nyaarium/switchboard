package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.atelier_nyaarium.switchboard.ClockPickerDialog
import com.atelier_nyaarium.switchboard.EXACT_KEYBOARD
import com.atelier_nyaarium.switchboard.PickMenu
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.proto.AssistantSource
import com.atelier_nyaarium.switchboard.proto.AutomationCondition
import com.atelier_nyaarium.switchboard.proto.AutomationConditionServes
import com.atelier_nyaarium.switchboard.proto.ConsoleAutomationPreviewResult

internal val NUMBER_KEYS = KeyboardOptions(keyboardType = KeyboardType.Decimal)
private val COUNT_KEYS = KeyboardOptions(keyboardType = KeyboardType.Number)

/** Mutually exclusive choices. */
@Composable
internal fun <T> ChoiceRow(choices: List<T>, picked: T?, labelOf: (T) -> String, enabledOf: (T) -> Boolean, onPick: (T) -> Unit) {
	SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
		choices.forEachIndexed { index, choice ->
			SegmentedButton(
				selected = choice == picked,
				onClick = hapticClick { onPick(choice) },
				enabled = enabledOf(choice),
				shape = SegmentedButtonDefaults.itemShape(index = index, count = choices.size),
				icon = {},
			) { Text(labelOf(choice), maxLines = 1) }
		}
	}
}

@Composable
internal fun IssueLine(line: String?) {
	line?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
}

@Composable
internal fun CardIssueLine(issue: CardIssue?) {
	val held = issue ?: return
	val color = if (drawsAsError(held.level)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
	Text(held.text, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
internal fun TriggerSection(
	draft: AutomationDraft,
	offer: AutomationOffer,
	sources: List<AssistantSource>,
	fields: SourceFields,
	zone: String,
	enabled: Boolean,
	read: PreviewRead,
	edit: ((AutomationDraft) -> AutomationDraft) -> Unit,
) {
	val firstSource = sources.firstOrNull { it.triggers }?.id
	ChoiceRow(
		choices = TriggerChoice.entries,
		picked = choiceOf(draft.trigger),
		labelOf = { it.label },
		enabledOf = { enabled && offersChoice(offer, it, firstSource != null) },
		onPick = { choice -> edit { it.swapped(choice.kinds) { freshTrigger(choice, offer, firstSource, zone) } } },
	)
	when (val trigger = draft.trigger) {
		is TriggerDraft.Event -> EventForm(draft, offer, sources, fields, enabled, read, edit)
		is TriggerDraft.Crossing -> CrossingForm(trigger, offer, draft.display, enabled, edit)
		is TriggerDraft.Expression -> ExpressionForm(trigger, offer, enabled, read, edit)
		is TriggerDraft.Time, is TriggerDraft.Interval -> ClockForm(trigger, offer, zone, enabled, edit)
	}
	IssueLine(triggerHint(draft.trigger, offer).takeUnless { draft.trigger is TriggerDraft.Event })
}

@Composable
private fun EventForm(
	draft: AutomationDraft,
	offer: AutomationOffer,
	sources: List<AssistantSource>,
	fields: SourceFields,
	enabled: Boolean,
	read: PreviewRead,
	edit: ((AutomationDraft) -> AutomationDraft) -> Unit,
) {
	PickMenu(
		label = "Source",
		choices = sourceChoices(sources, draft.source),
		picked = draft.source.takeIf { it.isNotBlank() },
		labelOf = { id -> sources.find { it.id == id }?.label ?: id },
		onPick = { id -> if (id != draft.source) edit { it.withSource(id) } },
		trailingOf = { id -> "not offered".takeUnless { sources.any { it.id == id && it.triggers } } },
		enabled = enabled,
	)
	val served = offer.conditions
	draft.conditionDrafts.forEachIndexed { index, held ->
		key(held.key) { ConditionRow(index, held, fields, served, enabled, edit) }
	}
	if (draft.conditions.size < MAX_CONDITIONS && fields.ruleFields.isNotEmpty()) {
		TextButton(onClick = hapticClick { edit { it.withCondition(fields) } }, enabled = enabled) {
			Text("+ Add condition")
		}
	}
	(draft.trigger as? TriggerDraft.Event)?.let { event ->
		GateRows(event.gate, offer, enabled, hold = false) { change -> edit { it.withGate(change) } }
		IssueLine(eventTimesIssue(event))
	}
	var open by rememberSaveable(draft.id) { mutableStateOf(false) }
	MatchesFold(read.answer, read.failed, open) { open = !open }
}

@Composable
private fun ConditionRow(
	index: Int,
	held: ConditionDraft,
	fields: SourceFields,
	served: AutomationConditionServes,
	enabled: Boolean,
	edit: ((AutomationDraft) -> AutomationDraft) -> Unit,
) {
	val (key, condition) = held
	if (index > 0) {
		Text("and", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
	}
	val values = valuesOf(condition)
	Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
		Box(Modifier.weight(1f)) {
			PickMenu(
				label = "Field",
				choices = fields.ruleFields,
				picked = condition.field,
				labelOf = fields::fieldLabelOf,
				onPick = { field -> edit { it.withField(key, field, fields) } },
				enabled = enabled,
			)
		}
		Box(Modifier.weight(0.8f)) {
			PickMenu(
				label = "Operator",
				choices = fields.operatorsFor(condition, served),
				picked = condition.operator,
				labelOf = { operatorLabel(it, values.size) },
				onPick = { operator -> edit { it.changed(key, operator = { operator }) } },
				enabled = enabled,
			)
		}
		IconButton(onClick = hapticClick { edit { it.withoutCondition(key) } }, enabled = enabled) {
			Icon(Icons.Default.Close, contentDescription = "Remove condition")
		}
	}
	ValueChips(values, { value -> fields.valueLabelOf(condition.field, value) }, enabled) { value ->
		edit { it.changed(key, values = { listed -> listed - value }) }
	}
	when (val add = valueAddOf(condition, fields, served)) {
		ValueAdd.Full -> Unit
		ValueAdd.Type -> ValueEntry(condition, served, enabled) { typed ->
			edit { it.changed(key, values = { listed -> listed + typed }) }
		}
		is ValueAdd.Pick -> PickMenu(
			label = if (values.isEmpty()) "Value" else "Add value",
			choices = add.choices,
			picked = null,
			labelOf = { value -> fields.valueLabelOf(condition.field, value) },
			onPick = { value -> edit { it.changed(key, values = { listed -> listed + value }) } },
			enabled = enabled,
		)
	}
	CardIssueLine(fields.issueOf(condition))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ValueChips(values: List<String>, labelOf: (String) -> String, enabled: Boolean, onRemove: (String) -> Unit) {
	if (values.isEmpty()) return
	FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
		for (value in values) ValueChip(labelOf(value), enabled) { onRemove(value) }
	}
}

/** Whole chip removes: 48dp target. */
@Composable
internal fun ValueChip(label: String, enabled: Boolean, tone: Color? = null, onRemove: () -> Unit) {
	InputChip(
		selected = false,
		onClick = hapticClick(onRemove),
		enabled = enabled,
		label = { Text(label, maxLines = 1, color = tone ?: Color.Unspecified) },
		border = tone?.let { BorderStroke(1.dp, it) } ?: InputChipDefaults.inputChipBorder(enabled = enabled, selected = false),
		trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Remove $label", Modifier.size(InputChipDefaults.IconSize)) },
	)
}

@Composable
internal fun AddChip(enabled: Boolean, onClick: () -> Unit) {
	InputChip(
		selected = false,
		onClick = hapticClick(onClick),
		enabled = enabled,
		label = { Text("+") },
		border = InputChipDefaults.inputChipBorder(enabled = enabled, selected = false),
	)
}

@Composable
private fun ValueEntry(
	condition: AutomationCondition,
	served: AutomationConditionServes,
	enabled: Boolean,
	onAdd: (String) -> Unit,
) {
	var typed by rememberSaveable { mutableStateOf("") }
	val addable = valueAddable(condition, typed, served)
	val add = {
		if (addable) {
			onAdd(typed)
			typed = ""
		}
	}
	Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
		OutlinedTextField(
			value = typed,
			onValueChange = { typed = it },
			label = { Text(if (valuesOf(condition).isEmpty()) "Value" else "Add value") },
			singleLine = true,
			keyboardOptions = EXACT_KEYBOARD.copy(imeAction = ImeAction.Done),
			keyboardActions = KeyboardActions(onDone = { add() }),
			enabled = enabled,
			modifier = Modifier.weight(1f),
		)
		TextButton(onClick = hapticClick(add), enabled = enabled && addable) { Text("Add") }
	}
	IssueLine(valueRefusal(condition, typed, served))
}

@Composable
private fun CrossingForm(
	trigger: TriggerDraft.Crossing,
	offer: AutomationOffer,
	display: String?,
	enabled: Boolean,
	edit: ((AutomationDraft) -> AutomationDraft) -> Unit,
) {
	val number = offer.number(trigger.device, trigger.measure)
	val suffix = crossingSuffix(trigger.unit, number?.unit, display).trim()
	PickMenu(
		label = "Reading",
		choices = offer.numbers,
		picked = number,
		labelOf = { it.label },
		onPick = { picked -> edit { it.onCrossing { held -> held.picked(picked, offer, display) } } },
		enabled = enabled,
	)
	val onGate: ((GateDraft) -> GateDraft) -> Unit = { change -> edit { it.withGate(change) } }
	BandFields(trigger.band, suffix, enabled, { change -> edit { it.withBand(change) } }) {
		HoldField(trigger.gate, offer, enabled, onGate, Modifier.weight(1f))
	}
	GateRows(trigger.gate, offer, enabled, hold = false, onGate = onGate)
}

@Composable
private fun ExpressionForm(
	trigger: TriggerDraft.Expression,
	offer: AutomationOffer,
	enabled: Boolean,
	read: PreviewRead,
	edit: ((AutomationDraft) -> AutomationDraft) -> Unit,
) {
	val said = expressionSaidOf(trigger, read)
	ConditionField(trigger.source, "Expression", enabled, said is ExpressionSaid.Issue) {
		edit { it.copy(text = TextRef.TRIGGER_SOURCE) }
	}
	ExpressionSaidBlock(said)
	Text("Expression type", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
	ChoiceRow(
		choices = ExpressionType.entries,
		picked = trigger.type,
		labelOf = { it.label },
		enabledOf = { enabled },
		onPick = { type -> edit { it.onExpression { held -> held.copy(type = type) } } },
	)
	val onGate: ((GateDraft) -> GateDraft) -> Unit = { change -> edit { it.withGate(change) } }
	when (trigger.type) {
		ExpressionType.NUMBER -> BandFields(trigger.band, "", enabled, { change -> edit { it.withBand(change) } }) {
			HoldField(trigger.gate, offer, enabled, onGate, Modifier.weight(1f))
		}
		ExpressionType.BOOLEAN -> Unit
	}
	GateRows(trigger.gate, offer, enabled, hold = trigger.type == ExpressionType.BOOLEAN, onGate = onGate)
}

/** The value line, its mismatch, or the issue. */
@Composable
internal fun ExpressionSaidBlock(said: ExpressionSaid?) {
	val mono = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
	when (said) {
		null -> Unit
		is ExpressionSaid.Issue -> IssueLine(said.line)
		is ExpressionSaid.Value -> {
			val color = if (said.mismatch != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
			Text(said.line, style = mono, color = color)
			IssueLine(said.mismatch)
		}
	}
}

/** Direction, then threshold and dead zone beside `trailing`. */
@Composable
private fun BandFields(
	band: BandDraft,
	suffix: String,
	enabled: Boolean,
	onBand: ((BandDraft) -> BandDraft) -> Unit,
	trailing: @Composable RowScope.() -> Unit,
) {
	ChoiceRow(
		choices = DIRECTIONS,
		picked = DIRECTIONS.find { it.first == band.direction },
		labelOf = { it.second },
		enabledOf = { enabled },
		onPick = { picked -> onBand { it.copy(direction = picked.first) } },
	)
	Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		OutlinedTextField(
			value = band.threshold,
			onValueChange = { typed -> onBand { it.copy(threshold = typed) } },
			label = { Text("Threshold") },
			suffix = { Text(suffix) },
			singleLine = true,
			enabled = enabled,
			keyboardOptions = NUMBER_KEYS,
			modifier = Modifier.weight(1f),
		)
		OutlinedTextField(
			value = band.deadZone,
			onValueChange = { typed -> onBand { it.copy(deadZone = typed) } },
			label = { Text("Dead zone") },
			suffix = { Text(suffix) },
			singleLine = true,
			enabled = enabled,
			keyboardOptions = NUMBER_KEYS,
			modifier = Modifier.weight(1f),
		)
		trailing()
	}
}

@Composable
private fun MinutesField(value: String, label: String, enabled: Boolean, isError: Boolean, modifier: Modifier, onTyped: (String) -> Unit) {
	OutlinedTextField(
		value = value,
		onValueChange = { typed -> onTyped(minutesInput(typed)) },
		label = { Text(label) },
		placeholder = { Text("0") },
		suffix = { Text("min") },
		singleLine = true,
		enabled = enabled,
		isError = isError,
		keyboardOptions = NUMBER_KEYS,
		modifier = modifier,
	)
}

/** Drawn only where offered. */
@Composable
private fun HoldField(gate: GateDraft, offer: AutomationOffer, enabled: Boolean, onGate: ((GateDraft) -> GateDraft) -> Unit, modifier: Modifier) {
	if (!offer.offersHold) return
	MinutesField(gate.holdMin, "Hold", enabled, isError = false, modifier = modifier) { typed -> onGate { it.copy(holdMin = typed) } }
}

/** `hold` draws Hold alone first. */
@Composable
private fun GateRows(gate: GateDraft, offer: AutomationOffer, enabled: Boolean, hold: Boolean, onGate: ((GateDraft) -> GateDraft) -> Unit) {
	if (hold && offer.offersHold) {
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			HoldField(gate, offer, enabled, onGate, Modifier.weight(1f))
			Spacer(Modifier.weight(1f))
		}
	}
	HorizontalDivider()
	Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		MinutesField(gate.coolDownMin, "Cool-down", enabled, isError = false, modifier = Modifier.weight(1f)) { typed ->
			onGate { it.copy(coolDownMin = typed) }
		}
		if (offer.offersQuiet) {
			MinutesField(gate.quietMin, "Quiet period", enabled, isError = quietRefused(gate), modifier = Modifier.weight(1f)) { typed ->
				onGate { it.copy(quietMin = typed) }
			}
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClockForm(
	trigger: TriggerDraft,
	offer: AutomationOffer,
	zone: String,
	enabled: Boolean,
	edit: ((AutomationDraft) -> AutomationDraft) -> Unit,
) {
	val kinds = clockKinds(offer)
	if (kinds.size > 1) {
		ChoiceRow(
			choices = kinds,
			picked = trigger.kind,
			labelOf = { CLOCK_KINDS.getValue(it) },
			enabledOf = { enabled },
			onPick = { kind -> edit { it.swapped(setOf(kind)) { freshClock(kind, zone) } } },
		)
	}
	when (trigger) {
		is TriggerDraft.Time -> {
			var picking by remember { mutableStateOf(false) }
			Box {
				OutlinedTextField(
					value = trigger.time,
					onValueChange = {},
					readOnly = true,
					enabled = enabled,
					label = { Text("Time") },
					supportingText = { Text(trigger.zone) },
					modifier = Modifier.fillMaxWidth(),
				)
				Box(Modifier.matchParentSize().clickable(enabled = enabled, onClick = hapticClick { picking = true }))
			}
			FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
				WEEKDAY_LABELS.forEachIndexed { index, label ->
					val day = index + 1
					FilterChip(
						selected = day in trigger.weekdays,
						enabled = enabled,
						onClick = hapticClick {
							edit { it.onTime { held -> held.copy(weekdays = toggled(held.weekdays, day)) } }
						},
						label = { Text(label) },
					)
				}
			}
			if (picking) {
				ClockPickerDialog(
					time = trigger.time,
					onPick = { time ->
						edit { it.onTime { held -> held.copy(time = time) } }
						picking = false
					},
					onDismiss = { picking = false },
				)
			}
		}
		is TriggerDraft.Interval -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			OutlinedTextField(
				value = trigger.every,
				onValueChange = { typed -> edit { it.onInterval { held -> held.copy(every = typed) } } },
				label = { Text("Every") },
				singleLine = true,
				enabled = enabled,
				keyboardOptions = COUNT_KEYS,
				modifier = Modifier.weight(1f),
			)
			Box(Modifier.weight(1f)) {
				PickMenu(
					label = "Unit",
					choices = IntervalUnit.entries,
					picked = trigger.unit,
					labelOf = { it.label },
					onPick = { unit -> edit { it.onInterval { held -> held.copy(unit = unit) } } },
					enabled = enabled,
				)
			}
		}
		is TriggerDraft.Event, is TriggerDraft.Crossing, is TriggerDraft.Expression -> Unit
	}
}

@Composable
private fun MatchesFold(preview: ConsoleAutomationPreviewResult?, failed: Boolean, open: Boolean, onToggle: () -> Unit) {
	val dim = MaterialTheme.colorScheme.onSurfaceVariant
	if (failed) return
	val shown = preview ?: return
	val head = previewHead(shown) ?: return
	FoldRow(head, open, onToggle)
	if (open) {
		for (match in shown.matches) {
			Row(Modifier.fillMaxWidth().padding(start = 26.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				Text(match.title, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
				Text(agoText(match.at), style = MaterialTheme.typography.bodySmall, color = dim)
			}
		}
	}
}
