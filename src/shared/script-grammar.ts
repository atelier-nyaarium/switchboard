import {
	type ConsoleIssue,
	type ConsoleNode,
	ConsoleParser,
	type ConsoleToken,
	lexScript,
} from "./live-console-grammar.js";
import { SCRIPT_SOURCE_MAX } from "./schemasFunction.js";

export const SCRIPT_RESERVED = [
	"if",
	"else",
	"switch",
	"case",
	"default",
	"try",
	"catch",
	"while",
	"do",
	"for",
	"break",
	"continue",
	"return",
	"throw",
	"wait",
	"parallel",
	"start",
	"await",
	"all",
	"any",
] as const;
export type ScriptWord = (typeof SCRIPT_RESERVED)[number];

/** Parser stack guard. */
export const SCRIPT_BLOCKS_MAX = 256;
export const SCRIPT_STATEMENT_NODES_MAX = 4_096;

const RESERVED = new Set<string>(SCRIPT_RESERVED);

export const opensStatement = (name: string): boolean => RESERVED.has(name);

interface Span {
	start: number;
	end: number;
}

export interface ScriptBlock extends Span {
	steps: ScriptNode[];
}

export type ScriptIf = Span & { kind: "if"; condition: ConsoleNode; then: ScriptBlock; else?: ScriptBlock | ScriptIf };

export interface ScriptCase extends Span {
	values: ConsoleNode[];
	body: ScriptBlock;
}

export type ScriptSwitch = Span & {
	kind: "switch";
	subject: ConsoleNode;
	cases: ScriptCase[];
	default?: ScriptBlock;
};

type ScriptName = Span & { text: string };

export interface ScriptAssign {
	name: ScriptName;
	value: ConsoleNode;
}

export type ScriptLoop = Span & { kind: "loop"; body: ScriptBlock } & (
		| { mode: "while" | "do_while"; condition: ConsoleNode }
		| { mode: "for"; init?: ScriptAssign; condition: ConsoleNode; increment?: ScriptAssign }
		| { mode: "each"; name: ScriptName; list: ConsoleNode }
	);

export type ScriptNode =
	| ScriptIf
	| ScriptSwitch
	| ScriptLoop
	| (Span &
			(
				| { kind: "comment"; text: string }
				| { kind: "variable"; name: Span & { text: string }; value: ConsoleNode }
				| { kind: "expression"; node: ConsoleNode }
				| { kind: "try"; body: ScriptBlock; catch: ScriptBlock }
				| { kind: "parallel"; body: ScriptBlock }
				| { kind: "start"; as?: Span & { text: string }; body: ScriptBlock }
				| { kind: "await"; as?: Span & { text: string }; task: ConsoleNode }
				| { kind: "return" }
				| { kind: "break" }
				| { kind: "continue" }
				| { kind: "throw"; text?: ConsoleNode }
				| { kind: "wait"; minutes: ConsoleNode }
			));

export interface ScriptTree {
	steps: ScriptNode[];
	issues: ConsoleIssue[];
}

const commentText = (comment: ConsoleToken): string => {
	const line = comment.text.slice(2);
	return line.startsWith(" ") ? line.slice(1) : line;
};

class ScriptParser extends ConsoleParser {
	private blocks = 0;

	private get next(): ConsoleToken | undefined {
		return this.tokens[this.at];
	}

	private word(text: string): boolean {
		return this.next?.kind === "ident" && this.next.text === text;
	}

	private lines(): void {
		while (this.next?.kind === "newline") this.at++;
	}

	private get last(): number {
		return this.tokens[this.at - 1]?.end ?? 0;
	}

	private statements(): ScriptNode[] {
		const steps: ScriptNode[] = [];
		while (true) {
			this.lines();
			const token = this.next;
			if (!token || this.is("}")) return steps;
			const faults = this.faults;
			const began = this.at;
			this.fresh();
			const read = this.statement(token);
			if (this.faults === faults) {
				steps.push(...read);
				continue;
			}
			this.recover();
			if (this.at === began) this.at++;
		}
	}

	private recover(): void {
		let depth = 0;
		while (this.next) {
			const token = this.next;
			if (token.kind === "newline" && depth === 0) return;
			if (token.kind === "punct" && token.text === "{") depth++;
			if (token.kind === "punct" && token.text === "}") {
				if (depth === 0) return;
				depth--;
			}
			this.at++;
		}
	}

