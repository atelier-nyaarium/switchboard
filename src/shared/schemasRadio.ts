// A Gateway's Bluetooth radio: its repair when frozen, and the owner's setting for it.

import { z } from "zod";

export const RADIO_REPAIR_STEPS = ["scan", "adapter", "service"] as const;
export type RadioRepairStep = (typeof RADIO_REPAIR_STEPS)[number];

/** Daemon to Gateway. `at`: the daemon's clock, which names the event. */
export const RadioRepairFrameSchema = z.strictObject({
	type: z.literal("radio_repair"),
	event: z.enum(["repaired", "frozen"]),
	by: z.enum(RADIO_REPAIR_STEPS).optional(),
	silentMs: z.number().int().nonnegative(),
	at: z.number().int().nonnegative(),
});
export type RadioRepairFrame = z.infer<typeof RadioRepairFrameSchema>;

export const RADIO_RESTART_REASONS = ["wrong_password", "not_allowed", "unsupported", "failed"] as const;
export type RadioRestartReason = (typeof RADIO_RESTART_REASONS)[number];

export const HostRestartBluetoothResultSchema = z.union([
	z.strictObject({ restarted: z.literal(true) }),
	z.strictObject({ reason: z.enum(RADIO_RESTART_REASONS) }),
]);
export type HostRestartBluetoothResult = z.infer<typeof HostRestartBluetoothResultSchema>;

/** A sudo password's bound on the wire. */
export const RADIO_PASSWORD_MAX = 1_024;

/** `off` and `no_key`: no restart was asked. `unreachable`: the daemon did not answer. */
export const RADIO_OUTCOMES = [
	"repaired",
	"restarted",
	"off",
	"no_key",
	"unreachable",
	...RADIO_RESTART_REASONS,
] as const;
export type RadioOutcome = (typeof RADIO_OUTCOMES)[number];

export const RadioLastRepairSchema = z
	.object({
		at: z.number().int().nonnegative(),
		event: z.enum(["repaired", "frozen"]),
		by: z.enum(RADIO_REPAIR_STEPS).optional(),
		silentMs: z.number().int().nonnegative(),
		outcome: z.enum(RADIO_OUTCOMES),
	})
	.meta({ id: "RadioLastRepair" });
export type RadioLastRepair = z.infer<typeof RadioLastRepairSchema>;

const entryId = z.string().min(1).max(64);

export const RADIO_REFUSALS = ["changed", "unsaved"] as const;

export const RADIO_CONSOLE_REQUESTS = [
	z.object({ kind: z.literal("radio_settings") }),
	z.object({
		kind: z.literal("radio_settings_put"),
		restart: z.boolean(),
		/** The sudo password's vault entry. */
		entryId: entryId.optional(),
		baseRevision: z.number().int().nonnegative(),
	}),
] as const;

export type RadioConsoleOp = z.infer<(typeof RADIO_CONSOLE_REQUESTS)[number]>;
export type RadioConsoleOpKind = RadioConsoleOp["kind"];

export const ConsoleRadioSettingsResultSchema = z
	.object({
		restart: z.boolean(),
		entryId: entryId.optional(),
		/** Zero until first saved. */
		revision: z.number().int().nonnegative(),
		last: RadioLastRepairSchema.optional(),
	})
	.meta({ id: "ConsoleRadioSettingsResult" });
export type ConsoleRadioSettingsResult = z.infer<typeof ConsoleRadioSettingsResultSchema>;

export const ConsoleRadioSettingsPutResultSchema = z
	.object({
		stored: z.boolean(),
		refusal: z.enum(RADIO_REFUSALS).optional(),
		settings: ConsoleRadioSettingsResultSchema,
	})
	.meta({ id: "ConsoleRadioSettingsPutResult" });

export const RADIO_CONSOLE_RESULTS = {
	radio_settings: ConsoleRadioSettingsResultSchema,
	radio_settings_put: ConsoleRadioSettingsPutResultSchema,
} as const satisfies Record<RadioConsoleOpKind, z.ZodType>;

export type RadioConsoleResult<K extends RadioConsoleOpKind> = z.infer<(typeof RADIO_CONSOLE_RESULTS)[K]>;

export const RADIO_CONSOLE_OP_KINDS: readonly RadioConsoleOpKind[] = RADIO_CONSOLE_REQUESTS.map(
	(request) => request.shape.kind.value,
);

export function isRadioConsoleOp(op: { kind: string }): op is RadioConsoleOp {
	return (RADIO_CONSOLE_OP_KINDS as readonly string[]).includes(op.kind);
}

/** The vault service the sudo password is granted to. */
export const RADIO_SERVICE_ID = "bluetooth";
