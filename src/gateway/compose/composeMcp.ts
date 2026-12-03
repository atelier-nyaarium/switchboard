import { openDurable } from "../../shared/durable-store.js";
import { createMcpClient, type McpClientDeps } from "../mcp/mcpClient.js";
import { createMcpService, type McpService, type McpServiceDeps } from "../mcp/mcpService.js";

export interface McpStageDeps extends Omit<McpServiceDeps, "store" | "client" | "ambient"> {
	dataDir: string;
	ambient: McpServiceDeps["ambient"] & McpClientDeps["ambient"];
	fetch: McpClientDeps["fetch"];
}

export function composeMcp({ dataDir, fetch, ...deps }: McpStageDeps): McpService {
	const client = createMcpClient({ fetch, ambient: deps.ambient });
	return openDurable(dataDir, "mcp", (store) => createMcpService({ ...deps, client, store }));
}
