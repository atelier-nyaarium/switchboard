// One automation: a trigger and what it does.

import { z } from "zod";
import { FUNCTION_STATEMENT_KINDS, RUN_FRAMES_MAX, STEP_KINDS, STEP_PATH_RE, walked } from "./automation-walk.js";
import { TemperatureUnitSchema } from "./schemasAssistant.js";
import {
	AssistantRuleConditionSchema,
	canonicalConditions,
	RULE_ID_RE,
	RULE_OPERATORS,
} from "./schemasAssistantRules.js";
import { DeviceVerbSchema } from "./schemasDevices.js";
import {
	FUNCTION_PARAM_TYPES,
	FUNCTION_STEPS_TOTAL_MAX,
	FUNCTIONS_MAX,
	type FunctionParamType,
	FunctionSchema,
	PARAM_NAME_RE,
	RUN_BRANCHES_MAX,
	STEP_TEXT_MAX,
} from "./schemasFunction.js";
import { MCP_TOOL_NAME_MAX, McpArgsSchema, McpIdSchema } from "./schemasMcp.js";
import { ASSISTANT_RULE_CONDITIONS_MAX, CONDITION_VALUES_MAX } from "./wire-vocabulary.js";

export const AUTOMATIONS_MAX = 256;
export const AUTOMATION_ACTIONS_MAX = 256;
export const AUTOMATION_MESSAGE_MAX = 1_000;
const IFTTT_VALUE_MAX = 500;
const IFTTT_EVENT_MAX = 80;
/** A `word` parameter. */
export const ACTION_WORD_RE = /^[A-Za-z0-9_-]+$/;
/** A week. */
export const AUTOMATION_INTERVAL_MAX_MIN = 10_080;
export const AUTOMATION_COOL_DOWN_MAX_SEC = 86_400;
export const AUTOMATION_HOLD_MAX_SEC = 86_400;
export const QUIET_OVER_COOL_DOWN = "the quiet period can't be higher than the cool-down";
const gateSec = (max: number) => z.number().int().min(0).max(max).optional();
const quietFits = (trigger: { coolDownSec?: number | undefined; quietSec?: number | undefined }): boolean =>
	(trigger.quietSec ?? 0) <= (trigger.coolDownSec ?? 0);
/** Per-step window, minutes. */
export const RETRY_FOR_MIN_DEFAULT = 10;
export const RETRY_FOR_MIN_MIN = 1;
export const RETRY_FOR_MIN_MAX = 60;
/** Record label limit. */
export const AUTOMATION_LABEL_MAX = 80;

/** Number in the stored unit. */
export const FunctionArgSchema = z.union([z.string().max(STEP_TEXT_MAX), z.number().finite()]);
export type FunctionArg = z.infer<typeof FunctionArgSchema>;
export const FunctionArgsSchema = z.record(z.string().regex(PARAM_NAME_RE), FunctionArgSchema);
export type FunctionArgs = z.infer<typeof FunctionArgsSchema>;

export const SOURCE_ID_RE = /^[a-z0-9][a-z0-9-]{0,63}$/;

export const TELL_WHEN = ["now", "quietly"] as const;
export type TellWhen = (typeof TELL_WHEN)[number];

export const CROSSING_DIRECTIONS = ["above", "below"] as const;
export type CrossingDirection = (typeof CROSSING_DIRECTIONS)[number];

export const EXPRESSION_TYPES = ["boolean", "number"] as const;
export type ExpressionType = (typeof EXPRESSION_TYPES)[number];
export const TRIGGER_SOURCE_MAX = 1_000;
export const BAND_NEEDS_NUMBER = "a number has a band, and only a number";
const bandFits = (trigger: { type: ExpressionType; band?: unknown }): boolean =>
	(trigger.type === "number") === (trigger.band !== undefined);

export const AutomationConditionSchema = z
	.strictObject(AssistantRuleConditionSchema.shape)
	.meta({ id: "AutomationCondition" });

