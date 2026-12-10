import { describe, expect, it, vi } from "vitest";
import { DeviceDriverFailure } from "../gateway/devices/driver.js";
import { createTapoTransport, TAPO_CONNECT_MS } from "../gateway/devices/tapo/transport.js";
import { fakeAmbient } from "../testing/fakeAmbient.js";
import { createFakeTapoCamera } from "../testing/fakeTapoCamera.js";

const signal = (): AbortSignal => new AbortController().signal;
const ADDRESS = "192.168.1.40";
const PASSWORD = "TPL075526460603";
const entropy = (): Buffer => Buffer.from("AD0E189F6E1BA335", "hex").subarray(0, 8);

function refusedBy(error: unknown): DeviceDriverFailure {
	if (error instanceof DeviceDriverFailure) return error;
	throw new Error("not a driver failure");
}

describe("the Tapo transport", () => {
	it("logs in and answers a read through the securePassthrough channel", async () => {
		const camera = createFakeTapoCamera();
		const transport = createTapoTransport({
			post: camera.post,
			entropy: () => Buffer.from("AD0E189F6E1BA335", "hex").subarray(0, 8),
		});
		const call = await transport.call(
			"192.168.1.40",
			"TPL075526460603",
			"getLensMaskConfig",
			{ lens_mask: { name: ["lens_mask_info"] } },
			signal(),
		);
		expect(call.errorCode).toBe(0);
		expect(call.result).toMatchObject({ lens_mask: { lens_mask_info: { enabled: "off" } } });
		expect(camera.logins()).toBe(1);
	});

	it("reuses one session across calls", async () => {
		const camera = createFakeTapoCamera();
		const transport = createTapoTransport({
			post: camera.post,
			entropy: () => Buffer.from("AD0E189F6E1BA335", "hex").subarray(0, 8),
		});
		await transport.call(
			"192.168.1.40",
			"TPL075526460603",
			"getDeviceInfo",
			{ device_info: { name: ["basic_info"] } },
			signal(),
		);
		await transport.call(
			"192.168.1.40",
			"TPL075526460603",
			"getSdCardStatus",
			{ harddisk_manage: { table: ["hd_info"] } },
			signal(),
		);
		expect(camera.logins()).toBe(1);
	});

	it("refuses a wrong password once, without a second login attempt", async () => {
		const camera = createFakeTapoCamera();
		const transport = createTapoTransport({
			post: camera.post,
			entropy: () => Buffer.from("AD0E189F6E1BA335", "hex").subarray(0, 8),
		});
		const caught = await transport
			.call(
				"192.168.1.40",
				"wrong-password",
				"getDeviceInfo",
				{ device_info: { name: ["basic_info"] } },
				signal(),
			)
			.catch((error) => error);
		const failure = refusedBy(caught);
		expect(failure.failure.kind).toBe("refused");
		expect(camera.logins()).toBe(1);
	});

	it("logs in again when the session dies, and the call still answers", async () => {
		const camera = createFakeTapoCamera();
		const transport = createTapoTransport({
			post: camera.post,
			entropy: () => Buffer.from("AD0E189F6E1BA335", "hex").subarray(0, 8),
		});
		await transport.call(
			"192.168.1.40",
			"TPL075526460603",
			"getDeviceInfo",
			{ device_info: { name: ["basic_info"] } },
			signal(),
		);
		camera.killSession();
		const call = await transport.call(
			"192.168.1.40",
			"TPL075526460603",
			"getLensMaskConfig",
			{ lens_mask: { name: ["lens_mask_info"] } },
			signal(),
		);
		expect(call.errorCode).toBe(0);
		expect(camera.logins()).toBe(2);
	});

	it("answers an unknown method as the row's error code, not a throw", async () => {
		const camera = createFakeTapoCamera();
		const transport = createTapoTransport({
			post: camera.post,
			entropy: () => Buffer.from("AD0E189F6E1BA335", "hex").subarray(0, 8),
		});
		const call = await transport.call("192.168.1.40", "TPL075526460603", "noSuchMethod", {}, signal());
		expect(call.errorCode).toBe(-40210);
	});

	it("refuses when the connect bound has already passed", async () => {
		const camera = createFakeTapoCamera();
		const transport = createTapoTransport({
			post: camera.post,
			entropy: () => Buffer.from("AD0E189F6E1BA335", "hex").subarray(0, 8),
		});
		const connectBy = AbortSignal.abort();
		const caught = await transport
			.call(
				"192.168.1.40",
				"TPL075526460603",
				"getDeviceInfo",
				{ device_info: { name: ["basic_info"] } },
				signal(),
				connectBy,
			)
			.catch((error) => error);
		const failure = refusedBy(caught);
		if (failure.failure.kind !== "unreachable") throw new Error("expected unreachable");
		expect(failure.failure.sent ?? false).toBe(false);
	});

	it("logs in again when the password changed between calls", async () => {
		const camera = createFakeTapoCamera({ password: "new-minted-pass" });
		const transport = createTapoTransport({
			post: camera.post,
			entropy: () => Buffer.from("AD0E189F6E1BA335", "hex").subarray(0, 8),
		});
		const refused = await transport
			.call(
				"192.168.1.40",
				"TPL075526460603",
				"getDeviceInfo",
				{ device_info: { name: ["basic_info"] } },
				signal(),
			)
			.catch((error) => error);
		expect(refusedBy(refused).failure.kind).toBe("refused");
		const call = await transport.call(
			"192.168.1.40",
			"new-minted-pass",
			"getDeviceInfo",
			{ device_info: { name: ["basic_info"] } },
			signal(),
		);
		expect(call.errorCode).toBe(0);
		expect(camera.logins()).toBe(2);
	});

	it("ends a stalled post when the caller's signal aborts, and sends nothing more", async () => {
		const camera = createFakeTapoCamera();
		const transport = createTapoTransport({ post: camera.post, entropy });
		await transport.call(ADDRESS, PASSWORD, "getDeviceInfo", { device_info: { name: ["basic_info"] } }, signal());
		const before = camera.posts();
		camera.stall();
		const lease = new AbortController();
		const pending = transport
			.call(ADDRESS, PASSWORD, "getLensMaskConfig", { lens_mask: { name: ["lens_mask_info"] } }, lease.signal)
			.catch((error) => error);
		await vi.waitFor(() => expect(camera.posts()).toBe(before + 1));
		lease.abort();
		const failure = refusedBy(await pending);
		expect(failure.failure).toMatchObject({ kind: "timeout", sent: true });
		expect(camera.aborts()).toBe(1);
		expect(camera.posts()).toBe(before + 1);
	});

	it("does not send a login's second post once the first outlasted the signal", async () => {
		const camera = createFakeTapoCamera();
		const transport = createTapoTransport({ post: camera.post, entropy });
		camera.stall();
		const lease = new AbortController();
		const pending = transport
			.call(ADDRESS, PASSWORD, "getDeviceInfo", { device_info: { name: ["basic_info"] } }, lease.signal)
			.catch((error) => error);
		await vi.waitFor(() => expect(camera.posts()).toBe(1));
		lease.abort();
		expect(refusedBy(await pending).failure.kind).toBe("timeout");
		expect(camera.posts()).toBe(1);
		expect(camera.aborts()).toBe(1);
	});

	it("fails unreachable with nothing sent when the camera never accepts a connection", async () => {
		const camera = createFakeTapoCamera();
		const ambient = fakeAmbient({ drive: "manual" });
		const transport = createTapoTransport({ post: camera.post, entropy, timers: ambient });
		camera.refuseConnections(true);
		const pending = transport
			.call(ADDRESS, PASSWORD, "getDeviceInfo", { device_info: { name: ["basic_info"] } }, signal())
			.catch((error) => error);
		await vi.waitFor(() => expect(camera.posts()).toBe(1));
		await ambient.advance(TAPO_CONNECT_MS);
		const failure = refusedBy(await pending);
		expect(failure.failure).toMatchObject({ kind: "unreachable", sent: false });
		expect(camera.aborts()).toBe(1);
		expect(camera.posts()).toBe(1);
	});
});
