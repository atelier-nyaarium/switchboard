# MCP connections and watches

A Gateway can read an MCP server's tools on an interval, so an automation can trigger on what they answer. The assistant calls none of them.

## Records

One store, `mcp.json`, holds two kinds of owner record (`createMcpService`). Limits are in `schemasMcp.ts`.

- **A connection:** a name, an https address, and the header and scheme its key is sent with. An address on this machine, or one with credentials in it, is refused (`mcpUrlFits`).
- **A watch:** a name, a connection, a tool, its arguments and an interval. The name is what an expression reads it by: `watches.result("Health").backlog`.

Names are unique within their kind. Removing a connection removes its watches. A connection stays on its Gateway when the assistant moves.

## The key

A connection's key is a vault entry named in its record, and held by a standing grant to the service `mcp:<id>`. Changing the key is an edit like any other, so a key only ever goes to the URL it was saved with. It is read at each request and is never kept, logged or answered. A save sets the grant, and removing the connection takes it back.

## Speaking to a server

The client (`mcpClient.ts`) sends `tools/list` and `tools/call` over HTTP POST and reads a JSON or an event-stream answer.

- **Two protocols:** a server is asked the stateless way first. One that does not answer is asked again with an `initialize` handshake and its session. Which one worked is remembered for each connection, until a call gets no result.
- **A call is sent once.** A server is always listed before it is called, so finding the protocol never repeats a call. Only a 404 for an ended session is sent again, since nothing ran.
- **A failure is a code** (`MCP_FAILURE_CODES`), never a thrown message. No redirect is followed. A request ends at 15 seconds.

## Polling

The persist tick starts what is due, one watch at a time for each connection.

- **Only a tool marked `readOnlyHint`** is called, checked at every poll.
- **A failure is tried again** after one minute, then two, four and so on up to 15 minutes, and never later than the interval.
- **Results are held in memory.** After a restart, and once a result is three intervals old, an expression reads it as unknown, which fires nothing and completes no hold.
- **A landed result** refreshes the trigger expressions at once.

A watch that has failed for more than 10 minutes is told to the assistant once, and once more when it answers again (`watchNotices`), in the same pass as a silent sensor, and only on the Gateway the assistant lives on.
