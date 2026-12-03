import type { DomainSnapshot } from "../../shared/admission.js";
import type { Ambient } from "../../shared/ambient.js";
import type { BoardDisposition } from "../../shared/board-authority.js";
import type {
	ConsoleOp,
	CrossDomainConfirmResult,
	CrossDomainListenResult,
	CrossDomainListenStateResult,
	CrossDomainListPeersResult,
	CrossDomainRequestResult,
	CrossDomainUnlinkResult,
	DiscoverCoverage,
} from "../../shared/console-protocol.js";
import type { SignedXDomainLink } from "../../shared/federation-protocol.js";
import type { HostOp, HostOpResult } from "../../shared/host-op.js";
import type { LaunchFailure } from "../../shared/launch-notice.js";
import type { ConsoleAssistantStateResult, TemperatureUnit } from "../../shared/schemasAssistant.js";
import type { ConsoleAssistantSendAnswerResult } from "../../shared/schemasAssistantSend.js";
import type {
	Automation,
	ConsoleAutomationDeleteResult,
	ConsoleAutomationListResult,
	ConsoleAutomationPreviewResult,
	ConsoleAutomationPutResult,
	ConsoleAutomationRunResult,
} from "../../shared/schemasAutomation.js";
import type { ConsoleAutomationCheckResult, ConsoleAutomationSaveResult } from "../../shared/schemasAutomationSave.js";
import type { ContentEnvelope } from "../../shared/schemasContentKey.js";
import type { DeviceConsoleOp, DeviceConsoleResult } from "../../shared/schemasDevices.js";
import type { PhoneCapabilityAnswer } from "../../shared/schemasPhoneCapabilities.js";
import type { HolderKey } from "../../shared/schemasPhoneHold.js";
import type {
	AuthorizationPolicy,
	ConsolePolicyDeleteResult,
	ConsolePolicyListResult,
	ConsolePolicyPutResult,
} from "../../shared/schemasPolicy.js";
import type { SessionPrompt } from "../../shared/schemasPresence.js";
import type {
	ConsoleRoutineDeleteResult,
	ConsoleRoutineListResult,
	ConsoleRoutineNextResult,
	ConsoleRoutineOccurrenceResult,
	ConsoleRoutinePutResult,
	ConsoleRoutineRunResult,
	Routine,
} from "../../shared/schemasRoutine.js";
import type { Runbook } from "../../shared/schemasRunbook.js";
import type { ConsoleScriptParseResult, ConsoleScriptPrintResult } from "../../shared/schemasScript.js";
import type {
	ConsoleVaultAnswerEntryResult,
	ConsoleVaultAnswerResult,
	VaultDecision,
	VaultEntryTier,
	VaultGrant,
	VaultRemember,
} from "../../shared/schemasVault.js";
import type { SessionControlOp, SessionControlResult } from "../../shared/session-control.js";
import type { SessionHarness } from "../../shared/session-harness.js";
import type { SessionStore } from "../../shared/session-store.js";
import type { GatewaySpawnPoints, TeamInfo } from "../../shared/types.js";
import type { WorkspaceOp, WorkspaceOpResult } from "../../shared/workspace-op.js";
import type { LiveConsoleOwner } from "../compose/composeLiveConsole.js";
import type { DeliverToOwner } from "../consolePushOps.js";
import type { RadioConsole } from "../devices/radioRepair.js";
import type { RoutineRun } from "../launchRecords.js";
import type { McpConsole } from "../mcp/mcpService.js";
import type { SessionCuts } from "../sessionCuts.js";
import type { WakeResult } from "../wake.js";
import type { LaunchOpts, WakeFlight } from "../wakeService.js";
import type { WorkspaceChange } from "../workspaceAwareness.js";
import type { ConversationRegistry, TeamRegistry } from "../wsTypes.js";
import type { DurableOpStore } from "./durableOpStore.js";

/** This build holds no stage for the op. */
export class NotServedError extends Error {}

/** Route refusal. */
export class SendRefusedError extends Error {
	constructor(
		message: string,
		readonly status: number,
	) {
		super(message);
	}

	/** 503 accepted nothing. */
	get retryable(): boolean {
		return this.status === 503;
	}
}

export interface ConsoleRoutes {
	// Owner-only console door.
	/** `scheduled`: a routine's, which never reads as the owner present. */
	sendFromOwner: (
		body: Record<string, unknown>,
		options?: { scheduled?: true; launching?: true },
	) => Promise<Response>;
	// The key that send will anchor on, for an answer owed before it resolves.
	ownerSessionKey: (to: string, targetDomain?: string) => string;
	respond: (
		req: Request,
		body: Record<string, unknown>,
		opts?: { consoleSender?: boolean; onFederatedSettled?: (ok: boolean) => void },
	) => Response;
	teams: () => Response;
	discover: (url?: URL) => Promise<Response>;
	// Discovery spans every same-Domain Gateway.
	discoverFull: () => Promise<{
		teams: TeamInfo[];
		coverage: DiscoverCoverage;
		/** Absent means unadvertised, not empty. */
		spawnPoints?: GatewaySpawnPoints[];
	}>;
	// The sole mailbox writer converges delivery across same-Domain Gateways.
	deliverToOwner: DeliverToOwner;
}

