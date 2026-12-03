// MCP over HTTP: tools listed and called.

import { type Ambient, linkedSignal } from "../../shared/ambient.js";
import {
	MCP_RESULT_MAX_BYTES,
	MCP_SCHEMA_MAX_BYTES,
	MCP_TOOLS_MAX,
	type McpFailure,
	type McpFailureCode,
	type McpTool,
} from "../../shared/schemasMcp.js";

/** Stateless: each request names its version. */
const MODERN = "2026-07-28";
/** The last revision with a handshake. */
const LEGACY = "2025-11-25";
/** Generic, so a server learns nothing. */
const CLIENT = { name: "mcp-client", version: "1.0.0" };
const CALL_MS = 15_000;
const LIST_MAX_BYTES = MCP_TOOLS_MAX * MCP_SCHEMA_MAX_BYTES * 2;
/** A result comes twice: structured, and as text. */
const CALL_MAX_BYTES = MCP_RESULT_MAX_BYTES * 3;

export class McpError extends Error {
	constructor(
		readonly code: McpFailureCode,
		readonly status?: number,
	) {
		super(code);
	}

	get failure(): McpFailure {
		return { code: this.code, ...(this.status === undefined ? {} : { status: this.status }) };
	}
}

export interface McpTarget {
	/** Its connection; one session each. */
	id: string;
	url: string;
	headers: Record<string, string>;
}

/** How a server is spoken to. */
type Legacy = { kind: "legacy"; version: string; session?: string };
type Era = { kind: "modern" } | Legacy;

const sessionHeaders = ({ version, session }: Legacy): Record<string, string> => ({
	"MCP-Protocol-Version": version,
	...(session === undefined ? {} : { "Mcp-Session-Id": session }),
});

interface RpcAnswer {
	status: number;
	headers: Headers;
	message: { result?: Record<string, unknown>; error?: { code?: unknown } } | null;
}

export interface McpClientDeps {
	fetch: (url: string, init: RequestInit) => Promise<Response>;
	ambient: Pick<Ambient, "setTimer" | "clearTimer">;
}

const record = (value: unknown): Record<string, unknown> | null =>
	value !== null && typeof value === "object" && !Array.isArray(value) ? (value as Record<string, unknown>) : null;

const bytesOf = (value: unknown): number => Buffer.byteLength(JSON.stringify(value) ?? "null");

/** A header value the spec allows. */
const headerText = (value: string): string =>
	/^[\x21-\x7e]+$/.test(value) ? value : `=?base64?${Buffer.from(value).toString("base64")}?=`;

const parse = (text: string): unknown => {
	try {
		return JSON.parse(text);
	} catch {
		return null;
	}
};

/** One event's data, joined. */
const eventData = (event: string): string =>
	event
		.split(/\r\n|\r|\n/)
		.filter((line) => line.startsWith("data:"))
		.map((line) => line.slice(5).replace(/^ /, ""))
		.join("\n");

/** Reads until the answer to `id`, within `max` bytes. */
async function answerIn(response: Response, id: number | null, max: number): Promise<RpcAnswer["message"]> {
	const streamed = response.headers.get("content-type")?.includes("text/event-stream") ?? false;
	const reader = response.body?.getReader();
	if (!reader) return null;
	const decoder = new TextDecoder();
	const answers = (value: unknown) => {
		const message = record(value);
		return message && message.id === id && ("result" in message || "error" in message) ? message : null;
	};
	let text = "";
	let bytes = 0;
	try {
		for (;;) {
			const { done, value } = await reader.read();
			if (value) {
				bytes += value.byteLength;
				if (bytes > max) throw new McpError("too_large");
				text += decoder.decode(value, { stream: true });
			}
			if (streamed) {
				const events = (done ? `${text}\n\n` : text).split(/\r\n\r\n|\n\n|\r\r/);
				text = events.pop() ?? "";
				for (const event of events) {
					const found = answers(parse(eventData(event)));
					if (found) return found as RpcAnswer["message"];
				}
			}
			if (done) return streamed ? null : (answers(parse(text)) as RpcAnswer["message"]);
		}
	} finally {
		await reader.cancel().catch(() => {});
	}
}

