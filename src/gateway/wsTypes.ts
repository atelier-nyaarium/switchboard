import type { ServerWebSocket } from "bun";
import type { AgentBackendId } from "../shared/agent-backend.js";
import type { Ambient } from "../shared/ambient.js";
import type { Capability } from "../shared/capabilities.js";
import type { ClaudeTurnResultFrame } from "../shared/host-op.js";
import type { HostSpawnState } from "../shared/host-spawn.js";
import type { DeviceAdvertFrame } from "../shared/schemasDeviceBluetooth.js";
import type { DerivedPresence } from "../shared/schemasPresence.js";
import type { RadioRepairFrame } from "../shared/schemasRadio.js";
import type { SessionControlResult } from "../shared/session-control.js";
import type { HarnessWord, SessionHarness } from "../shared/session-harness.js";
import type { SessionStore } from "../shared/session-store.js";
import type { ConnectionMode, WebSocketConfig } from "../shared/types.js";
import type { WorkspaceOpResult } from "../shared/workspace-op.js";
import type { SessionAuthority } from "./sessionAuthority.js";
import type { WakeCoordinator } from "./wake.js";

export type TeamRegistry = Map<string, Map<string, ServerWebSocket<WsData>>>;
export type ConversationRegistry = Map<string, ServerWebSocket<WsData>>;

export interface WebSocketDeps {
	ambient: Pick<Ambient, "now" | "newId" | "setInterval">;
	registry: TeamRegistry;
	conversationRegistry: ConversationRegistry;
	knownTeamPaths: Map<string, string>;
	offlineCatalog: Map<string, string>;
	hostSpawnPoints?: HostSpawnState;
	wakeCoordinator: WakeCoordinator;
	hostOpCoordinator?: {
		settle: (
			reqId: string,
			result: { ok: boolean; result?: unknown; error?: string; errorKind?: "absent" | "failure" },
		) => void;
		failAll: (error: string) => void;
	};
	/** Structural, not the class, so the handler tests need no plane built. */
	workspacePlane?: {
		settle: (socket: ServerWebSocket<WsData>, reqId: string, result: WorkspaceOpResult) => boolean;
		dropped: (socket: ServerWebSocket<WsData>) => number;
	};
	/** Structural, as the workspace plane is. */
	sessionControl?: {
		settle: (socket: ServerWebSocket<WsData>, reqId: string, result: SessionControlResult) => boolean;
		dropped: (socket: ServerWebSocket<WsData>) => number;
	};
	config: WebSocketConfig;
	onTeamConnect?: (team: string, ws: ServerWebSocket<WsData>) => void;
	onHandshakeConfirmed?: (team: string) => void;
	onTeamDisconnect?: (team: string) => void;
	onDeliveryAck?: (team: string, deliveryId: string) => void;
	onCatalogChange?: (daemonInstanceId: string | undefined) => void;
	/** Container state moved between catalogs. */
	onSpawnPointsChange?: () => void;
	/** The daemon named a pending create's CLI. */
	/** Session id, when daemon-minted. */
	onPickResolved?: (team: string, harness: SessionHarness, sessionId?: string) => void;
	onPresenceDerive?: (team: string, derived: DerivedPresence | undefined) => void;
	onDeviceAdvert?: (frame: DeviceAdvertFrame, socket: object) => void;
	onRadioRepair?: (frame: RadioRepairFrame, socket: object) => void;
	/** A session's pane waits on a restart to apply an installed update. */
	onRestartPending?: (team: string, pending: boolean) => void;
	onVirtualPeerEvicted?: (conversationId: string) => void;
	onDaemonCapabilities?: (capabilities: Capability[]) => void;
	/** `socket` is the one the frame arrived on. */
	onAgentHostMessage?: (backend: AgentBackendId, msg: Record<string, unknown>, socket: object) => void;
	onClaudeTurnResult?: (frame: ClaudeTurnResultFrame, socket: ServerWebSocket<WsData>) => Promise<void>;
	sessionStore?: SessionStore;
	auth?: SessionAuthority;
	presenceWriter?: {
		establishOnConfirm: SessionStore["establishOnConfirm"];
		clearLive: SessionStore["clearLive"];
	};
	announcePresenceDirty?: () => void;
	/** Working, at its limit or prompted; undefined until derived. Holds the handshake. */
	busyOf?: (team: string) => boolean | undefined;
}

export interface WsData {
	teamName: string | null;
	subId: string;
	conversationId: string | null;
	mode: ConnectionMode;
	version?: string;
	claudeSessionId?: string;
	/** The register's CLI word. */
	harness?: HarnessWord;
	cwdName?: string;
	/** The agent process running the plugin, as the register named it. */
	agentPid?: number;
	daemonInstanceId?: string;
	catalogProjects?: ReadonlySet<string>;
	/** Daemon names launches; untagged results refused. */
	launchIds?: boolean;
	boundToken?: string;
	missedPings: number;
	isStale: boolean;
	handshakeConfirmed: boolean;
	proxyProject?: string;
	proxyAuth?: string;
	virtual?: boolean;
}

export const RESERVED_TEAM_NAMES = new Set(["host"]);

// Bounds waiting for post-wake registration.
export const REGISTER_WINDOW_MS = 60_000;

// Covers post-wake registration and duplicate delivery.
export const HANDSHAKE_REPUSH_DEDUPE_MS = 30_000;

// Caps prompts because conversationId is spoofable.
export const HANDSHAKE_REPUSH_MAX_ATTEMPTS = 5;

// Lets late answers confirm while expiring reply blocking.
export const HANDSHAKE_PENDING_TTL_MS = 600_000;
export type HandshakeRepushOutcome = "pushed" | "throttled" | "capped" | "no-pending" | "socket-gone";

export function getAllActiveWs(subs: Map<string, ServerWebSocket<WsData>>): ServerWebSocket<WsData>[] {
	const result: ServerWebSocket<WsData>[] = [];
	for (const [, ws] of subs) {
		if (ws.readyState === 1) result.push(ws);
	}
	return result;
}

export function getAllActiveRealWs(subs: Map<string, ServerWebSocket<WsData>>): ServerWebSocket<WsData>[] {
	return getAllActiveWs(subs).filter((ws) => !ws.data.virtual);
}

export function resolveLiveIncarnation(
	registry: TeamRegistry,
	sessionStore: SessionStore | undefined,
	team: string,
): ServerWebSocket<WsData> | undefined {
	const canonical = getAllActiveRealWs(registry.get(team) ?? new Map());
	const confirmedCanonical = canonical.find((s) => s.data.handshakeConfirmed);
	if (confirmedCanonical) return confirmedCanonical;
	const alias = sessionStore?.resolveLive(team);
	if (alias) {
		const s = registry.get(alias.team)?.get(alias.subId);
		// Require the stamped incarnation to remain confirmed.
		if (s && s.readyState === 1 && !s.data.virtual && s.data.handshakeConfirmed) return s;
	}
	return canonical[0];
}
