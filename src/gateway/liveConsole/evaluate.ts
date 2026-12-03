import {
	type ConsoleIssue,
	type ConsoleNode,
	isConsoleVariableName,
	parseConsole,
} from "../../shared/live-console-grammar.js";
import { ConsoleError, checkArgs, elementOf, freeBuiltin, runBuiltin, runFree, sameValue } from "./builtins.js";
import { type ConsoleAudience, type ConsoleEntity, type ConsoleRegistry, resolveName } from "./registry.js";
import { shownText } from "./shown.js";

/** What an action answers anywhere but a script's own statement. */
export const DOING_REFUSED = "an action is a statement of its own";

export const CONSOLE_STEPS_MAX = 100_000;

/** Defers entity member lookup. */
export class EntityRef {
	constructor(readonly entity: ConsoleEntity) {}
}

export interface ConsoleStatementResult {
	value: unknown;
	type?: string;
	assigned?: string;
	start: number;
	end: number;
}

export type ConsoleResult = { ok: true; results: ConsoleStatementResult[] } | { ok: false; issue: ConsoleIssue };

export interface ConsoleVariable {
	value: unknown;
	type?: string;
	shown?: string;
}

export type ConsoleNodeResult = { ok: true; value: unknown; type?: string } | { ok: false; issue: ConsoleIssue };

export interface ConsoleEvalOptions {
	stepsMax?: number;
	/** Cross-call saved values. */
	variables?: Readonly<Record<string, ConsoleVariable>>;
	/** Refuses every slow member. */
	noSlow?: boolean;
}

class Located extends ConsoleError {
	constructor(
		code: string,
		message: string,
		readonly start: number,
		readonly end: number,
	) {
		super(code, message);
	}
}

const isRecord = (value: unknown): value is Record<string, unknown> =>
	typeof value === "object" && value !== null && !Array.isArray(value) && !(value instanceof EntityRef);

const kindOf = (value: unknown): string =>
	value === null || value === undefined
		? "none"
		: Array.isArray(value)
			? "a list"
			: value instanceof EntityRef
				? "an entity"
				: typeof value === "object"
					? "a record"
					: typeof value === "string"
						? "text"
						: typeof value === "number"
							? "a number"
							: "true or false";

/** Return detached read values. */
const settle = async (value: unknown): Promise<unknown> => {
	const held = await value;
	return held === undefined ? null : structuredClone(held);
};

