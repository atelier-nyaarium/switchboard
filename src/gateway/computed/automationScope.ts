import type { FunctionArgs } from "../../shared/schemasAutomation.js";
import type { FunctionParam } from "../../shared/schemasFunction.js";
import type { FireVariables } from "./automationFires.js";

/** Trigger variables override parameters. */
export function placeholderScope(
	trigger: Readonly<FireVariables> | null | undefined,
	params: readonly FunctionParam[],
	args: FunctionArgs | undefined,
	deviceName?: (device: string) => string | null,
): FireVariables {
	return { ...functionScopeOf(params, args, deviceName), ...(trigger ?? {}) };
}

/** The variables that scope holds. */
export function placeholderVariables(trigger: readonly string[], params: readonly FunctionParam[]): string[] {
	return [...trigger, ...params.map((param) => param.name)];
}

export function functionScopeOf(
	params: readonly FunctionParam[],
	args: FunctionArgs | undefined,
	deviceName?: (device: string) => string | null,
): FireVariables {
	const scope: FireVariables = {};
	for (const param of params) {
		if (!args || !Object.hasOwn(args, param.name)) continue;
		const value = args[param.name];
		const shown = param.type === "device" ? deviceName?.(String(value)) : null;
		scope[param.name] = shown ? { value, shown } : { value };
	}
	return scope;
}
