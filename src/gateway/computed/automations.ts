// The automation store.

import { createHash, createHmac } from "node:crypto";
import { z } from "zod";
import type { Ambient, TimerHandle } from "../../shared/ambient.js";
import { functionReads, functionSources, watchesRead } from "../../shared/automation-fit.js";
import {
	below,
	type FlatEntry,
	type FunctionOf,
	functionsRunBy,
	pointerOf,
	RUN_FRAMES_MAX,
	type RunFunction,
	reached,
	reachOf,
	visit,
	type WalkStep,
	within,
	written,
} from "../../shared/automation-walk.js";
import { canonicalJson } from "../../shared/canonical-json.js";
import { chainedTimer } from "../../shared/chained-timer.js";
import type { ConsoleOp } from "../../shared/console-protocol.js";
import { type DurableStore, type RestoreRepairs, restoreHeld, writeChecked } from "../../shared/durable-store.js";
import { errorName } from "../../shared/error-name.js";
import type { Value } from "../../shared/expressions.js";
import type { TemperatureUnit } from "../../shared/schemasAssistant.js";
import {
	AUTOMATION_ACTIONS,
	AUTOMATIONS_MAX,
	type Automation,
	type AutomationAction,
	type AutomationActionParam,
	type AutomationFunctionRow,
	type AutomationLastRun,
	type AutomationRow,
	AutomationSchema,
	type AutomationTrigger,
	type ConsoleAutomationDeleteResult,
	type ConsoleAutomationPutResult,
	type ConsoleAutomationRunResult,
	type EventTrigger,
	RETRY_FOR_MIN_DEFAULT,
	shownValue,
	type TellWhen,
} from "../../shared/schemasAutomation.js";
import {
	AUTOMATION_ISSUES_MAX,
	type AutomationIssue,
	type AutomationSaveRefusal,
	type ConsoleAutomationCheckResult,
	type ConsoleAutomationSaveResult,
	SAVE_LINE_MAX,
} from "../../shared/schemasAutomationSave.js";
import {
	type AutomationFunction,
	FUNCTIONS_MAX,
	type FunctionParam,
	FunctionSchema,
	type FunctionStep,
	LOOP_LIST_BYTES_MAX,
	type StepArg,
	unnamed,
	WAIT_MINUTES_MAX,
} from "../../shared/schemasFunction.js";
import { caseTaken } from "../../shared/switch-cases.js";
import { hasPlaceholders, unescapedText, unreadText } from "../../shared/text-placeholders.js";
import type { WatchHealth } from "../mcp/mcpService.js";
import {
	createOwnerRecords,
	type OwnerBatchResult,
	type OwnerIssue,
	type OwnerRecord,
	type OwnerWrite,
	TOTAL_CAP,
} from "../ownerRecords.js";
import { CLOCK_GRACE_MS, clockShown, isClock, nextSlot, walkSlots } from "./automationClock.js";
import {
	admit,
	EFFECTS_MAX,
	type Fire,
	type FireVariables,
	type Frame,
	finished,
	frameKey,
	intentAt,
	type StepRef,
	sameRun,
	siteIn,
	started,
	stepKey,
	stepsOf,
	switchOf,
	VALUE_TOO_LARGE,
	variableBytes,
	WAITING_EVENTS_MAX,
	withVariable,
} from "./automationFires.js";
import { addressIn, catchOf, entered, type FailureCode, stepAt as treeAt } from "./automationFrames.js";
import {
	fired,
	type Gate,
	type Gates,
	gate,
	gateOf,
	holdAfter,
	holdDue,
	holdStands,
	withHold,
} from "./automationGate.js";
import {
	AUTOMATION_KIND,
	type AutomationIntent,
	type AutomationVerdict,
	type DroppedAutomation,
	FUNCTION_KIND,
	judgeAutomationWrite,
	movesWithHome,
	NOT_HOME,
} from "./automationJudge.js";
import { type HeldLastRun, type RunStamp, settledRuns } from "./automationLastRun.js";
import { COOLING, type Log, type LogRow, logged, loggedFor, lostRow, QUIET, triggerRow } from "./automationLog.js";
import { clip, type Dropped, filledMessage, memberOf, outboxOf, ownerOf, told } from "./automationOutbox.js";
import { createPass, droppedRows, FRAME_UNREAD, NEWER_SET, STEP_ERRORS } from "./automationPass.js";
import {
	type Attempt,
	type AutomationActionPorts,
	type AutomationEffect,
	isEffect,
	runEffect,
} from "./automationRunner.js";
import { placeholderScope } from "./automationScope.js";
import type { StepIssueAt } from "./automationScriptOps.js";
import { type Checkpoint, FIRED_MAX, own, restore, type State, versionKey } from "./automationState.js";
import {
	FRESH_STEP,
	failedAs,
	isEnded,
	looped,
	looping,
	refusedUnsent,
	type Step,
	steered,
	type Waited,
} from "./automationSteps.js";
import {
	NO_TASK,
	stored as storedValue,
	taskName,
	tasksIn,
	WAITS_FOREVER,
	waitedOf,
	waitsForever,
} from "./automationTasks.js";
import {
	isTell,
	laneTells,
	laneTellWhen,
	ownTellPaths,
	placeholderTexts,
	placeholderTextsOf,
	STEP_ISSUE_CODE,
	stepPlaceOf,
	type Tell,
} from "./automationText.js";
import {
	createAutomationValidity,
	FUNCTION_GONE,
	FUNCTION_LOOPS,
	FUNCTION_UNNAMED,
	FUNCTION_UNREAD,
	NO_ACTION,
	STEP_UNFIT,
} from "./automationValidity.js";
import { createAutomationWords, fieldsOf, type WatchedReading } from "./automationWords.js";
import type { ComputedFields, DerivedField } from "./computedFields.js";
import { watchedOf } from "./crossingBand.js";
import { type HeardSensor, silenceNotices } from "./sensorSilence.js";
import { watchNotices } from "./watchSilence.js";

export { FIRES_MAX, WAITING_EVENTS_MAX } from "./automationFires.js";
export { type LogRow, ROW_OUTCOMES } from "./automationLog.js";
export {
	type AutomationOutbox,
	type OutboxEvent,
	QUEUE_MAX_BYTES,
	QUEUE_MAX_EVENTS,
} from "./automationOutbox.js";
export { FRAME_UNREAD, NEWER_SET } from "./automationPass.js";
export { BACKOFF_MAX_MS, BACKOFF_MIN_MS, RETRY_FOR_MS } from "./automationSteps.js";
export type { WatchedReading } from "./automationWords.js";
export { AUTOMATION_KIND };

export type AutomationWritten =
	| { written: true; records: (OwnerRecord<StoredBody> | null)[]; dropped: readonly DroppedAutomation[] }
	| {
			written: false;
			reason: string;
			refusal: AutomationSaveRefusal;
			record?: OwnerRecord<StoredBody>;
			confirm?: string[];
			issue?: OwnerIssue;
	  };

export type AutomationSaved =
	| { stored: true; automation: OwnerRecord<Automation>; function?: OwnerRecord<AutomationFunction> }
	| { stored: false; refusal: AutomationSaveRefusal; reason: string };

/** A filled effect parameter. */
const EFFECT_TEXT_MAX = 500;
export const TOO_MANY_FUNCTIONS = `it ran more than ${RUN_FRAMES_MAX} functions`;

/** One function at one version. */
const functionStamp = (at: { function: string; incarnation: string; revision: number }): string =>
	`${at.function}@${at.incarnation}:${at.revision}`;

/** A body but for `enabled`; none for one not pinned. */
const bodyStamp = (body: Automation | null): string =>
	body
		? createHash("sha256")
				.update(canonicalJson({ ...body, enabled: true }))
				.digest("hex")
				.slice(0, 32)
		: "";
export const SWITCHED_OFF = "it was switched off";
export { STEP_UNFIT };
export const VALUE_UNREAD = "one of its arguments could not be evaluated";
export const CONDITION_UNREAD = "its condition could not be evaluated";
export const NOT_TRUE_OR_FALSE = "its condition is not true or false";
export const LIST_UNREAD = "its list could not be evaluated";
export const NOT_A_LIST = "it loops over a list, and this is not one";
export const LIST_TOO_LARGE = "its list is too large to loop over";
export const SUBJECT_UNREAD = "its subject could not be evaluated";
export { VALUE_TOO_LARGE };
export const WAIT_UNREAD = "its minutes could not be evaluated";
export const THROWN = "it threw";

const flatAt = (body: Automation, path: string): FlatEntry | undefined => reached(body).find((at) => at.path === path);

/** Its own `run_function` included. */
const actionAt = (body: Automation, path: string): AutomationAction | undefined => {
	const at = flatAt(body, path);
	return (
		at &&
		visit<FlatEntry, AutomationAction>(at, {
			action: ({ action }) => action,
			unfollowedFunction: ({ runFunction }) => runFunction,
		})
	);
};

/** An `action` step with its path. */
interface WrittenAction {
	path: string;
	step: Extract<FunctionStep, { kind: "action" }>;
}

const pointerAt = (body: Automation, path: string): RunFunction | null => {
	const at = flatAt(body, path);
	return at
		? visit<FlatEntry, RunFunction | null>(at, {
				action: () => null,
				unfollowedFunction: ({ runFunction }) => runFunction,
			})
		: null;
};

/** A walk whose write failed is retried after this. */
const CLOCK_RETRY_MS = 30_000;
/** Unrun function lifetime. */
export const FUNCTION_UNUSED_MS = 7 * 24 * 60 * 60 * 1000;

const FUNCTION_KEY_BYTES = 32;
const FunctionKeySchema = z.strictObject({ key: z.string().min(1) });

type StoredBody = Automation | AutomationFunction;

const isAutomationRecord = (record: OwnerRecord<StoredBody>): record is OwnerRecord<Automation> =>
	record.kind === AUTOMATION_KIND;
const isFunctionRecord = (record: OwnerRecord<StoredBody>): record is OwnerRecord<AutomationFunction> =>
	record.kind === FUNCTION_KIND;

/** Text placeholders, checked and filled. */
export interface AutomationPlaceholders {
	issue: (text: string, variables: readonly string[]) => { start: number; end: number; message: string } | null;
	/** A bare expression, no braces. */
	expression: (
		source: string,
		variables: readonly string[],
	) => {
		start: number;
		end: number;
		message: string;
	} | null;
	/** Never throws. */
	fill: (text: string, variables: Readonly<FireVariables>) => Promise<{ text: string; failed: number }>;
	/** Null when it fails. */
	evaluate: (source: string, variables: Readonly<FireVariables>) => Promise<{ value: unknown } | null>;
	shown: (source: string, variables: Readonly<FireVariables>) => Promise<string | null>;
	entity: (name: string) => boolean;
}

