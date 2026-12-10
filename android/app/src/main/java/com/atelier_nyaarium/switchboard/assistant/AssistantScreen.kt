package com.atelier_nyaarium.switchboard.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.atelier_nyaarium.switchboard.ASSISTANT_SPAWN
import com.atelier_nyaarium.switchboard.AssistantOps
import com.atelier_nyaarium.switchboard.AssistantRoot
import com.atelier_nyaarium.switchboard.AssistantSection
import com.atelier_nyaarium.switchboard.AssistantRead
import com.atelier_nyaarium.switchboard.ChatRepository
import com.atelier_nyaarium.switchboard.ChatState
import com.atelier_nyaarium.switchboard.ConfirmDialog
import com.atelier_nyaarium.switchboard.DirListing
import com.atelier_nyaarium.switchboard.DirectoryField
import com.atelier_nyaarium.switchboard.LocationAction
import com.atelier_nyaarium.switchboard.LocationBase
import com.atelier_nyaarium.switchboard.PageWork
import com.atelier_nyaarium.switchboard.PhoneCapabilities
import com.atelier_nyaarium.switchboard.PickMenu
import com.atelier_nyaarium.switchboard.RootView
import com.atelier_nyaarium.switchboard.ShellPage
import com.atelier_nyaarium.switchboard.WorkKey
import com.atelier_nyaarium.switchboard.answerText
import com.atelier_nyaarium.switchboard.workdirOf
import com.atelier_nyaarium.switchboard.assistantSections
import com.atelier_nyaarium.switchboard.folderAfter
import com.atelier_nyaarium.switchboard.folderOf
import com.atelier_nyaarium.switchboard.folderShown
import com.atelier_nyaarium.switchboard.freshMcpId
import com.atelier_nyaarium.switchboard.hapticClick
import com.atelier_nyaarium.switchboard.homeRefusal
import com.atelier_nyaarium.switchboard.locationAction
import com.atelier_nyaarium.switchboard.locationBase
import com.atelier_nyaarium.switchboard.moveErrorText
import com.atelier_nyaarium.switchboard.proto.SpawnPoint
import com.atelier_nyaarium.switchboard.runIsolated
import com.atelier_nyaarium.switchboard.heldSource

private const val DEFAULT_FOLDER = "~/"

/** Root without a conversation. */
@Composable
internal fun AssistantRootScreen(
	root: AssistantRoot,
	onSettings: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val body = MaterialTheme.typography.bodyLarge
	Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
		when (root) {
			AssistantRoot.Loading, is AssistantRoot.Placed -> {}
			AssistantRoot.RouterUnreachable -> Text("Could not reach the Federation Router.", style = body)
			AssistantRoot.SetUp -> {
				Text("Visit Assistant Settings to set up.", style = body)
				Button(onClick = hapticClick(onSettings)) { Text("Settings") }
			}
			is AssistantRoot.Moving -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
				CircularProgressIndicator()
				Text(gatewayLine("Moving the assistant to ", root.gatewayId, "…"), style = body)
			}
			is AssistantRoot.Failed -> {
				Text(moveErrorText(root.reason), style = body)
				Button(onClick = hapticClick(onSettings)) { Text("Settings") }
			}
			is AssistantRoot.HomeUnreachable -> Text(gatewayLine("Assistant on ", root.gatewayId, " could not be reached."), style = body)
		}
	}
}

private fun gatewayLine(before: String, gatewayId: String, after: String) = buildAnnotatedString {
	append(before)
	withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(gatewayId) }
	append(after)
}

