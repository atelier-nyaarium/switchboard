// An in-process Tapo camera speaking the real V3 crypto.

import { randomBytes } from "node:crypto";
import { tapoDecrypt, tapoEncrypt, tapoLoginPlan, tapoTag } from "../gateway/devices/tapo/crypto.js";
import type { TapoAnswer, TapoPost, TapoPostBounds } from "../gateway/devices/tapo/transport.js";

export interface FakeTapoCamera {
	post: TapoPost;
	/** Counted per phase-1 login post. */
	logins(): number;
	/** Every post received, answered or not. */
	posts(): number;
	/** Posts that saw their signal end. */
	aborts(): number;
	/** The next `count` posts connect, then never answer until aborted. */
	stall(count?: number): void;
	/** While set, no post connects or answers until aborted. */
	refuseConnections(refusing: boolean): void;
	/** The next /ds answer refuses with -40401, killing the session. */
	killSession(): void;
	/** A factory reset then a new mint: sessions end. */
	setPassword(password: string): void;
	/** Mutable facts the reads answer. */
	facts: {
		mac: string;
		model: string;
		firmware: string;
		alias: string;
		/** Null: the camera cannot answer its lens. */
		privacy: "on" | "off" | null;
		motion: boolean;
		person: boolean;
		alarm: boolean;
		sdCard: boolean;
	};
}

