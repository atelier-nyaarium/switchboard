package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import com.atelier_nyaarium.switchboard.ConfirmDialog
import com.atelier_nyaarium.switchboard.DeviceListView
import com.atelier_nyaarium.switchboard.DevicesView
import com.atelier_nyaarium.switchboard.PageWork
import com.atelier_nyaarium.switchboard.RemoveMenu
import com.atelier_nyaarium.switchboard.ScanView
import com.atelier_nyaarium.switchboard.foundFor
import com.atelier_nyaarium.switchboard.setupAsk
import com.atelier_nyaarium.switchboard.WorkKey
import com.atelier_nyaarium.switchboard.addSettled
import com.atelier_nyaarium.switchboard.heldFor
import com.atelier_nyaarium.switchboard.scanned
import com.atelier_nyaarium.switchboard.answerText
import com.atelier_nyaarium.switchboard.busy
import com.atelier_nyaarium.switchboard.catalogued
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.nameReady
import com.atelier_nyaarium.switchboard.paired
import com.atelier_nyaarium.switchboard.pairedAcross
import com.atelier_nyaarium.switchboard.proto.DeviceCandidate
import com.atelier_nyaarium.switchboard.proto.Integration
import com.atelier_nyaarium.switchboard.proto.IntegrationDiscovery
import com.atelier_nyaarium.switchboard.proto.IntegrationNeedKind
import com.atelier_nyaarium.switchboard.routines.GrantSecretsSheet
import com.atelier_nyaarium.switchboard.saidOf
import com.atelier_nyaarium.switchboard.serviceEntryOf

/** One catalogue entry. */
@Composable
internal fun IntegrationEntryPage(
	repo: ChatRepository,
	state: ChatState,
	gatewayId: String,
	integrationId: String,
	onDevice: (String, String) -> Unit,
	onSetup: () -> Unit,
	onAdded: () -> Unit,
	onBack: () -> Unit,
) {
	val integration = catalogued(integrationId)
	if (integration == null) {
		LaunchedEffect(integrationId) { onBack() }
		return
	}
	when (integration.discovery) {
		IntegrationDiscovery.SCAN -> ScanEntryPage(repo, state, gatewayId, integration, { onDevice(gatewayId, it) }, onSetup, onBack)
		IntegrationDiscovery.LISTEN -> ListenEntryPage(repo, state, gatewayId, integration, onDevice, onBack)
		IntegrationDiscovery.NONE -> NeedsEntryPage(repo, state, gatewayId, integration, onAdded, onBack)
	}
}

@Composable
private fun ScanEntryPage(
	repo: ChatRepository,
	state: ChatState,
	gatewayId: String,
	integration: Integration,
	onDevice: (String) -> Unit,
	onSetup: () -> Unit,
	onBack: () -> Unit,
) {
	val views by repo.deviceOps.views.collectAsState()
	val held by repo.deviceSetupOps.held.collectAsState()
	val devices = views[gatewayId] ?: DevicesView()
	var adding by remember(gatewayId) { mutableStateOf<DeviceCandidate?>(null) }
	val reach = state.gateways.entry(gatewayId)?.let { state.gateways.reachable(gatewayId) to it.incarnation }
	LaunchedEffect(gatewayId, reach) { repo.command { deviceOps.relist(gatewayId) } }
	val scan = devices.scan

	AssistantPageScaffold(integration.label, onBack) {
		Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
			integration.setup?.let { setup ->
				Button(
					onClick = hapticClick {
						repo.command { deviceSetupOps.open(gatewayId, setupAsk(setup)) }
						onSetup()
					},
					modifier = Modifier.weight(1f),
				) {
					Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
					Spacer(Modifier.size(ButtonDefaults.IconSpacing))
					Text("New device")
				}
			}
			OutlinedButton(
				onClick = hapticClick { repo.command { deviceOps.scan(gatewayId) } },
				enabled = scan != ScanView.Scanning,
				modifier = Modifier.weight(1f),
			) {
				if (scan == ScanView.Scanning) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Scan")
			}
		}
		if (scan is ScanView.Failed) {
			Text(scan.line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
		}
		val pairedAnywhere = pairedAcross(state.gateways.ids().mapNotNull { views[it] })
		val fresh = foundFor(integration.id, devices.scanned().orEmpty(), pairedAnywhere) { mac -> held.heldFor(gatewayId, mac) != null }
		val paired = (devices.list as? DeviceListView.Listed)?.records.orEmpty().filter { it.driver == integration.id }
		if (fresh.isNotEmpty() || paired.isNotEmpty()) HorizontalDivider()
		for (candidate in fresh) {
			CandidateRow(candidate, busy = devices.busy(candidate.mac), said = devices.saidOf(candidate.mac)) {
				repo.deviceOps.forget(gatewayId, candidate.mac)
				adding = candidate
			}
		}
		for (record in paired) {
			Row(
				Modifier.fillMaxWidth().clickable(onClick = hapticClick { onDevice(record.id) }).padding(vertical = 6.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
					Text(record.name, style = MaterialTheme.typography.bodyLarge)
					Text(record.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
				}
				Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
			}
		}
	}

	val candidate = adding
	if (candidate != null) {
		if (addSettled(devices.paired(candidate.mac), held.heldFor(gatewayId, candidate.mac) != null)) {
			LaunchedEffect(candidate.mac) { adding = null }
		} else {
			AddDeviceDialog(
				candidate,
				busy = devices.busy(candidate.mac),
				said = devices.saidOf(candidate.mac),
				onAdd = { name -> repo.command { deviceSetupOps.adopt(gatewayId, candidate, name) } },
				onDismiss = { adding = null },
			)
		}
	}
}

@Composable
private fun CandidateRow(candidate: DeviceCandidate, busy: Boolean, said: String?, onAdd: () -> Unit) {
	Row(
		Modifier.fillMaxWidth().padding(vertical = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(candidate.alias.ifBlank { candidate.model }, style = MaterialTheme.typography.bodyLarge)
			Text("${candidate.model} · ${candidate.address}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
			said?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
		}
		OutlinedButton(onClick = hapticClick(onAdd), enabled = !busy) { Text("Add") }
	}
}

@Composable
private fun AddDeviceDialog(
	candidate: DeviceCandidate,
	busy: Boolean,
	said: String?,
	onAdd: (String) -> Unit,
	onDismiss: () -> Unit,
) {
	var name by rememberSaveable(candidate.mac) { mutableStateOf(candidate.alias) }
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Add device") },
		text = {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
				said?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
			}
		},
		confirmButton = {
			TextButton(onClick = hapticClick { onAdd(name.trim()) }, enabled = !busy && nameReady(name)) {
				if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Text("Add")
			}
		},
		dismissButton = { TextButton(onClick = hapticClick(onDismiss)) { Text("Cancel") } },
	)
}