@Composable
internal fun AssistantPageHost(
	repo: ChatRepository,
	state: ChatState,
	page: ShellPage,
	home: String?,
	onListDirs: suspend (String, String, String) -> DirListing,
	/** Pushes a page. */
	onPage: (ShellPage) -> Unit,
	/** Replaces this page. */
	onReplace: (ShellPage) -> Unit,
	/** Closes the pages onto a root view. */
	onRoot: (RootView) -> Unit,
	onBack: () -> Unit,
) {
	when (page) {
		ShellPage.Settings -> AssistantSettingsIndex(repo, state, home, onPage, onBack)
		ShellPage.Location -> AssistantLocationPage(repo, state, home, onListDirs, onBack)
		ShellPage.Features -> AssistantFeaturesPage(repo, onBack)
		ShellPage.Safety -> AssistantSafetyPage(repo, state, home, onBack)
		ShellPage.Add ->
			if (home == null) {
				AssistantPageScaffold("Add", onBack) { Text(PLACE_FIRST, style = MaterialTheme.typography.bodyLarge) }
			} else {
				IntegrationAddPage(
					repo,
					state,
					home,
					onEntry = { g, id -> onPage(ShellPage.Entry(g, id)) },
					onMcp = { g -> onPage(ShellPage.Connection(g, freshMcpId(), fresh = true)) },
					onBack,
				)
			}
		is ShellPage.Connection ->
			McpConnectionPage(repo, state, page, onWatch = { onPage(ShellPage.Watch(page.gatewayId, it)) }, onBack)
		is ShellPage.Watch -> McpWatchPage(repo, state, page.gatewayId, page.watchId, onBack)
		ShellPage.SourcesSettings -> SourcesSettingsPage(repo, state, home, onBack)
		is ShellPage.Entry ->
			IntegrationEntryPage(
				repo,
				state,
				page.gatewayId,
				page.integrationId,
				onDevice = { g, d -> onPage(ShellPage.Device(g, d)) },
				onSetup = { onPage(ShellPage.Setup(page.gatewayId, page.integrationId)) },
				onAdded = { onRoot(RootView.SOURCES) },
				onBack,
			)
		is ShellPage.Setup ->
			DeviceSetupPage(repo, page.gatewayId, onDevice = { onReplace(ShellPage.Device(page.gatewayId, it)) }, onBack)
		is ShellPage.Device -> AssistantDevicePage(repo, page.gatewayId, page.deviceId, onBack)
		is ShellPage.Source -> {
			val source = heldSource(state.gateways.assistantRead(page.gatewayId), page.sourceId)
			if (source == null) {
				UnreadPage("Source", repo, state, page.gatewayId, onBack)
			} else {
				LaunchedEffect(page.gatewayId) { repo.automationOps.refresh(page.gatewayId) }
				AssistantSourcePage(
					repo,
					page.gatewayId,
					source,
					uses = usesOf(page.gatewayId, state.gateways.listOn(page.gatewayId) { it.automations }) { triggeredBy(source.id, it) },
					onAutomations = { onPage(ShellPage.SourceAutomations(page.gatewayId, page.sourceId)) },
					onBack,
				)
			}
		}
		is ShellPage.SourceAutomations -> {
			val source = heldSource(state.gateways.assistantRead(page.gatewayId), page.sourceId)
			if (source == null) {
				UnreadPage("Automations", repo, state, page.gatewayId, onBack)
			} else {
				LaunchedEffect(page.gatewayId) { repo.automationOps.refresh(page.gatewayId) }
				SourceAutomationsPage(
					source.label,
					usesOf(page.gatewayId, state.gateways.listOn(page.gatewayId) { it.automations }) { triggeredBy(source.id, it) },
					onBack,
				)
			}
		}
	}
}

@Composable
private fun UnreadPage(title: String, repo: ChatRepository, state: ChatState, gatewayId: String, onBack: () -> Unit) {
	AssistantPageScaffold(title, onBack) { UnreadLine(repo, state.gateways.assistantRead(gatewayId), gatewayId) }
}

/** Refused: Retry; unanswered waits. */
@Composable
internal fun UnreadLine(repo: ChatRepository, read: AssistantRead, gatewayId: String) {
	when (read) {
		AssistantRead.Refused -> {
			Text("$gatewayId could not be read.", style = MaterialTheme.typography.bodyLarge)
			OutlinedButton(onClick = hapticClick { repo.command { assistantOps.refresh(gatewayId) } }) { Text("Retry") }
		}
		AssistantRead.Reading, is AssistantRead.Answered -> CircularProgressIndicator()
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AssistantPageScaffold(
	title: String,
	onBack: () -> Unit,
	actions: @Composable RowScope.() -> Unit = {},
	content: @Composable ColumnScope.() -> Unit,
) {
	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text(title) },
				navigationIcon = {
					IconButton(onClick = hapticClick(onBack)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
				},
				actions = actions,
			)
		},
	) { pad -> PageColumn(Modifier.padding(pad), content) }
}