	private ended(): boolean {
		const token = this.next;
		if (!token || token.kind === "newline" || token.kind === "comment" || this.is("}")) return true;
		this.issue("unexpected", token.start, token.end, `unexpected ${token.text}`);
		return false;
	}

	private statement(first: ConsoleToken): ScriptNode[] {
		if (first.kind === "comment") return [this.comment()];
		if (this.is("{")) {
			this.issue("unexpected", first.start, first.end, "a { opens nothing here");
			return [];
		}
		const blocky =
			first.kind === "ident" && ["if", "switch", "try", "parallel", "while", "for"].includes(first.text);
		const faults = this.faults;
		const step = first.kind === "ident" && RESERVED.has(first.text) ? this.worded(first) : this.plain(first);
		// Faults say so once.
		if (!step || this.faults !== faults) return [];
		if (blocky) return [step];
		if (!this.ended()) return [];
		// A trailing comment precedes its statement.
		const trailing = this.next;
		if (trailing?.kind !== "comment") return [step];
		this.at++;
		return [{ kind: "comment", text: commentText(trailing), start: trailing.start, end: trailing.end }, step];
	}

	private comment(): ScriptNode {
		const first = this.next as ConsoleToken;
		const lines: string[] = [];
		let last = first;
		while (this.next?.kind === "comment") {
			last = this.next;
			lines.push(commentText(last));
			this.at++;
			const follows = this.tokens[this.at]?.kind === "newline" && this.tokens[this.at + 1]?.kind === "comment";
			if (!follows) break;
			this.at++;
		}
		return { kind: "comment", text: lines.join("\n"), start: first.start, end: last.end };
	}

	private plain(first: ConsoleToken): ScriptNode | null {
		const equals = this.tokens[this.at + 1];
		if (first.kind === "ident" && equals?.kind === "op" && equals.text === "=") {
			this.at += 2;
			const name = { text: first.text, start: first.start, end: first.end };
			const word = this.next;
			if (word?.kind === "ident" && (word.text === "start" || word.text === "await")) {
				const step = this.worded(word);
				return step && (step.kind === "start" || step.kind === "await")
					? { ...step, as: name, start: first.start }
					: step;
			}
			const value = this.expression();
			return { kind: "variable", name, value, start: first.start, end: value.end };
		}
		const node = this.expression();
		return { kind: "expression", node, start: first.start, end: node.end };
	}

	private parenthesized(word: ConsoleToken, missing: string, empty: string): ConsoleNode | null {
		const open = this.next;
		if (!open || !this.is("(")) {
			const stray = open && open.kind !== "newline" && !this.is("{") ? open : word;
			this.issue("incomplete", stray.start, stray.end, missing);
			return null;
		}
		this.at++;
		if (this.is(")")) {
			this.issue("incomplete", open.start, (this.next as ConsoleToken).end, empty);
			return null;
		}
		return this.enclosed(")", open.start);
	}

	private block(after: ConsoleToken): ScriptBlock | null {
		const from = this.at;
		this.lines();
		const open = this.next;
		if (!open || !this.is("{")) {
			this.at = from;
			this.issue("incomplete", after.start, after.end, "expected {");
			return null;
		}
		if (this.blocks >= SCRIPT_BLOCKS_MAX) {
			this.issue("too_big", open.start, open.end, `blocks nest more than ${SCRIPT_BLOCKS_MAX} deep`);
			return null;
		}
		this.at++;
		this.blocks++;
		const steps = this.statements();
		this.blocks--;
		const close = this.next;
		if (!close) {
			this.issue("incomplete", after.start, after.end, "missing } to close this block");
			return null;
		}
		this.at++;
		return { steps, start: open.start, end: close.end };
	}

	private follows(text: string): ConsoleToken | null {
		const from = this.at;
		this.lines();
		const token = this.next;
		if (token && this.word(text)) {
			this.at++;
			return token;
		}
		this.at = from;
		return null;
	}

	private conditional(word: ConsoleToken): ScriptIf | null {
		const condition = this.parenthesized(
			word,
			"a condition is missing: if (condition) {",
			"write the condition in ( )",
		);
		const then = condition && this.block(word);
		if (!condition || !then) return null;
		const other = this.follows("else");
		if (!other) return { kind: "if", condition, then, start: word.start, end: then.end };
		const again = this.next;
		if (again && this.word("if")) {
			this.at++;
			const elseIf = this.conditional(again);
			return elseIf && { kind: "if", condition, then, else: elseIf, start: word.start, end: elseIf.end };
		}
		const elseSteps = this.block(other);
		return elseSteps && { kind: "if", condition, then, else: elseSteps, start: word.start, end: elseSteps.end };
	}

