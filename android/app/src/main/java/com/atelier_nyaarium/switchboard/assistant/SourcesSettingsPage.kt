package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.atelier_nyaarium.switchboard.ChatRepository
import com.atelier_nyaarium.switchboard.ChatState
import com.atelier_nyaarium.switchboard.PickMenu
import com.atelier_nyaarium.switchboard.RadioSection
import com.atelier_nyaarium.switchboard.RadioView
import com.atelier_nyaarium.switchboard.WorkKey
import com.atelier_nyaarium.switchboard.answerText
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.homeHolding
import com.atelier_nyaarium.switchboard.keyChoices
import com.atelier_nyaarium.switchboard.radioSection

/** Temperature, then each Gateway's radio. */
@Composable
internal fun SourcesSettingsPage(repo: ChatRepository, state: ChatState, home: String?, onBack: () -> Unit) {
	val holding = homeHolding(home?.let(state.gateways::assistantRead))
	val works by repo.assistantOps.work.collectAsState()
	val views by repo.radioSettingsOps.views.collectAsState()
	val vaultRevision by repo.vault.revision
	val entries = remember(vaultRevision) { repo.vaultOps.views() }
	val roster = state.gateways.ids()
	val reach = roster.map { gatewayId -> gatewayId to state.gateways.entry(gatewayId)?.let { state.gateways.reachable(gatewayId) to it.incarnation } }
	LaunchedEffect(reach) { repo.command { radioSettingsOps.refreshAll(roster) } }
	val now = System.currentTimeMillis()
	val dim = MaterialTheme.colorScheme.onSurfaceVariant

	AssistantPageScaffold("Settings", onBack) {
		val unit = holding.temperatureUnit
		if (home != null && unit != null) {
			UnitRow(unit, busy = works[WorkKey.Units]?.busy == true) { picked ->
				repo.command { assistantOps.runWork(WorkKey.Units) { answerText(setTemperatureUnit(home, picked)) } }
			}
			IssueLine(works[WorkKey.Units]?.said)
		}
		for (gatewayId in roster) {
			val section = radioSection(state.gateways.reachable(gatewayId), views[gatewayId] ?: RadioView(), now)
			if (section == RadioSection.Hidden) continue
			HorizontalDivider()
			GatewayHeader(gatewayId, gatewayId == home)
			when (section) {
				RadioSection.Hidden -> Unit
				RadioSection.Reading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
				RadioSection.Offline -> Text("Offline", style = MaterialTheme.typography.bodyMedium, color = dim)
				is RadioSection.Shown -> {
					Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
						Text("Restart Bluetooth when frozen", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
						Switch(
							checked = section.restart,
							onCheckedChange = { on -> repo.command { radioSettingsOps.save(gatewayId, on, section.entryId) } },
							enabled = !section.busy,
						)
					}
					if (section.restart) {
						val keys = keyChoices(entries, gatewayId, section.entryId)
						PickMenu(
							label = "Sudo password",
							choices = keys,
							picked = section.entryId?.let { id -> keys.find { it.entryId == id } },
							labelOf = { it.label },
							onPick = { picked -> repo.command { radioSettingsOps.save(gatewayId, true, picked.entryId) } },
							trailingOf = { if (it.offered) null else "not allowed on this Gateway" },
							enabled = !section.busy,
						)
					}
					IssueLine(section.said)
					section.last?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = dim) }
				}
			}
		}
	}
}

private val TEMPERATURE_UNITS = listOf("C" to "°C", "F" to "°F")

@Composable
private fun UnitRow(unit: String, busy: Boolean, onPick: (String) -> Unit) {
	Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
		Text("Temperature", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
		SingleChoiceSegmentedButtonRow(Modifier.width(128.dp)) {
			TEMPERATURE_UNITS.forEachIndexed { at, (value, label) ->
				SegmentedButton(
					selected = unit == value,
					onClick = hapticClick { if (unit != value) onPick(value) },
					shape = SegmentedButtonDefaults.itemShape(index = at, count = TEMPERATURE_UNITS.size),
					enabled = !busy,
					icon = {},
				) { Text(label) }
			}
		}
	}
}