/** A service granted from the vault. */
@Composable
private fun NeedsEntryPage(
	repo: ChatRepository,
	state: ChatState,
	gatewayId: String,
	integration: Integration,
	onAdded: () -> Unit,
	onBack: () -> Unit,
) {
	val read = state.gateways.assistantRead(gatewayId)
	val vaultRevision by repo.vault.revision
	val entries = remember(vaultRevision) { repo.vaultOps.views() }
	val service = remember(read, entries, gatewayId) { serviceEntryOf(read, integration, entries, gatewayId) }
	val works by repo.assistantOps.work.collectAsState()
	val key = WorkKey.Source(gatewayId, integration.id)
	val work = works[key] ?: PageWork()
	var choosing by rememberSaveable(integration.id) { mutableStateOf(false) }
	var removing by remember { mutableStateOf(false) }
	val added = service?.grants?.isNotEmpty() == true
	// Baseline waits for the state answer.
	var baseline by remember(integration.id) { mutableStateOf<Boolean?>(null) }
	val answered = when (read) {
		is AssistantRead.Answered -> true
		AssistantRead.Reading, AssistantRead.Refused -> false
	}
	LaunchedEffect(answered, added) {
		if (!answered) return@LaunchedEffect
		if (baseline == null) baseline = added else if (added && baseline == false) onAdded()
	}

	AssistantPageScaffold(
		integration.label,
		onBack,
		actions = { if (added) RemoveMenu("Remove service", enabled = !work.busy) { removing = true } },
	) {
		work.said?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
		if (!answered) UnreadLine(repo, read, gatewayId)
		if (service == null) return@AssistantPageScaffold
		for (need in integration.needs) {
			when (need.kind) {
				IntegrationNeedKind.SECRET -> Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					modifier = Modifier.fillMaxWidth(),
				) {
					Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
						Text(need.label, style = MaterialTheme.typography.bodyLarge)
						Text(service.grantedLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
					}
					OutlinedButton(onClick = hapticClick { choosing = true }, enabled = !work.busy) {
						Text(if (added) "Change key" else "Choose key")
					}
				}
			}
		}
	}

	if (choosing && service != null) {
		GrantSecretsSheet(
			entries = service.offered,
			granted = service.grants,
			listed = repo.vault.routerRevision > 0,
			onDone = { picks ->
				choosing = false
				repo.command { assistantOps.runWork(key) { answerText(setGrants(gatewayId, integration.id, picks)) } }
			},
			onDismiss = { choosing = false },
		)
	}
	if (removing) {
		ConfirmDialog(
			title = "Remove ${integration.label}?",
			body = null,
			confirmText = "Remove",
			onConfirm = {
				removing = false
				repo.command { assistantOps.runWork(key) { answerText(setGrants(gatewayId, integration.id, emptyList())) } }
			},
			onDismiss = { removing = false },
		)
	}
}
