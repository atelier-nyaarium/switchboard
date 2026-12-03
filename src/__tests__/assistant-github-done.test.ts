import { describe, expect, it } from "vitest";
import { createGithubClient, type TokenRead } from "../gateway/assistant/githubClient.js";
import { GithubDone } from "../gateway/assistant/githubDone.js";
import { createSourceLanes } from "../gateway/assistant/sourceLane.js";
import { FRESH_STATE } from "../gateway/assistant/sourceState.js";
import { type FakeAmbient, fakeAmbient } from "../testing/fakeAmbient.js";

const T0 = 1_800_000_000_000;
const TOKEN: TokenRead = { kind: "token", value: "ghp_test", key: "entry-a" };

const thread = (id: string) => ({
	id,
	updated_at: "2026-10-18T10:00:00Z",
	reason: "subscribed",
	unread: false,
	subject: {
		title: `Thread ${id}`,
		type: "PullRequest",
		url: `https://api.github.com/repos/atelier/app/pulls/${id}`,
	},
	repository: { full_name: "atelier/app" },
});

type Reply = { status: number; body?: unknown; headers?: Record<string, string>; after?: Promise<void> } | "hang";

/** Ordered replies; hangs abort. */
function github(ambient: FakeAmbient, replies: Reply[], token: TokenRead = TOKEN) {
	const asked: string[] = [];
	const client = createGithubClient({
		now: () => ambient.now(),
		token: async () => token,
		fetch: async (url, init) => {
			asked.push(`${init.method ?? "GET"} ${url.replace("https://api.github.com", "")}`);
			const reply = replies.shift();
			if (!reply) throw new Error("no reply scripted");
			if (reply === "hang") {
				return new Promise((_, reject) =>
					init.signal?.addEventListener("abort", () => reject(new Error("aborted")), { once: true }),
				);
			}
			await reply.after;
			const body = reply.body === undefined ? null : JSON.stringify(reply.body);
			return new Response(body, { status: reply.status, headers: reply.headers });
		},
	});
	const done = new GithubDone(client);
	/** Another caller of the shared client meets GitHub's limit. */
	const limitElsewhere = async () => {
		const token = await client.token(new AbortController().signal);
		if ("kind" in token) throw new Error(token.reason);
		await client.request(token, "/notifications", {}, new AbortController().signal);
	};
	// Through a real lane, so the deadline is the one the Gateway runs.
	const lane = createSourceLanes({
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
	const run = async (ids: string[], deadlineMs = 60_000) => {
		const answer = await lane.write("github", deadlineMs, (signal) => done.run({ ids }, { signal, ambient }));
		if (answer.kind !== "ran") throw new Error(`not started: ${answer.end}`);
		return answer.value;
	};
	return { run, asked, limitElsewhere };
}

function gate() {
	let open = () => {};
	const opened = new Promise<void>((resolve) => {
		open = resolve;
	});
	return { opened, open };
}

describe("github_done", () => {
	it("reads each thread for GitHub's own title and link, marks it read, then done, and goes on past one it cannot read", async () => {
		const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
		const { run, asked } = github(ambient, [
			{ status: 200, body: thread("7") },
			{ status: 205 },
			{ status: 204 },
			{ status: 404 },
			{ status: 200, body: thread("6") },
			{ status: 304 },
			{ status: 204 },
			{ status: 500 },
		]);

		const answer = await run(["7", "8", "6", "9"]);

		expect(answer.threads).toEqual([
			{ threadId: "7", title: "Thread 7", url: "https://github.com/atelier/app/pull/7", outcome: "done" },
			{ threadId: "8", outcome: "not_found" },
			{ threadId: "6", title: "Thread 6", url: "https://github.com/atelier/app/pull/6", outcome: "done" },
			{ threadId: "9", outcome: "not_attempted" },
		]);
		expect(answer.note).toMatch(/reading 9: GitHub answered 500/);
		expect(asked).toEqual([
			"GET /notifications/threads/7",
			"PATCH /notifications/threads/7",
			"DELETE /notifications/threads/7",
			"GET /notifications/threads/8",
			"GET /notifications/threads/6",
			"PATCH /notifications/threads/6",
			"DELETE /notifications/threads/6",
			"GET /notifications/threads/9",
		]);
	});

	it("clears nothing with a classic token that lacks the notifications scope, since GitHub's 204 would change nothing", async () => {
		const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
		const { run, asked } = github(ambient, [
			{ status: 200, body: thread("7"), headers: { "x-oauth-scopes": "repo, workflow" } },
		]);

		const answer = await run(["7", "8"]);

		expect(answer.threads.map((thread) => thread.outcome)).toEqual(["not_attempted", "not_attempted"]);
		expect(answer.note).toMatch(/notifications scope/);
		expect(asked).toEqual(["GET /notifications/threads/7"]);
	});

	it("stops at a rate limit naming the wait, and sends nothing more until it is out", async () => {
		const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
		const { run, asked } = github(ambient, [
			{ status: 200, body: thread("1") },
			{ status: 403, headers: { "retry-after": "120" } },
		]);

		const first = await run(["1", "2", "3"]);
		const again = await run(["2"]);

		expect(first.threads.map((item) => item.outcome)).toEqual(["rate_limited", "not_attempted", "not_attempted"]);
		expect(first.note).toMatch(/wait 120s/);
		expect(again.threads.map((item) => item.outcome)).toEqual(["not_attempted"]);
		expect(again.note).toMatch(/wait 120s/);
		expect(asked).toHaveLength(2);
	});

	it("records a thread held back by a limit met elsewhere as not attempted, since nothing was sent", async () => {
		const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
		const read = gate();
		const { run, asked, limitElsewhere } = github(ambient, [
			{ status: 200, body: thread("1"), after: read.opened },
			{ status: 429, headers: { "retry-after": "60" } },
		]);

		const ran = run(["1", "2"]);
		await ambient.advance(0);
		await limitElsewhere();
		read.open();
		const answer = await ran;

		expect(answer.threads.map((item) => item.outcome)).toEqual(["not_attempted", "not_attempted"]);
		expect(answer.note).toMatch(/wait 60s/);
		expect(asked).toEqual(["GET /notifications/threads/1", "GET /notifications"]);
	});

	it("marks nothing read or done when the limit holds back the read, naming the wait", async () => {
		const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
		const read = gate();
		const { run, asked, limitElsewhere } = github(ambient, [
			{ status: 200, body: thread("1"), after: read.opened },
			{ status: 429, headers: { "retry-after": "60" } },
		]);

		const ran = run(["1", "2"]);
		await ambient.advance(0);
		await limitElsewhere();
		read.open();
		const answer = await ran;

		expect(answer.threads.map((item) => item.outcome)).toEqual(["not_attempted", "not_attempted"]);
		expect(answer.note).toMatch(/wait 60s/);
		expect(asked.filter((line) => /PATCH|DELETE/.test(line))).toEqual([]);
	});

	it("answers a delete unanswered at the deadline as uncertain, and starts nothing after it", async () => {
		const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
		const { run, asked } = github(ambient, [{ status: 200, body: thread("1") }, { status: 205 }, "hang"]);

		const ran = run(["1", "2"], 1_000);
		await ambient.advance(0);
		await ambient.advance(1_000);
		const answer = await ran;

		expect(answer.threads.map((item) => item.outcome)).toEqual(["uncertain", "not_attempted"]);
		expect(answer.note).toMatch(/out of time/);
		expect(asked).toEqual([
			"GET /notifications/threads/1",
			"PATCH /notifications/threads/1",
			"DELETE /notifications/threads/1",
		]);
	});

	it("says why a delete GitHub answered with an error is uncertain, and goes on to the next id", async () => {
		const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
		const { run } = github(ambient, [
			{ status: 200, body: thread("1") },
			{ status: 205 },
			{ status: 502, body: null },
			{ status: 404, body: null },
		]);

		const answer = await run(["1", "2"], 10_000);

		expect(answer.threads.map((item) => item.outcome)).toEqual(["uncertain", "not_found"]);
		expect(answer.note).toMatch(/1 is read but not done.*GitHub answered 502; send it again/);
	});

	it("attempts nothing without a usable token", async () => {
		const ambient = fakeAmbient({ drive: "manual", now: () => T0 });
		const { run, asked } = github(ambient, [], { kind: "stopped", reason: "needs a secret" });

		const answer = await run(["1", "2"]);

		expect(answer).toEqual({
			threads: [
				{ threadId: "1", outcome: "not_attempted" },
				{ threadId: "2", outcome: "not_attempted" },
			],
			note: "needs a secret",
		});
		expect(asked).toEqual([]);
	});
});
