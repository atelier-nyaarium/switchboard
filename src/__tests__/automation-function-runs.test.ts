import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { composeAutomations } from "../gateway/compose/composeAutomations.js";
import { type Fire, RUN_PASSES_BURST } from "../gateway/computed/automationFires.js";
import { type LastRuns, recorded } from "../gateway/computed/automationLastRun.js";
import { QUEUE_FULL, QUEUE_MAX_EVENTS } from "../gateway/computed/automationOutbox.js";
import {
	FUNCTION_FAILED,
	RAN_UNSTORED,
	READS_AS_TASK,
	SCRIPT_ERRORS,
	STEP_ERRORS,
} from "../gateway/computed/automationPass.js";
import type { Attempt } from "../gateway/computed/automationRunner.js";
import {
	type AutomationPlaceholders,
	CONDITION_UNREAD,
	NEWER_SET,
	NOT_A_LIST,
	NOT_TRUE_OR_FALSE,
	STEP_UNFIT,
	SUBJECT_UNREAD,
	THROWN,
	TOO_MANY_FUNCTIONS,
	VALUE_TOO_LARGE,
	VALUE_UNREAD,
} from "../gateway/computed/automations.js";
import { NO_TASK, WAITS_FOREVER } from "../gateway/computed/automationTasks.js";
import {
	FUNCTION_GONE,
	FUNCTION_LOOPS,
	FUNCTION_UNREAD,
	NOT_IN_LOOP,
	RETURN_IN_BRANCH,
	START_IN_LOOP,
	TOO_WIDE,
	UNPARSED_ALONE,
	VARIABLE_TAKEN,
} from "../gateway/computed/automationValidity.js";
import { placeholdersOver } from "../gateway/liveConsole/placeholders.js";
import { createConsoleRegistry } from "../gateway/liveConsole/registry.js";
import { RUN_FRAMES_MAX, WALK_ENTRIES_MAX, widthOf } from "../shared/automation-walk.js";
import { createRestoreRepairs } from "../shared/durable-store.js";
import { unknown } from "../shared/expressions.js";
import { type AutomationInput, AutomationSchema, type AutomationTrigger } from "../shared/schemasAutomation.js";
import {
	type AutomationFunctionInput,
	FUNCTION_STEPS_TOTAL_MAX,
	FunctionSchema,
	FunctionStepsSchema,
	RUN_BRANCHES_MAX,
	type StepArg,
} from "../shared/schemasFunction.js";

const REGISTRY = createConsoleRegistry([]);
const roots: string[] = [];
afterEach(() => {
	for (const root of roots.splice(0)) fs.rmSync(root, { recursive: true, force: true });
});

const PLUG = "aa:bb:cc:dd:ee:01";
const FAN = "aa:bb:cc:dd:ee:02";
const HOUR = 3_600_000;
const hourly: AutomationTrigger = { kind: "interval", everyMin: 60 };
const event: AutomationTrigger = { kind: "event", source: "github", conditions: [] };

const lit = (value: string | number) => ({ kind: "literal" as const, value });
const expr = (text: string) => ({ kind: "expression" as const, text });
/** A template: an expression. */
const filled = (body: string) => ({ kind: "expression" as const, text: `"${body}"` });
const turn = (verb: string, device: StepArg = expr("room")) =>
	({ kind: "action", action: "device_set", args: { device, verb: lit(verb) } }) as const;
const ifttt = (name: string, value1?: string) =>
	({
		kind: "action",
		action: "ifttt_trigger",
		args: { event: lit(name), ...(value1 === undefined ? {} : { value1: lit(value1) }) },
	}) as const;
const call = (tool: string, args?: string, as?: string) =>
	({
		kind: "action",
		action: "mcp_call",
		...(as === undefined ? {} : { as }),
		args: { connection: lit("ops"), tool: lit(tool), ...(args === undefined ? {} : { args: expr(args) }) },
	}) as const;
const room = [{ name: "room", type: "device" as const }];

const pointing = (
	trigger: AutomationTrigger,
	settings: { retryForMin?: number; coolDownSec?: number } = {},
): AutomationInput => ({
	enabled: true,
	trigger:
		trigger.kind === "event" && settings.coolDownSec !== undefined
			? { ...trigger, coolDownSec: settings.coolDownSec }
			: trigger,
	actions: [{ kind: "run_function", function: "warm-up", args: { room: PLUG } }],
	...(settings.retryForMin === undefined ? {} : { retryForMin: settings.retryForMin }),
});

/** `stored`: the state file it opens over. */
function world(stored?: object) {
	const dir = fs.mkdtempSync(path.join(os.tmpdir(), "function-runs-"));
	roots.push(dir);
	if (stored) fs.writeFileSync(path.join(dir, "automation-state.json"), JSON.stringify(stored));
	let clock = 1_000_000;
	let n = 0;
	const effects: string[] = [];
	const unplugged = new Set<string>();
	let answer: (effect: string) => Attempt = () => ({ word: "done" });
	/** Attempts wait here before they answer. */
	let gate: Promise<void> = Promise.resolve();
	let evaluating: AutomationPlaceholders["evaluate"] = placeholdersOver(REGISTRY).evaluate;
	const open = () =>
		composeAutomations({
			repairs: createRestoreRepairs(),
			dataDir: dir,
			newIncarnation: () => `a${++n}`,
			now: () => clock,
			input: () => ({ type: { type: "number", integral: false }, value: unknown("not heard") }),
			automations: {
				isHome: () => true,
				eventIssue: () => null,
				eventFields: () => ["reason"],
				eventChoices: (_source, field) => (field === "reason" ? ["mention", "assign"] : null),
				entropy: (size) => crypto.randomBytes(size),
				placeholders: () => ({
					...placeholdersOver(REGISTRY),
					evaluate: (source, variables) => evaluating(source, variables),
				}),
				actions: {
					ready: () => true,
					deviceName: (device) =>
						unplugged.has(device) ? null : device === PLUG ? "Lamp" : device === FAN ? "Fan" : null,
					deviceSet: async (device, verb) => {
						effects.push(`${device}:${verb}`);
						await gate;
						return answer(`${device}:${verb}`);
					},
					connectionName: (connection) => (connection === "ops" ? "Ops" : null),
					mcpCall: async (_connection, tool, args) => {
						effects.push(`mcp:${tool}:${JSON.stringify(args)}`);
						await gate;
						return answer(`mcp:${tool}`);
					},
					iftttTrigger: async ({ event, value1 }) => {
						effects.push(value1 === undefined ? `ifttt:${event}` : `ifttt:${event}:${value1}`);
						await gate;
						return answer(`ifttt:${event}`);
					},
				},
			},
			offers: () => ({ numbers: [], devices: [] }),
			previewEvent: async () => ({ preview: { matched: 0, of: 0, matches: [] }, variables: null }),
		});
	let stage = open();
	let automations = stage.automations;
	const save = (
		body: AutomationInput,
		steps: AutomationFunctionInput["steps"],
		bases: { automation: number; function: number } = { automation: 0, function: 0 },
		params: AutomationFunctionInput["params"] = room,
	) =>
		automations.save({
			id: "warm",
			body,
			base: bases.automation,
			function: {
				as: "edit",
				id: "warm-up",
				body: { name: "Warm up", params, steps },
				base: bases.function,
			},
			confirmed: true,
		});
	const saveOp = (
		body: AutomationInput,
		steps: AutomationFunctionInput["steps"],
		bases: { automation: number; function: number } = { automation: 0, function: 0 },
		params: AutomationFunctionInput["params"] = room,
	) =>
		automations.saveOp({
			automationId: "warm",
			automation: AutomationSchema.parse(body),
			automationBase: bases.automation,
			function: {
				as: "edit",
				id: "warm-up",
				body: FunctionSchema.parse({ name: "Warm up", params, steps }),
				base: bases.function,
			},
			confirmed: true,
		});
	const later = async (ms: number) => {
		clock += ms;
		automations.tick();
		await automations.settled();
	};
	/** Moves the clock and lets what can start, start; never waits for an attempt. */
	const advance = async (ms: number) => {
		clock += ms;
		automations.tick();
		for (let turn = 0; turn < 20; turn++) await new Promise((resolve) => setImmediate(resolve));
	};
	/** Every attempt from now waits until released. */
	const holdEffects = () => {
		let release = () => {};
		gate = new Promise<void>((resolve) => {
			release = resolve;
		});
		return () => {
			release();
			gate = Promise.resolve();
		};
	};
	const rows = () => automations.log().map((row) => [row.action, row.outcome, row.reason]);
	const where = () => automations.log().map((row) => [row.step, row.function]);
	/** Rewrite records, restart. */
	const restartWith = (edit: (rows: { id: string; kind: string; body: unknown }[]) => object[]) => {
		const file = path.join(dir, "automations.json");
		fs.writeFileSync(file, JSON.stringify(edit(JSON.parse(fs.readFileSync(file, "utf8")))));
		gate = Promise.resolve();
		stage = open();
		automations = stage.automations;
	};
	return {
		dir,
		effects,
		save,
		saveOp,
		later,
		advance,
		holdEffects,
		rows,
		where,
		restartWith,
		get console() {
			return stage.console;
		},
		get automations() {
			return automations;
		},
		answer: (next: (effect: string) => Attempt) => {
			answer = next;
		},
		unplug: (device: string) => unplugged.add(device),
		/** Holds every read until released. */
		holdReads: () => {
			let release = () => {};
			const gate = new Promise<void>((resolve) => {
				release = resolve;
			});
			const read = evaluating;
			evaluating = async (source, variables) => {
				await gate;
				return read(source, variables);
			};
			return release;
		},
		state: () => JSON.parse(fs.readFileSync(path.join(dir, "automation-state.json"), "utf8")),
		/** One starts; one waits. */
		queueTwo: async () => {
			answer = unreachable;
			for (const key of ["one", "two"]) {
				automations.fireEvents([{ automation: "warm", key, variables: {} }], clock);
				await automations.settled();
			}
		},
		at: () => clock,
	};
}

const unreachable = (): Attempt => ({ word: "unreachable" });

