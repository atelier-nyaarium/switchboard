// A fired trigger's step progress.

import { z } from "zod";
import { byPath, reached, siteAmong } from "../../shared/automation-walk.js";
import {
	AUTOMATION_ACTIONS_MAX,
	type Automation,
	FunctionArgsSchema,
	ResolvedActionSchema,
} from "../../shared/schemasAutomation.js";
import { FRAME_VARIABLES_MAX, FUNCTION_STEPS_MAX, RUN_BRANCHES_MAX } from "../../shared/schemasFunction.js";
import { FAILURE_CODES, FAILURE_MESSAGE_MAX } from "./automationFrames.js";
import { BEHIND, CROWDED, type LostReason, REPLACED, TOO_MANY } from "./automationLog.js";
import { type AutomationEffect, natureOf } from "./automationRunner.js";
import {
	claimed,
	FRESH_STEP,
	isEnded,
	type Nature,
	nextPass,
	type Step,
	StepPathSchema,
	StepSchema,
} from "./automationSteps.js";

/** Runs waiting on their steps. */
export const FIRES_MAX = 64;
/** Event fires of one automation not yet started. */
export const WAITING_EVENTS_MAX = 8;
/** An automation's own list, then its function's first one. */
const LANE_TELLS_MAX = AUTOMATION_ACTIONS_MAX + FUNCTION_STEPS_MAX;

const VariablesSchema = z.record(z.string(), z.object({ value: z.unknown(), shown: z.string().optional() }));

const FireBase = {
	member: z.string(),
	automation: z.string(),
	incarnation: z.string(),
	/** Version key; an edit retires the fire. */
	revision: z.number().int().positive(),
	/** The transition it answers; zero for a slot or an event. */
	seq: z.number().int().nonnegative(),
	at: z.number().int(),
	/** Trigger values for placeholders. */
	variables: VariablesSchema.optional(),
};

const OneFailureSchema = z.strictObject({
	code: z.enum(FAILURE_CODES),
	message: z.string().max(FAILURE_MESSAGE_MAX),
});

export const FailureSchema = OneFailureSchema.extend({
	/** First failure per branch. */
	errors: z.array(OneFailureSchema).max(RUN_BRANCHES_MAX).optional(),
});

/** One variable's JSON. */
export const FRAME_VARIABLE_BYTES_MAX = 32 * 1024;
/** A run's variables together, across its frames. */
export const RUN_VARIABLES_BYTES_MAX = 128 * 1024;

export const FrameSchema = z.strictObject({
	function: z.string(),
	incarnation: z.string(),
	revision: z.number().int().positive(),
	/** Pinned at start. */
	resolved: z.record(StepPathSchema, ResolvedActionSchema).optional(),
	/** The first failure nothing caught. */
	failed: FailureSchema.optional(),
	/** By its try's path: what `e` reads in that catch. */
	caught: z.record(StepPathSchema, FailureSchema).optional(),
	/** Uncaught failure per branch. */
	branches: z.record(StepPathSchema, FailureSchema).optional(),
	/** By name. */
	variables: z.record(z.string(), z.json()).optional(),
	/** Run arguments by parameter. */
	args: FunctionArgsSchema.optional(),
});
export type Frame = z.infer<typeof FrameSchema>;

export const TOO_MANY_VARIABLES = `more than ${FRAME_VARIABLES_MAX} variables`;
export const VALUE_TOO_LARGE = "its value is too large for a variable";

type JsonValue = z.infer<ReturnType<typeof z.json>>;
const bytesOf = (value: unknown): number => Buffer.byteLength(JSON.stringify(value) ?? "", "utf8");

/** A fire's variables in every frame but one. */
export const variableBytes = (frames: Readonly<Record<string, Frame>> | undefined, except: string): number =>
	Object.entries(frames ?? {}).reduce(
		(sum, [site, frame]) => (site === except || !frame.variables ? sum : sum + bytesOf(frame.variables)),
		0,
	);

