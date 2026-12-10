// One cached session per address; a refused /ds request logs in once more and retries once.
// A refused login is never retried: failures count toward the device's lockout.

import { request as httpsRequest } from "node:https";
import type { TLSSocket } from "node:tls";
import type { Ambient, TimerHandle } from "../../../shared/ambient.js";
import { DeviceDriverFailure } from "../driver.js";
import {
	type TapoLoginPlan,
	tapoConfirmMatches,
	tapoDecrypt,
	tapoEncrypt,
	tapoLoginPlan,
	tapoSha256Hex,
	tapoTag,
} from "./crypto.js";

export const TAPO_PORT = 443;
export const TAPO_MAX_ANSWER_BYTES = 256 * 1024;
export const TAPO_CONNECT_MS = 5_000;
export const TAPO_POST_MS = 10_000;
const UA = "Tapo CameraClient Android";
const NEVER_ACCEPTED = "Tapo camera did not accept a connection";
/** The device answers these by killing the session. */
const SESSION_ERROR_CODES = new Set([-40401, -40421]);

export type TapoTimers = Pick<Ambient, "setTimer" | "clearTimer">;

export interface TapoAnswer {
	status: number;
	text: string;
}

export interface TapoPostBounds {
	signal: AbortSignal;
	/** The connection opened; a write may reach the device. */
	connected(): void;
}

/** The one network seam; a post only stops when told. */
export type TapoPost = (
	address: string,
	path: string,
	body: string,
	headers: Record<string, string>,
	bounds: TapoPostBounds,
) => Promise<TapoAnswer>;

export interface TapoCall {
	result?: unknown;
	errorCode: number;
}

export interface TapoTransport {
	/** `connectBy` bounds the call's first connection; ending first sent nothing. */
	call(
		address: string,
		password: string,
		method: string,
		params: object,
		signal: AbortSignal,
		connectBy?: AbortSignal,
	): Promise<TapoCall>;
}

interface Session {
	stok: string;
	seq: number;
	cnonce: string;
	plan: TapoLoginPlan;
}

function unreachable(detail: string, sent = false): DeviceDriverFailure {
	return new DeviceDriverFailure({ kind: "unreachable", detail, sent });
}

function refused(message: string, code = 0): DeviceDriverFailure {
	return new DeviceDriverFailure({ kind: "refused", code, message });
}

function timedOut(sent: boolean): DeviceDriverFailure {
	return new DeviceDriverFailure({
		kind: "timeout",
		detail: sent
			? "Tapo request was sent, but no answer arrived before the deadline; its outcome is unknown"
			: "Tapo operation ended before the request was sent",
		sent,
	});
}

function parseJson(text: string): Record<string, unknown> {
	try {
		const value: unknown = JSON.parse(text);
		if (value === null || typeof value !== "object" || Array.isArray(value)) throw new Error("not an object");
		return value as Record<string, unknown>;
	} catch {
		throw unreachable("Tapo returned an invalid response", true);
	}
}

function dataOf(answer: Record<string, unknown>): Record<string, unknown> | undefined {
	const result = answer.result;
	if (result === null || typeof result !== "object" || Array.isArray(result)) return undefined;
	const data = (result as Record<string, unknown>).data;
	if (data === null || typeof data !== "object" || Array.isArray(data)) return undefined;
	return data as Record<string, unknown>;
}

/** Self-signed certificate; the login math binds the password. */
const realPost: TapoPost = (address, path, body, headers, bounds) =>
	new Promise<TapoAnswer>((resolve, reject) => {
		let opened = false;
		const open = (): void => {
			if (opened) return;
			opened = true;
			bounds.connected();
		};
		const req = httpsRequest(
			{
				host: address,
				port: TAPO_PORT,
				path,
				method: "POST",
				rejectUnauthorized: false,
				headers: { "Content-Type": "application/json", "User-Agent": UA, ...headers },
			},
			(res) => {
				open();
				let text = "";
				let bytes = 0;
				let done = false;
				res.on("data", (chunk: Buffer) => {
					if (done) return;
					bytes += chunk.length;
					if (bytes > TAPO_MAX_ANSWER_BYTES) {
						done = true;
						req.destroy();
						reject(unreachable("Tapo answer exceeded 256 KiB", true));
						return;
					}
					text += String(chunk);
				});
				res.on("end", () => {
					if (!done) resolve({ status: res.statusCode ?? 0, text });
				});
				res.on("error", () => {
					done = true;
					reject(unreachable("Tapo connection ended before the answer", true));
				});
			},
		);
		const stop = (): void => {
			req.destroy();
			reject(timedOut(opened));
		};
		if (bounds.signal.aborted) {
			stop();
			return;
		}
		bounds.signal.addEventListener("abort", stop, { once: true });
		req.on("close", () => bounds.signal.removeEventListener("abort", stop));
		req.on("socket", (socket) => {
			if (!socket.connecting) open();
			else (socket as TLSSocket).once("secureConnect", open);
		});
		req.on("error", (error) => {
			reject(
				opened
					? unreachable("Tapo connection ended before the answer", true)
					: unreachable(`Tapo connection failed: ${error.message}`),
			);
		});
		req.end(body, open);
	});