	private punct(text: string, message: string): boolean {
		if (this.is(text)) {
			this.at++;
			return true;
		}
		const at = this.next ?? this.tokens[this.at - 1];
		this.issue("incomplete", at?.start ?? 0, at?.end ?? 0, message);
		return false;
	}

	/** `name = value`, when one stands here. */
	private assigned(): ScriptAssign | undefined {
		const [name, equals] = this.tokens.slice(this.at, this.at + 2);
		if (name?.kind !== "ident" || equals?.kind !== "op" || equals.text !== "=") return undefined;
		this.at += 2;
		return { name: { text: name.text, start: name.start, end: name.end }, value: this.expression() };
	}

	private looped(word: ConsoleToken): ScriptLoop | null {
		const { start } = word;
		const header = "write for (variable in list) or for (i = 0; i < n; i = i + 1)";
		if (!this.punct("(", header)) return null;
		const [name, within] = this.tokens.slice(this.at, this.at + 2);
		if (name?.kind === "ident" && within?.kind === "ident" && within.text === "in") {
			this.at += 2;
			const list = this.expression();
			if (!this.punct(")", header)) return null;
			const body = this.block(word);
			const named = { text: name.text, start: name.start, end: name.end };
			return body && { kind: "loop", mode: "each", name: named, list, body, start, end: body.end };
		}
		const init = this.assigned();
		if (!this.punct(";", header)) return null;
		const condition = this.expression();
		if (!this.punct(";", header)) return null;
		const increment = this.assigned();
		if (!this.punct(")", header)) return null;
		const body = this.block(word);
		return (
			body && {
				kind: "loop",
				mode: "for",
				...(init ? { init } : {}),
				condition,
				...(increment ? { increment } : {}),
				body,
				start,
				end: body.end,
			}
		);
	}

	/** Value-less case syntax. */
	private casing(word: ConsoleToken): ScriptCase | null {
		this.at++;
		const values: ConsoleNode[] = [];
		while (values.length > 0 || !this.is("{")) {
			const token = this.next;
			if (!token || token.kind === "newline" || token.kind === "comment" || this.is("{")) {
				this.issue("incomplete", word.start, word.end, 'a case needs its values: case "a", "b" {');
				return null;
			}
			values.push(this.expression());
			if (!this.is(",")) break;
			this.at++;
		}
		const body = this.block(word);
		return body && { values, body, start: word.start, end: body.end };
	}

	private switched(word: ConsoleToken): ScriptSwitch | null {
		const subject = this.parenthesized(
			word,
			"a subject is missing: switch (subject) {",
			"write the subject in ( )",
		);
		if (!subject) return null;
		const from = this.at;
		this.lines();
		if (!this.is("{")) {
			this.at = from;
			this.issue("incomplete", word.start, word.end, "expected {");
			return null;
		}
		this.at++;
		const faults = this.faults;
		const cases: ScriptCase[] = [];
		let fallback: ScriptBlock | undefined;
		while (true) {
			this.lines();
			const token = this.next;
			if (!token) {
				if (this.faults === faults)
					this.issue("incomplete", word.start, word.end, "missing } to close this block");
				return null;
			}
			if (this.is("}")) {
				this.at++;
				return {
					kind: "switch",
					subject,
					cases,
					...(fallback ? { default: fallback } : {}),
					start: word.start,
					end: token.end,
				};
			}
			const before = this.faults;
			if (fallback) this.issue("unexpected", token.start, token.end, "default comes last");
			else if (this.word("case")) {
				const read = this.casing(token);
				if (read) cases.push(read);
			} else if (this.word("default")) {
				this.at++;
				fallback = this.block(token) ?? undefined;
			} else this.issue("unexpected", token.start, token.end, "a switch holds case and default");
			if (this.faults !== before) this.recover();
		}
	}