export type TrustedCatalogProject = (name: string) => boolean;

export interface SendRouteJson {
	session_id?: string;
	status?: string;
	error?: string;
}

export interface ConsoleHandlerDeps {
	/** What a spawn point runs; undefined until the daemon said. */
	installedAt?: (spawn: string) => readonly SessionHarness[] | undefined;
	registry: TeamRegistry;
	conversationRegistry: ConversationRegistry;
	routes: ConsoleRoutes;
	// Session ids use the composite Gateway and name key.
	localGatewayId: string;
	localDomainId: string;
	ambient: Pick<Ambient, "now" | "newId" | "setTimer" | "clearTimer">;
	sendBoundMs?: number;
	createSessionBoundMs?: number;
	// Catalog projects cannot be claimed by device sessions.
	isTrustedCatalogProject?: TrustedCatalogProject;
	dropSessionResume?: (team: string, boardDisposition: BoardDisposition) => void;
	sessionStore?: Pick<
		SessionStore,
		| "getByTeam"
		| "paneHolder"
		| "teamOf"
		| "adoptById"
		| "adoptOrReattach"
		| "mintOrReattach"
		| "hostWorkdirHint"
		| "forget"
		| "rename"
		| "ensureBindToken"
	>;
	// Keyring snapshots send only when the version changes.
	domain?: () => { version: string; snapshot: DomainSnapshot } | null;
	relayToHost?: (op: HostOp) => Promise<HostOpResult>;
	promptOf?: (team: string) => SessionPrompt | undefined;
	tryWakeTeam?: (team: string, opts?: { retain?: true }) => Promise<WakeResult>;
	/** A create's one road. */
	beginLaunch?: (team: string, opts: LaunchOpts) => WakeFlight;
	/** Reports the launch's end. */
	watchOwnerLaunch?: (team: string, launchId: string) => void;
	/** Joins a routine run to the launch; false when unrecorded. */
	watchRoutineLaunch?: (team: string, run: RoutineRun, launchId?: string) => boolean;
	/** A run still owed its launch's end. */
	awaitsLaunch?: (run: RoutineRun) => boolean;
	isLive?: (team: string) => boolean;
	/** A flight or an unsettled launch record. */
	launching?: (team: string) => boolean;
	// Closing a team during wake must refuse.
	isWakeInFlight?: (team: string) => boolean;
	crossDomain?: CrossDomainConsoleHandlers;
	unlinkDomain?: (domainId: string) => CrossDomainUnlinkResult;
	untrustOwner?: (ownerSignPub: string) => CrossDomainUnlinkResult;
	durableOpStore?: DurableOpStore;
	vault?: VaultConsoleHandlers;
	runbooks?: RunbookConsoleHandlers;
	routines?: RoutineConsoleHandlers;
	policies?: PolicyConsoleHandlers;
	cuts?: Pick<SessionCuts, "plan" | "start" | "running">;
	/** Absent before the socket stage composes, which refuses every workspace op. */
	workspaceAsk?: (team: string, op: WorkspaceOp) => Promise<WorkspaceOpResult>;
	/** Asks a session's plugin. */
	sessionControlAsk?: (team: string, op: SessionControlOp, key: string) => Promise<SessionControlResult>;
	/** A landed phone write, told to the session it changed. */
	workspaceChanged?: (team: string, change: WorkspaceChange) => void;
	onSessionEnded?: (team: string) => void;
	/** The refusal reason, or null. */
	forgetRefusal?: (team: string) => string | null;
	assistant?: AssistantConsoleHandlers;
	automations?: AutomationConsoleHandlers;
	devices?: DeviceConsole;
	mcp?: McpConsole;
	radio?: RadioConsole;
	liveConsole?: LiveConsoleOwner;
}

export type DeviceConsole = <Op extends DeviceConsoleOp>(op: Op) => Promise<DeviceConsoleResult<Op["kind"]>>;

/** A refusal throws. */
export interface AssistantConsoleHandlers {
	state: () => ConsoleAssistantStateResult;
	setServiceGrants: (sourceId: string, entryIds: string[]) => Promise<ConsoleAssistantStateResult>;
	setSafety: (approveEverySend: boolean) => Promise<ConsoleAssistantStateResult>;
	setTemperatureUnit: (temperatureUnit: TemperatureUnit) => Promise<ConsoleAssistantStateResult>;
	setSourceEnabled: (sourceId: string, enabled: boolean) => Promise<ConsoleAssistantStateResult>;
	/** Bounded by the send wait. */
	checkSource: (sourceId: string, from: string, opId: string) => Promise<ConsoleAssistantStateResult>;
	/** One delivery; collect outcome. */
	answerSend: (requestId: string, decision: "approve" | "deny", note?: string) => ConsoleAssistantSendAnswerResult;
	answerPhone: (
		requestId: string,
		answer: PhoneCapabilityAnswer,
		signer: HolderKey,
	) => Promise<{ ok: boolean; reason?: string }>;
	answerAct: (requestId: string, decision: "approve" | "deny", note?: string) => { ok: boolean; reason?: string };
}

