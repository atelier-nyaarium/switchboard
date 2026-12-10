import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { describe, expect, it } from "vitest";
import { composeDevices } from "../gateway/compose/composeDevices.js";
import { createTapoTransport } from "../gateway/devices/tapo/transport.js";
import { fakeAmbient } from "../testing/fakeAmbient.js";
import { createFakeTapoCamera } from "../testing/fakeTapoCamera.js";

const MAC = "aa:bb:cc:dd:ee:30";
const CREDENTIAL = { admin: "minted-pass", media: { username: "switchboard", password: "media-pass" } };

function cameraStage() {
	const dataDir = fs.mkdtempSync(path.join(os.tmpdir(), "compose-camera-"));
	const camera = createFakeTapoCamera({ mac: "AA:BB:CC:DD:EE:30", password: "minted-pass" });
	const ambient = fakeAmbient({ now: () => 1_000 });
	const sealed = new Map<string, { mac: string; value: string }>();
	const granted = new Set<string>();
	const vault = { grantFails: false };
	const stage = composeDevices({
		dataDir,
		ambient,
		relayToHost: (async () => ({ ok: true, result: { candidates: [] } })) as never,
		tapoTransport: createTapoTransport({ post: camera.post, entropy: ambient.randomBytes }),
		cameraVault: {
			seal: async (mac, value) => {
				const entry = `vault-entry-${sealed.size + 1}`;
				sealed.set(entry, { mac, value });
				if (vault.grantFails) return null;
				granted.add(entry);
				return entry;
			},
			open: async (entry) => (granted.has(entry) ? (sealed.get(entry)?.value ?? null) : null),
			release: (entry) => {
				granted.delete(entry);
			},
		},
	});
	return { stage, camera, sealed, granted, vault };
}

const addDoorway = (stage: ReturnType<typeof cameraStage>["stage"], credential = CREDENTIAL) =>
	stage.console({
		kind: "device_add",
		mac: MAC,
		address: "192.168.1.40",
		name: "Doorway",
		driver: "tapo",
		credential,
	});
describe("the camera arm of the device stage", () => {
	it("adds a camera through the identify, the seal and the store", async () => {
		const { stage, sealed } = cameraStage();
		const added = await stage.console({
			kind: "device_add",
			mac: MAC,
			address: "192.168.1.40",
			name: "Doorway",
			driver: "tapo",
			credential: CREDENTIAL,
		});
		expect(added).toMatchObject({
			kind: "ok",
			record: { id: MAC, kind: "camera", driver: "tapo", address: "192.168.1.40", credential: "vault-entry-1" },
		});
		expect([...sealed.values()].map((entry) => entry.mac)).toEqual([MAC]);
	});

	it("refuses a camera add without a credential", async () => {
		const { stage, sealed } = cameraStage();
		const added = await stage.console({
			kind: "device_add",
			mac: MAC,
			address: "192.168.1.40",
			name: "Doorway",
			driver: "tapo",
		});
		expect(added).toMatchObject({ kind: "refused", refusal: { code: "invalid" } });
		expect(sealed.size).toBe(0);
	});

	it("reads a camera through the credential its add sealed", async () => {
		const { stage, camera } = cameraStage();
		await stage.console({
			kind: "device_add",
			mac: MAC,
			address: "192.168.1.40",
			name: "Doorway",
			driver: "tapo",
			credential: CREDENTIAL,
		});
		camera.facts.privacy = "on";
		const read = await stage.console({ kind: "device_read", id: MAC });
		expect(read).toMatchObject({
			kind: "camera",
			state: { state: "on" },
			model: "C216",
			motion: true,
			person: true,
			sdCard: false,
		});
	});

	it("reads a lens the camera cannot answer as unknown, never as open", async () => {
		const { stage, camera } = cameraStage();
		await stage.console({
			kind: "device_add",
			mac: MAC,
			address: "192.168.1.40",
			name: "Doorway",
			driver: "tapo",
			credential: CREDENTIAL,
		});
		camera.facts.privacy = null;
		const read = await stage.console({ kind: "device_read", id: MAC });
		expect(read).toMatchObject({ kind: "camera", state: { state: "unknown" }, motion: true });
	});

	it("refuses the read when the credential is not granted", async () => {
		const { stage, granted } = cameraStage();
		await addDoorway(stage);
		granted.clear();
		const read = await stage.console({ kind: "device_read", id: MAC });
		expect(read).toMatchObject({ kind: "refused", refusal: { code: "not_supported" } });
	});

	it("takes a paired camera's new credential when it is set up again", async () => {
		const { stage, camera, granted } = cameraStage();
		const first = await addDoorway(stage);
		camera.setPassword("reminted-pass");
		const again = await addDoorway(stage, { ...CREDENTIAL, admin: "reminted-pass" });
		expect(again).toMatchObject({ kind: "ok", record: { id: MAC, credential: "vault-entry-2" } });
		if (first.kind !== "ok" || again.kind !== "ok") throw new Error("both adds answer ok");
		expect(again.record.revision).toBeGreaterThan(first.record.revision);
		expect([...granted]).toEqual(["vault-entry-2"]);
		const read = await stage.console({ kind: "device_read", id: MAC });
		expect(read).toMatchObject({ kind: "camera", model: "C216" });
	});

	it("seals nothing new for the same credential added again", async () => {
		const { stage, sealed } = cameraStage();
		await addDoorway(stage);
		const again = await addDoorway(stage);
		expect(again).toMatchObject({ kind: "ok", record: { id: MAC, revision: 1 } });
		expect(sealed.size).toBe(1);
	});

	it("stores no camera when the credential's grant does not land", async () => {
		const { stage, vault } = cameraStage();
		vault.grantFails = true;
		const added = await addDoorway(stage);
		expect(added).toMatchObject({ kind: "refused", refusal: { code: "write_failed" } });
		expect(stage.record(MAC)).toBeNull();
	});

	it("releases a removed camera's grant", async () => {
		const { stage, granted } = cameraStage();
		const added = await addDoorway(stage);
		if (added.kind !== "ok") throw new Error("the add answers ok");
		const removed = await stage.console({ kind: "device_remove", id: MAC, revision: added.record.revision });
		expect(removed).toMatchObject({ kind: "ok" });
		expect(granted.size).toBe(0);
	});

	it("refuses the switch operations on a camera", async () => {
		const { stage } = cameraStage();
		await stage.console({
			kind: "device_add",
			mac: MAC,
			address: "192.168.1.40",
			name: "Doorway",
			driver: "tapo",
			credential: CREDENTIAL,
		});
		const set = await stage.console({ kind: "device_set", id: MAC, verb: "on" });
		expect(set).toMatchObject({ kind: "refused", refusal: { code: "not_supported" } });
	});
});
