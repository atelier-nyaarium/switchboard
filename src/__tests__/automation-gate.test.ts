import fs from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { fired, type Gate, gate } from "../gateway/computed/automationGate.js";
import { AutomationTriggerSchema } from "../shared/schemasAutomation.js";

interface Vectors {
	sequences: { name: string; coolDownSec: number; quietSec: number; triggers: number[]; verdicts: string[] }[];
	bounds: { coolDownSec: number; quietSec: number; fits: boolean }[];
}
const VECTORS: Vectors = JSON.parse(
	fs.readFileSync(path.join(import.meta.dirname, "../../tests/fixtures/automation-gate/vectors.json"), "utf8"),
);

describe("the gate", () => {
	it.each(VECTORS.sequences)("$name", ({ coolDownSec, quietSec, triggers, verdicts }) => {
		const settings = { holdMs: 0, coolDownMs: coolDownSec * 1000, quietMs: quietSec * 1000 };
		let held: Gate | undefined;
		const judged = triggers.map((at) => {
			const { verdict, next } = gate(settings, held, "a1", at * 1000);
			held = verdict === "pass" ? fired(settings, next, "a1", at * 1000) : next;
			return verdict;
		});

		expect(judged).toEqual(verdicts);
	});

	it("starts afresh for a revived id", () => {
		const settings = { holdMs: 0, coolDownMs: 60_000, quietMs: 0 };
		const first = fired(settings, undefined, "a1", 0);

		expect([gate(settings, first, "a1", 1_000).verdict, gate(settings, first, "a2", 1_000).verdict]).toEqual([
			"cooling",
			"pass",
		]);
	});

	it.each(VECTORS.bounds)("takes a quiet period of $quietSec under a cool-down of $coolDownSec: $fits", (bound) => {
		const { fits, ...times } = bound;
		const trigger = { kind: "event", source: "github", conditions: [], ...times };

		expect(AutomationTriggerSchema.safeParse(trigger).success).toBe(fits);
	});
});