/** Sole writer of a frame's variables. */
export function withVariable(
	frame: Frame,
	name: string,
	value: unknown,
	elsewhere = 0,
): { frame: Frame } | { refused: string } {
	let stored: JsonValue;
	try {
		const json = JSON.stringify(value);
		if (json === undefined || Buffer.byteLength(json, "utf8") > FRAME_VARIABLE_BYTES_MAX)
			return { refused: VALUE_TOO_LARGE };
		stored = JSON.parse(json) as JsonValue;
	} catch {
		return { refused: VALUE_TOO_LARGE };
	}
	const variables = { ...frame.variables, [name]: stored };
	if (Object.keys(variables).length > FRAME_VARIABLES_MAX) return { refused: TOO_MANY_VARIABLES };
	if (bytesOf(variables) + elsewhere > RUN_VARIABLES_BYTES_MAX) return { refused: VALUE_TOO_LARGE };
	return { frame: { ...frame, variables } };
}

export const frameKey = (frame: Pick<Frame, "function" | "incarnation" | "revision">): string =>
	`${frame.function}:${frame.incarnation}:${frame.revision}`;

/** A fired trigger awaiting its run. */
export const FireSchema = z
	.strictObject({
		...FireBase,
		/** By step path. */
		steps: z.record(StepPathSchema, StepSchema),
		/** Active step per branch. */
		active: z.array(StepPathSchema).max(RUN_BRANCHES_MAX),
		/** By run function step path. */
		frames: z.record(StepPathSchema, FrameSchema).optional(),
		/** Tell fields. */
		fields: z.record(z.string(), z.string()).optional(),
		/** Its own tells, as read at their turn. */
		resolved: z.record(StepPathSchema, ResolvedActionSchema).optional(),
		/** Every step is its own tell. */
		light: z.literal(true).optional(),
		/** The tells the lane told, by path. */
		lane: z.array(StepPathSchema).max(LANE_TELLS_MAX).optional(),
		/** Loop passes begun again, across its loops. */
		passes: z.number().int().nonnegative().optional(),
		/** Functions a loop's earlier passes entered, each version once. */
		left: z.array(FrameSchema.pick({ function: true, incarnation: true, revision: true })).optional(),
	})
	.refine((fire) => fire.active.every((path) => Object.hasOwn(fire.steps, path)));
export type Fire = z.infer<typeof FireSchema>;
export type FireVariables = NonNullable<Fire["variables"]>;

/** Passes a run makes at once. */
export const RUN_PASSES_BURST = 1_000;
/** One more pass each, past the burst. */
export const PASS_PACE_MS = 1_000;

/** A spinning loop is paced, never ended. */
export const paced = (fire: Pick<Fire, "passes" | "at">, now: number): boolean =>
	(fire.passes ?? 0) >= RUN_PASSES_BURST + Math.floor(Math.max(0, now - fire.at) / PASS_PACE_MS);

/** A loop's turn again: nothing beneath it is kept. */
export function passAgain(fire: Fire, site: string, loop: string): Fire {
	const kept = <T>(held: Readonly<Record<string, T>>): Record<string, T> =>
		Object.fromEntries(Object.entries(held).filter(([path]) => !path.startsWith(`${loop}.`)));
	const frames = kept(fire.frames ?? {});
	const dropped = Object.entries(fire.frames ?? {}).filter(([at]) => !Object.hasOwn(frames, at));
	const left = new Map((fire.left ?? []).map((held) => [frameKey(held), held]));
	for (const [, { function: id, incarnation, revision }] of dropped) {
		left.set(frameKey({ function: id, incarnation, revision }), { function: id, incarnation, revision });
	}
	const frame = frames[site];
	if (frame) {
		frames[site] = {
			...frame,
			...(frame.resolved ? { resolved: kept(frame.resolved) } : {}),
			...(frame.caught ? { caught: kept(frame.caught) } : {}),
			...(frame.branches ? { branches: kept(frame.branches) } : {}),
		};
	}
	const step = fire.steps[loop];
	return {
		...fire,
		passes: (fire.passes ?? 0) + 1,
		...(left.size > 0 ? { left: [...left.values()] } : {}),
		steps: { ...kept(fire.steps), [loop]: step ? nextPass(step) : FRESH_STEP },
		frames,
	};
}

/** A stored fire; null when unreadable. */
export function readFire(row: unknown): Fire | null {
	const parsed = FireSchema.safeParse(row);
	return parsed.success ? parsed.data : null;
}

export interface StepRef {
	member: string;
	path: string;
}

export const stepKey = (ref: StepRef): string => `${ref.member}#${ref.path}`;

/** Owning run function step. */
export const siteIn = (fire: Pick<Fire, "frames">, path: string): string | null =>
	siteAmong(path, Object.keys(fire.frames ?? {}));

