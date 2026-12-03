// The session sockets and the held-delivery handover that rides them.

import type { AgentBackendId } from "../../shared/agent-backend.js";
import type { Ambient } from "../../shared/ambient.js";
import type { Advert } from "../../shared/ble-recognition.js";
import type { ClaudeTurnResultFrame } from "../../shared/host-op.js";
import type { DeviceAdvertFrame } from "../../shared/schemasDeviceBluetooth.js";
import type { RadioRepairFrame } from "../../shared/schemasRadio.js";
import { pushesBaseline, readsOwnState } from "../../shared/session-harness.js";
import { ChannelDeliveryCoordinator, type ChannelDeliveryObserver } from "../channelDelivery.js";
import { createSessionControlPlane, type SessionControlPlane } from "../sessionControlPlane.js";
import { createWebSocketHandlers } from "../websocket.js";
import { createWorkspacePlane, type WorkspacePlane } from "../workspacePlane.js";
import type { AgentsStage } from "./composeAgents.js";
import type { FederationStage } from "./composeFederation.js";
import type { HostStage } from "./composeHost.js";
import type { SessionsStage } from "./composeSessions.js";
import type { StoresStage } from "./composeStores.js";
import type { WorkflowsStage } from "./composeWorkflows.js";

const HEARTBEAT_INTERVAL_MS = 30000;
const MISSED_PINGS_LIMIT = 2;

export interface WebSocketsStageDeps {
	hostWsToken?: string;
	ambient: Ambient;
	stores: Pick<StoresStage, "pendingDeliveries" | "daemonCapabilityStore">;
	sessions: Pick<
		SessionsStage,
		| "registry"
		| "conversationRegistry"
		| "knownTeamPaths"
		| "offlineCatalog"
		| "hostSpawnPoints"
		| "presence"
		| "sessionStore"
		| "sessionAuthority"
		| "purgeQueue"
	>;
	host: Pick<
		HostStage,
		"wakeCoordinator" | "hostOpCoordinator" | "pushPresenceWatch" | "pushDeviceWatch" | "readLiveness"
	>;
	agents: Pick<AgentsStage, "stacks">;
	workflows: Pick<WorkflowsStage, "hostRegistering" | "hostRegistered" | "catalogChanged" | "claudeTurnResult">;
	federation: Pick<FederationStage, "channelDeliveryAck">;
	/** Composes after routes. */
	retireStaging?: (blobIds: string[]) => void;
	observer: ChannelDeliveryObserver;
	ingestDeviceAdvert?: (mac: string, advert: Advert, at: number) => void;
	/** From the live daemon alone. */
	radioRepair?: (frame: RadioRepairFrame) => void;
	onSessionConfirmed?: (team: string) => void;
}

export interface WebSocketsStage {
	channelDeliveries: ChannelDeliveryCoordinator;
	wsHandlers: ReturnType<typeof createWebSocketHandlers>;
	workspacePlane: WorkspacePlane;
	sessionControl: SessionControlPlane;
	/** A compaction ended for a CLI no hook hands its baseline. */
	onBaselineDue: (listener: (team: string) => void) => void;
	onRestartPending: (listener: (team: string, pending: boolean) => void) => void;
}

export function ingestDeviceAdvertFromCurrentHost(
	host: Pick<HostStage, "readLiveness">,
	frame: DeviceAdvertFrame,
	socket: object,
	ingest: (mac: string, advert: Advert, at: number) => void,
): void {
	if (host.readLiveness().socket !== socket) return;
	for (const observation of frame.observations) ingest(observation.mac, observation.advert, observation.at);
}

