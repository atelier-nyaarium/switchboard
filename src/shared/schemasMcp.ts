// MCP connections and their watches.

import { z } from "zod";

export const MCP_CONNECTIONS_MAX = 16;
export const MCP_WATCHES_MAX = 64;
export const MCP_TOOLS_MAX = 256;
/** One tool's input schema. */
export const MCP_SCHEMA_MAX_BYTES = 16 * 1024;
export const MCP_RESULT_MAX_BYTES = 256 * 1024;
export const MCP_ARGS_MAX_BYTES = 8 * 1024;
export const MCP_INTERVAL_MAX_MIN = 1_440;
export const MCP_NAME_MAX = 64;
export const MCP_URL_MAX = 500;
export const MCP_TOOL_NAME_MAX = 128;
export const MCP_HEADER_RE = /^[A-Za-z0-9-]{1,64}$/;
export const MCP_SCHEME_RE = /^[A-Za-z0-9-]{0,32}$/;

/** Fits a vault service id, prefixed. */
export const McpIdSchema = z.string().regex(/^[A-Za-z0-9_-]{1,40}$/);

export const McpArgsSchema = z
	.record(z.string().max(128), z.json())
	.refine((args) => Buffer.byteLength(JSON.stringify(args)) <= MCP_ARGS_MAX_BYTES, "its arguments are too long");

const nameOf = z
	.string()
	.min(1)
	.max(MCP_NAME_MAX)
	.refine((name) => name.trim() === name, "a name has no outer spaces");

export const McpConnectionSchema = z
	.strictObject({
		name: nameOf,
		url: z.string().min(1).max(MCP_URL_MAX),
		/** Carries the key. */
		header: z.string().regex(MCP_HEADER_RE),
		/** Before the key; blank for the key alone. */
		scheme: z.string().regex(MCP_SCHEME_RE),
	})
	.meta({ id: "McpConnection" });
export type McpConnection = z.infer<typeof McpConnectionSchema>;

export const McpWatchSchema = z
	.strictObject({
		/** What an expression reads it by. */
		name: nameOf,
		connection: McpIdSchema,
		tool: z.string().min(1).max(MCP_TOOL_NAME_MAX),
		args: McpArgsSchema,
		everyMin: z.number().int().min(1).max(MCP_INTERVAL_MAX_MIN),
	})
	.meta({ id: "McpWatch" });
export type McpWatch = z.infer<typeof McpWatchSchema>;

export const MCP_FAILURE_CODES = [
	"no_key",
	"not_ready",
	"unauthorized",
	"not_found",
	"status",
	"unreachable",
	"timeout",
	"too_large",
	"bad_answer",
	"tool_error",
	"not_read_only",
] as const;
export type McpFailureCode = (typeof MCP_FAILURE_CODES)[number];

export const McpFailureSchema = z
	.object({ code: z.enum(MCP_FAILURE_CODES), status: z.number().int().optional() })
	.meta({ id: "McpFailure" });
export type McpFailure = z.infer<typeof McpFailureSchema>;

export const McpToolSchema = z
	.object({
		name: z.string(),
		title: z.string().optional(),
		description: z.string().optional(),
		/** Absent past its bound. */
		inputSchema: z.unknown().optional(),
		readOnly: z.boolean(),
		destructive: z.boolean(),
	})
	.meta({ id: "McpTool" });
export type McpTool = z.infer<typeof McpToolSchema>;

export const McpConnectionRowSchema = z
	.object({
		id: z.string(),
		revision: z.number().int().positive(),
		connection: McpConnectionSchema,
		/** Its key's vault entry. */
		entryId: z.string().optional(),
		/** Absent until its tools were read. */
		toolCount: z.number().int().nonnegative().optional(),
		failure: McpFailureSchema.optional(),
	})
	.meta({ id: "McpConnectionRow" });
export type McpConnectionRow = z.infer<typeof McpConnectionRowSchema>;

export const McpWatchRowSchema = z
	.object({
		id: z.string(),
		revision: z.number().int().positive(),
		watch: McpWatchSchema,
		/** When its result landed. */
		at: z.number().int().optional(),
		/** Too old to read. */
		stale: z.boolean(),
		failure: McpFailureSchema.optional(),
		failingSince: z.number().int().optional(),
		/** Automations that read it. */
		users: z.array(z.string()),
	})
	.meta({ id: "McpWatchRow" });