interface Reach {
	address: string;
	signal: AbortSignal;
	connectBy: AbortSignal | undefined;
	reached: boolean;
}

/** The real post needs the timers that bound it. */
export type TapoTransportOptions =
	| { post: TapoPost; entropy: (size: number) => Buffer; timers?: TapoTimers }
	| { post?: undefined; entropy: (size: number) => Buffer; timers: TapoTimers };

export function createTapoTransport(options: TapoTransportOptions): TapoTransport {
	const post = options.post ?? realPost;
	const timers = options.timers;
	const sessions = new Map<string, Session>();

	/** Ends at the caller's signal, TAPO_POST_MS, or unconnected at TAPO_CONNECT_MS or connectBy. */
	function postWithin(reach: Reach, path: string, body: string, headers: Record<string, string>) {
		const { signal } = reach;
		const connectBy = reach.reached ? undefined : reach.connectBy;
		return new Promise<TapoAnswer>((resolve, reject) => {
			if (signal.aborted) {
				reject(timedOut(false));
				return;
			}
			if (connectBy?.aborted) {
				reject(unreachable(NEVER_ACCEPTED));
				return;
			}
			const stop = new AbortController();
			const held: TimerHandle[] = [];
			let connected = false;
			let settled = false;
			const finish = (error: DeviceDriverFailure | undefined, answer?: TapoAnswer): void => {
				if (settled) return;
				settled = true;
				signal.removeEventListener("abort", ended);
				connectBy?.removeEventListener("abort", neverAccepted);
				for (const timer of held) timers?.clearTimer(timer);
				if (error === undefined && answer !== undefined) {
					reach.reached = true;
					resolve(answer);
					return;
				}
				stop.abort();
				reject(error ?? unreachable("Tapo returned no answer", connected));
			};
			const ended = (): void => finish(timedOut(connected));
			const neverAccepted = (): void => {
				if (!connected) finish(unreachable(NEVER_ACCEPTED));
			};
			signal.addEventListener("abort", ended, { once: true });
			connectBy?.addEventListener("abort", neverAccepted, { once: true });
			if (timers !== undefined) {
				held.push(timers.setTimer(neverAccepted, TAPO_CONNECT_MS));
				held.push(timers.setTimer(ended, TAPO_POST_MS));
			}
			const bounds: TapoPostBounds = {
				signal: stop.signal,
				connected: () => {
					if (settled || connected) return;
					connected = true;
					connectBy?.removeEventListener("abort", neverAccepted);
				},
			};
			let pending: Promise<TapoAnswer>;
			try {
				pending = post(reach.address, path, body, headers, bounds);
			} catch {
				finish(unreachable("Tapo request failed", connected));
				return;
			}
			pending.then(
				(answer) => {
					connected = true;
					finish(undefined, answer);
				},
				(error: unknown) => {
					finish(
						error instanceof DeviceDriverFailure ? error : unreachable("Tapo request failed", connected),
					);
				},
			);
		});
	}

	async function login(reach: Reach, password: string): Promise<Session> {
		const cnonce = options.entropy(8).toString("hex").toUpperCase();
		const phase1 = parseJson(
			(
				await postWithin(
					reach,
					"/",
					JSON.stringify({ method: "login", params: { cnonce, encrypt_type: "3", username: "admin" } }),
					{},
				)
			).text,
		);
		const data = dataOf(phase1);
		const nonce = typeof data?.nonce === "string" ? data.nonce : undefined;
		const deviceConfirm = typeof data?.device_confirm === "string" ? data.device_confirm : undefined;
		if (nonce === undefined || deviceConfirm === undefined) {
			const code = typeof phase1.error_code === "number" ? phase1.error_code : "none";
			throw unreachable(`Tapo camera did not answer the V3 login challenge (error_code ${code})`);
		}
		const plan = tapoLoginPlan(password, cnonce, { nonce, deviceConfirm });
		if (!tapoConfirmMatches(plan, { nonce, deviceConfirm }, cnonce)) {
			throw refused("Tapo camera refused the credential");
		}
		if (reach.signal.aborted) throw timedOut(false);
		const phase2 = parseJson(
			(
				await postWithin(
					reach,
					"/",
					JSON.stringify({
						method: "login",
						params: { cnonce, encrypt_type: "3", digest_passwd: plan.digestPassword, username: "admin" },
					}),
					{},
				)
			).text,
		);
		const result = phase2.result;
		const stok =
			typeof (result as { stok?: unknown } | undefined)?.stok === "string"
				? (result as { stok: string }).stok
				: undefined;
		const startSeq =
			typeof (result as { start_seq?: unknown } | undefined)?.start_seq === "number"
				? (result as { start_seq: number }).start_seq
				: undefined;
		const code = typeof phase2.error_code === "number" ? phase2.error_code : 0;
		if (stok === undefined || startSeq === undefined) {
			throw refused(`Tapo login refused (error_code ${code})`, code);
		}
		return { stok, seq: startSeq, cnonce, plan };
	}

	async function send(
		reach: Reach,
		session: Session,
		method: string,
		params: object,
	): Promise<Record<string, unknown>> {
		const inner = JSON.stringify({ method: "multipleRequest", params: { requests: [{ method, params }] } });
		const payload = tapoEncrypt(session.plan.lsk, session.plan.ivb, inner);
		const body = JSON.stringify({ method: "securePassthrough", params: { request: payload } });
		const seq = session.seq;
		session.seq += 1;
		const headers = {
			tapo_tag: tapoTag(session.plan.hashedPassword, session.cnonce, body, seq),
			seq: String(seq),
		};
		return parseJson((await postWithin(reach, `/stok=${session.stok}/ds`, body, headers)).text);
	}

	return {
		async call(address, password, method, params, signal, connectBy) {
			if (signal.aborted) throw timedOut(false);
			if (connectBy?.aborted) throw unreachable(NEVER_ACCEPTED);
			const reach: Reach = { address, signal, connectBy, reached: false };
			let session = sessions.get(address);
			if (session !== undefined && session.plan.hashedPassword !== tapoSha256Hex(password)) {
				sessions.delete(address);
				session = undefined;
			}
			if (session === undefined) {
				session = await login(reach, password);
				sessions.set(address, session);
			}
			if (signal.aborted) throw timedOut(false);
			let outer: Record<string, unknown>;
			try {
				outer = await send(reach, session, method, params);
			} catch (error) {
				sessions.delete(address);
				throw error;
			}
			const code = typeof outer.error_code === "number" ? outer.error_code : 0;
			if (code !== 0) {
				sessions.delete(address);
				if (SESSION_ERROR_CODES.has(code)) {
					if (signal.aborted) throw timedOut(false);
					const fresh = await login(reach, password);
					sessions.set(address, fresh);
					session = fresh;
					if (signal.aborted) throw timedOut(false);
					try {
						outer = await send(reach, fresh, method, params);
					} catch (error) {
						sessions.delete(address);
						throw error;
					}
				} else {
					throw refused(`Tapo channel refused (error_code ${code})`, code);
				}
			}
			const result = outer.result;
			const response =
				typeof (result as { response?: unknown } | undefined)?.response === "string"
					? (result as { response: string }).response
					: undefined;
			if (response === undefined) throw unreachable("Tapo answer carried no securePassthrough response", true);
			const inner = parseJson(tapoDecrypt(session.plan.lsk, session.plan.ivb, response));
			const innerResult = inner.result;
			const rows =
				innerResult !== null && typeof innerResult === "object" && !Array.isArray(innerResult)
					? (innerResult as { responses?: unknown }).responses
					: undefined;
			if (!Array.isArray(rows) || rows.length === 0) throw unreachable("Tapo answer carried no responses", true);
			const row = rows[0] as Record<string, unknown>;
			return {
				result: row.result,
				errorCode: typeof row.error_code === "number" ? row.error_code : 0,
			};
		},
	};
}
