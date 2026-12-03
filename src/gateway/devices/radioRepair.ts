// The owner's setting for a frozen Bluetooth radio, and the restart it allows.

import { z } from "zod";
import { commitChecked, type DurableStore } from "../../shared/durable-store.js";
import type { HostOp, HostOpResult } from "../../shared/host-op.js";
import {
	type ConsoleRadioSettingsResult,
	HostRestartBluetoothResultSchema,
	RADIO_PASSWORD_MAX,
	RADIO_SERVICE_ID,
	type RadioConsoleOp,
	type RadioConsoleOpKind,
	type RadioConsoleResult,
	type RadioLastRepair,
	RadioLastRepairSchema,
	type RadioOutcome,
	type RadioRepairFrame,
} from "../../shared/schemasRadio.js";
import type { VaultRelease } from "../vault/vaultUse.js";

/** Asked again only after the setting is saved again. */
const STANDING = ["wrong_password", "not_allowed", "unsupported"] as const;
const stands = (outcome: RadioOutcome): outcome is (typeof STANDING)[number] =>
	(STANDING as readonly string[]).includes(outcome);

const SnapshotSchema = z.strictObject({
	v: z.literal(1),
	restart: z.boolean(),
	entryId: z.string().optional(),
	revision: z.number().int().nonnegative(),
	last: RadioLastRepairSchema.optional(),
	/** A refusal no retry would change, under the revision it met. */
	refused: z.strictObject({ revision: z.number().int().nonnegative(), reason: z.enum(STANDING) }).optional(),
});
type Snapshot = z.infer<typeof SnapshotSchema>;

const EMPTY: Snapshot = { v: 1, restart: false, revision: 0 };

export interface RadioRepairDeps {
	store: Pick<DurableStore, "load" | "saveChecked">;
	vault: {
		/** False when the grant did not land. */
		grant: (serviceId: string, entryIds: string[]) => boolean;
		read: (serviceId: string, entryId: string) => Promise<VaultRelease>;
	};
	relayToHost: (op: Extract<HostOp, { kind: "restartBluetooth" }>) => Promise<HostOpResult>;
}

export type RadioConsole = (op: RadioConsoleOp) => Promise<RadioConsoleResult<RadioConsoleOpKind>>;

export interface RadioRepair {
	console: RadioConsole;
	/** A daemon event. A repeat of its `at` is dropped. */
	onFrame(frame: RadioRepairFrame): Promise<void>;
	last(): RadioLastRepair | undefined;
}

/** A sudo password is its first line. */
const passwordOf = (value: string): string | null => {
	const [line = ""] = value.split(/\r?\n/);
	return line === "" || line.length > RADIO_PASSWORD_MAX ? null : line;
};

export function createRadioRepair(deps: RadioRepairDeps): RadioRepair {
	const loaded = deps.store.load();
	const parsed = loaded === null ? null : SnapshotSchema.safeParse(loaded);
	let held: Snapshot = parsed?.success ? parsed.data : EMPTY;
	const write = (next: Snapshot): boolean =>
		commitChecked(
			deps.store,
			next,
			() => {
				held = next;
			},
			{ label: "radio repair" },
		).landed;
	const settings = (): ConsoleRadioSettingsResult => ({
		restart: held.restart,
		...(held.entryId === undefined ? {} : { entryId: held.entryId }),
		revision: held.revision,
		...(held.last ? { last: held.last } : {}),
	});
	/** Asks the daemon; the password is read as it leaves. */
	async function restarted(): Promise<RadioOutcome> {
		if (!held.restart) return "off";
		const { entryId } = held;
		if (entryId === undefined) return "no_key";
		if (held.refused?.revision === held.revision) return held.refused.reason;
		const released = await deps.vault.read(RADIO_SERVICE_ID, entryId).catch(() => null);
		const password = released?.kind === "released" ? passwordOf(released.value) : null;
		if (password === null) return "no_key";
		const answer = await deps.relayToHost({ kind: "restartBluetooth", password }).catch(() => null);
		if (!answer?.ok) return "unreachable";
		const result = HostRestartBluetoothResultSchema.safeParse(answer.result);
		if (!result.success) return "failed";
		return "restarted" in result.data ? "restarted" : result.data.reason;
	}

	let working: Promise<void> = Promise.resolve();
	const handle = async (frame: RadioRepairFrame): Promise<void> => {
		// A daemon resends only its latest. A clock set back names a new one.
		if (held.last?.at === frame.at) return;
		const { at, event, by, silentMs } = frame;
		const fact = { at, event, ...(by ? { by } : {}), silentMs };
		if (event === "repaired") {
			write({ ...held, last: { ...fact, outcome: "repaired" } });
			return;
		}
		// Held first: a repeat of this event asks nothing again.
		if (!write({ ...held, last: { ...fact, outcome: "unreachable" } })) return;
		const { revision } = held;
		const outcome = await restarted();
		if (held.last?.at !== at) return;
		// A refusal belongs to the setting it met.
		const refused = stands(outcome) ? { refused: { revision, reason: outcome } } : {};
		const next = { ...held, ...refused, last: { ...fact, outcome } };
		// Unwritten, it is still what happened.
		if (!write(next)) held = next;
	};

	return {
		console: async (op) => {
			if (op.kind === "radio_settings") return settings();
			if (op.baseRevision !== held.revision) return { stored: false, refusal: "changed", settings: settings() };
			const { last } = held;
			const next: Snapshot = {
				v: 1,
				restart: op.restart,
				...(op.entryId === undefined ? {} : { entryId: op.entryId }),
				revision: held.revision + 1,
				...(last ? { last } : {}),
			};
			const granted = (from: Snapshot) => (from.restart && from.entryId !== undefined ? [from.entryId] : []);
			// The grant first: a setting never stands without it.
			if (!deps.vault.grant(RADIO_SERVICE_ID, granted(next))) {
				return { stored: false, refusal: "unsaved", settings: settings() };
			}
			if (!write(next)) {
				deps.vault.grant(RADIO_SERVICE_ID, granted(held));
				return { stored: false, refusal: "unsaved", settings: settings() };
			}
			return { stored: true, settings: settings() };
		},
		onFrame: (frame) => {
			working = working.then(() => handle(frame)).catch(() => {});
			return working;
		},
		last: () => held.last,
	};
}
