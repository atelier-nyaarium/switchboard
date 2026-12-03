// A watched trigger's field.

import type { FieldRef } from "../../shared/expressions.js";
import type {
	AutomationTrigger,
	CrossingDirection,
	CrossingTrigger,
	ExpressionTrigger,
} from "../../shared/schemasAutomation.js";
import type { ComputedField } from "./computedFields.js";

/** No record id holds a colon. */
export const crossingFieldId = (automationId: string): string => `crossing:${automationId}`;
export const expressionFieldId = (automationId: string): string => `expression:${automationId}`;

interface Band {
	direction: CrossingDirection;
	threshold: number;
	deadZone: number;
}

/** The side that fires. */
const bandSide = (direction: CrossingDirection): "low" | "high" => (direction === "above" ? "high" : "low");

/** A one-sided band. */
const bandOver = (ref: FieldRef, band: Band, label: string): ComputedField => ({
	label,
	nodes: [
		{ kind: "field", ref },
		{
			kind: "band",
			input: 0,
			deadZone: band.deadZone,
			...(band.direction === "above" ? { high: band.threshold } : { low: band.threshold }),
		},
	],
});

export const crossingField = (trigger: CrossingTrigger): ComputedField =>
	bandOver({ source: "device", device: trigger.device, key: trigger.measure }, trigger, "Crossing");

export const expressionField = (automationId: string, trigger: ExpressionTrigger): ComputedField => {
	const ref: FieldRef = { source: "expression", id: automationId };
	return trigger.band
		? bandOver(ref, trigger.band, "Expression")
		: { label: "Expression", nodes: [{ kind: "field", ref }] };
};

export interface Watched {
	/** The field `drain` reads. */
	field: string;
	/** The firing value. */
	becomes: string | boolean;
	/** Null: stored field. */
	derived: ComputedField | null;
}

/** Null: event or clock. */
export function watchedOf(automationId: string, trigger: AutomationTrigger): Watched | null {
	switch (trigger.kind) {
		case "value":
			return { field: trigger.field, becomes: trigger.becomes, derived: null };
		case "crossing":
			return {
				field: crossingFieldId(automationId),
				becomes: bandSide(trigger.direction),
				derived: crossingField(trigger),
			};
		case "expression":
			return {
				field: expressionFieldId(automationId),
				becomes: trigger.band ? bandSide(trigger.band.direction) : true,
				derived: expressionField(automationId, trigger),
			};
		case "event":
		case "time":
		case "interval":
			return null;
		default:
			return trigger satisfies never;
	}
}
