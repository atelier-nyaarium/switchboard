package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.atelier_nyaarium.switchboard.CodePalette
import com.atelier_nyaarium.switchboard.EXACT_TEXT_KEYBOARD
import com.atelier_nyaarium.switchboard.ValueLine
import com.atelier_nyaarium.switchboard.ValueLineText
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.liveconsole.AssistRows
import com.atelier_nyaarium.switchboard.liveconsole.CODE
import com.atelier_nyaarium.switchboard.liveconsole.VariableShape
import com.atelier_nyaarium.switchboard.liveconsole.paintedCode
import com.atelier_nyaarium.switchboard.proto.ConsoleDescription
import com.atelier_nyaarium.switchboard.proto.ConsoleIds

private val TEXT_STYLE = CODE.copy(fontSize = 15.sp, lineHeight = 22.sp)

private class CodeHighlight(
	private val mode: TextMode,
	private val entities: Set<String>,
	private val variables: Set<String>,
	private val issue: IntRange?,
) : VisualTransformation {
	override fun filter(text: AnnotatedString) =
		TransformedText(paintedCode(text.text, textPaint(mode, text.text, entities, variables), issue), OffsetMapping.Identity)
}

/** Writes through, so Back keeps it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextPageEditor(
	title: String,
	value: String,
	max: Int,
	variables: List<VariableHere>,
	mode: TextMode,
	/** Current refused span. */
	issueOf: (String) -> IntRange?,
	description: ConsoleDescription?,
	ids: ConsoleIds?,
	shapes: Map<String, VariableShape?>,
	enabled: Boolean,
	onChange: (String) -> Unit,
	onBack: () -> Unit,
	/** Content above editor. */
	above: @Composable () -> Unit = {},
	/** Cursor opens or moves here. */
	start: Int? = null,
	/** Cursor-specific variable shapes. */
	/** A new value moves again. */
	startKey: Int = 0,
	shapesAt: ((Int) -> Map<String, VariableShape?>)? = null,
	/** Gateway preview below. */
	below: @Composable (String) -> Unit,
) {
	var field by remember { mutableStateOf(TextFieldValue(value, TextRange((start ?: value.length).coerceIn(0, value.length)))) }
	val entities = remember(description) { description?.entities?.map { it.name }?.toSet().orEmpty() }
	val named = remember(variables) { variables.map { it.name }.toSet() }
	val assist = remember(field.text, field.selection, description, ids, shapes, shapesAt) {
		textAssist(mode, field.text, field.selection.start, description, ids, shapesAt?.invoke(field.selection.start) ?: shapes)
	}
	LaunchedEffect(start, startKey) { start?.let { at -> field = field.copy(selection = TextRange(at.coerceIn(0, field.text.length))) } }
	val issue = issueOf(field.text)
	val focus = remember { FocusRequester() }
	LaunchedEffect(Unit) { focus.requestFocus() }

	fun edit(next: TextFieldValue) {
		if (next.text != field.text) onChange(next.text)
		field = next
	}

	fun place(inserted: Pair<String, Int>) {
		edit(TextFieldValue(inserted.first, TextRange(inserted.second)))
		focus.requestFocus()
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text(title) },
				navigationIcon = {
					IconButton(onClick = hapticClick(onBack)) {
						Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
					}
				},
			)
		},
	) { padding ->
		Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
			Column(
				Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				above()
				BasicTextField(
					value = field,
					onValueChange = ::edit,
					enabled = enabled,
					textStyle = TEXT_STYLE,
					cursorBrush = SolidColor(Color(CodePalette.TEXT)),
					visualTransformation = remember(entities, named, issue) { CodeHighlight(mode, entities, named, issue) },
					keyboardOptions = EXACT_TEXT_KEYBOARD,
					modifier =
						Modifier.fillMaxWidth()
							.focusRequester(focus)
							.heightIn(min = 132.dp)
							.background(Color(CodePalette.BACKGROUND), RoundedCornerShape(12.dp))
							.border(1.dp, Color(CodePalette.BORDER), RoundedCornerShape(12.dp))
							.padding(14.dp),
				)
				Text(
					"${field.text.length} / $max",
					style = MaterialTheme.typography.labelSmall,
					color = if (field.text.length > max) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
					textAlign = TextAlign.End,
					modifier = Modifier.fillMaxWidth(),
				)
				below(field.text)
				VariablesCard(
					variables = variables,
					mode = mode,
					description = description,
					enabled = enabled,
					onVariable = { name -> place(variableInserted(mode, field.text, field.selection.start, name)) },
					onEntity = { name -> place(entityInserted(mode, field.text, field.selection.start, name)) },
				)
			}
			AssistRows(assist) { completion ->
				val (text, cursor) = completionPicked(mode, field.text, completion, entities)
				edit(TextFieldValue(text, TextRange(cursor)))
			}
		}
	}
}

/** Trigger variables, then Console entities. */
@Composable
private fun VariablesCard(
	variables: List<VariableHere>,
	mode: TextMode,
	description: ConsoleDescription?,
	enabled: Boolean,
	onVariable: (String) -> Unit,
	onEntity: (String) -> Unit,
) {
	val dim = MaterialTheme.colorScheme.onSurfaceVariant
	val entities = description?.entities.orEmpty()
	if (variables.isEmpty() && entities.isEmpty()) return
	Card(Modifier.fillMaxWidth()) {
		Column(Modifier.padding(vertical = 12.dp)) {
			Text("Variables", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp))
			for (name in variables) {
				VariableRow(variableShown(mode, name.name), name.says, enabled) { onVariable(name.name) }
			}
			if (entities.isNotEmpty()) {
				Text(
					"From the Console",
					style = MaterialTheme.typography.labelSmall,
					color = dim,
					modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp),
				)
				for (entity in entities) {
					VariableRow(entity.name, ValueLine(entity.description), enabled) { onEntity(entity.name) }
				}
			}
		}
	}
}

@Composable
private fun VariableRow(name: String, says: ValueLine, enabled: Boolean, onPick: () -> Unit) {
	Row(
		Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = hapticClick(onPick)).padding(horizontal = 12.dp, vertical = 8.dp),
		horizontalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Text(name, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
		ValueLineText(
			says,
			MaterialTheme.typography.bodyMedium,
			MaterialTheme.colorScheme.onSurfaceVariant,
			Modifier.weight(1f),
			maxLines = 2,
		)
	}
}