export function createFakeTapoCamera(options: { password?: string; mac?: string } = {}): FakeTapoCamera {
	let password = options.password ?? "TPL075526460603";
	let logins = 0;
	let posts = 0;
	let aborts = 0;
	let stalls = 0;
	let refusing = false;
	let killOnce = false;
	const facts = {
		mac: options.mac ?? "AA:BB:CC:DD:EE:30",
		model: "C216",
		firmware: "1.0.4 Build 250208 Rel.48070n",
		alias: "Tapo_Camera",
		privacy: "off" as "on" | "off" | null,
		motion: true,
		person: true,
		alarm: false,
		sdCard: false,
	};

	const read = (method: string, params: Record<string, unknown>): { result?: unknown; errorCode: number } => {
		switch (method) {
			case "getDeviceInfo":
				return {
					result: {
						device_info: {
							basic_info: {
								device_model: facts.model,
								sw_version: facts.firmware,
								device_alias: facts.alias,
								mac: facts.mac.replace(/:/g, "-"),
							},
						},
					},
					errorCode: 0,
				};
			case "getLensMaskConfig":
				if (facts.privacy === null) return { result: {}, errorCode: -40210 };
				return { result: { lens_mask: { lens_mask_info: { enabled: facts.privacy } } }, errorCode: 0 };
			case "getDetectionConfig":
				return {
					result: {
						motion_detection: {
							motion_det: { enabled: facts.motion ? "on" : "off", sensitivity: "medium" },
						},
					},
					errorCode: 0,
				};
			case "getPersonDetectionConfig":
				return {
					result: {
						people_detection: { detection: { enabled: facts.person ? "on" : "off", sensitivity: "60" } },
					},
					errorCode: 0,
				};
			case "getAlertConfig":
				return {
					result: { msg_alarm: { chn1_msg_alarm_info: { enabled: facts.alarm ? "on" : "off" } } },
					errorCode: 0,
				};
			case "getSdCardStatus":
				return {
					result: {
						harddisk_manage: {
							hd_info: [
								{
									hd_info_1: {
										status: facts.sdCard ? "online" : "offline",
										detect_status: facts.sdCard ? "online" : "offline",
									},
								},
							],
						},
					},
					errorCode: 0,
				};
			case "getLastAlarmInfo":
				return {
					result: { system: { last_alarm_info: { last_alarm_type: "", last_alarm_time: "0" } } },
					errorCode: 0,
				};
			default:
				return { errorCode: -40210 };
		}
	};

	const sessions = new Map<string, { lsk: string; ivb: string; cnonce: string; hashedPassword: string }>();

	const held = (bounds: TapoPostBounds): Promise<TapoAnswer> =>
		new Promise<TapoAnswer>((_, reject) => {
			const stop = (): void => {
				aborts += 1;
				reject(new Error("post aborted"));
			};
			if (bounds.signal.aborted) stop();
			else bounds.signal.addEventListener("abort", stop, { once: true });
		});

	const post: TapoPost = async (address, path, body, headers, bounds) => {
		posts += 1;
		if (refusing) return held(bounds);
		bounds.connected();
		if (stalls > 0) {
			stalls -= 1;
			return held(bounds);
		}
		const answer: Record<string, unknown> = JSON.parse(body);
		const params = (answer.params ?? {}) as Record<string, unknown>;
		if (path === "/" && answer.method === "login") {
			const cnonce = typeof params.cnonce === "string" ? params.cnonce : "";
			if (typeof params.digest_passwd !== "string") {
				const nonce = randomBytes(8).toString("hex").toUpperCase();
				const plan = tapoLoginPlan(password, cnonce, { nonce, deviceConfirm: "" });
				logins += 1;
				return {
					status: 200,
					text: JSON.stringify({
						result: {
							data: {
								code: -40401,
								time: 9,
								max_time: 10,
								encrypt_type: ["3"],
								nonce,
								device_confirm: plan.hashedKey + nonce + cnonce,
							},
						},
						error_code: -40413,
					}),
				};
			}
			const digest = params.digest_passwd as string;
			// digest is sha256 + cnonce + nonce; the last 16 are the nonce.
			const nonce = digest.slice(-16);
			const cnonce2 = digest.slice(-32, -16);
			const expected = tapoLoginPlan(password, cnonce2, { nonce, deviceConfirm: "" });
			if (digest !== expected.digestPassword || cnonce !== cnonce2) {
				return { status: 200, text: JSON.stringify({ error_code: -40401 }) };
			}
			const stok = "FAKE_STOK";
			sessions.set(address, {
				lsk: expected.lsk,
				ivb: expected.ivb,
				cnonce: cnonce2,
				hashedPassword: expected.hashedPassword,
			});
			return {
				status: 200,
				text: JSON.stringify({ result: { user_group: "root", stok, start_seq: 446 }, error_code: 0 }),
			};
		}
		if (path.startsWith("/stok=")) {
			const session = sessions.get(address);
			if (session === undefined || path !== "/stok=FAKE_STOK/ds") {
				return { status: 200, text: JSON.stringify({ error_code: -40401 }) };
			}
			if (killOnce) {
				killOnce = false;
				sessions.delete(address);
				return { status: 200, text: JSON.stringify({ error_code: -40401 }) };
			}
			const seq = Number(headers.seq);
			const tag = headers.tapo_tag;
			if (
				!Number.isFinite(seq) ||
				typeof tag !== "string" ||
				tag !== tapoTag(session.hashedPassword, session.cnonce, body, seq)
			) {
				return { status: 200, text: JSON.stringify({ error_code: -40405 }) };
			}
			const inner = JSON.parse(
				tapoDecrypt(session.lsk, session.ivb, (params as { request?: string }).request ?? ""),
			) as {
				method?: string;
				params?: { requests?: Array<{ method?: string; params?: Record<string, unknown> }> };
			};
			if (
				inner.method !== "multipleRequest" ||
				!Array.isArray(inner.params?.requests) ||
				inner.params.requests.length === 0
			) {
				return { status: 200, text: JSON.stringify({ error_code: -40209 }) };
			}
			const request = inner.params.requests[0]!;
			const row = read(String(request.method), request.params ?? {});
			const payload = JSON.stringify({
				result: {
					responses: [{ method: request.method, result: row.result ?? {}, error_code: row.errorCode }],
				},
				error_code: 0,
			});
			return {
				status: 200,
				text: JSON.stringify({
					seq,
					result: { response: tapoEncrypt(session.lsk, session.ivb, payload) },
					error_code: 0,
				}),
			};
		}
		return { status: 404, text: "" };
	};

	return {
		post,
		logins: () => logins,
		posts: () => posts,
		aborts: () => aborts,
		stall: (count = 1) => {
			stalls += count;
		},
		refuseConnections: (next) => {
			refusing = next;
		},
		killSession: () => {
			killOnce = true;
		},
		setPassword: (next) => {
			password = next;
			sessions.clear();
		},
		facts,
	};
}
