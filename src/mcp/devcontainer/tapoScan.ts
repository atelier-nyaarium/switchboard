import { generateKeyPairSync, randomBytes } from "node:crypto";
import type { RemoteInfo } from "node:dgram";
import { createSocket } from "node:dgram";
import { networkInterfaces } from "node:os";
import { type Ambient, processAmbient, type TimerHandle } from "../../shared/ambient.js";
import { type HostTapoScanResult, HostTapoScanResultSchema } from "../../shared/host-op.js";
import { DEVICE_MAX_RECORDS, DeviceCandidateSchema, normalizeDeviceMac } from "../../shared/schemasDevices.js";

const DISCOVERY_PORT = 20_002;
const SCAN_WINDOW_MS = 4_000;
const MAX_SCAN_DATAGRAM_BYTES = 4096;
const MAX_SCAN_DATAGRAMS = 1024;
const HEADER_BYTES = 16;
const CRC_SEED = 0x5a6b7c8d;

function crc32(bytes: Uint8Array): number {
	let crc = 0xffffffff;
	for (const byte of bytes) {
		crc ^= byte;
		for (let bit = 0; bit < 8; bit++) crc = crc & 1 ? (crc >>> 1) ^ 0xedb88320 : crc >>> 1;
	}
	return (crc ^ 0xffffffff) >>> 0;
}

/** A camera answers only a request carrying a real public key. */
export function tapoDiscoveryRequest(publicKeyPem: string, serial: number): Uint8Array {
	const payload = Buffer.from(JSON.stringify({ params: { rsa_key: publicKeyPem } }), "utf8");
	const packet = Buffer.alloc(HEADER_BYTES + payload.length);
	packet.writeUInt8(2, 0);
	packet.writeUInt8(0, 1);
	packet.writeUInt16BE(1, 2);
	packet.writeUInt16BE(payload.length, 4);
	packet.writeUInt8(17, 6);
	packet.writeUInt8(0, 7);
	packet.writeUInt32BE(serial >>> 0, 8);
	packet.writeUInt32BE(CRC_SEED, 12);
	payload.copy(packet, HEADER_BYTES);
	packet.writeUInt32BE(crc32(packet), 12);
	return packet;
}

let heldKey: string | undefined;

function processKey(): string {
	heldKey ??= generateKeyPairSync("rsa", {
		modulusLength: 2048,
		publicKeyEncoding: { type: "spki", format: "pem" },
		privateKeyEncoding: { type: "pkcs8", format: "pem" },
	}).publicKey;
	return heldKey;
}

export interface TapoNetworkInterface {
	address: string;
	netmask: string;
	family: string | number;
	internal: boolean;
}

export type TapoInterfaceList = Record<string, readonly TapoNetworkInterface[] | undefined>;

export interface TapoUdpSocket {
	on(event: "message", listener: (message: Uint8Array, remote: Pick<RemoteInfo, "address">) => void): void;
	on(event: "error", listener: (error: Error) => void): void;
	once(event: "listening", listener: () => void): void;
	bind(port: number): void;
	setBroadcast(enabled: boolean): void;
	send(message: Uint8Array, port: number, address: string, callback: (error: Error | null) => void): void;
	close(): void;
}

export interface TapoScannerDeps {
	interfaces?: () => TapoInterfaceList;
	socketFactory?: () => TapoUdpSocket;
	clock?: Pick<Ambient, "setTimer" | "clearTimer">;
	publicKey?: () => string;
	serial?: () => number;
}

function ipv4Parts(value: string): number[] | null {
	const parts = value.split(".");
	if (parts.length !== 4) return null;
	const numbers = parts.map((part) => (/^\d{1,3}$/.test(part) ? Number(part) : Number.NaN));
	if (numbers.some((part) => !Number.isInteger(part) || part < 0 || part > 255)) return null;
	return numbers;
}

function ipv4Number(parts: number[]): number {
	return parts.reduce((value, part) => ((value << 8) | part) >>> 0, 0);
}

function ipv4Text(value: number): string {
	return [24, 16, 8, 0].map((shift) => (value >>> shift) & 0xff).join(".");
}

function broadcastOf(address: string, netmask: string): string | null {
	const addressParts = ipv4Parts(address);
	const maskParts = ipv4Parts(netmask);
	if (!addressParts || !maskParts) return null;
	const hostMask = ~ipv4Number(maskParts) >>> 0;
	// /31, /32 lack broadcast.
	if (hostMask < 2) return null;
	return ipv4Text((ipv4Number(addressParts) | hostMask) >>> 0);
}

