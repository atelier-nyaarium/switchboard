import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { createRadioRepair } from "../gateway/devices/radioRepair.js";
import type { VaultRelease } from "../gateway/vault/vaultUse.js";
import {
	createServiceRestarter,
	RESTART_COMMAND,
	type RestartRun,
} from "../mcp/devcontainer/bluetooth/serviceRestart.js";
import { openDurable } from "../shared/durable-store.js";
import type { HostOpResult } from "../shared/host-op.js";
import { RADIO_SERVICE_ID, type RadioRepairFrame } from "../shared/schemasRadio.js";

const roots: string[] = [];
afterEach(() => {
	for (const dir of roots.splice(0)) fs.rmSync(dir, { recursive: true, force: true });
});

const frozen = (at: number): RadioRepairFrame => ({ type: "radio_repair", event: "frozen", silentMs: 300_000, at });
const repaired = (at: number, by: RadioRepairFrame["by"]): RadioRepairFrame => ({
	type: "radio_repair",
	event: "repaired",
	by,
	silentMs: 420_000,
	at,
});

function world(dir = fs.mkdtempSync(path.join(os.tmpdir(), "radio-repair-"))) {
	if (!roots.includes(dir)) roots.push(dir);
	const grants = new Map<string, string[]>();
	const sent: string[] = [];
	let release: VaultRelease = { kind: "released", value: "hunter2\n" };
	let granting = true;
	let answer: () => Promise<HostOpResult> = async () => ({ ok: true, result: { restarted: true } });
	const radio = openDurable(dir, "radio-repair", (store) =>
		createRadioRepair({
			store,
			vault: {
				grant: (serviceId, entryIds) => {
					if (!granting) return false;
					grants.set(serviceId, entryIds);
					return true;
				},
				read: async (serviceId, entryId) =>
					grants.get(serviceId)?.includes(entryId)
						? release
						: { kind: "unusable", reason: "no grant covers this service", status: 403 },
			},
			relayToHost: (op) => {
				sent.push(op.password);
				return answer();
			},
		}),
	);
	const put = (restart: boolean, entryId: string | undefined, baseRevision: number) =>
		radio.console({ kind: "radio_settings_put", restart, ...(entryId ? { entryId } : {}), baseRevision });
	return {
		dir,
		radio,
		grants,
		sent,
		put,
		read: () => radio.console({ kind: "radio_settings" }),
		grantFails: () => {
			granting = false;
		},
		releases: (next: VaultRelease) => {
			release = next;
		},
		answers: (next: () => Promise<HostOpResult>) => {
			answer = next;
		},
	};
}

