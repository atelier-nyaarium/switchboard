import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, describe, expect, it } from "vitest";
import { createActionDispatch } from "../gateway/assistant/actionDispatch.js";
import { createGithubClient } from "../gateway/assistant/githubClient.js";
import { GithubDone } from "../gateway/assistant/githubDone.js";
import { SensorsClear } from "../gateway/assistant/sensorsClear.js";
import { createSourceLanes } from "../gateway/assistant/sourceLane.js";
import { FRESH_STATE } from "../gateway/assistant/sourceState.js";
import { ASSISTANT_WAITS } from "../gateway/assistant/waits.js";
import {
	type AssistantHomePort,
	type AssistantStage,
	type AssistantVault,
	composeAssistant,
} from "../gateway/compose/composeAssistant.js";
import type {
	DeliverToOwnerCompletion,
	DeliverToOwnerOptions,
	DeliverToOwnerResult,
} from "../gateway/consolePushOps.js";
import { sourceText } from "../mcp/assistant/actionFront.js";
import { processAmbient } from "../shared/ambient.js";
import { ASSISTANT_TEAM } from "../shared/assistant-session.js";
import { createRestoreRepairs } from "../shared/durable-store.js";
import { ConsolePushEntrySchema } from "../shared/federation-protocol.js";
import { ACTION_FRONT_ROUTES, type ActionRunResult } from "../shared/schemasActionFront.js";
import { ASSISTANT_ACTIONS } from "../shared/schemasAssistantActions.js";
import type { AssistantHomeRecord, AssistantHomeSealed } from "../shared/schemasAssistantHome.js";
import type { InboxList } from "../shared/schemasAssistantInbox.js";
import { AUTOMATION_TRIGGER_VARIABLES } from "../shared/schemasAutomation.js";
import type { ContentEnvelope } from "../shared/schemasContentKey.js";
import { ASSISTANT_COMMANDS } from "../shared/session-commands.js";
import { SessionStore } from "../shared/session-store.js";
import { boundAutomations } from "../testing/assistantAutomations.js";
import { fakeAmbient } from "../testing/fakeAmbient.js";

const T0 = 1_800_000_000_000;
const API = "https://api.github.com";
const LOCAL_GATEWAY = "gateway-local";
const HOME_ENVELOPE: ContentEnvelope = {
	v: 1,
	epoch: 1,
	nonce: Buffer.alloc(12).toString("base64"),
	ciphertext: Buffer.alloc(16).toString("base64"),
};

const dirs: string[] = [];
afterAll(() => {
	for (const dir of dirs) fs.rmSync(dir, { recursive: true, force: true });
});

const thread = (id: string) => ({
	id,
	updated_at: "2026-10-18T10:00:00Z",
	reason: "subscribed",
	subject: { title: `Release ${id}`, type: "Release", url: null },
	repository: { full_name: "atelier/app" },
});

function bindHome(assistant: AssistantStage, store: SessionStore) {
	const opened = new Map<number, AssistantHomeSealed>([[1, { workdirPath: "~/notes", carried: null }]]);
	const reports: Parameters<AssistantHomePort["report"]>[0][] = [];
	assistant.bindHome({
		open: (record) => {
			const sealed = opened.get(record.version);
			return sealed ? { kind: "ok", sealed } : { kind: "refused", reason: "missing home" };
		},
		report: async (mark) => {
			reports.push(mark);
			return "accepted";
		},
		endSession: async () => {
			store.forget(ASSISTANT_TEAM);
		},
	});
	return {
		reports,
		follow: (version = 1) =>
			assistant.follow(
				{ version, gatewayId: LOCAL_GATEWAY, sealed: HOME_ENVELOPE } satisfies AssistantHomeRecord,
				{ registered: false },
			),
	};
}