export const AutomationTriggerSchema = z
	.discriminatedUnion("kind", [
		/** Every condition holds; none takes every event. */
		z
			.strictObject({
				kind: z.literal("event"),
				source: z.string().regex(SOURCE_ID_RE),
				conditions: z.array(AutomationConditionSchema).max(ASSISTANT_RULE_CONDITIONS_MAX),
				/** From a run's admission; absent is none. */
				coolDownSec: z.number().int().min(0).max(AUTOMATION_COOL_DOWN_MAX_SEC).optional(),
				/** Time since last trigger. */
				quietSec: gateSec(AUTOMATION_COOL_DOWN_MAX_SEC),
			})
			.refine(quietFits, { message: QUIET_OVER_COOL_DOWN, path: ["quietSec"] }),
		/** A choice or boolean field becomes a value. */
		z.strictObject({
			kind: z.literal("value"),
			field: z.string().regex(RULE_ID_RE),
			becomes: z.union([z.string().min(1).max(256), z.boolean()]),
			coolDownSec: z.number().int().min(0).max(AUTOMATION_COOL_DOWN_MAX_SEC),
		}),
		/** A device's number crosses a threshold. */
		z
			.strictObject({
				kind: z.literal("crossing"),
				device: z.string().min(1).max(64),
				measure: z.string().min(1).max(64),
				direction: z.enum(CROSSING_DIRECTIONS),
				threshold: z.number(),
				/** Clears this far back. */
				deadZone: z.number().nonnegative(),
				coolDownSec: z.number().int().min(0).max(AUTOMATION_COOL_DOWN_MAX_SEC),
				/** Hold time past threshold. */
				holdSec: gateSec(AUTOMATION_HOLD_MAX_SEC),
				quietSec: gateSec(AUTOMATION_COOL_DOWN_MAX_SEC),
			})
			.refine(quietFits, { message: QUIET_OVER_COOL_DOWN, path: ["quietSec"] }),
		/** A typed expression's value. */
		z
			.strictObject({
				kind: z.literal("expression"),
				/** One console expression. */
				source: z.string().min(1).max(TRIGGER_SOURCE_MAX),
				type: z.enum(EXPRESSION_TYPES),
				/** A number's threshold. */
				band: z
					.strictObject({
						direction: z.enum(CROSSING_DIRECTIONS),
						threshold: z.number(),
						deadZone: z.number().nonnegative(),
					})
					.meta({ id: "ExpressionBand" })
					.optional(),
				coolDownSec: z.number().int().min(0).max(AUTOMATION_COOL_DOWN_MAX_SEC),
				holdSec: gateSec(AUTOMATION_HOLD_MAX_SEC),
				quietSec: gateSec(AUTOMATION_COOL_DOWN_MAX_SEC),
				/** Its sensors' unit; the Gateway's write. */
				unit: TemperatureUnitSchema.optional(),
			})
			.refine(quietFits, { message: QUIET_OVER_COOL_DOWN, path: ["quietSec"] })
			.refine(bandFits, { message: BAND_NEEDS_NUMBER, path: ["band"] }),
		/** A local time on its weekdays. */
		z.strictObject({
			kind: z.literal("time"),
			/** HH:MM, read in `zone`. */
			time: z.string().regex(/^\d{2}:\d{2}$/),
			/** ISO weekdays; Monday is 1. */
			weekdays: z.array(z.number().int().min(1).max(7)).min(1).max(7),
			zone: z.string().min(1).max(64),
		}),
		/** Counted from when it last came round. */
		z.strictObject({
			kind: z.literal("interval"),
			everyMin: z.number().int().min(1).max(AUTOMATION_INTERVAL_MAX_MIN),
		}),
	])
	.meta({ id: "AutomationTrigger" });

export type AutomationCondition = z.infer<typeof AutomationConditionSchema>;
export type AutomationTrigger = z.infer<typeof AutomationTriggerSchema>;
export type EventTrigger = Extract<AutomationTrigger, { kind: "event" }>;
export type ValueTrigger = Extract<AutomationTrigger, { kind: "value" }>;
export type CrossingTrigger = Extract<AutomationTrigger, { kind: "crossing" }>;
export type ExpressionTrigger = Extract<AutomationTrigger, { kind: "expression" }>;
export type ClockTrigger = Extract<AutomationTrigger, { kind: "time" | "interval" }>;