/** A page's scrolling body. */
@Composable
internal fun PageColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
	Column(
		modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
		content = content,
	)
}

@Composable
private fun AssistantLocationPage(
	repo: ChatRepository,
	state: ChatState,
	home: String?,
	onListDirs: suspend (String, String, String) -> DirListing,
	onBack: () -> Unit,
) {
	val ops = repo.assistantOps
	val works by ops.work.collectAsState()
	val work = works[WorkKey.Location] ?: PageWork()
	val busy = work.busy
	val gateways = state.gateways.ids()
	val homeRead = home?.let(state.gateways::assistantRead)
	// Its answer, not proof of placement.
	val base = locationBase(home, homeRead)
	val workdir = (base as? LocationBase.Known)?.workdir
	var target by rememberSaveable(home) { mutableStateOf(home ?: gateways.firstOrNull()) }
	val folderText = workdir ?: DEFAULT_FOLDER
	var folder by rememberSaveable(home, stateSaver = TextFieldValue.Saver) {
		mutableStateOf(TextFieldValue(folderText, TextRange(folderText.length)))
	}
	var touched by rememberSaveable(home) { mutableStateOf(false) }
	LaunchedEffect(folderText) {
		val next = folderAfter(folder.text, touched, folderText)
		if (next != folder.text) folder = TextFieldValue(next, TextRange(next.length))
	}
	// Leaving closes the dialog.
	var abandoning by remember { mutableStateOf<LocationAction.Move?>(null) }
	val settings = settingsRunner(repo, WorkKey.Location)

	AssistantPageScaffold("Session data location", onBack) {
		(work.said ?: state.homeFailure?.let(::moveErrorText))?.let {
			Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
		}
		if (base is LocationBase.Unread) UnreadLine(repo, base.read, base.home)
		PickMenu(
			label = "Gateway",
			choices = gateways,
			picked = target,
			labelOf = { it },
			onPick = { target = it },
			trailingOf = { gatewayId ->
				when {
					gatewayId == home -> "now"
					!state.gateways.reachable(gatewayId) -> "offline"
					else -> null
				}
			},
		)
		val domainId = state.domainId
		val picked = target
		val action = locationAction(state.gateways, home, picked, folder.text, base)
		if (picked != null && domainId != null && folderShown(base, picked)) {
			val hostTarget = runIsolated { SpawnPoint.of(domainId, picked, ASSISTANT_SPAWN).canonical }.getOrNull()
			DirectoryField(
				value = folder,
				onValueChange = {
					if (it.text != folder.text) touched = true
					folder = it
				},
				spawn = ASSISTANT_SPAWN,
				machine = hostTarget ?: picked,
				offline = action is LocationAction.Offline,
				onListDirs = { path, spawn ->
					if (hostTarget == null) DirListing(emptyList()) else onListDirs(path, hostTarget, spawn)
				},
			)
		}
		if (action is LocationAction.Offline) {
			Text(
				"${action.gatewayId} is offline.",
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.error,
			)
		}
		homeRefusal(state)?.let { reason ->
			Text(
				moveErrorText(reason),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.error,
			)
		}
		Row(
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.SpaceBetween,
			modifier = Modifier.fillMaxWidth(),
		) {
			Button(
				onClick = hapticClick {
					val pending = action as? LocationAction.Move ?: return@hapticClick
					if (pending.abandoning != null) {
						abandoning = pending
					} else {
						val workdir = folderOf(folder.text)
						settings { moveAssistant(pending.target, workdir); null }
					}
				},
				enabled = !busy && action is LocationAction.Move,
			) { Text(if (home == null) "Set up here" else "Move here") }
		}
	}

	abandoning?.let { pending ->
		ConfirmDialog(
			title = "Move the assistant to ${pending.target}?",
			body = "${pending.abandoning} can't be reached. Moving now will abandon the assistant settings and notes.",
			confirmText = "Move",
			onConfirm = {
				abandoning = null
				val workdir = folderOf(folder.text)
				settings { moveAssistant(pending.target, workdir, pending.abandoning); null }
			},
			onDismiss = { abandoning = null },
		)
	}

}