/** Fake GitHub: 404 missing, 304 validated, offset pages. */
function github(listed: string[] = [], pageSize = 50) {
	const asked: string[] = [];
	const unread = new Set(listed);
	const fetch = async (url: string, init: RequestInit) => {
		const method = init.method ?? "GET";
		const at = url.replace(API, "");
		if (at.startsWith("/notifications?")) {
			if (new Headers(init.headers).has("if-modified-since")) return new Response(null, { status: 304 });
			const page = Number(new URL(url).searchParams.get("page") ?? "1");
			const all = [...unread];
			const next = `<${API}/notifications?per_page=${pageSize}&page=${page + 1}>; rel="next"`;
			const headers = {
				"last-modified": "Sun, 18 Oct 2026 10:00:00 GMT",
				...(page * pageSize < all.length ? { link: next } : {}),
			};
			return Response.json(all.slice((page - 1) * pageSize, page * pageSize).map(thread), { headers });
		}
		asked.push(`${method} ${at}`);
		const id = at.match(/threads\/(\d+)$/)?.[1] ?? "";
		if (id === "404") return new Response(null, { status: 404 });
		if (method === "PATCH") return new Response(null, { status: 205 });
		if (method === "DELETE") {
			unread.delete(id);
			return new Response(null, { status: 204 });
		}
		return Response.json(thread(id));
	};
	return { fetch, asked };
}

async function placed(listed: string[] = [], pageSize = 50) {
	const dataDir = fs.mkdtempSync(path.join(os.tmpdir(), "assistant-actions-"));
	dirs.push(dataDir);
	const store = new SessionStore({ ambient: processAmbient() });
	const grants = new Map<string, string[]>();
	const vault: AssistantVault = {
		serviceGrants: (watcherId) => grants.get(watcherId) ?? [],
		setServiceGrants: (watcherId, entryIds) => void grants.set(watcherId, entryIds),
		readForService: async () => ({ kind: "released", value: "ghp_test" }),
		usableHere: async () => true,
	};
	const delivered: DeliverToOwnerOptions[] = [];
	function deliverToOwner(options: DeliverToOwnerOptions & { completion: true }): DeliverToOwnerCompletion;
	function deliverToOwner(options: DeliverToOwnerOptions): DeliverToOwnerResult;
	function deliverToOwner(
		options: DeliverToOwnerOptions & { completion?: true },
	): DeliverToOwnerCompletion | DeliverToOwnerResult {
		delivered.push(options);
		return options.completion ? { queued: false } : true;
	}
	const source = github(listed, pageSize);
	const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
	const authority = {
		resolveConfirmedManagedSession: (req: Request) => {
			const caller = req.headers.get("x-caller");
			if (caller === "assistant") return store.getByTeam(ASSISTANT_TEAM);
			return caller ? { spawn: "host", id: caller } : undefined;
		},
	};
	const assistant = composeAssistant({
		repairs: createRestoreRepairs(),
		dataDir,
		localGatewayId: LOCAL_GATEWAY,
		domainId: () => "home",
		// Polls only when advanced.
		ambient,
		sessions: { sessionStore: store, presence: store, sessionAuthority: authority } as never,
		saveSessions: () => {},
		vault,
		routes: () => ({
			deliverToOwner,
			ownerSessionKey: (to) => `owner:${to}`,
			bindTarget: () => ({ ok: false, error: "no sends here", status: 404 }),
			sendFromAssistant: async () => new Response(null, { status: 500 }),
		}),
		blobSize: () => null,
		lastDeliverySeq: () => 0,
		fetch: source.fetch,
	});
	boundAutomations(assistant, dataDir, () => ambient.now());
	const home = bindHome(assistant, store);
	assistant.start();
	await home.follow();
	await assistant.console.setServiceGrants("github", ["gh"]);
	const route = assistant.routes.get(ACTION_FRONT_ROUTES.run);
	if (!route) throw new Error("no action route");
	const call = async (body: unknown, caller = "assistant"): Promise<ActionRunResult> => {
		const headers: Record<string, string> = caller ? { "x-caller": caller } : {};
		return (await route(new Request("http://gateway/", { headers }), body)).json();
	};
	const inbox = assistant.routes.get(ASSISTANT_COMMANDS.inbox.path);
	if (!inbox) throw new Error("no inbox route");
	const inboxLists = async (scope: "new" | "all", page?: string): Promise<InboxList[]> => {
		const headers = { "x-caller": "assistant" };
		const body = { scope, ...(page ? { page } : {}) };
		return (await (await inbox(new Request("http://gateway/", { headers }), body)).json()).lists;
	};
	const inboxIds = async (scope: "new" | "all") =>
		(await inboxLists(scope)).flatMap((list) => list.items.map((item) => item.id));
	return { assistant, call, inboxLists, inboxIds, delivered, asked: source.asked, ambient };
}

