package com.atelier_nyaarium.switchboard

import android.content.ContentResolver
import android.content.Context
import androidx.core.content.ContextCompat
import android.content.IntentFilter
import android.content.Intent
import android.content.BroadcastReceiver
import android.bluetooth.BluetoothAdapter
import com.atelier_nyaarium.switchboard.board.BoardRouterWriter
import com.atelier_nyaarium.switchboard.proto.BoardWriteResult
import com.atelier_nyaarium.switchboard.proto.MailboxEntry
import com.atelier_nyaarium.switchboard.proto.SyncEntry
import com.atelier_nyaarium.switchboard.proto.Protocol
import com.atelier_nyaarium.switchboard.proto.parseQualifiedTarget
import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch


internal data class Drained(val entry: MailboxEntry, val stamp: com.atelier_nyaarium.switchboard.proto.RowStamp? = null) : SyncEntry {
	override val seq: Long get() = entry.seq
}

internal interface ClearsOnReprovision {
	suspend fun clearInMemory()
}

class ChatRepository(
	internal val store: AppStateStore,
	internal val filesDir: File,
	internal val contentResolver: ContentResolver,
	internal val applicationContext: Context,
	internal val sttsCatalog: List<com.atelier_nyaarium.switchboard.proto.SttsProvider> = emptyList(),
) : ClearsOnReprovision {
	internal val federation = FederationManager(store)
	internal val identity = PhoneIdentity(store, federation)
	internal val ambient = PhoneAmbient.system()

	internal val provision = ProvisionFence()

	/** One re-provision at a time. */
	internal val wipes = kotlinx.coroutines.sync.Mutex()

	/** Runs on the main thread. */
	@Volatile internal var onWiped: (() -> Unit)? = null
	internal val bootState: StateFlow<BootState> get() = identity.bootState
	private var ownerOpsBoot: PhoneBootstrap? = null
	private var ownerOpsValue: OwnerOps? = null
	private var keyDeliveryBoot: PhoneBootstrap? = null
	private var keyDeliveryValue: KeyDeliveryOps? = null
	val stts = SttsPlayer(filesDir)

	/** Unlocked until the service reads it. */
	@Volatile
	internal var deviceLocked: () -> Boolean = { false }

	val board = com.atelier_nyaarium.switchboard.board.BoardManager(store) { provision.clearing }

	val vault = com.atelier_nyaarium.switchboard.vault.VaultManager(store) { provision.clearing }

	internal val assistantSends = com.atelier_nyaarium.switchboard.assistant.AssistantSendManager(store)

	internal val assistantActs = com.atelier_nyaarium.switchboard.assistant.AssistantActManager(store)

	val runbooks = com.atelier_nyaarium.switchboard.runbooks.RunbookManager(store)

	internal val approvalGate = com.atelier_nyaarium.switchboard.vault.ApprovalGate(
		policy = { store.vaultUnlock },
		persist = { store.vaultUnlock = it },
		authenticate = { activity, title, subtitle -> requireOwnerPresent(activity, title, subtitle) },
		lockOn = { store.biometricLock },
		unlocked = { AppLock.unlocked.value },
		lockEpoch = { AppLock.epoch },
		elapsed = { android.os.SystemClock.elapsedRealtime() },
	)

	/** Owner-present prompt; no lock asks nothing. */
	suspend fun ownerPresent(activity: androidx.fragment.app.FragmentActivity?): Boolean =
		_state.asked { if (_state.value.biometricLock) requireOwnerPresent(activity) else null }

	/** Also asked before the lock turns on. */
	suspend fun lockAsks(activity: androidx.fragment.app.FragmentActivity?): Boolean =
		_state.asked { requireOwnerPresent(activity) }

	/** Loosening asks the owner. */
	suspend fun changeVaultUnlock(value: String, activity: androidx.fragment.app.FragmentActivity?): Boolean =
		_state.asked { approvalGate.changePolicy(value, activity) }

	internal val planeFetches = java.util.concurrent.ConcurrentHashMap<String, PlaneFetch>()
	internal var onScheduledResult: (com.atelier_nyaarium.switchboard.proto.ScheduledResultRow, ReadAnchor) -> Unit = { _, _ -> }
	internal var onBoardObservation: (com.atelier_nyaarium.switchboard.proto.BoardObservationRow) -> Unit = {}

	internal val persistence: ChatPersistence = ChatPersistence(store) { _state.value }
	internal val mutationJournal = MutationJournal(filesDir)

	init {
		// Migrate before loading persisted threads.
		if (store.migrateSchemaIfNeeded()) {
			// Purge caches invalidated by schema migration.
			stts.purgeAll()
			Attachments.purgeAll(filesDir)
		}
	}

	internal val sandboxDirs: Map<String, List<String>>? get() = sandboxSeeder.sandboxDirs
	private val loadedThreadsAtStartup: Map<String, List<Message>> = persistence.loadPersistedThreads()
	private val loadedReadAnchorsAtStartup: Map<String, ReadAnchor> = persistence.loadPersistedReadAnchors(loadedThreadsAtStartup)

	internal val _state = MutableStateFlow(
		ChatState(
			provisioned = store.load() != null,
			threads = loadedThreadsAtStartup,
			readAnchors = loadedReadAnchorsAtStartup,
			unread = loadedThreadsAtStartup.mapValues { (team, msgs) -> unreadCount(msgs, loadedReadAnchorsAtStartup[team]) },
			biometricLock = store.biometricLock,
			deviceName = currentDeviceName(),
			labels = persistence.loadPersistedLabels(),
			teamAbsenceStreaks = persistence.loadPersistedAbsenceStreaks(),
			roles = persistence.loadPersistedRoles(),
			launchErrors = persistence.loadPersistedLaunchErrors(),
			assistantHome = persistence.loadPersistedAssistantHome(),
			firstRooted = store.firstRooted,
			lastProjectByGateway = store.lastProjectByGateway,
			automationsMap = store.automationsMap,
			collapsedGateways = store.collapsedGateways,
			scheduledSends = persistence.loadPersistedScheduledSends(),
			goals = persistence.loadPersistedGoals(),
			drafts = persistence.loadPersistedDrafts(),
		),
	)
	val state: StateFlow<ChatState> = _state


	internal fun localDomain(): String = provisioningHost.localDomain()

	internal fun transport(): ConsoleRouterTransport = provisioningHost.transport()

	/** Null for anything but a qualified target; nothing here resolves a bare name. */
	internal fun fromCanonical(from: String): String? = runIsolated { parseQualifiedTarget(from).canonical }.getOrNull()

	internal val provisioningHost: RepositoryProvisioningHost = ChatRepositoryProvisioningHost(this)
	internal val attachmentHost: AttachmentHost = ChatRepositoryAttachmentHost(this)
	internal val mailboxSync = MailboxSync(store)
	val pushback = IdlePushbackManager(store, System.currentTimeMillis()) { ZoneId.systemDefault() }

	internal val transportCoordinator = ConsoleTransportCoordinator(pushback)
	internal lateinit var cursorTranslation: CursorTranslationOps
	internal lateinit var selfMigration: SelfMigration

	internal fun readyOrNull(): PhoneBootstrap? = identity.readyOrNull()

	internal suspend fun ready(): PhoneBootstrap = identity.ready()

	@Synchronized
	internal fun ownerOpsOrNull(): OwnerOps? {
		val boot = readyOrNull() ?: return null
		if (ownerOpsBoot !== boot) {
			ownerOpsBoot = boot
			ownerOpsValue = OwnerOps(boot, ambient)
		}
		return ownerOpsValue
	}

	@Synchronized
	internal fun keyDeliveryOrNull(): KeyDeliveryOps? {
		val boot = readyOrNull() ?: return null
		if (keyDeliveryBoot !== boot) {
			keyDeliveryBoot = boot
			keyDeliveryValue = KeyDeliveryOps(
				boot,
				ambient,
				KeyDeliveryCollaborators(
					signOwnerOp = { op -> ownerOpsOrNull()?.sign(op) },
					sendOwnerOp = { client().postOwnerOp(it) },
					install = { envelope, trust -> identity.installContentKey(boot, envelope, trust) },
					reportError = { message -> _state.update { it.withNotice(message) } },
				),
			)
		}
		return keyDeliveryValue
	}

	internal val ownerOps: OwnerOps get() = ownerOpsOrNull() ?: error("Domain not yet confirmed by a local session")
	internal val keyDelivery: KeyDeliveryOps get() = keyDeliveryOrNull() ?: error("Domain not yet confirmed by a local session")

	internal fun boardSealing() = provisioningHost.boardSealing()

	internal fun vaultSealing() = provisioningHost.vaultSealing()

	init {
		board.sealing = { boardSealing() }
	}

	internal val socket: ConsoleSocketDriver = ConsoleSocketDriver(
		coordinator = transportCoordinator,
		newClient = { listener ->
				ConsoleSocketClient(client().transport, ownerOps, listener, socketMode = ConsoleSocketMode.INBOX)
		},
		onRows = { rows, _ -> repoScope.launch(Dispatchers.IO) { dispatchInboxRows(rows) } },
		drainRows = { rows, cursor, complete ->
			repoScope.launch(Dispatchers.IO) {
				drain.withDrainMutex {
					dispatchInboxRows(rows)
					complete()
				}
			}
		},
		onPlane = { name, lineage, payload ->
			val observedAt = drain.observe()
			repoScope.launch(Dispatchers.IO) { drain.applyPlane(name, lineage, payload, observedAt) }
		},
		onGapDetailed = { floor, dropped ->
			DebugLog.log("Inbox", "$dropped rows expired before this phone read them; floor $floor")
		},
		kick = { drain.kickPoll() },
		note = ::noteRouter,
		onUnreachable = { client().transport.unreachable(client().transport.proxyBase) },
		visible = { isVisible },
		reconnect = { delay -> repoScope.launch {
			kotlinx.coroutines.delay(delay)
			if (isVisible && transportCoordinator.link() != ConsoleLink.SOCKET) runCatchingCancellable { socket.connect() }
		} },
				onWelcome = { gen, welcome ->
					repoScope.launch(Dispatchers.IO) { drain.applyWelcomePlanes(welcome.versions) }
					val epoch = welcome.migrationEpoch ?: 0L
				if (epoch != 0L) repoScope.launch {
					if (transportCoordinator.awaitingTranslation()) {
						cursorTranslation.onWelcome(gen, epoch, welcome.cursor, welcome.cursorEpoch)
					}
					selfMigration.run(epoch)
					scheduled.kickDrain()
				}
				attachments.forgetFailures()
				boardOps.forgetAbsent()
				repoScope.launch {
					trust.refreshPeers()
					trust.retryPendingUntrust()
				}
			},
			onConsumerWelcome = { _, _ ->
				repoScope.launch {
					client().consumerRegister(transportCoordinator.incarnation())
					reportConsumerCapabilities()
				}
			},
	)

	val boardRouter = BoardRouterWriter(
		board = board,
		signAndPost = { op, opId -> client().postOwnerOp(ownerOps.sign(op, opId) ?: error("cannot sign board op")) ?: error("owner op post failed") },
		decode = { wireJson.decodeFromJsonElement(BoardWriteResult.serializer(), it) },
	)

	val vaultRouter = com.atelier_nyaarium.switchboard.vault.VaultRouterWriter { op, opId ->
		if (isSandbox) sandboxVaultOwnerOp(vault, op, ambient.now())
		else client().postOwnerOp(ownerOps.sign(op, opId)) ?: error("owner op post failed")
	}

	internal val repoScope = CoroutineScope(
		SupervisorJob() + Dispatchers.IO +
			CoroutineExceptionHandler { _, e ->
				DebugLog.log("Repo", "uncaught in repo scope: ${e.javaClass.simpleName}: ${e.message}")
				_state.update { it.withNotice(Line.BACKGROUND.text) }
			},
	)

	fun command(block: suspend ChatRepository.() -> Unit) {
		repoScope.launch { block() }
	}

	init {
		repoScope.launch {
			identity.bootState.collect { boot ->
				val domainId = (boot as? BootState.Ready)?.boot?.domainId
				if (_state.value.domainId != domainId) _state.update { it.copy(domainId = domainId) }
			}
		}
		// Drain persists before its cursor.
		repoScope.launch {
			_state.map { it.launchErrors }.distinctUntilChanged().drop(1).collect { persistence.persistLaunchErrors() }
		}
	}

	/** Told of each cut. Register once per process. */
	val cutSubscribers = java.util.concurrent.CopyOnWriteArrayList<ThreadCutSubscriber>()

	fun dismissLaunchError(team: String) = _state.dismissLaunchError(team)

	/** Shows Automations as the map, or the list. */
	fun showAutomationsAsMap(map: Boolean) {
		store.automationsMap = map
		_state.update { it.copy(automationsMap = map) }
	}

	/** Toggles a Sessions machine. */
	fun toggleGatewayCollapsed(key: String) {
		_state.update { held -> held.copy(collapsedGateways = held.collapsedGateways.let { if (key in it) it - key else it + key }) }
		store.collapsedGateways = _state.value.collapsedGateways
	}

	/** A container start a held forget asked for, and that failed. */
	fun holdStartFailure(team: String, line: String) {
		_state.holdLaunchError(team, LaunchError(line, ambient.now()))
	}


	internal fun applyDomainSync(snapshot: com.atelier_nyaarium.switchboard.proto.DomainSnapshot, version: String) =
		provisioningHost.applyDomainSync(snapshot, version)

	internal val ownerFacts = OwnerFacts(this)
	internal val gatewayEnroll = GatewayEnrollment(this)
	private val routerWriter = RouterLink.Writer(_state) { ambient.now() }

	/** The link's one feed. An answer while setup is owed wakes the loop. */
	internal fun noteRouter(event: RouterEvent) {
		val before = _state.value.router
		routerWriter.note(event)
		val after = _state.value.router
		if (after.setup is Setup.Owed && (!before.reached && after.reached || event == RouterEvent.SetupOwed)) drain.kickPoll()
	}

	internal val setup = RouterSetup(identity, ::transport, ChatRepositorySetupHost(this))
	init {
		wireMigration()
	}
	internal val ports = ChatRepositoryPorts(this)
	internal val drainGate = DrainGate()
	internal val drainHost: DrainHost = ChatRepositoryDrainHost(this)
	internal val presenceHost: PresenceHost = ChatRepositoryPresenceHost(this)
	internal val presence = PresenceOps(presenceHost)
	internal val sessions = SessionOps(ChatRepositorySessionHost(this), ports, mutationJournal)
	internal val sandboxContainers by lazy {
		SandboxContainerGateway(_state) { block -> repoScope.launch(kotlinx.coroutines.Dispatchers.IO) { block() } }
	}
	internal val containers = ContainerOps(ChatRepositoryContainerHost(this))
	internal val renameOps = RenameOps(ChatRepositoryRenameHost(this))
	// Staged invite secrets remain memory-only.
	internal val enrollInvites = java.util.concurrent.ConcurrentHashMap<String, EnrollInvite>()
	internal val approvalNonces = mutableMapOf<String, String>()
	@Volatile internal var sttsClient: SttsClient? = null

	internal val clearedOnReprovision: List<ClearsOnReprovision>
		get() = listOf(
			this, board, vault, vaultOps, assistantSends, assistantActs, runbookOps, runbooks, presence, trust, drain, playback, phoneHoldOps, phoneCapabilityOps, composedRequests,
			windowOps, symbolViews, windowRequests, rawFileOps, fileOps, deviceOps, liveConsoleOps, automationOps, routineOps, policyOps, mcpOps, radioSettingsOps,
			gatewayEnroll.setups,
		)

	override suspend fun clearInMemory() {
		invalidateClient()
		sttsClient = null
		ownerOpsBoot = null
		ownerOpsValue = null
		keyDeliveryBoot = null
		keyDeliveryValue = null
		mailboxSync.clearInMemory()
		planeFetches.clear()
		forgottenUntil.clear()
		reconciled.clear()
		enrollInvites.clear()
		approvalNonces.clear()
	}

	internal val focusHost: RepositoryFocusHost = ChatRepositoryFocusHost(this)
	internal val sandboxSeeder = ChatRepositorySandboxSeeder(this)
	val isVisible: Boolean get() = focusHost.visible
	// Tombstones mask stale team snapshots.
	internal val forgottenUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()
	internal val reconciled = java.util.Collections.synchronizedSet(mutableSetOf<String>())

	init {
		sessions.armPendingForgetTombstones()
	}

	internal val drain = PollDrain(drainHost, ports, readAnchorSync = presence) { todayRule -> phoneHoldOps.speaks(todayRule) }

	init {
		// Restore held roster first.
		repoScope.launch(Dispatchers.IO) { presence.restoreLastProjection() }
	}

	private val ceremonyCollaborators = ChatRepositoryEnrollCeremonyCollaborators(this)
	private val deviceApprovalCollaborators = ChatRepositoryDeviceApprovalCollaborators(this)
	private val domainAdminCollaborators = ChatRepositoryDomainAdminCollaborators(this)
	private val goalCollaborators = ChatRepositoryGoalCollaborators(this)
	private val scheduledSendCollaborators = ChatRepositoryScheduledSendCollaborators(this)
	private val attachmentCollaborators = ChatRepositoryAttachmentCollaborators(this)
	private val boardCollaborators = ChatRepositoryBoardCollaborators(this)
	private val vaultCollaborators = ChatRepositoryVaultCollaborators(this)
	private val trustCollaborators = ChatRepositoryTrustCollaborators(this)
	private val playbackPort = ChatRepositoryPlaybackPort(this)
	private val playbackCollaborators = ChatRepositoryPlaybackCollaborators(this)
	internal val ceremony = EnrollCeremonyOps(
		store = store,
		identity = ports,
		client = ports,
		collaborators = ceremonyCollaborators,
	)
	internal val devices = DeviceApprovalOps(
		state = _state,
		store = store,
		identity = ports,
		client = ports,
		collaborators = deviceApprovalCollaborators,
	)
	internal val domainAdmin = DomainAdminOps(
		state = _state,
		store = store,
		identity = ports,
		client = ports,
		collaborators = domainAdminCollaborators,
	)
	internal val trust = TrustOps(
		state = _state,
		clientPort = ports,
		identity = ports,
		presence = ports,
		collaborators = trustCollaborators,
		provision = provision,
	)
	internal val playback = PlaybackOps(
		state = _state,
		repoScope = repoScope,
		playback = playbackPort,
		collaborators = playbackCollaborators,
		speaksForHold = { todayRule -> phoneHoldOps.speaks(todayRule) },
	)
	internal fun holdSelf(): HoldSelf? = readyOrNull()?.consoleIdentity?.let { HoldSelf.of(it) }

	internal val phoneHoldOps: PhoneHoldOps = PhoneHoldOps(
		state = _state,
		self = ::holdSelf,
		router = OwnerOpHoldRouter { op ->
			ownerOpsOrNull()?.sign(op)?.let { clientOrNull()?.postOwnerOp(it) }
		},
		applyPlane = { lineage, payload -> drain.applyPlane(PHONE_HOLD_PLANE, lineage, payload) },
		pullPlanes = { drain.pullPlanes() },
		scope = repoScope,
		clearSpeech = { playback.clearForOtherHolder() },
	)
	internal val phoneCapabilityOps = PhoneCapabilityOps(
		platform = AndroidPhoneCapabilityPlatform(applicationContext) { _state.value },
		state = { _state.value },
		self = ::holdSelf,
		scope = repoScope,
		store = store,
		send = { gatewayId, op, opId ->
			clientOrNull()?.sendValueAnswer(gatewayId, op, opId) ?: ConsoleClient.ValueAnswer.Unreachable
		},
	)
	internal val boardOps = BoardOps(
		state = _state,
		repoScope = repoScope,
		filesDir = filesDir,
		collaborators = boardCollaborators,
	)
	internal val vaultOps = VaultOps(
		state = _state,
		repoScope = repoScope,
		collaborators = vaultCollaborators,
		provision = provision,
		valueAnswer = if (isSandbox) ::sandboxVaultAnswer else null,
		policyWritten = { gatewayId -> repoScope.launch { policyOps.refresh(gatewayId) } },
		now = ambient.now,
	)
	internal val runbookOps = RunbookOps(state = _state, host = ChatRepositoryRunbookHost(this), provision = provision)

	internal val editors by lazy { Editors(runbookOps.edits, routineOps.edits, policyOps.edits, automationOps.edits, mcpOps.edits) }
	internal val routineOps = RoutineOps(state = _state, host = ChatRepositoryRoutineHost(this))
	internal val policyOps = PolicyOps(state = _state, host = ChatRepositoryPolicyHost(this))
	internal val automationOps = AutomationOps(state = _state, host = ChatRepositoryAutomationHost(this))
	private val workspaceHost = ChatRepositoryWorkspaceHost(this)
	internal val liveConsoleOps = LiveConsoleOps(host = ChatRepositoryLiveConsoleHost(this, workspaceHost.generation))
	private val deviceHost = ChatRepositoryDeviceHost(this, workspaceHost.generation)
	internal val deviceOps = DeviceOps(host = deviceHost)
	internal val mcpOps = McpOps(state = _state, host = ChatRepositoryMcpHost(this, workspaceHost.generation))
	internal val radioSettingsOps = RadioSettingsOps(host = ChatRepositoryRadioHost(this, workspaceHost.generation))

	internal val phoneRadio = PhoneRadio(
		repoScope,
		if (isSandbox) SandboxBlePlatform() else AndroidBlePlatform(applicationContext),
		object : BindingsStore {
			override fun load(): Map<String, String> =
				store.loadBleBindings()?.let { runIsolated { wireJson.decodeFromString(BindingsSerializer, it) }.getOrNull() }.orEmpty()

			override fun save(bindings: Map<String, String>) = store.saveBleBindings(wireJson.encodeToString(BindingsSerializer, bindings))
		},
		gateway = { deviceHost.gateway },
		now = { System.currentTimeMillis() },
		hold = { SwitchboardService.acquirePassLock(applicationContext, PassOwner.RADIO, RADIO_PASS_MS) },
		release = { SwitchboardService.releasePassLock(PassOwner.RADIO) },
	)

	init {
		repoScope.launch {
			combine(_state.map { it.gateways }.distinctUntilChanged(), deviceOps.views) { roster, views -> roster to views }
				.collect { (roster, views) -> phoneRadio.rosterChanged(roster, views) }
		}
		if (!isSandbox) {
			ContextCompat.registerReceiver(
				applicationContext,
				object : BroadcastReceiver() {
					override fun onReceive(context: Context, intent: Intent) {
						when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
							BluetoothAdapter.STATE_ON -> phoneRadio.radioOn()
							BluetoothAdapter.STATE_OFF -> phoneRadio.radioOff()
						}
					}
				},
				IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
				ContextCompat.RECEIVER_NOT_EXPORTED,
			)
		}
		// Phone records name Gateways.
		repoScope.launch {
			_state.map { it.gateways.reachableIds() }.distinctUntilChanged().collect { live -> for (gatewayId in live) deviceOps.relist(gatewayId) }
		}
	}

	internal val sandboxSetup by lazy { SandboxSetup() }

	internal val deviceSetupOps = run {
		val phone = if (isSandbox) null else AndroidPlugSetupPlatform(applicationContext)
		val platform: SetupPlatform = phone ?: sandboxSetup
		DeviceSetupOps(
			platform = platform,
			gateway = DeviceSetupGateway(deviceOps),
			driverOf = setupDrivers(
				plug = { prefix -> phone?.joinPlug(prefix) ?: sandboxSetup.plug.join(prefix) },
				camera = { prefix -> phone?.joinCamera(prefix) ?: sandboxSetup.camera.join(prefix) },
				held = {
					platform.pending().map { it.credential } +
						vaultCameraCredentials(vaultOps.views().associate { it.id to it.publicTitle }, vaultOps::reveal)
				},
			),
		)
	}
	internal val assistantOps = AssistantOps(state = _state, host = ChatRepositoryAssistantHost(this))
	internal val assistantSendOps = com.atelier_nyaarium.switchboard.assistant.AssistantSendOps(_state, assistantSends) { gatewayId, op ->
		clientOrNull()?.sendValueAnswer(gatewayId, op) ?: ConsoleClient.ValueAnswer.Unreachable
	}
	internal val sessionPromptOps = SessionPromptOps { gatewayId, op ->
		clientOrNull()?.sendValueAnswer(gatewayId, op) ?: ConsoleClient.ValueAnswer.Unreachable
	}
	internal val assistantActOps = com.atelier_nyaarium.switchboard.assistant.AssistantActOps(
		state = _state,
		manager = assistantActs,
		ownerPresent = vaultOps::ownerPresent,
		send = { gatewayId, op, opId ->
			clientOrNull()?.sendValueAnswer(gatewayId, op, opId) ?: ConsoleClient.ValueAnswer.Unreachable
		},
	)
	/** One shared draft writer. */
	// Keep this directory name, since another name would orphan every held draft.
	private val workspaceDrafts = WorkspaceDraftStore(File(filesDir, "window-drafts"), repoScope)
	internal val composedRequests = ComposedRequests(workspaceHost)
	internal val windowOps = WindowOps(host = workspaceHost, drafts = workspaceDrafts, outbox = composedRequests)
	internal val symbolViews = SymbolViews(workspaceHost)
	internal val windowRequests = WindowRequests(
		outbox = composedRequests,
		open = { target, symbolId -> windowOps.openWindow(target, symbolId) is WorkspaceAnswer.Read },
		scope = repoScope,
		now = ambient.now,
	).also { drain.addInboundSubscriber(it) }
	internal val rawFileOps = RawFileOps(host = workspaceHost, drafts = workspaceDrafts, paintTimer = CoroutinePaintTimer())
	// A draft on disk counts; one loads only on open.
	internal val fileOps = WorkspaceFileOps(host = workspaceHost) { target, path ->
		rawFileOps.editOf(target, path)?.edited == true || workspaceDrafts.load(target, DraftKey.File(path)) != null
	}
	internal val attachments = AttachmentOps(
		state = _state,
		persistence = persistence,
		client = ports,
		identity = ports,
		filesDir = filesDir,
		scope = { drain.scope },
		collaborators = attachmentCollaborators,
	)
	internal val scheduled = ScheduledSendOps(
		state = _state,
		persistence = persistence,
		filesDir = filesDir,
		repoScope = repoScope,
		collaborators = scheduledSendCollaborators,
		provision = provision,
	)

	init {
		onScheduledResult = scheduled::onRouterResult
	}
	internal val goals = GoalOps(
		state = _state,
		persistence = persistence,
		repoScope = repoScope,
		sessions = goalCollaborators,
	)

	var onInbound: ((team: String, messages: List<Message>) -> Unit)? = null

	/** Service's callback; no thread row. */
	var onLaunchFailed: ((team: String, line: String) -> Unit)? = null

	/** Set by the service; absent when nothing is drawing a shade. */
	var onRoutinesChanged: (() -> Unit)? = null

	internal fun notifyRoutinesChanged() {
		onRoutinesChanged?.invoke()
	}

	/** The Activity and the assistant panel each hold it while shown. */
	internal val foreground = ForegroundLease(focusHost::onForeground, focusHost::onBackground)

	fun kickPoll() = focusHost.kickPoll()

	internal fun client(): ConsoleClient = provisioningHost.client()

	internal fun clientOrNull(): ConsoleClient? = provisioningHost.clientOrNull()

	internal fun invalidateClient() = provisioningHost.invalidateClient()

	@Volatile var enabledPlugins: (() -> List<com.atelier_nyaarium.switchboard.proto.EnabledPlugin>)? = null

	@Volatile internal var pluginReportPending = false

	var saveTreeUri: String
		get() = store.saveTreeUri
		set(value) {
			store.saveTreeUri = value
		}

	internal fun List<Team>.withoutTombstoned(): List<Team> = filterTombstoned(this, forgottenUntil, System.currentTimeMillis())

	fun seedSandbox(
		teams: List<Team>,
		threads: Map<String, List<Message>>,
		dirs: Map<String, List<String>> = emptyMap(),
		drafts: Map<String, Draft> = emptyMap(),
		goals: Map<String, PendingGoal> = emptyMap(),
		gateways: GatewayRegistry = GatewayRegistry(),
	) = sandboxSeeder.seedSandbox(teams, threads, dirs, drafts, goals, gateways)

	fun seedSandboxVault(drafts: List<com.atelier_nyaarium.switchboard.vault.VaultDraft>) =
		sandboxSeeder.seedSandboxVault(drafts)

	fun setBiometricLock(enabled: Boolean) {
		if (enabled) vaultOps.clearMatchProof()
		store.biometricLock = enabled
		_state.update { it.copy(biometricLock = enabled) }
	}

	internal fun append(team: String, msg: Message): Long {
		var newId = 0L
		_state.update { s ->
			val existing = s.threads[team].orEmpty()
			newId = nextRowId(existing, s.idFloors[team])
			val next = existing + msg.copy(id = newId)
			s.copy(threads = s.threads + (team to next)).recomputeUnread(team, next)
		}
		persistence.persistThreads()
		return newId
	}

	/** Peer rows drained before the assistant was known go quiet once it is. */
	internal fun quietAssistantPeers() {
		var changed = false
		_state.update { s -> s.withAssistantPeersQuiet().also { changed = it !== s } }
		if (changed) persistence.persistThreads()
	}

	internal fun appendInbound(team: String, msg: Message, beforeCommit: () -> Unit = {}): Boolean {
		if (!msg.isPeer) _state.update { it.copy(wakingTeams = it.wakingTeams - team) }
		if (msg.seq > 0) {
			var folded = false
			_state.update { s ->
				val thread = s.threads[team].orEmpty()
				val idx = thread.indexOfFirst { it.seq == msg.seq && it.epoch == msg.epoch }
				if (idx >= 0) {
					folded = true
					val old = thread[idx]
						val merged = msg.copy(id = old.id, files = Attachments.mergeSentEchoFiles(old.files, msg.files).files)
					val next = thread.toMutableList().also { it[idx] = merged }
					s.copy(threads = s.threads + (team to next)).recomputeUnread(team, next)
				} else {
					folded = false
					s
				}
			}
			if (folded) {
				persistence.persistThreads()
				return false
			}
		}
		beforeCommit()
		append(team, msg)
		return true
	}

	internal fun reconcileSent(team: String, echo: Message) {
		var handled = false
		var swallowed = false
		var deleteSrcs: List<String> = emptyList()
		_state.update { s ->
			val thread = s.threads[team].orEmpty()
			val idx = sentEchoMatch(thread, echo)
			swallowed = false
			if (idx >= 0) {
				handled = true
				val old = thread[idx]
				val merge = Attachments.mergeSentEchoFiles(old.files, echo.files)
				deleteSrcs = merge.deleteSrcs
				val next = thread.toMutableList().also { it[idx] = echo.copy(id = old.id, files = merge.files) }
				s.copy(threads = s.threads + (team to next))
			} else {
				handled = false
				deleteSrcs = emptyList()
				s.swallowEcho(echo)?.also { swallowed = true } ?: s
			}
		}
		if (handled) {
			persistence.persistThreads()
			attachments.scheduleAttachmentDelete(deleteSrcs)
		} else if (!swallowed) {
			append(team, echo)
		}
	}

	internal companion object {
		const val CHIME_SILENT = "silent"

		const val POLL_INTERVAL_MS = 5_000L
		const val PARK_SLACK_MS = 5_000L
		const val BACKGROUND_TICK_MS = 30_000L
		const val FORGET_TOMBSTONE_MS = ConsoleHttp.DEFAULT_OWNER_OP_TIMEOUT_MS + 5_000L
		internal const val FORGET_RETRY_MS = 30_000L
		const val MAX_OUTGOING_BYTES = Protocol.MAX_BLOB_BYTES

		internal const val MAX_ATTACHMENT_FETCH_TRIES = 5

		internal const val STALE_BLOB_MAX_AGE_MS = 24 * 60 * 60 * 1000L

		internal const val BOARD_FETCH_GIVE_UP = 3


		internal const val SCHEDULED_SEND_MAX_HORIZON_MS = 30L * 24 * 60 * 60_000L

		internal const val SPAWN_RETRY_WINDOW_MS = 40_000L

		/** One launch per build. */
		internal const val SPAWN_HOLD_CAP_MS = 30L * 60_000L
	}
}
