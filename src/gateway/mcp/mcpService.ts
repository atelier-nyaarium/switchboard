// Connections, watches and their polls.

import { z } from "zod";
import { type Ambient, withinMs } from "../../shared/ambient.js";
import type { DurableStore } from "../../shared/durable-store.js";
import { errorName } from "../../shared/error-name.js";
import {
	MCP_ARGS_MAX_BYTES,
	MCP_CONNECTIONS_MAX,
	MCP_WATCHES_MAX,
	type McpConnectionRow,
	McpConnectionSchema,
	type McpConsoleOp,
	type McpConsoleOpKind,
	type McpConsoleResult,
	type McpFailure,
	type McpRefusal,
	type McpTool,
	type McpWatch,
	type McpWatchRow,
	McpWatchSchema,
} from "../../shared/schemasMcp.js";
import { createSingleFlight } from "../../shared/single-flight.js";
import { fireAndForget } from "../fireAndForget.js";
import { createOwnerRecords, type OwnerCause, type OwnerIssue, type OwnerRecord } from "../ownerRecords.js";
import type { VaultRelease } from "../vault/vaultUse.js";
import { mcpArgsIssue } from "./mcpArgs.js";
import { type McpClient, McpError, type McpTarget } from "./mcpClient.js";

const CONNECTION = "connection";
const WATCH = "watch";
const MINUTE_MS = 60_000;
const DAY_MS = 24 * 60 * MINUTE_MS;
const BACKOFF_MAX_MS = 15 * MINUTE_MS;
/** A result lasts this many intervals. */
const FRESH_INTERVALS = 3;
/** A key read's bound. */
const KEY_READ_MS = 10_000;
/** Before a call leaves: its key and its tool list. */
const CALL_BOUND_MS = 15_000;

/** A key only ever goes to its own URL. */
const StoredConnectionSchema = z.strictObject({
	...McpConnectionSchema.shape,
	entryId: z.string().min(1).max(64).optional(),
});
type StoredConnection = z.infer<typeof StoredConnectionSchema>;

type Body = StoredConnection | McpWatch;
type Held<T> = OwnerRecord<T>;

const isConnection = (record: Held<Body>): record is Held<StoredConnection> => record.kind === CONNECTION;
const isWatch = (record: Held<Body>): record is Held<McpWatch> => record.kind === WATCH;

/** The vault's holder of a connection's key. */
export const mcpServiceId = (connectionId: string): string => `mcp:${connectionId}`;

const LOOPBACK = /^(?:localhost|.*\.localhost|127\..*|0\.0\.0\.0|\[::1?\]|\[::ffff:(?:7f|0:0).*\])\.?$/i;

/** HTTPS, off this machine, with no credentials in it. */
export function mcpUrlFits(text: string): boolean {
	if (!URL.canParse(text)) return false;
	const url = new URL(text);
	return url.protocol === "https:" && url.username === "" && url.password === "" && !LOOPBACK.test(url.hostname);
}

export type McpConsole = (op: McpConsoleOp) => Promise<McpConsoleResult<McpConsoleOpKind>>;

export interface McpServiceDeps {
	store: DurableStore;
	client: McpClient;
	ambient: Pick<Ambient, "now" | "newId" | "randomBytes" | "setTimer" | "clearTimer">;
	vault: {
		grant: (serviceId: string, entryIds: string[]) => void;
		read: (serviceId: string, entryId: string) => Promise<VaultRelease>;
	};
	/** Automations that read a watch, by its name. */
	users: () => ReadonlyMap<string, readonly string[]>;
	/** A result or a failure landed. */
	onLanded: () => void;
}

interface Tools {
	version: string;
	at: number;
	tools: McpTool[];
	failure?: McpFailure;
}

interface Polled {
	version: string;
	nextAt: number;
	fails: number;
	landed?: { at: number; value: unknown };
	failure?: McpFailure;
	failingSince?: number;
}

/** `refused`: its arguments did not fit; nothing left. */
export type McpCalled =
	| { ok: true; value: unknown }
	| { ok: false; failure: McpFailure; sent: boolean }
	| { ok: false; sent: false; refused: string };

/** How a watch stands, for a told silence. */
export interface WatchHealth {
	id: string;
	name: string;
	/** Its last answer. */
	answeredAt?: number;
	failingSince?: number;
	failure?: McpFailure;
}

const REFUSALS: Partial<Record<Extract<OwnerCause, string>, McpRefusal>> = {
	newer_build: "newer_build",
	moved: "changed",
	absent: "gone",
	removed: "gone",
	unsaved: "unsaved",
};
const ISSUES = ["bad_url", "name_taken", "gone"] as const satisfies readonly McpRefusal[];

