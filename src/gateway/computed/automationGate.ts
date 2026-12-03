import { z } from "zod";
import type { AutomationTrigger } from "../../shared/schemasAutomation.js";

const HoldSchema = z.strictObject({
	/** Hold's first sequence. */
	seq: z.number().int().nonnegative(),
	at: z.number(),
	revision: z.number().int().positive(),
	epoch: z.string(),
});
export type Hold = z.infer<typeof HoldSchema>;

export const GateSchema = z.strictObject({
	/** Separates a revived id. */
	incarnation: z.string(),
	firedAt: z.number().optional(),
	/** Last attempted trigger. */
	heardAt: z.number().optional(),
	hold: HoldSchema.optional(),
});
export type Gate = z.infer<typeof GateSchema>;
export type Gates = Record<string, Gate>;

export interface GateSettings {
	holdMs: number;
	coolDownMs: number;
	quietMs: number;
}

/** Null means ungated. */
export const gateOf = (trigger: AutomationTrigger): GateSettings | null => {
	switch (trigger.kind) {
		case "event":
			return {
				holdMs: 0,
				coolDownMs: (trigger.coolDownSec ?? 0) * 1000,
				quietMs: (trigger.quietSec ?? 0) * 1000,
			};
		case "crossing":
		case "expression":
			return {
				holdMs: (trigger.holdSec ?? 0) * 1000,
				coolDownMs: trigger.coolDownSec * 1000,
				quietMs: (trigger.quietSec ?? 0) * 1000,
			};
		case "value":
			return { holdMs: 0, coolDownMs: trigger.coolDownSec * 1000, quietMs: 0 };
		case "time":
		case "interval":
			return null;
		default:
			return trigger satisfies never;
	}
};

export type GateVerdict = "pass" | "cooling" | "quiet";

const ownGate = (held: Gate | undefined, incarnation: string): Gate | undefined =>
	held?.incarnation === incarnation ? held : undefined;

/** Judges a trigger's gates. */
export function gate(
	settings: GateSettings,
	held: Gate | undefined,
	incarnation: string,
	at: number,
): { verdict: GateVerdict; next: Gate | undefined } {
	const own = ownGate(held, incarnation);
	const cooling = settings.coolDownMs > 0 && own?.firedAt !== undefined && at - own.firedAt < settings.coolDownMs;
	const quiet = settings.quietMs > 0 && own?.heardAt !== undefined && at - own.heardAt < settings.quietMs;
	// Quiet gates track attempts.
	const next = settings.quietMs > 0 ? { ...(own ?? { incarnation }), heardAt: at } : own;
	return { verdict: cooling ? "cooling" : quiet ? "quiet" : "pass", next };
}

/** Marks admission or delivery. */
export const fired = (
	settings: GateSettings,
	held: Gate | undefined,
	incarnation: string,
	at: number,
): Gate | undefined => {
	const own = ownGate(held, incarnation);
	return settings.coolDownMs > 0 ? { ...(own ?? { incarnation }), firedAt: at } : own;
};

/** Updates a crossing hold. */
export const holdAfter = (
	row: { seq: number; at: number; crossed: boolean },
	basis: { revision: number; epoch: string },
): Hold | undefined => (row.crossed ? { seq: row.seq, at: row.at, ...basis } : undefined);

/** Checks the hold baseline. */
export const holdStands = (hold: Hold | undefined, basis: { revision: number; epoch: string }): hold is Hold =>
	hold !== undefined && hold.revision === basis.revision && hold.epoch === basis.epoch;

/** Due time, or null. */
export const holdDue = (hold: Hold, holdMs: number, now: number): number | null =>
	now - hold.at >= holdMs ? hold.at + holdMs : null;

export const withHold = (held: Gate | undefined, incarnation: string, hold: Hold | undefined): Gate | undefined => {
	const own = ownGate(held, incarnation);
	if (hold) return { ...(own ?? { incarnation }), hold };
	if (!own) return undefined;
	const { hold: _ended, ...rest } = own;
	return rest.firedAt === undefined && rest.heardAt === undefined ? undefined : rest;
};

// skew:gate-state.
/** Keeps later fire time. */
export function gatesOf(
	stored: Record<string, unknown>,
	checkpoints: Readonly<Record<string, { incarnation: string; firedAt?: number | undefined }>>,
	runs: Readonly<Record<string, { incarnation: string; at: number }>>,
): { gates: Gates; converted: boolean } {
	const gates: Gates = {};
	for (const [id, row] of Object.entries(stored)) {
		const parsed = GateSchema.safeParse(row);
		if (parsed.success) gates[id] = parsed.data;
	}
	let converted = false;
	const older = [
		...Object.entries(checkpoints).flatMap(([id, held]) =>
			held.firedAt === undefined ? [] : [{ id, incarnation: held.incarnation, at: held.firedAt }],
		),
		...Object.entries(runs).map(([id, held]) => ({ id, ...held })),
	];
	for (const { id, incarnation, at } of older) {
		converted = true;
		const own = ownGate(gates[id], incarnation);
		if (own?.firedAt !== undefined && own.firedAt >= at) continue;
		gates[id] = { ...(own ?? { incarnation }), firedAt: at };
	}
	return { gates, converted };
}
