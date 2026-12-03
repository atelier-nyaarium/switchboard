import { fitOf, functionReads, type TriggerGiven, triggerGiven, variablesRead } from "../../shared/automation-fit.js";
import {
	type Address,
	below,
	type FunctionOf,
	functionWidth,
	type LeafAction,
	pointerOf,
	type RunFunction,
	reached,
	steering,
	stepsOf,
	type Unfollowed,
	visit,
	type WalkEntry,
	type WalkStep,
	widthOf,
} from "../../shared/automation-walk.js";
import { canonicalJson } from "../../shared/canonical-json.js";
import { CONSOLE_WORD_OPS, parseConsoleExpression } from "../../shared/live-console-grammar.js";
import {
	AUTOMATION_ACTIONS,
	AUTOMATION_TRIGGER_VARIABLES,
	type Automation,
	type AutomationActionParam,
	type AutomationActionRow,
	AutomationActionSchema,
	type AutomationTrigger,
	FUNCTION_STEP_KINDS,
	type FunctionArg,
	ResolvedActionSchema,
	triggerVariablesOf,
} from "../../shared/schemasAutomation.js";
import {
	type AutomationIssue,
	type AutomationIssueLevel,
	ISSUE_LEVELS,
	type IssueCause,
	SAVE_LINE_MAX,
} from "../../shared/schemasAutomationSave.js";
import {
	type AutomationFunction,
	type FunctionStep,
	RUN_BRANCHES_MAX,
	type StepArg,
	unnamed,
	WAIT_MINUTES_MAX,
} from "../../shared/schemasFunction.js";
import { SCRIPT_RESERVED } from "../../shared/script-grammar.js";
import { choiceFieldOf, type SwitchCause, switchIssues } from "../../shared/switch-cases.js";
import { hasPlaceholders } from "../../shared/text-placeholders.js";
import type { OwnerIssue, OwnerRecord } from "../ownerRecords.js";
import { clockIssue, isClock } from "./automationClock.js";
import { loopOf, ownerOf } from "./automationFrames.js";
import type { EffectKind } from "./automationRunner.js";
import { placeholderVariables } from "./automationScope.js";
import type { AutomationsDeps } from "./automations.js";
import { stepOwnerIssue } from "./automationText.js";
import { crossingField } from "./crossingBand.js";

export type ValidityDeps = Pick<
	AutomationsDeps,
	"fields" | "reading" | "eventIssue" | "eventWarning" | "eventFields" | "eventChoices" | "placeholders" | "actions"
>;

type StepKind = (typeof FUNCTION_STEP_KINDS)[number];

const STEP_ACTIONS: Readonly<Record<EffectKind | "tell_assistant", true>> = Object.fromEntries(
	FUNCTION_STEP_KINDS.map((kind) => [kind, true]),
) as Record<StepKind, true>;
const stepAction = (kind: string): kind is StepKind => Object.hasOwn(STEP_ACTIONS, kind);

/** Fit checks which. */
const TRIGGER_VARIABLES = [...new Set(Object.values(AUTOMATION_TRIGGER_VARIABLES).flat())];

export const FUNCTION_GONE = "the function it runs was deleted";
export const FUNCTION_LEFT = "its function did not come with the move";
export const FUNCTION_LOOPS = "a function it runs is recursive: it leads back to itself";
export const FUNCTION_UNNAMED = "an unnamed function belongs to one automation; name it to share it";
export const FUNCTIONS_TOO_MANY = "it reaches too many functions or steps";
export const FUNCTION_UNREAD = "a newer Switchboard version saved the function it runs; update this Gateway";
export const FUNCTION_UNFIT = "its arguments don't match the function's parameters";
export const NO_DEVICE = "no such device on this Gateway";
/** A step's values fail its action. */
export const STEP_UNFIT = "its arguments are not valid for this action";

const writesText = (source: string): boolean => {
	const { node } = parseConsoleExpression(source);
	return node?.kind === "template" || (node?.kind === "literal" && typeof node.value === "string");
};
export const NO_ACTION = "this Gateway runs no such action";
const UNRUNNABLE = "this Gateway cannot run this kind of step";
export const VARIABLE_TAKEN = "this variable is already set by a parameter or the trigger";
export const VARIABLE_SHADOWS = "this variable shadows a built-in name";
export const RETURN_IN_BRANCH = "a return here would leave other branches running";
export const NOT_IN_LOOP = "this must be inside a loop";
export const START_IN_LOOP = "a task can't be started inside a loop";
export const LOOP_NO_VARIABLE = "a for each loop needs a variable";
export const TOO_WIDE = `more than ${RUN_BRANCHES_MAX} steps would run at once`;
export const UNPARSED_ALONE = "a script with errors must be the only step in its function";