/** A put or delete answers its refusal; a preview throws. */
export interface AutomationConsoleHandlers {
	list: () => ConsoleAutomationListResult;
	put: (automationId: string, automation: Automation, base: number, confirmed: boolean) => ConsoleAutomationPutResult;
	save: (op: Omit<Extract<ConsoleOp, { kind: "automation_save" }>, "kind">) => ConsoleAutomationSaveResult;
	/** A save's answer, nothing written. */
	check: (op: Omit<Extract<ConsoleOp, { kind: "automation_check" }>, "kind">) => ConsoleAutomationCheckResult;
	remove: (automationId: string, base: number) => ConsoleAutomationDeleteResult;
	/** Fill text; check condition. */
	preview: (
		request: Omit<Extract<ConsoleOp, { kind: "automation_preview" }>, "kind">,
	) => Promise<ConsoleAutomationPreviewResult>;
	/** Once by hand, under its call id. */
	run: (automationId: string, callId: string) => ConsoleAutomationRunResult;
	/** Steps as script; writes nothing. */
	scriptPrint: (request: Omit<Extract<ConsoleOp, { kind: "script_print" }>, "kind">) => ConsoleScriptPrintResult;
	/** A script as steps; writes nothing. */
	scriptParse: (request: Omit<Extract<ConsoleOp, { kind: "script_parse" }>, "kind">) => ConsoleScriptParseResult;
}

export interface PolicyConsoleHandlers {
	list: () => ConsolePolicyListResult;
	/** `base` absent on create. */
	put: (policy: AuthorizationPolicy, base?: number) => ConsolePolicyPutResult;
	remove: (policyId: string, base: number) => ConsolePolicyDeleteResult;
	enable: (policyId: string, enabled: boolean, base: number) => ConsolePolicyPutResult;
}

export interface RunbookConsoleHandlers {
	/** The fire reads one by id; every other reader takes the list. */
	get: (runbookId: string) => Runbook | null;
	list: () => { runbooks: Runbook[] };
	put: (
		runbook: Runbook,
		options?: { base?: number; overwrite?: boolean },
	) => { stored: boolean; revision: number; runbook?: Runbook; reason?: string };
	remove: (runbookId: string) => { deleted: boolean };
}

export interface RoutineConsoleHandlers {
	list: () => ConsoleRoutineListResult;
	/** `base` is the revision the editor was opened at, absent on a first save. */
	put: (routine: Routine, base?: number) => ConsoleRoutinePutResult;
	/** What a candidate would next run at, so recurrence stays in one implementation. */
	nextAt: (routine: Routine) => ConsoleRoutineNextResult;
	remove: (routineId: string) => ConsoleRoutineDeleteResult;
	enable: (routineId: string, enabled: boolean, base: number) => ConsoleRoutinePutResult;
	runNow: (routineId: string, occurrenceId: string) => Promise<ConsoleRoutineOccurrenceResult>;
	/** A fresh run at the gateway's `now`, which is why it answers the occurrence it opened. */
	run: (routineId: string) => Promise<ConsoleRoutineRunResult>;
	dismiss: (routineId: string, occurrenceId: string) => ConsoleRoutineOccurrenceResult;
}

export interface VaultConsoleHandlers {
	answer: (
		requestId: string,
		decision: VaultDecision,
		value?: ContentEnvelope,
		note?: string,
	) => ConsoleVaultAnswerResult;
	answerEntry: (answer: {
		requestId: string;
		entryId: string;
		decision: VaultEntryTier;
		remember?: VaultRemember;
	}) => Promise<ConsoleVaultAnswerEntryResult>;
	grants: () => { grants: VaultGrant[] };
	revoke: (grantId: string) => { revoked: boolean };
}

export interface CrossDomainConsoleHandlers {
	listen: () => CrossDomainListenResult;
	request: (args: {
		listeningToken: string;
		pin: string;
		requesterOwnerSignPub: string;
		requesterDomainId: string;
	}) => Promise<CrossDomainRequestResult>;
	confirm: (args: { pin: string; mySignedLink: SignedXDomainLink }) => CrossDomainConfirmResult;
	cancel: (args: { listeningToken?: string; pin?: string }) => boolean;
	listenState: (listeningToken: string) => CrossDomainListenStateResult;
	listPeers: () => CrossDomainListPeersResult;
}

export function friendlyPeekError(error?: string, kind?: HostOpResult["errorKind"]): string {
	const raw = error ?? "peek failed";
	if (kind === "absent") return `No session running - it may be starting or has stopped: ${raw}`;
	return raw;
}

// Ambiguous host failures must not roll back a possibly running launch.
export class CreateSessionAmbiguousError extends Error {}

/** A launch the daemon said will not come up. */
export class CreateSessionFailedError extends Error {
	constructor(
		message: string,
		readonly failure: LaunchFailure,
	) {
		super(message);
	}
}

export const FAKE_REQ = new Request("http://gateway/console");