export interface AutomationsDeps {
	records: DurableStore;
	state: DurableStore;
	/** Retries the state's rewrite. */
	repairs: RestoreRepairs;
	fields: ComputedFields;
	newIncarnation: () => string;
	now: () => number;
	isHome: () => boolean;
	temperatureUnit?: () => TemperatureUnit;
	/** Absent before watches are loaded. */
	watchHealth?: () => readonly WatchHealth[] | undefined;
	/** Wake after queue append. */
	onQueued?: () => void;
	/** Why an event trigger cannot run here. */
	eventIssue?: (trigger: EventTrigger) => string | null;
	eventWarning?: (trigger: EventTrigger) => string | null;
	/** A source's declared event fields; null when not held. */
	eventFields?: (source: string) => readonly string[] | null;
	eventChoices?: (source: string, field: string) => readonly string[] | null;
	functionKey?: DurableStore;
	entropy?: (size: number) => Buffer;
	/** An event trigger in words. */
	eventSentence?: (trigger: EventTrigger) => string;
	/** Null when no number is read there. */
	reading?: (device: string, measure: string) => WatchedReading | null;
	/** A trigger expression's value. */
	expression?: (automationId: string) => Value;
	/** When that value was asked for. */
	expressionReadAt?: (automationId: string) => number | null;
	/** After a write landed. */
	onWritten?: () => void;
	/** What runs an action's effect. */
	actions?: AutomationActionPorts;
	/** Undefined until the console is composed. */
	/** A unit reads sensors in it. */
	placeholders?: (unit?: TemperatureUnit) => AutomationPlaceholders | undefined;
	/** Without it a clock moves only on `tick`. */
	timers?: Pick<Ambient, "setTimer" | "clearTimer">;
	/** Paired sensors; without it no silence is told. */
	sensorsHeard?: () => readonly HeardSensor[];
	/** Names this Gateway in a silence. */
	gatewayName?: string;
}