/** Words the language reserves. */
const RESERVED_WORDS = new Set<string>([...SCRIPT_RESERVED, ...CONSOLE_WORD_OPS, "true", "false", "null"]);
export const GIVES_NOTHING = "this action returns no value, so it can't be stored in a variable";

export const NO_CONNECTION = "no such connection on this Gateway";
export const NOT_A_RECORD = "its arguments are a record: {name: value}";
export const WAIT_RANGE = "a wait is 0 to 1440 minutes";

/** Spans as written. */
export interface StepIssue {
	param?: string;
	start?: number;
	end?: number;
	/** A switch case's number. */
	case?: number;
	/** Value index in case. */
	chip?: number;
	value?: string;
	message: string;
	/** Absent: a plain error. */
	cause?: StepCause;
}

/** Store or judge refusal. */
const REFUSALS = { unrunnable: true, alone: true, loop: true, budget: true, unnamed: true, gone: true } as const;
type Refusal = keyof typeof REFUSALS;

export type StepCause = IssueCause | Extract<Refusal, "unrunnable" | "alone">;

/** Run function step binding issues. */
export type RunFunctionIssue = { kind: "unfit" } | { kind: "device"; param: string };

/** Why a run function step stops. */
export type RunFunctionCut =
	| Extract<Refusal, "loop" | "budget" | "unnamed" | "gone">
	| Extract<IssueCause, "left" | "unread">;

/** A run function step's path. */
export interface RunFunctionPlace {
	via: string;
	step: string;
}

export type BodyIssue =
	| { at: "trigger"; message: string }
	/** Missing choice option. */
	| { at: "choice"; message: string }
	| { at: "action"; index: number; issue: StepIssue }
	/** Function-relative step path. */
	| { at: "step"; via: string; step: string; issue: StepIssue }
	| { at: "runFunction"; function: string; why: RunFunctionCut }
	/** No place marks the automation's own action. */
	| { at: "fit"; function: string; issue: RunFunctionIssue; place?: RunFunctionPlace }
	/** Shadowing parameter. */
	| { at: "name"; function: string; param: string };

const CUT_LINES: Readonly<Record<RunFunctionCut, string>> = {
	loop: FUNCTION_LOOPS,
	budget: FUNCTIONS_TOO_MANY,
	unnamed: FUNCTION_UNNAMED,
	gone: FUNCTION_GONE,
	left: FUNCTION_LEFT,
	unread: FUNCTION_UNREAD,
};

const LINES: { [A in BodyIssue["at"]]: (issue: Extract<BodyIssue, { at: A }>) => string } = {
	trigger: (issue) => issue.message,
	choice: (issue) => issue.message,
	action: ({ issue }) => issue.message,
	step: ({ issue }) => issue.message,
	runFunction: (issue) => CUT_LINES[issue.why],
	fit: ({ issue }) => (issue.kind === "unfit" ? FUNCTION_UNFIT : NO_DEVICE),
	name: () => VARIABLE_SHADOWS,
};

export const lineOf = (issue: BodyIssue): string => (LINES[issue.at] as (held: BodyIssue) => string)(issue);

/** Store or judge refusal. */
export type IssueLevel = "refuses" | AutomationIssueLevel;

type Cause = IssueCause | Refusal;

const CAUSES: { [A in BodyIssue["at"]]: (issue: Extract<BodyIssue, { at: A }>) => Cause | undefined } = {
	trigger: () => "trigger",
	choice: () => "vanished",
	action: ({ issue }) => issue.cause,
	step: ({ issue }) => issue.cause,
	runFunction: (issue) => issue.why,
	fit: () => "unfit",
	name: () => "shadows",
};

const refuses = (cause: Cause): cause is Refusal => Object.hasOwn(REFUSALS, cause);

/** Absent: a plain error. */
const causeLevel = (cause: Cause | undefined): IssueLevel => {
	if (cause === undefined) return "error";
	return refuses(cause) ? "refuses" : ISSUE_LEVELS[cause];
};

const stepLevel = (issue: StepIssue): IssueLevel => causeLevel(issue.cause);

/** One level per cause; see docs/fields.md. */
export const levelOf = (issue: BodyIssue): IssueLevel =>
	causeLevel((CAUSES[issue.at] as (held: BodyIssue) => Cause | undefined)(issue));