	private worded(word: ConsoleToken): ScriptNode | null {
		this.at++;
		const { start } = word;
		switch (word.text as ScriptWord) {
			case "if":
				return this.conditional(word);
			case "switch":
				return this.switched(word);
			case "case":
				this.issue("unexpected", word.start, word.end, "a case must be inside a switch");
				return null;
			case "default":
				this.issue("unexpected", word.start, word.end, "a default must be inside a switch");
				return null;
			case "try": {
				const body = this.block(word);
				if (!body) return null;
				const caught = this.follows("catch");
				if (!caught) {
					this.issue("incomplete", word.start, word.end, "a try needs its catch (e) { }");
					return null;
				}
				const [open, name, close] = this.tokens.slice(this.at, this.at + 3);
				const punct = (token: ConsoleToken | undefined, text: string) =>
					token?.kind === "punct" && token.text === text;
				const named = punct(open, "(") && name?.kind === "ident" && name.text === "e" && punct(close, ")");
				if (!named) {
					this.issue("unexpected", caught.start, this.next?.end ?? caught.end, "write catch (e)");
					return null;
				}
				this.at += 3;
				const catchSteps = this.block(caught);
				return catchSteps && { kind: "try", body, catch: catchSteps, start, end: catchSteps.end };
			}
			case "parallel": {
				const body = this.block(word);
				return body && { kind: "parallel", body, start, end: body.end };
			}
			case "start": {
				const from = this.at;
				this.lines();
				const opens = this.is("{");
				this.at = from;
				if (opens) {
					const body = this.block(word);
					return body && { kind: "start", body, start, end: body.end };
				}
				const open = this.next;
				// Lone statement as block.
				if (!open || open.kind === "newline" || open.kind === "comment" || this.is("}")) {
					this.issue("incomplete", word.start, word.end, "expected { } or a statement after start");
					return null;
				}
				// Any one statement, a worded one too.
				const only = open.kind === "ident" && RESERVED.has(open.text) ? this.worded(open) : this.plain(open);
				if (!only) return null;
				return {
					kind: "start",
					body: { steps: [only], start: only.start, end: only.end },
					start,
					end: only.end,
				};
			}
			case "await": {
				const said = this.next;
				if (!said || said.kind === "newline" || said.kind === "comment" || this.is("}")) {
					this.issue("incomplete", word.start, word.end, "expected a task after await");
					return null;
				}
				const task = this.expression();
				return { kind: "await", task, start, end: task.end };
			}
			case "while": {
				const condition = this.parenthesized(word, "write while (condition) {", "write the condition in ( )");
				const body = condition && this.block(word);
				return condition && body && { kind: "loop", mode: "while", condition, body, start, end: body.end };
			}
			case "do": {
				const body = this.block(word);
				if (!body) return null;
				const tail = this.follows("while");
				if (!tail) {
					this.issue("incomplete", word.start, word.end, "a do needs its while (condition)");
					return null;
				}
				const condition = this.parenthesized(tail, "write while (condition)", "write the condition in ( )");
				return condition && { kind: "loop", mode: "do_while", condition, body, start, end: this.last };
			}
			case "for":
				return this.looped(word);
			case "break":
			case "continue":
				return { kind: word.text as "break" | "continue", start, end: word.end };
			case "return":
				if (this.next && this.next.kind !== "newline" && this.next.kind !== "comment" && !this.is("}")) {
					this.issue("unexpected", this.next.start, this.next.end, "return stands alone");
					return null;
				}
				return { kind: "return", start, end: word.end };
			case "throw": {
				const said = this.next;
				if (!said || said.kind === "newline" || said.kind === "comment" || this.is("}")) {
					return { kind: "throw", start, end: word.end };
				}
				const text = this.expression();
				return { kind: "throw", text, start, end: text.end };
			}
			case "wait": {
				const minutes = this.parenthesized(word, "write wait(minutes)", "write wait(minutes)");
				return minutes && { kind: "wait", minutes, start, end: this.last };
			}
			case "else":
				this.issue("unexpected", word.start, word.end, "else without a matching if");
				return null;
			case "catch":
				this.issue("unexpected", word.start, word.end, "catch without a matching try");
				return null;
			default:
				this.issue("unexpected", word.start, word.end, `${word.text} is not supported`);
				return null;
		}
	}

	script(): ScriptNode[] {
		const steps = this.statements();
		while (this.next) {
			const stray = this.next;
			this.issue("unexpected", stray.start, stray.end, "unexpected }: there is nothing to close");
			this.at++;
			steps.push(...this.statements());
		}
		return steps;
	}
}

export function parseScriptSource(source: string): ScriptTree {
	if (source.length > SCRIPT_SOURCE_MAX) {
		const message = `longer than ${SCRIPT_SOURCE_MAX} characters`;
		return { steps: [], issues: [{ code: "too_big", start: 0, end: source.length, message }] };
	}
	const parser = new ScriptParser(lexScript(source), source.length, SCRIPT_STATEMENT_NODES_MAX);
	const steps = parser.script();
	return { steps, issues: parser.issues };
}