export const AutomationActionSchema = z
	.discriminatedUnion("kind", [
		/** Now wakes; quietly waits in the inbox. */
		z.strictObject({
			kind: z.literal("tell_assistant"),
			when: z.enum(TELL_WHEN),
			/** Text with `{expression}` placeholders. */
			message: z.string().min(1).max(AUTOMATION_MESSAGE_MAX).optional(),
		}),
		/** Gateway settable device. */
		z.strictObject({ kind: z.literal("device_set"), device: z.string().min(1).max(64), verb: DeviceVerbSchema }),
		/** Its own shape, so tightening the live request leaves a stored row readable. */
		z.strictObject({
			kind: z.literal("ifttt_trigger"),
			event: z.string().min(1).max(IFTTT_EVENT_MAX).regex(ACTION_WORD_RE),
			value1: z.string().max(IFTTT_VALUE_MAX).optional(),
			value2: z.string().max(IFTTT_VALUE_MAX).optional(),
			value3: z.string().max(IFTTT_VALUE_MAX).optional(),
		}),
		z.strictObject({
			kind: z.literal("mcp_call"),
			connection: McpIdSchema,
			tool: z.string().min(1).max(MCP_TOOL_NAME_MAX),
			/** A record expression as written; the record once read. */
			args: z.union([z.string().max(STEP_TEXT_MAX), McpArgsSchema]).optional(),
		}),
		/** Function pointer, not effect. */
		z.strictObject({
			kind: z.literal("run_function"),
			function: z.string().regex(RULE_ID_RE),
			/** Keyed by parameter name. */
			args: FunctionArgsSchema.optional(),
		}),
	])
	.meta({ id: "AutomationAction" });

export type AutomationAction = z.infer<typeof AutomationActionSchema>;
export type AutomationActionKind = AutomationAction["kind"];

/** How a parameter is filled in. */
export const ACTION_PARAM_KINDS = [
	"text",
	"word",
	"device",
	"choice",
	"function",
	"args",
	"connection",
	"tool",
	"record",
] as const;
export type ActionParamKind = (typeof ACTION_PARAM_KINDS)[number];

export interface AutomationActionParam {
	/** The action's own key. */
	name: string;
	label: string;
	kind: ActionParamKind;
	/** A text's or a word's longest. */
	max?: number;
	/** A text that takes several lines. */
	lines?: boolean;
	optional?: boolean;
	options?: readonly { value: string; label: string }[];
}

export interface AutomationActionRow {
	label: string;
	/** Where its effect happens. */
	runs: "assistant" | "gateway";
	/** A save adding one is confirmed. */
	confirm: boolean;
	/** Needs the assistant's home. */
	home: boolean;
	/** In the order an editor draws them. */
	params: readonly AutomationActionParam[];
	/** Result type under `as`. */
	gives?: FunctionParamType | "json";
	/** The doing method a script names. */
	doing: { entity: string; method: string };
}

const optionsOf = (values: readonly string[]) =>
	values.map((value) => ({ value, label: value.replace(/^./, (first) => first.toUpperCase()) }));

const iftttValue = (at: number): AutomationActionParam => ({
	name: `value${at}`,
	label: `Value ${at}`,
	kind: "text",
	max: IFTTT_VALUE_MAX,
	optional: true,
});

/** Every action an automation can run. */
export const AUTOMATION_ACTIONS = {
	tell_assistant: {
		label: "Tell the assistant",
		runs: "assistant",
		confirm: false,
		home: true,
		doing: { entity: "assistant", method: "tell" },
		params: [
			{ name: "when", label: "When", kind: "choice", options: optionsOf(TELL_WHEN) },
			{
				name: "message",
				label: "Message",
				kind: "text",
				max: AUTOMATION_MESSAGE_MAX,
				lines: true,
				optional: true,
			},
		],
	},
	device_set: {
		label: "Set device",
		runs: "gateway",
		confirm: false,
		home: false,
		doing: { entity: "devices", method: "set" },
		params: [
			{ name: "device", label: "Device", kind: "device" },
			{ name: "verb", label: "Set", kind: "choice", options: optionsOf(DeviceVerbSchema.options) },
		],
	},
	ifttt_trigger: {
		label: "Send to IFTTT",
		runs: "gateway",
		confirm: true,
		home: true,
		doing: { entity: "ifttt", method: "trigger" },
		params: [
			{ name: "event", label: "Event name", kind: "word", max: IFTTT_EVENT_MAX },
			iftttValue(1),
			iftttValue(2),
			iftttValue(3),
		],
	},
	mcp_call: {
		label: "Call MCP tool",
		runs: "gateway",
		confirm: true,
		home: false,
		doing: { entity: "mcp", method: "call" },
		gives: "json",
		params: [
			{ name: "connection", label: "Connection", kind: "connection" },
			{ name: "tool", label: "Tool", kind: "tool", max: MCP_TOOL_NAME_MAX },
			{ name: "args", label: "Arguments", kind: "record", optional: true },
		],
	},
	run_function: {
		label: "Run function",
		runs: "gateway",
		// Its steps carry their own.
		confirm: false,
		home: false,
		doing: { entity: "functions", method: "run" },
		params: [
			{ name: "function", label: "Function", kind: "function" },
			{ name: "args", label: "Arguments", kind: "args", optional: true },
		],
	},
} as const satisfies Record<AutomationActionKind, AutomationActionRow>;

