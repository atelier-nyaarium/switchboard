// An automation's sentence, and the names its trigger reads.

import type { Automation, CrossingTrigger, ExpressionTrigger, ValueTrigger } from "../../shared/schemasAutomation.js";
import { oneLine } from "../../shared/system-reminder.js";
import type { OwnerRecord } from "../ownerRecords.js";
import { clockSentence, isClock } from "./automationClock.js";
import type { FireNames } from "./automationFires.js";
import type { AutomationsDeps } from "./automations.js";
import { watchedOf } from "./crossingBand.js";

/** A device number, in words. */
export interface WatchedReading {
	/** The device's name, then the measure's. */
	label: string;
	device: string;
	measure: string;
	shown: (value: number) => string;
	/** In the owner's unit. */
	inUnit: (value: number) => number;
	/** Null while unread. */
	now: () => number | null;
}

export type WordsDeps = Pick<AutomationsDeps, "fields" | "reading" | "eventSentence" | "expression">;

export const fieldsOf = (names: FireNames): Record<string, string> =>
	Object.fromEntries(
		Object.entries(names).flatMap(([name, held]) => {
			const shown = held.shown ?? (typeof held.value === "string" ? held.value : undefined);
			return shown === undefined ? [] : [[name, shown]];
		}),
	);

const SOURCE_SHOWN_MAX = 60;
const sourceShown = (source: string): string => {
	const line = oneLine(source);
	return line.length > SOURCE_SHOWN_MAX ? `${line.slice(0, SOURCE_SHOWN_MAX - 3)}...` : line;
};

export function createAutomationWords(deps: WordsDeps) {
	/** A trigger's subject. */
	const subjectOf = (trigger: ValueTrigger | CrossingTrigger | ExpressionTrigger): string => {
		switch (trigger.kind) {
			case "value":
				return deps.fields.get(trigger.field)?.body.label ?? trigger.field;
			case "crossing":
				return deps.reading?.(trigger.device, trigger.measure)?.label ?? `${trigger.device} ${trigger.measure}`;
			case "expression":
				return sourceShown(trigger.source);
			default:
				return trigger satisfies never;
		}
	};

	/** What the row and its events are called. */
	const sentenceOf = (body: Automation): string => {
		if (body.label) return body.label;
		const { trigger } = body;
		switch (trigger.kind) {
			case "event":
				return deps.eventSentence?.(trigger) ?? `${trigger.source} event`;
			case "crossing": {
				const reading = deps.reading?.(trigger.device, trigger.measure);
				const threshold = reading?.shown(trigger.threshold) ?? trigger.threshold;
				return `${subjectOf(trigger)} goes ${trigger.direction} ${threshold}`;
			}
			case "expression":
				return trigger.band
					? `${subjectOf(trigger)} goes ${trigger.band.direction} ${trigger.band.threshold}`
					: `${subjectOf(trigger)} becomes true`;
			case "value":
				return `${subjectOf(trigger)} becomes ${String(trigger.becomes)}`;
			case "time":
			case "interval":
				return clockSentence(trigger);
			default:
				return trigger satisfies never;
		}
	};

	/** The field a trigger watches, and the value that fires it. */
	const watched = (record: OwnerRecord<Automation>) => {
		const { trigger } = record.body;
		const found = watchedOf(record.id, trigger);
		if (!found || trigger.kind === "event" || isClock(trigger)) return null;
		return { field: found.field, becomes: found.becomes, label: subjectOf(trigger) };
	};

	/** Value, never a side. */
	const expressionNames = (id: string | null, trigger: ExpressionTrigger): FireNames => {
		const read = id === null ? undefined : deps.expression?.(id);
		return {
			value: read?.known ? { value: read.value, shown: String(read.value) } : { value: null, shown: "unread" },
			...(trigger.band ? { threshold: { value: trigger.band.threshold } } : {}),
		};
	};

	/** Names a fired trigger read. */
	const namesOf = (record: OwnerRecord<Automation>, value: string | number | boolean, label: string): FireNames => {
		const { trigger } = record.body;
		const plain: FireNames = { value: { value }, field: { value: label } };
		switch (trigger.kind) {
			case "expression":
				return expressionNames(record.id, trigger);
			case "crossing": {
				const names = crossingNames(trigger);
				return Object.keys(names).length > 0 ? names : plain;
			}
			case "value":
			case "event":
			case "time":
			case "interval":
				return plain;
			default:
				return trigger satisfies never;
		}
	};

	/** Empty when no sensor reads it. */
	const crossingNames = (trigger: CrossingTrigger): FireNames => {
		const reading = deps.reading?.(trigger.device, trigger.measure);
		if (!reading) return {};
		const now = reading.now();
		return {
			reading:
				now === null
					? { value: null, shown: "unread" }
					: { value: reading.inUnit(now), shown: reading.shown(now) },
			device: { value: reading.device },
			measure: { value: reading.measure },
			threshold: { value: reading.inUnit(trigger.threshold), shown: reading.shown(trigger.threshold) },
		};
	};

	return { sentenceOf, watched, namesOf, crossingNames, expressionNames };
}
