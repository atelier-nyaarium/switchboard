// Automation effects to devices and IFTTT.

import type { McpFailureCode } from "../../shared/schemasMcp.js";
import type {
	IftttTriggerAnswer,
	IftttTriggerRequest,
	UnavailableReason,
} from "../../shared/schemasPhoneCapabilities.js";
import { GatewayCapabilityRefusal } from "../assistant/gatewayCapabilityRefusal.js";
import type { Attempt, AutomationActionPorts, AutomationEffect } from "../computed/automationRunner.js";
import type { AttemptWord } from "../computed/automationSteps.js";
import type { DeviceDriverError } from "../devices/driver.js";
import type { Outcome } from "../devices/road.js";
import type { McpCalled, McpService } from "../mcp/mcpService.js";
import { AUTOMATION_ATTEMPT_MS, type DeviceStage } from "./composeDevices.js";

export interface AutomationActionsDeps {
	/** Undefined until composed. */
	devices: () => Pick<DeviceStage, "record" | "automationSet"> | undefined;
	ifttt: (params: IftttTriggerRequest, bound?: number) => Promise<IftttTriggerAnswer>;
	/** Vault can answer reads. */
	vaultReady: () => boolean;
	mcp?: () => Pick<McpService, "call" | "connectionName"> | undefined;
}

/** Why a call failed, for its row. */
const MCP_WHY: Readonly<Record<McpFailureCode, string>> = {
	no_key: "its key cannot be used",
	not_ready: "its key could not be read yet",
	unauthorized: "its key was refused",
	not_found: "no such connection or tool",
	status: "its server answered an error",
	unreachable: "its server could not be reached",
	timeout: "its server ran out of time",
	too_large: "its answer was too large",
	bad_answer: "its answer could not be read",
	tool_error: "the tool answered an error",
	not_read_only: "the tool is not read-only",
};

/** Before it left, a failure of reach is tried again. */
const UNSENT_RETRIED: ReadonlySet<McpFailureCode> = new Set(["unreachable", "timeout", "status"]);
/** Once it left, these still say it never ran. */
const SENT_REFUSED: ReadonlySet<McpFailureCode> = new Set(["unauthorized", "not_found", "tool_error"]);

export function mcpAttempt(called: McpCalled): Attempt {
	if (called.ok) return { word: "done", value: called.value };
	if ("refused" in called) return { word: "refused", why: called.refused };
	const { code } = called.failure;
	const why = MCP_WHY[code];
	if (!called.sent && code === "not_ready") return { hold: why };
	if (called.sent) return { word: SENT_REFUSED.has(code) ? "refused" : "no_answer", why };
	return { word: UNSENT_RETRIED.has(code) ? "unreachable" : "refused", why };
}

/** A driver failure whose effect did not land. */
const FAILURE_WORDS: Readonly<Record<DeviceDriverError["kind"], AttemptWord>> = {
	unreachable: "unreachable",
	timeout: "unreachable",
	refused: "refused",
	invalid: "refused",
	wrong_device: "refused",
};

export function attemptOf(outcome: Outcome<void>): Attempt {
	if (outcome.ok) return { word: "done" };
	const why = outcome.why;
	if (why.kind === "notStarted") return { hold: "nothing was sent in time" };
	if (why.effect === "unknown") return { word: "no_answer" };
	return { word: why.kind === "refused" ? "refused" : FAILURE_WORDS[why.failure.kind] };
}

/** Otherwise refused. */
const IFTTT_REFUSALS: Partial<Record<UnavailableReason, Attempt>> = {
	timeout: { word: "no_answer" },
	unreachable: { word: "unreachable" },
	not_ready: { hold: "its service was not ready" },
};

export function automationActions(deps: AutomationActionsDeps): AutomationActionPorts {
	const ready: Record<AutomationEffect["kind"], () => boolean> = {
		device_set: () => true,
		// A missing grant is a refusal, not unreadiness.
		ifttt_trigger: () => deps.vaultReady(),
		// A key not ready is a hold.
		mcp_call: () => true,
	};
	return {
		ready: (action) => ready[action.kind](),
		deviceName: (device) => {
			const record = deps.devices()?.record(device);
			return record?.kind === "switch" ? record.name : null;
		},
		deviceSet: async (device, verb) => {
			const devices = deps.devices();
			if (!devices) return { hold: "devices are not loaded" };
			return attemptOf(await devices.automationSet(device, verb));
		},
		connectionName: (connection) => deps.mcp?.()?.connectionName(connection) ?? null,
		mcpCall: async (connection, tool, args) => {
			const mcp = deps.mcp?.();
			if (!mcp) return { hold: "connections are not loaded" };
			return mcpAttempt(await mcp.call(connection, tool, args));
		},
		iftttTrigger: async (params) => {
			try {
				const { ok, status } = await deps.ifttt(params, AUTOMATION_ATTEMPT_MS);
				if (ok) return { word: "done" };
				// No response may still have fired.
				return { word: status === 0 ? "no_answer" : "refused" };
			} catch (error) {
				if (!(error instanceof GatewayCapabilityRefusal)) throw error;
				return IFTTT_REFUSALS[error.reason] ?? { word: "refused" };
			}
		},
	};
}