/** Text values by parameter. */
export const actionTexts = (action: AutomationAction): { param: string; text: string }[] =>
	AUTOMATION_ACTIONS[action.kind].params.flatMap((param) => {
		const held = param.kind === "text" ? (action as Record<string, unknown>)[param.name] : undefined;
		return typeof held === "string" ? [{ param: param.name, text: held }] : [];
	});

export type AutomationTriggerKind = AutomationTrigger["kind"];

/** Trigger placeholder variable. */
export interface AutomationTriggerVariable {
	name: string;
	/** As an editor lists it. */
	description: string;
}

const TIME_VARIABLES = [{ name: "time", description: "The time it fired" }];

export const AUTOMATION_TRIGGERS = {
	event: {
		variables: [
			{ name: "event", description: "The event; its fields by name" },
			{ name: "source", description: "The source's name" },
		],
	},
	value: {
		variables: [
			{ name: "value", description: "The value it became" },
			{ name: "field", description: "The field's name" },
		],
	},
	crossing: {
		variables: [
			{ name: "reading", description: "The reading now" },
			{ name: "device", description: "The device's name" },
			{ name: "measure", description: "What it measures" },
			{ name: "threshold", description: "The threshold" },
		],
	},
	expression: {
		variables: [
			{ name: "value", description: "The expression's value" },
			{ name: "threshold", description: "A number's threshold" },
		],
	},
	time: { variables: TIME_VARIABLES },
	interval: { variables: TIME_VARIABLES },
} as const satisfies Record<AutomationTriggerKind, { variables: readonly AutomationTriggerVariable[] }>;

const triggerVariables = (kind: AutomationTriggerKind): readonly string[] =>
	AUTOMATION_TRIGGERS[kind].variables.map((held) => held.name);

/** Trigger placeholder variables. */
export const AUTOMATION_TRIGGER_VARIABLES: Readonly<Record<AutomationTriggerKind, readonly string[]>> = {
	event: triggerVariables("event"),
	value: triggerVariables("value"),
	crossing: triggerVariables("crossing"),
	expression: triggerVariables("expression"),
	time: triggerVariables("time"),
	interval: triggerVariables("interval"),
};

/** A trigger's variables, no boolean threshold. */
export const triggerVariablesOf = (trigger: AutomationTrigger): readonly string[] =>
	trigger.kind === "expression" && !trigger.band
		? AUTOMATION_TRIGGER_VARIABLES.expression.filter((name) => name !== "threshold")
		: AUTOMATION_TRIGGER_VARIABLES[trigger.kind];

/** A filled message's bound. */
export const TELL_FILLED_MAX = 8_192;

/** An action as a step read it: a tell's message filled. */
export const ResolvedActionSchema = z.union([
	z.strictObject({
		kind: z.literal("tell_assistant"),
		when: z.enum(TELL_WHEN),
		message: z.string().min(1).max(TELL_FILLED_MAX).optional(),
	}),
	AutomationActionSchema,
]);

export const AutomationSchema = z
	.strictObject({
		/** Replaces the row's sentence; a sealed payload holds null. */
		label: z.string().min(1).max(AUTOMATION_LABEL_MAX).nullish(),
		enabled: z.boolean(),
		trigger: AutomationTriggerSchema,
		actions: walked(z.array(AutomationActionSchema).min(1).max(AUTOMATION_ACTIONS_MAX)),
		/** Absent uses retry default. */
		retryForMin: z.number().int().min(RETRY_FOR_MIN_MIN).max(RETRY_FOR_MIN_MAX).optional(),
	})
	.meta({ id: "Automation" });

