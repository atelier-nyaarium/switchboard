import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { createOutboxSource } from "../gateway/assistant/outboxSource.js";
import { openAutomationPair } from "../gateway/compose/composeAutomations.js";
import { previewAutomation } from "../gateway/computed/automationPreview.js";
import { createExpressionInputs } from "../gateway/computed/expressionInputs.js";
import { evaluateConsole } from "../gateway/liveConsole/evaluate.js";
import { placeholdersOver } from "../gateway/liveConsole/placeholders.js";
import { createConsoleRegistry } from "../gateway/liveConsole/registry.js";
import { createRestoreRepairs } from "../shared/durable-store.js";
import type { TemperatureUnit } from "../shared/schemasAssistant.js";
import type { AutomationInput } from "../shared/schemasAutomation.js";

const roots: string[] = [];
afterEach(() => {
	for (const root of roots.splice(0)) fs.rmSync(root, { recursive: true, force: true });
});

interface Queue {
	name: string;
	backlog: number;
	severity: string;
}

function world() {
	const dir = fs.mkdtempSync(path.join(os.tmpdir(), "expression-"));
	roots.push(dir);
	let queues: Queue[] | null = [
		{ name: "orders", backlog: 12, severity: "ok" },
		{ name: "mail", backlog: 3, severity: "ok" },
	];
	let unit: TemperatureUnit = "C";
	const registryIn = (read: () => TemperatureUnit) =>
		createConsoleRegistry([
			{
				name: "sensors",
				description: "A room, in the owner's unit.",
				audiences: ["host"],
				members: {
					room: {
						kind: "property",
						description: "Its temperature.",
						type: "Number",
						get: () => (read() === "C" ? 20 : 68),
					},
				},
			},
			{
				name: "ops",
				description: "A watched answer.",
				audiences: ["host"],
				members: {
					queues: {
						kind: "property",
						description: "Each queue.",
						type: "List",
						get: () => {
							if (queues === null) throw new Error("no answer");
							return queues;
						},
					},
				},
			},
		]);
	const registry = registryIn(() => unit);
	const placeholders = placeholdersOver(registry);
	let clock = 1_000;
	let n = 0;
	const pair = openAutomationPair({
		repairs: createRestoreRepairs(),
		dataDir: dir,
		newIncarnation: () => `a${++n}`,
		now: () => clock,
		input: () => null,
		automations: {
			isHome: () => true,
			temperatureUnit: () => unit,
			placeholders: (read) => (read ? placeholdersOver(registryIn(() => read)) : placeholders),
		},
	});
	pair.fields.start();
	// Refresh before tick.
	const tick = async (ms = 3_000) => {
		clock += ms;
		pair.fields.inputsChanged(pair.expressions.keys());
		pair.expressions.refresh();
		await pair.expressions.settled();
		pair.automations.tick();
		await pair.automations.settled();
	};
	const skip = (ms: number) => {
		clock += ms;
	};
	const set = async (next: Queue[] | null) => {
		queues = next;
		await tick();
	};
	const told = async () => {
		const poll = await createOutboxSource(pair.automations.outbox).poll(null, new AbortController().signal);
		return poll.kind === "events" ? poll.events.map((event) => event.fields.message ?? event.fields.value) : [];
	};
	const run = async (source: string) => {
		const answer = await evaluateConsole(source, registry, "host", {});
		return answer.ok ? answer.results[0]?.value : answer;
	};
	const shown = (next: TemperatureUnit) => {
		unit = next;
	};
	return { ...pair, placeholders, tick, skip, set, shown, told, run };
}

const BACKLOG = 'ops.queues.max("backlog")';
const orders = (backlog: number, severity = "ok"): Queue[] => [
	{ name: "orders", backlog, severity },
	{ name: "mail", backlog: 3, severity: "ok" },
];

const number = (over: Record<string, unknown> = {}, message?: string): AutomationInput =>
	({
		enabled: true,
		trigger: {
			kind: "expression",
			source: BACKLOG,
			type: "number",
			band: { direction: "above", threshold: 500, deadZone: 50 },
			coolDownSec: 0,
			...over,
		},
		actions: [{ kind: "tell_assistant", when: "quietly", ...(message ? { message } : {}) }],
	}) as AutomationInput;

const failing: AutomationInput = {
	enabled: true,
	trigger: {
		kind: "expression",
		source: 'ops.queues.any("severity", "failing")',
		type: "boolean",
		coolDownSec: 0,
	},
	actions: [{ kind: "tell_assistant", when: "quietly", message: "failing: {value}" }],
};

