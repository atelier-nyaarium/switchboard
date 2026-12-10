import { describe, expect, it } from "vitest";
import { DeviceDriverFailure, effectLatch } from "../gateway/devices/driver.js";
import { createTapoDriver } from "../gateway/devices/tapo/tapoDriver.js";
import { createTapoTransport } from "../gateway/devices/tapo/transport.js";
import { fakeAmbient } from "../testing/fakeAmbient.js";
import { createFakeTapoCamera } from "../testing/fakeTapoCamera.js";

const MAC = "aa:bb:cc:dd:ee:30";
const ambient = fakeAmbient({ now: () => 1_000 });

const context = () => ({
	ambient,
	signal: new AbortController().signal,
	effect: effectLatch(() => true),
});

async function failureOf(promise: Promise<unknown>): Promise<DeviceDriverFailure> {
	const caught = await promise.catch((error) => error);
	if (caught instanceof DeviceDriverFailure) return caught;
	throw new Error("not a driver failure");
}

describe("the Tapo camera driver", () => {
	it("identifies the camera by its MAC", async () => {
		const camera = createFakeTapoCamera({ mac: "AA:BB:CC:DD:EE:30" });
		const driver = createTapoDriver({
			transport: createTapoTransport({ post: camera.post, entropy: ambient.randomBytes }),
			entropy: ambient.randomBytes,
		});
		expect(await driver.identify("192.168.1.40", "TPL075526460603", context())).toBe(MAC);
	});

	it("reads the camera's facts and maps the privacy shutter to the state", async () => {
		const camera = createFakeTapoCamera({ mac: "AA:BB:CC:DD:EE:30" });
		camera.facts.privacy = "on";
		camera.facts.alarm = true;
		const driver = createTapoDriver({
			transport: createTapoTransport({ post: camera.post, entropy: ambient.randomBytes }),
			entropy: ambient.randomBytes,
		});
		const read = await driver.read(
			{
				id: MAC,
				name: "Cam",
				kind: "camera",
				driver: "tapo",
				address: "192.168.1.40",
				credential: "entry",
				revision: 1,
			},
			"TPL075526460603",
			context(),
		);
		expect(read.privacy).toBe(true);
		expect(read.model).toBe("C216");
		expect(read.motion).toBe(true);
		expect(read.person).toBe(true);
		expect(read.alarm).toBe(true);
		expect(read.sdCard).toBe(false);
		expect(read.lastAlarm).toBeUndefined();
	});

	it("refuses another camera's address", async () => {
		const camera = createFakeTapoCamera({ mac: "AA:BB:CC:DD:EE:30" });
		const driver = createTapoDriver({
			transport: createTapoTransport({ post: camera.post, entropy: ambient.randomBytes }),
			entropy: ambient.randomBytes,
		});
		const failure = await failureOf(
			driver.read(
				{
					id: "aa:bb:cc:dd:ee:ff",
					name: "Cam",
					kind: "camera",
					driver: "tapo",
					address: "192.168.1.40",
					credential: "entry",
					revision: 1,
				},
				"TPL075526460603",
				context(),
			),
		);
		expect(failure.failure.kind).toBe("wrong_device");
	});
});