/** Parsed: `actions` opens only through the walk. */
export type Automation = z.output<typeof AutomationSchema>;
/** What a writer builds, then parses. */
export type AutomationInput = z.input<typeof AutomationSchema>;

/** Now outranks quietly. */
export function tellWhenOf(actions: readonly AutomationAction[]): TellWhen | null {
	const told = actions.flatMap((action) => (action.kind === "tell_assistant" ? [action] : []));
	if (told.length === 0) return null;
	return told.some((action) => action.when === "now") ? "now" : "quietly";
}

/** As stored and matched: no null label, event conditions trimmed. */
export function canonicalAutomation(automation: Automation): Automation {
	const { label, ...rest } = automation;
	const body: Automation = label ? automation : rest;
	const { trigger } = body;
	if (trigger.kind !== "event") return body;
	return { ...body, trigger: { ...trigger, conditions: canonicalConditions(trigger.conditions) } };
}

export const CarriedAutomationSchema = z
	.object({ id: z.string().regex(RULE_ID_RE), automation: AutomationSchema })
	.meta({ id: "CarriedAutomation" });

export type CarriedAutomation = z.infer<typeof CarriedAutomationSchema>;

/** By value. */
export const CarriedFunctionSchema = z
	.object({ id: z.string().regex(RULE_ID_RE), function: FunctionSchema })
	.meta({ id: "CarriedFunction" });

export type CarriedFunction = z.infer<typeof CarriedFunctionSchema>;

/** How a run or a step ended. */
export const RUN_OUTCOMES = ["done", "failed", "unsure", "skipped"] as const;

/** Every step one run can reach. */
export const LAST_RUN_STEPS_MAX = AUTOMATION_ACTIONS_MAX + RUN_FRAMES_MAX * FUNCTION_STEPS_TOTAL_MAX;
export const LAST_STEP_REASON_MAX = 200;

/** A value's type, as an editor names it. */
export const VALUE_TYPES = ["Boolean", "Number", "Text", "Nothing", "List", "Record"] as const;
export type ValueType = (typeof VALUE_TYPES)[number];
export const SHOWN_VALUE_MAX = 200;
/** A value on one line, with its type. */
export const ShownValueSchema = z
	.strictObject({ shown: z.string().max(SHOWN_VALUE_MAX), type: z.enum(VALUE_TYPES) })
	.meta({ id: "ShownValue" });
export type ShownValue = z.infer<typeof ShownValueSchema>;

export const valueTypeOf = (value: unknown): ValueType => {
	if (typeof value === "number") return "Number";
	if (typeof value === "boolean") return "Boolean";
	if (typeof value === "string") return "Text";
	if (value === null || value === undefined) return "Nothing";
	return Array.isArray(value) ? "List" : "Record";
};

/** Text as it is; anything else as JSON. */
export const shownValue = (value: unknown): ShownValue => {
	const text = typeof value === "string" ? value : (JSON.stringify(value) ?? "none");
	return { shown: text.replace(/\s+/g, " ").slice(0, SHOWN_VALUE_MAX), type: valueTypeOf(value) };
};

export const AutomationLastStepSchema = z
	.object({
		path: z.string().regex(STEP_PATH_RE),
		/** Its action or statement kind. */
		kind: z.string().max(32),
		/** Absent until it ends. */
		outcome: z.enum(RUN_OUTCOMES).optional(),
		reason: z.string().max(LAST_STEP_REASON_MAX).optional(),
		/** The side an `if` took. */
		side: z.enum(["then", "else"]).optional(),
		/** Taken case index. */
		case: z.number().int().nonnegative().optional(),
		/** Passes a loop began. */
		passes: z.number().int().nonnegative().optional(),
		/** What a switch, a wait or a variable read. */
		value: ShownValueSchema.optional(),
		/** The function it ran in. */
		function: z.string().optional(),
		/** From the run's start; absent from older builds. */
		startMs: z.number().int().nonnegative().optional(),
		endMs: z.number().int().nonnegative().optional(),
		/** Open, after a failed attempt. */
		retrying: z.boolean().optional(),
		/** When an attempt first failed, from the run's start. */
		retriedMs: z.number().int().nonnegative().optional(),
	})
	.meta({ id: "AutomationLastStep" });
export type AutomationLastStep = z.infer<typeof AutomationLastStepSchema>;