function reader(registry: ConsoleRegistry, audience: ConsoleAudience, options: ConsoleEvalOptions) {
	const stepsMax = options.stepsMax ?? CONSOLE_STEPS_MAX;
	// Saves feed later statements.
	const variables = new Map<string, ConsoleVariable>(Object.entries(options.variables ?? {}));
	const isEntity = (name: string): boolean =>
		resolveName(registry, audience, name, () => undefined).kind === "entity";
	let steps = 0;
	let slow = 0;
	const types = new WeakMap<object, string>();
	const typed = (value: unknown, type: string | undefined): unknown => {
		if (type && typeof value === "object" && value !== null) types.set(value, type);
		return value;
	};
	const typeOf = (value: unknown) => (typeof value === "object" && value !== null ? types.get(value) : undefined);
	const step = (count = 1) => {
		steps += count;
		if (steps > stepsMax) throw new ConsoleError("too_big", `ran past ${stepsMax} steps`);
	};

	const fail = (node: { start: number; end: number }, code: string, message: string): never => {
		throw new Located(code, message, node.start, node.end);
	};

	const member = async (node: ConsoleNode & { kind: "member" }): Promise<unknown> => {
		const target = await walk(node.target);
		if (target instanceof EntityRef) {
			const found = Object.hasOwn(target.entity.members, node.name)
				? target.entity.members[node.name]
				: undefined;
			if (!found) fail(node, "no_member", `${target.entity.name} has no ${node.name}`);
			if (found?.kind === "doing") fail(node, "doing", DOING_REFUSED);
			if (found?.kind === "method")
				fail(node, "is_method", `${target.entity.name}.${node.name} is a method; call it with ()`);
			return found?.kind === "property" ? typed(await settle(found.get()), found.type) : null;
		}
		if (isRecord(target)) {
			if (!Object.hasOwn(target, node.name)) fail(node, "no_member", `no field ${node.name}`);
			return target[node.name];
		}
		return fail(node, "wrong_type", `${kindOf(target)} has no fields`);
	};

	const free = async (node: ConsoleNode & { kind: "call" }, name: string): Promise<unknown> => {
		if (isEntity(name)) return fail(node, "is_entity", `${name} is an entity; pick a member`);
		const builtin = freeBuiltin(name);
		if (!builtin) return fail(node.target, "unknown_name", `unknown function ${name}()`);
		try {
			if (!builtin.lazy) {
				const args: unknown[] = [];
				for (const arg of node.args) args.push(scalar(arg, await walk(arg)));
				return runFree(builtin, args, step);
			}
			const [when, ...branches] = node.args;
			const held = when ? scalar(when, await walk(when)) : undefined;
			checkArgs(builtin, [held, ...branches.map(() => null)]);
			const chosen = branches[held ? 0 : 1];
			return chosen ? await walk(chosen) : null;
		} catch (error) {
			if (error instanceof ConsoleError && !(error instanceof Located))
				return fail(node, error.code, error.message);
			throw error;
		}
	};

	const call = async (node: ConsoleNode & { kind: "call" }): Promise<unknown> => {
		if (node.target.kind === "ident") return free(node, node.target.name);
		if (node.target.kind !== "member") return fail(node, "not_callable", "only a name can be called");
		const owner = await walk(node.target.target);
		const name = node.target.name;
		const args: unknown[] = [];
		for (const arg of node.args) args.push(await walk(arg));
		if (owner instanceof EntityRef) {
			const found = Object.hasOwn(owner.entity.members, name) ? owner.entity.members[name] : undefined;
			if (!found) return fail(node.target, "no_member", `${owner.entity.name} has no ${name}`);
			if (found.kind === "property")
				return fail(node, "not_callable", `${owner.entity.name}.${name} is not a method`);
			if (found.kind === "doing") return fail(node, "doing", DOING_REFUSED);
			const required = found.params.filter((param) => !param.optional).length;
			if (args.length < required || args.length > found.params.length) {
				return fail(
					node,
					"wrong_args",
					`${owner.entity.name}.${name} takes ${required === found.params.length ? required : `${required} to ${found.params.length}`} arguments`,
				);
			}
			for (const [at, param] of found.params.entries()) {
				if (at >= args.length) break;
				const checked = param.schema.safeParse(args[at]);
				if (!checked.success) {
					return fail(
						node.args[at] ?? node,
						"wrong_args",
						`${owner.entity.name}.${name}: ${param.name} must be ${param.type}`,
					);
				}
				args[at] = checked.data;
			}
			if (found.slow && options.noSlow) return fail(node, "too_slow", "too slow to read here");
			if (found.slow && ++slow > 1) return fail(node, "too_slow", "one slow read per expression");
			try {
				return typed(await settle(found.call(args)), found.returns);
			} catch (error) {
				if (error instanceof ConsoleError && !(error instanceof Located))
					return fail(node, error.code, error.message);
				throw error;
			}
		}
		try {
			const result = runBuiltin(name, owner, typeOf(owner), args, step);
			return typed(result.value, result.type);
		} catch (error) {
			if (error instanceof ConsoleError) return fail(node, error.code, error.message);
			throw error;
		}
	};

	const index = async (node: ConsoleNode & { kind: "index" }): Promise<unknown> => {
		const target = await walk(node.target);
		const key = node.index ? await walk(node.index) : null;
		if (Array.isArray(target)) {
			if (!Number.isInteger(key)) return fail(node, "wrong_type", "a list is indexed by a whole number");
			const at = (key as number) < 0 ? target.length + (key as number) : (key as number);
			if (at < 0 || at >= target.length)
				return fail(node, "out_of_range", `index ${key} is outside ${target.length} items`);
			return typed(target[at], elementOf(typeOf(target)));
		}
		if (isRecord(target)) {
			if (typeof key !== "string") return fail(node, "wrong_type", "a record is indexed by text");
			if (!Object.hasOwn(target, key)) return fail(node, "no_member", `no field ${key}`);
			return target[key];
		}
		return fail(node, "wrong_type", `${kindOf(target)} cannot be indexed`);
	};

	const finite = (node: ConsoleNode, value: number): number =>
		Number.isFinite(value) ? value : fail(node, "too_big", "number out of range");

	const scalar = (node: ConsoleNode, value: unknown): unknown => {
		if (value instanceof EntityRef) fail(node, "is_entity", `${value.entity.name} is an entity; pick a member`);
		return value;
	};

	const walk = async (node: ConsoleNode): Promise<unknown> => {
		step();
		switch (node.kind) {
			case "literal":
				return node.value;
			case "template": {
				let text = "";
				for (const piece of node.pieces) {
					if (piece.kind !== "placeholder") {
						text += piece.value;
						continue;
					}
					const inner = piece.node;
					if (!inner || piece.broken) return fail(piece, "incomplete", "a placeholder here cannot be read");
					const named =
						inner.kind === "ident"
							? resolveName(registry, audience, inner.name, (name) => variables.get(name))
							: null;
					const shown = named?.kind === "held" ? named.held.shown : undefined;
					if (shown !== undefined) {
						text += shown;
						continue;
					}
					const value = scalar(inner, await walk(inner));
					text += shownText(value) ?? fail(inner, "wrong_type", `${kindOf(value)} has no short form`);
				}
				return text;
			}
			case "ident": {
				const meaning = resolveName(registry, audience, node.name, (name) => variables.get(name));
				if (meaning.kind === "entity") return new EntityRef(meaning.entity);
				return meaning.kind === "held"
					? typed(meaning.held.value, meaning.held.type)
					: fail(node, "unknown_name", `no entity or variable ${node.name}`);
			}
			case "member":
				return member(node);
			case "call":
				return call(node);
			case "index":
				return index(node);
			case "unary": {
				const operand = scalar(node.operand, await walk(node.operand));
				if (node.op === "!") {
					return typeof operand === "boolean"
						? !operand
						: fail(node, "wrong_type", `! needs true or false, not ${kindOf(operand)}`);
				}
				return typeof operand === "number"
					? finite(node, -operand)
					: fail(node, "wrong_type", `- needs a number, not ${kindOf(operand)}`);
			}
			case "binary": {
				if (node.op === "and" || node.op === "or") {
					const first = scalar(node.left, await walk(node.left));
					if (typeof first !== "boolean") {
						return fail(node.left, "wrong_type", `${node.op} needs true or false, not ${kindOf(first)}`);
					}
					if (first === (node.op === "or")) return first;
					const second = scalar(node.right, await walk(node.right));
					return typeof second === "boolean"
						? second
						: fail(node.right, "wrong_type", `${node.op} needs true or false, not ${kindOf(second)}`);
				}
				const left = scalar(node.left, await walk(node.left));
				const right = scalar(node.right, await walk(node.right));
				if (node.op === "==") return sameValue(left, right);
				if (node.op === "!=") return !sameValue(left, right);
				if (node.op === "+" && typeof left === "string" && typeof right === "string") return left + right;
				if (typeof left !== "number" || typeof right !== "number") {
					return fail(
						node,
						"wrong_type",
						`${node.op} needs two numbers, not ${kindOf(left)} and ${kindOf(right)}`,
					);
				}
				switch (node.op) {
					case "<":
						return left < right;
					case ">":
						return left > right;
					case "<=":
						return left <= right;
					case ">=":
						return left >= right;
					case "+":
						return finite(node, left + right);
					case "-":
						return finite(node, left - right);
					case "*":
						return finite(node, left * right);
					default:
						return right === 0
							? fail(node, "division_by_zero", "division by zero")
							: finite(node, left / right);
				}
			}
			case "list": {
				const items: unknown[] = [];
				for (const item of node.items) items.push(scalar(item, await walk(item)));
				return items;
			}
			case "dict": {
				const record: Record<string, unknown> = Object.create(null);
				for (const entry of node.entries) record[entry.key] = scalar(entry.value, await walk(entry.value));
				return record;
			}
		}
	};

	return { walk, typeOf, isEntity, variables, fail };
}