describe("a run through a function", () => {
	it("fills a declared number through a placeholder in the fire and preview", async () => {
		const w = world();
		const params = [{ name: "count", type: "number" as const }];
		const body: AutomationInput = {
			enabled: true,
			trigger: event,
			actions: [{ kind: "run_function", function: "warm-up", args: { count: 42 } }],
		};
		w.save(body, [ifttt("bell", "Count {count}")], undefined, params);

		w.automations.fireEvents([{ automation: "warm", key: "number", variables: {} }], w.at());
		await w.automations.settled();
		const preview = await w.console.preview({
			trigger: event,
			text: "Count {count}",
			params,
			args: { count: 42 },
		});

		expect([w.effects, preview.filled]).toEqual([["ifttt:bell:Count 42"], "Count 42"]);
	});

	it("runs its steps in order, each reading its values when it starts", async () => {
		const w = world();
		w.save(pointing(hourly), [turn("on"), ifttt("bell", "{room} is on")]);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:on`, "ifttt:bell:Lamp is on"]);
		expect(w.rows()).toEqual([
			["device_set", "done", undefined],
			["ifttt_trigger", "done", undefined],
		]);
	});

	it("ends a step whose values cannot be read or do not fit, and carries on", async () => {
		const w = world();
		const sideways = {
			kind: "action",
			action: "device_set",
			args: { device: lit(PLUG), verb: expr('"sideways"') },
		} as const;
		const unread = turn("on", expr("room.missing"));
		w.save(pointing(hourly), [unread, unread, sideways, turn("off")]);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:off`]);
		expect(w.rows()).toEqual([
			["device_set", "failed", VALUE_UNREAD],
			["device_set", "failed", VALUE_UNREAD],
			["device_set", "failed", STEP_UNFIT],
			["device_set", "done", undefined],
			["run_function", "failed", FUNCTION_FAILED],
		]);
		expect(w.where()).toEqual(["0.0", "0.1", "0.2", "0.3", "0"].map((step) => [step, "warm-up"]));
	});

	it("fails a flat action whose switch went at its turn, and runs the rest", async () => {
		const w = world();
		const flat: AutomationInput = {
			enabled: true,
			trigger: hourly,
			actions: [
				{ kind: "device_set", device: FAN, verb: "on" },
				{ kind: "device_set", device: PLUG, verb: "on" },
			],
		};
		w.automations.save({ id: "flat", body: flat, base: 0, confirmed: true });
		w.unplug(FAN);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:on`]);
		expect(w.rows()).toEqual([
			["device_set", "failed", STEP_ERRORS],
			["device_set", "done", undefined],
		]);
	});

	it("saves an unsound body armed, and every run fails at the broken step after the steps before it ran", async () => {
		const w = world();
		const written = w.save(pointing(event), [turn("on", lit("aa:bb:cc:dd:ee:99"))]);
		w.save(pointing(event, { retryForMin: 60 }), [turn("on", lit(PLUG)), turn("on", lit(FAN))], {
			automation: 1,
			function: 1,
		});
		await w.queueTwo();
		w.unplug(FAN);
		const read = w.automations.rows().map((row) => [row.invalid, row.errors]);
		w.answer(() => ({ word: "done" }));
		await w.later(60_000);
		await w.later(60_000);

		expect([written.stored, read]).toEqual([true, [[undefined, 1]]]);
		expect(w.effects).toEqual([`${PLUG}:on`, `${PLUG}:on`, `${PLUG}:on`]);
		expect(w.rows()).toEqual([
			["device_set", "done", undefined],
			["device_set", "failed", STEP_ERRORS],
			["run_function", "failed", FUNCTION_FAILED],
			["device_set", "done", undefined],
		]);
		expect(
			w.automations.lastRun("warm")?.steps.map(({ path, outcome, reason }) => [path, outcome, reason]),
		).toEqual([
			["0", "failed", STEP_ERRORS],
			["0.0", "done", undefined],
			["0.1", "failed", STEP_ERRORS],
		]);
	});

	it("fails a run at entry whose bound device went as its error, after the run before it read its own", async () => {
		const w = world();
		w.save(pointing(event, { retryForMin: 60 }), [turn("on")]);
		await w.queueTwo();
		w.unplug(PLUG);
		w.answer(() => ({ word: "done" }));
		await w.later(60_000);

		expect(w.effects).toEqual([`${PLUG}:on`, `${PLUG}:on`]);
		expect(w.rows()).toEqual([
			["device_set", "done", undefined],
			["run_function", "failed", STEP_ERRORS],
		]);
		expect(w.where().at(-1)).toEqual(["0", "warm-up"]);
	});

	it("tells through the outbox with its message filled, the owner's words beside it", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{ kind: "action", action: "tell_assistant", args: { when: lit("now"), message: lit("Warm {room}") } },
		]);
		await w.later(HOUR);

		expect(w.automations.outbox.events()).toMatchObject([
			{ when: "now", fields: { message: "Warm Lamp", note: "Warm {room}" } },
		]);
		expect(w.rows()).toEqual([["tell_assistant", "done", undefined]]);
	});

	it("tells twice from one function reached at two run sites", async () => {
		const w = world();
		const runStep = { kind: "run_function" as const, function: "chime" };
		w.automations.save({
			id: "warm",
			body: pointing(hourly),
			base: 0,
			function: {
				as: "edit",
				id: "warm-up",
				body: { name: "Warm up", params: room, steps: [runStep, runStep] },
				base: 0,
			},
			runFunctions: [
				{
					id: "chime",
					body: {
						name: "Chime",
						params: [],
						steps: [{ kind: "action", action: "tell_assistant", args: { when: lit("quietly") } }],
					},
					base: 0,
				},
			],
			confirmed: true,
		});
		await w.later(HOUR);

		const told = w.automations.outbox.events();
		expect(told).toHaveLength(2);
		expect(new Set(told.map((event) => event.id)).size).toBe(2);
	});

	it("logs a tell step held for a full outbox under that step, and a deleted automation's rows go with it", async () => {
		const urgent = Array.from({ length: QUEUE_MAX_EVENTS }, (_, n) => ({
			member: `old:${n}`,
			at: 500 + n,
			body: { title: "Old", fields: { value: "x" }, when: "now" },
		}));
		const w = world({ automations: {}, queue: { lastAt: 999, events: urgent }, log: [] });
		w.save(pointing(hourly), [{ kind: "action", action: "tell_assistant", args: { when: lit("now") } }]);
		await w.later(HOUR);
		const held = [w.rows(), w.where()];
		w.automations.ownerRemove("warm", 1);
		await w.automations.settled();

		expect(held).toEqual([[["tell_assistant", "failed", QUEUE_FULL]], [["0.0", "warm-up"]]]);
		expect(w.rows()).toEqual([]);
	});

	it("ends a step at its automation's window, where the default keeps trying", async () => {
		const short = world();
		const long = world();
		short.save(pointing(hourly, { retryForMin: 1 }), [turn("on")]);
		long.save(pointing(hourly), [turn("on")]);
		for (const w of [short, long]) {
			w.answer(unreachable);
			await w.later(HOUR);
			await w.later(61_000);
		}

		expect([short.effects.length, long.effects.length]).toEqual([1, 2]);
		expect(short.rows()).toEqual([
			["device_set", "failed", "it could not be reached"],
			["run_function", "failed", FUNCTION_FAILED],
		]);
		expect(long.rows()).toEqual([]);
	});

	it("ends a step of an automation's own at its window too", async () => {
		const flat = (retryForMin?: number): AutomationInput => ({
			enabled: true,
			trigger: hourly,
			actions: [{ kind: "device_set", device: PLUG, verb: "on" }],
			...(retryForMin === undefined ? {} : { retryForMin }),
		});
		const short = world();
		const long = world();
		short.automations.ownerPut("flat", flat(1), 0, true);
		long.automations.ownerPut("flat", flat(), 0, true);
		for (const w of [short, long]) {
			w.answer(unreachable);
			await w.later(HOUR);
			await w.later(61_000);
		}

		expect([short.effects.length, long.effects.length]).toEqual([1, 2]);
		expect([short, long].map((w) => w.automations.log().map((row) => row.outcome))).toEqual([["failed"], []]);
	});

	it("says an event automation is cooling after a match the lane alone tells, and logs the matches inside it once", async () => {
		const w = world();
		const cooled: AutomationInput = {
			enabled: true,
			trigger: { kind: "event", source: "github", conditions: [], coolDownSec: 60 },
			actions: [{ kind: "tell_assistant", when: "now" }],
		};
		const cooling = () => w.automations.eventsOf("github").map((held) => held.cooling);
		const match = (key: string) => w.automations.fireEvents([{ automation: "gh", key, variables: {} }], w.at());
		w.automations.ownerPut("gh", cooled, 0, true);
		const before = cooling();
		match("one");
		match("two");
		match("three");
		const during = cooling();
		await w.later(61_000);

		expect([before, during, cooling()]).toEqual([[false], [true], [false]]);
		expect(w.automations.log().map((row) => row.outcome)).toEqual(["skipped"]);
	});

	it("leaves an event automation's leading tells with no message to the lane, named or not, and tells the rest in order", async () => {
		const quiet = { kind: "action", action: "tell_assistant", args: { when: lit("now") } } as const;
		const named = world();
		const flat = world();
		named.save(pointing(event), [quiet, turn("on"), quiet]);
		flat.automations.ownerPut(
			"warm",
			{
				enabled: true,
				trigger: event,
				actions: [
					{ kind: "tell_assistant", when: "quietly" },
					{ kind: "device_set", device: PLUG, verb: "on" },
					{ kind: "tell_assistant", when: "now" },
				],
			},
			0,
			true,
		);
		const lane = [named, flat].map((w) => w.automations.eventsOf("github").map((held) => held.when));
		for (const w of [named, flat]) {
			w.automations.fireEvents([{ automation: "warm", key: "one", variables: {} }], w.at());
			await w.automations.settled();
		}

		expect(lane).toEqual([["now"], ["quietly"]]);
		expect([named, flat].map((w) => [w.effects, w.automations.queued().events.length])).toEqual([
			[[`${PLUG}:on`], 1],
			[[`${PLUG}:on`], 1],
		]);
	});

	it("tells every event of a burst for an automation that only tells, past its waiting cap, in the one pass that recorded them", async () => {
		const burst = (message: string) => {
			const w = world();
			const note: AutomationInput = {
				enabled: true,
				trigger: event,
				actions: [{ kind: "tell_assistant", when: "quietly", message }],
			};
			w.automations.ownerPut("note", note, 0, true);
			w.automations.fireEvents(
				Array.from({ length: 12 }, (_, n) => ({
					automation: "note",
					key: `k${n}`,
					variables: { event: { value: { title: `T${n}` } } },
				})),
				w.at(),
			);
			return w;
		};
		const plain = burst("Got one");
		const atOnce = plain.automations.outbox.events().length;
		const filled = burst("Got {event.title}");
		await filled.automations.settled();

		expect(atOnce).toBe(12);
		expect(filled.automations.outbox.events().map((held) => held.fields.message)).toEqual(
			Array.from({ length: 12 }, (_, n) => `Got T${n}`),
		);
		expect(filled.automations.log().map((row) => row.outcome)).toEqual(Array.from({ length: 12 }, () => "done"));
	});

	it("keeps a run whose own tell filled to nothing, telling it with no message", async () => {
		const w = world();
		w.answer(unreachable);
		w.automations.ownerPut(
			"flat",
			{
				enabled: true,
				trigger: event,
				actions: [
					{ kind: "tell_assistant", when: "quietly", message: '{""}' },
					{ kind: "device_set", device: PLUG, verb: "on" },
				],
			},
			0,
			true,
		);
		w.automations.fireEvents([{ automation: "flat", key: "one", variables: {} }], w.at());
		await w.automations.settled();
		w.restartWith((rows) => rows);
		w.answer(() => ({ word: "done" }));
		await w.later(6_000);

		expect(w.effects).toEqual([`${PLUG}:on`, `${PLUG}:on`]);
		expect(w.automations.outbox.events().map((held) => held.fields.message)).toEqual([undefined]);
	});

	it("tells a function's leading tell the lane never told, though an edit moved it to the front while its run waited", async () => {
		const quiet = { kind: "action", action: "tell_assistant", args: { when: lit("now") } } as const;
		const w = world();
		w.save(pointing(event), [turn("on"), quiet]);
		w.answer(unreachable);
		const lane = w.automations.eventsOf("github").map((held) => held.when);
		for (const key of ["one", "two"]) {
			w.automations.fireEvents([{ automation: "warm", key, variables: {} }], w.at());
			await w.automations.settled();
		}
		w.save(pointing(event), [quiet, turn("on")], { automation: 1, function: 1 });
		w.answer(() => ({ word: "done" }));
		await w.later(6_000);

		expect(lane).toEqual([null]);
		expect(w.automations.outbox.events()).toHaveLength(2);
	});

	it("starts a waiting run in the pump where the run before it ended at its turn", async () => {
		const w = world();
		w.save(pointing({ kind: "interval", everyMin: 1 }, { retryForMin: 1 }), [turn("on")]);
		w.answer(unreachable);
		await w.later(60_000);
		await w.later(60_000);

		expect(w.effects).toEqual([`${PLUG}:on`, `${PLUG}:on`]);
		expect(w.rows()).toEqual([
			["device_set", "failed", "it could not be reached"],
			["run_function", "failed", FUNCTION_FAILED],
		]);
	});

	it("counts the event trigger's cool-down from admission, so a failing run still cools down", async () => {
		const w = world();
		w.save(pointing(event, { coolDownSec: 60 }), [ifttt("bell")]);
		w.answer(() => ({ word: "refused" }));
		for (const [key, after] of [
			["one", 0],
			["two", 10_000],
		] as const) {
			w.automations.fireEvents([{ automation: "warm", key, variables: {} }], w.at() + after);
			await w.automations.settled();
		}

		expect(w.effects).toEqual(["ifttt:bell"]);
		expect(w.rows().map(([, outcome, reason]) => [outcome, reason])).toContainEqual([
			"skipped",
			"inside its cool-down",
		]);
	});

	it("admits nothing inside an event trigger's quiet period, which every match restarts", async () => {
		const w = world();
		w.save(pointing({ kind: "event", source: "github", conditions: [], coolDownSec: 60, quietSec: 30 }), [
			ifttt("bell"),
		]);
		const fire = async (key: string, after: number) => {
			w.automations.fireEvents([{ automation: "warm", key, variables: {} }], w.at() + after);
			await w.automations.settled();
		};
		await fire("one", 0);
		await fire("two", 50_000);
		await fire("three", 70_000);
		await fire("four", 90_000);
		await fire("five", 125_000);

		expect(w.effects).toEqual(["ifttt:bell", "ifttt:bell"]);
		expect(w.rows().map(([, , reason]) => reason)).toEqual([
			undefined,
			"inside its cool-down",
			"inside its quiet period",
			undefined,
		]);
	});

	it("judges one poll's matches in order at one time, the first passing, and writes nothing", () => {
		const w = world();
		w.save(pointing(event, { coolDownSec: 60 }), [ifttt("bell")]);
		const passes = w.automations.eventGate(w.at());
		const poll = [passes("warm"), passes("warm"), passes("warm")];

		expect(poll).toEqual([true, false, false]);
		expect(w.automations.eventsOf("github").map((held) => held.cooling)).toEqual([false]);
	});

	it("starts a revived automation's cool-down afresh", async () => {
		const w = world();
		w.save(pointing(event, { coolDownSec: 60 }), [ifttt("bell")]);
		const ring = async (key: string, after: number) => {
			w.automations.fireEvents([{ automation: "warm", key, variables: {} }], w.at() + after);
			await w.automations.settled();
		};
		await ring("one", 0);
		w.automations.write({ kind: "carry", rows: [], functions: [] });
		w.automations.write({
			kind: "carry",
			rows: [{ id: "warm", automation: AutomationSchema.parse(pointing(event, { coolDownSec: 60 })) }],
			functions: [
				{
					id: "warm-up",
					function: FunctionSchema.parse({ name: "Warm up", params: room, steps: [ifttt("bell")] }),
				},
			],
		});
		await ring("two", 10_000);

		expect(w.effects).toEqual(["ifttt:bell", "ifttt:bell"]);
	});

	it("admits nothing inside the event trigger's cool-down, logging it once until a run comes between", async () => {
		const w = world();
		w.save(pointing(event, { coolDownSec: 60 }), [ifttt("bell")]);
		const fire = async (key: string, after: number) => {
			w.automations.fireEvents([{ automation: "warm", key, variables: {} }], w.at() + after);
			await w.automations.settled();
		};
		await fire("one", 0);
		await fire("two", 10_000);
		await fire("three", 20_000);
		await fire("four", 70_000);

		expect(w.effects).toEqual(["ifttt:bell", "ifttt:bell"]);
		expect(w.rows()).toEqual([
			["ifttt_trigger", "done", undefined],
			[undefined, "skipped", "inside its cool-down"],
			["ifttt_trigger", "done", undefined],
		]);
	});
});

describe("a newer setting of a switch", () => {
	const plugOff: AutomationInput = {
		enabled: true,
		trigger: { kind: "interval", everyMin: 1 },
		actions: [{ kind: "device_set", device: PLUG, verb: "off" }],
	};
	/** The fan keeps failing while a newer Off of the plug lands. */
	const raced = async (w: ReturnType<typeof world>) => {
		w.answer((effect) => (effect.startsWith(FAN) ? { word: "unreachable" } : { word: "done" }));
		await w.later(HOUR);
		w.automations.ownerPut("off", plugOff, 0, true);
		await w.later(60_000);
		w.answer(() => ({ word: "done" }));
		await w.later(10_000);
	};

	it("ends a function's later step on that switch, as it ends a flat one's", async () => {
		const inFunction = world();
		inFunction.save(
			{
				enabled: true,
				trigger: hourly,
				actions: [{ kind: "run_function", function: "warm-up", args: { room: FAN } }],
				retryForMin: 60,
			},
			[turn("on"), turn("on", lit(PLUG))],
		);
		const flat = world();
		flat.automations.ownerPut(
			"warm",
			{
				enabled: true,
				trigger: hourly,
				actions: [
					{ kind: "device_set", device: FAN, verb: "on" },
					{ kind: "device_set", device: PLUG, verb: "on" },
				],
			},
			0,
			true,
		);
		for (const w of [inFunction, flat]) await raced(w);

		for (const w of [inFunction, flat]) {
			expect(w.effects.filter((effect) => effect.startsWith(PLUG))).toEqual([`${PLUG}:off`]);
			expect(w.rows()).toContainEqual(["device_set", "failed", NEWER_SET]);
		}
	});
});

describe("a run and an edit of its function", () => {
	it("finishes a started run on the function it entered, and a later run reads the edit", async () => {
		const w = world();
		w.save(pointing(hourly), [turn("on"), ifttt("bell")]);
		w.answer(unreachable);
		await w.later(HOUR);
		const edited = w.save(pointing(hourly), [ifttt("gong")], { automation: 1, function: 1 });
		w.answer(() => ({ word: "done" }));
		await w.later(10_000);
		await w.later(HOUR);

		expect(edited.stored).toBe(true);
		expect(w.effects).toEqual([`${PLUG}:on`, `${PLUG}:on`, "ifttt:bell", "ifttt:gong"]);
	});

	for (const [lost, reason, edit] of [
		[
			"unreadable",
			FUNCTION_UNREAD,
			(row: { kind: string; body: unknown }) =>
				row.kind === "function"
					? [{ ...row, body: { ...(row.body as object), steps: [{ kind: "loop" }] } }]
					: [row],
		],
		["gone", FUNCTION_GONE, (row: { kind: string }) => (row.kind === "function" ? [] : [row])],
	] as const) {
		it(`ends a waiting run failed when its function is ${lost} at entry, after the started run finishes on what it pinned`, async () => {
			const w = world();
			w.save(pointing({ kind: "interval", everyMin: 15 }, { retryForMin: 60 }), [turn("on")]);
			w.answer(unreachable);
			await w.later(HOUR / 4);
			await w.later(HOUR / 4);
			const before = w.effects.length;
			w.restartWith((rows) => rows.flatMap((row) => edit(row)));
			w.answer(() => ({ word: "done" }));
			await w.later(10_000);

			expect(w.effects.slice(before)).toEqual([`${PLUG}:on`]);
			expect(w.rows().slice(-2)).toEqual([
				["device_set", "done", undefined],
				["run_function", "failed", reason],
			]);
		});
	}
});

describe("the stored log", () => {
	it("stores each row with its kind, and what stands within the log", async () => {
		const w = world();
		w.answer(() => ({ word: "refused" }));
		w.save(pointing(hourly), [turn("on")]);
		await w.later(HOUR);
		const { log } = w.state();

		expect(log.rows.length).toBeGreaterThan(0);
		expect(log.rows.every((row: { kind?: string }) => row.kind !== undefined)).toBe(true);
		expect(log.standing.warm).toBeDefined();
	});
});

describe("a run by hand", () => {
	const message = (text: string) =>
		({ kind: "action", action: "ifttt_trigger", args: { event: lit("by-hand"), value1: lit(text) } }) as const;

	it("runs once per call id with the names its trigger gives now, and is the last run", async () => {
		const w = world();
		w.save(pointing(hourly), [message("at {time}")]);

		const first = w.console.run("warm", "call-1");
		await w.automations.settled();
		// A lost answer, asked again.
		const again = w.console.run("warm", "call-1");
		await w.automations.settled();
		w.console.run("warm", "call-2");
		await w.automations.settled();

		expect([first, again]).toEqual([{ ran: true }, { ran: true }]);
		expect(w.effects).toHaveLength(2);
		expect(w.effects[0]).toMatch(/^ifttt:by-hand:at \d/);
		expect(w.automations.listing().automations.find((row) => row.id === "warm")?.lastRun).toMatchObject({
			running: false,
			steps: [
				{ path: "0", outcome: "done" },
				{ path: "0.0", outcome: "done" },
			],
		});
	});

	it("is refused off, away from the home for an event, and for an automation that is gone", () => {
		const w = world();
		w.save({ ...pointing(hourly), enabled: false }, [turn("on")]);
		const off = w.console.run("warm", "a");
		w.save(pointing(event), [turn("on")], { automation: 1, function: 1 });

		expect([off, w.console.run("gone", "b")]).toEqual([
			{ ran: false, refusal: "off" },
			{ ran: false, refusal: "gone" },
		]);
		expect(w.console.run("warm", "c")).toEqual({ ran: true });
	});

	it("ignores an event's cool-down and leaves a waiting fire in place", async () => {
		const w = world();
		w.save(pointing(event, { coolDownSec: 3_600 }), [turn("on")]);
		w.automations.fireEvents([{ automation: "warm", key: "first", variables: {} }], 1_000_000);
		await w.automations.settled();

		expect(w.console.run("warm", "now")).toEqual({ ran: true });
		await w.automations.settled();
		expect(w.effects).toEqual([`${PLUG}:on`, `${PLUG}:on`]);
	});
});

describe("the last run", () => {
	const last = (w: ReturnType<typeof world>) =>
		w.automations.listing().automations.find((row) => row.id === "warm")?.lastRun;
	const tree: AutomationFunctionInput["steps"] = [
		{ kind: "if", condition: "true", steps: [turn("on")], else: [ifttt("never")] },
		{ kind: "wait", minutes: lit(5) },
		ifttt("after"),
	];

	it("is served on the row with every step it reached, the side taken and the step in flight, until it ends", async () => {
		const w = world();
		w.save(pointing(hourly), tree);
		await w.later(HOUR);
		const waiting = last(w);
		await w.later(5 * 60_000 + 1_000);

		expect(waiting).toMatchObject({
			running: true,
			active: "0.1",
			steps: [
				{ path: "0", kind: "run_function" },
				{ path: "0.0", kind: "if", outcome: "done", side: "then", function: "warm-up" },
				{ path: "0.0.0.0", kind: "device_set", outcome: "done", function: "warm-up" },
				{ path: "0.1", kind: "wait", function: "warm-up" },
			],
		});
		expect(last(w)).toMatchObject({ running: false, revision: 1 });
		expect(last(w)?.active).toBeUndefined();
		expect(last(w)?.steps.map((step) => [step.path, step.outcome])).toEqual([
			["0", "done"],
			["0.0", "done"],
			["0.0.0.0", "done"],
			["0.1", "done"],
			["0.2", "done"],
		]);
	});

	it("times each step from the run's start, and says an open step is retrying", async () => {
		const w = world();
		w.save(pointing(hourly), tree);
		await w.later(HOUR);
		await w.later(5 * 60_000 + 1_000);
		const timed = last(w)?.steps.map((step) => [step.path, step.startMs, step.endMs]);
		const retry = world();
		retry.answer(unreachable);
		retry.save(pointing(hourly), [turn("on")]);
		await retry.later(HOUR);

		expect(timed).toEqual([
			["0", 0, 301_000],
			["0.0", 0, 0],
			["0.0.0.0", 0, 0],
			["0.1", 0, 301_000],
			["0.2", 301_000, 301_000],
		]);
		expect(last(retry)?.steps.find((step) => step.path === "0.0")).toMatchObject({
			startMs: 0,
			retrying: true,
			retriedMs: 0,
		});
	});

	it("leaves a run recorded untimed without times", () => {
		const ended = { attempts: 1, word: "done", verdict: "done" } as const;
		const fire = { member: "m", automation: "warm", incarnation: "i", at: 1_000, revision: 1 } as Fire;
		const ports = {
			kindAt: () => "device_set",
			functionAt: () => undefined,
			stampOf: () => ({ body: "", functions: [] }),
			orderOf: () => 0,
		};
		const untimed: LastRuns = {
			warm: {
				member: "m",
				incarnation: "i",
				order: 0,
				stamp: ports.stampOf(),
				run: {
					at: 1_000,
					revision: 1,
					steps: [{ path: "0", kind: "device_set", outcome: "done" }],
					running: true,
				},
			},
		};
		const later = { ...fire, steps: { "0": ended, "1": ended }, active: [] };
		const times = (held: LastRuns) =>
			recorded(held, later, false, ports, 5_000).warm?.run.steps.map((step) => [step.startMs, step.endMs]);

		expect(times(untimed)).toEqual([
			[undefined, undefined],
			[undefined, undefined],
		]);
		expect(times({})).toEqual([
			[4_000, 4_000],
			[4_000, 4_000],
		]);
		// The clock went back after the step began.
		const begun = {
			warm: {
				...untimed.warm!,
				run: { ...untimed.warm!.run, steps: [{ path: "0", kind: "device_set", startMs: 6_000 }] },
			},
		};
		expect(recorded(begun, later, false, ports, 5_000).warm?.run.steps[0]).toMatchObject({
			startMs: 6_000,
			endMs: 6_000,
		});
	});

	it("says why a step failed, keeps through a toggle, and is gone once what it runs is edited", async () => {
		const w = world();
		w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
		w.save(pointing(hourly), [turn("on"), ifttt("after")]);
		await w.later(HOUR);
		const failed = last(w)?.steps.find((step) => step.path === "0.0");
		w.automations.ownerPut("warm", { ...pointing(hourly), enabled: false }, 1, true);
		const toggled = last(w);
		w.automations.ownerPut("warm", pointing(hourly), 2, true);
		w.save(pointing(hourly), [turn("on")], { automation: 3, function: 1 });
		const edited = last(w);

		expect(failed).toMatchObject({ outcome: "failed", reason: "it was refused" });
		expect(toggled?.steps).toHaveLength(3);
		expect(edited).toBeUndefined();
	});

	it("is hidden when a function it entered twice ran at two versions", async () => {
		const w = world();
		const runStep = { kind: "run_function" as const, function: "inner" };
		const inner = (event: string) => ({ name: "Inner", params: [], steps: [ifttt(event)] });
		const save = (bases: { automation: number; function: number; inner: number }, body: AutomationFunctionInput) =>
			w.automations.save({
				id: "warm",
				body: pointing(hourly),
				base: bases.automation,
				function: {
					as: "edit",
					id: "warm-up",
					body: {
						name: "Warm up",
						params: room,
						steps: [runStep, { kind: "wait", minutes: lit(5) }, runStep],
					},
					base: bases.function,
				},
				runFunctions: [{ id: "inner", body, base: bases.inner }],
				confirmed: true,
			});
		save({ automation: 0, function: 0, inner: 0 }, inner("first"));
		await w.later(HOUR);
		const edited = save({ automation: 1, function: 1, inner: 1 }, inner("second"));
		await w.later(5 * 60_000 + 1_000);

		expect(edited.stored).toBe(true);
		expect(w.effects).toEqual(["ifttt:first", "ifttt:second"]);
		expect(last(w)).toBeUndefined();
	});

	it("is replaced by the next run, and a run that keeps going on a version an edit replaced writes none", async () => {
		const w = world();
		w.save(pointing(hourly), [{ kind: "wait", minutes: lit(5) }, ifttt("old")]);
		await w.later(HOUR);
		w.save(pointing(hourly), [ifttt("new")], { automation: 1, function: 1 });
		await w.later(5 * 60_000 + 1_000);
		const afterEdit = last(w);
		await w.later(HOUR - 5 * 60_000);

		expect(w.effects).toEqual(["ifttt:old", "ifttt:new"]);
		expect(afterEdit).toBeUndefined();
		expect(last(w)?.steps.map((step) => step.path)).toEqual(["0", "0.0"]);
	});
});

describe("a tree of steps", () => {
	it("takes the side its condition holds, skips the other, and carries on after either", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{ kind: "if", condition: "1 < 2", steps: [turn("on")], else: [turn("off")] },
			{ kind: "if", condition: "1 > 2", steps: [ifttt("no")], else: [ifttt("yes")] },
			{ kind: "if", condition: "false", steps: [ifttt("never")] },
			{ kind: "comment", text: "then tell" },
			ifttt("after"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:on`, "ifttt:yes", "ifttt:after"]);
		expect(w.where()).toEqual([
			["0.0.0.0", "warm-up"],
			["0.1.1.0", "warm-up"],
			["0.4", "warm-up"],
		]);
	});

	it("catches a failure with what failed, skips the rest of the try, and fails nothing", async () => {
		const w = world();
		w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
		w.save(pointing(hourly), [
			{ kind: "try", steps: [turn("on"), ifttt("skipped")], catch: [ifttt("caught", "{e.code}: {e}")] },
			ifttt("after"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:on`, "ifttt:caught:refused: it was refused", "ifttt:after"]);
		expect(w.rows()).toEqual([
			["device_set", "failed", "it was refused"],
			["ifttt_trigger", "done", undefined],
			["ifttt_trigger", "done", undefined],
		]);
	});

	it("throws to its try with its text, and outside one ends the function failed", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{
				kind: "try",
				steps: [{ kind: "throw", text: "too warm by {room}" }, ifttt("skipped")],
				catch: [ifttt("caught", "{e}")],
			},
			{ kind: "throw" },
			ifttt("never"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:caught:too warm by Lamp"]);
		expect(w.rows()).toEqual([
			["throw", "failed", THROWN],
			["ifttt_trigger", "done", undefined],
			["throw", "failed", THROWN],
			["run_function", "failed", FUNCTION_FAILED],
		]);
	});

	it("exits quietly, the steps after it unreached", async () => {
		const w = world();
		w.save(pointing(hourly), [
			turn("on"),
			{ kind: "if", condition: "true", steps: [{ kind: "return" }] },
			turn("off"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:on`]);
		expect(w.rows()).toEqual([["device_set", "done", undefined]]);
	});

	it("keeps a value under a name for the steps and conditions after it", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{ kind: "variable", name: "level", value: lit(5) },
			{ kind: "variable", name: "twice", value: expr("level * 2") },
			{ kind: "if", condition: "twice > 9", steps: [ifttt("high", "{twice}")] },
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:high:10"]);
	});

	it("fills a kept string's placeholders at its turn, keeps a literal as written, and saves a placeholder it cannot read as its error", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{ kind: "variable", name: "level", value: lit(5) },
			{ kind: "variable", name: "label", value: filled("Level {level}, braces \\{kept\\}") },
			{ kind: "variable", name: "raw", value: lit("as {written} \\\\ here") },
			ifttt("said", "{label} / {raw}"),
		]);
		await w.later(HOUR);
		const unread = world().saveOp(pointing(hourly), [
			{ kind: "variable", name: "label", value: filled("Is {nowhere}") },
			turn("on"),
		]);
		const written = world().saveOp(pointing(hourly), [
			{ kind: "variable", name: "label", value: lit("Is {nowhere}") },
			turn("on"),
		]);

		expect(w.effects).toEqual(["ifttt:said:Level 5, braces {kept} / as {written} \\\\ here"]);
		expect(unread).toMatchObject({
			stored: true,
			issues: [{ level: "error", step: "0", param: "value", start: 5, end: 12 }],
		});
		expect(written).toMatchObject({ stored: true });
		expect(written).not.toHaveProperty("issues");
	});

	it("fails an if whose condition cannot be read or is no true or false, taking neither side", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{ kind: "if", condition: "room.missing", steps: [turn("on")], else: [turn("on")] },
			{ kind: "if", condition: "1 + 1", steps: [turn("on")] },
			turn("off"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:off`]);
		expect(w.rows()).toEqual([
			["if", "failed", CONDITION_UNREAD],
			["if", "failed", NOT_TRUE_OR_FALSE],
			["device_set", "done", undefined],
			["run_function", "failed", FUNCTION_FAILED],
		]);
	});

	it("waits its minutes before the next step, and a restart does not start the wait again", async () => {
		const w = world();
		w.save(pointing(hourly), [turn("on"), { kind: "wait", minutes: lit(5) }, turn("off")]);
		await w.later(HOUR);
		await w.later(4 * 60_000);
		const during = [...w.effects];
		w.restartWith((rows) => rows);
		await w.later(61_000);

		expect([during, w.effects]).toEqual([[`${PLUG}:on`], [`${PLUG}:on`, `${PLUG}:off`]]);
	});

	it("keeps a run in a wait through 64 newer fires of its automation", async () => {
		const w = world();
		w.save(pointing(event), [turn("on"), { kind: "wait", minutes: lit(30) }, turn("off")]);
		for (let n = 0; n < 65; n++) {
			w.automations.fireEvents([{ automation: "warm", key: `k${n}`, variables: {} }], w.at());
			await w.automations.settled();
		}
		const during = [...w.effects];
		await w.later(30 * 60_000);

		expect(during).toEqual([`${PLUG}:on`]);
		expect(w.effects.slice(0, 2)).toEqual([`${PLUG}:on`, `${PLUG}:off`]);
	});

	it("runs a step after a wait though another automation set its switch during the wait", async () => {
		const w = world();
		const other = (enabled: boolean): AutomationInput => ({
			enabled,
			trigger: { kind: "interval", everyMin: 1 },
			actions: [{ kind: "device_set", device: PLUG, verb: "on" }],
		});
		w.save(pointing(event), [turn("on"), { kind: "wait", minutes: lit(5) }, turn("off")]);
		w.automations.fireEvents([{ automation: "warm", key: "once", variables: {} }], w.at());
		await w.automations.settled();
		w.automations.ownerPut("other", other(true), 0, true);
		await w.later(60_000);
		w.automations.ownerPut("other", other(false), 1, true);
		await w.later(4 * 60_000 + 1_000);

		expect(w.effects).toEqual([`${PLUG}:on`, `${PLUG}:on`, `${PLUG}:off`]);
	});

	it("drops a read that lands after its run was replaced under the same event", async () => {
		const w = world();
		const titled = (title: string) => [
			{ automation: "warm", key: "same", variables: { event: { value: { title } } } },
		];
		w.save(pointing(event), [
			{ kind: "if", condition: 'event.title == "old"', steps: [turn("on")], else: [turn("off")] },
		]);
		const release = w.holdReads();
		w.automations.fireEvents(titled("old"), w.at());
		await Promise.resolve();
		w.automations.ownerPut("warm", { ...pointing(event), enabled: false }, 1, true);
		w.automations.ownerPut("warm", pointing(event), 2, true);
		w.automations.ownerPut(
			"other",
			{ enabled: true, trigger: event, actions: [{ kind: "tell_assistant", when: "quietly", message: "x" }] },
			0,
			true,
		);
		w.automations.fireEvents(
			Array.from({ length: 257 }, (_, n) => ({ automation: "other", key: `other${n}`, variables: {} })),
			w.at(),
		);
		w.automations.fireEvents(titled("new"), w.at());
		release();
		await w.automations.settled();

		expect(w.effects).toEqual([`${PLUG}:off`]);
	});

	it("keeps what a catch caught and a let kept across a restart", async () => {
		const w = world();
		w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
		w.save(pointing(hourly), [
			{ kind: "variable", name: "level", value: lit(7) },
			{
				kind: "try",
				steps: [turn("on")],
				catch: [{ kind: "wait", minutes: lit(5) }, ifttt("caught", "{e.code} at {level}")],
			},
		]);
		await w.later(HOUR);
		w.restartWith((rows) => rows);
		await w.later(5 * 60_000 + 1_000);

		expect(w.effects).toEqual([`${PLUG}:on`, "ifttt:caught:refused at 7"]);
	});

	it("keeps a call's answer under its name for the steps after it", async () => {
		const w = world();
		w.answer((effect) => (effect === "mcp:queue" ? { word: "done", value: { backlog: 7 } } : { word: "done" }));
		w.save(pointing(hourly), [
			{ kind: "variable", name: "wanted", value: lit("orders") },
			call("queue", "{name: wanted, limit: 2}", "found"),
			ifttt("after", "{found.backlog} waiting"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(['mcp:queue:{"name":"orders","limit":2}', "ifttt:after:7 waiting"]);
	});

	it("fails a call whose answer is too large to keep, saying it ran, and never calls again", async () => {
		const w = world();
		const big = { rows: Array(40).fill("x".repeat(1_000)) };
		w.answer((effect) => (effect === "mcp:queue" ? { word: "done", value: big } : { word: "done" }));
		w.save(pointing(hourly), [call("queue", undefined, "found"), ifttt("after")]);
		await w.later(HOUR);
		await w.later(60_000);

		expect(w.effects).toEqual(["mcp:queue:{}", "ifttt:after"]);
		expect(w.rows()[0]).toEqual(["mcp_call", "failed", `${RAN_UNSTORED}: ${VALUE_TOO_LARGE}`]);
	});

	it("never keeps a tool's answer that would read as a task", async () => {
		const w = world();
		w.answer((effect) =>
			effect === "mcp:queue" ? { word: "done", value: { rows: [{ $task: "0" }] } } : { word: "done" },
		);
		w.save(pointing(hourly), [call("queue", undefined, "found"), ifttt("after")]);
		await w.later(HOUR);

		expect(w.rows()[0]).toEqual(["mcp_call", "failed", `${RAN_UNSTORED}: ${READS_AS_TASK}`]);
	});

	it("asks again for a second call the same as one already confirmed", () => {
		const w = world();
		const save = (steps: AutomationFunctionInput["steps"], base: number, confirmed: boolean) =>
			w.automations.save({
				id: "warm",
				body: pointing(hourly),
				base,
				function: { as: "edit", id: "warm-up", body: { name: "Warm up", params: room, steps }, base },
				confirmed,
			});
		save([call("retry")], 0, true);

		expect(save([call("retry"), call("retry")], 1, false)).toMatchObject({
			stored: false,
			refusal: { code: "confirm" },
		});
	});

	it("never sends a call again once it may have run, and lets a try catch its failure", async () => {
		const w = world();
		w.answer((effect) =>
			effect === "mcp:retry" ? { word: "no_answer", why: "its server ran out of time" } : { word: "done" },
		);
		w.save(pointing(hourly), [
			{ kind: "try", steps: [call("retry", '{job: "orders-sync"}')], catch: [ifttt("caught", "{e}")] },
		]);
		await w.later(HOUR);
		await w.later(5 * 60_000);

		expect(w.effects).toEqual(['mcp:retry:{"job":"orders-sync"}', "ifttt:caught:its server ran out of time"]);
	});

	it("ends a call that was out when the Gateway restarted, and does not call again", async () => {
		const w = world();
		w.save(pointing(hourly), [call("retry"), ifttt("after")]);
		w.holdEffects();
		await w.advance(HOUR);
		w.restartWith((rows) => rows);
		await w.later(1_000);

		expect(w.effects).toEqual(["mcp:retry:{}", "ifttt:after"]);
		expect(w.rows()[0]?.slice(0, 2)).toEqual(["mcp_call", "unsure"]);
	});

	it("refuses a call whose arguments are no record, or whose connection is gone, before anything is sent", async () => {
		const w = world();
		const gone = { ...call("queue"), args: { connection: lit("none"), tool: lit("queue") } };
		w.save(pointing(hourly), [call("queue", '"orders"'), gone, ifttt("after")]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:after"]);
	});

	it("asks before a save that adds a call, naming its tool and connection", () => {
		const w = world();
		const saved = w.automations.save({
			id: "warm",
			body: pointing(hourly),
			base: 0,
			function: {
				as: "edit",
				id: "warm-up",
				body: { name: "Warm up", params: room, steps: [call("retry")] },
				base: 0,
			},
		});

		expect(saved).toMatchObject({
			stored: false,
			refusal: { code: "confirm", labels: ["Call MCP tool: retry on Ops"] },
		});
	});

	it("runs an automation's own call with its arguments read at the fire", async () => {
		const w = world();
		w.automations.save({
			id: "flat",
			body: {
				enabled: true,
				trigger: hourly,
				actions: [{ kind: "mcp_call", connection: "ops", tool: "retry", args: "{at: time > 0}" }],
			},
			base: 0,
			confirmed: true,
		});
		await w.later(HOUR);

		expect(w.effects).toEqual(['mcp:retry:{"at":true}']);
	});

	it("serves what a variable, a wait and a switch read on the last run, each with its type", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{ kind: "variable", name: "count", value: expr("3 + 4") },
			{ kind: "wait", minutes: lit(0) },
			{ kind: "switch", subject: "count > 5", cases: [{ values: ["true"], steps: [] }] },
		]);
		await w.later(HOUR);
		await w.later(1_000);

		expect(
			w.automations.lastRun("warm")?.steps.flatMap((step) => (step.value ? [[step.kind, step.value]] : [])),
		).toEqual([
			["variable", { shown: "7", type: "Number" }],
			["wait", { shown: "0", type: "Number" }],
			["switch", { shown: "yes", type: "Text" }],
		]);
	});

	it("fails a let whose value is past its bytes, counted as stored", async () => {
		const w = world();
		const wide = String.fromCharCode(0x754c).repeat(1_000);
		const twelve = `[${Array(12).fill("wide").join(", ")}]`;
		w.save(pointing(hourly), [
			{ kind: "variable", name: "wide", value: lit(wide) },
			{ kind: "variable", name: "wider", value: expr(twelve) },
			ifttt("after"),
		]);
		await w.later(HOUR);

		expect(w.rows()).toEqual([
			["variable", "failed", VALUE_TOO_LARGE],
			["ifttt_trigger", "done", undefined],
			["run_function", "failed", FUNCTION_FAILED],
		]);
	});

	it("takes the first case holding its subject's shown text ignoring case, else its default, and serves the case taken", async () => {
		const w = world();
		const routes = (subject: string, values: string[]): AutomationFunctionInput["steps"][number] => ({
			kind: "switch",
			subject,
			cases: [
				{ values: ["fan"], steps: [ifttt("fan")] },
				{ values, steps: [ifttt("matched")] },
			],
			default: [ifttt("other")],
		});
		w.save(pointing(hourly), [
			routes("room", ["desk", " LAMP "]),
			routes("1 + 1", ["3"]),
			{ kind: "switch", subject: "true", cases: [{ values: ["false"], steps: [ifttt("never")] }] },
			ifttt("after"),
		]);
		await w.later(HOUR);
		const taken = w.automations
			.listing()
			.automations.find((row) => row.id === "warm")
			?.lastRun?.steps.flatMap((step) => (step.kind === "switch" ? [[step.path, step.case]] : []));

		expect(w.effects).toEqual(["ifttt:matched", "ifttt:other", "ifttt:after"]);
		expect(w.where()).toEqual([
			["0.0.1.0", "warm-up"],
			["0.1.2.0", "warm-up"],
			["0.3", "warm-up"],
		]);
		expect(taken).toEqual([
			["0.0", 1],
			["0.1", 2],
			["0.2", 1],
		]);
	});

	it("fails a switch whose subject cannot be read where it stands, taking no case, a try catching it", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{
				kind: "try",
				steps: [
					{
						kind: "switch",
						subject: "room.missing",
						cases: [{ values: ["x"], steps: [ifttt("never")] }],
						default: [ifttt("never")],
					},
				],
				catch: [ifttt("caught", "{e.code}")],
			},
			ifttt("after"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:caught:unread", "ifttt:after"]);
		expect(w.rows()).toEqual([
			["switch", "failed", SUBJECT_UNREAD],
			["ifttt_trigger", "done", undefined],
			["ifttt_trigger", "done", undefined],
		]);
	});

	it("saves a case value given twice as an error on that value, and a run fails at the switch", async () => {
		const w = world();
		const saved = w.saveOp(pointing(hourly), [
			{
				kind: "switch",
				subject: "room",
				cases: [
					{ values: ["lamp"], steps: [ifttt("lamp")] },
					{ values: ["Lamp", "LAMP "], steps: [] },
				],
			},
			ifttt("after"),
		]);
		await w.later(HOUR);

		expect(saved).toMatchObject({
			stored: true,
			issues: [
				{ level: "error", record: "function", step: "0", case: 1, value: "Lamp" },
				{ level: "error", record: "function", step: "0", case: 1, value: "LAMP " },
			],
		});
		expect(w.rows()).toEqual([
			["switch", "failed", STEP_ERRORS],
			["ifttt_trigger", "done", undefined],
			["run_function", "failed", FUNCTION_FAILED],
		]);
	});

	it("warns of a case value its choice field no longer holds, which never matches, and the case still runs on what it does hold", async () => {
		const w = world();
		const saved = w.saveOp(pointing(event), [
			{
				kind: "switch",
				subject: "event.reason",
				cases: [{ values: ["gone", "mention"], steps: [ifttt("asked")] }],
				default: [ifttt("other")],
			},
		]);
		for (const reason of ["Mention", "gone"]) {
			w.automations.fireEvents(
				[{ automation: "warm", key: reason, variables: { event: { value: { reason }, shown: "A pull" } } }],
				w.at(),
			);
			await w.automations.settled();
		}

		expect(saved).toMatchObject({
			stored: true,
			issues: [{ level: "warning", step: "0", case: 0, value: "gone" }],
		});
		expect(w.effects).toEqual(["ifttt:asked", "ifttt:other"]);
	});

	it("saves a name already taken, a wait out of range, a blank condition or value, and a condition it cannot read, assigns or holds twice, at any depth, each as its error", () => {
		const bodies: AutomationFunctionInput["steps"][] = [
			[{ kind: "variable", name: "room", value: lit(1) }],
			[{ kind: "if", condition: "room = 1" }],
			[{ kind: "if", condition: "true; false" }],
			[{ kind: "variable", name: "count", value: expr("count = 2") }],
			[{ kind: "wait", minutes: lit(-1) }],
			[{ kind: "wait", minutes: lit(2_000) }],
			[{ kind: "if", condition: "nobody > 1" }],
			[{ kind: "try", steps: [{ kind: "if", condition: "(", steps: [turn("on")] }], catch: [] }],
			[{ kind: "if", condition: "true", else: [{ kind: "throw", text: "{nobody}" }] }],
			[{ kind: "if", condition: "true} ignored {false", steps: [turn("on")] }],
			[turn("on", expr("room} {room"))],
			[{ kind: "if", condition: "", steps: [turn("on")] }],
			[{ kind: "variable", name: "count", value: expr("") }],
			[{ kind: "switch", subject: "", cases: [] }],
			[{ kind: "switch", subject: "room", cases: [{ values: [], steps: [turn("on")] }] }],
		];

		expect(
			bodies.map((steps) => {
				const saved = world().saveOp(pointing(hourly), steps);
				return [saved.stored, saved.issues?.map((issue) => issue.level)];
			}),
		).toEqual(bodies.map(() => [true, ["error"]]));
	});

	it("names the step an issue sits in by its numbers, at any depth", () => {
		const bodies: AutomationFunctionInput["steps"][] = [
			[{ kind: "if", condition: "true", steps: [{ kind: "throw", text: "{nobody}" }] }],
			[{ kind: "try", steps: [turn("on")], catch: [turn("on"), { kind: "wait", minutes: lit(-1) }] }],
			[turn("on"), { kind: "if", condition: "true", else: [{ kind: "variable", name: "room", value: lit(1) }] }],
			[turn("on"), ifttt("bell", "{nobody}")],
		];
		const issued = bodies.map((steps) => {
			const [issue] = world().saveOp(pointing(hourly), steps).issues ?? [];
			return [issue?.record, issue?.step, issue?.param];
		});

		expect(issued).toEqual([
			["function", "0.0.0", "text"],
			["function", "0.1.1", "minutes"],
			["function", "1.1.0", "name"],
			["function", "1", "value1"],
		]);
	});

	it("fails a broken step at its turn after the steps before it ran, and a try catches it", async () => {
		const w = world();
		const broken = { kind: "wait", minutes: lit(-1) } as const;
		w.save(pointing(hourly), [
			turn("on"),
			{ kind: "try", steps: [broken, turn("off")], catch: [ifttt("caught", "{e.code}")] },
			broken,
			ifttt("after"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:on`, "ifttt:caught:unread", "ifttt:after"]);
		expect(w.rows()).toEqual([
			["device_set", "done", undefined],
			["wait", "failed", STEP_ERRORS],
			["ifttt_trigger", "done", undefined],
			["wait", "failed", STEP_ERRORS],
			["ifttt_trigger", "done", undefined],
			["run_function", "failed", FUNCTION_FAILED],
		]);
	});

	it("refuses a body holding too many steps at any depth", () => {
		const wide = (total: number): AutomationFunctionInput["steps"] => [
			{
				kind: "if",
				condition: "true",
				steps: Array.from({ length: total - 2 }, () => ({ kind: "return" as const })),
			},
			{ kind: "return" },
		];
		const parses = (steps: AutomationFunctionInput["steps"]) =>
			FunctionSchema.safeParse({ name: "Wide", params: [], steps }).success;

		expect([wide(FUNCTION_STEPS_TOTAL_MAX), wide(FUNCTION_STEPS_TOTAL_MAX + 1)].map(parses)).toEqual([true, false]);
	});
});