export type McpWatchRow = z.infer<typeof McpWatchRowSchema>;

export const MCP_REFUSALS = [
	"bad_url",
	"name_taken",
	"full",
	"changed",
	"gone",
	"invalid",
	"newer_build",
	"unsaved",
] as const;
export type McpRefusal = (typeof MCP_REFUSALS)[number];
const refusal = z.enum(MCP_REFUSALS).optional();

const base = z.number().int().nonnegative();

export const MCP_CONSOLE_REQUESTS = [
	z.object({ kind: z.literal("mcp_list") }),
	z.object({
		kind: z.literal("mcp_connection_put"),
		id: McpIdSchema,
		connection: McpConnectionSchema,
		baseRevision: base,
		/** Absent: no key. */
		entryId: z.string().min(1).max(64).optional(),
	}),
	z.object({ kind: z.literal("mcp_connection_remove"), id: McpIdSchema, baseRevision: base }),
	/** Reads the server's tools again. */
	z.object({ kind: z.literal("mcp_tools"), id: McpIdSchema }),
	z.object({ kind: z.literal("mcp_watch_put"), id: McpIdSchema, watch: McpWatchSchema, baseRevision: base }),
	z.object({ kind: z.literal("mcp_watch_remove"), id: McpIdSchema, baseRevision: base }),
	z.object({
		kind: z.literal("mcp_watch_read"),
		id: McpIdSchema,
		/** Polls first. */
		poll: z.boolean(),
	}),
] as const;

export type McpConsoleOp = z.infer<(typeof MCP_CONSOLE_REQUESTS)[number]>;
export type McpConsoleOpKind = McpConsoleOp["kind"];

export const ConsoleMcpListResultSchema = z
	.object({ connections: z.array(McpConnectionRowSchema), watches: z.array(McpWatchRowSchema) })
	.meta({ id: "ConsoleMcpListResult" });

export const ConsoleMcpConnectionResultSchema = z
	.object({ stored: z.boolean(), refusal, row: McpConnectionRowSchema.optional() })
	.meta({ id: "ConsoleMcpConnectionResult" });

export const ConsoleMcpConnectionRemoveResultSchema = z
	.object({ removed: z.boolean(), refusal })
	.meta({ id: "ConsoleMcpConnectionRemoveResult" });

export const ConsoleMcpToolsResultSchema = z
	.object({ tools: z.array(McpToolSchema), failure: McpFailureSchema.optional() })
	.meta({ id: "ConsoleMcpToolsResult" });

export const ConsoleMcpWatchResultSchema = z
	.object({ stored: z.boolean(), refusal, row: McpWatchRowSchema.optional() })
	.meta({ id: "ConsoleMcpWatchResult" });

export const ConsoleMcpWatchRemoveResultSchema = z
	.object({ removed: z.boolean(), refusal })
	.meta({ id: "ConsoleMcpWatchRemoveResult" });

export const ConsoleMcpWatchReadResultSchema = z
	.object({
		/** Null once removed. */
		row: McpWatchRowSchema.nullable(),
		/** Absent until one landed. */
		result: z.unknown().optional(),
	})
	.meta({ id: "ConsoleMcpWatchReadResult" });

export const MCP_CONSOLE_RESULTS = {
	mcp_list: ConsoleMcpListResultSchema,
	mcp_connection_put: ConsoleMcpConnectionResultSchema,
	mcp_connection_remove: ConsoleMcpConnectionRemoveResultSchema,
	mcp_tools: ConsoleMcpToolsResultSchema,
	mcp_watch_put: ConsoleMcpWatchResultSchema,
	mcp_watch_remove: ConsoleMcpWatchRemoveResultSchema,
	mcp_watch_read: ConsoleMcpWatchReadResultSchema,
} as const satisfies Record<McpConsoleOpKind, z.ZodType>;

export type McpConsoleResult<K extends McpConsoleOpKind> = z.infer<(typeof MCP_CONSOLE_RESULTS)[K]>;

export const MCP_CONSOLE_OP_KINDS: readonly McpConsoleOpKind[] = MCP_CONSOLE_REQUESTS.map(
	(request) => request.shape.kind.value,
);

export function isMcpConsoleOp(op: { kind: string }): op is McpConsoleOp {
	return (MCP_CONSOLE_OP_KINDS as readonly string[]).includes(op.kind);
}