export function createAutomations(deps: AutomationsDeps) {
	/** Silence counts from here. */
	const startedAt = deps.now();
	const {
		triggerIssue,
		givenOf,
		choicesOf,
		functionIssue,
		stepIssuesOf,
		assessBody,
		automationIssue,
		issuesOf,
		writeIssue,
		actionStops,
		stepStops,
		entryIssue,
		runFunctionEntryIssue,
		resolved,
		resolvedRunFunction,
		armed,
	} = createAutomationValidity(
		deps,
		(id) => functionOf(id),
		(id) => store.unreadOf(id, FUNCTION_KIND),
		(id) => pointingAt(id),
	);
	const { sentenceOf, watched, variablesOf, crossingVariables, expressionVariables } = createAutomationWords(deps);

	const store = createOwnerRecords<StoredBody>({
		store: deps.records,
		kinds: { [AUTOMATION_KIND]: AutomationSchema, [FUNCTION_KIND]: FunctionSchema },
		max: AUTOMATIONS_MAX + FUNCTIONS_MAX,
		maxByKind: { [AUTOMATION_KIND]: AUTOMATIONS_MAX, [FUNCTION_KIND]: FUNCTIONS_MAX },
		newIncarnation: deps.newIncarnation,
		refusal: (candidate, others) => {
			if (isFunctionRecord(candidate)) return functionIssue(candidate.body);
			if (!isAutomationRecord(candidate)) return null;
			// Includes the write's own functions.
			const functions = (id: string) => {
				const row = others.find((other) => other.id === id);
				return row && isFunctionRecord(row) ? row.body : null;
			};
			return writeIssue(candidate.body, functions);
		},
		label: "automations",
	});
	const records = {
		list: (): OwnerRecord<Automation>[] => store.list().filter(isAutomationRecord),
		get: (id: string): OwnerRecord<Automation> | null => {
			const record = store.get(id);
			return record && isAutomationRecord(record) ? record : null;
		},
		/** Read every time, its function's steps and fit included. */
		invalidOf: (id: string): string | null => {
			const record = store.get(id);
			return record && isAutomationRecord(record) ? automationIssue(record.body) : store.invalidOf(id);
		},
	};

	/** Read or minted at open; null when held but unreadable, never overwritten. */
	const functionKey: Buffer | null = (() => {
		const keys = deps.functionKey;
		if (!keys) return null;
		const raw = keys.load();
		const held = FunctionKeySchema.safeParse(raw);
		if (held.success) return Buffer.from(held.data.key, "base64");
		if (raw !== null || keys.exists()) {
			console.warn("[automations] the function key cannot be read; copies and carries are refused");
			return null;
		}
		if (!deps.entropy) return null;
		const key = deps.entropy(FUNCTION_KEY_BYTES);
		return writeChecked(keys, { key: key.toString("base64") }, "function key").landed ? key : null;
	})();

	/** Same inputs, same row; unguessable; null without a key. */
	const derivedFunctionId = (purpose: "copy" | "carry", automationId: string, from: string): string | null => {
		if (!functionKey) return null;
		const digest = createHmac("sha256", functionKey).update(`${purpose}\0${automationId}\0${from}`).digest("hex");
		return `fn-${digest.slice(0, 16)}`;
	};

	const functionOf = (id: string): AutomationFunction | null => {
		const record = store.get(id);
		return record && isFunctionRecord(record) ? record.body : null;
	};

	/** Held fires' versions; unmatched drop. */
	const pinned = (next: State): State["versions"] =>
		Object.fromEntries(
			next.fires.flatMap((fire) => {
				const key = versionKey(fire);
				const record = records.get(fire.automation);
				const current =
					record?.incarnation === fire.incarnation && record.revision === fire.revision
						? record.body
						: undefined;
				const held = own(next.versions, key) ?? current;
				return held ? [[key, held]] : [];
			}),
		);

	/** Live while revision holds. */
	const liveFunction = (frame: Frame): AutomationFunction | undefined => {
		const record = store.get(frame.function);
		return record &&
			isFunctionRecord(record) &&
			record.incarnation === frame.incarnation &&
			record.revision === frame.revision
			? record.body
			: undefined;
	};

	/** Unmatched drop. */
	const pinnedFunctions = (next: State): State["functionVersions"] =>
		Object.fromEntries(
			next.fires.flatMap((fire) =>
				Object.values(fire.frames ?? {}).flatMap((frame) => {
					const key = frameKey(frame);
					const held = own(next.functionVersions, key) ?? liveFunction(frame);
					return held ? [[key, held]] : [];
				}),
			),
		);

	/** The one writer of the versions. */
	/** Drops clocks, sets and rows of gone records. */
	const pruned = (next: State): Pick<State, "gates" | "landedSets" | "log" | "lastRuns" | "order"> => ({
		order: {
			next: next.order.next,
			members: Object.fromEntries(
				next.fires.flatMap((fire) => {
					const place = own(next.order.members, fire.member);
					return place === undefined ? [] : [[fire.member, place]];
				}),
			),
		},
		log: loggedFor(next.log, new Set(records.list().map((record) => record.id))),
		lastRuns: settledRuns(
			Object.fromEntries(Object.entries(next.lastRuns).filter(([id, held]) => lastRunStands(id, held))),
			new Set(next.fires.map((fire) => fire.member)),
		),
		gates: Object.fromEntries(
			Object.entries(next.gates).filter(([id, held]) => records.get(id)?.incarnation === held.incarnation),
		),
		landedSets: Object.fromEntries(
			Object.entries(next.landedSets).filter(([device]) => (deps.actions?.deviceName(device) ?? null) !== null),
		),
	});

	const commit = (next: State): boolean => {
		const landing = { ...next, versions: pinned(next), functionVersions: pinnedFunctions(next), ...pruned(next) };
		return state.commit(landing).landed;
	};

	const state = restoreHeld({
		store: deps.state,
		label: "automation state",
		repairs: deps.repairs,
		decode: (raw) => {
			const { value, stale } = restore(raw, deps.now());
			const versions = pinned(value);
			const functionVersions = pinnedFunctions(value);
			const repinned =
				canonicalJson(versions) !== canonicalJson(value.versions) ||
				canonicalJson(functionVersions) !== canonicalJson(value.functionVersions);
			return { value: { ...value, versions, functionVersions }, stale: stale || repinned };
		},
	});

	/** The body a fire fired with. */
	const bodyOf = (fire: Fire): Automation | null => own(state.value.versions, versionKey(fire)) ?? null;

	/** Still what its automation runs: the same body but for `enabled`, each function it entered unchanged. */
	const lastRunStands = (id: string, held: HeldLastRun): boolean => {
		const record = records.get(id);
		if (!record || record.incarnation !== held.incarnation || bodyStamp(record.body) !== held.stamp.body)
			return false;
		return held.stamp.functions.every((stamped) => {
			const fn = stamped.slice(0, stamped.indexOf("@"));
			const live = store.get(fn);
			return live !== null && functionStamp({ function: fn, ...live }) === stamped;
		});
	};

	const frameFunction = (frame: Frame): AutomationFunction | null =>
		own(state.value.functionVersions, frameKey(frame)) ?? liveFunction(frame) ?? null;

	/** Action step in the pinned body. */
	const writtenStep = (fire: Fire, path: string): WrittenAction | null => {
		const step = treeStep(fire, path);
		return step?.kind === "action" ? { path, step } : null;
	};

	/** Its automation's own tell, as written. */
	const ownTell = (fire: Fire, path: string): Tell | null => {
		const body = bodyOf(fire);
		const action = body && siteIn(fire, path) === null ? actionAt(body, path) : undefined;
		return action && isTell(action) ? action : null;
	};

	/** As read, else as fired; null while unread. */
	const actionOf = (fire: Fire, path: string): AutomationAction | null => {
		const site = siteIn(fire, path);
		if (site !== null) return fire.frames?.[site]?.resolved?.[path] ?? null;
		const read = fire.resolved?.[path];
		if (read) return read;
		const body = bodyOf(fire);
		const action = (body && actionAt(body, path)) ?? null;
		if (!action || !isTell(action) || action.message === undefined) return action;
		return hasPlaceholders(action.message) ? null : { ...action, message: unescapedText(action.message) };
	};

	const unreadAt = (fire: Fire, path: string): boolean => {
		if (siteIn(fire, path) === null) return ownTell(fire, path) !== null;
		const kind = treeStep(fire, path)?.kind;
		return kind === "action" || kind === "run_function";
	};

	const noteAt = (fire: Fire, path: string): string | null => {
		const held = writtenStep(fire, path)?.step.args.message;
		const written =
			siteIn(fire, path) === null ? ownTell(fire, path)?.message : held?.kind === "literal" && held.value;
		return typeof written === "string" && hasPlaceholders(written) ? written : null;
	};

	/** A frame's leading tell the lane told when the fire was recorded, still one in the body it entered. */
	const laneTold = (fire: Fire, path: string): boolean => {
		const body = bodyOf(fire);
		if (!body || !fire.lane?.includes(path) || siteIn(fire, path) === null) return false;
		const pinned = (id: string): AutomationFunction | null => {
			const frame = Object.values(fire.frames ?? {}).find((held) => held.function === id);
			return (frame && frameFunction(frame)) ?? null;
		};
		return laneTells(body, pinned).some((tell) => tell.path === path);
	};

	const stepAt = (fire: Fire, path: string): AutomationEffect | null => {
		const action = actionOf(fire, path);
		return action && isEffect(action) ? action : null;
	};

	/** The written step at a frame's path, of any kind. */
	function treeStep(fire: Fire, path: string): FunctionStep | null {
		const site = siteIn(fire, path);
		const tree = site === null ? null : frameBody(fire, site);
		const address = tree && site !== null ? addressIn(tree, below(path, site)) : null;
		return tree && address ? treeAt(tree, address) : null;
	}

	/** For a step's row: its action, else its own kind. */
	const kindAt = (fire: Fire, path: string): string | undefined =>
		actionOf(fire, path)?.kind ??
		ownTell(fire, path)?.kind ??
		writtenStep(fire, path)?.step.action ??
		treeStep(fire, path)?.kind;

	/** Its automation's window, else default. */
	const windowOf = (fire: Fire): number => (bodyOf(fire)?.retryForMin ?? RETRY_FOR_MIN_DEFAULT) * 60_000;

	/** Baselines whose write has not landed. */
	let unsaved: State["automations"] = {};

	/** What one pass will commit. */
	interface Work {
		log: Log;
		fires: Fire[];
		gates: Gates;
		order: State["order"];
	}

	const workOf = (): Work => ({
		log: state.value.log,
		fires: [...state.value.fires],
		gates: state.value.gates,
		order: state.value.order,
	});

	const gateSet = (gates: Gates, id: string, next: Gate | undefined): Gates => {
		if (next) return { ...gates, [id]: next };
		const { [id]: _gone, ...rest } = gates;
		return rest;
	};

	/** `notes`: owner texts, placeholders unfilled. */
	const withMessage = (
		fields: Record<string, string>,
		messages: readonly string[],
		notes: readonly string[] = [],
	): Record<string, string> => {
		if (messages.length === 0) return fields;
		const told: Record<string, string> = { ...fields, message: messages.join("\n") };
		if (notes.length > 0) told.note = clip(notes.join("\n"));
		return told;
	};

	/** The paths the lane tells itself, as its functions stand now. */
	const laneOf = (body: Automation): string[] => laneTells(body, functionOf).map((tell) => tell.path);

	/** A record per action, less the tells the lane tells itself. */
	const runSteps = (body: Automation, lane: readonly string[] = laneOf(body)): Fire["steps"] =>
		Object.fromEntries(Object.entries(stepsOf(body)).filter(([path]) => !lane.includes(path)));

	/** Its own tells alone, a light run; null when it holds none. */
	const tellsOnly = (fire: Fire, body: Automation | null): Fire | null => {
		const own = body ? ownTellPaths(body) : new Set<string>();
		const tells = Object.entries(fire.steps).filter(([path]) => own.has(path));
		if (tells.length === 0) return null;
		const { frames: _frames, ...rest } = fire;
		return { ...rest, steps: Object.fromEntries(tells), active: [], light: true };
	};

	/** Current trigger variables; throws what a put would. */
	const variablesNow = (
		trigger: Exclude<AutomationTrigger, EventTrigger>,
		id: string | null = null,
	): FireVariables => {
		const issue = triggerIssue({ trigger });
		if (issue !== null) throw new Error(issue);
		if (isClock(trigger)) {
			const now = deps.now();
			return { time: { value: now, shown: clockShown(trigger, now) } };
		}
		if (trigger.kind === "crossing") return crossingVariables(trigger);
		if (trigger.kind === "expression") return expressionVariables(id, trigger);
		const label = deps.fields.get(trigger.field)?.body.label ?? trigger.field;
		const held = deps.fields.value(trigger.field);
		return { value: { value: held.known ? held.value : null }, field: { value: label } };
	};

	/** Records a fire for the run; false when nothing will run. */
	const fire = (
		work: Work,
		record: OwnerRecord<Automation>,
		at: { member: string; seq: number; at: number },
		variables: FireVariables,
		fields: Record<string, string>,
		/** Manual runs bypass gates. */
		manual = false,
	): boolean => {
		const seen = { automation: record.id, seq: at.seq, at: at.at };
		const { trigger } = record.body;
		const settings = manual ? null : gateOf(trigger);
		if (settings) {
			const judged = gate(settings, own(work.gates, record.id), record.incarnation, at.at);
			work.gates = gateSet(work.gates, record.id, judged.next);
			if (judged.verdict !== "pass") {
				work.log = logged(work.log, lostRow(seen, judged.verdict === "cooling" ? COOLING : QUIET));
				return false;
			}
		}
		const cooled = (): void => {
			if (!settings) return;
			const next = fired(settings, own(work.gates, record.id), record.incarnation, at.at);
			work.gates = gateSet(work.gates, record.id, next);
		};
		const told = Object.fromEntries(Object.entries(fields).map(([name, value]) => [name, clip(value)]));
		const lane = laneOf(record.body);
		const steps = runSteps(record.body, lane);
		if (Object.keys(steps).length === 0) {
			// The lane tells it.
			cooled();
			return false;
		}
		const tells = ownTellPaths(record.body);
		const light = Object.keys(steps).every((path) => tells.has(path));
		const recorded: Fire = {
			...seen,
			member: at.member,
			incarnation: record.incarnation,
			revision: record.revision,
			variables,
			steps,
			active: [],
			fields: told,
			...(light ? { light: true as const } : {}),
			...(lane.length > 0 ? { lane } : {}),
		};
		const event = trigger.kind === "event";
		const verdict = admit(work.fires, recorded, {
			// Each event carries its own.
			supersede: !light && !event && !manual,
			earlier: (member) => state.value.fires.some((stored) => stored.member === member),
			...(event ? { waitingMax: WAITING_EVENTS_MAX } : {}),
			tells: (held) => tellsOnly(held, held === recorded ? record.body : bodyOf(held)),
		});
		work.fires = verdict.fires;
		for (const row of verdict.rows) work.log = logged(work.log, lostRow(row.fire, row.reason));
		// Lane-told matches cool too.
		if (verdict.admitted || lane.length > 0) cooled();
		if (verdict.admitted) {
			const place = work.order.next;
			work.order = { next: place + 1, members: { ...work.order.members, [at.member]: place } };
		}
		return verdict.admitted;
	};

	/** Replays transitions idempotently. */
	function drain(completes = false): boolean {
		const now = deps.now();
		const work = workOf();
		const checkpoints: State["automations"] = {};
		const baselines: State["automations"] = {};
		const judged = new Set<string>();
		for (const record of records.list()) {
			// The lane runs event triggers.
			const trigger = watched(record);
			if (!trigger || !armed(record)) continue;
			const { field, becomes } = trigger;
			const holdMs = gateOf(record.body.trigger)?.holdMs ?? 0;
			const saved = own(state.value.automations, record.id);
			const held = unsaved[record.id];
			const was = held?.revision === record.revision && saved?.revision !== record.revision ? held : saved;
			if (held && was === held) baselines[record.id] = held;
			const current = deps.fields.stateOf(field);
			if (!current) {
				if (was) checkpoints[record.id] = was;
				continue;
			}
			if (!was || was.revision !== record.revision || was.incarnation !== record.incarnation) {
				// Record changes reset baseline.
				const baseline = {
					revision: record.revision,
					incarnation: record.incarnation,
					fieldEpoch: current.epoch,
					handledSeq: current.seq,
				};
				checkpoints[record.id] = baseline;
				baselines[record.id] = baseline;
				continue;
			}
			// Epoch changes reset sequence.
			let at: Checkpoint =
				was.fieldEpoch === current.epoch
					? was
					: {
							revision: record.revision,
							incarnation: record.incarnation,
							fieldEpoch: current.epoch,
							handledSeq: 0,
						};
			const basis = { revision: record.revision, epoch: current.epoch };
			const kept = own(work.gates, record.id)?.hold;
			let hold = holdMs > 0 && holdStands(kept, basis) ? kept : undefined;
			const pending = current.changes.filter((row) => row.seq > at.handledSeq);
			const oldest = pending[0]?.seq ?? current.seq + 1;
			if (current.seq > at.handledSeq && oldest > at.handledSeq + 1) {
				const missed = oldest - at.handledSeq - 1;
				const gap = { automation: record.id, seq: oldest - 1, at: now };
				work.log = logged(work.log, triggerRow(gap, "unsure", `missed ${missed} changes`));
				at = { ...at, handledSeq: oldest - 1 };
				// Gaps invalidate holds.
				hold = undefined;
			}
			const triggered = (seq: number, when: number): void => {
				const member = memberOf(record.id, record.incarnation, current.epoch, seq);
				const variables = variablesOf(record, becomes, trigger.label);
				const shown = (variables.reading ?? variables.value)?.shown;
				const fields = { field: trigger.label, value: shown ?? String(becomes) };
				fire(work, record, { member, seq, at: when }, variables, fields);
			};
			for (const row of pending) {
				const crossed = row.value === becomes && row.previous !== becomes;
				at = { ...at, handledSeq: row.seq };
				// Any change ends one.
				if (holdMs > 0) hold = holdAfter({ seq: row.seq, at: row.at, crossed }, basis);
				else if (crossed) triggered(row.seq, row.at);
			}
			// Unknown preserves holds.
			const due = hold ? holdDue(hold, holdMs, now) : null;
			// An expression's value must postdate the due time.
			const fresh =
				record.body.trigger.kind !== "expression" ||
				(due !== null && (deps.expressionReadAt?.(record.id) ?? Number.NEGATIVE_INFINITY) >= due);
			if (completes && hold && due !== null && fresh && deps.fields.value(field).known) {
				triggered(hold.seq, now);
				hold = undefined;
			}
			work.gates = gateSet(work.gates, record.id, withHold(own(work.gates, record.id), record.incarnation, hold));
			judged.add(record.id);
			checkpoints[record.id] = at;
		}
		// Unjudged holds end.
		for (const [id, held] of Object.entries(work.gates)) {
			if (held.hold && !judged.has(id))
				work.gates = gateSet(work.gates, id, withHold(held, held.incarnation, undefined));
		}
		const next: State = {
			...state.value,
			automations: checkpoints,
			log: work.log,
			fires: work.fires,
			gates: work.gates,
			order: work.order,
		};
		if (canonicalJson(next) === canonicalJson(state.value)) {
			pump();
			return true;
		}
		const landed = commit(next);
		unsaved = landed ? {} : baselines;
		pump();
		return landed;
	}

	const holdsDue = (): boolean => {
		const now = deps.now();
		return records.list().some((record) => {
			const hold = own(state.value.gates, record.id)?.hold;
			const holdMs = gateOf(record.body.trigger)?.holdMs ?? 0;
			return hold !== undefined && holdMs > 0 && armed(record) && holdDue(hold, holdMs, now) !== null;
		});
	};

	let clock: { handle: () => TimerHandle } | null = null;
	let stopped = false;

	/** Arms the next slot; retries an unlanded walk. */
	const rearm = (now: number, landed = true): void => {
		if (clock) deps.timers?.clearTimer(clock.handle());
		clock = null;
		if (!deps.timers || stopped) return;
		const nexts = records.list().flatMap((record) => {
			const { trigger } = record.body;
			if (!isClock(trigger) || !armed(record)) return [];
			const next = nextSlot(trigger, own(state.value.slots, record.id)?.at ?? now);
			return next === null ? [] : [next];
		});
		if (nexts.length === 0) return;
		const wait = landed ? Math.max(0, Math.min(...nexts) - now) : CLOCK_RETRY_MS;
		clock = chainedTimer(deps.timers, wait, () => {
			clock = null;
			tick();
		});
	};

	/** Fires due slots; a late one is counted only. */
	function tick(): boolean {
		if (stopped) return true;
		const now = deps.now();
		const work = workOf();
		const slots: State["slots"] = {};
		for (const record of records.list()) {
			const { trigger } = record.body;
			if (!isClock(trigger) || !armed(record)) continue;
			const held = own(state.value.slots, record.id);
			if (!held || held.revision !== record.revision || held.incarnation !== record.incarnation) {
				// A saved clock starts from now.
				slots[record.id] = { revision: record.revision, incarnation: record.incarnation, at: now };
				continue;
			}
			if (held.at > now + CLOCK_GRACE_MS) {
				// Stepped back: restart from now.
				slots[record.id] = { ...held, at: now, skip: Math.max(held.at, held.skip ?? held.at) };
				continue;
			}
			const walk = walkSlots(trigger, held.at, now, held.skip);
			for (const next of walk.due) {
				const member = memberOf(record.id, record.incarnation, "slot", next);
				const shown = clockShown(trigger, next);
				fire(work, record, { member, seq: 0, at: next }, { time: { value: next, shown } }, { time: shown });
			}
			if (walk.missed > 0) {
				const gap = { automation: record.id, seq: 0, at: now };
				const reason = `missed ${walk.missed} slot${walk.missed === 1 ? "" : "s"}`;
				work.log = logged(work.log, triggerRow(gap, "unsure", reason));
			}
			const { skip, ...slot } = held;
			if (walk.skipped && skip !== undefined) {
				const before = { automation: record.id, seq: 0, at: skip };
				work.log = logged(work.log, triggerRow(before, "skipped", "it ran before the clock stepped back"));
			}
			slots[record.id] = { ...slot, at: walk.at, ...(skip !== undefined && walk.at < skip ? { skip } : {}) };
		}
		const next: State = {
			...state.value,
			slots,
			log: work.log,
			fires: work.fires,
			gates: work.gates,
			order: work.order,
		};
		const landed = canonicalJson(next) === canonicalJson(state.value) || commit(next);
		pump();
		rearm(now, landed);
		return landed;
	}

	const running = new Map<string, { done: Promise<void>; device?: string }>();
	const runningDone = (): Promise<void>[] => [...running.values()].map((held) => held.done);
	/** Read in flight. */
	let reading: Promise<void> | null = null;
	/** Answers kept until written. */
	const spent = new Map<string, { ref: StepRef; rows: LogRow[]; attempt: Attempt; reason?: string }>();
	/** Judged each pass until committed. */
	let recovering = true;

	const isRunning = (ref: StepRef): boolean => running.has(stepKey(ref));

	/** Why a fire stops; started ones finish pinned. */
	const retireOf = (fire: Fire): LogRow | null => {
		const record = records.get(fire.automation);
		if (!record || record.incarnation !== fire.incarnation)
			return triggerRow(fire, "unsure", "the automation is gone");
		if (!record.body.enabled) return triggerRow(fire, "skipped", SWITCHED_OFF);
		if (!bodyOf(fire)) return triggerRow(fire, "skipped", "the automation changed");
		if (started(fire)) return null;
		if (record.revision !== fire.revision) return triggerRow(fire, "skipped", "the automation changed");
		// Entry judges its function.
		const issue = automationIssue(record.body, null);
		return issue === null ? null : triggerRow(fire, "failed", issue);
	};

	/** Automations pointing at it. */
	const pointingAt = (id: string): number =>
		records.list().filter((record) => pointerOf(record.body)?.function === id).length;

	/** Opens its frame; the run function step stays open. */
	const enter = (
		fire: Fire,
		path: string,
		runFunction: RunFunction,
	): { fire: Fire; first: string } | { refused: string; code?: FailureCode } => {
		const above = Object.entries(fire.frames ?? {}).filter(([site]) => path.startsWith(`${site}.`));
		// An edit can close a loop.
		if (above.some(([, held]) => held.function === runFunction.function))
			return { refused: FUNCTION_LOOPS, code: "loop" };
		if (Object.keys(fire.frames ?? {}).length >= RUN_FRAMES_MAX)
			return { refused: TOO_MANY_FUNCTIONS, code: "loop" };
		const record = store.get(runFunction.function);
		if (!record || !isFunctionRecord(record))
			return { refused: store.unreadOf(runFunction.function, FUNCTION_KIND) ? FUNCTION_UNREAD : FUNCTION_GONE };
		const frame: Frame = {
			function: record.id,
			incarnation: record.incarnation,
			revision: record.revision,
			...(runFunction.args ? { args: runFunction.args } : {}),
		};
		// Unnamed: one automation, no function runs it.
		if (unnamed(record.body) && (above.length > 0 || pointingAt(record.id) > 1))
			return { refused: FUNCTION_UNNAMED };
		const body = bodyOf(fire) as Automation;
		const unsound =
			above.length > 0
				? runFunctionEntryIssue(body, record.id, record.body, runFunction.args ?? {})
				: entryIssue(body, record.id, record.body);
		// Issue lines contain values.
		if (unsound !== null) return { refused: STEP_ERRORS, code: "unread" };
		const first = entered(written(record.body));
		if (!("to" in first)) return { refused: FRAME_UNREAD };
		const to = within(path, first.to);
		const opened = {
			...fire,
			steps: { ...fire.steps, [to]: FRESH_STEP },
			frames: { ...fire.frames, [path]: frame },
		};
		return { fire: opened, first: to };
	};

	/** The steps a frame runs. */
	const frameBody = (fire: Fire, site: string): readonly FunctionStep[] | null => {
		const frame = fire.frames?.[site];
		const fn = frame ? frameFunction(frame) : null;
		return fn ? written(fn) : null;
	};

	/** What a run ran: its body but for `enabled`, each function it entered at its version. */
	const stampOf = (fire: Fire): RunStamp => ({
		body: bodyStamp(bodyOf(fire)),
		functions: [...new Set([...Object.values(fire.frames ?? {}), ...(fire.left ?? [])].map(functionStamp))].sort(),
	});

	/** Pinned fire bodies. */
	const errorIn = (fire: Fire, path: string): boolean => {
		const body = bodyOf(fire);
		if (!body) return false;
		const site = siteIn(fire, path);
		if (site === null) {
			const action = actionAt(body, path);
			return action !== undefined && action.kind !== "run_function" && actionStops(body, action);
		}
		const frame = fire.frames?.[site];
		const fn = frame ? frameFunction(frame) : null;
		const tree = fn ? written(fn) : null;
		const address = tree ? addressIn(tree, below(path, site)) : null;
		const step = tree && address ? treeAt(tree, address) : null;
		return fn !== null && step !== null && address !== null && stepStops(fn, step, address);
	};

	const automationPass = createPass({
		retireOf,
		stampOf,
		enter,
		frameBody,
		bodyOf,
		actionOf,
		stepAt,
		asAt: (fire, path) => {
			const step = treeStep(fire, path);
			return step?.kind === "action" ? step.as : undefined;
		},
		kindAt,
		unreadAt,
		noteAt,
		laneTold,
		errorAt: errorIn,
		windowOf,
		pointerAt,
		ready: (action) => deps.actions?.ready(action as AutomationEffect) ?? true,
		sentenceOf,
		withMessage,
	});

	/** Unused a week, then removed. */
	function sweepFunctions(): void {
		if (stopped) return;
		const now = deps.now();
		const all = store.list();
		const used = new Set(all.filter(isAutomationRecord).flatMap((record) => [...reachOf(record.body, functionOf)]));
		const since: State["unusedFunctions"] = {};
		const due: string[] = [];
		for (const record of all.filter(isFunctionRecord)) {
			if (used.has(record.id)) continue;
			const at = Math.min(own(state.value.unusedFunctions, record.id) ?? now, now);
			if (now - at >= FUNCTION_UNUSED_MS) due.push(record.id);
			else since[record.id] = at;
		}
		if (due.length > 0 && !write({ kind: "sweep", ids: due }).written) {
			for (const id of due) since[id] = own(state.value.unusedFunctions, id) ?? now;
		}
		if (canonicalJson(since) !== canonicalJson(state.value.unusedFunctions))
			commit({ ...state.value, unusedFunctions: since });
	}

	/** A notice with no room waits. */
	function watchSensors(): boolean {
		// Home only.
		if (stopped || !deps.isHome()) return true;
		const now = deps.now();
		const gateway = deps.gatewayName ?? "This Gateway";
		const sensors = deps.sensorsHeard?.();
		const heard = sensors
			? silenceNotices(state.value.silences, sensors, now, gateway, startedAt)
			: { held: state.value.silences, notices: [] };
		const health = deps.watchHealth?.();
		const watched = health ? watchNotices(heard.held, health, now) : { held: heard.held, notices: [] };
		const found = { held: watched.held, notices: [...heard.notices, ...watched.notices] };
		let { queue, log } = state.value;
		let silences = found.held;
		const dropped: Dropped = new Map();
		for (const notice of found.notices) {
			const room = told(
				queue,
				{ member: notice.member, when: notice.when, fields: notice.fields },
				notice.sentence,
				now,
			);
			if (!room) continue;
			queue = room.queue;
			silences = notice.settle(silences);
			for (const [owner, count] of room.dropped) dropped.set(owner, (dropped.get(owner) ?? 0) + count);
		}
		log = droppedRows(log, dropped, now, null);
		const next: State = { ...state.value, queue, log, silences };
		if (canonicalJson(next) === canonicalJson(state.value)) return true;
		const queued = next.queue.lastAt !== state.value.queue.lastAt;
		const landed = commit(next);
		if (landed && queued) deps.onQueued?.();
		return landed;
	}

	/** Lands outcomes and queues tells with the next claim. */
	function pump(): void {
		if (stopped) return;
		const now = deps.now();
		const home = deps.isHome();
		const {
			next,
			effects,
			read: toRead,
			queued,
		} = automationPass.pass({
			state: state.value,
			now,
			home,
			recover: recovering,
			answers: spent,
			inFlight: isRunning,
			busy: {
				free: Math.max(0, EFFECTS_MAX - running.size),
				devices: new Set(
					[...running.values()].flatMap((held) => (held.device === undefined ? [] : [held.device])),
				),
				read: reading !== null,
			},
		});
		// An unlanded pass is retried whole, its claim with it.
		if (canonicalJson(next) !== canonicalJson(state.value) && !commit(next)) return;
		recovering = false;
		for (const [key, { ref }] of [...spent]) {
			const claimed = state.value.fires.some(
				(held) => held.member === ref.member && held.steps[ref.path]?.claimed,
			);
			if (!claimed) spent.delete(key);
		}
		// Register claims before answers.
		for (const effect of effects) startEffect(effect);
		if (toRead) startRead(toRead);
		if (queued) deps.onQueued?.();
	}

	/** A held fire and the body it fired with. */
	const heldWork = (member: string) => {
		const fire = state.value.fires.find((held) => held.member === member);
		const body = fire && bodyOf(fire);
		return fire && body ? { fire, body } : null;
	};

	/** `thrown`: whether a throw pumps again. */
	const launch = (work: () => Promise<boolean>, end: () => void, thrown: boolean): Promise<void> =>
		Promise.resolve()
			.then(work)
			.catch((error) => {
				console.error(`[automations] a run failed: ${errorName(error)}`);
				return thrown;
			})
			.then((moved) => {
				end();
				if (moved) pump();
			});

	function startEffect(ref: StepRef): void {
		const held = heldWork(ref.member);
		if (!held) return;
		const done = launch(
			() =>
				runOne(held.fire, ref).catch((error) => {
					// `runEffect` keeps port throws, so this one came before sending.
					console.error(`[automations] a run failed: ${errorName(error)}`);
					spent.set(stepKey(ref), { ref, rows: [], attempt: { hold: "it could not be started" } });
					return true;
				}),
			() => {
				running.delete(stepKey(ref));
			},
			true,
		);
		const device = switchOf(stepAt(held.fire, ref.path))?.device;
		running.set(stepKey(ref), { done, ...(device === undefined ? {} : { device }) });
	}

	function startRead(ref: StepRef): void {
		const held = heldWork(ref.member);
		if (!held) return;
		const before = canonicalJson(held.fire);
		reading = launch(
			async () => {
				const moved = await readStep(held.fire, ref);
				const after = state.value.fires.find((fire) => fire.member === ref.member);
				// Unchanged read must not repump.
				return moved && (after === undefined || canonicalJson(after) !== before);
			},
			() => {
				reading = null;
			},
			false,
		);
	}

	const patched = (member: string, patch: Partial<Fire>): Fire[] =>
		state.value.fires.map((held) => (held.member === member ? { ...held, ...patch } : held));

	/** Step scope; variables and `e` win. */
	const scopeOf = (fire: Fire, at: Pick<WalkStep, "path">): FireVariables => {
		const site = siteIn(fire, at.path);
		const frame = site === null ? undefined : fire.frames?.[site];
		const fn = frame ? frameFunction(frame) : null;
		const scope = placeholderScope(fire.variables, fn?.params ?? [], frame?.args, deps.actions?.deviceName);
		if (!frame || !fn || site === null) return scope;
		const variables = Object.fromEntries(
			Object.entries(frame.variables ?? {}).map(([name, value]) => [name, taskName(value, fire.steps)]),
		);
		const address = addressIn(written(fn), below(at.path, site));
		const by = address ? catchOf(address) : null;
		const caught = by ? frame.caught?.[within(site, by)] : undefined;
		return { ...scope, ...variables, ...(caught ? { e: { value: caught, shown: caught.message } } : {}) };
	};

	/** A condition, a value, the minutes or a thrown text, read once at its turn. */
	/** True pumps again: its run is over. */
	const unwanted = (rows: LogRow[], log: Log, current: Fire | undefined, step: Step | undefined): boolean => {
		const landed = rows.length > 0 && commit({ ...state.value, log });
		return landed || !current || (step !== undefined && isEnded(step));
	};

	async function readSteering(
		fire: Fire,
		ref: StepRef,
		site: string,
		written: Exclude<FunctionStep, { kind: "action" }>,
	): Promise<boolean> {
		const rows: LogRow[] = [];
		const variables = scopeOf(fire, ref);
		const argValue = async (arg: StepArg) => {
			if (arg.kind === "expression") return evaluated(arg.text, variables);
			return { value: arg.value as unknown };
		};
		const fail = (code: FailureCode, message: string, reason = message) => ({
			step: (held: Step) => failedAs(held, code, message),
			reason,
		});
		let outcome: { step: (held: Step) => Step; reason?: string; variable?: { name: string; value: unknown } };
		let awaits: Waited | null = null;
		switch (written.kind) {
			case "if": {
				const read = await evaluated(written.condition, variables);
				if (read === null) outcome = fail("unread", CONDITION_UNREAD);
				else if (typeof read.value !== "boolean") outcome = fail("unread", NOT_TRUE_OR_FALSE);
				else outcome = { step: (held) => steered(held, read.value ? "then" : "else") };
				break;
			}
			case "switch": {
				const shown = await shownOf(written.subject, variables);
				const trigger = bodyOf(fire)?.trigger;
				const choices = trigger ? choicesOf(trigger, written.subject) : null;
				if (shown === null) outcome = fail("unread", SUBJECT_UNREAD);
				else {
					const read = shownValue(shown);
					outcome = { step: (held) => steered(held, caseTaken(written.cases, shown, choices), read) };
				}
				break;
			}
			case "variable": {
				const read = await argValue(written.value);
				// A task by name, never by standing.
				if (read === null) outcome = fail("unread", VALUE_UNREAD);
				else {
					const variable = { name: written.name, value: storedValue(read.value) };
					const shown = shownValue(variable.value);
					outcome = { step: (held) => steered(held, undefined, shown), variable };
				}
				break;
			}
			case "wait": {
				const minutes = (await argValue(written.minutes))?.value;
				if (typeof minutes !== "number" || !(minutes >= 0 && minutes <= WAIT_MINUTES_MAX)) {
					outcome = fail("unread", WAIT_UNREAD);
				} else {
					const until = deps.now() + Math.round(minutes * 60_000);
					outcome = { step: (held) => ({ ...held, until, read: shownValue(minutes) }) };
				}
				break;
			}
			case "throw": {
				const said =
					written.text === undefined ? THROWN : await fillerOf(fire, ref.path, rows, variables)(written.text);
				outcome = fail("thrown", said, THROWN);
				break;
			}
			case "await": {
				const read = await evaluated(written.task, variables);
				const asked = read === null ? null : waitedOf(read.value);
				if (read === null) outcome = fail("unread", VALUE_UNREAD);
				else if (!asked) outcome = fail("unread", NO_TASK);
				else {
					awaits = asked;
					outcome = { step: (held) => ({ ...held, awaits: asked }) };
				}
				break;
			}
			case "loop": {
				if (written.mode === "each") {
					const read = written.list === undefined ? null : await evaluated(written.list, variables);
					if (read === null) outcome = fail("unread", LIST_UNREAD);
					else if (!Array.isArray(read.value)) outcome = fail("unread", NOT_A_LIST);
					else {
						const items = storedValue(read.value) as Step["items"];
						const fits = Buffer.byteLength(JSON.stringify(items) ?? "", "utf8") <= LOOP_LIST_BYTES_MAX;
						outcome = fits ? { step: (held) => ({ ...held, items }) } : fail("refused", LIST_TOO_LARGE);
					}
					break;
				}
				let scope = variables;
				let variable: { name: string; value: unknown } | undefined;
				const assign =
					written.mode !== "for"
						? undefined
						: fire.steps[ref.path]?.passes === undefined
							? written.init
							: written.increment;
				if (assign) {
					const set = await argValue(assign.value);
					if (set === null) {
						outcome = fail("unread", VALUE_UNREAD);
						break;
					}
					variable = { name: assign.name, value: storedValue(set.value) };
					scope = { ...variables, [assign.name]: { value: variable.value } };
				}
				const read = await evaluated(written.condition ?? "", scope);
				// Its assignment stands though its condition fails.
				if (read === null) outcome = { ...fail("unread", CONDITION_UNREAD), variable };
				else if (typeof read.value !== "boolean") outcome = { ...fail("unread", NOT_TRUE_OR_FALSE), variable };
				else {
					const shown = shownValue(read.value);
					const enters = read.value;
					outcome = { step: (held) => (enters ? looping(held, shown) : looped(held, shown)), variable };
				}
				break;
			}
			// The pass handles these.
			case "break":
			case "continue":
			case "try":
			case "return":
			case "comment":
			case "parallel":
			case "start":
			case "unparsed":
			case "run_function":
				return false;
			default:
				return written satisfies never;
		}
		const log = rows.reduce(logged, state.value.log);
		const current = state.value.fires.find((held) => sameRun(held, fire));
		const step = current?.steps[ref.path];
		const frame = current?.frames?.[site];
		const read = step?.until !== undefined || step?.awaits !== undefined || step?.items !== undefined;
		if (!current || !step || isEnded(step) || read || !frame) {
			return unwanted(rows, log, current, step);
		}
		if (awaits) {
			const tasks = tasksIn(awaits);
			const known = tasks.every(
				(task) => current.steps[task] !== undefined && treeStep(current, task)?.kind === "start",
			);
			if (!known) outcome = fail("unread", NO_TASK);
			else if (waitsForever(ref.path, awaits, current.steps)) outcome = fail("refused", WAITS_FOREVER);
		}
		const { variable } = outcome;
		const elsewhere = variableBytes(current.frames, site);
		const stored = variable ? withVariable(frame, variable.name, variable.value, elsewhere) : { frame };
		if ("refused" in stored) outcome = fail("refused", stored.refused);
		const next = outcome.step(step);
		const fires = patched(ref.member, {
			steps: { ...current.steps, [ref.path]: next },
			frames: { ...current.frames, [site]: "refused" in stored ? frame : stored.frame },
		});
		const failed =
			outcome.reason === undefined ? [] : [automationPass.endedRow(current, ref.path, next, outcome.reason)];
		return commit({ ...state.value, fires, log: failed.reduce(logged, log) });
	}

	/** Another fire set it since; toggles never outdate toggles. */
	const outdated = (fire: Fire, path: string, action: AutomationAction): boolean => {
		const target = isEffect(action) ? switchOf(action) : null;
		const newer = target ? own(state.value.landedSets, target.device) : undefined;
		return (
			newer !== undefined &&
			newer.member !== fire.member &&
			newer.at > intentAt(fire, path, (at) => automationPass.rootOf(fire, at)) &&
			!(newer.nature === "nudges" && target?.nature === "nudges")
		);
	};

	/** Read in the run function step's scope. */
	async function argsOf(
		fire: Fire,
		path: string,
		step: Extract<FunctionStep, { kind: "run_function" }>,
	): Promise<{ action: AutomationAction } | { refused: string }> {
		const variables = scopeOf(fire, { path });
		const args: Record<string, unknown> = {};
		for (const [name, arg] of Object.entries(step.args ?? {})) {
			if (arg.kind !== "expression") {
				args[name] = arg.value;
				continue;
			}
			const read = await evaluated(arg.text, variables);
			if (read === null) return { refused: VALUE_UNREAD };
			args[name] = read.value;
		}
		return resolvedRunFunction(step.function, args);
	}

	/** Read once, at start. */
	async function readStep(fire: Fire, ref: StepRef): Promise<boolean> {
		const own = ownTell(fire, ref.path);
		if (own) return readOwnTell(fire, ref, own);
		const written = treeStep(fire, ref.path);
		const frameSite = siteIn(fire, ref.path);
		if (written && written.kind !== "action" && written.kind !== "run_function" && frameSite !== null) {
			return readSteering(fire, ref, frameSite, written);
		}
		const rows: LogRow[] = [];
		const at = writtenStep(fire, ref.path);
		let read: { action: AutomationAction } | { refused: string };
		if (written?.kind === "run_function") read = await argsOf(fire, ref.path, written);
		else if (!at) read = { refused: FRAME_UNREAD };
		else read = await valuesOf(fire, at, rows);
		const log = rows.reduce(logged, state.value.log);
		const current = state.value.fires.find((held) => sameRun(held, fire));
		const step = current?.steps[ref.path];
		const site = siteIn(fire, ref.path);
		const frame = site === null ? undefined : current?.frames?.[site];
		if (!current || !step || isEnded(step) || !frame || site === null) return unwanted(rows, log, current, step);
		if (!("refused" in read) && outdated(current, ref.path, read.action)) read = { refused: NEWER_SET };
		if ("refused" in read) {
			const ended = refusedUnsent(step);
			const fires = patched(ref.member, { steps: { ...current.steps, [ref.path]: ended } });
			return commit({
				...state.value,
				fires,
				log: logged(log, automationPass.endedRow(current, ref.path, ended, read.refused)),
			});
		}
		const resolved = { ...frame.resolved, [ref.path]: read.action };
		const fires = patched(ref.member, { frames: { ...current.frames, [site]: { ...frame, resolved } } });
		return commit({ ...state.value, fires, log });
	}

	/** Placeholders filled, expressions read. */
	async function valuesOf(
		fire: Fire,
		at: WrittenAction,
		rows: LogRow[],
	): Promise<{ action: AutomationAction } | { refused: string }> {
		const variables = scopeOf(fire, at);
		const filled = fillerOf(fire, at.path, rows, variables);
		const kind = at.step.action;
		const spec = Object.hasOwn(AUTOMATION_ACTIONS, kind)
			? AUTOMATION_ACTIONS[kind as AutomationAction["kind"]]
			: null;
		const params: readonly AutomationActionParam[] = spec?.params ?? [];
		const raw: Record<string, unknown> = { kind };
		for (const [name, arg] of Object.entries(at.step.args)) {
			if (arg.kind === "expression") {
				const value = await evaluated(arg.text, variables);
				if (value === null) return { refused: VALUE_UNREAD };
				raw[name] = value.value;
				continue;
			}
			const written = arg.value;
			if (typeof written !== "string") {
				raw[name] = written;
				continue;
			}
			const max = params.find((held) => held.name === name && held.kind === "text")?.max;
			const text = await filled(written);
			const told = kind === "tell_assistant" && name === "message";
			raw[name] = told || max === undefined ? text : text.slice(0, max);
		}
		const { message, ...rest } = raw;
		const tells = kind === "tell_assistant" && typeof message === "string";
		return resolved(kind, tells ? { ...rest, ...filledMessage(message) } : raw);
	}

	const evaluated = async (source: string, variables: FireVariables): Promise<{ value: unknown } | null> => {
		try {
			return (await deps.placeholders?.()?.evaluate(source, variables)) ?? null;
		} catch (error) {
			console.error(`[automations] a value read failed: ${errorName(error)}`);
			return null;
		}
	};

	const shownOf = async (source: string, variables: FireVariables): Promise<string | null> => {
		try {
			return (await deps.placeholders?.()?.shown(source, variables)) ?? null;
		} catch (error) {
			console.error(`[automations] a subject read failed: ${errorName(error)}`);
			return null;
		}
	};

	/** Fills placeholders; a failure marks and logs once. */
	const fillerOf = (fire: Fire, path: string, rows: LogRow[], variables: FireVariables = fire.variables ?? {}) => {
		const placeholders = deps.placeholders?.();
		let threw = false;
		const row = (reason: string) => rows.push(automationPass.rowAt(fire, path, "unsure", reason));
		return async (text: string): Promise<string> => {
			if (!hasPlaceholders(text)) return unescapedText(text);
			if (!placeholders) {
				row("its placeholders cannot be read yet");
				return unreadText(text);
			}
			let read: Awaited<ReturnType<AutomationPlaceholders["fill"]>>;
			try {
				read = await placeholders.fill(text, variables);
			} catch (error) {
				// A thrown fill gives up.
				console.error(`[automations] a fill failed: ${errorName(error)}`);
				if (!threw) row("its placeholders could not be read");
				threw = true;
				return unreadText(text);
			}
			if (read.failed > 0) {
				row(`${read.failed} of its placeholders could not be read`);
			}
			return read.text;
		};
	};

	/** One claimed effect; the pump lands its outcome. */
	async function runOne(fire: Fire, ref: StepRef): Promise<boolean> {
		const rows: LogRow[] = [];
		const effect = stepAt(fire, ref.path);
		if (!effect) {
			spent.set(stepKey(ref), { ref, rows, attempt: { word: "refused" }, reason: NO_ACTION });
			return true;
		}
		const spec = AUTOMATION_ACTIONS[effect.kind];
		if (spec.home && !deps.isHome()) {
			spent.set(stepKey(ref), { ref, rows, attempt: { word: "refused" }, reason: NOT_HOME });
			return true;
		}
		const filled = fillerOf(fire, ref.path, rows);
		const texts: Record<string, string> = {};
		// Read at start.
		const written = siteIn(fire, ref.path) === null ? placeholderTextsOf([effect]) : [];
		for (const { param, text } of written) {
			const params: readonly AutomationActionParam[] = spec.params;
			const max = params.find((held) => held.name === param)?.max ?? EFFECT_TEXT_MAX;
			texts[param] = (await filled(text)).slice(0, max);
		}
		if (!deps.actions) {
			spent.set(stepKey(ref), { ref, rows, attempt: { word: "refused" }, reason: NO_ACTION });
			return true;
		}
		// Its own call's arguments, read now.
		let read: AutomationEffect = { ...effect, ...texts };
		if (read.kind === "mcp_call" && typeof read.args === "string") {
			const value = await evaluated(read.args, fire.variables ?? {});
			const { args: _written, ...bare } = read;
			const parsed = value === null ? null : resolved(read.kind, { ...bare, args: value.value });
			if (!parsed || "refused" in parsed || !isEffect(parsed.action)) {
				const reason = parsed && "refused" in parsed ? parsed.refused : VALUE_UNREAD;
				spent.set(stepKey(ref), { ref, rows, attempt: { word: "refused" }, reason });
				return true;
			}
			read = parsed.action;
		}
		const attempt = await runEffect(read, deps.actions);
		spent.set(stepKey(ref), { ref, rows, attempt });
		return true;
	}

	/** Its automation's own tell, its message filled. */
	async function readOwnTell(fire: Fire, ref: StepRef, tell: Tell): Promise<boolean> {
		const rows: LogRow[] = [];
		const filled = await fillerOf(fire, ref.path, rows)(tell.message ?? "");
		const log = rows.reduce(logged, state.value.log);
		const current = state.value.fires.find((held) => sameRun(held, fire));
		const step = current?.steps[ref.path];
		if (!current || !step || isEnded(step)) return unwanted(rows, log, current, step);
		const { message: _written, ...bare } = tell;
		const read: Tell = { ...bare, ...filledMessage(filled) };
		const resolved = { ...current.resolved, [ref.path]: read };
		return commit({ ...state.value, fires: patched(ref.member, { resolved }), log });
	}

	/** Outcomes in one write. */
	const landSpent = (): void => {
		const landed = automationPass.settle(state.value.fires, state.value, deps.now(), false, spent, isRunning);
		const fires = landed.fires.filter((fire) => !finished(fire));
		const next: State = {
			...state.value,
			log: landed.log,
			ran: landed.ran,
			landedSets: landed.landedSets,
			lastRuns: landed.lastRuns,
			fires,
		};
		if (canonicalJson(next) !== canonicalJson(state.value) && commit(next)) spent.clear();
	};

	const outbox = outboxOf(() => state.value.queue, deps.now);

	/** One band per crossing. */
	const derivedFields = (): DerivedField[] =>
		records.list().flatMap((record) => {
			const found = watchedOf(record.id, record.body.trigger);
			return found?.derived ? [{ id: found.field, incarnation: record.incarnation, body: found.derived }] : [];
		});

	/** Null unless an armed expression trigger. */
	const expressionRead = (record: OwnerRecord<Automation> | null) => {
		if (!record) return null;
		const { trigger } = record.body;
		if (trigger.kind !== "expression" || !armed(record)) return null;
		const { id, incarnation, revision } = record;
		return { id, incarnation, revision, source: trigger.source, type: trigger.type, unit: trigger.unit };
	};
	/** Automations by the watch they read. */
	const watchUsers = (): ReadonlyMap<string, readonly string[]> => {
		const users = new Map<string, string[]>();
		for (const { id, body } of records.list()) {
			const functions = [...reachOf(body, functionOf)].flatMap((at) => functionOf(at) ?? []).map(functionSources);
			const read = watchesRead({
				texts: [...placeholderTexts(body).map(({ text }) => text), ...functions.flatMap((held) => held.texts)],
				expressions: [
					...(body.trigger.kind === "expression" ? [body.trigger.source] : []),
					...functions.flatMap((held) => held.expressions),
				],
			});
			for (const name of read) users.set(name, [...(users.get(name) ?? []), id]);
		}
		return users;
	};
	const expressionTriggers = () => records.list().flatMap((record) => expressionRead(record) ?? []);
	const expressionTrigger = (id: string) => expressionRead(records.get(id));

	const rowOf = (record: OwnerRecord<Automation>): AutomationRow => {
		const invalid = records.invalidOf(record.id);
		const issues = issuesOf(record.body);
		const errors = issues.filter((issue) => issue.level === "error").length;
		const warnings = issues.filter((issue) => issue.level === "warning").length;
		const slot = own(state.value.slots, record.id);
		const lastRanAt = own(state.value.ran, record.id);
		const held = own(state.value.lastRuns, record.id);
		const lastRun = held && lastRunStands(record.id, held) ? held : undefined;
		const { trigger } = record.body;
		const current = slot?.revision === record.revision ? slot : undefined;
		const coming = isClock(trigger) && current && armed(record) ? nextSlot(trigger, current.at) : null;
		const nextRunAt =
			coming !== null && coming === current?.skip && isClock(trigger) ? nextSlot(trigger, coming) : coming;
		return {
			id: record.id,
			revision: record.revision,
			automation: record.body,
			sentence: sentenceOf(record.body),
			...(invalid === null ? {} : { invalid }),
			...(lastRanAt === undefined ? {} : { lastRanAt }),
			...(nextRunAt === null ? {} : { nextRunAt }),
			...(lastRun ? { lastRun: lastRun.run } : {}),
			...(errors > 0 ? { errors } : {}),
			...(warnings > 0 ? { warnings } : {}),
		};
	};

	const judged = (intent: AutomationIntent, held: readonly OwnerRecord<Automation>[]) =>
		judgeAutomationWrite(intent, {
			held,
			functions: store.list().filter(isFunctionRecord),
			unreadAutomations: store.unreadCount(AUTOMATION_KIND),
			unreadFunctions: store.unreadCount(FUNCTION_KIND),
			isHome: deps.isHome(),
			unit: deps.temperatureUnit?.() ?? "C",
			connectionName: (connection) => deps.actions?.connectionName?.(connection) ?? null,
			assess: (body, functions) => [...assessBody(body, functions)],
			copyIdOf: (automationId, from) => derivedFunctionId("copy", automationId, from),
			carryIdOf: (from) => derivedFunctionId("carry", "", from),
			unreadAt: (id) => store.unreadOf(id, AUTOMATION_KIND) || store.unreadOf(id, FUNCTION_KIND),
			unreadFunctionAt: (id) => store.unreadOf(id, FUNCTION_KIND),
		});

	/** Prunes removals, one commit. */
	const dropOwned = (revived: readonly string[], removed: readonly string[]): void => {
		if (revived.length === 0 && removed.length === 0) return;
		const gone = new Set(removed);
		const owned = (member: string) => {
			const owner = ownerOf(member);
			return owner !== null && gone.has(owner);
		};
		const held = state.value;
		const base: State = {
			...held,
			// Revived ids start unrun.
			ran: Object.fromEntries(Object.entries(held.ran).filter(([id]) => !revived.includes(id))),
			queue: { ...held.queue, events: held.queue.events.filter((event) => !owned(event.member)) },
		};
		const next: State = { ...base, ...pruned(base) };
		if (canonicalJson(next) !== canonicalJson(held) && !commit(next)) {
			console.warn("[automations] a removed automation's state was not dropped");
		}
	};

	const refusalWithLine = (refusal: AutomationSaveRefusal, reason: string): AutomationSaveRefusal =>
		refusal.line === undefined ? { ...refusal, line: reason.slice(0, SAVE_LINE_MAX) } : refusal;

	const storeRefused = (
		result: Extract<OwnerBatchResult<StoredBody>, { stored: false }>,
		writes: readonly OwnerWrite[],
		intent: AutomationIntent,
	): Extract<AutomationWritten, { written: false }> => ({
		written: false,
		reason: result.reason,
		refusal: refusalWithLine(storeRefusal(result, writes[result.at], sentFunctions(intent)), result.reason),
		...(result.record ? { record: result.record } : {}),
		...(result.issue ? { issue: result.issue } : {}),
	});

	/** `write`'s answer, unwritten. */
	function assess(
		intent: AutomationIntent,
		held: readonly OwnerRecord<Automation>[],
	): Extract<AutomationWritten, { written: false }> | Extract<AutomationVerdict, { kind: "writes" }> {
		const verdict = judged(intent, held);
		if (verdict.kind === "refused") {
			return {
				written: false,
				reason: verdict.reason,
				refusal: refusalWithLine(verdict.refusal, verdict.reason),
				...(verdict.confirm ? { confirm: verdict.confirm } : {}),
			};
		}
		const refused = store.refusalOf(verdict.writes);
		return refused ? storeRefused(refused, verdict.writes, intent) : verdict;
	}

	/** Every row lands, or none. */
	function write(intent: AutomationIntent): AutomationWritten {
		const held = records.list();
		const verdict = assess(intent, held);
		if ("written" in verdict) return verdict;
		for (const { id, why } of verdict.dropped) {
			console.warn(`[automations] ${intent.kind}: ${id} dropped: ${why}`);
		}
		const result = store.batch(verdict.writes);
		if (!result.stored) return storeRefused(result, verdict.writes, intent);
		const known = new Set(held.map((record) => record.id));
		const live = new Set(records.list().map((record) => record.id));
		dropOwned(
			verdict.writes.filter((row) => row.op === "remove" || !known.has(row.id)).map((row) => row.id),
			held.filter((record) => !live.has(record.id)).map((record) => record.id),
		);
		// Bands follow their crossings.
		deps.fields.derivedChanged();
		deps.onWritten?.();
		drain();
		tick();
		return { written: true, records: result.records, dropped: verdict.dropped };
	}

	/** Derived ids never answered. */
	const sentFunctions = (intent: AutomationIntent): ReadonlySet<string> =>
		intent.kind === "save"
			? new Set([
					...(intent.function?.as === "edit" ? [intent.function.id] : []),
					...(intent.runFunctions ?? []).map((each) => each.id),
				])
			: new Set();

	const storeRefusal = (
		refusal: Extract<OwnerBatchResult<StoredBody>, { stored: false }>,
		write: OwnerWrite | undefined,
		sent: ReadonlySet<string>,
	): AutomationSaveRefusal => {
		const kind = write?.op === "put" ? write.kind : (store.get(write?.id ?? "")?.kind ?? AUTOMATION_KIND);
		const record = kind === FUNCTION_KIND ? "function" : "automation";
		const which = record === "function" && write && sent.has(write.id) ? { id: write.id } : {};
		const { cause } = refusal;
		if (typeof cause === "object") {
			if (cause.cap === TOTAL_CAP) return { code: "full", max: cause.max };
			return { code: "full", kind: cause.cap === FUNCTION_KIND ? "function" : "automation", max: cause.max };
		}
		switch (cause) {
			case "invalid": {
				const { issue } = refusal;
				if (!issue) return { code: "invalid", record, ...which, line: refusal.reason.slice(0, SAVE_LINE_MAX) };
				const path = issue.path.join(".");
				const place = stepPlaceOf(issue);
				return issue.code === STEP_ISSUE_CODE
					? { code: "invalid", record, ...which, path, ...place, line: issue.message.slice(0, SAVE_LINE_MAX) }
					: { code: "invalid", record, ...which, path, line: `the ${record} is invalid` };
			}
			case "moved": {
				return refusal.record
					? { code: "changed", record, ...which, revision: refusal.record.revision }
					: { code: "changed", record, ...which };
			}
			case "newer_build":
				return record === "function"
					? { code: "newer_function", record, ...which }
					: { code: "newer_automation", ...(write ? { id: write.id } : {}) };
			case "spent":
				return { code: "invalid", record, ...which, path: "revision" };
			case "bad_id":
				return { code: "invalid", record, ...which, path: "id" };
			case "absent":
			case "removed":
				return { code: "gone", record, ...which };
			case "unsaved":
				return { code: "unwritten", record };
		}
	};

	/** Trigger reads, through functions it runs. */
	const readsThrough = (
		fn: AutomationFunction,
		lookup: FunctionOf,
	): { variables: string[]; eventFields: string[] } => {
		const own = functionReads(fn);
		const variables = new Set(own.variables);
		const eventFields = new Set(own.eventFields);
		const seen = new Set<string>();
		const take = (id: string): void => {
			const target = seen.has(id) ? null : lookup(id);
			seen.add(id);
			if (!target) return;
			const declared = new Set(target.params.map((param) => param.name));
			const reads = functionReads(target);
			for (const name of reads.variables) if (!declared.has(name)) variables.add(name);
			for (const field of reads.eventFields) eventFields.add(field);
			for (const below of functionsRunBy(target)) take(below);
		};
		for (const run of functionsRunBy(fn)) take(run);
		return { variables: [...variables].sort(), eventFields: [...eventFields].sort() };
	};

	/** One read; a function no automation reaches is unlisted. */
	const listing = (): { automations: AutomationRow[]; functions: AutomationFunctionRow[] } => {
		const all = store.list();
		const automations = all.filter(isAutomationRecord);
		const held = all.filter(isFunctionRecord);
		const reaching = automations.map((record) => ({ record, enters: reachOf(record.body, functionOf) }));
		const functions = held.flatMap((record) => {
			const reachers = reaching.filter(({ enters }) => enters.has(record.id)).map((each) => each.record);
			if (reachers.length === 0) return [];
			const invalid = store.invalidOf(record.id);
			return [
				{
					id: record.id,
					revision: record.revision,
					function: record.body,
					users: reachers
						.filter((each) => pointerOf(each.body)?.function === record.id)
						.map((each) => each.id),
					runBy: held.filter((each) => functionsRunBy(each.body).includes(record.id)).map((each) => each.id),
					moves: reachers.some((each) => movesWithHome(each.body)),
					reads: readsThrough(record.body, functionOf),
					...(invalid === null ? {} : { invalid }),
				},
			];
		});
		return { automations: automations.map(rowOf), functions };
	};

	/** Both rows from one read. */
	function saveOp(op: Omit<Extract<ConsoleOp, { kind: "automation_save" }>, "kind">): ConsoleAutomationSaveResult {
		const { kind: _kind, ...intent } = saveIntentOf(op);
		const saved = save(intent);
		if (!saved.stored) return { stored: false, refusal: refusalWithLine(saved.refusal, saved.reason) };
		const listed = listing();
		const row = listed.automations.find((held) => held.id === saved.automation.id);
		const pointer = pointerOf(saved.automation.body);
		const fn = pointer ? listed.functions.find((held) => held.id === pointer.function) : undefined;
		const wrote = new Set((op.runFunctions ?? []).map((each) => each.id));
		const runFunctions = listed.functions.filter((held) => wrote.has(held.id));
		const issues = issuesOf(saved.automation.body).slice(0, AUTOMATION_ISSUES_MAX);
		return {
			stored: true,
			...(row ? { automation: row } : {}),
			...(fn ? { function: fn } : {}),
			...(wrote.size > 0 ? { runFunctions } : {}),
			...(issues.length > 0 ? { issues } : {}),
		};
	}

	/** Proposed save issues. */
	const issuesLeft = (writes: readonly OwnerWrite[], id: string, sent: ReadonlySet<string>): AutomationIssue[] => {
		const putAt = (at: string) => writes.find((row) => row.op === "put" && row.id === at);
		const row = putAt(id);
		const body = row?.op === "put" ? AutomationSchema.safeParse(row.body) : null;
		if (!body?.success) return [];
		const lookup: FunctionOf = (at) => {
			const put = putAt(at);
			if (put?.op !== "put" || put.kind !== FUNCTION_KIND) return functionOf(at);
			const fn = FunctionSchema.safeParse(put.body);
			return fn.success ? fn.data : null;
		};
		return issuesOf(body.data, lookup)
			.slice(0, AUTOMATION_ISSUES_MAX)
			.map((issue) => {
				// Unwritten ids stay omitted.
				if (issue.id === undefined || sent.has(issue.id) || functionOf(issue.id) !== null) return issue;
				const { id: _derived, ...unnamed } = issue;
				return unnamed;
			});
	};

	const saveIntentOf = (
		op: Omit<Extract<ConsoleOp, { kind: "automation_save" | "automation_check" }>, "kind">,
	): Extract<AutomationIntent, { kind: "save" }> => ({
		kind: "save",
		id: op.automationId,
		body: op.automation,
		base: op.automationBase,
		...(op.function ? { function: op.function } : {}),
		...(op.runFunctions ? { runFunctions: op.runFunctions } : {}),
		...(op.functionBase === undefined ? {} : { functionBase: op.functionBase }),
		confirmed: op.confirmed === true,
	});

	/** A save's answer, unwritten. */
	function checkOp(op: Omit<Extract<ConsoleOp, { kind: "automation_check" }>, "kind">): ConsoleAutomationCheckResult {
		const verdict = assess(saveIntentOf(op), records.list());
		const pointer = pointerOf(op.automation);
		const sent = op.function && FunctionSchema.safeParse(op.function.body);
		const body = sent ? (sent.success ? sent.data : null) : pointer ? functionOf(pointer.function) : null;
		// As the save would leave them.
		const written = new Map((op.runFunctions ?? []).map((each) => [each.id, FunctionSchema.safeParse(each.body)]));
		const lookup: FunctionOf = (id) => {
			const sentTarget = written.get(id);
			return sentTarget ? (sentTarget.success ? sentTarget.data : null) : functionOf(id);
		};
		const reads = body ? { reads: readsThrough(body, lookup) } : {};
		if ("written" in verdict) return { ready: false, refusal: verdict.refusal, ...reads };
		const issues = issuesLeft(verdict.writes, op.automationId, sentFunctions(saveIntentOf(op)));
		return { ready: true, ...reads, ...(issues.length > 0 ? { issues } : {}) };
	}

	function save(intent: Omit<Extract<AutomationIntent, { kind: "save" }>, "kind">): AutomationSaved {
		const result = write({ kind: "save", ...intent });
		if (!result.written) return { stored: false, refusal: result.refusal, reason: result.reason };
		const automation = result.records.find((record) => record?.id === intent.id);
		if (!automation || !isAutomationRecord(automation))
			return { stored: false, refusal: { code: "gone", record: "automation" }, reason: "not saved; try again" };
		const pointed = pointerOf(automation.body)?.function;
		const fn = result.records.find((record) => record?.id === pointed);
		return { stored: true, automation, ...(fn && isFunctionRecord(fn) ? { function: fn } : {}) };
	}

	drain();
	tick();

	return {
		list: () => records.list(),
		/** Null when not held. */
		functionOf,
		functionRows: () =>
			store
				.list()
				.filter(isFunctionRecord)
				.map((record) => ({ id: record.id, name: record.body.name, params: record.body.params })),
		givenOf,
		/** Refusals use error level. */
		stepIssuesOf(
			body: { params: readonly FunctionParam[]; steps: readonly FunctionStep[] },
			trigger?: AutomationTrigger,
		): StepIssueAt[] {
			const parsed = FunctionSchema.safeParse({ name: "", ...body });
			if (!parsed.success) return [];
			return stepIssuesOf(parsed.data, trigger).map(
				({ step, param, start, end, case: at, chip, message, level }) => ({
					step,
					...(param === undefined ? {} : { param }),
					...(start === undefined ? {} : { start }),
					...(end === undefined ? {} : { end }),
					...(at === undefined ? {} : { case: at }),
					...(chip === undefined ? {} : { chip }),
					message,
					level: level === "refuses" ? "error" : level,
				}),
			);
		},
		rows: (): AutomationRow[] => records.list().map(rowOf),
		listing,
		saveOp,
		checkOp,
		write,
		/** Why `write` would refuse it; writes nothing. */
		refusalOf(intent: AutomationIntent): { reason: string; full: boolean } | null {
			const verdict = assess(intent, records.list());
			return "written" in verdict ? { reason: verdict.reason, full: verdict.refusal.code === "full" } : null;
		},
		derivedFields,
		expressionTriggers,
		expressionTrigger,
		watchUsers,
		save,
		ownerPut(id: string, body: unknown, base: number, confirmed = false): ConsoleAutomationPutResult {
			const result = write({ kind: "owner_put", id, body, base, confirmed });
			const landed = result.written ? result.records[0] : result.record;
			const record = landed && isAutomationRecord(landed) ? landed : records.get(id);
			if (result.written && record) return { stored: true, revision: record.revision, row: rowOf(record) };
			return {
				stored: false,
				revision: record?.revision ?? 0,
				reason: result.written ? "not saved; try again" : result.reason,
				...(record ? { row: rowOf(record) } : {}),
				...(!result.written && result.confirm ? { confirm: result.confirm } : {}),
			};
		},
		ownerRemove(id: string, base: number): ConsoleAutomationDeleteResult {
			const result = write({ kind: "owner_remove", id, base });
			return result.written ? { deleted: true } : { deleted: false, reason: result.reason };
		},
		/** Fires each match once per event. */
		fireEvents(
			matched: readonly { automation: string; key: string; variables: FireVariables }[],
			at: number,
		): void {
			const work = workOf();
			const fired = [...state.value.fired];
			for (const { automation, key, variables } of matched) {
				const record = records.get(automation);
				if (!record || !armed(record)) continue;
				const member = memberOf(record.id, record.incarnation, key);
				const { trigger } = record.body;
				// Gated tells count too.
				const cools = (gateOf(trigger)?.coolDownMs ?? 0) > 0;
				const runs = Object.keys(runSteps(record.body)).length > 0;
				if ((!runs && !cools) || fired.includes(member)) continue;
				fired.push(member);
				fire(work, record, { member, seq: 0, at }, variables, fieldsOf(variables));
			}
			if (fired.length === state.value.fired.length) return;
			const lost = fired.length - state.value.fired.length;
			if (
				commit({
					...state.value,
					fires: work.fires,
					fired: fired.slice(-FIRED_MAX),
					log: work.log,
					gates: work.gates,
					order: work.order,
				})
			)
				pump();
			else console.warn(`[automations] ${lost} event fires were not recorded and will not run`);
		},
		/** Once by hand; a repeated call id answers as the first did. */
		run(id: string, callId: string): ConsoleAutomationRunResult {
			const record = records.get(id);
			if (!record) return { ran: false, refusal: "gone" };
			if (!record.body.enabled) return { ran: false, refusal: "off" };
			if (!armed(record)) return { ran: false, refusal: "invalid" };
			const { trigger } = record.body;
			if (trigger.kind === "event" && !deps.isHome()) return { ran: false, refusal: "away" };
			const member = memberOf(record.id, record.incarnation, "manual", callId);
			if (state.value.fired.includes(member)) return { ran: true };
			// An event by hand has no event.
			const variables = trigger.kind === "event" ? {} : variablesNow(trigger, record.id);
			const work = workOf();
			const admitted = fire(
				work,
				record,
				{ member, seq: 0, at: deps.now() },
				variables,
				fieldsOf(variables),
				true,
			);
			const next = {
				...state.value,
				fires: work.fires,
				fired: [...state.value.fired, member].slice(-FIRED_MAX),
				log: work.log,
				gates: work.gates,
				order: work.order,
			};
			if (!commit(next)) return { ran: false, refusal: "not_admitted" };
			if (admitted) pump();
			return admitted ? { ran: true } : { ran: false, refusal: "not_admitted" };
		},
		/** Resolves when idle. */
		async settled(): Promise<void> {
			while (running.size > 0 || reading) await Promise.all([...runningDone(), reading]);
		},
		/** Event automations that woke the assistant. */
		noteEvents(ids: readonly string[], at: number): void {
			if (ids.length === 0) return;
			const live = new Set(records.list().map((record) => record.id));
			const ran = Object.fromEntries(Object.entries(state.value.ran).filter(([id]) => live.has(id)));
			for (const id of ids) if (live.has(id)) ran[id] = at;
			commit({ ...state.value, ran });
		},
		/** Read-time validity; never stored. */
		invalidOf: (id: string): string | null => records.invalidOf(id),
		variablesNow,
		/** Field commit callback. */
		drain: (): void => {
			drain();
		},
		/** Missed clocks, due holds. */
		tick: (): void => {
			tick();
			if (holdsDue()) drain(true);
		},
		/** Sensors gone silent, or heard again. */
		watchSensors: (): void => {
			watchSensors();
		},
		/** On the persist tick. */
		sweepFunctions,
		/** Stops clocks and runs; awaits the run in flight. */
		async stop(): Promise<void> {
			stopped = true;
			if (clock) deps.timers?.clearTimer(clock.handle());
			clock = null;
			while (running.size > 0 || reading) await Promise.all([...runningDone(), reading]);
			landSpent();
		},
		/** Clear events, then drain; a repeat retries. */
		/** False when the write did not land. */
		emptyOutbox(): boolean {
			return (
				state.value.queue.events.length === 0 ||
				commit({ ...state.value, queue: { ...state.value.queue, events: [] } })
			);
		},
		clear(members: readonly string[]): boolean {
			const events = state.value.queue.events.filter((event) => !members.includes(event.member));
			if (
				events.length !== state.value.queue.events.length &&
				!commit({ ...state.value, queue: { ...state.value.queue, events } })
			) {
				return false;
			}
			return drain();
		},
		sentenceOf: (id: string): string | null => {
			const record = records.list().find((held) => held.id === id);
			return record ? sentenceOf(record.body) : null;
		},
		/** A source's armed event automations. */
		eventsOf(
			sourceId: string,
			now = deps.now(),
		): { id: string; trigger: EventTrigger; when: TellWhen | null; cooling: boolean }[] {
			return records.list().flatMap((record) => {
				const { trigger } = record.body;
				if (trigger.kind !== "event" || trigger.source !== sourceId || !armed(record)) return [];
				const settings = gateOf(trigger);
				const held = own(state.value.gates, record.id);
				const cooling = settings !== null && gate(settings, held, record.incarnation, now).verdict !== "pass";
				return [{ id: record.id, trigger, when: laneTellWhen(record.body, functionOf), cooling }];
			});
		},
		/** Logged once while standing. */
		noteExpression(id: string, reason: string | null): void {
			if (reason === null || !records.get(id)) return;
			const row = triggerRow({ automation: id, seq: 0, at: deps.now() }, "unsure", reason);
			const log = logged(state.value.log, row);
			if (log !== state.value.log) commit({ ...state.value, log });
		},
		/** Poll gate, no writes. */
		eventGate(at: number): (id: string) => boolean {
			let gates = state.value.gates;
			return (id) => {
				const record = records.get(id);
				const settings = record ? gateOf(record.body.trigger) : null;
				if (!record || !settings) return true;
				const judged = gate(settings, own(gates, id), record.incarnation, at);
				const passed = judged.verdict === "pass";
				gates = gateSet(gates, id, passed ? fired(settings, judged.next, record.incarnation, at) : judged.next);
				return passed;
			};
		},
		log: (): readonly LogRow[] => state.value.log.rows,
		/** Null before it ran, or once what it runs changed. */
		lastRun: (id: string): AutomationLastRun | null => {
			const held = own(state.value.lastRuns, id);
			return held && lastRunStands(id, held) ? held.run : null;
		},
		/** Checkpoint with gate times. */
		checkpoint: (id: string) => {
			const held = own(state.value.automations, id);
			const { firedAt, heardAt, hold } = own(state.value.gates, id) ?? {};
			if (!held && firedAt === undefined && heardAt === undefined && !hold) return null;
			return {
				...held,
				...(firedAt === undefined ? {} : { firedAt }),
				...(heardAt === undefined ? {} : { heardAt }),
				...(hold ? { hold: { at: hold.at } } : {}),
			};
		},
		queued: () => state.value.queue,
		outbox,
	};
}

export type Automations = ReturnType<typeof createAutomations>;