private fun settingsRunner(repo: ChatRepository, key: WorkKey = WorkKey.Settings): (suspend AssistantOps.() -> String?) -> Unit = { op ->
	repo.command { assistantOps.runWork(key, op) }
}

@Composable
private fun AssistantSettingsIndex(
	repo: ChatRepository,
	state: ChatState,
	home: String?,
	onPage: (ShellPage) -> Unit,
	onBack: () -> Unit,
) {
	val works by repo.assistantOps.work.collectAsState()
	val work = works[WorkKey.Settings] ?: PageWork()
	val homeRead = home?.let(state.gateways::assistantRead)
	val context = androidx.compose.ui.platform.LocalContext.current
	val wanted by repo.phoneCapabilityOps.features.wanted.collectAsState()
	var tick by remember { mutableStateOf(0) }
	// Grants change while away.
	androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
		tick++
		onPauseOrDispose {}
	}
	val features = remember(tick, wanted) {
		featureViews(featureRows(PhoneCapabilities.bindings.values), wanted, repo.phoneCapabilityOps::grants)
	}
	val phoneSettings = remember(tick) { phoneSettingFacts(context) }
	var removing by remember { mutableStateOf(false) }
	val settings = settingsRunner(repo)

	AssistantPageScaffold("Assistant settings", onBack) {
		(work.said ?: state.homeFailure?.let(::moveErrorText))?.let {
			Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
		}
		for (section in assistantSections(home, homeRead)) {
			when (section) {
				AssistantSection.LOCATION ->
					SettingsRow("Session data location", locationLines(home, workdirOf(homeRead))) { onPage(ShellPage.Location) }
				AssistantSection.FEATURES ->
					SettingsRow("Features", featureLines(phoneSettings.assistantOn, phoneSettings.screenData, features)) { onPage(ShellPage.Features) }
				AssistantSection.SAFETY ->
					SettingsRow("Safety", safetyLines(homeRead)) { onPage(ShellPage.Safety) }
				AssistantSection.REMOVE -> SettingsRow("Remove assistant", SettingsLines(line = REMOVE_LINE)) { removing = true }
			}
		}
	}

	if (removing) {
		ConfirmDialog(
			title = "Remove assistant",
			body = REMOVE_LINE,
			confirmText = "Remove",
			onConfirm = {
				removing = false
				settings { removeAssistant(); null }
			},
			onDismiss = { removing = false },
		)
	}
}

@Composable
private fun SettingsRow(title: String, lines: SettingsLines, onOpen: () -> Unit) {
	Row(
		Modifier.fillMaxWidth().clickable(onClick = hapticClick(onOpen)).padding(vertical = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
			Text(title, style = MaterialTheme.typography.bodyLarge)
			lines.warning?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
			lines.line?.let {
				Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
			}
		}
		Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
	}
}

@Composable
private fun AssistantSafetyPage(repo: ChatRepository, state: ChatState, home: String?, onBack: () -> Unit) {
	val works by repo.assistantOps.work.collectAsState()
	val work = works[WorkKey.Safety] ?: PageWork()
	val busy = work.busy
	val settings = settingsRunner(repo, WorkKey.Safety)
	AssistantPageScaffold("Safety", onBack) {
		work.said?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
		if (home == null) return@AssistantPageScaffold
		val read = state.gateways.assistantRead(home)
		val approveEverySend = when (read) {
			is AssistantRead.Answered -> read.state.approveEverySend
			AssistantRead.Reading, AssistantRead.Refused -> {
				UnreadLine(repo, read, home)
				null
			}
		}
		if (approveEverySend != null) {
			Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
				Text("Approve every send", modifier = Modifier.weight(1f))
				Switch(
					checked = approveEverySend,
					onCheckedChange = { enabled -> settings { answerText(setSafety(home, enabled)) } },
					enabled = !busy,
				)
			}
		}
	}
}

