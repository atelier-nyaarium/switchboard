// Actions outside the outbox.

import { errorName } from "../../shared/error-name.js";
import type { AutomationAction } from "../../shared/schemasAutomation.js";
import type { DeviceVerb } from "../devices/driver.js";
import type { AttemptWord, Nature } from "./automationSteps.js";

/** A word, or a hold when nothing was sent. */
export type Attempt = { word: AttemptWord; value?: unknown; why?: string } | { hold: string };

/** An action with an effect to run. */
export type AutomationEffect = Exclude<AutomationAction, { kind: "tell_assistant" | "run_function" }>;
export type EffectKind = AutomationEffect["kind"];

const VERB_NATURES: Readonly<Record<DeviceVerb, Nature>> = { on: "sets", off: "sets", toggle: "nudges" };

const KIND_NATURES: { [K in AutomationEffect["kind"]]: (action: Extract<AutomationEffect, { kind: K }>) => Nature } = {
	device_set: (action) => VERB_NATURES[action.verb],
	ifttt_trigger: () => "sends",
	// A call that left is never sent again.
	mcp_call: () => "sends",
};

export const natureOf = (action: AutomationEffect): Nature =>
	(KIND_NATURES[action.kind] as (action: AutomationEffect) => Nature)(action);

export type IftttParams = Omit<Extract<AutomationAction, { kind: "ifttt_trigger" }>, "kind">;

export interface AutomationActionPorts {
	/** False: not attempted yet. */
	ready: (action: AutomationEffect) => boolean;
	/** Null: no settable device held. */
	deviceName: (device: string) => string | null;
	deviceSet: (device: string, verb: DeviceVerb) => Promise<Attempt>;
	iftttTrigger: (params: IftttParams) => Promise<Attempt>;
	/** Null: no such connection held. Absent where no connection is served. */
	connectionName?: (connection: string) => string | null;
	mcpCall?: (connection: string, tool: string, args: Record<string, unknown>) => Promise<Attempt>;
}

export const ARGS_UNREAD = "its arguments were not read";
export const NO_CONNECTIONS = "this Gateway holds no connections";

export const isEffect = (action: AutomationAction): action is AutomationEffect =>
	action.kind !== "tell_assistant" && action.kind !== "run_function";

type Runners = {
	[K in AutomationEffect["kind"]]: (
		action: Extract<AutomationEffect, { kind: K }>,
		ports: AutomationActionPorts,
	) => Promise<Attempt>;
};

const RUNNERS: Runners = {
	device_set: (action, ports) => ports.deviceSet(action.device, action.verb),
	ifttt_trigger: ({ kind: _kind, ...params }, ports) => ports.iftttTrigger(params),
	mcp_call: async ({ connection, tool, args }, ports) => {
		if (typeof args === "string") return { word: "refused", why: ARGS_UNREAD };
		return (await ports.mcpCall?.(connection, tool, args ?? {})) ?? { word: "refused", why: NO_CONNECTIONS };
	},
};

/** A throw is no answer; its message is dropped. */
export async function runEffect(action: AutomationEffect, ports: AutomationActionPorts): Promise<Attempt> {
	try {
		const run = RUNNERS[action.kind] as (
			action: AutomationEffect,
			ports: AutomationActionPorts,
		) => Promise<Attempt>;
		return await run(action, ports);
	} catch (error) {
		console.warn(`[automations] an action threw: ${errorName(error)}`);
		return { word: "no_answer" };
	}
}
