// Trigger and argument fit.

import { stepsOf } from "./automation-walk.js";
import { type ConsoleNode, parseConsole, parseConsoleText } from "./live-console-grammar.js";
import type { AutomationTriggerKind, FunctionArg } from "./schemasAutomation.js";
import type { AutomationFunction, FunctionParam, FunctionParamType, FunctionStep, StepArg } from "./schemasFunction.js";

export const GIVEN_TYPES = ["event", "text", "number", "device", "time"] as const;
export type GivenType = (typeof GIVEN_TYPES)[number];

/** The watched field's type. */
export const GIVES_OF_FIELD = "of_field";
export type GivesType = GivenType | typeof GIVES_OF_FIELD;

/** In `AUTOMATION_TRIGGERS` order. */
export const AUTOMATION_TRIGGER_GIVES = {
	event: [
		{ name: "event", type: "event" },
		{ name: "source", type: "text" },
	],
	value: [
		{ name: "value", type: GIVES_OF_FIELD },
		{ name: "field", type: "text" },
	],
	crossing: [
		{ name: "reading", type: "number" },
		// Sensor name, not device.
		{ name: "device", type: "text" },
		{ name: "measure", type: "text" },
		{ name: "threshold", type: "number" },
	],
	expression: [
		{ name: "value", type: GIVES_OF_FIELD },
		{ name: "threshold", type: "number" },
	],
	time: [{ name: "time", type: "time" }],
	interval: [{ name: "time", type: "time" }],
} as const satisfies Record<AutomationTriggerKind, readonly { name: string; type: GivesType }[]>;

/** Every event gives these beside its source's declared fields. */
export const EVENT_GIVEN_FIELDS = ["id", "title", "url"] as const;
export type EventGivenField = (typeof EVENT_GIVEN_FIELDS)[number];

export interface TriggerGiven {
	variables: readonly { name: string; type: GivenType }[];
	/** Event triggers only. */
	eventFields?: readonly string[];
}

export interface FunctionReads {
	variables: readonly string[];
	/** Read by name. */
	eventFields: readonly string[];
}

export interface FitAnswer {
	fits: boolean;
	/** Another source's event. */
	hidden: boolean;
	/** Variables this trigger lacks. */
	requires: string[];
	/** Still to set. */
	unset: string[];
	/** Wrong type. */
	wrong: { name: string; wants: FunctionParamType; gets: GivenType }[];
}

const TRIGGER_VARIABLES: ReadonlySet<string> = new Set(
	Object.values(AUTOMATION_TRIGGER_GIVES).flatMap((variables) => variables.map((held) => held.name)),
);

const childrenOf = (node: ConsoleNode): (ConsoleNode | null)[] => {
	switch (node.kind) {
		case "member":
			return [node.target];
		case "call":
			return [node.target, ...node.args];
		case "index":
			return [node.target, node.index];
		case "unary":
			return [node.operand];
		case "binary":
			return [node.left, node.right];
		case "list":
			return node.items;
		case "dict":
			return node.entries.map((entry) => entry.value);
		case "template":
			return node.pieces.map((piece) => (piece.kind === "placeholder" ? piece.node : null));
		case "ident":
		case "literal":
			return [];
	}
};

function collect(node: ConsoleNode | null, into: { variables: Set<string>; eventFields: Set<string> }): void {
	if (!node) return;
	if (node.kind === "ident" && TRIGGER_VARIABLES.has(node.name)) into.variables.add(node.name);
	if (node.kind === "member" && node.target.kind === "ident" && node.target.name === "event")
		into.eventFields.add(node.name);
	if (node.kind === "index" && node.target.kind === "ident" && node.target.name === "event") {
		const at = node.index;
		if (at?.kind === "literal" && typeof at.value === "string") into.eventFields.add(at.value);
	}
	for (const child of childrenOf(node)) collect(child, into);
}

function idents(node: ConsoleNode | null, into: Set<string>): void {
	if (!node) return;
	if (node.kind === "ident") into.add(node.name);
	for (const child of childrenOf(node)) idents(child, into);
}

/** Bare variables read, none if unparsable. */
export function variablesRead(source: string): ReadonlySet<string> {
	const into = new Set<string>();
	for (const statement of parseConsole(source).statements) idents(statement.node, into);
	return into;
}

/** A bare `event` prints its title. */
const BARE_EVENT = "title";

function eventWord(node: ConsoleNode | null, into: Set<string>): void {
	if (!node) return;
	const onEvent = (target: ConsoleNode) => target.kind === "ident" && target.name === "event";
	if (node.kind === "ident" && node.name === "event") into.add(BARE_EVENT);
	if (node.kind === "member" && onEvent(node.target)) {
		into.add(node.name);
		return;
	}
	if (node.kind === "index" && onEvent(node.target)) {
		const at = node.index;
		into.add(at?.kind === "literal" && typeof at.value === "string" ? at.value : BARE_EVENT);
		eventWord(at, into);
		return;
	}
	for (const child of childrenOf(node)) eventWord(child, into);
}

