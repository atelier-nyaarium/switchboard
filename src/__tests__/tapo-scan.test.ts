import { describe, expect, it, vi } from "vitest";
import { decrypt, encrypt } from "../gateway/devices/kasa/codec.js";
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

/** The flat 20002 shape Tapo devices answer the legacy discovery request with. */
function discovery(mac: string, deviceType = "SMART.IPCAMERA") {
	return encrypt(
		JSON.stringify({
			device_type: deviceType,
			device_model: "C216(US) 1.0",
			device_id: "8021F78D7D223FBF",
			mac,
			hw_ver: "1.0",
			fw_ver: "1.0.4 Build 250208",
			ip: "192.168.1.50",
			mgt_encrypt_schm: { encrypt_type: "KLAP", http_port: 80, lv: 2 },
			factory_default: false,
		}),
	);
}

describe("Tapo discovery scan", () => {
	it("broadcasts on 20002 and answers camera candidates", async () => {
		const socket = new MemoryUdpSocket();
		const clock = fakeClock();
		const scan = createTapoScanner({
			interfaces: () => interfaces,
			socketFactory: () => socket,
			clock: clock.clock,
		});
		const result = scan();

		expect(socket.sent).toHaveLength(1);
		expect(socket.sent[0]).toMatchObject({ port: 20_002, address: "192.168.1.255" });
		expect(decrypt(socket.sent[0]!.message)).toBe(JSON.stringify({ system: { get_sysinfo: {} } }));
		socket.reply(discovery("AA-BB-CC-DD-EE-30"), "192.168.1.50");
		clock.fire();
		const answer = await result;
		if (!("candidates" in answer)) throw new Error("expected candidates");
		expect(answer.candidates).toEqual([
			{
				mac: "aa:bb:cc:dd:ee:30",
				address: "192.168.1.50",
				alias: "C216(US) 1.0",
				model: "C216(US) 1.0",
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

	it("reads a camera answer wrapped in result", async () => {
		const socket = new MemoryUdpSocket();
		const clock = fakeClock();
		const scan = createTapoScanner({
			interfaces: () => interfaces,
			socketFactory: () => socket,
			clock: clock.clock,
		});
		const result = scan();
		socket.reply(
			encrypt(
				JSON.stringify({
					result: {
						device_type: "SMART.IPCAMERA",
						device_model: "C216",
						mac: "AA-BB-CC-DD-EE-30",
						hw_ver: "1.0",
						fw_ver: "1.0.4",
					},
				}),
			),
			"192.168.1.50",
		);
		clock.fire();
		const answer = await result;
		if (!("candidates" in answer)) throw new Error("expected candidates");
		expect(answer.candidates[0]).toMatchObject({ mac: "aa:bb:cc:dd:ee:30", driver: "tapo" });
	});

	it("ignores a datagram that is not the flat Tapo shape", async () => {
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
