import { describe, expect, it, vi } from "vitest";
import { encrypt } from "../gateway/devices/kasa/codec.js";
import { createTapoScanner, type TapoInterfaceList, type TapoUdpSocket } from "../mcp/devcontainer/tapoScan.js";
import type { TimerHandle } from "../shared/ambient.js";

interface SentPacket {
	message: Uint8Array;
	port: number;
	address: string;
}

class MemoryUdpSocket implements TapoUdpSocket {
	readonly sent: SentPacket[] = [];
	closed = false;
	private readonly messageListeners: Array<(message: Uint8Array, remote: { address: string }) => void> = [];
	private readonly errorListeners: Array<(error: Error) => void> = [];
	private readonly listeningListeners: Array<() => void> = [];

	on(event: "message", listener: (message: Uint8Array, remote: { address: string }) => void): void;
	on(event: "error", listener: (error: Error) => void): void;
	on(
		event: "message" | "error",
		listener: ((message: Uint8Array, remote: { address: string }) => void) | ((error: Error) => void),
	): void {
		if (event === "message") {
			this.messageListeners.push(listener as (message: Uint8Array, remote: { address: string }) => void);
		} else this.errorListeners.push(listener as (error: Error) => void);
	}

	once(event: "listening", listener: () => void): void {
		if (event === "listening") this.listeningListeners.push(listener);
	}

	bind(): void {
		for (const listener of this.listeningListeners) listener();
	}

	setBroadcast(): void {}

	send(message: Uint8Array, port: number, address: string, callback: (error: Error | null) => void): void {
		this.sent.push({ message, port, address });
		callback(null);
	}

	close(): void {
		this.closed = true;
	}

	reply(message: Uint8Array, address: string): void {
		for (const listener of this.messageListeners) listener(message, { address });
	}
}

function fakeClock() {
	let pending: (() => void) | undefined;
	let scheduledMs = 0;
	const handle = {} as TimerHandle;
	return {
		clock: {
			setTimer: vi.fn((run: () => void, ms: number) => {
				pending = run;
				scheduledMs = ms;
				return handle;
			}),
			clearTimer: vi.fn(() => {
				pending = undefined;
			}),
		},
		fire: () => {
			const run = pending;
			pending = undefined;
			run?.();
		},
		scheduledMs: () => scheduledMs,
	};
}

const interfaces: TapoInterfaceList = {
	lo: [{ address: "127.0.0.1", netmask: "255.0.0.0", family: "IPv4", internal: true }],
	wlan0: [{ address: "192.168.1.34", netmask: "255.255.255.0", family: "IPv4", internal: false }],
};

function framed(body: unknown): Uint8Array {
	return Buffer.concat([Buffer.alloc(16, 2), Buffer.from(JSON.stringify(body), "utf8")]);
}

/** A header, then the answer wrapped in `result`. */
function discovery(mac: string, deviceType = "SMART.IPCAMERA") {
	return framed({
		error_code: 0,
		result: {
			device_type: deviceType,
			device_model: "C216",
			device_name: "Front door",
			device_id: "8021F78D7D223FBF",
			mac,
			hardware_version: "1.0",
			firmware_version: "1.0.4 Build 250208",
			ip: "192.168.1.50",
			factory_default: false,
		},
	});
}

describe("Tapo discovery scan", () => {
	it("broadcasts on 20002 and answers camera candidates", async () => {
		const socket = new MemoryUdpSocket();
		const clock = fakeClock();
		const scan = createTapoScanner({
			interfaces: () => interfaces,
			socketFactory: () => socket,
			clock: clock.clock,
			publicKey: () => "PEM",
			serial: () => 7,
		});
		const result = scan();

		expect(socket.sent).toHaveLength(1);
		expect(socket.sent[0]).toMatchObject({ port: 20_002, address: "192.168.1.255" });
		const sent = Buffer.from(socket.sent[0]!.message);
		expect(JSON.parse(sent.subarray(16).toString("utf8"))).toEqual({ params: { rsa_key: "PEM" } });
		expect(sent.readUInt16BE(4)).toBe(sent.length - 16);
		socket.reply(discovery("AA-BB-CC-DD-EE-30"), "192.168.1.50");
		clock.fire();
		const answer = await result;
		if (!("candidates" in answer)) throw new Error("expected candidates");
		expect(answer.candidates).toEqual([
			{
				mac: "aa:bb:cc:dd:ee:30",
				address: "192.168.1.50",
				alias: "Front door",
				model: "C216",
				hardware: "1.0",
				firmware: "1.0.4 Build 250208",
				driver: "tapo",
			},
		]);
		expect(socket.closed).toBe(true);
	});

	it("ignores a Tapo plug answering the same broadcast", async () => {
		const socket = new MemoryUdpSocket();
		const clock = fakeClock();
		const scan = createTapoScanner({
			interfaces: () => interfaces,
			socketFactory: () => socket,
			clock: clock.clock,
		});
		const result = scan();
		socket.reply(discovery("AA-BB-CC-DD-EE-FF", "SMART.SMARTPLUGSWITCH"), "192.168.1.60");
		clock.fire();
		const answer = await result;
		if (!("candidates" in answer)) throw new Error("expected candidates");
		expect(answer.candidates).toEqual([]);
	});

	it("ignores a datagram that is not a Tapo answer", async () => {
		const socket = new MemoryUdpSocket();
		const clock = fakeClock();
		const scan = createTapoScanner({
			interfaces: () => interfaces,
			socketFactory: () => socket,
			clock: clock.clock,
		});
		const result = scan();
		socket.reply(
			encrypt(JSON.stringify({ system: { get_sysinfo: { mac: "AA:BB:CC:DD:EE:FF" } } })),
			"192.168.1.70",
		);
		clock.fire();
		const answer = await result;
		if (!("candidates" in answer)) throw new Error("expected candidates");
		expect(answer.candidates).toEqual([]);
	});
});
