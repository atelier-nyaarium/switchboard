import { describe, expect, it } from "vitest";
import { NO_SILENCES } from "../gateway/computed/sensorSilence.js";
import { watchNotices } from "../gateway/computed/watchSilence.js";
import { mcpArgsIssue } from "../gateway/mcp/mcpArgs.js";
import { createMcpClient } from "../gateway/mcp/mcpClient.js";
import { createMcpService, mcpUrlFits } from "../gateway/mcp/mcpService.js";
import { watchesRead } from "../shared/automation-fit.js";
import type { DurableStore } from "../shared/durable-store.js";
import type { McpConnection, McpWatch } from "../shared/schemasMcp.js";
import { fakeAmbient } from "../testing/fakeAmbient.js";
import { type FakeMcpOptions, fakeMcpServer } from "../testing/fakeMcpServer.js";

const URL_ = "https://ops.test/mcp";
const ops: McpConnection = { name: "Ops", url: URL_, header: "Authorization", scheme: "Bearer" };
const health: McpWatch = { name: "Health", connection: "ops", tool: "health", args: {}, everyMin: 5 };
const tick = () => new Promise((resolve) => setTimeout(resolve, 0));

function world(options: FakeMcpOptions = {}) {
	const server = fakeMcpServer(options);
	let clock = 1_000_000;
	const ambient = fakeAmbient({ now: () => clock });
	const grants = new Map<string, string[]>();
	let stored: unknown;
	const store = {
		load: () => stored,
		saveChecked: (next: unknown) => {
			stored = structuredClone(next);
		},
	} as unknown as DurableStore;
	let landed = 0;
	let keyGate: Promise<void> = Promise.resolve();
	const holdKey = () => {
		let release = () => {};
		keyGate = new Promise<void>((resolve) => {
			release = resolve;
		});
		return release;
	};
	const service = createMcpService({
		store,
		ambient,
		client: createMcpClient({ fetch: server.fetch, ambient }),
		vault: {
			grant: (id, entries) => void grants.set(id, entries),
			read: async (_id, entry) => {
				await keyGate;
				return { kind: "released", value: `${entry}\n` };
			},
		},
		users: () => new Map([["Health", ["backlog"]]]),
		onLanded: () => {
			landed += 1;
		},
	});
	const connect = (entryId?: string, connection = ops) =>
		service.console({ kind: "mcp_connection_put", id: "ops", connection, baseRevision: 0, entryId });
	const watch = (over: Partial<McpWatch> = {}, id = "w1", baseRevision = 0) =>
		service.console({ kind: "mcp_watch_put", id, watch: { ...health, ...over }, baseRevision });
	const pass = async (ms: number) => {
		clock += ms;
		service.tick();
		for (let at = 0; at < 20; at++) await tick();
	};
	return { server, service, grants, connect, watch, pass, holdKey, landed: () => landed };
}

const calls = (w: ReturnType<typeof world>) => w.server.requests.filter((request) => request.method === "tools/call");

describe("an MCP server", () => {
	it.each([
		["stateless", {}],
		["stateless, streaming", { streamed: true }],
		["with a handshake", { era: "legacy" as const }],
		["with a handshake, streaming", { era: "legacy" as const, streamed: true }],
	])("%s: lists its tools and answers a watch", async (_name, options) => {
		const w = world({ ...options, call: () => ({ structuredContent: { backlog: 7 } }) });

		expect(await w.connect()).toMatchObject({ stored: true, row: { toolCount: 1 } });
		await w.watch();
		await w.pass(0);

		expect(w.service.result("Health")).toEqual({ value: { backlog: 7 } });
		expect(calls(w)).toHaveLength(1);
	});

	it("opens an ended session again, calling once more only since nothing ran", async () => {
		const w = world({ era: "legacy" });
		await w.connect();
		await w.watch();
		await w.pass(0);
		w.server.restart();
		await w.pass(6 * 60_000);

		expect(w.service.result("Health")).toEqual({ value: { ok: true } });
	});

	it("sends its key in the header it names, and says when the key is refused", async () => {
		const w = world({ key: "k1" });

		expect(await w.connect("k1")).toMatchObject({ row: { entryId: "k1", toolCount: 1 } });
		w.server.state.key = "k2";
		expect(await w.service.console({ kind: "mcp_tools", id: "ops" })).toMatchObject({
			failure: { code: "unauthorized" },
		});
	});

	it("refuses a save made over a key changed since, so a removed key stays removed", async () => {
		const w = world({ key: "k1" });
		await w.connect("k1");
		await w.service.console({ kind: "mcp_connection_put", id: "ops", connection: ops, baseRevision: 1 });
		const stale = await w.service.console({
			kind: "mcp_connection_put",
			id: "ops",
			connection: { ...ops, name: "Renamed" },
			baseRevision: 1,
			entryId: "k1",
		});

		expect(stale).toEqual({ stored: false, refusal: "changed" });
		expect(w.grants.get("mcp:ops")).toEqual([]);
	});

	it("reads a text answer as JSON where it is, else as the text", async () => {
		const texts = ['{"backlog":3}', "all good"];
		const w = world({ call: () => ({ content: [{ type: "text", text: texts.shift() }] }) });
		await w.connect();
		await w.watch();
		await w.pass(0);
		const first = w.service.result("Health");
		await w.pass(6 * 60_000);

		expect([first, w.service.result("Health")]).toEqual([{ value: { backlog: 3 } }, { value: "all good" }]);
	});

	it.each([
		["https://ops.test/mcp", true],
		["https://10.0.0.4:8443/mcp", true],
		["http://ops.test/mcp", false],
		["https://localhost:20000/", false],
		["https://127.1/", false],
		["https://[::1]/", false],
		["https://user:pass@ops.test/", false],
		["ops.test", false],
	])("takes the address %s: %s", (url, fits) => {
		expect(mcpUrlFits(url)).toBe(fits);
	});
});