function issueOf(error: unknown, length: number): ConsoleIssue {
	if (error instanceof Located) {
		return { code: error.code, start: error.start, end: error.end, message: error.message };
	}
	if (error instanceof ConsoleError) return { code: error.code, start: 0, end: length, message: error.message };
	const message = error instanceof Error ? error.message : String(error);
	return { code: "failed", start: 0, end: length, message: `the read failed: ${message}` };
}

export async function evaluateNode(
	node: ConsoleNode,
	length: number,
	registry: ConsoleRegistry,
	audience: ConsoleAudience,
	options: ConsoleEvalOptions = {},
): Promise<ConsoleNodeResult> {
	const { walk, typeOf, fail } = reader(registry, audience, options);
	try {
		const value = await walk(node);
		if (value instanceof EntityRef) fail(node, "is_entity", `${value.entity.name} is an entity; pick a member`);
		const type = typeOf(value);
		return { ok: true, value, ...(type ? { type } : {}) };
	} catch (error) {
		return { ok: false, issue: issueOf(error, length) };
	}
}

export async function evaluateConsole(
	source: string,
	registry: ConsoleRegistry,
	audience: ConsoleAudience,
	options: ConsoleEvalOptions = {},
): Promise<ConsoleResult> {
	const parsed = parseConsole(source);
	const first = parsed.issues[0];
	if (first) return { ok: false, issue: first };
	if (parsed.statements.length === 0)
		return { ok: false, issue: { code: "empty", start: 0, end: 0, message: "nothing to read" } };
	const { walk, typeOf, isEntity, variables, fail } = reader(registry, audience, options);
	try {
		const results: ConsoleStatementResult[] = [];
		for (const { node, assign, start, end } of parsed.statements) {
			if (assign && !isConsoleVariableName(assign.name))
				throw new Located(
					"bad_name",
					"a saved name is at most 32 letters, digits or _",
					assign.start,
					assign.end,
				);
			if (assign && isEntity(assign.name))
				throw new Located("name_taken", `${assign.name} is an entity`, assign.start, assign.end);
			const value = await walk(node);
			if (assign && value instanceof EntityRef)
				fail(node, "is_entity", "an entity cannot be saved; pick a member");
			const type = typeOf(value);
			if (assign) variables.set(assign.name, { value, ...(type ? { type } : {}) });
			results.push({
				value,
				...(type ? { type } : {}),
				...(assign ? { assigned: assign.name } : {}),
				start,
				end,
			});
		}
		return { ok: true, results };
	} catch (error) {
		return { ok: false, issue: issueOf(error, source.length) };
	}
}