describe("an assistant action", () => {
	it("clears what GitHub confirms and records it in the assistant's own conversation as a response", async () => {
		const { assistant, call, delivered, asked } = await placed();

		const result = await call({
			id: "source/github_done",
			callId: "call-0001",
			params: { ids: ["7", "404"], summary: "The release is out." },
		});
		await assistant.stop();

		expect(result).toEqual({
			kind: "ok",
			recorded: true,
			answer: {
				threads: [
					{ threadId: "7", title: "Release 7", url: "https://github.com/atelier/app", outcome: "done" },
					{ threadId: "404", outcome: "not_found" },
				],
			},
		});
		expect(asked).toEqual([
			"GET /notifications/threads/7",
			"PATCH /notifications/threads/7",
			"DELETE /notifications/threads/7",
			"GET /notifications/threads/404",
		]);
		expect(delivered).toHaveLength(1);
		const [record] = delivered;
		expect(record?.entry).toMatchObject({
			kind: "assistant_record",
			session_id: `owner:${ASSISTANT_TEAM}`,
			notify: true,
			body: "The release is out.",
		});
		expect(ConsolePushEntrySchema.safeParse(record?.entry).success).toBe(true);
		expect(assistant.console.state().sources?.[0]?.actions).toEqual([
			{
				key: "github_done",
				label: ASSISTANT_ACTIONS.github_done.label,
				description: ASSISTANT_ACTIONS.github_done.description,
			},
		]);
	});

	it("tells the model whether its summary was recorded, whatever stopped it", () => {
		const done = { threads: [{ threadId: "1", outcome: "done" as const }] };

		const refused = sourceText({ kind: "refused", reason: "busy" }, null, true);
		const unrecorded = sourceText({ kind: "ok", answer: done, recorded: false }, done, true);
		const recorded = sourceText({ kind: "ok", answer: done, recorded: true }, done, true);
		const quiet = sourceText({ kind: "ok", answer: done, recorded: false }, done, false);

		expect(refused).toMatch(/summary was not recorded/);
		expect(unrecorded).toMatch(/summary was not recorded/);
		expect(recorded).toMatch(/Recorded with your summary/);
		expect(quiet).not.toMatch(/summary/);
	});

	it("answers by its deadline when its lane never started it, and sends nothing when it starts late", async () => {
		const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
		const source = github();
		const client = createGithubClient({
			fetch: source.fetch,
			token: async () => ({ kind: "token", value: "ghp_test", key: "gh" }),
			now: () => ambient.now(),
		});
		const lanes = createSourceLanes({
			ambient,
			state: { get: () => FRESH_STATE, put: () => true },
			enabled: () => true,
			sources: [
				{
					id: "github",
					label: "GitHub",
					fieldSpecs: [],
					poll: async () => ({ kind: "unchanged", nextPollMs: 60_000 }),
				},
			],
			wakes: (_sourceId, events) => events,
			wake: () => null,
			to: "host.assistant",
			holdLine: () => "",
			render: () => "",
			changed: () => undefined,
		});
		const dispatch = createActionDispatch({
			actions: { github_done: new GithubDone(client), sensors_clear: new SensorsClear(() => true) },
			ambient,
			write: lanes.write,
			recount: lanes.recount,
			record: () => true,
			hideNotFound: () => {},
		});
		let free = () => {};
		// An earlier write holds the lane until freed.
		const blocker = lanes.write(
			"github",
			10 * ASSISTANT_WAITS.action,
			() =>
				new Promise<void>((resolve) => {
					free = resolve;
				}),
		);

		await ambient.advance(0);
		const answered = dispatch({ action: "github_done", callId: "call-0007", params: { ids: ["1"] } });
		await ambient.advance(0);
		await ambient.advance(ASSISTANT_WAITS.action);
		const result = await answered;
		free();
		await blocker;
		await ambient.advance(0);

		expect(result).toMatchObject({ kind: "refused", reason: expect.stringMatching(/nothing was sent/) });
		expect(source.asked).toEqual([]);
	});

	it("recounts the inbox once an action reaches GitHub, though GitHub answers 304 to a validated read", async () => {
		const { assistant, call, ambient } = await placed(["7", "8"]);
		const watcher = () => assistant.console.state().sources?.[0];
		const counted = async (unread: number) => {
			for (let turn = 0; turn < 50 && watcher()?.unread !== unread; turn += 1) await ambient.advance(0);
			return watcher();
		};

		await assistant.console.setSourceEnabled("github", true);
		const before = await counted(2);
		await call({ id: "source/github_done", callId: "call-0008", params: { ids: ["7"] } });
		const after = await counted(1);
		await assistant.stop();

		expect(before?.unread).toBe(2);
		// A wake of a seen thread would back off.
		expect(after).toMatchObject({ unread: 1 });
		expect(after?.backoff).toBeUndefined();
	});

	it("drops a thread GitHub still lists but answers not found for from the count and from inbox all", async () => {
		const { assistant, call, inboxIds, ambient } = await placed(["404", "8"]);
		const watcher = () => assistant.console.state().sources?.[0];
		const counted = async (unread: number) => {
			for (let turn = 0; turn < 50 && watcher()?.unread !== unread; turn += 1) await ambient.advance(0);
			return watcher()?.unread;
		};

		await assistant.console.setSourceEnabled("github", true);
		const before = await counted(2);
		const result = await call({ id: "source/github_done", callId: "call-0009", params: { ids: ["404"] } });
		const after = await counted(1);
		const all = await inboxIds("all");
		await assistant.stop();

		expect(result).toMatchObject({ answer: { threads: [{ threadId: "404", outcome: "not_found" }] } });
		expect([before, after]).toEqual([2, 1]);
		expect(all).toEqual(["8"]);
	});

	it("moves no new mark past pages an action spanned, so the next new read lists the threads it shifted", async () => {
		const { assistant, call, inboxLists, inboxIds } = await placed(["1", "2", "3", "4", "5"], 2);
		const ids = (list: InboxList | undefined) => list?.items.map((item) => item.id);

		await assistant.console.setSourceEnabled("github", true);
		const first = (await inboxLists("new")).find((list) => list.next !== undefined);
		await call({ id: "source/github_done", callId: "call-0010", params: { ids: ids(first) } });
		const [last] = await inboxLists("new", first?.next);
		const again = await inboxIds("new");
		await assistant.stop();

		expect([ids(first), ids(last), last?.next]).toEqual([["1", "2"], ["5"], undefined]);
		expect(again).toEqual(["3", "4"]);
	});

	it("previews an event with exactly the variables an event automation's fire fills", async () => {
		const { assistant } = await placed(["7"]);

		await assistant.console.setSourceEnabled("github", true);
		const { variables } = await assistant.previewEvent({ kind: "event", source: "github", conditions: [] });
		await assistant.stop();

		expect(Object.keys(variables ?? {})).toEqual([...AUTOMATION_TRIGGER_VARIABLES.event]);
	});

	it("joins a repeated call id, so a retry sends nothing twice, and clears quietly without a summary", async () => {
		const { assistant, call, delivered, asked } = await placed();
		const body = { id: "source/github_done", callId: "call-0002", params: { ids: ["8"] } };

		const [first, retried] = await Promise.all([call(body), call(body)]);
		await assistant.stop();

		expect(retried).toEqual(first);
		expect(asked.filter((line) => line.startsWith("DELETE"))).toEqual(["DELETE /notifications/threads/8"]);
		expect(delivered).toHaveLength(1);
		expect(delivered[0]?.entry).toMatchObject({ notify: false });
		expect(delivered[0]?.entry.body).toBeUndefined();
	});

	it("answers only the assistant, refuses what its declaration refuses, and records nothing that never reached GitHub", async () => {
		const { assistant, call, delivered } = await placed();
		const done = (callId: string, ids: string[]) => ({ id: "source/github_done", callId, params: { ids } });

		const stranger = await call(done("call-0003", ["1"]), "someone");
		const unbound = await call(done("call-0004", ["1"]), "");
		const malformed = await call(done("call-0005", ["not-a-thread"]));
		await assistant.console.setServiceGrants("github", []);
		const ungranted = await call(done("call-0006", ["1"]));
		await assistant.stop();

		expect(stranger).toEqual({ kind: "not_assistant" });
		expect(unbound).toEqual({ kind: "unauthenticated" });
		expect(malformed.kind).toBe("refused");
		expect(ungranted).toMatchObject({
			kind: "ok",
			recorded: false,
			answer: { threads: [{ threadId: "1", outcome: "not_attempted" }] },
		});
		expect(delivered).toEqual([]);
	});
});
