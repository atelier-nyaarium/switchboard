package com.atelier_nyaarium.switchboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow

/** Field and rows share one label. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> PickMenu(
	label: String,
	choices: List<T>,
	picked: T?,
	labelOf: (T) -> String,
	onPick: (T) -> Unit,
	trailingOf: (T) -> String? = { null },
	/** One line under its label. */
	underOf: (T) -> String? = { null },
	enabled: Boolean = true,
	enabledOf: (T) -> Boolean = { true },
	placeholder: String? = null,
) {
	var open by remember { mutableStateOf(false) }

	ExposedDropdownMenuBox(
		expanded = open && enabled,
		onExpandedChange = { open = it && enabled },
		modifier = Modifier.fillMaxWidth(),
	) {
		OutlinedTextField(
			value = picked?.let(labelOf) ?: "",
			onValueChange = {},
			readOnly = true,
			enabled = enabled,
			label = { Text(label) },
			placeholder = { Text(placeholder ?: if (choices.isEmpty()) "Nothing to pick" else "Choose one") },
			trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
			modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
		)
		ExposedDropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }) {
			for (choice in choices) {
				DropdownMenuItem(
					enabled = enabledOf(choice),
					text = {
						Column {
							Text(labelOf(choice))
							underOf(choice)?.let { under ->
								Text(
									under,
									style = MaterialTheme.typography.bodySmall,
									color = if (enabledOf(choice)) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
					},
					trailingIcon = trailingOf(choice)?.let { note ->
						{
							Text(
								note,
								style = MaterialTheme.typography.labelSmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
							)
						}
					},
					onClick = hapticClick {
						onPick(choice)
						open = false
					},
				)
			}
		}
	}
}