describe("an expression trigger", () => {
	it("fires when its number crosses the threshold, holds inside the dead zone, and tells the number, never the side", async () => {
		const w = world();
		expect(w.automations.ownerPut("backlog", number({}, "backlog {value} past {threshold}"), 0).stored).toBe(true);
		await w.tick();

		await w.set(orders(900));
		await w.set(orders(470));
		await w.set(orders(900));
		await w.set(orders(100));
		await w.set(orders(600));

		expect(await w.told()).toEqual(["backlog 900 past 500", "backlog 600 past 500"]);
	});

	it("takes the value it is saved over as its baseline, and again when its source is edited", async () => {
		const w = world();
		await w.set(orders(900));
		w.automations.ownerPut("saved", number(), 0);
		w.automations.ownerPut("edited", number({ source: 'ops.queues.min("backlog")' }), 0);
		await w.tick();
		w.automations.ownerPut("edited", number(), 1);
		await w.tick();
		const settled = await w.told();
		await w.set(orders(100));
		await w.set(orders(900));

		expect(settled).toEqual([]);
		expect((await w.told()).length).toBe(2);
	});

	it("keeps reading a sensor in the unit its numbers were written in, until they are written again", async () => {
		const w = world();
		const warm = { direction: "above", threshold: 25, deadZone: 1 };
		const room = (over: Record<string, unknown> = {}) => number({ source: "sensors.room", band: warm, ...over });
		const flag = number({ source: "sensors.room > 25", type: "boolean", band: undefined });
		w.automations.ownerPut("room", room(), 0);
		w.automations.ownerPut("flag", flag, 0);
		await w.tick();

		w.shown("F");
		await w.tick();
		w.automations.ownerPut("room", room({ coolDownSec: 60 }), 1);
		await w.tick();
		const kept = [await w.told(), w.automations.variablesNow(room().trigger as never, "room").value?.value];
		w.automations.ownerPut("room", room({ band: { ...warm, threshold: 70 } }), 2);
		await w.tick();

		expect(kept).toEqual([[], 20]);
		expect(w.automations.variablesNow(room().trigger as never, "room").value?.value).toBe(68);
		expect(await w.told()).toEqual([]);
	});

	it("tells a filled message longer than a written one may be, from a function's step too", async () => {
		const w = world();
		const long = Array.from({ length: 40 }, (_, at) => ({
			name: `queue-${at}`.padEnd(40, "x"),
			backlog: 900,
			severity: "ok",
		}));
		const message = "{json(ops.queues)}";
		w.automations.ownerPut("flat", number({}, message), 0);
		const pointed = { ...number(), actions: [{ kind: "run_function", function: "relay" }] } as AutomationInput;
		const step = {
			kind: "action",
			action: "tell_assistant",
			args: {
				when: { kind: "literal", value: "quietly" },
				message: { kind: "expression", text: "json(ops.queues)" },
			},
		};
		const saved = w.automations.save({
			id: "stepped",
			body: pointed,
			base: 0,
			function: { as: "edit", id: "relay", body: { name: "Relay", params: [], steps: [step] }, base: 0 },
			confirmed: true,
		} as Parameters<typeof w.automations.save>[0]);
		await w.tick();

		await w.set(long);
		await w.tick();
		const told = await w.told();

		expect(saved.stored).toBe(true);
		expect(told.map((text) => JSON.parse(text as string).length)).toEqual([40, 40]);
	});

	it("fires on falling below its threshold, and again only after rising past the dead zone", async () => {
		const w = world();
		const low = { direction: "below", threshold: 10, deadZone: 2 };
		w.automations.ownerPut("drained", number({ band: low }, "low {value}"), 0);
		await w.tick();

		await w.set(orders(5));
		await w.set(orders(11));
		await w.set(orders(5));
		await w.set(orders(13));
		await w.set(orders(5));

		expect(await w.told()).toEqual(["low 5", "low 5"]);
	});

	it("tells what it last read when run by hand", async () => {
		const w = world();
		w.automations.ownerPut("backlog", number({}, "backlog {value}"), 0);
		await w.tick();
		expect(w.automations.run("backlog", "call-1").ran).toBe(true);
		await w.automations.settled();

		expect(await w.told()).toEqual(["backlog 12"]);
	});

	it("fires when a boolean becomes true, and again only after it was false", async () => {
		const w = world();
		w.automations.ownerPut("failing", failing, 0);
		await w.tick();

		await w.set(orders(12, "failing"));
		await w.tick();
		await w.set(orders(12));
		await w.set(orders(12, "failing"));

		expect(await w.told()).toEqual(["failing: true", "failing: true"]);
	});

	it("waits out its hold, and neither ends nor completes it while the expression cannot be read", async () => {
		const w = world();
		w.automations.ownerPut("backlog", number({ holdSec: 60 }), 0);
		await w.tick();

		await w.set(orders(900));
		await w.tick(30_000);
		const early = await w.told();
		await w.set(null);
		await w.tick(60_000);
		const unread = await w.told();
		await w.set(orders(900));

		expect([early, unread]).toEqual([[], []]);
		expect((await w.told()).length).toBe(1);
	});

	it("completes a hold only on a value read after it ran its time", async () => {
		const w = world();
		w.automations.ownerPut("backlog", number({ holdSec: 60 }), 0);
		await w.tick();
		await w.set(orders(900));

		w.skip(61_000);
		w.automations.tick();
		await w.automations.settled();
		const stale = await w.told();
		await w.tick(0);

		expect(stale).toEqual([]);
		expect((await w.told()).length).toBe(1);
	});

	it("reads another type than it declares as unknown, firing nothing and logging why once", async () => {
		const w = world();
		w.automations.ownerPut("typed", number({ source: "ops.queues.first().severity" }), 0);
		await w.tick();
		await w.tick();

		expect(await w.told()).toEqual([]);
		expect(w.automations.log().map((row) => row.reason)).toEqual(["type mismatch: expected Number, got Text"]);
	});

	it("keeps a source that cannot read or that reads automations, invalid and never firing", async () => {
		const w = world();
		const put = (id: string, over: Record<string, unknown>) => w.automations.ownerPut(id, number(over), 0).stored;
		const saved = [
			put("fine", {}),
			put("unknown", { source: "nothing.here" }),
			put("open", { source: "ops.queues.count(" }),
			put("self", { source: "automations.list.count()" }),
			put("hidden", { source: ";automations.list.count()" }),
		];
		await w.tick();
		await w.set(orders(900));

		expect(saved).toEqual([true, true, true, true, true]);
		expect(["fine", "unknown", "open", "self", "hidden"].map((id) => w.automations.invalidOf(id) === null)).toEqual(
			[true, false, false, false, false],
		);
		expect((await w.told()).length).toBe(1);
	});

	it("refuses a band on a boolean at the save", () => {
		const w = world();

		expect(w.automations.ownerPut("banded", number({ type: "boolean" }), 0).stored).toBe(false);
	});

	it("previews an unsaved source's value and type, its mismatch, and its issue", async () => {
		const w = world();
		const preview = async (over: Record<string, unknown>) => {
			const trigger = number(over).trigger;
			const answer = await previewAutomation(
				{
					event: async () => {
						throw new Error("no source here");
					},
					variablesNow: w.automations.variablesNow,
					placeholders: () => w.placeholders,
				},
				{ trigger, text: "now {value}" },
			);
			return { expression: answer.expression, filled: answer.filled };
		};

		expect(await preview({})).toEqual({ expression: { shown: "12", type: "Number" }, filled: "now 12" });
		expect((await preview({ source: "ops.queues.first().severity" })).expression).toEqual({
			shown: '"ok"',
			type: "Text",
			mismatch: true,
		});
		expect(await preview({ source: "ops.nothing" })).toEqual({
			expression: { issue: { start: 0, end: 11, message: expect.any(String) } },
			filled: "now unread",
		});
	});
});

