// Computed fields and automations, built as a pair, with the automation console handlers.

import { namesRead } from "../../shared/automation-fit.js";
import { type DurableStore, openDurable, type RestoreRepairs } from "../../shared/durable-store.js";
import {
	AUTOMATION_SERVES,
	type AutomationDeviceOffer,
	type AutomationNumberOffer,
} from "../../shared/schemasAutomation.js";
import type { ConsoleDescription } from "../../shared/schemasLiveConsole.js";
import { type AutomationPreviewDeps, previewAutomation } from "../computed/automationPreview.js";
import { scriptOps } from "../computed/automationScriptOps.js";
import { type Automations, type AutomationsDeps, createAutomations } from "../computed/automations.js";
import { type ComputedFields, type ComputedFieldsDeps, createComputedFields } from "../computed/computedFields.js";
import { createExpressionInputs, type ExpressionInputs } from "../computed/expressionInputs.js";
import type { AutomationConsoleHandlers } from "../console/consoleTypes.js";

/** Data dir files. */
export const AUTOMATION_STORES = [
	"computed-fields",
	"computed-state",
	"automations",
	"automation-state",
	"automation-function-key",
] as const;
export type AutomationStoreName = (typeof AUTOMATION_STORES)[number];

export interface AutomationPairDeps {
	dataDir: string;
	newIncarnation: () => string;
	now: () => number;
	input: ComputedFieldsDeps["input"];
	/** Runs before each drain. */
	beforeDrain?: () => void;
	/** What a trigger expression's value depends on beside its source. */
	expressionBasis?: () => string;
	/** Retries a restore's rewrite. */
	repairs: RestoreRepairs;
	automations: Omit<
		AutomationsDeps,
		| "records"
		| "state"
		| "repairs"
		| "fields"
		| "newIncarnation"
		| "now"
		| "functionKey"
		| "expression"
		| "expressionReadAt"
		| "onWritten"
	>;
	/** Tests inject faults here. */
	opened?: (name: AutomationStoreName, store: DurableStore) => void;
}

export interface AutomationPair {
	/** Caller starts it. */
	fields: ComputedFields;
	automations: Automations;
	/** Trigger expressions' reads, refreshed on the caller's tick. */
	expressions: ExpressionInputs;
}

const SENSOR_READS = new Map<string, boolean>();
const readsSensors = (source: string): boolean => {
	const known = SENSOR_READS.get(source);
	if (known !== undefined) return known;
	if (SENSOR_READS.size >= 1_024) SENSOR_READS.clear();
	const reads = namesRead(source).has("sensors");
	SENSOR_READS.set(source, reads);
	return reads;
};

/** Fields first; they read automations late. */
export function openAutomationPair(deps: AutomationPairDeps): AutomationPair {
	let automations: Automations | undefined;
	let fields: ComputedFields | undefined;
	const expressions = createExpressionInputs({
		triggers: () => automations?.expressionTriggers() ?? [],
		trigger: (id) => automations?.expressionTrigger(id) ?? null,
		evaluate: async (source) => {
			const placeholders = deps.automations.placeholders?.();
			return placeholders ? ((await placeholders.evaluate(source, {})) ?? null) : undefined;
		},
		// Only sensors read in a unit.
		basis: (source) => (deps.expressionBasis && readsSensors(source) ? deps.expressionBasis() : ""),
		changed: (keys) => fields?.inputsChanged(keys),
		problem: (id, reason) => automations?.noteExpression(id, reason),
		now: deps.now,
	});
	const open = <T>(name: AutomationStoreName, build: (store: DurableStore) => T): T =>
		openDurable(deps.dataDir, name, (store) => {
			deps.opened?.(name, store);
			return build(store);
		});
	const held = open("computed-fields", (records) =>
		open("computed-state", (state) =>
			createComputedFields({
				records,
				state,
				newIncarnation: deps.newIncarnation,
				now: deps.now,
				input: (ref) => (ref.source === "expression" ? expressions.input(ref) : deps.input(ref)),
				derived: () => automations?.derivedFields() ?? [],
				onCommit: () => {
					deps.beforeDrain?.();
					automations?.drain();
				},
			}),
		),
	);
	fields = held;
	// Opened alone; no shared quarantine.
	const functionKey = open("automation-function-key", (store) => store);
	const opened = open("automations", (records) =>
		open("automation-state", (state) =>
			createAutomations({
				...deps.automations,
				records,
				state,
				repairs: deps.repairs,
				fields: held,
				functionKey,
				newIncarnation: deps.newIncarnation,
				now: deps.now,
				expression: (id) => expressions.value(id),
				expressionReadAt: (id) => expressions.readAt(id),
				onWritten: () => expressions.refresh(),
			}),
		),
	);
	automations = opened;
	return { fields: held, automations: opened, expressions };
}

export interface AutomationStageDeps extends AutomationPairDeps {
	offers: () => { numbers: AutomationNumberOffer[]; devices: AutomationDeviceOffer[] };
	previewEvent: AutomationPreviewDeps["event"];
	/** Absent before the console is composed. */
	scriptVocabulary?: () => ConsoleDescription | undefined;
}

export interface AutomationStage extends AutomationPair {
	console: AutomationConsoleHandlers;
}

export function composeAutomations(deps: AutomationStageDeps): AutomationStage {
	const pair = openAutomationPair(deps);
	const { automations } = pair;
	const script = scriptOps({
		devices: () => deps.offers().devices.map((offer) => ({ id: offer.device, name: offer.name })),
		functions: () => automations.functionRows(),
		givenOf: (trigger) => automations.givenOf(trigger),
		vocabulary: () => deps.scriptVocabulary?.() ?? { builtins: [], entities: [] },
		stepIssues: (body, trigger) => automations.stepIssuesOf(body, trigger),
	});
	return {
		...pair,
		console: {
			list: () => ({ ...automations.listing(), serves: { ...AUTOMATION_SERVES, ...deps.offers() } }),
			put: (id, automation, base, confirmed) => automations.ownerPut(id, automation, base, confirmed),
			save: (op) => automations.saveOp(op),
			check: (op) => automations.checkOp(op),
			remove: (id, base) => automations.ownerRemove(id, base),
			preview: (request) =>
				previewAutomation(
					{
						event: deps.previewEvent,
						namesNow: (clocked) => automations.namesNow(clocked),
						placeholders: () => deps.automations.placeholders?.(),
						deviceName: deps.automations.actions?.deviceName,
					},
					request,
				),
			run: (id, callId) => automations.run(id, callId),
			scriptPrint: script.print,
			scriptParse: script.parse,
		},
	};
}
