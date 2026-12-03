// Expressions as field inputs.

import { type FieldRef, known, refKey, unknown, type Value } from "../../shared/expressions.js";
import type { ExpressionType } from "../../shared/schemasAutomation.js";
import { fireAndForget } from "../fireAndForget.js";
import type { FieldInput } from "./computedFields.js";

export interface ExpressionTriggerRead {
	id: string;
	incarnation: string;
	revision: number;
	source: string;
	type: ExpressionType;
}

export interface ExpressionInputsDeps {
	/** Armed expression triggers. */
	triggers: () => readonly ExpressionTriggerRead[];
	/** One of them, or null. */
	trigger: (id: string) => ExpressionTriggerRead | null;
	/** Null: failed. Undefined: no evaluator. */
	evaluate: (source: string) => Promise<{ value: unknown } | null | undefined>;
	/** What else a source's value depends on; blank for nothing. */
	basis?: (source: string) => string;
	/** Field keys that moved. */
	changed: (keys: string[]) => void;
	/** The problem, or null. */
	problem?: (id: string, reason: string | null) => void;
	now: () => number;
}

export const NOT_READ = "not read yet";
export const UNREADABLE = "its expression could not be read";
export const NOT_FINITE = "not a finite number";
export const UNIT_CHANGED = "its numbers are read in another unit: check its threshold";

const TYPE_NAMES: Readonly<Record<ExpressionType, string>> = { boolean: "Boolean", number: "Number" };

/** An editor's type name. */
export const typeNameOf = (value: unknown): string => {
	if (typeof value === "number") return "Number";
	if (typeof value === "boolean") return "Boolean";
	if (typeof value === "string") return "Text";
	if (value === null || value === undefined) return "Nothing";
	return Array.isArray(value) ? "List" : "Record";
};

export const typeMismatch = (type: ExpressionType, value: unknown): string =>
	`type mismatch: expected ${TYPE_NAMES[type]}, got ${typeNameOf(value)}`;

/** Typed as declared. */
export const conformed = (type: ExpressionType, read: { value: unknown } | null): Value => {
	if (read === null) return unknown(UNREADABLE);
	const { value } = read;
	if (type === "number" && typeof value === "number" && !Number.isFinite(value)) return unknown(NOT_FINITE);
	const fits = type === "number" ? typeof value === "number" : typeof value === "boolean";
	return fits ? known(value as number | boolean) : unknown(typeMismatch(type, value));
};

const refOf = (id: string): FieldRef => ({ source: "expression", id });

export function createExpressionInputs(deps: ExpressionInputsDeps) {
	const held = new Map<string, { version: string; basis: string; value: Value; began: number }>();
	const basisOf = (trigger: ExpressionTriggerRead): string => deps.basis?.(trigger.source) ?? "";
	const versionOf = (trigger: ExpressionTriggerRead): string =>
		`${basisOf(trigger)}:${trigger.incarnation}:${trigger.revision}:${trigger.type}:${trigger.source}`;
	/** One read per id. */
	const reading = new Map<string, { again: boolean }>();
	const flights = new Set<Promise<void>>();
	let stopped = false;

	const sameValue = (a: Value, b: Value): boolean =>
		a.known ? b.known && a.value === b.value : !b.known && a.reason === b.reason;

	async function read(id: string): Promise<void> {
		const flight = { again: false };
		reading.set(id, flight);
		try {
			do {
				flight.again = false;
				const trigger = deps.trigger(id);
				if (!trigger) {
					held.delete(id);
					return;
				}
				const version = versionOf(trigger);
				const basis = basisOf(trigger);
				const began = deps.now();
				const got = await deps.evaluate(trigger.source).catch(() => null);
				if (stopped || got === undefined) return;
				const value = conformed(trigger.type, got);
				const now = deps.trigger(id);
				if (!now || versionOf(now) !== version) {
					// Edited: read again.
					flight.again = true;
					continue;
				}
				const before = held.get(id);
				held.set(id, { version, basis, value, began });
				if (before?.version === version && sameValue(before.value, value)) continue;
				const rebased = before !== undefined && before.basis !== "" && basis !== "" && before.basis !== basis;
				deps.problem?.(id, value.known ? (rebased ? UNIT_CHANGED : null) : value.reason);
				deps.changed([refKey(refOf(id))]);
			} while (flight.again && !stopped);
		} finally {
			reading.delete(id);
		}
	}

	return {
		/** An expression ref's input. */
		input(ref: Extract<FieldRef, { source: "expression" }>): FieldInput | null {
			const trigger = deps.trigger(ref.id);
			if (!trigger) return null;
			const cached = held.get(ref.id);
			return {
				type: trigger.type === "number" ? { type: "number", integral: false } : { type: "boolean" },
				value: cached?.version === versionOf(trigger) ? cached.value : unknown(NOT_READ),
				basis: `${basisOf(trigger)}:${trigger.type}:${trigger.source}`,
			};
		},
		/** The last value read. */
		value: (id: string): Value => {
			const trigger = deps.trigger(id);
			const cached = held.get(id);
			return trigger && cached?.version === versionOf(trigger) ? cached.value : unknown(NOT_READ);
		},
		/** When the value held was asked for; null before any. */
		readAt: (id: string): number | null => {
			const trigger = deps.trigger(id);
			const cached = held.get(id);
			return trigger && cached?.version === versionOf(trigger) ? cached.began : null;
		},
		/** Field keys of the values held, to send again each tick. */
		keys: (): string[] => [...held.keys()].map((id) => refKey(refOf(id))),
		/** Reads each armed trigger. */
		refresh(): void {
			if (stopped) return;
			const live = new Set(deps.triggers().map((trigger) => trigger.id));
			for (const id of held.keys()) if (!live.has(id)) held.delete(id);
			for (const id of live) {
				const flight = reading.get(id);
				if (flight) {
					flight.again = true;
					continue;
				}
				const started = read(id);
				flights.add(started);
				fireAndForget(
					"trigger expression read",
					started.finally(() => flights.delete(started)),
				);
			}
		},
		async settled(): Promise<void> {
			while (flights.size > 0) await Promise.all([...flights]);
		},
		async stop(): Promise<void> {
			stopped = true;
			await Promise.all([...flights]);
		},
	};
}

export type ExpressionInputs = ReturnType<typeof createExpressionInputs>;