describe("a trigger expression's read", () => {
	it("drops a value read for a source the owner has since edited, and reads the new one", async () => {
		let source = "old";
		const answers: Record<string, () => void> = {};
		const moved: string[][] = [];
		const held = () => ({ id: "a", incarnation: "i1", revision: 1, source, type: "number" as const });
		const inputs = createExpressionInputs({
			triggers: () => [held()],
			trigger: held,
			evaluate: ({ source: asked }) =>
				new Promise((resolve) => {
					answers[asked] = () => resolve({ value: asked === "old" ? 1 : 2 });
				}),
			changed: (keys) => moved.push(keys),
			now: () => 0,
		});

		inputs.refresh();
		source = "new";
		answers.old?.();
		await Promise.resolve();
		await Promise.resolve();
		const stale = inputs.value("a");
		answers.new?.();
		await inputs.settled();

		expect(stale).toEqual({ known: false, reason: "not read yet" });
		expect(inputs.value("a")).toEqual({ known: true, value: 2 });
		expect(moved).toEqual([["expression:a"]]);
	});
});

describe("the list builtins", () => {
	it("folds numbers and records by a field, passing over what is not a number", async () => {
		const w = world();

		expect(
			await Promise.all(
				[
					'ops.queues.max("backlog")',
					'ops.queues.min("backlog")',
					'ops.queues.sum("backlog")',
					'[3, "x", true, 1].max()',
					'[3, "x", true, 1].min()',
					'[3, "x", true, 1].sum()',
					'[].max("backlog")',
					"[].sum()",
					'ops.queues.any("name", "mail")',
					'ops.queues.any("name", "none")',
					'json(ops.queues.where("name", "mail"))',
				].map(w.run),
			),
		).toEqual([12, 3, 15, 3, 1, 4, null, 0, true, false, '[{"name":"mail","backlog":3,"severity":"ok"}]']);
	});
});