const refusalOf = (cause: OwnerCause, issue?: OwnerIssue): McpRefusal => {
	if (typeof cause !== "string") return "full";
	return ISSUES.find((code) => code === issue?.code) ?? REFUSALS[cause] ?? "invalid";
};

const issue = (code: (typeof ISSUES)[number]): OwnerIssue => ({ path: [], message: code, code });

export function createMcpService(deps: McpServiceDeps) {
	const records = createOwnerRecords<Body>({
		store: deps.store,
		kinds: {
			[CONNECTION]: StoredConnectionSchema,
			[WATCH]: McpWatchSchema.refine(
				(watch) => Buffer.byteLength(JSON.stringify(watch.args)) <= MCP_ARGS_MAX_BYTES,
				"its arguments are too long",
			),
		} satisfies Record<string, z.ZodType<Body>>,
		max: MCP_CONNECTIONS_MAX + MCP_WATCHES_MAX,
		maxByKind: { [CONNECTION]: MCP_CONNECTIONS_MAX, [WATCH]: MCP_WATCHES_MAX },
		newIncarnation: () => deps.ambient.newId(),
		refusal: (candidate, others) => {
			if (others.some((other) => other.kind === candidate.kind && other.body.name === candidate.body.name))
				return issue("name_taken");
			if (isConnection(candidate)) return mcpUrlFits(candidate.body.url) ? null : issue("bad_url");
			const { connection } = (candidate as Held<McpWatch>).body;
			return others.some((other) => isConnection(other) && other.id === connection) ? null : issue("gone");
		},
		label: "mcp",
	});
	const tools = new Map<string, Tools>();
	const polls = new Map<string, Polled>();
	const lanes = new Set<string>();
	const flights = createSingleFlight<string, void>();
	let stopped = false;

	const now = () => deps.ambient.now();
	const connectionOf = (id: string): Held<StoredConnection> | null => {
		const record = records.get(id);
		return record && isConnection(record) ? record : null;
	};
	const watchOf = (id: string): Held<McpWatch> | null => {
		const record = records.get(id);
		return record && isWatch(record) ? record : null;
	};
	const connections = () => records.list().filter(isConnection);
	const watches = () => records.list().filter(isWatch);
	const versionOf = (record: Held<Body>) => `${record.incarnation}:${record.revision}`;
	const everyMs = (watch: McpWatch) => watch.everyMin * MINUTE_MS;

	/** An edit of either drops what was read. */
	const pollVersion = (record: Held<McpWatch>): string => {
		const connection = connectionOf(record.body.connection);
		return `${versionOf(record)}/${connection ? versionOf(connection) : ""}`;
	};
	const polledOf = (record: Held<McpWatch>): Polled => {
		const held = polls.get(record.id);
		const version = pollVersion(record);
		return held?.version === version ? held : { version, nextAt: 0, fails: 0 };
	};
	const toolsOf = (record: Held<StoredConnection>): Tools | null => {
		const held = tools.get(record.id);
		return held?.version === versionOf(record) ? held : null;
	};

	async function targetOf(record: Held<StoredConnection>): Promise<McpTarget> {
		const { url, header, scheme, entryId } = record.body;
		const { id } = record;
		if (entryId === undefined) return { id, url, headers: {} };
		const read = deps.vault.read(mcpServiceId(id), entryId).catch(() => null);
		const released = await withinMs(deps.ambient, read, KEY_READ_MS);
		if (released?.kind === "unusable") throw new McpError("no_key");
		if (released?.kind !== "released") throw new McpError("not_ready");
		const key = released.value.trim();
		return { id, url, headers: { [header]: scheme === "" ? key : `${scheme} ${key}` } };
	}

	const failureOf = (error: unknown): McpFailure => {
		if (error instanceof McpError) return error.failure;
		console.error(`[mcp] a request failed: ${errorName(error)}`);
		return { code: "unreachable" };
	};

	async function readTools(record: Held<StoredConnection>): Promise<Tools> {
		const version = versionOf(record);
		const held = toolsOf(record);
		let read: Tools;
		try {
			read = { version, at: now(), tools: await deps.client.listTools(await targetOf(record)) };
		} catch (error) {
			read = { version, at: held?.at ?? 0, tools: held?.tools ?? [], failure: failureOf(error) };
		}
		const current = connectionOf(record.id);
		if (current && versionOf(current) === version) tools.set(record.id, read);
		return read;
	}

	/** Read within a day; throws its failure. */
	async function freshTools(connection: Held<StoredConnection>): Promise<Tools> {
		const held = toolsOf(connection);
		const fresh = held && !held.failure && now() - held.at < DAY_MS ? held : await readTools(connection);
		if (fresh.failure) throw new McpError(fresh.failure.code, fresh.failure.status);
		return fresh;
	}

	async function ask(record: Held<McpWatch>): Promise<unknown> {
		const connection = connectionOf(record.body.connection);
		if (!connection) throw new McpError("not_found");
		const fresh = await freshTools(connection);
		const tool = fresh.tools.find((candidate) => candidate.name === record.body.tool);
		if (!tool) throw new McpError("not_found");
		// Polled unasked, so it may only read.
		if (!tool.readOnly) throw new McpError("not_read_only");
		return deps.client.callTool(await targetOf(connection), tool.name, record.body.args);
	}

	/** Joins the poll in flight. */
	function poll(id: string): Promise<void> {
		const record = watchOf(id);
		if (!record) return Promise.resolve();
		const version = pollVersion(record);
		return flights.run(`${id}:${version}`, () => pollOnce(record, version));
	}

	async function pollOnce(record: Held<McpWatch>, version: string): Promise<void> {
		const { id } = record;
		const answer = await ask(record).then(
			(value) => ({ value }),
			(error: unknown) => ({ failure: failureOf(error) }),
		);
		const current = watchOf(id);
		if (stopped || !current || pollVersion(current) !== version) return;
		const held = polledOf(current);
		const every = everyMs(current.body);
		const at = now();
		if ("failure" in answer) {
			const fails = held.fails + 1;
			const gap = Math.min(every, MINUTE_MS * 2 ** Math.min(fails - 1, 10), BACKOFF_MAX_MS);
			const failingSince = held.failingSince ?? at;
			polls.set(id, { ...held, fails, failure: answer.failure, failingSince, nextAt: at + gap });
		} else {
			// Spread, so watches drift apart.
			const jitter = Math.floor(((deps.ambient.randomBytes(1)[0] ?? 0) / 255) * (every / 20));
			polls.set(id, { version, fails: 0, nextAt: at + every + jitter, landed: { at, value: answer.value } });
		}
		deps.onLanded();
	}

	const dueOn = (connection: string): Held<McpWatch> | undefined =>
		watches()
			.filter((record) => record.body.connection === connection && polledOf(record).nextAt <= now())
			.sort((a, b) => polledOf(a).nextAt - polledOf(b).nextAt)[0];

	async function drain(connection: string): Promise<void> {
		for (let next = dueOn(connection); next && !stopped; next = dueOn(connection)) await poll(next.id);
	}

	function tick(): void {
		if (stopped) return;
		for (const { id } of connections()) {
			if (lanes.has(id) || !dueOn(id)) continue;
			lanes.add(id);
			fireAndForget(
				"mcp poll",
				drain(id).finally(() => lanes.delete(id)),
			);
		}
	}

	const isStale = (record: Held<McpWatch>): boolean => {
		const { landed } = polledOf(record);
		return landed !== undefined && now() - landed.at > FRESH_INTERVALS * everyMs(record.body);
	};

	const connectionRow = (record: Held<StoredConnection>): McpConnectionRow => {
		const held = toolsOf(record);
		const { entryId, ...connection } = record.body;
		return {
			id: record.id,
			revision: record.revision,
			connection,
			...(entryId === undefined ? {} : { entryId }),
			...(held && held.at > 0 ? { toolCount: held.tools.length } : {}),
			...(held?.failure ? { failure: held.failure } : {}),
		};
	};

	const watchRow = (record: Held<McpWatch>, users = deps.users()): McpWatchRow => {
		const { landed, failure, failingSince } = polledOf(record);
		return {
			id: record.id,
			revision: record.revision,
			watch: record.body,
			stale: isStale(record),
			...(landed ? { at: landed.at } : {}),
			...(failure ? { failure } : {}),
			...(failingSince === undefined ? {} : { failingSince }),
			users: [...(users.get(record.body.name) ?? [])],
		};
	};

	const handlers: {
		[K in McpConsoleOpKind]: (
			op: Extract<McpConsoleOp, { kind: K }>,
		) => McpConsoleResult<K> | Promise<McpConsoleResult<K>>;
	} = {
		mcp_list: () => {
			const users = deps.users();
			return {
				connections: connections().map(connectionRow),
				watches: watches().map((record) => watchRow(record, users)),
			};
		},

		/** Stored first; a server that cannot be read is its row's failure. */
		mcp_connection_put: async ({ id, connection, baseRevision, entryId }) => {
			const body: StoredConnection = { ...connection, ...(entryId === undefined ? {} : { entryId }) };
			const result = records.put(CONNECTION, id, body, baseRevision);
			if (!result.stored) return { stored: false, refusal: refusalOf(result.cause, result.issue) };
			const record = result.record as Held<StoredConnection>;
			deps.vault.grant(mcpServiceId(id), entryId === undefined ? [] : [entryId]);
			tools.delete(id);
			deps.client.forget(id);
			await readTools(record);
			return { stored: true, row: connectionRow(connectionOf(id) ?? record) };
		},

		mcp_connection_remove: ({ id, baseRevision }) => {
			const users = watches().filter((record) => record.body.connection === id);
			const result = records.batch([
				...users.map((record) => ({ op: "remove" as const, id: record.id, base: record.revision })),
				{ op: "remove", id, base: baseRevision },
			]);
			if (!result.stored) return { removed: false, refusal: refusalOf(result.cause, result.issue) };
			deps.vault.grant(mcpServiceId(id), []);
			for (const record of users) polls.delete(record.id);
			tools.delete(id);
			return { removed: true };
		},

		mcp_tools: async ({ id }) => {
			const record = connectionOf(id);
			if (!record) return { tools: [], failure: { code: "not_found" } };
			const read = await readTools(record);
			return { tools: read.tools, ...(read.failure ? { failure: read.failure } : {}) };
		},

		mcp_watch_put: ({ id, watch, baseRevision }) => {
			const result = records.put(WATCH, id, watch, baseRevision);
			if (!result.stored) return { stored: false, refusal: refusalOf(result.cause, result.issue) };
			tick();
			return { stored: true, row: watchRow(result.record as Held<McpWatch>) };
		},

		mcp_watch_remove: ({ id, baseRevision }) => {
			const result = records.batch([{ op: "remove", id, base: baseRevision }]);
			if (!result.stored) return { removed: false, refusal: refusalOf(result.cause, result.issue) };
			polls.delete(id);
			return { removed: true };
		},

		mcp_watch_read: async ({ id, poll: first }) => {
			if (first) await poll(id);
			const record = watchOf(id);
			if (!record) return { row: null };
			const { landed } = polledOf(record);
			return { row: watchRow(record), ...(landed ? { result: landed.value } : {}) };
		},
	};

	/** One call; `sent` says whether it may have run. */
	async function call(
		id: string,
		name: string,
		args: Record<string, unknown>,
		bound = CALL_BOUND_MS,
	): Promise<McpCalled> {
		let sent = false;
		let late = false;
		const work = (async (): Promise<McpCalled> => {
			try {
				const connection = connectionOf(id);
				if (!connection) throw new McpError("not_found");
				const tool = (await freshTools(connection)).tools.find((candidate) => candidate.name === name);
				if (!tool) throw new McpError("not_found");
				const unfit = mcpArgsIssue(tool.inputSchema, args);
				if (unfit) return { ok: false, sent: false, refused: `${unfit.arg}: ${unfit.message}` };
				const target = await targetOf(connection);
				const value = await deps.client.callTool(target, name, args, (left) => {
					if (left && late) throw new McpError("timeout");
					sent = left;
				});
				return { ok: true, value };
			} catch (error) {
				return { ok: false, failure: failureOf(error), sent };
			}
		})();
		const first = await withinMs(deps.ambient, work, bound);
		if (first !== null) return first;
		// Out already: its own bound ends it.
		if (sent) return work;
		late = true;
		return { ok: false, failure: { code: "timeout" }, sent: false };
	}

	return {
		call,
		connectionName: (id: string): string | null => connectionOf(id)?.body.name ?? null,
		/** Connections with the tools last read, for completions. */
		catalogue: () =>
			connections().map((record) => ({
				id: record.id,
				name: record.body.name,
				tools: toolsOf(record)?.tools ?? null,
			})),
		console: ((op) => Promise.resolve((handlers[op.kind] as (op: McpConsoleOp) => never)(op))) as McpConsole,
		/** On the persist tick. */
		tick,
		list: () => {
			const users = deps.users();
			return watches().map((record) => watchRow(record, users));
		},
		/** A fresh result, or why there is none. */
		result(name: string): { value: unknown } | { reason: string } | null {
			const record = watches().find((held) => held.body.name === name);
			if (!record) return null;
			const { landed, failure } = polledOf(record);
			if (landed && !isStale(record)) return { value: landed.value };
			return {
				reason: failure ? `it failed: ${failure.code}` : landed ? "its result is too old" : "not read yet",
			};
		},
		health: (): WatchHealth[] =>
			watches().map((record) => {
				const { landed, failure, failingSince } = polledOf(record);
				return { id: record.id, name: record.body.name, answeredAt: landed?.at, failure, failingSince };
			}),
		stop: (): void => {
			stopped = true;
		},
	};
}

export type McpService = ReturnType<typeof createMcpService>;