describe("a watch", () => {
	it("polls on its interval, and reads as unknown once its result is three intervals old", async () => {
		const w = world();
		await w.connect();
		await w.watch();
		await w.pass(0);
		await w.pass(60_000);
		const early = calls(w).length;
		await w.pass(5 * 60_000);
		const due = calls(w).length;
		w.server.state.down = true;
		await w.pass(14 * 60_000);
		const held = w.service.result("Health");
		await w.pass(2 * 60_000);

		expect([early, due]).toEqual([1, 2]);
		expect(held).toEqual({ value: { ok: true } });
		expect(w.service.result("Health")).toEqual({ reason: "it failed: unreachable" });
	});

	it("never calls a tool that may write, and tries a failing one again sooner than its interval", async () => {
		const w = world({ tools: [{ name: "health", inputSchema: { type: "object" } }] });
		await w.connect();
		await w.watch({ everyMin: 60 });
		await w.pass(0);
		const refused = await w.service.console({ kind: "mcp_watch_read", id: "w1", poll: false });
		w.server.state.tools = [{ name: "health", annotations: { readOnlyHint: true } }];
		await w.service.console({ kind: "mcp_tools", id: "ops" });
		await w.pass(2 * 60_000);

		expect(refused).toMatchObject({ row: { failure: { code: "not_read_only" } } });
		expect(w.service.result("Health")).toEqual({ value: { ok: true } });
		expect(calls(w)).toHaveLength(1);
	});

	it("joins a poll in flight when asked to poll now", async () => {
		const answers: ((value: Record<string, unknown>) => void)[] = [];
		const w = world({ call: () => new Promise((resolve) => answers.push(resolve)) });
		await w.connect();
		await w.watch();
		await w.pass(0);
		const read = w.service.console({ kind: "mcp_watch_read", id: "w1", poll: true });
		await w.pass(0);
		answers[0]?.({ structuredContent: 7 });

		expect(await read).toMatchObject({ result: 7 });
		expect(calls(w)).toHaveLength(1);
	});

	it("drops a result that lands after an edit", async () => {
		const answers: ((value: Record<string, unknown>) => void)[] = [];
		const w = world({ call: () => new Promise((resolve) => answers.push(resolve)) });
		await w.connect();
		await w.watch();
		await w.pass(0);
		await w.watch({ args: { queue: "mail" } }, "w1", 1);
		answers[0]?.({ structuredContent: "old" });
		await w.pass(0);
		answers[1]?.({ structuredContent: "new" });
		await w.pass(0);

		expect(w.service.result("Health")).toEqual({ value: "new" });
	});

	it("leaves with its connection, and the key's grant with it", async () => {
		const w = world({ key: "k1" });
		await w.connect("k1");
		await w.watch();

		expect(await w.service.console({ kind: "mcp_connection_remove", id: "ops", baseRevision: 1 })).toEqual({
			removed: true,
		});
		expect(await w.service.console({ kind: "mcp_list" })).toEqual({ connections: [], watches: [] });
		expect(w.grants.get("mcp:ops")).toEqual([]);
	});

	it("says why a save was refused, and which automations read it", async () => {
		const w = world();
		await w.connect();
		const orphan = await w.watch({ connection: "none" });
		const saved = await w.watch();
		const twin = await w.watch({}, "w2");
		const moved = await w.watch({ everyMin: 9 }, "w1", 4);

		expect([orphan, twin, moved]).toEqual([
			{ stored: false, refusal: "gone" },
			{ stored: false, refusal: "name_taken" },
			{ stored: false, refusal: "changed" },
		]);
		expect(saved).toMatchObject({ stored: true, row: { users: ["backlog"] } });
	});
});