describe("a frozen radio and the owner's setting", () => {
	it("asks for no restart while the setting is off, and says so", async () => {
		const w = world();
		await w.radio.onFrame(frozen(10));

		expect(w.sent).toEqual([]);
		expect(w.radio.last()).toMatchObject({ event: "frozen", outcome: "off" });
	});

	it("restarts with the granted password's first line, once per event, and keeps what repaired it", async () => {
		const w = world();
		await w.put(true, "sudo-entry", 0);
		await w.radio.onFrame(frozen(10));
		await w.radio.onFrame(frozen(10));
		const after = w.radio.last();
		await w.radio.onFrame(repaired(20, "service"));

		expect(w.sent).toEqual(["hunter2"]);
		expect(after).toMatchObject({ at: 10, outcome: "restarted" });
		expect(w.radio.last()).toMatchObject({ at: 20, event: "repaired", by: "service", outcome: "repaired" });
	});

	it("says why no restart happened: no password, a refused one, a daemon that did not answer", async () => {
		const outcome = async (arrange: (w: ReturnType<typeof world>) => unknown) => {
			const w = world();
			await w.put(true, "sudo-entry", 0);
			await arrange(w);
			await w.radio.onFrame(frozen(10));
			return [w.radio.last()?.outcome, w.sent.length];
		};

		expect(
			await Promise.all([
				outcome((w) => w.put(true, undefined, 1)),
				outcome((w) => w.releases({ kind: "unusable", reason: "deleted", status: 404 })),
				outcome((w) => w.answers(async () => ({ ok: true, result: { reason: "wrong_password" } }))),
				outcome((w) => w.answers(async () => ({ ok: false, errorKind: "disconnected" }))),
				outcome((w) => w.answers(() => Promise.reject(new Error("gone")))),
			]),
		).toEqual([
			["no_key", 0],
			["no_key", 0],
			["wrong_password", 1],
			["unreachable", 1],
			["unreachable", 1],
		]);
	});

	it("does not offer a refused password again until the setting is saved again", async () => {
		const w = world();
		await w.put(true, "sudo-entry", 0);
		w.answers(async () => ({ ok: true, result: { reason: "wrong_password" } }));
		await w.radio.onFrame(frozen(10));
		await w.radio.onFrame(frozen(20));
		const held = [w.sent.length, w.radio.last()?.outcome];
		await w.put(true, "sudo-entry", 1);
		await w.radio.onFrame(frozen(30));

		expect(held).toEqual([1, "wrong_password"]);
		expect(w.sent).toHaveLength(2);
	});

	it("keeps a refusal with the setting it met, so a password saved meanwhile is still tried", async () => {
		const w = world();
		await w.put(true, "old-entry", 0);
		let answer = (_: HostOpResult) => {};
		w.answers(
			() =>
				new Promise((resolve) => {
					answer = resolve;
				}),
		);
		const first = w.radio.onFrame(frozen(10));
		await new Promise((resolve) => setImmediate(resolve));
		await w.put(true, "new-entry", 1);
		answer({ ok: true, result: { reason: "wrong_password" } });
		await first;
		w.answers(async () => ({ ok: true, result: { restarted: true } }));
		await w.radio.onFrame(frozen(20));

		expect(w.sent).toHaveLength(2);
		expect(w.radio.last()).toMatchObject({ at: 20, outcome: "restarted" });
	});

	it("takes an event from a clock set back, and saves no setting whose grant did not land", async () => {
		const w = world();
		await w.put(true, "sudo-entry", 0);
		await w.radio.onFrame(frozen(50_000));
		await w.radio.onFrame(frozen(49_000));
		w.grantFails();
		const refused = await w.put(false, undefined, 1);

		expect(w.sent).toHaveLength(2);
		expect(refused).toMatchObject({ stored: false, refusal: "unsaved", settings: { restart: true, revision: 1 } });
	});

	it("grants the entry to its service while the setting is on, and refuses a save over a newer one", async () => {
		const w = world();
		const first = await w.put(true, "sudo-entry", 0);
		const granted = w.grants.get(RADIO_SERVICE_ID);
		const stale = await w.put(false, undefined, 0);
		const off = await w.put(false, "sudo-entry", 1);

		expect([first, stale]).toMatchObject([
			{ stored: true, settings: { restart: true, entryId: "sudo-entry", revision: 1 } },
			{ stored: false, refusal: "changed", settings: { restart: true, revision: 1 } },
		]);
		expect([granted, w.grants.get(RADIO_SERVICE_ID)]).toEqual([["sudo-entry"], []]);
		expect(off).toMatchObject({ stored: true, settings: { restart: false, entryId: "sudo-entry", revision: 2 } });
	});

	it("keeps the setting and the last repair across a restart, and drops an event it already handled", async () => {
		const w = world();
		await w.put(true, "sudo-entry", 0);
		await w.radio.onFrame(frozen(10));
		const again = world(w.dir);
		await again.radio.onFrame(frozen(10));

		expect(await again.read()).toMatchObject({
			restart: true,
			entryId: "sudo-entry",
			revision: 1,
			last: { at: 10 },
		});
		expect(again.sent).toEqual([]);
	});
});

describe("the service restart on the host", () => {
	const ran =
		(code: number | null, stderr = ""): RestartRun =>
		async () => ({ code, stderr });

	it("runs one fixed command with the password on stdin alone", async () => {
		const calls: [readonly string[], string][] = [];
		const restart = createServiceRestarter({
			platform: "linux",
			run: async (command, stdin) => {
				calls.push([command, stdin]);
				return { code: 0, stderr: "" };
			},
		});

		expect(await restart("hunter2")).toEqual({ restarted: true });
		expect(calls).toEqual([[RESTART_COMMAND, "hunter2"]]);
		expect(RESTART_COMMAND.join(" ")).not.toContain("hunter2");
		expect(RESTART_COMMAND[0]).toBe("/usr/bin/sudo");
	});

	it("reads why sudo refused, and answers unsupported where it cannot run", async () => {
		const reason = async (run: RestartRun, platform: NodeJS.Platform = "linux", password = "pw") =>
			createServiceRestarter({ platform, run })(password);

		expect(
			await Promise.all([
				reason(ran(1, "Sorry, try again.\nsudo: 1 incorrect password attempt")),
				reason(ran(1, "ada is not in the sudoers file.")),
				reason(ran(1, "Failed to restart bluetooth.service: Unit not found.")),
				reason(async () => ({ missing: true })),
				reason(ran(0), "darwin"),
				reason(ran(0), "linux", "two\nlines"),
			]),
		).toEqual([
			{ reason: "wrong_password" },
			{ reason: "not_allowed" },
			{ reason: "failed" },
			{ reason: "unsupported" },
			{ reason: "unsupported" },
			{ reason: "wrong_password" },
		]);
	});

	it("joins a restart already under way", async () => {
		let runs = 0;
		let finish = () => {};
		const restart = createServiceRestarter({
			platform: "linux",
			run: () =>
				new Promise((resolve) => {
					runs++;
					finish = () => resolve({ code: 0, stderr: "" });
				}),
		});
		const both = Promise.all([restart("pw"), restart("pw")]);
		await Promise.resolve();
		finish();

		expect(await both).toEqual([{ restarted: true }, { restarted: true }]);
		expect(runs).toBe(1);
	});
});