describe("a function running another", () => {
	const runFunction = (fn: string, values?: Record<string, StepArg>) => ({
		kind: "run_function" as const,
		function: fn,
		...(values ? { args: values } : {}),
	});
	const passing = runFunction("inner", { room: expr("room") });
	/** A switched-off automation of its own points at it, so the save op can write it. */
	const held = (
		w: ReturnType<typeof world>,
		id: string,
		steps: AutomationFunctionInput["steps"],
		bases = { automation: 0, function: 0 },
	) =>
		w.automations.save({
			id: `h-${id}`,
			body: {
				enabled: false,
				trigger: hourly,
				actions: [{ kind: "run_function", function: id, args: { room: PLUG } }],
			},
			base: bases.automation,
			function: { as: "edit", id, body: { name: id, params: room, steps }, base: bases.function },
			confirmed: true,
		});
	const inner = (
		w: ReturnType<typeof world>,
		steps: AutomationFunctionInput["steps"],
		bases = { automation: 0, function: 0 },
	) => held(w, "inner", steps, bases);
	const toLeaf = runFunction("leaf", { room: expr("room") });
	const calls = (count: number) => Array.from({ length: count }, () => passing);

	it("runs a target's steps under its run with the values the run gives, then carries on", async () => {
		const w = world();
		inner(w, [ifttt("inner", "{room}")]);
		w.save(pointing(hourly), [turn("on"), runFunction("inner", { room: lit(FAN) }), ifttt("after")]);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:on`, "ifttt:inner:Fan", "ifttt:after"]);
		expect(w.where()).toEqual([
			["0.0", "warm-up"],
			["0.1.0", "inner"],
			["0.2", "warm-up"],
		]);
	});

	it("fills the placeholders of a text a run gives, read where it runs, and gives a literal as written", async () => {
		const w = world();
		w.automations.save({
			id: "h-say",
			body: {
				enabled: false,
				trigger: hourly,
				actions: [{ kind: "run_function", function: "say", args: { line: "x" } }],
			},
			base: 0,
			function: {
				as: "edit",
				id: "say",
				body: { name: "say", params: [{ name: "line", type: "text" }], steps: [ifttt("inner", "{line}")] },
				base: 0,
			},
			confirmed: true,
		});
		w.save(pointing(hourly), [
			{ kind: "variable", name: "level", value: lit(7) },
			runFunction("say", { line: filled("Level {level}") }),
			runFunction("say", { line: lit("Level {level}") }),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:inner:Level 7", "ifttt:inner:Level {level}"]);

		// Text rejects numeric literals.
		const counted = world();
		counted.automations.save({
			id: "h-count",
			body: {
				enabled: false,
				trigger: hourly,
				actions: [{ kind: "run_function", function: "count", args: { times: 1 } }],
			},
			base: 0,
			function: {
				as: "edit",
				id: "count",
				body: { name: "count", params: [{ name: "times", type: "number" }], steps: [ifttt("inner")] },
				base: 0,
			},
			confirmed: true,
		});
		expect(counted.saveOp(pointing(hourly), [runFunction("count", { times: filled("{1}") })])).toMatchObject({
			stored: true,
			issues: [{ level: "error", record: "function", id: "warm-up", step: "0" }],
		});
		const fits = counted.saveOp(pointing(hourly), [runFunction("count", { times: expr("1") })], {
			automation: 1,
			function: 1,
		});
		expect(fits).toMatchObject({ stored: true });
		expect(fits).not.toHaveProperty("issues");
	});

	it("enters a target holding a broken step, runs its steps before it, fails that step at its turn, and fails the run", async () => {
		const w = world();
		inner(w, [ifttt("first"), { kind: "wait", minutes: lit(-1) }, ifttt("rest")]);
		w.save(pointing(hourly), [passing, ifttt("after")]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:first", "ifttt:rest", "ifttt:after"]);
		expect(w.rows()).toEqual([
			["ifttt_trigger", "done", undefined],
			["wait", "failed", STEP_ERRORS],
			["ifttt_trigger", "done", undefined],
			["run_function", "failed", FUNCTION_FAILED],
			["ifttt_trigger", "done", undefined],
			["run_function", "failed", FUNCTION_FAILED],
		]);
		expect(w.where().slice(0, 4)).toEqual([
			["0.0.0", "inner"],
			["0.0.1", "inner"],
			["0.0.2", "inner"],
			["0.0", "warm-up"],
		]);
	});

	it("catches a target's failure in its run's try, as the run's own", async () => {
		const w = world();
		w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
		inner(w, [turn("on")]);
		w.save(pointing(hourly), [
			{ kind: "try", steps: [passing, ifttt("skipped")], catch: [ifttt("caught", "{e.code}")] },
			ifttt("after"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual([`${PLUG}:on`, "ifttt:caught:function_failed", "ifttt:after"]);
		expect(w.rows().map(([action, outcome]) => [action, outcome])).toEqual([
			["device_set", "failed"],
			["run_function", "failed"],
			["ifttt_trigger", "done"],
			["ifttt_trigger", "done"],
		]);
	});

	it("fails a run whose read values do not fit its function as its error, a try catching it as unread", async () => {
		const w = world();
		inner(w, [turn("on")]);
		const misfit = runFunction("inner", { room: expr('"aa:bb:cc:dd:ee:09"') });
		const saved = w.saveOp(pointing(hourly), [
			{ kind: "try", steps: [misfit, ifttt("skipped")], catch: [ifttt("caught", "{e.code}")] },
			ifttt("after"),
		]);
		await w.later(HOUR);

		expect(saved.issues).toBeUndefined();
		expect(w.effects).toEqual(["ifttt:caught:unread", "ifttt:after"]);
		expect(w.rows()).toEqual([
			["run_function", "failed", STEP_ERRORS],
			["ifttt_trigger", "done", undefined],
			["ifttt_trigger", "done", undefined],
		]);
	});

	it("finishes a run waiting inside a target on the steps it entered, whatever an edit made of it", async () => {
		const w = world();
		inner(w, [{ kind: "wait", minutes: lit(5) }, ifttt("old")]);
		w.save(pointing(hourly), [passing]);
		await w.later(HOUR);
		const edited = inner(w, [ifttt("new")], { automation: 1, function: 1 });
		await w.later(5 * 60_000 + 1_000);

		expect([edited.stored, w.effects]).toEqual([true, ["ifttt:old"]]);
	});

	it("refuses at the save a run that closes a loop, and fails at the run one an edit closed behind a waiting run", async () => {
		const w = world();
		const back = runFunction("warm-up", { room: expr("room") });
		inner(w, [turn("on")]);
		w.save(pointing(hourly), [{ kind: "wait", minutes: lit(5) }, passing]);
		const closing = inner(w, [back], { automation: 1, function: 1 });
		await w.later(HOUR);
		w.save(pointing(hourly), [turn("off")], { automation: 1, function: 1 });
		const behind = inner(w, [back], { automation: 1, function: 1 });
		await w.later(5 * 60_000 + 1_000);

		expect([closing.stored, behind.stored]).toEqual([false, true]);
		expect(w.effects).toEqual([]);
		expect(w.rows()).toEqual([
			["run_function", "failed", FUNCTION_LOOPS],
			["run_function", "failed", FUNCTION_FAILED],
			["run_function", "failed", FUNCTION_FAILED],
		]);
	});

	it("refuses at the save a body one run could not walk to its end", () => {
		const w = world();
		held(w, "leaf", [ifttt("leaf")]);
		inner(w, [toLeaf]);
		// Three steps a call.
		const most = Math.floor(WALK_ENTRIES_MAX / 3);
		const few = w.save(pointing(hourly), calls(most));
		const many = w.save(pointing(hourly), calls(most + 1), { automation: 1, function: 1 });

		expect([few.stored, many.stored]).toEqual([true, false]);
	});

	it("fails the runs past what one run may enter, when edits behind a waiting run made its path longer", async () => {
		const w = world();
		held(w, "leaf", [ifttt("leaf")]);
		held(w, "pad", [{ kind: "comment", text: "pad" }]);
		inner(w, [toLeaf]);
		// Frames per edited call.
		const each = 51;
		const entered = (RUN_FRAMES_MAX - 1) / each;
		w.save(pointing(hourly), [{ kind: "wait", minutes: lit(5) }, ...calls(entered + 2)]);
		await w.later(HOUR);
		w.save(pointing(hourly), [passing], { automation: 1, function: 1 });
		const pads = Array.from({ length: each - 2 }, () => runFunction("pad", { room: expr("room") }));
		const longer = inner(w, [toLeaf, ...pads], { automation: 1, function: 1 });
		await w.later(5 * 60_000 + 1_000);

		expect(longer.stored).toBe(true);
		expect(w.effects).toEqual(Array.from({ length: entered }, () => "ifttt:leaf"));
		expect(w.rows().filter(([, , reason]) => reason === TOO_MANY_FUNCTIONS).length).toBe(2);
	});

	it("holds a function another runs when the automation that pointed at it goes", async () => {
		const w = world();
		inner(w, [ifttt("inner")]);
		w.save(pointing(hourly), [passing]);
		const removed = w.automations.ownerRemove("h-inner", 1);
		await w.later(HOUR);

		expect([removed.deleted, w.effects]).toEqual([true, ["ifttt:inner"]]);
	});

	it("refuses at the save a run to a function not held, and saves one that leaves a value unset or whose value does not fit as its error", () => {
		const saved = (step: AutomationFunctionInput["steps"][number]) => {
			const w = world();
			inner(w, [ifttt("inner")]);
			const answer = w.saveOp(pointing(hourly), [step]);
			return [answer.stored, answer.issues?.map((issue) => issue.level)];
		};
		const calls = [
			runFunction("gone"),
			runFunction("inner"),
			runFunction("inner", { room: lit(5) }),
			runFunction("inner", { room: lit("aa:bb:cc:dd:ee:99") }),
			runFunction("inner", { room: expr("nobody") }),
			runFunction("inner", { room: expr("room"), other: lit("x") }),
			passing,
		];

		const issued = [true, ["error"]];
		expect(calls.map(saved)).toEqual([
			[false, undefined],
			issued,
			issued,
			issued,
			issued,
			issued,
			[true, undefined],
		]);
	});

	it("holds a run to its function's declared types before any of its steps run: a trigger's name as the save's error, a read value at its entry", async () => {
		const running = (
			w: ReturnType<typeof world>,
			target: string,
			params: AutomationFunctionInput["params"],
			values?: Record<string, StepArg>,
		) =>
			w.automations.saveOp({
				automationId: "warm",
				automation: AutomationSchema.parse(pointing(hourly)),
				automationBase: 0,
				function: {
					as: "edit",
					id: "warm-up",
					body: FunctionSchema.parse({ name: "Warm up", params: room, steps: [runFunction(target, values)] }),
					base: 0,
				},
				runFunctions: [
					{
						id: target,
						body: FunctionSchema.parse({
							name: target,
							params,
							steps: [ifttt("inner"), { kind: "wait", minutes: expr("1") }],
						}),
						base: 0,
					},
				],
				confirmed: true,
			});
		const timed = world();
		const leveled = world();
		const clock = running(timed, "timed", [{ name: "time", type: "number" }]);
		const read = running(leveled, "leveled", [{ name: "level", type: "number" }], { level: expr("room") });
		await timed.later(HOUR);
		await leveled.later(HOUR);

		expect([
			clock.stored,
			clock.issues?.map((issue) => [issue.level, issue.step]),
			read.stored,
			read.issues,
		]).toEqual([true, [["error", "0"]], true, undefined]);
		for (const w of [timed, leveled]) {
			expect(w.effects).toEqual([]);
			expect(w.rows().map(([action, outcome]) => [action, outcome])).toEqual([
				["run_function", "failed"],
				["run_function", "failed"],
			]);
		}
	});

	it("refuses an edit of a target that would stop a run fitting", () => {
		const w = world();
		inner(w, [ifttt("inner")]);
		w.save(pointing(hourly), [passing]);
		const widened = w.automations.save({
			id: "helper",
			body: {
				enabled: false,
				trigger: hourly,
				actions: [{ kind: "run_function", function: "inner", args: { room: PLUG, level: 3 } }],
			},
			base: 1,
			function: {
				as: "edit",
				id: "inner",
				body: { name: "Inner", params: [...room, { name: "level", type: "number" }], steps: [ifttt("inner")] },
				base: 1,
			},
			confirmed: true,
		});

		expect(widened.stored).toBe(false);
	});
});

describe("a restart", () => {
	it("resumes a flat run from a state with no function versions", async () => {
		const w = world();
		w.automations.ownerPut(
			"flat",
			{ enabled: true, trigger: hourly, actions: [{ kind: "device_set", device: PLUG, verb: "on" }] },
			0,
		);
		w.answer(unreachable);
		await w.later(HOUR);
		const file = path.join(w.dir, "automation-state.json");
		const { functionVersions: _dropped, ...older } = JSON.parse(fs.readFileSync(file, "utf8"));
		fs.writeFileSync(file, JSON.stringify(older));
		w.restartWith((rows) => rows);
		w.answer(() => ({ word: "done" }));
		await w.later(10_000);

		expect(w.effects).toEqual([`${PLUG}:on`, `${PLUG}:on`]);
		expect(w.rows()).toEqual([["device_set", "done", undefined]]);
	});

	describe("tasks started beside the steps that follow", () => {
		type Steps = AutomationFunctionInput["steps"];
		const start = (as: string | undefined, ...steps: Steps) => ({
			kind: "start" as const,
			...(as === undefined ? {} : { as }),
			steps,
		});
		const awaiting = (task: string, as?: string) => ({
			kind: "await" as const,
			task,
			...(as === undefined ? {} : { as }),
		});
		const wait = (minutes: number) => ({ kind: "wait" as const, minutes: lit(minutes) });
		const lastRun = (w: ReturnType<typeof world>) =>
			w.automations.listing().automations.find((row) => row.id === "warm")?.lastRun;

		it("runs a task beside the steps after it, and the run lasts until the task has ended", async () => {
			const w = world();
			w.save(pointing(hourly), [start("t", wait(5), ifttt("slow")), ifttt("now")]);
			await w.later(HOUR);
			const early = { effects: [...w.effects], running: lastRun(w)?.running };
			await w.later(5 * 60_000);

			expect(early).toEqual({ effects: ["ifttt:now"], running: true });
			expect(w.effects).toEqual(["ifttt:now", "ifttt:slow"]);
			expect(lastRun(w)?.running).toBe(false);
			expect(w.rows().every(([, outcome]) => outcome === "done")).toBe(true);
		});

		it("waits at an await for its task, and reads how a task stands as it runs", async () => {
			const w = world();
			w.save(pointing(hourly), [
				start("t", wait(1), ifttt("a")),
				{ kind: "if", condition: "t.done", steps: [ifttt("early")], else: [ifttt("running", "{t}")] },
				awaiting("t"),
				ifttt("after", "{t} {t.failed}"),
			]);
			await w.later(HOUR);
			const early = [...w.effects];
			await w.later(60_000);

			expect(early).toEqual(["ifttt:running:running"]);
			expect(w.effects).toEqual(["ifttt:running:running", "ifttt:a", "ifttt:after:done no"]);
		});

		it("waits at all for every task, and fails together with each failure, which a try catches", async () => {
			const w = world();
			w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
			w.save(pointing(hourly), [
				start("a", turn("on")),
				start("b", wait(1), ifttt("b")),
				{
					kind: "try",
					steps: [awaiting("all(a, b, a)"), ifttt("unreached")],
					catch: [ifttt("caught", "{e.code} {e.errors.count()} {e.errors[0].code}")],
				},
			]);
			await w.later(HOUR);
			const early = [...w.effects];
			await w.later(60_000);

			expect(early).toEqual([`${PLUG}:on`]);
			expect(w.effects).toEqual([`${PLUG}:on`, "ifttt:b", "ifttt:caught:parallel 1 refused"]);
			// The failure was awaited, so the call itself did not fail.
			expect(w.rows().some(([action]) => action === "run_function")).toBe(false);
		});

		it("takes the first task to end from any, though both ended before it asked, and leaves nothing behind", async () => {
			const w = world();
			const steps: Steps = [
				start("slow", wait(5), ifttt("slow")),
				start("a", ifttt("a")),
				start("b", wait(1), ifttt("b")),
				wait(2),
				awaiting("any(b, a, slow)", "first"),
				{ kind: "if", condition: "first == a", steps: [ifttt("a_first")], else: [ifttt("not_a")] },
			];
			const saved = w.save(pointing(hourly), steps);
			await w.later(HOUR);
			await w.later(60_000);
			await w.later(60_000);
			const asked = { effects: [...w.effects], running: lastRun(w)?.running };

			expect(saved).toMatchObject({ stored: true });
			await w.later(3 * 60_000);

			expect(asked).toEqual({ effects: ["ifttt:a", "ifttt:b", "ifttt:a_first"], running: true });
			expect(w.effects.at(-1)).toBe("ifttt:slow");
			expect(lastRun(w)?.running).toBe(false);
		});

		it("remembers a failed task nobody awaited at the frame's end, and none that one awaited", async () => {
			const w = world();
			w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
			w.save(pointing(hourly), [start(undefined, turn("on")), ifttt("after")]);
			await w.later(HOUR);

			expect([...w.effects].sort()).toEqual([`${PLUG}:on`, "ifttt:after"]);
			expect(w.rows().at(-1)).toEqual(["run_function", "failed", FUNCTION_FAILED]);
		});

		it("lets any take the first and leave a failed loser to the frame, which it does not see", async () => {
			const w = world();
			w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
			w.save(pointing(hourly), [
				start("loser", wait(1), turn("on")),
				start("winner", ifttt("won")),
				awaiting("any(loser, winner)", "first"),
				ifttt("after", "{first == winner}"),
			]);
			await w.later(HOUR);
			await w.later(60_000);

			expect(w.effects).toEqual(["ifttt:won", "ifttt:after:yes", `${PLUG}:on`]);
			expect(w.rows().at(-1)).toEqual(["run_function", "failed", FUNCTION_FAILED]);
		});

		it("refuses an await that names no task, and one that would wait on itself, directly or through another", async () => {
			const w = world();
			w.save(pointing(hourly), [
				awaiting("5"),
				start("t", awaiting("t")),
				start("a", wait(1), awaiting("b")),
				start("b", wait(1), awaiting("a")),
				ifttt("after"),
			]);
			await w.later(HOUR);
			await w.later(60_000);
			const refused = w.rows().filter(([action]) => action === "await");

			// The first of the two that wait on each other is read, and fails with the task it waited on.
			expect(refused).toEqual([
				["await", "failed", NO_TASK],
				["await", "failed", WAITS_FOREVER],
				["await", "failed", WAITS_FOREVER],
				["await", "failed", WAITS_FOREVER],
			]);
			expect(w.effects).toEqual(["ifttt:after"]);
			expect(lastRun(w)?.running).toBe(false);
		});

		it("refuses an await whose any waits only on tasks that wait on it, and the run still ends", async () => {
			const w = world();
			w.save(pointing(hourly), [
				start("a", wait(1), awaiting("any(b, c)")),
				start("b", wait(1), awaiting("a")),
				start("c", wait(1), awaiting("a")),
				ifttt("main"),
			]);
			await w.later(HOUR);
			await w.later(60_000);

			// Once it fails, its task ends, and the two that waited on that task end with it.
			expect(w.rows().filter(([action, outcome]) => action === "await" && outcome === "failed")).toEqual([
				["await", "failed", WAITS_FOREVER],
			]);
			expect(lastRun(w)?.running).toBe(false);
		});

		it("waits on a join of joins, and hands a catch a task's block failure with each branch's", async () => {
			const w = world();
			w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
			w.save(pointing(hourly), [
				start("a", ifttt("a")),
				start("b", wait(1), ifttt("b")),
				start("c", { kind: "parallel", steps: [turn("on"), turn("on", lit(FAN))] }),
				awaiting("all(a, b)", "both"),
				awaiting("any(both, c)", "first"),
				{
					kind: "try",
					steps: [awaiting("c")],
					catch: [ifttt("caught", "{first == both} {e.code} {e.errors.count()}")],
				},
			]);
			await w.later(HOUR);
			await w.later(60_000);

			expect(w.effects.at(-1)).toBe("ifttt:caught:no parallel 2");
			expect(w.rows().filter(([action, outcome]) => action === "start" && outcome === "failed")).toEqual([
				["start", "failed", "2 of 2 failed"],
			]);
		});

		it("keeps a record shaped like a task as written, and reads a task inside a list as it stands", async () => {
			const w = world();
			w.save(pointing(hourly), [
				start("t", wait(1)),
				{ kind: "variable", name: "r", value: expr('{task: "x", n: 5}') },
				{ kind: "variable", name: "xs", value: expr("[t]") },
				awaiting("t"),
				ifttt("after", "{r.n} {xs[0].done} {xs[0] == t}"),
			]);
			await w.later(HOUR);
			await w.later(60_000);

			expect(w.effects).toEqual(["ifttt:after:5 yes yes"]);
		});

		it("saves an exit inside a task and a task kept under a name the function takes, each as its error, and counts a body's width", () => {
			const many = Array.from({ length: 8 }, () => ifttt("x"));
			const said = (steps: Steps) => {
				const saved = world().saveOp(pointing(hourly), steps);
				return saved.stored ? (saved.issues?.[0]?.line ?? "stored") : saved.refusal?.line;
			};
			const tried = {
				kind: "try" as const,
				steps: [start(undefined, wait(5)), { kind: "throw" as const }],
				catch: [start(undefined, wait(5))],
			};

			expect([
				said([start(undefined, { kind: "return" })]),
				said([start("room", ifttt("x"))]),
				said([start("t", ifttt("x")), awaiting("all(t)", "done_t")]),
			]).toEqual([RETURN_IN_BRANCH, VARIABLE_TAKEN, "stored"]);
			expect(
				[
					[start(undefined, { kind: "parallel", steps: many }), ifttt("y")],
					// Catch shares try's path.
					[tried, { kind: "parallel", steps: many.slice(0, 7) }],
					// Empty task adds none.
					[...many.slice(0, 7).map(() => start(undefined)), { kind: "parallel", steps: many.slice(0, 1) }],
				].map((steps) => widthOf(FunctionStepsSchema.parse(steps))),
			).toEqual([9, 9, 1]);
			expect(said([awaiting("nowhere")])).not.toBe("stored");
		});

		it("finds a task where it stood after a restart, and the run still waits for it", async () => {
			const w = world();
			w.save(pointing(hourly), [start("t", wait(5), ifttt("slow")), ifttt("now")]);
			await w.later(HOUR);
			await w.automations.stop();
			w.restartWith((rows) => rows);
			const restored = lastRun(w)?.running;
			await w.later(5 * 60_000);

			expect(restored).toBe(true);
			expect(w.effects).toEqual(["ifttt:now", "ifttt:slow"]);
			expect(lastRun(w)?.running).toBe(false);
		});
	});

	describe("a block of steps side by side", () => {
		const block = (...steps: AutomationFunctionInput["steps"]) => ({ kind: "parallel" as const, steps });
		const lane = (...steps: AutomationFunctionInput["steps"]) => ({ kind: "try" as const, steps, catch: [] });

		it("runs each branch on its own: one waits while another sends, and the step after runs once every one has ended", async () => {
			const w = world();
			w.save(pointing(hourly), [
				block(lane({ kind: "wait", minutes: lit(5) }, ifttt("slow")), ifttt("fast")),
				ifttt("after"),
			]);
			await w.later(HOUR);
			const first = [...w.effects];
			await w.later(5 * 60_000);

			expect(first).toEqual(["ifttt:fast"]);
			expect(w.effects).toEqual(["ifttt:fast", "ifttt:slow", "ifttt:after"]);
			expect(w.rows().every(([, outcome]) => outcome === "done")).toBe(true);
		});

		it("has two plugs' attempts out at once, and sets one plug in the order written though the first has to retry", async () => {
			const w = world();
			const release = w.holdEffects();
			w.save(pointing(hourly), [block(turn("on"), turn("on", lit(FAN)), turn("off"))]);
			await w.advance(HOUR);
			const together = [...w.effects];
			// The lamp's On is not reached at first; its Off must still wait for it.
			let tries = 0;
			w.answer((effect) => (effect === `${PLUG}:on` && tries++ === 0 ? unreachable() : { word: "done" }));
			release();
			await w.automations.settled();
			const beforeRetry = [...w.effects];
			await w.later(60_000);

			expect(together).toEqual([`${PLUG}:on`, `${FAN}:on`]);
			expect(beforeRetry).toEqual(together);
			expect(w.effects).toEqual([`${PLUG}:on`, `${FAN}:on`, `${PLUG}:on`, `${PLUG}:off`]);
		});

		it("lets every branch end before it fails, hands the catch each branch's first failure, and remembers one nothing caught", async () => {
			const w = world();
			w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
			w.save(pointing(hourly), [
				{
					kind: "try",
					steps: [
						block(
							lane(turn("on"), ifttt("skipped")),
							{
								kind: "if",
								condition: "true",
								steps: [
									{ kind: "wait", minutes: lit(1) },
									ifttt("late"),
									{ kind: "throw", text: "slow" },
								],
							},
							{ kind: "throw", text: "no" },
						),
						ifttt("unreached"),
					],
					catch: [ifttt("caught", "{e.code} {e.errors.count()} {e.errors[0].message} {e.errors[1].message}")],
				},
				block(turn("on"), ifttt("beside")),
				ifttt("after"),
			]);
			await w.later(HOUR);
			const early = [...w.effects];
			await w.later(60_000);

			// The first lane caught its own refusal; the two throws are listed as written, not as they ended.
			expect(early).toEqual([`${PLUG}:on`]);
			expect(w.effects.slice(1)).toEqual([
				"ifttt:late",
				"ifttt:caught:parallel 2 slow no",
				`${PLUG}:on`,
				"ifttt:beside",
				"ifttt:after",
			]);
			expect(w.rows().at(-1)).toEqual(["run_function", "failed", FUNCTION_FAILED]);
		});

		it("fails for its own branches alone: a failure the frame already remembers is not a branch's", async () => {
			const w = world();
			w.answer((effect) => (effect.endsWith(":on") ? { word: "refused" } : { word: "done" }));
			w.save(pointing(hourly), [turn("on"), block(ifttt("a"), ifttt("b")), ifttt("after")]);
			await w.later(HOUR);

			expect(w.rows().map(([action, outcome]) => [action, outcome])).toEqual([
				["device_set", "failed"],
				["ifttt_trigger", "done"],
				["ifttt_trigger", "done"],
				["ifttt_trigger", "done"],
				["run_function", "failed"],
			]);
		});

		it("saves an exit beside running steps as its error, and a block of blocks as it is", () => {
			const leaves = world().saveOp(pointing(hourly), [block(ifttt("a"), lane({ kind: "return" }))]);
			const three = () => block(ifttt("a"), ifttt("b"), ifttt("c"));
			const fits = world().saveOp(pointing(hourly), [block(three(), three(), ifttt("d"), ifttt("e"))]);

			expect(leaves).toMatchObject({ stored: true, issues: [{ level: "error", step: "0.0.1.0.0" }] });
			expect(fits).toMatchObject({ stored: true });
			expect(fits).not.toHaveProperty("issues");
		});

		it("finds every branch where it stood after a restart: a wait goes on, and a send that was out is not sent again", async () => {
			const w = world();
			const release = w.holdEffects();
			w.save(pointing(hourly), [
				block(ifttt("out"), lane({ kind: "wait", minutes: lit(5) }, ifttt("slow"))),
				ifttt("after"),
			]);
			await w.advance(HOUR);
			const stored = w.state();
			release();
			await w.automations.settled();
			await w.automations.stop();
			// The file as it stood with the send still out.
			fs.writeFileSync(path.join(w.dir, "automation-state.json"), JSON.stringify(stored));
			w.restartWith((rows) => rows);
			await w.later(5 * 60_000);

			expect((stored.fires as { active: string[] }[])[0]?.active).toEqual(["0.0.0.0", "0.0.0.1.0.0"]);
			// From its block's turn the fire holds a key no build before blocks reads, so a rollback drops it whole.
			expect(
				(stored.fires as { frames: Record<string, { branches?: object }> }[])[0]?.frames["0"]?.branches,
			).toEqual({});
			expect(w.effects).toEqual(["ifttt:out", "ifttt:slow", "ifttt:after"]);
			expect(w.rows().map(([action, outcome]) => [action, outcome])).toContainEqual(["ifttt_trigger", "unsure"]);
		});

		it("refuses a block that would pass a run's cap at its turn, when edits behind a waiting run made it wider", async () => {
			const w = world();
			const wait = (minutes: number) => ({ kind: "wait" as const, minutes: lit(minutes) });
			const wide = (waits: number, bases: { automation: number; function: number }) =>
				w.automations.save({
					id: "h-wide",
					body: { enabled: false, trigger: hourly, actions: [{ kind: "run_function", function: "wide" }] },
					base: bases.automation,
					function: {
						as: "edit",
						id: "wide",
						body: {
							name: "Wide",
							params: [],
							steps: [block(...Array.from({ length: waits }, () => wait(1)))],
						},
						base: bases.function,
					},
					confirmed: true,
				});
			wide(1, { automation: 0, function: 0 });
			const saved = w.save(pointing(hourly), [
				wait(5),
				block({ kind: "run_function", function: "wide" }, { kind: "run_function", function: "wide" }),
				ifttt("after"),
			]);
			await w.later(HOUR);
			w.save(pointing(hourly), [ifttt("other")], { automation: 1, function: 1 });
			// One fits, two pass.
			const wider = wide(RUN_BRANCHES_MAX / 2 + 1, { automation: 1, function: 1 });
			await w.later(5 * 60_000 + 1_000);
			await w.later(60_000);

			expect([saved.stored, wider.stored]).toEqual([true, true]);
			expect(w.rows().filter(([, , reason]) => reason === TOO_WIDE)).toEqual([["parallel", "failed", TOO_WIDE]]);
			expect(w.effects).toEqual(["ifttt:after"]);
		});

		it("serves every step in flight, and lets a run switched off land what is out and start nothing more", async () => {
			const w = world();
			const release = w.holdEffects();
			w.save(pointing(hourly), [block(ifttt("one"), ifttt("two")), ifttt("after")]);
			await w.advance(HOUR);
			const running = w.automations.listing().automations.find((row) => row.id === "warm")?.lastRun;
			w.automations.ownerPut("warm", { ...pointing(hourly), enabled: false }, 1, true);
			release();
			await w.automations.settled();

			expect(running).toMatchObject({ running: true, active: "0.0.0.0", inFlight: ["0.0.0.0", "0.0.0.1"] });
			expect(w.effects).toEqual(["ifttt:one", "ifttt:two"]);
			expect(w.rows().filter(([action]) => action === "ifttt_trigger")).toHaveLength(2);
		});

		it("runs a function a branch names as part of that branch, and ends only the branch at its throw", async () => {
			const w = world();
			w.automations.save({
				id: "h-inner",
				body: { enabled: false, trigger: hourly, actions: [{ kind: "run_function", function: "inner" }] },
				base: 0,
				function: {
					as: "edit",
					id: "inner",
					body: { name: "Inner", params: [], steps: [ifttt("inner"), { kind: "return" }, ifttt("never")] },
					base: 0,
				},
				confirmed: true,
			});
			w.save(pointing(hourly), [
				block(
					{ kind: "run_function", function: "inner" },
					lane({ kind: "throw", text: "stop" }, ifttt("unreached")),
					ifttt("beside"),
				),
				ifttt("after"),
			]);
			await w.later(HOUR);

			expect(w.effects.sort()).toEqual(["ifttt:after", "ifttt:beside", "ifttt:inner"]);
		});
	});
});

describe("a script saved with errors", () => {
	const unparsed = { kind: "unparsed" as const, source: 'devices.set(room, "on"' };

	it("holds its text as the function's one step, stays armed, and fails each run there, which a run's try catches", async () => {
		const w = world();
		const saved = w.save(pointing(hourly), [unparsed]);
		const row = w.automations.listing().automations.find((held) => held.id === "warm");
		await w.later(HOUR);
		const alone = w.rows();

		w.automations.save({
			id: "h-inner",
			body: { enabled: false, trigger: hourly, actions: [{ kind: "run_function", function: "inner" }] },
			base: 0,
			function: { as: "edit", id: "inner", body: { name: "Inner", params: [], steps: [unparsed] }, base: 0 },
			confirmed: true,
		});
		w.save(
			pointing(hourly),
			[
				{
					kind: "try",
					steps: [{ kind: "run_function", function: "inner" }],
					catch: [ifttt("caught", "{e.code}")],
				},
				ifttt("after"),
			],
			{ automation: 1, function: 1 },
		);
		await w.later(HOUR);

		expect(saved.stored).toBe(true);
		expect(row?.invalid).toBeUndefined();
		expect(alone).toEqual([
			["unparsed", "failed", SCRIPT_ERRORS],
			["run_function", "failed", FUNCTION_FAILED],
		]);
		expect(w.effects).toEqual(["ifttt:caught:function_failed", "ifttt:after"]);
	});

	it("refuses at the save a script with errors beside another step or inside a block", () => {
		const said = (steps: AutomationFunctionInput["steps"]) => {
			const saved = world().save(pointing(hourly), steps);
			return saved.stored ? "stored" : saved.reason;
		};

		expect([
			said([unparsed, ifttt("x")]),
			said([{ kind: "try", steps: [unparsed], catch: [] }]),
			said([unparsed]),
		]).toEqual([UNPARSED_ALONE, UNPARSED_ALONE, "stored"]);
	});
});

describe("a loop", () => {
	const set = (name: string, text: string) => ({ kind: "variable" as const, name, value: expr(text) });
	const assign = (name: string, text: string) => ({ name, value: expr(text) });
	const when = (condition: string, ...steps: AutomationFunctionInput["steps"]) =>
		({ kind: "if", condition, steps }) as const;
	const each = (name: string, list: string, ...steps: AutomationFunctionInput["steps"]) =>
		({ kind: "loop", mode: "each", name, list, steps }) as const;
	const loopOf = (w: ReturnType<typeof world>) =>
		w.automations.lastRun("warm")?.steps.find((step) => step.kind === "loop");

	it("repeats its body while its condition holds, then carries on after it", async () => {
		const w = world();
		w.save(pointing(hourly), [
			set("i", "0"),
			{ kind: "loop", mode: "while", condition: "i < 3", steps: [ifttt("pass", "{i}"), set("i", "i + 1")] },
			ifttt("after", "{i}"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:pass:0", "ifttt:pass:1", "ifttt:pass:2", "ifttt:after:3"]);
		expect(loopOf(w)).toMatchObject({ outcome: "done", passes: 3 });
	});

	it("runs a do while's body once before it reads its condition", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{ kind: "loop", mode: "do_while", condition: "false", steps: [ifttt("once")] },
			{ kind: "loop", mode: "while", condition: "false", steps: [ifttt("never")] },
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:once"]);
	});

	it("sets a for loop's variable before its first pass and after each one, and continue skips to the next", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{
				kind: "loop",
				mode: "for",
				init: assign("i", "0"),
				condition: "i < 4",
				increment: assign("i", "i + 1"),
				steps: [when("i == 1", { kind: "continue" }), when("i == 3", { kind: "break" }), ifttt("n", "{i}")],
			},
			ifttt("after", "{i}"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:n:0", "ifttt:n:2", "ifttt:after:3"]);
	});

	it("hands a for each one item a pass from the list as first read, and break leaves only the loop around it", async () => {
		const w = world();
		w.save(pointing(hourly), [
			set("rows", '["a", "b"]'),
			each(
				"row",
				"rows",
				set("rows", "[]"),
				each("n", "[1, 2, 3]", when("n == 2", { kind: "break" }), ifttt("at", "{row}{n}")),
			),
			each("none", "[]", ifttt("never")),
			ifttt("after"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:at:a1", "ifttt:at:b1", "ifttt:after"]);
	});

	it("fails a for each over what is no list, and the steps after it still run", async () => {
		const w = world();
		w.save(pointing(hourly), [each("row", "5", ifttt("never")), ifttt("after")]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:after"]);
		expect(w.rows()).toContainEqual(["loop", "failed", NOT_A_LIST]);
	});

	it("tells the assistant on every pass", async () => {
		const w = world();
		w.save(pointing(hourly), [
			each("n", "[1, 2, 3]", {
				kind: "action",
				action: "tell_assistant",
				args: { when: lit("now"), message: filled("pass {n}") },
			}),
		]);
		await w.later(HOUR);

		expect(w.automations.outbox.events().map((held) => held.fields.message)).toEqual([
			"pass 1",
			"pass 2",
			"pass 3",
		]);
	});

	it("carries on past a failed step, catches afresh on each pass, and ends at a throw", async () => {
		const w = world();
		w.answer((effect) => (effect === "ifttt:bad" ? { word: "refused" } : { word: "done" }));
		w.save(pointing(hourly), [
			each("n", "[1, 2]", ifttt("bad"), {
				kind: "try",
				steps: [when("n == 2", { kind: "throw", text: "second" }), ifttt("ok", "{n}")],
				catch: [ifttt("caught", "{e}")],
			}),
			each("n", "[1, 2]", ifttt("once"), { kind: "throw" }),
			ifttt("never"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:bad", "ifttt:ok:1", "ifttt:bad", "ifttt:caught:second", "ifttt:once"]);
	});

	it("reads a call's answer again on each pass, as its condition does", async () => {
		const w = world();
		let left = 3;
		w.answer((effect) =>
			effect === "mcp:queue" ? { word: "done", value: { backlog: left-- } } : { word: "done" },
		);
		w.save(pointing(hourly), [
			call("queue", undefined, "now"),
			{
				kind: "loop",
				mode: "while",
				condition: "now.backlog > 1",
				steps: [{ kind: "wait", minutes: lit(1) }, call("queue", undefined, "now")],
			},
			ifttt("caught_up", "{now.backlog}"),
		]);
		await w.later(HOUR);
		const waiting = [...w.effects];
		await w.later(60_000);
		await w.later(60_000);

		expect(waiting).toEqual(["mcp:queue:{}"]);
		expect(w.effects).toEqual(["mcp:queue:{}", "mcp:queue:{}", "mcp:queue:{}", "ifttt:caught_up:1"]);
	});

	it("goes on from the pass it was in after a restart", async () => {
		const w = world();
		w.save(pointing(hourly), [
			each("n", "[1, 2, 3]", { kind: "wait", minutes: lit(1) }, ifttt("n", "{n}")),
			ifttt("after"),
		]);
		await w.later(HOUR);
		await w.later(60_000);
		w.restartWith((rows) => rows);
		await w.later(60_000);
		await w.later(60_000);

		expect(w.effects).toEqual(["ifttt:n:1", "ifttt:n:2", "ifttt:n:3", "ifttt:after"]);
	});

	it("keeps a for loop's assignment though its condition cannot be read", async () => {
		const w = world();
		w.save(pointing(hourly), [
			{ kind: "loop", mode: "for", init: assign("i", "7"), condition: "1", steps: [ifttt("never")] },
			ifttt("after", "{i}"),
		]);
		await w.later(HOUR);

		expect(w.effects).toEqual(["ifttt:after:7"]);
	});

	it("enters a function it runs afresh on each pass, and its last run goes when that function changes", async () => {
		const w = world();
		const shown = () => w.automations.listing().automations.find((row) => row.id === "warm")?.lastRun;
		const saved = (base: number, sound: string) =>
			w.automations.saveOp({
				automationId: "warm",
				automation: AutomationSchema.parse(pointing(hourly)),
				automationBase: base,
				function: {
					as: "edit",
					id: "warm-up",
					body: FunctionSchema.parse({
						name: "Warm up",
						params: room,
						steps: [
							each("n", "[1, 2]", { kind: "run_function", function: "ring", args: { times: expr("n") } }),
						],
					}),
					base,
				},
				runFunctions: [
					{
						id: "ring",
						body: FunctionSchema.parse({
							name: "Ring",
							params: [{ name: "times", type: "number" }],
							steps: [set("twice", "times * 2"), ifttt(sound, "{twice}")],
						}),
						base,
					},
				],
				confirmed: true,
			});
		saved(0, "ring");
		await w.later(HOUR);
		const before = shown();
		const edited = saved(1, "chime");

		expect(w.effects).toEqual(["ifttt:ring:2", "ifttt:ring:4"]);
		expect([edited.stored, before === undefined, shown()]).toEqual([true, false, undefined]);
	});

	it("paces a loop that spins, and it runs until its automation is switched off", async () => {
		const w = world();
		w.save(pointing(hourly), [{ kind: "loop", mode: "do_while", condition: "true", steps: [] }, ifttt("never")]);
		await w.later(HOUR);
		const burst = loopOf(w)?.passes;
		await w.later(5_000);
		const paced = loopOf(w)?.passes;
		w.save({ ...pointing(hourly), enabled: false }, [ifttt("x")], { automation: 1, function: 1 });
		await w.later(60_000);

		expect([burst, paced]).toEqual([RUN_PASSES_BURST, RUN_PASSES_BURST + 5]);
		expect(w.automations.listing().automations.find((row) => row.id === "warm")?.lastRun?.running).not.toBe(true);
		expect(w.effects).toEqual([]);
	});

	it("saves a break outside a loop, and a task started inside one, as errors on those steps", () => {
		const at = (steps: AutomationFunctionInput["steps"]) =>
			(world().saveOp(pointing(hourly), steps).issues ?? []).map((issue) => [issue.step, issue.line]);
		const task: AutomationFunctionInput["steps"][number] = { kind: "start", steps: [ifttt("x")] };

		expect([
			at([{ kind: "break" }]),
			at([each("n", "[1]", { kind: "parallel", steps: [{ kind: "continue" }] })]),
			at([each("n", "[1]", when("true", task))]),
			at([each("room", "[1]")]),
			at([each("n", "[1]", when("n == 1", { kind: "break" }))]),
		]).toEqual([
			[["0", NOT_IN_LOOP]],
			[["0.0.0.0.0", NOT_IN_LOOP]],
			[["0.0.0.0.0", START_IN_LOOP]],
			[["0", VARIABLE_TAKEN]],
			[],
		]);
	});
});
