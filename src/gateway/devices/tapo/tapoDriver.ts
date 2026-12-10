// Identity before any read. A method this model lacks reads as absent, never failed.

import type { DeviceRecord } from "../../../shared/schemasDevices.js";
import { normalizeDeviceMac } from "../../../shared/schemasDevices.js";
import { DeviceDriverFailure, type DeviceOperationContext } from "../driver.js";
import { createTapoTransport, type TapoCall, type TapoTimers, type TapoTransport } from "./transport.js";
export interface CameraRead {
	/** The privacy shutter: true means the lens is covered; absent when unread. */
	privacy?: boolean;
	readAt: number;
	model?: string;
	firmware?: string;
	alias?: string;
	motion?: boolean;
	person?: boolean;
	alarm?: boolean;
	sdCard?: boolean;
	lastAlarm?: { type: string; at: number };
}

export function cameraStateOf(read: CameraRead): "on" | "off" | "unknown" {
	if (read.privacy === undefined) return "unknown";
	return read.privacy ? "on" : "off";
}

export interface CameraDriver {
	/** Answers the camera's MAC, colon form. */
	identify(address: string, password: string, ctx: DeviceOperationContext): Promise<string>;
	read(record: DeviceRecord, password: string, ctx: DeviceOperationContext): Promise<CameraRead>;
}

interface BasicInfo {
	device_model?: string;
	sw_version?: string;
	device_alias?: string;
	mac?: string;
}

function readBasicInfo(call: TapoCall): BasicInfo {
	const result = call.result as { device_info?: { basic_info?: Record<string, unknown> } } | undefined;
	const info = result?.device_info?.basic_info;
	if (info === undefined) return {};
	const read = (key: string): string | undefined => {
		const value = info[key];
		return typeof value === "string" ? value : undefined;
	};
	return {
		device_model: read("device_model"),
		sw_version: read("sw_version"),
		device_alias: read("device_alias"),
		mac: read("mac"),
	};
}

function enabledOf(call: TapoCall | undefined, path: string[]): boolean | undefined {
	let node: unknown = call?.result;
	for (const step of path) {
		if (node === null || typeof node !== "object" || Array.isArray(node)) return undefined;
		node = (node as Record<string, unknown>)[step];
	}
	if (node === null || typeof node !== "object" || Array.isArray(node)) return undefined;
	const enabled = (node as Record<string, unknown>).enabled;
	if (enabled === "on" || enabled === true) return true;
	if (enabled === "off" || enabled === false) return false;
	return undefined;
}

function lastAlarmOf(call: TapoCall | undefined): { type: string; at: number } | undefined {
	const result = call?.result as { system?: { last_alarm_info?: Record<string, unknown> } } | undefined;
	const info = result?.system?.last_alarm_info;
	if (info === undefined) return undefined;
	const type = info.last_alarm_type;
	const at = info.last_alarm_time;
	if (typeof type !== "string" || typeof at !== "string") return undefined;
	const seconds = Number(at);
	if (!Number.isFinite(seconds) || seconds <= 0) return undefined;
	return { type, at: Math.floor(seconds) };
}

function sdCardOf(call: TapoCall | undefined): boolean | undefined {
	const result = call?.result as { harddisk_manage?: { hd_info?: unknown[] } } | undefined;
	const rows = result?.harddisk_manage?.hd_info;
	if (!Array.isArray(rows) || rows.length === 0) return undefined;
	const row = rows[0] as { hd_info_1?: Record<string, unknown> } | undefined;
	const status = row?.hd_info_1?.status;
	return status === "online" ? true : status === "offline" ? false : undefined;
}

/** The camera counts calls too close together; keep them in order. */
const CALL_GAP_MS = 120;

export function createTapoDriver(
	options:
		| { transport: TapoTransport; entropy: (size: number) => Buffer }
		| { transport?: undefined; entropy: (size: number) => Buffer; timers: TapoTimers },
): CameraDriver {
	const transport = options.transport ?? createTapoTransport({ entropy: options.entropy, timers: options.timers });

	const deviceInfo = async (address: string, password: string, ctx: DeviceOperationContext): Promise<BasicInfo> => {
		const call = await transport.call(
			address,
			password,
			"getDeviceInfo",
			{ device_info: { name: ["basic_info"] } },
			ctx.signal,
		);
		if (call.errorCode !== 0) {
			throw new DeviceDriverFailure({
				kind: "refused",
				code: call.errorCode,
				message: `the camera refused getDeviceInfo (error_code ${call.errorCode})`,
			});
		}
		return readBasicInfo(call);
	};

	return {
		async identify(address, password, ctx) {
			const info = await deviceInfo(address, password, ctx);
			const mac = info.mac !== undefined ? normalizeDeviceMac(info.mac) : null;
			if (mac === null) {
				throw new DeviceDriverFailure({ kind: "unreachable", detail: "the camera did not answer its MAC" });
			}
			return mac;
		},
		async read(record, password, ctx) {
			const info = await deviceInfo(record.address, password, ctx);
			const mac = info.mac !== undefined ? normalizeDeviceMac(info.mac) : null;
			if (mac !== record.id) {
				throw new DeviceDriverFailure({
					kind: "wrong_device",
					detail: `address answers ${mac ?? "no MAC"}; expected ${record.id}`,
				});
			}
			const readAt = ctx.ambient.now();
			const gap = async (): Promise<void> => {
				await new Promise<void>((resolve) => {
					ctx.ambient.setTimer(() => resolve(), CALL_GAP_MS);
				});
			};
			const optional = async (method: string, params: object): Promise<TapoCall | undefined> => {
				await gap();
				const call = await transport.call(record.address, password, method, params, ctx.signal);
				return call.errorCode === 0 ? call : undefined;
			};
			const lens = await optional("getLensMaskConfig", { lens_mask: { name: ["lens_mask_info"] } });
			const motion = await optional("getDetectionConfig", { motion_detection: { name: ["motion_det"] } });
			const person = await optional("getPersonDetectionConfig", { people_detection: { name: ["detection"] } });
			const alarm = await optional("getAlertConfig", { msg_alarm: { name: ["chn1_msg_alarm_info"] } });
			const sd = await optional("getSdCardStatus", { harddisk_manage: { table: ["hd_info"] } });
			const last = await optional("getLastAlarmInfo", { system: { name: ["last_alarm_info"] } });
			const motionOn = enabledOf(motion, ["motion_detection", "motion_det"]);
			const personOn = enabledOf(person, ["people_detection", "detection"]);
			const alarmOn = enabledOf(alarm, ["msg_alarm", "chn1_msg_alarm_info"]);
			const sdOn = sdCardOf(sd);
			const lensOn = enabledOf(lens, ["lens_mask", "lens_mask_info"]);
			return {
				...(lensOn === undefined ? {} : { privacy: lensOn }),
				readAt,
				...(info.device_model === undefined ? {} : { model: info.device_model }),
				...(info.sw_version === undefined ? {} : { firmware: info.sw_version }),
				...(info.device_alias === undefined ? {} : { alias: info.device_alias }),
				...(motionOn === undefined ? {} : { motion: motionOn }),
				...(personOn === undefined ? {} : { person: personOn }),
				...(alarmOn === undefined ? {} : { alarm: alarmOn }),
				...(sdOn === undefined ? {} : { sdCard: sdOn }),
				...(lastAlarmOf(last) === undefined ? {} : { lastAlarm: lastAlarmOf(last) }),
			};
		},
	};
}