const deactivates = (issue: BodyIssue): boolean => {
	const level = levelOf(issue);
	return level === "refuses" || level === "inactive";
};

const stops = (level: IssueLevel): boolean => level === "refuses" || level === "error";

const line = (text: string): string => text.slice(0, SAVE_LINE_MAX);

const spanOf = (issue: StepIssue) => ({
	...(issue.param === undefined ? {} : { param: issue.param }),
	...(issue.start === undefined ? {} : { start: issue.start }),
	...(issue.end === undefined ? {} : { end: issue.end }),
	...(issue.case === undefined ? {} : { case: issue.case }),
	...(issue.value === undefined ? {} : { value: issue.value.slice(0, SAVE_LINE_MAX) }),
});

const SWITCH_LINES: Readonly<Record<SwitchCause, (value: string) => string>> = {
	empty_case: () => "a case needs at least one value",
	repeated_value: () => "this value is already in an earlier case",
	vanished: (value) => `${value} is no longer one of its values`,
};

/** Switch issues by case. */
const caseIssues = (step: Extract<FunctionStep, { kind: "switch" }>, choices: readonly string[] | null): StepIssue[] =>
	switchIssues(step, choices).map(({ cause, case: at, chip, value }) => ({
		case: at,
		...(chip === undefined ? {} : { chip }),
		...(value === undefined ? {} : { value }),
		message: SWITCH_LINES[cause](value ?? ""),
		cause,
	}));

const ANSWERS: {
	[A in BodyIssue["at"]]: (issue: Extract<BodyIssue, { at: A }>, level: AutomationIssueLevel) => AutomationIssue;
} = {
	trigger: (issue, level) => ({ level, record: "automation", line: line(issue.message) }),
	choice: (issue, level) => ({ level, record: "automation", line: line(issue.message) }),
	action: ({ index, issue }, level) => ({
		level,
		record: "automation",
		step: String(index),
		...spanOf(issue),
		line: line(issue.message),
	}),
	step: ({ via, step, issue }, level) => ({
		level,
		record: "function",
		id: via,
		step,
		...spanOf(issue),
		line: line(issue.message),
	}),
	runFunction: (issue, level) => ({ level, record: "function", id: issue.function, line: CUT_LINES[issue.why] }),
	fit: (issue, level) => {
		const param = issue.issue.kind === "device" ? { param: issue.issue.param } : {};
		const text = lineOf(issue);
		return issue.place
			? { level, record: "function", id: issue.place.via, step: issue.place.step, ...param, line: text }
			: { level, record: "automation", ...param, line: text };
	},
	name: (issue, level) => ({
		level,
		record: "function",
		id: issue.function,
		param: issue.param,
		line: VARIABLE_SHADOWS,
	}),
};

/** Landed issues, each once. */
export function answersOf(issues: Iterable<BodyIssue>): AutomationIssue[] {
	const seen = new Set<string>();
	const answers: AutomationIssue[] = [];
	for (const issue of issues) {
		const level = levelOf(issue);
		if (level === "refuses") continue;
		const answer = (ANSWERS[issue.at] as (held: BodyIssue, at: AutomationIssueLevel) => AutomationIssue)(
			issue,
			level,
		);
		const key = canonicalJson(answer);
		if (seen.has(key)) continue;
		seen.add(key);
		answers.push(answer);
	}
	return answers;
}

/** Flat action arguments. */
const literalArgs = (action: Record<string, unknown>): Record<string, StepArg> =>
	Object.fromEntries(
		Object.entries(action).flatMap(([name, value]): [string, StepArg][] =>
			name === "kind" || value === undefined ? [] : [[name, { kind: "literal", value } as StepArg]],
		),
	);

const OWN_ENTITY = "automations";
export const READS_ITSELF = "a trigger's expression cannot read automations";

interface SourceIssue {
	start: number;
	end: number;
	message: string;
}

/** Why a trigger's source cannot be saved, and where. */
export function triggerSourceIssue(
	placeholders: { expression: (source: string, variables: readonly string[]) => SourceIssue | null } | undefined,
	source: string,
): SourceIssue | null {
	const found = placeholders?.expression(source, []);
	if (found) return found;
	// Never its own state.
	return variablesRead(source).has(OWN_ENTITY) ? { start: 0, end: source.length, message: READS_ITSELF } : null;
}