export function composeWebSockets(deps: WebSocketsStageDeps): WebSocketsStage {
	const { sessions, stores, host, agents, federation, ambient, workflows } = deps;
	const compacting = new Set<string>();
	const baselinePushed = (team: string) => {
		const record = sessions.sessionStore.getByTeam(team);
		return !!record?.harness && pushesBaseline(record.harness);
	};
	/** Its plugin reports its state, not the daemon. */
	const reportsOwnState = (team: string): boolean => {
		const record = sessions.sessionStore.getByTeam(team);
		return !!record?.harness && readsOwnState(record.harness);
	};
	let baselineDue: ((team: string) => void) | undefined;
	let restartPending: ((team: string, pending: boolean) => void) | undefined;
	let hostRegisterPass: Promise<void> = Promise.resolve();
	let hostAgentPass: Promise<void> = Promise.resolve();
	let hostRegisterSocket: object | undefined;
	let hostFamilyReady = true;
	type HostAgentFrame = { socket: object; backend: AgentBackendId; message: Record<string, unknown> };
	let pendingHostFrames: HostAgentFrame[] = [];
	const relays = [...agents.stacks.values()].map((stack) => stack.relay);
	const applyHostFrame = async (frame: HostAgentFrame): Promise<void> => {
		if (host.readLiveness().socket !== frame.socket) return;
		await agents.stacks.get(frame.backend)?.relay.handleHostMessage(frame.message);
	};
	const queueHostFrame = (
		backend: HostAgentFrame["backend"],
		message: Record<string, unknown>,
		socket: object,
	): void => {
		// A replaced socket's frame is not the host's.
		if (socket !== hostRegisterSocket) return;
		const frame = { socket, backend, message };
		if (!hostFamilyReady) {
			pendingHostFrames.push(frame);
			return;
		}
		hostAgentPass = hostAgentPass.then(() => applyHostFrame(frame));
	};
	// Built here because it needs the registry this stage owns, and the socket handler settles onto it.
	const workspacePlane = createWorkspacePlane({
		registry: sessions.registry,
		sessionStore: sessions.sessionStore,
		ambient,
	});
	const sessionControl = createSessionControlPlane({
		registry: sessions.registry,
		sessionStore: sessions.sessionStore,
		ambient,
	});
	const channelDeliveries = new ChannelDeliveryCoordinator({
		store: stores.pendingDeliveries,
		registry: sessions.registry,
		repushHandshake: (team, subId) => wsHandlers.repushHandshake(team, subId),
		retireStaging: deps.retireStaging,
		observer: deps.observer,
	});

	const wsHandlers = createWebSocketHandlers({
		ambient,
		registry: sessions.registry,
		conversationRegistry: sessions.conversationRegistry,
		config: { HEARTBEAT_INTERVAL_MS, MISSED_PINGS_LIMIT, hostWsToken: deps.hostWsToken },
		knownTeamPaths: sessions.knownTeamPaths,
		offlineCatalog: sessions.offlineCatalog,
		hostSpawnPoints: sessions.hostSpawnPoints,
		wakeCoordinator: host.wakeCoordinator,
		hostOpCoordinator: host.hostOpCoordinator,
		workspacePlane,
		sessionControl,
		onTeamConnect: (team, ws) => {
			if (team === "host") {
				// Live daemon re-announces its stages.
				host.wakeCoordinator.failAll();
				hostRegisterSocket = ws;
				hostFamilyReady = false;
				const frames: HostAgentFrame[] = [];
				pendingHostFrames = frames;
				workflows.hostRegistering();
				hostRegisterPass = Promise.all(relays.map((relay) => relay.onHostRegister())).then(() => undefined);
				hostAgentPass = hostRegisterPass.then(async () => {
					if (host.readLiveness().socket !== ws) return;
					while (frames.length > 0) await applyHostFrame(frames.shift()!);
					if (hostRegisterSocket === ws) hostFamilyReady = true;
				});
				void hostAgentPass.then(() => {
					if (host.readLiveness().socket !== ws) return;
					workflows.hostRegistered();
					host.pushPresenceWatch(true);
					host.pushDeviceWatch(true);
					sessions.purgeQueue.kick();
				});
			}
			const handed = channelDeliveries.drain(team);
			if (handed === "migrating") return;
			if (handed > 0) console.log(`[delivery] handed ${handed} held message(s) to ${team}`);
		},
		onHandshakeConfirmed: (team) => deps.onSessionConfirmed?.(team),
		onDeliveryAck: (team, deliveryId) => {
			federation.channelDeliveryAck(team, deliveryId);
			if (channelDeliveries.acknowledge(deliveryId, team) === true) {
				console.log(`[delivery] ${team} confirmed ${deliveryId.slice(0, 8)}`);
			}
		},
		onTeamDisconnect: (team) => {
			if (team === "host") {
				// A plugin's own report outlives the daemon.
				sessions.presence.clearAllWorking(reportsOwnState);
				sessions.presence.markDirty();
			}
		},
		onSpawnPointsChange: () => {
			sessions.presence.markDirty();
			// Container may be live.
			sessions.purgeQueue.kick();
		},
		onPickResolved: (team, harness, sessionId) => sessions.presence.resolvePick(team, harness, sessionId),
		onCatalogChange: (daemonInstanceId) => {
			sessions.presence.markDirty();
			const socket = hostRegisterSocket;
			void hostAgentPass.then(async () => {
				const live = host.readLiveness();
				if (!socket || live.socket !== socket || live.daemonInstanceId !== daemonInstanceId) return;
				await Promise.all(relays.map((relay) => relay.resendRequested(daemonInstanceId)));
				if (host.readLiveness().socket !== socket) return;
				workflows.catalogChanged();
			});
		},
		onDaemonCapabilities: (capabilities) => stores.daemonCapabilityStore.declare(capabilities),
		onAgentHostMessage: (backend, msg, socket) => queueHostFrame(backend, msg, socket),
		onClaudeTurnResult: (frame: ClaudeTurnResultFrame, socket) =>
			hostAgentPass.then(() => {
				if (host.readLiveness().socket !== socket) return;
				return workflows.claudeTurnResult(frame);
			}),
		onPresenceDerive: (team, derived) => {
			// A clear is unknown, not a compaction's end.
			if (!derived) {
				sessions.presence.clearWorkingFor(team);
				return;
			}
			sessions.presence.setWorking(team, derived);
			const wasCompacting = compacting.has(team);
			if (derived.compacting) compacting.add(team);
			else compacting.delete(team);
			if (wasCompacting && !derived.compacting && baselinePushed(team)) baselineDue?.(team);
		},
		onRestartPending: (team, pending) => restartPending?.(team, pending),
		onDeviceAdvert: (frame: DeviceAdvertFrame, socket) => {
			ingestDeviceAdvertFromCurrentHost(host, frame, socket, (mac, advert, at) =>
				deps.ingestDeviceAdvert?.(mac, advert, at),
			);
		},
		onRadioRepair: (frame, socket) => {
			if (host.readLiveness().socket === socket) deps.radioRepair?.(frame);
		},
		sessionStore: sessions.sessionStore,
		auth: sessions.sessionAuthority,
		presenceWriter: {
			establishOnConfirm: (team, args) => sessions.presence.establishOnConfirm(team, args),
			clearLive: (team, subId) => sessions.presence.clearLive(team, subId),
		},
		announcePresenceDirty: () => sessions.presence.markDirty(),
		busyOf: (team) => sessions.presence.busyOf(team),
	});

	return {
		channelDeliveries,
		wsHandlers,
		workspacePlane,
		sessionControl,
		onBaselineDue: (listener) => {
			baselineDue = listener;
		},
		onRestartPending: (listener) => {
			restartPending = listener;
		},
	};
}