export function createMcpClient(deps: McpClientDeps) {
	const eras = new Map<string, Era>();
	let lastId = 0;

	async function post(
		target: McpTarget,
		body: Record<string, unknown>,
		headers: Record<string, string>,
		signal: AbortSignal,
		max: number,
	): Promise<RpcAnswer> {
		const response = await deps.fetch(target.url, {
			method: "POST",
			// A redirect would carry the key elsewhere.
			redirect: "manual",
			headers: {
				Accept: "application/json, text/event-stream",
				"Content-Type": "application/json",
				...headers,
				...target.headers,
			},
			body: JSON.stringify({ jsonrpc: "2.0", ...body }),
			signal,
		});
		const id = typeof body.id === "number" ? body.id : null;
		return { status: response.status, headers: response.headers, message: await answerIn(response, id, max) };
	}

	function send(target: McpTarget, era: Era, method: string, params: object, signal: AbortSignal, max: number) {
		lastId += 1;
		if (era.kind === "legacy") {
			return post(target, { id: lastId, method, params }, sessionHeaders(era), signal, max);
		}
		const name = (params as { name?: unknown }).name;
		const _meta = {
			"io.modelcontextprotocol/protocolVersion": MODERN,
			"io.modelcontextprotocol/clientCapabilities": {},
			"io.modelcontextprotocol/clientInfo": CLIENT,
		};
		const headers: Record<string, string> = { "MCP-Protocol-Version": MODERN, "Mcp-Method": method };
		if (typeof name === "string") headers["Mcp-Name"] = headerText(name);
		return post(target, { id: lastId, method, params: { ...params, _meta } }, headers, signal, max);
	}

	/** The handshake older servers need. */
	async function shake(target: McpTarget, signal: AbortSignal): Promise<Era> {
		lastId += 1;
		const params = { protocolVersion: LEGACY, capabilities: {}, clientInfo: CLIENT };
		const answer = await post(target, { id: lastId, method: "initialize", params }, {}, signal, CALL_MAX_BYTES);
		const { result } = settled(answer);
		const version = typeof result.protocolVersion === "string" ? result.protocolVersion : LEGACY;
		const session = answer.headers.get("mcp-session-id") ?? undefined;
		const era: Legacy = { kind: "legacy", version, ...(session === undefined ? {} : { session }) };
		await post(target, { method: "notifications/initialized" }, sessionHeaders(era), signal, CALL_MAX_BYTES);
		return era;
	}

	function settled(answer: RpcAnswer): { result: Record<string, unknown> } {
		const { status, message } = answer;
		if (status === 401 || status === 403) throw new McpError("unauthorized");
		if (message?.result) return { result: message.result };
		if (status === 404) throw new McpError("not_found");
		if (status < 200 || status >= 300) throw new McpError("status", status);
		throw new McpError("bad_answer");
	}

	/** Lists a first page, learning how the server is spoken to. */
	async function firstPage(target: McpTarget, signal: AbortSignal): Promise<{ era: Era; answer: RpcAnswer }> {
		const list = (era: Era) => send(target, era, "tools/list", {}, signal, LIST_MAX_BYTES);
		const held = eras.get(target.id);
		if (held) {
			const answer = await list(held);
			if (answer.message?.result) return { era: held, answer };
			eras.delete(target.id);
		}
		const modern = await list({ kind: "modern" });
		if (modern.message?.result || modern.status === 401 || modern.status === 403)
			return { era: { kind: "modern" }, answer: modern };
		const era = await shake(target, signal);
		return { era, answer: await list(era) };
	}

	async function bounded<T>(run: (signal: AbortSignal) => Promise<T>): Promise<T> {
		const link = linkedSignal(deps.ambient, { ms: CALL_MS, reason: "mcp request timed out" });
		try {
			const late = link.ended.then((): never => {
				throw new McpError("timeout");
			});
			return await Promise.race([run(link.signal), late]);
		} catch (error) {
			if (error instanceof McpError) throw error;
			throw new McpError(link.signal.aborted ? "timeout" : "unreachable");
		} finally {
			link.dispose();
		}
	}

	async function listAll(target: McpTarget, signal: AbortSignal): Promise<McpTool[]> {
		const { era, answer } = await firstPage(target, signal);
		let { result } = settled(answer);
		eras.set(target.id, era);
		const tools: McpTool[] = [];
		const cursors = new Set<string>();
		for (;;) {
			if (!Array.isArray(result.tools)) throw new McpError("bad_answer");
			for (const tool of result.tools) {
				const read = toolOf(tool);
				if (read) tools.push(read);
			}
			const cursor = result.nextCursor;
			if (tools.length >= MCP_TOOLS_MAX) return tools.slice(0, MCP_TOOLS_MAX);
			if (typeof cursor !== "string" || cursor === "" || cursors.has(cursor)) return tools;
			cursors.add(cursor);
			({ result } = settled(await send(target, era, "tools/list", { cursor }, signal, LIST_MAX_BYTES)));
		}
	}

	return {
		listTools: (target: McpTarget): Promise<McpTool[]> => bounded((signal) => listAll(target, signal)),

		/** Sent once; a server never spoken to is listed first. */
		callTool: (
			target: McpTarget,
			name: string,
			args: Record<string, unknown>,
			/** True just before the call leaves; false once a 404 proved it never ran. */
			sent?: (left: boolean) => void,
		): Promise<unknown> =>
			bounded(async (signal) => {
				const call = async () => {
					if (!eras.has(target.id)) await listAll(target, signal);
					const era = eras.get(target.id) ?? { kind: "modern" };
					const params = { name, arguments: args };
					// Past its bound, it never leaves.
					if (signal.aborted) throw new McpError("timeout");
					sent?.(true);
					return { era, answer: await send(target, era, "tools/call", params, signal, CALL_MAX_BYTES) };
				};
				let { era, answer } = await call();
				// An ended session; nothing ran.
				if (answer.status === 404 && era.kind === "legacy") {
					sent?.(false);
					eras.delete(target.id);
					({ era, answer } = await call());
				}
				// The next call lists first.
				if (!answer.message?.result) eras.delete(target.id);
				return toolValue(settled(answer).result);
			}),

		forget: (id: string): void => {
			eras.delete(id);
		},
	};
}