function broadcastAddresses(interfaces: TapoInterfaceList): string[] {
	const addresses: string[] = [];
	for (const entries of Object.values(interfaces)) {
		for (const entry of entries ?? []) {
			if (entry.internal || (entry.family !== "IPv4" && entry.family !== 4) || entry.address.startsWith("127."))
				continue;
			const broadcast = broadcastOf(entry.address, entry.netmask);
			if (broadcast) addresses.push(broadcast);
		}
	}
	return addresses;
}

/** A header, then JSON wrapped in `result`. A Tapo plug stays unlisted until its driver exists. */
function candidateOf(message: Uint8Array, remote: Pick<RemoteInfo, "address">) {
	try {
		if (message.byteLength <= HEADER_BYTES) return null;
		const decoded = JSON.parse(Buffer.from(message.subarray(HEADER_BYTES)).toString("utf8")) as Record<
			string,
			unknown
		>;
		const result = decoded.result;
		const body =
			result !== null && typeof result === "object" && !Array.isArray(result)
				? (result as Record<string, unknown>)
				: decoded;
		const deviceType = typeof body.device_type === "string" ? body.device_type.toUpperCase() : "";
		if (!deviceType.includes("IPCAMERA")) return null;
		const mac = typeof body.mac === "string" ? normalizeDeviceMac(body.mac) : null;
		if (!mac) return null;
		const model = typeof body.device_model === "string" ? body.device_model : "";
		const parsed = DeviceCandidateSchema.safeParse({
			mac,
			address: remote.address,
			alias: (typeof body.device_name === "string" && body.device_name) || model || "Tapo camera",
			model,
			hardware: typeof body.hardware_version === "string" ? body.hardware_version : "",
			firmware: typeof body.firmware_version === "string" ? body.firmware_version : "",
			driver: "tapo",
		});
		return parsed.success ? parsed.data : null;
	} catch {
		return null;
	}
}

export function createTapoScanner(deps: TapoScannerDeps = {}): () => Promise<HostTapoScanResult> {
	const listInterfaces = deps.interfaces ?? networkInterfaces;
	const socketFactory = deps.socketFactory ?? (() => createSocket("udp4") as unknown as TapoUdpSocket);
	const clock = deps.clock ?? processAmbient();
	const publicKey = deps.publicKey ?? processKey;
	const serial = deps.serial ?? (() => randomBytes(4).readUInt32BE(0));

	return async () => {
		let broadcasts: string[];
		try {
			broadcasts = broadcastAddresses(listInterfaces());
		} catch {
			return HostTapoScanResultSchema.parse({ reason: "no_interface" });
		}
		if (broadcasts.length === 0) return HostTapoScanResultSchema.parse({ reason: "no_interface" });

		let socket: TapoUdpSocket;
		try {
			socket = socketFactory();
		} catch {
			return HostTapoScanResultSchema.parse({ reason: "socket" });
		}

		return new Promise((resolve) => {
			const candidates: Array<ReturnType<typeof DeviceCandidateSchema.parse>> = [];
			const seen = new Set<string>();
			let timer: TimerHandle | undefined;
			let settled = false;
			let datagrams = 0;
			const finish = (result: HostTapoScanResult): void => {
				if (settled) return;
				settled = true;
				if (timer !== undefined) clock.clearTimer(timer);
				try {
					socket.close();
				} catch {}
				resolve(HostTapoScanResultSchema.parse(result));
			};

			try {
				timer = clock.setTimer(() => {
					finish({ reason: "socket" });
				}, SCAN_WINDOW_MS);
				socket.on("error", () => finish({ reason: "socket" }));
				socket.on("message", (message, remote) => {
					if (settled) return;
					datagrams += 1;
					if (message.byteLength <= MAX_SCAN_DATAGRAM_BYTES && candidates.length < DEVICE_MAX_RECORDS) {
						const candidate = candidateOf(message, remote);
						if (candidate && !seen.has(candidate.mac)) {
							seen.add(candidate.mac);
							candidates.push(candidate);
						}
					}
					if (datagrams >= MAX_SCAN_DATAGRAMS) finish({ candidates });
				});
				socket.once("listening", () => {
					try {
						if (timer !== undefined) clock.clearTimer(timer);
						timer = clock.setTimer(() => finish({ candidates }), SCAN_WINDOW_MS);
						socket.setBroadcast(true);
						let failedSends = 0;
						const request = tapoDiscoveryRequest(publicKey(), serial());
						for (const address of broadcasts) {
							socket.send(request, DISCOVERY_PORT, address, (error) => {
								if (error && ++failedSends === broadcasts.length) finish({ reason: "socket" });
							});
						}
					} catch {
						finish({ reason: "socket" });
					}
				});
				socket.bind(0);
			} catch {
				finish({ reason: "socket" });
			}
		});
	};
}