/** A step whose attempt may go, and when it fell due. */
export interface Runnable {
	ref: StepRef;
	dueAt: number;
}

/** Step paths in the order written. */
export const pathsOf = (fire: Fire): string[] => Object.keys(fire.steps).sort(byPath);

/** Every action it lists. */
export const stepsOf = (automation: Pick<Automation, "actions">): Fire["steps"] =>
	Object.fromEntries(reached(automation).map((at) => [at.path, FRESH_STEP]));

export const withStep = (fire: Fire, path: string, step: Step): Fire => ({
	...fire,
	steps: { ...fire.steps, [path]: step },
});

export const claimedPaths = (fire: Fire): string[] => pathsOf(fire).filter((path) => fire.steps[path]?.claimed);

/** Run function steps stay open until their frame ends. */
const hasOpenSteps = (fire: Fire): boolean => Object.values(fire.steps).some((step) => !isEnded(step));

export const finished = (fire: Fire): boolean => !hasOpenSteps(fire);

export const holdsClaim = (fire: Fire): boolean => claimedPaths(fire).length > 0;

/** A step's turn came. */
export const started = (fire: Fire): boolean => fire.active.length > 0;

/** Started with steps left; never evicted. */
export const live = (fire: Fire): boolean => started(fire) && hasOpenSteps(fire);

/** Steps left, no turn begun. */
export const unstarted = (fire: Fire): boolean => hasOpenSteps(fire) && !started(fire);

/** Its automation's oldest fire with steps left, and every light one. */
export function mayRun(fires: readonly Fire[]): Set<string> {
	const seen = new Set<string>();
	const runs = new Set<string>();
	for (const fire of fires) {
		if (!hasOpenSteps(fire)) continue;
		if (fire.light) {
			runs.add(fire.member);
			continue;
		}
		if (seen.has(fire.automation)) continue;
		seen.add(fire.automation);
		runs.add(fire.member);
	}
	return runs;
}

export interface Target extends StepRef {
	device: string;
}

/** Global attempt limit. */
export const EFFECTS_MAX = 4;

/** Oldest due; fire then written path; one device attempt at a time, retries included. */
export function nextEffects(
	runnable: readonly Runnable[],
	targets: readonly Target[],
	busy: { free: number; devices: ReadonlySet<string> },
): StepRef[] {
	const deviceOf = (ref: StepRef) => targets.find((held) => stepKey(held) === stepKey(ref))?.device;
	const taken = new Set(busy.devices);
	const chosen: StepRef[] = [];
	const order = runnable.map((held, at) => ({ held, at })).sort((a, b) => a.held.dueAt - b.held.dueAt || a.at - b.at);
	for (const { held } of order) {
		if (chosen.length >= busy.free) break;
		const device = deviceOf(held.ref);
		if (device !== undefined) {
			const earlier = targets.some(
				(other) =>
					other.member === held.ref.member &&
					other.device === device &&
					byPath(other.path, held.ref.path) < 0,
			);
			if (taken.has(device) || earlier) continue;
			taken.add(device);
		}
		chosen.push(held.ref);
	}
	return chosen;
}

/** Fire time or an enclosing branch's last wait. */
export const intentAt = (
	fire: Pick<Fire, "at" | "steps">,
	path: string,
	rootOf: (path: string) => string | null,
): number =>
	Object.entries(fire.steps).reduce((latest, [at, step]) => {
		if (!isEnded(step) || step.until === undefined || byPath(at, path) >= 0) return latest;
		const root = rootOf(at);
		const mine = root === null || path === root || path.startsWith(`${root}.`);
		return mine ? Math.max(latest, step.until) : latest;
	}, fire.at);

/** One admission, never its successor. */
export const sameRun = (a: Fire, b: Fire): boolean =>
	a.member === b.member &&
	a.incarnation === b.incarnation &&
	a.revision === b.revision &&
	a.seq === b.seq &&
	a.at === b.at;

/** A landed switch step, dated by `intentAt`. */
export interface LandedSet {
	member: string;
	device: string;
	nature: Nature;
	at: number;
}

/** The switch an effect acts on, and how. */
export const switchOf = (effect: AutomationEffect | null): { device: string; nature: Nature } | null =>
	effect?.kind === "device_set" ? { device: effect.device, nature: natureOf(effect) } : null;

