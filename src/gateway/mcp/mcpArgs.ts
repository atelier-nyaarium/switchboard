// A tool's arguments against its input schema.

const record = (value: unknown): Record<string, unknown> | null =>
	value !== null && typeof value === "object" && !Array.isArray(value) ? (value as Record<string, unknown>) : null;

const TYPES: Readonly<Record<string, (value: unknown) => boolean>> = {
	string: (value) => typeof value === "string",
	number: (value) => typeof value === "number",
	integer: (value) => Number.isInteger(value),
	boolean: (value) => typeof value === "boolean",
	null: (value) => value === null,
	array: Array.isArray,
	object: (value) => record(value) !== null,
};

export interface McpArgIssue {
	arg: string;
	message: string;
}

/** The first argument that cannot fit; null also where the schema says nothing checkable. */
export function mcpArgsIssue(inputSchema: unknown, args: Readonly<Record<string, unknown>>): McpArgIssue | null {
	const schema = record(inputSchema);
	if (!schema) return null;
	const properties = record(schema.properties) ?? {};
	for (const name of Array.isArray(schema.required) ? schema.required : []) {
		if (typeof name === "string" && !Object.hasOwn(args, name)) return { arg: name, message: `${name} is missing` };
	}
	for (const [name, value] of Object.entries(args)) {
		const property = Object.hasOwn(properties, name) ? record(properties[name]) : null;
		if (!property) {
			if (schema.additionalProperties === false) return { arg: name, message: `it takes no ${name}` };
			continue;
		}
		const types = [property.type].flat().filter((type): type is string => typeof type === "string");
		if (types.length > 0 && !types.some((type) => TYPES[type]?.(value) ?? true))
			return { arg: name, message: `expected ${types.join(" or ")}` };
		if (Array.isArray(property.enum) && !property.enum.includes(value))
			return {
				arg: name,
				message: `expected ${property.enum.map((option) => JSON.stringify(option)).join(" or ")}`,
			};
	}
	return null;
}

/** A tool's argument names, required ones first. */
export function mcpArgNames(inputSchema: unknown): string[] {
	const schema = record(inputSchema);
	const names = Object.keys(record(schema?.properties) ?? {});
	const required = new Set(Array.isArray(schema?.required) ? schema.required : []);
	return [...names.filter((name) => required.has(name)), ...names.filter((name) => !required.has(name))].slice(0, 64);
}