/** The event's fields these texts and expressions read, in reading order. */
export function eventWords(read: { texts: readonly string[]; expressions: readonly string[] }): string[] {
	const into = new Set<string>();
	const source = (text: string) => {
		for (const statement of parseConsole(text).statements) eventWord(statement.node, into);
	};
	for (const text of read.texts) eventWord(parseConsoleText(text).node, into);
	for (const text of read.expressions) source(text);
	return [...into];
}

/** What a run reads: texts with placeholders, and expressions. */
export interface SourcesRead {
	texts: string[];
	expressions: string[];
}

export function functionSources(fn: Pick<AutomationFunction, "steps">): SourcesRead {
	const into: SourcesRead = { texts: [], expressions: [] };
	const read = (source: string) => void into.expressions.push(source);
	const text = (value: string) => void into.texts.push(value);
	/** A literal is as written. */
	const value = (held: StepArg) => {
		if (held.kind === "expression") read(held.text);
	};
	/** An action's literal string may be a text. */
	const arg = (held: StepArg) => {
		if (held.kind === "literal" && typeof held.value === "string") text(held.value);
		else value(held);
	};
	const none = () => undefined;
	const reads: { [K in FunctionStep["kind"]]: (step: Extract<FunctionStep, { kind: K }>) => void } = {
		action: (step) => Object.values(step.args).forEach(arg),
		if: (step) => read(step.condition),
		switch: (step) => read(step.subject),
		variable: (step) => value(step.value),
		wait: (step) => value(step.minutes),
		throw: (step) => (step.text === undefined ? undefined : text(step.text)),
		run_function: (step) => Object.values(step.args ?? {}).forEach(value),
		await: (step) => read(step.task),
		loop: (step) => {
			if (step.mode === "each") return read(step.list ?? "");
			if (step.mode === "for") for (const held of [step.init, step.increment]) if (held) value(held.value);
			read(step.condition ?? "");
		},
		break: none,
		continue: none,
		try: none,
		parallel: none,
		start: none,
		return: none,
		comment: none,
		unparsed: none,
	};
	for (const { step } of stepsOf(fn)) (reads[step.kind] as (step: FunctionStep) => void)(step);
	return into;
}

const nodesOf = ({ texts, expressions }: SourcesRead): (ConsoleNode | null)[] => [
	...texts.map((text) => parseConsoleText(text).node),
	...expressions.flatMap((source) => parseConsole(source).statements.map((statement) => statement.node)),
];

function watchNames(node: ConsoleNode | null, into: Set<string>): void {
	if (!node) return;
	if (node.kind === "call" && node.target.kind === "member") {
		const [name] = node.args;
		const { target } = node.target;
		if (target.kind === "ident" && target.name === "watches" && name?.kind === "literal")
			into.add(String(name.value));
	}
	for (const child of childrenOf(node)) watchNames(child, into);
}

/** The watches these name. */
export function watchesRead(sources: SourcesRead): ReadonlySet<string> {
	const into = new Set<string>();
	for (const node of nodesOf(sources)) watchNames(node, into);
	return into;
}

export function functionReads(fn: Pick<AutomationFunction, "steps">): FunctionReads {
	const into = { variables: new Set<string>(), eventFields: new Set<string>() };
	for (const node of nodesOf(functionSources(fn))) collect(node, into);
	return { variables: [...into.variables].sort(), eventFields: [...into.eventFields].sort() };
}

export function triggerGiven(
	kind: AutomationTriggerKind,
	context: { fieldType?: GivenType; eventFields?: readonly string[] } = {},
): TriggerGiven {
	const variables = AUTOMATION_TRIGGER_GIVES[kind].map(({ name, type }) => ({
		name,
		type: type === GIVES_OF_FIELD ? (context.fieldType ?? "text") : type,
	}));
	return kind === "event"
		? { variables, eventFields: [...new Set([...(context.eventFields ?? []), ...EVENT_GIVEN_FIELDS])] }
		: { variables };
}

const argType = (value: FunctionArg): GivenType => (typeof value === "number" ? "number" : "text");

/** A text may fill a device. */
const takes = (wants: FunctionParamType, gets: GivenType): boolean =>
	wants === gets || (wants === "device" && gets === "text");

export function fitOf(
	given: TriggerGiven,
	fn: { params: readonly FunctionParam[]; reads: FunctionReads },
	args: Readonly<Record<string, FunctionArg>>,
): FitAnswer {
	const gives = new Map(given.variables.map(({ name, type }) => [name, type]));
	const declared = new Set(fn.params.map((param) => param.name));
	const requires = fn.reads.variables.filter((name) => !declared.has(name) && !gives.has(name));
	const hidden =
		given.eventFields !== undefined && fn.reads.eventFields.some((field) => !given.eventFields?.includes(field));
	const unset: string[] = [];
	const wrong: FitAnswer["wrong"] = [];
	for (const { name, type } of fn.params) {
		const fromTrigger = gives.get(name);
		const set = Object.hasOwn(args, name) ? args[name] : undefined;
		const gets = fromTrigger ?? (set === undefined ? undefined : argType(set));
		if (gets === undefined) unset.push(name);
		else if (!(fromTrigger ? fromTrigger === type : takes(type, gets))) wrong.push({ name, wants: type, gets });
	}
	return {
		fits: !hidden && requires.length === 0 && unset.length === 0 && wrong.length === 0,
		hidden,
		requires,
		unset,
		wrong,
	};
}