/** Open, unclaimed steps on the same switch in older fires; a toggle never outdates a toggle. */
export function outdatedSets(
	fires: readonly Fire[],
	landed: readonly LandedSet[],
	stepAt: (fire: Fire, path: string) => AutomationEffect | null,
	rootOf: (fire: Fire, path: string) => string | null,
): { member: string; path: string }[] {
	return fires.flatMap((fire) =>
		pathsOf(fire).flatMap((path) => {
			const step = fire.steps[path] as Step;
			if (isEnded(step) || step.claimed) return [];
			const target = switchOf(stepAt(fire, path));
			if (target === null) return [];
			const newer = landed.some(
				(set) =>
					set.member !== fire.member &&
					set.device === target.device &&
					set.at > intentAt(fire, path, (at) => rootOf(fire, at)) &&
					!(set.nature === "nudges" && target.nature === "nudges"),
			);
			return newer ? [{ member: fire.member, path }] : [];
		}),
	);
}

export interface Admitted {
	fires: Fire[];
	admitted: boolean;
	rows: { fire: Fire; outcome: "skipped" | "failed"; reason: LostReason }[];
}

/** Its least advanced idle fire; a light one goes first. */
const victimOf = (held: readonly Fire[]): Fire | undefined => {
	const free = held.filter((fire) => fire.light === true || !live(fire));
	return free.find((fire) => fire.light === true) ?? free.find(unstarted) ?? free[0];
};

export interface AdmitRule {
	supersede: boolean;
	earlier: (member: string) => boolean;
	waitingMax?: number;
	/** The fire holding its own tells alone; null when it has none. */
	tells: (fire: Fire) => Fire | null;
}

/** Past the bound, the heaviest automation drops one. A light fire is never replaced or counted waiting. */
export function admit(fires: readonly Fire[], incoming: Fire, rule: AdmitRule): Admitted {
	const held = [...fires];
	const rows: Admitted["rows"] = [];
	const waits = (fire: Fire): boolean => fire.automation === incoming.automation && !fire.light && unstarted(fire);
	const older = rule.supersede
		? held.findIndex((fire) => fire.member !== incoming.member && waits(fire) && rule.earlier(fire.member))
		: -1;
	const replaced = held[older];
	if (replaced) {
		rows.push({ fire: replaced, outcome: "skipped", reason: REPLACED });
		const tells = rule.tells(replaced);
		if (tells) held[older] = tells;
		else held.splice(older, 1);
	}
	let admitted = incoming;
	if (rule.waitingMax !== undefined && !incoming.light && hasOpenSteps(incoming)) {
		if (held.filter(waits).length >= rule.waitingMax) {
			rows.push({ fire: incoming, outcome: "skipped", reason: BEHIND });
			const tells = rule.tells(incoming);
			// Its tells go while there is room.
			if (!tells || held.length >= FIRES_MAX) return { fires: held, admitted: false, rows };
			admitted = tells;
		}
	}
	return room(held, admitted, rows);
}

/** Past the bound, the largest holder gives one up. */
function room(held: readonly Fire[], incoming: Fire, rows: Admitted["rows"]): Admitted {
	if (held.length < FIRES_MAX) return { fires: [...held, incoming], admitted: true, rows };
	const holders = new Map<string, Fire[]>();
	for (const fire of [...held, incoming])
		holders.set(fire.automation, [...(holders.get(fire.automation) ?? []), fire]);
	// On a tie, the newcomer's pays.
	const own = (group: Fire[]) => (group.includes(incoming) ? 1 : 0);
	const largest = [...holders.values()].sort((a, b) => b.length - a.length || own(b) - own(a));
	const victim = largest.map(victimOf).find((fire) => fire !== undefined);
	if (!victim || victim === incoming) {
		rows.push({ fire: incoming, outcome: "failed", reason: TOO_MANY });
		return { fires: [...held], admitted: false, rows };
	}
	rows.push({ fire: victim, outcome: "skipped", reason: CROWDED });
	return { fires: [...held.filter((fire) => fire !== victim), incoming], admitted: true, rows };
}

export const claim = (fires: readonly Fire[], ref: StepRef, now: number): Fire[] =>
	fires.map((fire) => {
		const step = fire.steps[ref.path];
		return fire.member === ref.member && step ? withStep(fire, ref.path, claimed(step, now)) : fire;
	});