describe("a call", () => {
	it("says whether it may have run, so only one that never left is tried again", async () => {
		const w = world({ call: () => ({ isError: true, content: [] }) });
		await w.connect();
		const failed = await w.service.call("ops", "health", {});
		w.server.state.down = true;
		const dropped = await w.service.call("ops", "health", {});
		const unheard = await w.service.call("ops", "health", {});

		expect([failed, dropped, unheard]).toEqual([
			{ ok: false, failure: { code: "tool_error" }, sent: true },
			{ ok: false, failure: { code: "unreachable" }, sent: true },
			{ ok: false, failure: { code: "unreachable" }, sent: true },
		]);
		expect(await w.service.call("none", "health", {})).toMatchObject({ sent: false });
	});

	it("never leaves once its key has taken longer than its bound to read", async () => {
		const w = world({ key: "k1" });
		await w.connect("k1");
		const release = w.holdKey();
		const answer = await w.service.call("ops", "health", {}, 0);
		release();
		await tick();
		await tick();

		expect(answer).toEqual({ ok: false, failure: { code: "timeout" }, sent: false });
		expect(calls(w)).toEqual([]);
	});

	it("is refused unsent when its arguments do not fit the tool, or the tool is not listed", async () => {
		const w = world({ tools: [{ name: "retry", inputSchema: { type: "object", required: ["job"] } }] });
		await w.connect();

		expect(await w.service.call("ops", "retry", {})).toEqual({
			ok: false,
			sent: false,
			refused: "job: job is missing",
		});
		expect(await w.service.call("ops", "other", {})).toMatchObject({ ok: false, sent: false });
		expect(calls(w)).toEqual([]);
	});

	it.each([
		[{ job: "a" }, null],
		[{ job: "a", tries: 2 }, null],
		[{ job: "a", mode: "now" }, null],
		[{}, "job"],
		[{ job: 7 }, "job"],
		[{ job: "a", tries: 1.5 }, "tries"],
		[{ job: "a", mode: "never" }, "mode"],
		[{ job: "a", other: 1 }, "other"],
	])("with %j is refused at %s", (args, arg) => {
		const schema = {
			type: "object",
			required: ["job"],
			additionalProperties: false,
			properties: {
				job: { type: "string" },
				tries: { type: ["integer", "null"] },
				mode: { enum: ["now", "later"] },
			},
		};

		expect(mcpArgsIssue(schema, args)?.arg ?? null).toBe(arg);
	});
});

describe("the watches a run reads", () => {
	it("are the ones its expressions and placeholders name, not a name that merely appears", () => {
		const read = watchesRead({
			texts: ['{watches.read("Mail").at}', 'watches.result("Written")'],
			expressions: ['watches.result("Health").backlog > 3', '"watches" == "Other"'],
		});

		expect([...read].sort()).toEqual(["Health", "Mail"]);
	});
});

describe("a failing watch", () => {
	it("is told once after the hold, and once when it answers again", () => {
		const at = 1_000_000;
		const failing = { id: "w1", name: "Health", failingSince: at, failure: { code: "timeout" as const } };
		const early = watchNotices(NO_SILENCES, [failing], at + 60_000);
		const due = watchNotices(NO_SILENCES, [failing], at + 11 * 60_000);
		const told = due.notices.reduce((held, notice) => notice.settle(held), due.held);
		const again = watchNotices(told, [failing], at + 20 * 60_000);
		const back = watchNotices(told, [{ id: "w1", name: "Health", answeredAt: at + 21 * 60_000 }], at + 22 * 60_000);

		expect([early, due, again, back].map(({ notices }) => notices.map((notice) => notice.when))).toEqual([
			[],
			["now"],
			[],
			["quietly"],
		]);
		expect(back.notices.reduce((held, notice) => notice.settle(held), back.held)).toEqual(NO_SILENCES);
	});
});