/** Served while its stamp holds. */
export const AutomationLastRunSchema = z
	.object({
		at: z.number().int(),
		/** The automation's revision it ran. */
		revision: z.number().int().positive(),
		/** Every step it reached, in written order. */
		steps: z.array(AutomationLastStepSchema).max(LAST_RUN_STEPS_MAX),
		/** First active step. */
		active: z.string().regex(STEP_PATH_RE).optional(),
		/** All active steps. */
		inFlight: z.array(z.string().regex(STEP_PATH_RE)).max(RUN_BRANCHES_MAX).optional(),
		running: z.boolean(),
	})
	.meta({ id: "AutomationLastRun" });
export type AutomationLastRun = z.infer<typeof AutomationLastRunSchema>;

/** Gateway automation row. */
export const AutomationRowSchema = z
	.object({
		id: z.string().regex(RULE_ID_RE),
		/** Gateway-named; a put carries the one it read, 0 adds. */
		revision: z.number().int().nonnegative(),
		automation: AutomationSchema,
		/** Written from the trigger. */
		sentence: z.string().max(400),
		/** Why it cannot run. */
		invalid: z.string().optional(),
		lastRanAt: z.number().int().optional(),
		/** A time or interval trigger's next slot. */
		nextRunAt: z.number().int().optional(),
		/** Absent from older builds. */
		lastRun: AutomationLastRunSchema.optional(),
		/** Automation error count. */
		errors: z.number().int().positive().optional(),
		/** Automation warning count. */
		warnings: z.number().int().positive().optional(),
	})
	.meta({ id: "AutomationRow" });

export type AutomationRow = z.infer<typeof AutomationRowSchema>;

export const FunctionReadsSchema = z
	.object({
		/** skew:trigger-variables, absent from an older Gateway. */
		variables: z.array(z.string().max(32)).max(16).optional(),
		eventFields: z.array(z.string().max(64)).max(32),
	})
	.meta({ id: "FunctionReads" });

export const AutomationFunctionRowSchema = z
	.object({
		id: z.string().regex(RULE_ID_RE),
		revision: z.number().int().positive(),
		function: FunctionSchema,
		/** The automations that point at it, in list order. */
		users: z.array(z.string()).max(AUTOMATIONS_MAX),
		/** The functions whose steps run it. */
		runBy: z.array(z.string()).max(FUNCTIONS_MAX),
		/** An automation that reaches it moves with the home. */
		moves: z.boolean(),
		reads: FunctionReadsSchema,
		/** Why it cannot run. */
		invalid: z.string().optional(),
	})
	.meta({ id: "AutomationFunctionRow" });
export type AutomationFunctionRow = z.infer<typeof AutomationFunctionRowSchema>;

export const FUNCTION_STEP_KINDS = [
	"tell_assistant",
	"device_set",
	"ifttt_trigger",
	"mcp_call",
] as const satisfies readonly Exclude<AutomationActionKind, "run_function">[];

/** The kinds this Gateway's automations can hold. */
export const AUTOMATION_SERVES = {
	functions: {
		max: FUNCTIONS_MAX,
		steps: [...FUNCTION_STEP_KINDS],
		paramTypes: [...FUNCTION_PARAM_TYPES],
		statements: FUNCTION_STATEMENT_KINDS.map((kind) => ({ kind, label: STEP_KINDS[kind].label })),
		unnamed: true,
		script: true,
	},
	conditions: { operators: [...RULE_OPERATORS], values: CONDITION_VALUES_MAX },
	gate: { hold: true, quiet: true },
	triggers: Object.entries(AUTOMATION_TRIGGERS).map(([kind, row]) => ({
		kind,
		variables: row.variables.map((held) => ({ ...held })),
	})),
	actions: Object.entries(AUTOMATION_ACTIONS).map(([kind, row]) => ({
		kind,
		label: row.label,
		confirm: row.confirm,
		home: row.home,
		params: (row.params as readonly AutomationActionParam[]).map(({ options, ...param }) => ({
			...param,
			...(options ? { options: [...options] } : {}),
		})),
		...((row as AutomationActionRow).gives === undefined ? {} : { gives: (row as AutomationActionRow).gives }),
	})),
};