/** The structured value, else the text, read as JSON where it is. */
function toolValue(result: Record<string, unknown>): unknown {
	if (result.isError === true) throw new McpError("tool_error");
	// It asks for input, or names a task.
	if (result.resultType !== undefined && result.resultType !== "complete") throw new McpError("bad_answer");
	const texts = (Array.isArray(result.content) ? result.content : []).flatMap((block) => {
		const held = record(block);
		return held?.type === "text" && typeof held.text === "string" ? [held.text] : [];
	});
	const text = texts.join("\n");
	const value = result.structuredContent !== undefined ? result.structuredContent : (parse(text) ?? text);
	if (bytesOf(value) > MCP_RESULT_MAX_BYTES) throw new McpError("too_large");
	return value;
}

const TEXT_MAX = 1_000;

function toolOf(value: unknown): McpTool | null {
	const tool = record(value);
	if (!tool || typeof tool.name !== "string" || tool.name === "" || tool.name.length > 128) return null;
	const inputSchema = record(tool.inputSchema);
	// Its arguments would go in headers.
	if (JSON.stringify(inputSchema)?.includes('"x-mcp-header"')) return null;
	const hints = record(tool.annotations) ?? {};
	const readOnly = hints.readOnlyHint === true;
	const title = typeof tool.title === "string" ? tool.title : hints.title;
	return {
		name: tool.name,
		...(typeof title === "string" ? { title: title.slice(0, TEXT_MAX) } : {}),
		...(typeof tool.description === "string" ? { description: tool.description.slice(0, TEXT_MAX) } : {}),
		...(inputSchema && bytesOf(inputSchema) <= MCP_SCHEMA_MAX_BYTES ? { inputSchema } : {}),
		readOnly,
		destructive: !readOnly && hints.destructiveHint !== false,
	};
}

export type McpClient = ReturnType<typeof createMcpClient>;
