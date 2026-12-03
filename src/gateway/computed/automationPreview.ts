// What an automation's editor is shown before a save.

import type { ConsoleOp } from "../../shared/console-protocol.js";
import {
	type AutomationTrigger,
	type ConsoleAutomationPreviewResult,
	type EventTrigger,
	type ExpressionTrigger,
	triggerVariablesOf,
	valueTypeOf,
} from "../../shared/schemasAutomation.js";
import { oneLine } from "../../shared/system-reminder.js";
import { toldMessage } from "./automationOutbox.js";
import { functionScopeOf, placeholderScope, placeholderVariables } from "./automationScope.js";
import type { AutomationPlaceholders } from "./automations.js";
import { triggerSourceIssue } from "./automationValidity.js";
import { conformed, typeNameOf, UNREADABLE } from "./expressionInputs.js";

type Variables = Parameters<AutomationPlaceholders["fill"]>[1];

export interface AutomationPreviewDeps {
	/** Throws what a put would refuse. */
	event: (trigger: EventTrigger) => Promise<{ preview: ConsoleAutomationPreviewResult; variables: Variables | null }>;
	/** Throws what a put would refuse. */
	variablesNow: (trigger: Exclude<AutomationTrigger, EventTrigger>) => Variables;
	placeholders: () => AutomationPlaceholders | undefined;
	deviceName?: (device: string) => string | null;
}

export type PreviewRequest = Omit<Extract<ConsoleOp, { kind: "automation_preview" }>, "kind">;

const VARIABLE_SHOWN_MAX = 200;
const NOT_BOOLEAN = "the newest event makes it neither true nor false";
const ISSUE_MAX = 200;

type Judged = NonNullable<ConsoleAutomationPreviewResult["condition"]>;

const shownOf = (held: Variables[string]): string => {
	const text = held.shown ?? (typeof held.value === "object" ? "a record" : String(held.value ?? "none"));
	return oneLine(text).slice(0, VARIABLE_SHOWN_MAX);
};

/** Reads an unsaved source. */
async function readNow(
	deps: AutomationPreviewDeps,
	trigger: ExpressionTrigger,
): Promise<{ variables: Variables; answer: NonNullable<ConsoleAutomationPreviewResult["expression"]> }> {
	const threshold: Variables = trigger.band ? { threshold: { value: trigger.band.threshold } } : {};
	const unread: Variables = { value: { value: null, shown: "unread" }, ...threshold };
	const placeholders = deps.placeholders();
	if (!placeholders) return { variables: unread, answer: {} };
	const refused = (issue: { start: number; end: number; message: string }) => ({
		variables: unread,
		answer: { issue: { ...issue, message: oneLine(issue.message).slice(0, ISSUE_MAX) } },
	});
	const found = triggerSourceIssue(placeholders, trigger.source);
	if (found) return refused(found);
	const got = await placeholders.evaluate(trigger.source, {});
	if (got === null) return refused({ start: 0, end: trigger.source.length, message: UNREADABLE });
	const shown = oneLine(
		typeof got.value === "string" ? JSON.stringify(got.value) : (JSON.stringify(got.value) ?? "none"),
	);
	const value = conformed(trigger.type, got);
	return {
		variables: { value: { value: got.value, shown: shown.slice(0, VARIABLE_SHOWN_MAX) }, ...threshold },
		answer: {
			shown: shown.slice(0, VARIABLE_SHOWN_MAX),
			type: typeNameOf(got.value),
			...(value.known ? {} : { mismatch: true }),
		},
	};
}

export async function previewAutomation(
	deps: AutomationPreviewDeps,
	{ trigger, text, params = [], args, condition, variables = [] }: PreviewRequest,
): Promise<ConsoleAutomationPreviewResult> {
	const seen = trigger.kind === "event" ? await deps.event(trigger) : null;
	const read = trigger.kind === "expression" ? await readNow(deps, trigger) : null;
	const triggerVariables = seen
		? seen.variables
		: read
			? read.variables
			: deps.variablesNow(trigger as Exclude<AutomationTrigger, EventTrigger>);
	const preview = {
		...(seen?.preview ?? { matched: 0, of: 0, matches: [] }),
		...(read ? { expression: read.answer } : {}),
	};
	const paramNames = functionScopeOf(params, args, deps.deviceName);
	const listed = triggerVariablesOf(trigger)
		.flatMap((name) => {
			const held = triggerVariables?.[name];
			return held ? [{ name, shown: shownOf(held), type: valueTypeOf(held.value) }] : [{ name }];
		})
		.concat(
			params.map((param) =>
				paramNames[param.name]
					? {
							name: param.name,
							shown: shownOf(paramNames[param.name]),
							type: valueTypeOf(paramNames[param.name]?.value),
						}
					: { name: param.name },
			),
		);
	const placeholders = deps.placeholders();
	const scope = placeholderVariables(triggerVariablesOf(trigger), params);

	/** Save's issue, else an event value's warning. */
	const judge = async (source: string): Promise<Judged> => {
		if (!placeholders) return {};
		const found = placeholders.expression(source, [...scope, ...variables]);
		if (found) return { issue: { ...found, message: oneLine(found.message).slice(0, ISSUE_MAX) } };
		// Variables shadow the scope's.
		const readsVariable =
			placeholders.expression(
				source,
				scope.filter((name) => !variables.includes(name)),
			) !== null;
		if (readsVariable || !seen || !triggerVariables?.event) return {};
		const value = await placeholders.evaluate(
			source,
			placeholderScope(triggerVariables, params, args, deps.deviceName),
		);
		return value !== null && typeof value.value !== "boolean" ? { warning: NOT_BOOLEAN } : {};
	};

	const judged = condition === undefined ? {} : { condition: await judge(condition) };
	if (text === undefined) return { ...preview, variables: listed, ...judged };
	const scopeVariables = [...scope, ...variables];
	const found = placeholders?.issue(text, scopeVariables) ?? null;
	const placeholder = found ? { ...found, message: oneLine(found.message).slice(0, ISSUE_MAX) } : null;
	if (!placeholders || placeholder) {
		return { ...preview, variables: listed, ...judged, ...(placeholder ? { placeholder } : {}) };
	}
	// Variables shadow the scope's.
	const readsVariable =
		placeholders.issue(
			text,
			scope.filter((name) => !variables.includes(name)),
		) !== null;
	if (readsVariable) return { ...preview, variables: listed, ...judged };
	const filled = await placeholders.fill(text, placeholderScope(triggerVariables, params, args, deps.deviceName));
	return { ...preview, variables: listed, ...judged, filled: toldMessage(filled.text) };
}