/** One of an action's parameters, as an editor draws it. */
export const AutomationActionParamSchema = z
	.object({
		name: z.string().max(32),
		label: z.string().max(40),
		/** A kind an editor does not know leaves its action read-only. */
		kind: z.string().max(16),
		max: z.number().int().positive().optional(),
		lines: z.boolean().optional(),
		optional: z.boolean().optional(),
		options: z
			.array(
				z
					.object({ value: z.string().max(32), label: z.string().max(40) })
					.meta({ id: "AutomationActionOption" }),
			)
			.max(8)
			.optional(),
	})
	.meta({ id: "AutomationActionParam" });

const OFFERED_MAX = 256;

/** Startable trigger, with placeholder variables. */
export const AutomationTriggerOfferSchema = z
	.object({
		kind: z.string().max(32),
		/** skew:trigger-variables, absent from an older Gateway. */
		variables: z
			.array(
				z
					.object({ name: z.string().max(32), description: z.string().max(80) })
					.meta({ id: "AutomationTriggerVariable" }),
			)
			.max(16)
			.optional(),
	})
	.meta({ id: "AutomationTriggerOffer" });
export type AutomationTriggerOffer = z.infer<typeof AutomationTriggerOfferSchema>;

/** A sensor's number a crossing can watch. */
export const AutomationNumberOfferSchema = z
	.object({
		device: z.string().max(64),
		measure: z.string().max(64),
		/** The device's name, then the measure's. */
		label: z.string().max(160),
		/** As stored; absent for a bare number. */
		unit: z.string().max(16).optional(),
		decimals: z.number().int().nonnegative().max(6),
	})
	.meta({ id: "AutomationNumberOffer" });
export type AutomationNumberOffer = z.infer<typeof AutomationNumberOfferSchema>;

/** Settable device. */
export const AutomationDeviceOfferSchema = z
	.object({ device: z.string().max(64), name: z.string().max(80) })
	.meta({ id: "AutomationDeviceOffer" });
export type AutomationDeviceOffer = z.infer<typeof AutomationDeviceOfferSchema>;

export const ConsoleAutomationListResultSchema = z
	.object({
		automations: z.array(AutomationRowSchema),
		serves: z
			.object({
				triggers: z.array(AutomationTriggerOfferSchema).max(16),
				actions: z
					.array(
						z
							.object({
								kind: z.string().max(32),
								label: z.string().max(80),
								confirm: z.boolean(),
								home: z.boolean(),
								params: z.array(AutomationActionParamSchema).max(16),
								/** Its result's type, where a step may name one. */
								gives: z.string().max(16).optional(),
							})
							.meta({ id: "AutomationActionOffer" }),
					)
					.max(16),
				/** What this Gateway's devices offer a trigger and an action. */
				numbers: z.array(AutomationNumberOfferSchema).max(OFFERED_MAX),
				devices: z.array(AutomationDeviceOfferSchema).max(OFFERED_MAX),
				/** Absent from older builds. */
				functions: z
					.object({
						max: z.number().int().positive(),
						/** Actions an `action` step may name. */
						steps: z.array(z.string().max(32)).max(16),
						paramTypes: z.array(z.string().max(16)).max(8),
						/** Step kinds it runs, labelled. */
						statements: z
							.array(
								z
									.object({ kind: z.string().max(16), label: z.string().max(32) })
									.meta({ id: "AutomationStatementOffer" }),
							)
							.max(32),
						/** It holds an unnamed function. */
						unnamed: z.boolean(),
						/** It prints and parses a function as script. */
						script: z.boolean(),
					})
					.meta({ id: "AutomationFunctionServes" })
					.optional(),
				/** Operators and cap. */
				conditions: z
					.object({
						operators: z.array(z.string().max(16)).max(16),
						values: z.number().int().positive(),
					})
					.meta({ id: "AutomationConditionServes" }),
				// skew:serves-gate.
				/** The trigger times it holds. */
				gate: z
					.object({ hold: z.boolean(), quiet: z.boolean() })
					.meta({ id: "AutomationGateServes" })
					.optional(),
			})
			.meta({ id: "AutomationServes" }),
		/** Absent from older builds. */
		functions: z.array(AutomationFunctionRowSchema).max(FUNCTIONS_MAX).optional(),
	})
	.meta({ id: "ConsoleAutomationListResult" });