/** `unread`: a function row held but not readable here. */
export function createAutomationValidity(
	deps: ValidityDeps,
	functionOf: FunctionOf,
	unread: (id: string) => boolean = () => false,
	/** How many held automations point at a function. */
	pointing: (id: string) => number = () => 1,
) {
	function triggerIssue(body: Pick<Automation, "trigger">): string | null {
		if (body.trigger.kind === "event") {
			return deps.eventIssue ? deps.eventIssue(body.trigger) : "this Gateway holds no sources";
		}
		if (body.trigger.kind === "crossing") {
			const { device, measure } = body.trigger;
			if (!deps.reading?.(device, measure)) return "no such reading on this Gateway";
			return deps.fields.check(crossingField(body.trigger));
		}
		if (isClock(body.trigger)) return clockIssue(body.trigger);
		if (body.trigger.kind === "expression") {
			return triggerSourceIssue(deps.placeholders?.(), body.trigger.source)?.message ?? null;
		}
		const { field, becomes } = body.trigger;
		const type = deps.fields.typeOf(field);
		if (!type) return deps.fields.invalidOf(field) ?? "no such field";
		if (type.type === "boolean") return typeof becomes === "boolean" ? null : "this field is true or false";
		if (type.type === "choice") {
			return typeof becomes === "string" && type.members.includes(becomes)
				? null
				: `${String(becomes)} is not one of its values`;
		}
		return "only a field of choices or true and false can trigger";
	}

	/** What a trigger gives a function, typed. */
	const givenOf = (trigger: AutomationTrigger): TriggerGiven => {
		if (trigger.kind === "value") {
			const type = deps.fields.typeOf(trigger.field)?.type;
			return triggerGiven("value", { fieldType: type === "number" ? "number" : "text" });
		}
		if (trigger.kind === "event")
			return triggerGiven("event", { eventFields: deps.eventFields?.(trigger.source) ?? [] });
		if (trigger.kind === "expression") {
			const given = triggerGiven("expression", { fieldType: trigger.type === "number" ? "number" : "text" });
			const named = triggerVariablesOf(trigger);
			return { ...given, variables: given.variables.filter((held) => named.includes(held.name)) };
		}
		return triggerGiven(trigger.kind);
	};

	/** A choice subject's options. */
	const choicesOf = (trigger: AutomationTrigger, subject: string): readonly string[] | null => {
		const field = trigger.kind === "event" ? choiceFieldOf(subject) : null;
		return trigger.kind === "event" && field !== null ? (deps.eventChoices?.(trigger.source, field) ?? null) : null;
	};

	const connectionHeld = (connection: unknown): boolean =>
		typeof connection === "string" && (deps.actions?.connectionName?.(connection) ?? null) !== null;
	const deviceHeld = (device: unknown): boolean =>
		typeof device === "string" && (deps.actions?.deviceName(device) ?? null) !== null;

	type Spanned = Omit<StepIssue, "param">;
	const unreadYet = (text: string): Spanned => ({
		start: 0,
		end: text.length,
		message: "placeholders cannot be read yet",
		cause: "unready",
	});

	/** Placeholder issue. */
	const placeholderIn = (text: string, variables: readonly string[]): Spanned | null => {
		const placeholders = deps.placeholders?.();
		return placeholders ? placeholders.issue(text, variables) : unreadYet(text);
	};

	/** A bare expression's issue. */
	const expressionIn = (source: string, variables: readonly string[]): Spanned | null => {
		const placeholders = deps.placeholders?.();
		return placeholders ? placeholders.expression(source, variables) : unreadYet(source);
	};

	/** Null variables skip placeholders. */
	function argsIssue(
		kind: string,
		args: Readonly<Record<string, StepArg>>,
		variables: readonly string[] | null,
	): StepIssue | null {
		if (!stepAction(kind)) return { message: UNRUNNABLE, cause: "unrunnable" };
		if (kind !== "tell_assistant" && !deps.actions) return { message: NO_ACTION };
		const params: readonly AutomationActionParam[] = AUTOMATION_ACTIONS[kind].params;
		for (const name of Object.keys(args)) {
			if (!params.some((param) => param.name === name))
				return { param: name, message: `this action has no parameter ${name}` };
		}
		for (const param of params) {
			if (!param.optional && !Object.hasOwn(args, param.name))
				return { param: param.name, message: `${param.label} is missing` };
		}
		const literal: Record<string, unknown> = { kind };
		let literalOnly = true;
		for (const param of params) {
			const arg = Object.hasOwn(args, param.name) ? args[param.name] : undefined;
			if (!arg) continue;
			if (arg.kind === "expression") {
				literalOnly = false;
				// A confirm names both.
				if (param.kind === "connection" || param.kind === "tool")
					return { param: param.name, message: `${param.label} is written as a constant` };
				const issue = expressionIn(arg.text, variables ?? []);
				if (issue) return { param: param.name, ...issue };
				continue;
			}
			const { value } = arg;
			literal[param.name] = value;
			if (param.kind === "record") {
				// Written, it is an expression's source.
				if (typeof value !== "string") continue;
				if (variables === null) return { param: param.name, message: NOT_A_RECORD };
				const issue = expressionIn(value, variables);
				if (issue) return { param: param.name, ...issue };
				continue;
			}
			if (variables !== null && typeof value === "string" && hasPlaceholders(value)) {
				if (param.kind !== "text")
					return {
						param: param.name,
						start: 0,
						end: value.length,
						message: "only a text parameter can hold placeholders",
					};
				const issue = placeholderIn(value, variables);
				if (issue) return { param: param.name, ...issue };
				continue;
			}
			if (param.kind === "device" && !deviceHeld(value)) return { param: param.name, message: NO_DEVICE };
			if (param.kind === "connection" && !connectionHeld(value))
				return { param: param.name, message: NO_CONNECTION };
			if (param.kind === "tool" && (typeof value !== "string" || value === ""))
				return { param: param.name, message: `${param.label} is a name in quotes` };
			if (param.kind === "choice" && !(param.options ?? []).some((option) => option.value === value))
				return { param: param.name, message: `${String(value)} is not one of its values` };
		}
		// Read values are already parsed.
		if (variables !== null && literalOnly && !AutomationActionSchema.safeParse(literal).success)
			return { message: STEP_UNFIT };
		return null;
	}

	type Checked = Pick<AutomationFunction, "params" | "steps">;

	/** The variables a step sets, each with the field that names it. */
	const variablesOf = (step: FunctionStep): { param: string; name: string }[] => {
		const named = (param: string, name: string | undefined) => (name === undefined ? [] : [{ param, name }]);
		switch (step.kind) {
			case "variable":
				return named("name", step.name);
			case "start":
			case "await":
			case "action":
				return named("as", step.as);
			case "loop":
				if (step.mode === "each") return named("name", step.name);
				if (step.mode !== "for") return [];
				return [...named("init", step.init?.name), ...named("increment", step.increment?.name)];
			default:
				return [];
		}
	};

	const variablesSet = (fn: Checked): string[] =>
		stepsOf(fn).flatMap(({ step }) => variablesOf(step).map((held) => held.name));

	/** The run scopes `e` to a catch. */
	const variablesIn = (fn: Checked): string[] => [
		...placeholderVariables(TRIGGER_VARIABLES, fn.params),
		...variablesSet(fn),
		"e",
	];

	/** Reserved variable name. */
	const variableTaken = (fn: Checked, name: string): boolean =>
		name === "e" || TRIGGER_VARIABLES.includes(name) || fn.params.some((param) => param.name === name);

	const expressionIssue = (param: string, text: string, variables: readonly string[]): StepIssue | null => {
		const issue = expressionIn(text, variables);
		return issue ? { param, ...issue } : null;
	};

	const textIssue = (param: string, text: string, variables: readonly string[]): StepIssue | null => {
		if (!hasPlaceholders(text)) return null;
		const issue = placeholderIn(text, variables);
		return issue ? { param, ...issue } : null;
	};

	/** A literal is as written. */
	const valueIssue = (param: string, arg: StepArg, variables: readonly string[]): StepIssue | null =>
		arg.kind === "expression" ? expressionIssue(param, arg.text, variables) : null;

	const STEPS: {
		[K in FunctionStep["kind"]]: (
			fn: Checked,
			step: Extract<FunctionStep, { kind: K }>,
			address: Address,
		) => StepIssue | null;
	} = {
		// Return abandons sibling branches.
		return: (_fn, _step, address) => (ownerOf(address) ? { message: RETURN_IN_BRANCH } : null),
		comment: () => null,
		unparsed: (fn, _step, address) =>
			address.length !== 1 || stepsOf(fn).length !== 1 ? { message: UNPARSED_ALONE, cause: "alone" } : null,
		try: () => null,
		parallel: (_fn, step) => (widthOf([step]) > RUN_BRANCHES_MAX ? { message: TOO_WIDE } : null),
		break: (_fn, _step, address) => (loopOf(address) ? null : { message: NOT_IN_LOOP }),
		continue: (_fn, _step, address) => (loopOf(address) ? null : { message: NOT_IN_LOOP }),
		loop: (fn, step) => {
			const variables = variablesIn(fn);
			const taken = variablesOf(step).find((held) => variableTaken(fn, held.name));
			if (taken) return { param: taken.param, message: VARIABLE_TAKEN };
			if (step.mode === "each") {
				if (step.name === undefined) return { param: "name", message: LOOP_NO_VARIABLE };
				return expressionIssue("list", step.list ?? "", variables);
			}
			for (const [param, assign] of [
				["init", step.init],
				["increment", step.increment],
			] as const) {
				const issue = step.mode === "for" && assign ? valueIssue(param, assign.value, variables) : null;
				if (issue) return issue;
			}
			return expressionIssue("condition", step.condition ?? "", variables);
		},
		start: (fn, step, address) => {
			// A pass keeps nothing beneath it.
			if (address.includes("loop")) return { message: START_IN_LOOP };
			if (step.as !== undefined && variableTaken(fn, step.as)) return { param: "as", message: VARIABLE_TAKEN };
			return functionWidth(fn) > RUN_BRANCHES_MAX ? { message: TOO_WIDE } : null;
		},
		await: (fn, step) => {
			if (step.as !== undefined && variableTaken(fn, step.as)) return { param: "as", message: VARIABLE_TAKEN };
			return expressionIssue("task", step.task, variablesIn(fn));
		},
		if: (fn, step) => expressionIssue("condition", step.condition, variablesIn(fn)),
		switch: (fn, step) =>
			expressionIssue("subject", step.subject, variablesIn(fn)) ?? caseIssues(step, null)[0] ?? null,
		variable: (fn, step) => {
			if (variableTaken(fn, step.name)) return { param: "name", message: VARIABLE_TAKEN };
			return valueIssue("value", step.value, variablesIn(fn));
		},
		wait: (fn, step) => {
			if (step.minutes.kind === "expression")
				return expressionIssue("minutes", step.minutes.text, variablesIn(fn));
			const minutes = step.minutes.kind === "literal" ? step.minutes.value : null;
			return typeof minutes === "number" && minutes >= 0 && minutes <= WAIT_MINUTES_MAX
				? null
				: { param: "minutes", message: WAIT_RANGE };
		},
		throw: (fn, step) => (step.text === undefined ? null : textIssue("text", step.text, variablesIn(fn))),
		run_function: (fn, step) => {
			for (const [name, arg] of Object.entries(step.args ?? {})) {
				const issue = valueIssue(name, arg, variablesIn(fn));
				if (issue) return issue;
			}
			return null;
		},
		action: (fn, step) => {
			if (!stepAction(step.action)) return { message: UNRUNNABLE, cause: "unrunnable" };
			const row: AutomationActionRow = AUTOMATION_ACTIONS[step.action];
			if (step.as !== undefined && row.gives === undefined) return { param: "as", message: GIVES_NOTHING };
			if (step.as !== undefined && variableTaken(fn, step.as)) return { param: "as", message: VARIABLE_TAKEN };
			return argsIssue(step.action, step.args, variablesIn(fn));
		},
	};

	/** Reserved name or entity. */
	const reservedVariable = (name: string): boolean =>
		RESERVED_WORDS.has(name) || deps.placeholders?.()?.entity(name) === true;

	/** Errors before shadowing variables. */
	const stepIssue = (fn: Checked, step: FunctionStep, address: Address): StepIssue | null => {
		const issue = (STEPS[step.kind] as (fn: Checked, step: FunctionStep, address: Address) => StepIssue | null)(
			fn,
			step,
			address,
		);
		if (issue) return issue;
		const shadows = variablesOf(step).find((held) => reservedVariable(held.name));
		return shadows ? { param: shadows.param, message: VARIABLE_SHADOWS, cause: "shadows" } : null;
	};

	/** Primary issue first. */
	const issuesAt = (
		fn: Checked,
		step: FunctionStep,
		address: Address,
		trigger: AutomationTrigger | null,
	): StepIssue[] => {
		const issue = stepIssue(fn, step, address);
		if (step.kind !== "switch") return issue ? [issue] : [];
		const choices = trigger ? choicesOf(trigger, step.subject) : null;
		const rest = caseIssues(step, choices).filter((held) => held.case !== issue?.case || held.chip !== issue?.chip);
		return [...(issue ? [issue] : []), ...rest];
	};

	const stepStops = (fn: Checked, step: FunctionStep, address: Address): boolean => {
		const issue = stepIssue(fn, step, address);
		return issue !== null && stops(stepLevel(issue));
	};

	/** Fit, then held devices. */
	function boundIssue(
		body: Automation,
		fn: AutomationFunction,
		args: Readonly<Record<string, FunctionArg>>,
		/** Arguments read at the step's turn. */
		unjudged: ReadonlySet<string> = new Set(),
	): RunFunctionIssue | null {
		const given = givenOf(body.trigger);
		// Unjudged arguments take their declared type.
		const standing = Object.fromEntries(
			fn.params
				.filter((param) => unjudged.has(param.name))
				.map((param) => [param.name, param.type === "number" ? 0 : ""]),
		);
		if (!fitOf(given, { params: fn.params, reads: functionReads(fn) }, { ...args, ...standing }).fits)
			return { kind: "unfit" };
		const fromTrigger = new Set(given.variables.map((held) => held.name));
		for (const param of fn.params) {
			if (param.type !== "device" || fromTrigger.has(param.name) || !Object.hasOwn(args, param.name)) continue;
			if (!deviceHeld(args[param.name])) return { kind: "device", param: param.name };
		}
		return null;
	}

	const pointerIssue = (body: Automation, fn: AutomationFunction): RunFunctionIssue | null => {
		const pointer = pointerOf(body);
		return pointer ? boundIssue(body, fn, pointer.args ?? {}) : null;
	};

	type RunFunctionStep = Extract<FunctionStep, { kind: "run_function" }>;

	/** Literals typed; expressions judged at entry. */
	function runFunctionFits(body: Automation, step: RunFunctionStep, target: AutomationFunction): boolean {
		const literal: Record<string, FunctionArg> = {};
		const unjudged = new Set<string>();
		for (const [name, arg] of Object.entries(step.args ?? {})) {
			if (!target.params.some((param) => param.name === name)) return false;
			const declared = target.params.find((param) => param.name === name);
			// Strings never fit numbers.
			if (arg.kind === "expression" && declared?.type === "number" && writesText(arg.text)) return false;
			if (arg.kind !== "literal") unjudged.add(name);
			else if (typeof arg.value === "boolean") return false;
			else literal[name] = arg.value;
		}
		return boundIssue(body, target, literal, unjudged) === null;
	}

	/** Read arguments only. */
	const runFunctionEntryIssue = (
		body: Automation,
		id: string,
		fn: AutomationFunction,
		args: Readonly<Record<string, FunctionArg>>,
	): string | null => {
		const issue = boundIssue(body, fn, args);
		return issue && lineOf({ at: "fit", function: id, issue });
	};

	/** The automation's own arguments only. */
	const entryIssue = (body: Automation, id: string, fn: AutomationFunction): string | null => {
		const issue = pointerIssue(body, fn);
		return issue && lineOf({ at: "fit", function: id, issue });
	};

	/** Null lookup, flat walk. */
	function* assessBody(body: Automation, functions: FunctionOf | null = functionOf): Generator<BodyIssue> {
		const trigger = triggerIssue(body);
		if (trigger !== null) yield { at: "trigger", message: trigger };
		const healed = body.trigger.kind === "event" ? (deps.eventWarning?.(body.trigger) ?? null) : null;
		if (healed !== null) yield { at: "choice", message: healed };
		const variables = triggerVariablesOf(body.trigger);
		const cuts: Record<Unfollowed, (id: string) => RunFunctionCut | null> = {
			"not-expanded": () => null,
			// Moves strip event users.
			missing: (id) => (unread(id) ? "unread" : body.trigger.kind === "event" ? "left" : "gone"),
			loop: () => "loop",
			budget: () => "budget",
		};
		const entered: string[] = [];
		/** Numbers under its function. */
		const placeOf = <K extends FunctionStep["kind"]>(at: WalkStep<K>): string => below(at.path, at.site).join(".");
		const own = <K extends FunctionStep["kind"]>(at: WalkStep<K>): BodyIssue[] => {
			if (!entered.includes(at.via)) entered.push(at.via);
			const fn = functions?.(at.via);
			const issues = fn ? issuesAt(fn, at.step, at.address, body.trigger) : [];
			return issues.map((issue) => ({ at: "step", via: at.via, step: placeOf(at), issue }));
		};
		for (const at of functions ? reached(body, functions) : reached(body)) {
			const found = visit<WalkEntry, BodyIssue[]>(at, {
				action: ({ index, action }) => {
					const issue = argsIssue(action.kind, literalArgs(action), variables);
					return issue ? [{ at: "action", index, issue }] : [];
				},
				step: {
					action: own,
					run_function: (held): BodyIssue[] => {
						const id = held.step.function;
						const target = functions?.(id);
						if (target && unnamed(target))
							return [...own(held), { at: "runFunction", function: id, why: "unnamed" }];
						if (!target || runFunctionFits(body, held.step, target)) return own(held);
						const place = { via: held.via, step: placeOf(held) };
						return [...own(held), { at: "fit", function: id, issue: { kind: "unfit" }, place }];
					},
					...steering(own),
				},
				unfollowedFunction: ({ runFunction, reason }) => {
					const why = cuts[reason](runFunction.function);
					return why === null ? [] : [{ at: "runFunction", function: runFunction.function, why }];
				},
			});
			yield* found;
		}
		for (const id of entered) {
			const fn = functions?.(id);
			for (const param of fn?.params ?? []) {
				if (param.name === "e" || reservedVariable(param.name))
					yield { at: "name", function: id, param: param.name };
			}
		}
		const pointer = functions ? pointerOf(body) : null;
		const fn = pointer ? functions?.(pointer.function) : null;
		// Unnamed, shared.
		if (pointer && fn && unnamed(fn) && pointing(pointer.function) > 1)
			yield { at: "runFunction", function: pointer.function, why: "unnamed" };
		const unfit = pointer && fn ? pointerIssue(body, fn) : null;
		if (pointer && unfit) yield { at: "fit", function: pointer.function, issue: unfit };
	}

	const first = (issues: Iterable<BodyIssue>, picked: (issue: BodyIssue) => boolean): BodyIssue | null => {
		for (const issue of issues) if (picked(issue)) return issue;
		return null;
	};

	/** Current inactivity issue. */
	const automationIssue = (body: Automation, functions: FunctionOf | null = functionOf): string | null => {
		const issue = first(assessBody(body, functions), deactivates);
		return issue && lineOf(issue);
	};

	/** Current issues, once each. */
	const issuesOf = (body: Automation, functions: FunctionOf = functionOf): AutomationIssue[] =>
		answersOf(assessBody(body, functions));

	function writeIssue(body: Automation, functions: FunctionOf): string | null {
		const issue = first(assessBody(body, functions), (held) => levelOf(held) === "refuses");
		return issue && lineOf(issue);
	}

	/** First refused function step. */
	function functionIssue(fn: AutomationFunction): OwnerIssue | null {
		for (const { step, path, address } of stepsOf(fn)) {
			const issue = stepIssue(fn, step, address);
			if (issue && stepLevel(issue) === "refuses")
				return stepOwnerIssue({ step: path, param: issue.param }, issue.message);
		}
		return null;
	}

	/** Trigger enables choice warnings. */
	function stepIssuesOf(
		fn: AutomationFunction,
		trigger?: AutomationTrigger,
	): (StepIssue & { step: string; level: IssueLevel })[] {
		return stepsOf(fn).flatMap(({ step, path, address }) =>
			issuesAt(fn, step, address, trigger ?? null).map((issue) => ({
				...issue,
				step: path,
				level: stepLevel(issue),
			})),
		);
	}

	const actionStops = (body: Automation, action: LeafAction): boolean => {
		const issue = argsIssue(action.kind, literalArgs(action), triggerVariablesOf(body.trigger));
		return issue !== null && stops(stepLevel(issue));
	};

	/** Validate resolved step values. */
	function resolved(
		kind: string,
		values: Readonly<Record<string, unknown>>,
	): { action: LeafAction } | { refused: string } {
		const parsed = ResolvedActionSchema.safeParse({ ...values, kind });
		if (!parsed.success || parsed.data.kind === "run_function") return { refused: STEP_UNFIT };
		const issue = argsIssue(kind, literalArgs(parsed.data), null);
		return issue ? { refused: issue.message } : { action: parsed.data };
	}

	/** Read arguments as the entering action. */
	function resolvedRunFunction(
		id: string,
		args: Readonly<Record<string, unknown>>,
	): { action: RunFunction } | { refused: string } {
		const kind: RunFunction["kind"] = "run_function";
		const parsed = AutomationActionSchema.safeParse({ kind, function: id, args });
		return parsed.success && parsed.data.kind === kind ? { action: parsed.data } : { refused: STEP_UNFIT };
	}

	const armed = (record: OwnerRecord<Automation>) => record.body.enabled && automationIssue(record.body) === null;

	return {
		triggerIssue,
		givenOf,
		choicesOf,
		assessBody,
		automationIssue,
		issuesOf,
		writeIssue,
		functionIssue,
		stepIssuesOf,
		actionStops,
		stepStops,
		entryIssue,
		runFunctionEntryIssue,
		resolved,
		resolvedRunFunction,
		armed,
	};
}
