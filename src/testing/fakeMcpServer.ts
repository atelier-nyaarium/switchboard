// An MCP server behind an injected fetch.

export interface FakeMcpRequest {
	method: string;
	params: Record<string, unknown>;
	headers: Headers;
}

export interface FakeMcpOptions {
	/** `legacy` refuses a call before its handshake. */
	era?: "modern" | "legacy";
	streamed?: boolean;
	key?: string;
	tools?: Record<string, unknown>[];
	call?: (name: string, args: Record<string, unknown>) => Record<string, unknown> | Promise<Record<string, unknown>>;
}

const READ = { name: "health", inputSchema: { type: "object" }, annotations: { readOnlyHint: true } };

export function fakeMcpServer(options: FakeMcpOptions = {}) {
	const requests: FakeMcpRequest[] = [];
	const state = { ...options, down: false };
	let session = 0;

	const reply = (id: unknown, body: object, headers: Record<string, string> = {}): Response => {
		const text = JSON.stringify({ jsonrpc: "2.0", id, ...body });
		if (!state.streamed) return new Response(text, { headers: { "content-type": "application/json", ...headers } });
		const progress = `event: message\ndata: {"jsonrpc":"2.0","method":"notifications/progress"}\n\n`;
		return new Response(`${progress}event: message\ndata: ${text}\n\n`, {
			headers: { "content-type": "text/event-stream", ...headers },
		});
	};

	const fetch = async (_url: string, init: RequestInit): Promise<Response> => {
		if (state.down) throw new TypeError("connection refused");
		const headers = new Headers(init.headers);
		const { id, method, params = {} } = JSON.parse(String(init.body));
		requests.push({ method, params, headers });
		if (state.key !== undefined && headers.get("authorization") !== `Bearer ${state.key}`)
			return new Response("", { status: 401 });
		if (state.era === "legacy") {
			if (method === "initialize") {
				session += 1;
				return reply(id, { result: { protocolVersion: "2025-06-18" } }, { "mcp-session-id": `s${session}` });
			}
			if (method.startsWith("notifications/")) return new Response("", { status: 202 });
			const held = headers.get("mcp-session-id");
			if (held === null) return new Response("no session", { status: 400 });
			if (held !== `s${session}`) return new Response("", { status: 404 });
		}
		if (method === "tools/list") return reply(id, { result: { tools: state.tools ?? [READ] } });
		if (method !== "tools/call") return reply(id, { error: { code: -32601 } });
		const result = (await state.call?.(params.name, params.arguments)) ?? { structuredContent: { ok: true } };
		return reply(id, { result });
	};

	return {
		fetch,
		requests,
		state,
		/** Forgets every session. */
		restart: () => {
			session += 1;
		},
	};
}

export type FakeMcpServer = ReturnType<typeof fakeMcpServer>;