export const ConsoleAutomationPutResultSchema = z
	.object({
		stored: z.boolean(),
		/** Held after the write. */
		revision: z.number().int().nonnegative(),
		/** Adopted by the phone. */
		row: AutomationRowSchema.optional(),
		reason: z.string().optional(),
		/** Actions to confirm; send again with `confirmed`. */
		confirm: z.array(z.string().max(80)).max(AUTOMATION_ACTIONS_MAX).optional(),
		/** Refused placeholder location. */
		placeholder: z
			.object({
				action: z.number().int().nonnegative(),
				param: z.string().max(32),
				start: z.number().int().nonnegative(),
				end: z.number().int().nonnegative(),
			})
			.meta({ id: "AutomationPlaceholderSpan" })
			.optional(),
	})
	.meta({ id: "ConsoleAutomationPutResult" });

export const ConsoleAutomationDeleteResultSchema = z
	.object({ deleted: z.boolean(), reason: z.string().optional() })
	.meta({ id: "ConsoleAutomationDeleteResult" });

/** Why a run by hand did not start. */
export const AUTOMATION_RUN_REFUSALS = ["gone", "off", "invalid", "away", "not_admitted"] as const;

export const ConsoleAutomationRunResultSchema = z
	.object({
		ran: z.boolean(),
		refusal: z.enum(AUTOMATION_RUN_REFUSALS).meta({ id: "AutomationRunRefusal" }).optional(),
	})
	.meta({ id: "ConsoleAutomationRunResult" });
export type ConsoleAutomationRunResult = z.infer<typeof ConsoleAutomationRunResultSchema>;

export const AUTOMATION_PREVIEW_EVENTS = 50;
export const AUTOMATION_PREVIEW_SHOWN = 10;

/** What an event trigger would have matched. */
export const ConsoleAutomationPreviewResultSchema = z
	.object({
		matched: z.number().int().nonnegative(),
		of: z.number().int().nonnegative(),
		/** Newest first. */
		matches: z
			.array(z.object({ title: z.string(), at: z.number().int() }).meta({ id: "AutomationPreviewMatch" }))
			.max(AUTOMATION_PREVIEW_SHOWN),
		/** An event's variables are its newest match's. */
		variables: z
			.array(
				z
					.object({
						name: z.string().max(32),
						shown: z.string().max(200).optional(),
						type: z.enum(VALUE_TYPES).optional(),
					})
					.meta({ id: "AutomationPreviewVariable" }),
			)
			.max(16)
			.optional(),
		/** Text filled from `variables`. */
		filled: z.string().max(TELL_FILLED_MAX).optional(),
		/** Why the text cannot be saved, and where. */
		placeholder: z
			.object({
				start: z.number().int().nonnegative(),
				end: z.number().int().nonnegative(),
				message: z.string().max(200),
			})
			.meta({ id: "AutomationPreviewPlaceholder" })
			.optional(),
		/** The source, read now. */
		expression: z
			.object({
				/** One line. */
				shown: z.string().max(200).optional(),
				/** The value's type. */
				type: z.string().max(16).optional(),
				/** Against the declared type. */
				mismatch: z.boolean().optional(),
				issue: z
					.object({
						start: z.number().int().nonnegative(),
						end: z.number().int().nonnegative(),
						message: z.string().max(200),
					})
					.meta({ id: "AutomationExpressionIssue" })
					.optional(),
			})
			.meta({ id: "AutomationExpressionPreview" })
			.optional(),
		/** Condition error or warning. */
		condition: z
			.object({
				warning: z.string().max(200).optional(),
				issue: z
					.object({
						start: z.number().int().nonnegative(),
						end: z.number().int().nonnegative(),
						message: z.string().max(200),
					})
					.meta({ id: "AutomationConditionIssue" })
					.optional(),
			})
			.meta({ id: "AutomationPreviewCondition" })
			.optional(),
	})
	.meta({ id: "ConsoleAutomationPreviewResult" });

export type ConsoleAutomationListResult = z.infer<typeof ConsoleAutomationListResultSchema>;
export type ConsoleAutomationPutResult = z.infer<typeof ConsoleAutomationPutResultSchema>;
export type ConsoleAutomationDeleteResult = z.infer<typeof ConsoleAutomationDeleteResultSchema>;
export type ConsoleAutomationPreviewResult = z.infer<typeof ConsoleAutomationPreviewResultSchema>;
