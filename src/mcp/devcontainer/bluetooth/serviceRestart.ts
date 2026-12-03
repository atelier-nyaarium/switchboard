// Restarts bluetoothd with a sudo password read from stdin.

import { spawn } from "node:child_process";
import type { HostRestartBluetoothResult } from "../../../shared/schemasRadio.js";

/** The one command; nothing of it comes from a caller. */
export const RESTART_COMMAND = [
	"/usr/bin/sudo",
	"-S",
	"-k",
	"-p",
	"",
	"--",
	"systemctl",
	"restart",
	"bluetooth",
] as const;
/** Never the daemon's own: a directory a user can write may come first there. */
export const RESTART_PATH = "/usr/sbin:/usr/bin:/sbin:/bin";
const RESTART_TIMEOUT_MS = 30_000;
const STDERR_MAX = 4_096;

export type RestartRun = (
	command: readonly string[],
	stdin: string,
) => Promise<{ code: number | null; stderr: string } | { missing: true }>;

const run: RestartRun = ([program, ...args], stdin) =>
	new Promise((resolve) => {
		const child = spawn(program as string, args, {
			env: { PATH: RESTART_PATH, LC_ALL: "C" },
			stdio: ["pipe", "ignore", "pipe"],
		});
		let stderr = "";
		// Settles though a child holds the pipe.
		const timer = setTimeout(() => {
			child.kill("SIGKILL");
			resolve({ code: null, stderr });
		}, RESTART_TIMEOUT_MS);
		child.stderr.on("data", (chunk: Buffer) => {
			if (stderr.length < STDERR_MAX) stderr += chunk.toString("utf8").slice(0, STDERR_MAX - stderr.length);
		});
		child.on("error", (error: NodeJS.ErrnoException) => {
			clearTimeout(timer);
			resolve(error.code === "ENOENT" ? { missing: true } : { code: null, stderr });
		});
		child.on("close", (code) => {
			clearTimeout(timer);
			resolve({ code, stderr });
		});
		child.stdin.on("error", () => {});
		child.stdin.end(`${stdin}\n`);
	});

const WRONG = /incorrect password|sorry, try again|no password was provided|a password is required/i;
const NOT_ALLOWED = /not in the sudoers file|is not allowed to|may not run sudo/i;

/** A second call joins the running restart. */
export function createServiceRestarter(
	deps: { platform?: NodeJS.Platform; run?: RestartRun } = {},
): (password: string) => Promise<HostRestartBluetoothResult> {
	const platform = deps.platform ?? process.platform;
	const start = deps.run ?? run;
	let flight: Promise<HostRestartBluetoothResult> | null = null;
	const restart = async (password: string): Promise<HostRestartBluetoothResult> => {
		// sudo reads one line.
		if (platform !== "linux" || /[\r\n]/.test(password)) {
			return { reason: platform === "linux" ? "wrong_password" : "unsupported" };
		}
		const ran = await start(RESTART_COMMAND, password).catch(() => ({ code: null, stderr: "" }));
		if ("missing" in ran) return { reason: "unsupported" };
		if (ran.code === 0) return { restarted: true };
		if (NOT_ALLOWED.test(ran.stderr)) return { reason: "not_allowed" };
		if (WRONG.test(ran.stderr)) return { reason: "wrong_password" };
		return { reason: "failed" };
	};
	return (password) => {
		flight ??= restart(password).finally(() => {
			flight = null;
		});
		return flight;
	};
}
