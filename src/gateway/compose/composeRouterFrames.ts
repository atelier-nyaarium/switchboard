// The Router frames this Gateway answers, and the console dispatcher behind the value op.

import { z } from "zod";
import type { Ambient } from "../../shared/ambient.js";
import { ASSISTANT_TEAM } from "../../shared/assistant-session.js";
import type { BoardDisposition } from "../../shared/board-authority.js";
import { assistantHomeAadKind, opPayloadAadKind } from "../../shared/content-envelope.js";
import { ValueOpFrameSchema } from "../../shared/router-protocol.js";
import {
	AssistantHomeFrameSchema,
	type AssistantHomeRecord,
	AssistantHomeRecordSchema,
	AssistantHomeSealedSchema,
	readableSealed,
} from "../../shared/schemasAssistantHome.js";
import { ConsoleOpSchema, DELIVERY_OP_KINDS, VALUE_OP_KINDS } from "../../shared/schemasConsoleOp.js";
import { ContentEnvelopeSchema } from "../../shared/schemasContentKey.js";
import { PhoneHoldFrameSchema, PhoneHoldPlaneSchema } from "../../shared/schemasPhoneHold.js";
import { OP_REASON_NOT_SERVED } from "../../shared/wire-vocabulary.js";
import { WAKE_BUSY } from "../assistant/sourceLane.js";
import type { FederationSlice, RouterFrameHandlers } from "../boot.js";
import { createConsoleDispatcher } from "../console/consoleHandler.js";
import { NotServedError } from "../console/consoleTypes.js";
import { createCrossDomainHandshakePump } from "../federation/crossDomainHandshake.js";
import { createGatewayRelayHandler, createGatewayRelayPump } from "../federation/gatewayRelay.js";
import { fireAndForget } from "../fireAndForget.js";
import { OWNER_LAUNCH_KEY, type RoutineRun } from "../launchRecords.js";
import type { McpService } from "../mcp/mcpService.js";
import { createRegistrationRead } from "../router/registrationRead.js";
import { composeValueResult } from "../router/valueResult.js";
import { createRoutineExecution } from "../routines/execution.js";
import type { SessionCuts } from "../sessionCuts.js";
import type { SessionEnd } from "../sessionEnd.js";
import { resolveLiveIncarnation } from "../wsTypes.js";
import type { AssistantStage } from "./composeAssistant.js";
import type { AwarenessStage } from "./composeAwareness.js";
import type { DeviceStage } from "./composeDevices.js";
import type { HostStage } from "./composeHost.js";
import type { RouterPresenceBuild } from "./composeRouterPresence.js";
import type { GatewayRoutes } from "./composeRoutes.js";
import type { RoutineStage } from "./composeRoutines.js";
import type { RunbookStage } from "./composeRunbooks.js";
import type { SessionsStage } from "./composeSessions.js";
import type { StoresStage } from "./composeStores.js";
import type { VaultStage } from "./composeVault.js";
import type { WorkflowsStage } from "./composeWorkflows.js";
import type { FederationContext } from "./federationContext.js";

export interface RouterFramesStageDeps {
	localGatewayId: string;
	wakeTimeoutMs: number;
	ambient: Ambient;
	context: FederationContext;
	stores: Pick<StoresStage, "jobs" | "durableOpStore">;
	sessions: Pick<
		SessionsStage,
		"registry" | "conversationRegistry" | "isTrustedCatalogProject" | "presence" | "sessionStore"
	>;
	host: Pick<HostStage, "relayToHost" | "wakeService" | "wakeCoordinator" | "installedAt">;
	sessionEnd: SessionEnd;
	routes: () => GatewayRoutes;
	vault: Pick<VaultStage, "console" | "sessionEnded">;
	runbooks: Pick<RunbookStage, "console">;
	routines: Pick<RoutineStage, "console" | "bindExecution" | "sessionEnded">;
	cuts: Pick<SessionCuts, "plan" | "start" | "running">;
	/** What a close ends, the one list. */
	sessionClosed: (team: string) => void;
	policies: Pick<import("./composePolicies.js").PolicyStage, "console">;
	automations: import("../console/consoleTypes.js").AutomationConsoleHandlers;
	devices: Pick<DeviceStage, "console">;
	mcp: Pick<McpService, "console">;
	radio: Pick<import("../devices/radioRepair.js").RadioRepair, "console">;
	liveConsole: Pick<import("./composeLiveConsole.js").LiveConsoleStage, "console">;
	workspacePlane: Pick<import("../workspacePlane.js").WorkspacePlane, "ask">;
	sessionControl: Pick<import("../sessionControlPlane.js").SessionControlPlane, "ask">;
	awareness: Pick<AwarenessStage, "awareness" | "workspaceObserve" | "launches">;
	assistant: Pick<
		AssistantStage,
		| "forgetRefusal"
		| "console"
		| "bindWake"
		| "bindNudge"
		| "sessionEnded"
		| "placed"
		| "follow"
		| "bindHome"
		| "followPhoneHold"
		| "phoneHoldLine"
	>;
	workflows: Pick<WorkflowsStage, "forgetSession">;
}

const HOME_READ_RETRY_MS = 10_000;
const HomeReadAnswerSchema = z.object({ record: AssistantHomeRecordSchema.nullable() });

/** False for a kind no schema here names. */
const servedKind = (raw: unknown): boolean => {
	const kind = typeof raw === "object" && raw !== null ? (raw as { kind?: unknown }).kind : undefined;
	return typeof kind !== "string" || VALUE_OP_KINDS.has(kind) || DELIVERY_OP_KINDS.has(kind);
};

export interface RouterFramesBuild extends RouterFrameHandlers {
	consoleDelivery: ReturnType<typeof createConsoleDispatcher>["handleDelivery"];
	peerHandleOp: ReturnType<typeof createGatewayRelayHandler>["handleOp"];
}

export interface RouterFramesStage {
	build: (slice: FederationSlice, presence: RouterPresenceBuild) => RouterFramesBuild;
}

export function composeRouterFrames(deps: RouterFramesStageDeps): RouterFramesStage {
	const { context, stores, sessions, host, localGatewayId, ambient } = deps;

	function build(slice: FederationSlice, presence: RouterPresenceBuild): RouterFramesBuild {
		const routes = deps.routes();
		const localDomainId = context.activeDomainId();
		const isLinkedDomain = (domainId: string) => context.isLinkedDomain(domainId);

		const dropSessionResume = (team: string, disposition: BoardDisposition): void => {
			deps.sessionEnd(team, disposition);
		};
		const launches = deps.awareness.launches;
		const isLive = (team: string): boolean =>
			Boolean(resolveLiveIncarnation(sessions.registry, sessions.sessionStore, team));
		// A host blip ends the flight, not the launch.
		const launchingNow = (team: string): boolean =>
			host.wakeService.isWakeInFlight(team) || launches.launching(team);
		const watchRoutineLaunch = (team: string, run: RoutineRun, launchId?: string): boolean =>
			launches.join({
				team,
				address: `${localDomainId}.${localGatewayId}.${team}`,
				...(launchId ? { launchId } : {}),
				created: false,
				sessionKey: `routine:${run.routineId}:${run.scheduledAt}`,
				routine: run,
				foreign: false,
			});
		const onSessionEnded = deps.sessionClosed;
		/** Null when it landed. */
		const nudgeAsOwner = async (
			nudge: { from: string; to: string; body: string; deliveryId: string },
			options: { scheduled?: true } = {},
		) => {
			const res = await deps.routes().sendFromOwner({ ...nudge, channelOnly: true }, options);
			if (res.ok) return null;
			const json = (await res.json().catch(() => ({}))) as { error?: string };
			return json.error ?? `send to "${nudge.to}" failed`;
		};

		const consoleHandler = createConsoleDispatcher({
			installedAt: host.installedAt,
			registry: sessions.registry,
			conversationRegistry: sessions.conversationRegistry,
			routes,
			localGatewayId,
			localDomainId,
			ambient,
			isTrustedCatalogProject: sessions.isTrustedCatalogProject,
			dropSessionResume,
			sessionStore: sessions.presence,
			promptOf: (team) => sessions.presence.promptOf(team),
			domain: () => {
				const snapshot = slice.allowlist.getSnapshot() ?? null;
				return snapshot ? { version: slice.allowlist.version() ?? "", snapshot } : null;
			},
			relayToHost: host.relayToHost,
			tryWakeTeam: (team, opts) => host.wakeService.tryWakeTeam(team, undefined, opts),
			isWakeInFlight: (team) => host.wakeService.isWakeInFlight(team),
			launching: launchingNow,
			isLive,
			watchRoutineLaunch,
			awaitsLaunch: (run) => launches.awaits(run),
			beginLaunch: (team, opts) => host.wakeService.beginWake(team, undefined, opts),
			watchOwnerLaunch: (team, launchId) => {
				const joined = deps.awareness.launches.join({
					team,
					address: `${localDomainId}.${localGatewayId}.${team}`,
					launchId,
					created: false,
					sessionKey: OWNER_LAUNCH_KEY,
					owner: true,
					foreign: false,
				});
				if (!joined) console.warn(`[console] the owner's watch on "${team}" could not be recorded`);
			},
			crossDomain: {
				listen: () => slice.coordinator.listen(),
				request: (args) => slice.coordinator.request(args),
				confirm: (args) => slice.coordinator.confirm(args),
				cancel: (args) => slice.coordinator.cancel(args),
				listenState: (listeningToken) => slice.coordinator.listenState(listeningToken),
				listPeers: () => ({
					peers: slice.crossDomainPeers.all().map((p) => ({
						domainId: p.friendDomainId,
						gatewayId: p.friendGatewayId,
						ownerSignPub: p.friendOwnerSignPub,
					})),
				}),
			},
			unlinkDomain: presence.unlinkDomain,
			untrustOwner: presence.untrustOwner,
			durableOpStore: stores.durableOpStore,
			vault: deps.vault.console,
			runbooks: deps.runbooks.console,
			routines: deps.routines.console,
			policies: deps.policies.console,
			cuts: deps.cuts,
			devices: deps.devices.console,
			mcp: deps.mcp.console,
			radio: deps.radio.console,
			workspaceAsk: deps.workspacePlane.ask,
			sessionControlAsk: deps.sessionControl.ask,
			workspaceChanged: (team, change) =>
				deps.awareness.workspaceObserve([
					{ sessionKey: team, identity: change.path, pre: undefined, post: change },
				]),
			onSessionEnded,
			forgetRefusal: deps.assistant.forgetRefusal,
			assistant: deps.assistant.console,
			automations: deps.automations,
			liveConsole: deps.liveConsole.console,
		});

		// A busy assistant is not woken; the lane polls again from its checkpoint.
		deps.assistant.bindWake(async (event) =>
			sessions.presence.busyOf(ASSISTANT_TEAM) === true ? WAKE_BUSY : deps.routes().deliverEvent(event),
		);
		deps.assistant.bindNudge((nudge) => nudgeAsOwner({ ...nudge, to: ASSISTANT_TEAM }));
		deps.assistant.bindHome({
			open: (record) => openHome(record),
			report: async (mark) => {
				const answer = await slice.routerClient.callInboxTool("assistant_home_report", mark);
				const accepted = (answer.result as { accepted?: unknown } | undefined)?.accepted;
				if (answer.error || typeof accepted !== "boolean") return "retry";
				return accepted ? "accepted" : "dropped";
			},
			endSession: () => consoleHandler.forgetAssistant(),
		});

		/** Bound to its Gateway and version; replays do not open. */
		function openHome(record: AssistantHomeRecord) {
			const ownerSignPub = slice.allowlist.ownerSignPub;
			const domainId = context.domainId();
			if (record.gatewayId === null || record.sealed === null)
				return { kind: "refused" as const, reason: "the record names no Gateway" };
			if (!ownerSignPub || !domainId) return { kind: "refused" as const, reason: "federation is not active" };
			const opened = slice.contentKeyStore.open(record.sealed, {
				domainId,
				ownerSignPub,
				epoch: record.sealed.epoch,
				kind: assistantHomeAadKind(record.gatewayId, record.version),
			});
			if (opened.kind === "missing_epoch")
				return {
					kind: "refused" as const,
					reason: `content key epoch ${opened.epoch} is not on this Gateway yet`,
				};
			if (opened.kind !== "ok") return { kind: "refused" as const, reason: "the record could not be opened" };
			let parsed: ReturnType<typeof AssistantHomeSealedSchema.safeParse>;
			try {
				const { sealed, dropped } = readableSealed(JSON.parse(opened.plaintext.toString("utf8")));
				if (dropped > 0)
					console.warn(`[assistant] ${dropped} carried entries this build cannot read were dropped`);
				parsed = AssistantHomeSealedSchema.safeParse(sealed);
			} catch {
				return { kind: "refused" as const, reason: "the record did not parse" };
			}
			if (!parsed.success) return { kind: "refused" as const, reason: "the record did not parse" };
			return { kind: "ok" as const, sealed: parsed.data };
		}

		/** Whole record per registration; recovers missed pushes. */
		const homeRead = createRegistrationRead({
			label: "assistant home read",
			ambient,
			retryMs: HOME_READ_RETRY_MS,
			client: () => slice.routerClient,
			call: () => slice.routerClient.callInboxTool("assistant_home_read", {}),
			apply: async (answer) => {
				const parsed = answer.error ? null : HomeReadAnswerSchema.safeParse(answer.result);
				if (!parsed?.success) return answer.error ?? "answered off its schema";
				await deps.assistant.follow(parsed.data.record, { registered: true });
				return null;
			},
		});
		const phoneHoldRead = createRegistrationRead({
			label: "phone hold read",
			ambient,
			retryMs: HOME_READ_RETRY_MS,
			client: () => slice.routerClient,
			call: () => slice.routerClient.callInboxTool("phone_hold_read", {}),
			apply: (answer) => {
				const parsed = answer.error ? null : PhoneHoldPlaneSchema.safeParse(answer.result);
				if (!parsed?.success) return answer.error ?? "answered off its schema";
				deps.assistant.followPhoneHold(parsed.data);
				return null;
			},
		});
		const assistantHome = (raw: unknown): void => {
			const frame = AssistantHomeFrameSchema.safeParse(raw);
			if (!frame.success) return;
			const followed = deps.assistant.follow(frame.data.record, { registered: false });
			// A push that could not be followed is read again.
			fireAndForget(
				"assistant home",
				followed.catch(() => homeRead.read()),
			);
		};
		const phoneHold = (raw: unknown): void => {
			const frame = PhoneHoldFrameSchema.safeParse(raw);
			if (frame.success) deps.assistant.followPhoneHold({ hold: frame.data.hold, version: frame.data.version });
		};

		deps.routines.bindExecution(
			createRoutineExecution({
				getRunbook: (runbookId) => deps.runbooks.console.get(runbookId),
				busyOf: (team) => sessions.presence.busyOf(team),
				reserveSession: (routine, run) => consoleHandler.reserveRoutineSession(routine, run),
				reserveAssistant: async (run) => {
					if (!deps.assistant.placed()) return { kind: "unplaced" };
					if (isLive(ASSISTANT_TEAM)) return { kind: "ok", team: ASSISTANT_TEAM };
					if (launches.awaits(run)) return { kind: "launching" };
					// The launch's end reaches the run; never relaunched meanwhile.
					if (launchingNow(ASSISTANT_TEAM))
						return watchRoutineLaunch(ASSISTANT_TEAM, run) ? { kind: "launching" } : { kind: "pending" };
					const start = await host.wakeService.beginWake(ASSISTANT_TEAM).started;
					if (start.kind === "launching")
						return watchRoutineLaunch(ASSISTANT_TEAM, run, start.launchId)
							? { kind: "launching" }
							: { kind: "pending" };
					if (!start.result.ok)
						return start.result.failure
							? { kind: "launch_failed", failure: start.result.failure }
							: { kind: "pending" };
					// Home may move during wake.
					return deps.assistant.placed() ? { kind: "ok", team: ASSISTANT_TEAM } : { kind: "unplaced" };
				},
				hasSession: (team) => sessions.presence.getByTeam(team) !== undefined,
				forgetSession: (team) => {
					deps.sessionEnd(team, "release");
				},
				holdLine: deps.assistant.phoneHoldLine,
				deliver: (nudge) => nudgeAsOwner(nudge, { scheduled: true }),
			}),
		);

		const valueOp = (raw: unknown): void => {
			void (async () => {
				const frame = ValueOpFrameSchema.safeParse(raw);
				if (!frame.success) return;
				const ownerSignPub = slice.allowlist.ownerSignPub;
				const domainId = context.domainId();
				const incarnation = slice.routerClient.incarnation();
				if (!ownerSignPub || !domainId || incarnation === null) {
					// No identity, no answer.
					console.warn(`[value-op] ${frame.data.opId} dropped: no active federation identity`);
					return;
				}
				const value = ContentEnvelopeSchema.safeParse(frame.data.value);
				let result: unknown;
				if (!value.success) result = { kind: "refusal", reason: "the value envelope did not parse" };
				else {
					const opened = slice.contentKeyStore.open(value.data, {
						domainId,
						ownerSignPub,
						epoch: value.data.epoch,
						kind: opPayloadAadKind(),
					});
					if (opened.kind !== "ok") result = { kind: "refusal", reason: "content key unavailable" };
					else {
						try {
							const raw: unknown = JSON.parse(opened.plaintext.toString("utf8"));
							if (!servedKind(raw)) throw new NotServedError("no such op on this build");
							const op = ConsoleOpSchema.parse(raw);
							result = {
								kind: "ok",
								// Replies use owner key.
								result: await consoleHandler.handleValue(
									op,
									frame.data.device,
									frame.data.conversationId,
									frame.data.opId,
									ownerSignPub,
									frame.data.signerSignPub,
								),
							};
						} catch (error) {
							const reason =
								error instanceof NotServedError ? OP_REASON_NOT_SERVED : (error as Error).message;
							result = { kind: "refusal", reason };
						}
					}
				}
				const valueResult = composeValueResult({
					opId: frame.data.opId,
					conversationId: frame.data.conversationId,
					incarnation,
					outcome: result as { kind: "ok"; result: unknown } | { kind: "refusal"; reason: string },
					seal: (plaintext, aad) => {
						const sealed = slice.contentKeyStore.seal(plaintext, {
							domainId,
							ownerSignPub,
							kind: aad.kind,
						});
						return sealed.kind === "ok" ? sealed : null;
					},
				});
				const settled = await slice.routerClient.callTool("value_result", valueResult);
				// Unsettled: the console will time out.
				if ((settled as { result?: { settled?: boolean } })?.result?.settled === false)
					console.warn(`[value-op] Router did not settle value_result for ${frame.data.opId}`);
			})().catch((error) => {
				// Name dropped operations.
				console.warn(`[value-op] dropped: ${(error as Error).message}`);
			});
		};

		const gatewayRelayHandler = createGatewayRelayHandler({
			routes,
			tryWakeTeam: (team) => host.wakeService.tryWakeTeam(team),
			localGatewayId,
			localDomainId,
			shareState: {
				isSharedTo: (sessionTarget, domainId) =>
					slice.shareState.isSharedTo(sessionTarget, domainId, isLinkedDomain),
			},
			crossDomainBinding: (sessionId) => stores.jobs.crossDomainBinding(sessionId),
		});
		const gatewayRelay = createGatewayRelayPump({
			sealer: slice.sealer,
			handleOp: gatewayRelayHandler.handleOp,
			sendReply: (reply) =>
				slice.routerClient.callTool("gateway_relay_reply", reply as unknown as Record<string, unknown>),
		});

		const crossDomainHandshake = createCrossDomainHandshakePump({
			handleIncomingCommit: (req) => slice.coordinator.handleIncomingCommit(req),
			handleIncomingReveal: (req) => slice.coordinator.handleIncomingReveal(req),
			sendCommitReply: (reply) =>
				slice.routerClient.callTool(
					"cross_domain_handshake_reply",
					reply as unknown as Record<string, unknown>,
				),
			sendRevealReply: (reply) =>
				slice.routerClient.callTool(
					"cross_domain_handshake_reveal_reply",
					reply as unknown as Record<string, unknown>,
				),
		});

		return {
			gatewayRelay,
			valueOp,
			crossDomainHandshake,
			assistantHome,
			phoneHold,
			registered: () => {
				fireAndForget("assistant home read", homeRead.read());
				fireAndForget("phone hold read", phoneHoldRead.read());
			},
			consoleDelivery: consoleHandler.handleDelivery,
			peerHandleOp: gatewayRelayHandler.handleOp,
		};
	}

	return { build };
}
