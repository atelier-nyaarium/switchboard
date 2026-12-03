# Questionaire

Owner's ask: support MCP connections so automations can read a tool's values (a backlog that keeps growing: tell the assistant) and call a tool with a value. RSS waits.

## Read for this

- **A real server was read as the example:** one HTTPS endpoint, JSON-RPC over POST, a bearer key, no `initialize` needed for `tools/list` or `tools/call`. Every tool carried `readOnlyHint: true`. Its name and its tools stay out of this plan and the docs; the owner enters it on the phone.
- **A tool's answer** holds `content` (text) and `structuredContent` (the same JSON). A health tool answered lists of rows, each row holding numbers (a backlog count, a growth rate, a free percentage), words (a severity, a reason) and times.
- **Two shapes in one server:** a health tool is values that change in place; a failures tool is a list of items, newest first.
- **What Switchboard has:** a `crossing` trigger reads a device's number through `FieldRef` (`source: "device"`); a `value` trigger reads a Choice computed field; a device definition already turns one raw input into readings by a field spec and a node table; `AutomationActionRow.gives` is declared and no row uses it; the integrations catalogue has `yields` of devices or actions.

- **The console language** already drills: paths, indexes, `where(field, value)` (equality only), `first`, `count`, comparisons, `and`, `or`, `if`. It has no `max`, `min`, `sum` or `any`. An automation's `if` condition and a text's placeholder already evaluate it at a fire. No trigger evaluates it: `value` and `crossing` run on the node table.

## Question 1 - What does a watched tool's answer become?

Q: Readings first with feeds shaped in (A), readings only (B), both in the first build (C), or script only (D)?
A: A, with a new Expression trigger rather than stretching Event, Crossing and Value: the owner types an expression that filters and drills into the JSON.

Recommended because the example is a number that grows, which the existing trigger road already handles, and a one-off check comes free once the call action exists.

> A. And perhaps instead of the basic baked in Event, Crossing, Threshold, we have a new one for Expression. Type an expression. Can manually filter or drill down on the json however needed.

## Question 2 - What does a watch hold?

Q: Just the answer (A), the answer plus named readings (B), or named readings only (C)?
A: A. A watch is a connection, a tool, its arguments and an interval. Its latest answer is readable by the watch's name in every expression: an Expression trigger, an `if` condition, a placeholder, the Console page. The Expression trigger fires when its expression becomes true. Event, Crossing, Value and Schedule stay as they are. The language gains `max`, `min`, `sum` and `any` over a list.

Recommended as the smallest build that does the example; named readings can be added later without changing what a watch stores. It gives up Crossing's dead zone, which a "holds for N minutes" option would cover (its own question).

> A

## Question 3 - May the assistant call a connection's tools itself?

Q: Tools the owner switches on with a card for the rest (A), read-only tools switched on (B), nothing (C), or every read-only tool (D)?
A: C for now. The assistant gets only what the automation's tell holds, so a tell must be able to carry a structured object built from a watch's answer. No per-tool switches and no assistant tool in this plan.

> C for now. I have plans to tear out the Assistant backend. I will just have to form the message structured object properly in the Tell message

## Question 4 - When does an Expression trigger fire?

Q: When it becomes true with an optional hold (A), becomes true with no hold (B), or every check while true (C)?
A: A, with three additions from the owner:

- **Cool down and quiet period:** a cool down counts from the last fire. A quiet period keeps the cool down fully hot when another trigger happens before it cools. Event and Crossing gain the quiet period too.
- **Expression names what it returns:** Boolean or Number. A Number behaves as Crossing does, so it gains the threshold, direction and dead zone.
- **One road:** the owner asked for an architecture read of how these triggers relate.

A watch that failed or has no answer is neither true nor false: it fires nothing and forgets nothing.

> A.
>
> A **cool down** (time since last fire) and a **quiet period**, that keeps the cool down fully hot if another trigger happens before it cools.
>
> TBH Event and Crossing should also get that quiet period.
>
> Actually foundational change as well: when picking Expression, you have to also choose what this expression returns. A Boolean, or a Number. That way we can have Number do the same thing as Crossing as well, so it gains the threshold and stuff.

### Architecture read, for question 4

Four Codex readers mapped the trigger code (run `b3aaa007`). What stands today:

- **Value and Crossing already share a road:** a watched computed field, its transitions, `drain` in `createAutomations`, then `fire`. A Crossing is a derived band (`crossingField`) over a `device` `FieldRef`, never a stored record.
- **Cool-down is written twice:** `drain` checks a transition's time against the checkpoint's `firedAt` (Value, Crossing); `fire` checks the clock against `State.firedAt` (Event). A match or transition inside it is logged `COOLING` and consumed. Neither restarts it, and nothing holds for a time.
- **`fire` is the one function every trigger passes through.** `admit` has no trigger-kind branch.
- **Two expression languages, fully separate:** the node table (`ExpressionNodeSchema`, synchronous, typed, holds the band) and the console language (`evaluateConsole`, asynchronous, what the owner types). `deps.input` of `createComputedFields` is synchronous, so the console evaluator cannot run inside it.
- **Re-evaluation:** `inputsChanged` runs on every ingested advert and on the three-second persist tick.
- **Types:** `typeOfNode` can say an expression gives Number or Boolean, and answers Unknown where it cannot tell; it refuses nothing.
- **Phone:** `TriggerDraft` has Event, Crossing, Time and Interval; Value has no draft and is not offered. `TextPageEditor` takes any expression, though its condition route is bound to an `if` step. An older phone holds an unknown trigger kind as `AutomationTrigger.Unknown`: listed, not editable, written back as sent.

The design that follows:

- **One gate:** hold, cool down and quiet period are one pure rule beside `fire`, over one state per automation, replacing both cool-down sites. Every trigger that has them reads the same rule.
- **One watched-value family:** Crossing and Expression lower to the same derived field: an input, then a band (Number) or a becomes (Boolean). `FieldRef` gains an `expression` source, answered from a cache the Gateway refreshes asynchronously, so the node table stays synchronous and owns the band. The trigger's declared return type is that input's declaration; a value of another type reads unknown.
- **Crossing stays a kind:** it keeps its stored unit and its sensor pick. It gains hold and the quiet period by sharing the gate.
- **Value** is not offered on the phone and rides along unchanged; an Expression that returns a Boolean covers it.

## Question 5 - What shape is the quiet period?

Q: Two numbers with the quiet period capped at the cool down (A), or a checkmark that restarts the cool down (B)?
A: A. A trigger fires only when the cool down has passed since the last fire and the quiet period has passed since the previous trigger, fired or not. A blank quiet period is a plain cool down; equal to the cool down is the full restart; between is "at most one per cool down, and not while still chattering". A quiet period longer than the cool down is refused, since the cool down would then do nothing.

Recommended because the middle case is a behaviour a checkmark cannot reach (a steady drip never tells again under a full restart), and the cap removes the case where one number is dead.

> B. Could technically be 2 different numbers. Is there a logic to that? on both side of the scales, if you make 1 min - 5 min, or vice versa, what does that mean? nothing different? If there's no meaning to 2 numbers, then it could be a checkmark

> A

## Question 6 - Which kinds of MCP server connect at first?

Q: A web address and a key (A), plus sign-in servers (B), or plus local command servers (C)?
A: A. An HTTPS address plus one secret from the vault, sent as a header: Bearer by default, the header name editable. No OAuth sign-in and no local command servers in this plan.

Recommended as one small client on the vault road IFTTT and GitHub already use; sign-in and local commands are each a subsystem, added when a wanted server needs one.

The owner's rule for this plan and the docs: no client or product names. The real server is entered on the phone.

> A.
>
> Ohh btw don't write our client name into the plan though. [...] We will just punch it in Android later as a real alert I want

## Question 7 - Where is a watch made?

Q: On the connection's page (A), inside the trigger editor (B), or both (C)?
A: A. Sources gains Add for an MCP server (name, address, key from the vault, how the key is sent, which Gateway). A connection's page lists its watches and its tools. A tool's Watch asks a name, the tool's arguments and an interval. A watch's page shows its latest answer as a tree; tapping a value gives the expression that reaches it, and New automation opens an Expression trigger pointing at the watch, as a sensor's page does.

Recommended because a watch is read by conditions, messages and the Console page as well as triggers, so it is a thing with its own page.

Mockups pushed to the Designer dock, group "MCP connections": `mcp-connection.html`, `mcp-watch.html`, `trigger-expression.html`. Drawn into them and not yet ruled on: a tool not marked read-only cannot be watched; a watch's arguments are a form drawn from the tool's input schema; the watch is read as `watches.answer("Name")`; the trigger's type pick reads "A number" and "True or false"; each trigger form says its gate in a sentence.

> A. Designer it

Rulings on the cards:

- **Simple UX:** no explaining sentence under a field. The Add form holds its fields and Connect.
- **Programming terms:** the pick is labelled "Expression type" and its options are "Boolean" and "Number".
- **Hold belongs to the trigger, not the cool down.** Threshold, dead zone and hold say what counts as a trigger; cool down and quiet period say how often a trigger may fire. A condition that ends before its hold was never a trigger, so it touches neither timer. The form draws the two groups on two rows.

> caneave out "A secret from the vault. Blank for a server that needs none."
> Simple UX.
>
> Use more programming terms as well:
> - "It gives" -> "Expression type"
> - Boolean     Number

- **A programmer's wording throughout:** the words on these pages were mine, not the server's. Fields read URL, API key, Header, Interval, Arguments, Result. A tool is shown by its own name with its annotations as tags (`readOnly`, `destructive`). An argument shows its name and schema type. A failure shows its status ("401 Unauthorized"). An evaluated expression shows its value and type; a wrong one reads "Type mismatch: expected Number, got Text". A refused field says the rule plainly: "Can't be higher than cool-down". No sentence restates a form. An unset time reads 0.

> Not sure if that is annotations or your choice of UX words, but overall, needs more programmer feel to it. "At most the cool down." would be "Can't be higher than cool down" or something.

- **The same treatment for the rest of the automations UX:** the owner wants the automation editor's existing wording moved to this register. It is a phase of this plan.
- **Tool annotations are the MCP's own** (since the 2025-03-26 revision): `readOnlyHint` (default false), `destructiveHint` (default true, read only when not read-only), `idempotentHint` (default false), `openWorldHint` (default true). A tool that says nothing is taken as changing things and destructive. They are the server's claim and are never trusted as a guarantee.

> much better. Rest of UX in the automations could use the same treatment.

## Question 8 - How is a tool call written?

Q: `mcp.call("Ops", "retry_job", {job: "orders-sync"})` (A), or the tool as a method of its connection, `mcp.Ops.retry_job({...})` (B)?
A: A, with completions for every parameter: on typing the first `(` and on entering any parameter's place, the editor suggests what fits there. That is the connection names, then that connection's tools, then inside the record the tool's argument names from its input schema, and an argument's enum values.

The same in either spelling: the card picks a connection and a tool and draws the arguments from the tool's input schema, each a value or an expression; the result can go into a variable (the structured result, else the text); a tool's error fails the step, so `try` catches it; a call once sent is never sent again by a retry; saving an automation that adds a call asks once, whatever the tool's annotations say. Mockup: `mcp-call-step.html`.

Recommended as one rule for calling anything the owner named, functions and tools alike, with connection names left as free text.

> A. and those parameters should be enumerated and can show suggestions as a result when you type the first `(`, or enter the space of any parameters really.

## Question 9 - What happens when a watch stops answering?

Q: Told once like a silent sensor (A), nothing automatic and the owner writes a trigger on the watch's state (B), or both (C)?
A: A. After a watch has failed for a set time the assistant is told once, and once more when it answers again, by the rule a silent sensor has. The watch's page and the connection's page show the failure. An Expression trigger over a watch with no fresh result reads unknown and fires nothing.

> A

## Question 10 - What order is it built in?

Q: Triggers first, then MCP (A), the alert first (B), or the wording pass first (C)?
A: A. The gate, then the Expression trigger, then connections and watches, then the `mcp.call` step, then the wording pass. Slices stay minimal: grouped by like job, or by the model tier the work needs. One refinement lap follows.

Recommended because the first two steps are small and settle the trigger family before a new input arrives; the alert-first order writes the cool-down a third time and then replaces it.

> A. try to keep slices minimal as usual, where similar in job, or fable/opus tier
>
> then refinement lap once

# Plan

Five phases, checked on the owner's phone together at one walkthrough after the last. Until then no Gateway restart and no phone install: "hold switchboard update and rollouts until you want to do the walkthrough. instead of restarting me every slice." Each phase is still committed and pushed, and looked at in the emulator. Every phase has two slices: **Gateway and wire** (schemas, the regenerated `Protocol.kt`, engine, docs) and **Phone** (drafts, rules beside the ops class, screens, sandbox). Tier is named per slice: Fable for work inside the fire road, Opus for new subsystems on existing patterns, OpenCode for mechanical forms under either.

Defaults taken without a question, open to the owner:

- **Where it runs:** a connection and its watches belong to the Gateway picked at Add, as a device does. An Expression automation stays on its Gateway on a home move, as a Crossing does; away from the assistant's home it cannot tell the assistant, by the rule that already holds.
- **Bounds:** 16 connections and 64 watches per Gateway; a watch's result within 256 KiB; an interval of 1 minute to 1 day; a tool list of 256 tools, each input schema within 16 KiB. A call's result kept in a variable is within 32 KiB, a frame's results within 128 KiB in all, and a tell's message within 8 KiB; past any of them the step or the placeholder fails and nothing is cut.
- **Fetch policy:** https only, as question 6 ruled; loopback and the Gateway's own ports refused; no redirect followed with the key; bytes and time capped. The key is read at the call under the connection's standing grant, never kept, logged or answered.
- **A failure is a code, never a thrown message:** `unauthorized`, `not_found`, `status` with its number, `timeout`, `too_large`, `bad_answer`, `tool_error`.
- **A watch's result is held in memory only.** After a restart, and once a result is three intervals old, an expression reads it as unknown until a fresh one lands. A running hold therefore never completes on an old value.
- **Feeds** (a list tool as events) are not in this plan. The watch record leaves room for a second face.
- **No skew shims by plan:** the Gateway and the one phone update together. Any field left optional only for that gap carries a dated `skew:` row.

## Phase 1 - One gate

Hold, cool-down and quiet period as one rule that every trigger reads.

### Gateway and wire (Fable) ✅

- **The rule:** one pure function beside `fire`. It takes a trigger's settings (`coolDownSec`, `quietSec`), the automation's gate state and an occurrence, and answers fire, or skipped with why (`cooling`, `quiet`), with the next state. The hold's own rules sit beside it and `drain` applies them, since a hold is about transitions. A skipped trigger moves only the last trigger time; the last fire time moves when a run is admitted or the lane tells the event itself, a run refused for room included. Cases pinned by a vector file both runtimes can replay.
- **One state:** per automation and incarnation: when it last fired, when it last triggered, and a hold that is running. It replaces the `firedAt` of `CheckpointSchema` and `State.firedAt`. Restore reads both old shapes once through `restoreHeld`, keeps the later of the two times, and rewrites the state.
- **One site:** `fire` applies the rule; `drain` stops checking cool-down; `coolingAt`, `eventsOf` and `wakers` read the gate, so an event inside the quiet period neither runs nor wakes, and it still counts as a trigger. A poll's events pass the gate in order at one captured time, the wake and the fire each judged from the stored state in that same order. A run by hand skips the gate and moves no time.
- **Hold:** a transition to the watched side starts the hold, which keeps that transition's sequence and time with the automation's revision and the field's epoch. Leaving the side, a disable, an edit, a new epoch or a missed transition ends it; an unknown value neither ends nor completes it. Only the persist tick completes a hold that ran its time, as the one trigger its transition would have been, after the sensors were read again; a later transition only ends one. An Event has no hold.
- **Wire:** `quietSec` optional on `event` and `crossing`, refused above `coolDownSec`; `holdSec` optional on `crossing`. Value gains neither and reads the gate with its cool-down alone. The log gains a `quiet` reason beside `COOLING`. `serves.gate` says a Gateway holds a hold and a quiet period.
- **Docs:** the gate in `docs/fields.md` and `docs/assistant.md`; `AGENTS.md` map lines.

### Phone (Opus, forms by OpenCode) ✅

- `TriggerDraft.Event` and `TriggerDraft.Crossing` gain the new fields; `triggerOf` and `triggerDraftOf` carry them; the bound and the "Can't be higher than cool-down" refusal live in the rules file, replayed against the gate's vectors where they overlap.
- The forms draw two rows: what triggers it, then how often it fires. An unset time reads 0, and typing after it replaces the 0. The new fields are drawn only where the Gateway serves them.
- A home move that carries an event automation with a quiet period to a Gateway that does not serve one is refused.

### Bug Classes

- **Mechanism:** the phone's `carryRefusal`, which refuses a home move by naming each thing the destination must serve. **Defect class:** a wire feature an event automation can hold, which an older destination's strict schema rejects, so `readableSealed` drops the whole automation and the source then lets go of it. **Patched so far:** functions, step kinds, unnamed functions, condition operators and value counts, and in this phase a quiet period (`serves.gate`, `CarryRefusal.QuietNotServed`). Each is a hand-written case; the next new field repeats it. **The fix that ends the class:** the destination answers, before anything is let go, which carried entries it cannot read, and the phone refuses on any; no per-feature case.
- **The shape, from the architecture read (Opus; the Codex readers were out of credit):** a console op takes the plaintext the phone is about to seal and answers the entries the destination cannot read with the judge's dry run; the phone refuses the move on any; at apply an unreadable entry refuses the move, where today it is dropped; the phone picks carried automations by wire kind, so a trigger it cannot decode still travels. `carryRefusal` and its per-feature cases go. It reverses the rule that an unreadable entry costs that entry alone, and a Gateway on an older build could then receive no event automation at all, so it waited on the owner's word. The owner parked it until this plan is done (task board, under this plan's entry).
- **A second instance on the phone:** `carriedOf` keeps only a trigger it decodes as an event, so an event automation whose trigger this phone build cannot read is not carried, and the source lets go of it.

## Phase 2 - The Expression trigger

### Gateway and wire (Fable) ✅

- **First, one owner for a watched trigger:** `gateOf`, `derivedFields`, `watched` and `namesOf` each switch on the trigger's kind with a fallthrough, so a new kind compiles and then has no gate, no field, never fires, or names a band's side. One exhaustive answer per kind (its derived field, its firing side, its names) beside `crossingField`, and an exhaustive `gateOf`, before `expression` is added.
- **Wire:** `expression` joins `AutomationTriggerSchema`: the source text, `type` (`boolean` or `number`), for a number its direction, threshold and dead zone, then the gate's three fields. A row in `AUTOMATION_TRIGGERS` names what a placeholder may read (`value`, and `threshold` for a number), with its entry in `AUTOMATION_TRIGGER_GIVES`.
- **One watched-value family:** `crossingField` becomes a builder over any input: a band for a number, the input itself for a boolean. A Crossing passes a `device` ref and an Expression an `expression` ref, so `drain` and `watched` gain no third branch.
- **The input:** `FieldRefSchema` gains an `expression` source keyed by automation id. An expression cache evaluates each armed trigger's source through the placeholder evaluator (no slow member, no trigger names) and answers `deps.input` synchronously from what it last read: the value under the declared type, or unknown with why. It re-reads on the persist tick and after an automation write (a watch landing joins in the next phase), then calls `inputsChanged` for what moved. A hold completes only on a value asked for after it ran its time. One read per expression is in flight at a time, a change during it causes one more, and a read begun under an older revision is dropped.
- **An edit is a new baseline:** the input's basis is the source text, the declared type and the trigger's unit, so an edit starts a new epoch and its first value fires nothing. The trigger stores the unit its numbers were written in, so a change of display unit moves nothing.
- **No reading itself:** a trigger's source may not read `automations`, and a stored computed field may not name an `expression` ref, so no trigger reads its own state.
- **Types:** the declared type is the input's declaration. A value of another type is unknown with a `type_mismatch` naming both, logged once while it stands. A save checks the source as a condition is checked today. Shipped without a static type check at the save: the preview shows a mismatch before a save, and the log after.
- **Preview:** `automation_preview` answers a trigger expression's value and type now, or its issue.
- **Builtins:** `max`, `min` and `sum` over a list of numbers or of records by field, `any(field, value)`, and `json(x)` for a tell that carries a record. A message is still written within 1,000 characters; filled, it is told within 8,192. A builtin is always called with brackets.
- **`value` is the expression's value,** never a band's side: every fire, Run now and the preview fill it from the cache. A boolean has no `threshold` name.

### Phone (Opus, forms by OpenCode) ✅

- **First, one gate draft:** the hold, cool-down and quiet period texts, their parse, bounds, issue and form rows are written once for Event and once for Crossing. One value the three drafts hold, one issue function and one composable for its rows, keeping the one real difference: a blank cool-down is none for an Event and refused for a Crossing. The band fields (direction, threshold, dead zone) get the same treatment for Crossing and a Number expression.
- `TriggerDraft.Expression`; the trigger's source edits on `TextPageEditor` in `TextMode.EXPRESSION` through a `TextRef` of its own, with the Console's completions.
- The form of the mockup: "Expression type" with Boolean and Number, the value and type under the source, the type mismatch line, then the two gate rows.
- `FlowMap` start node, the sandbox's seeded rows, and the offer gated on `serves.triggers`.

### Bug Classes

- **A filled tell's bound, applied by hand at each site.** Three rounds each found another site still holding the written bound of 1,000. Repaired: `filledMessage` is the one builder of a filled message, and a step's read values are parsed once, by `ResolvedActionSchema`.
- **A value that depends on more than its source.** `sensors.value` answers in the display unit, so a unit change moved a value with nothing physical changing. Repaired for triggers: an Expression trigger stores the unit its numbers were written in and is read in it. A function step's own condition still reads in the current unit; that is on the task board.

## Phase 3 - Connections and watches

### Gateway and wire (Opus) ✅

- **The client:** JSON-RPC over HTTP POST, accepting a JSON or an event-stream answer. The current revision (2026-07-28) has no handshake and no session, so a server is asked that way first, and by `initialize` with its session header when it does not answer. `tools/list` and `tools/call` only. A tool whose arguments go in headers (`x-mcp-header`) is not listed.
- **The connection store:** id, name (unique on the Gateway), URL, header name and scheme, and its key's vault entry, whose id is part of the record so a key only ever goes to its own URL. The grant is held under the connection's own service id, set at Connect on any Gateway, revoked on Remove and not carried by a home move; today's service grants answer only at the assistant's home and only for catalogued ids, so this is a road beside `setServiceGrants`, through the same `readForService` release. Its tool list, with each tool's input schema and annotations, is held in memory, read at each save, on its page, daily and at the first poll after a restart.
- **The watch store:** id, name (unique on the Gateway, the name an expression reads), connection, tool, literal arguments, interval. Beside it, in memory, the last result (the structured result, else the text), when it landed, the last failure code and since when it has failed. A result that lands for an edited or removed watch is dropped, and removing a connection removes its watches.
- **Polling:** one lane per connection with a deadline per poll, jitter and backoff; a watch may only name a tool whose annotations say `readOnlyHint`.
- **The entity:** `watches` with `list`, `get(name)`, `read(name)` and `result(name)`, the short read an expression needs. A landed result tells the expression cache.
- **Silence:** the hold and the told-once state of the sensor silence rule become a shared part that sensors and watches both use; grouping by radio stays with sensors. A watch is told once after its hold, and once when it answers again.
- **Console ops** with coded refusals: list, connection put, connection remove, tools, watch put, watch remove, watch read (which can poll first). A save stores the connection and then reads its tools: a server that cannot be read is a failure on its row, never a refused save. The list answers each watch's users, found by walking the parsed sources that name it.
- **Harness:** a fake MCP server behind an injected fetch, since the client takes https alone; the store in the data-directory inventory; docs in `docs/mcp.md`.

### Phone (Opus, forms by OpenCode) ✅

- Sources gains the section and Add for an MCP server; the connection's page; the watch form, its arguments drawn from the input schema (string, enum, integer, number, boolean; anything else typed as JSON); the watch's page with the result tree.
- **Tap for an expression** is a rule beside the ops class: a key is a member or an index by name; a list of records with a unique naming field reads `where(field, value).first()`, else an index. New automation opens an Expression trigger on it with its type already picked, so `AutomationSlot.New` takes an expression and its type beside a sensor.
- Remove says how many automations use it. The vault's grants page lists the connection. The sandbox seeds a connection with a healthy watch and a failing one.

## Phase 4 - The mcp.call step

### Gateway and wire (Fable for results, Opus for the rest) ✅

As built (Fable for the engine, after an architecture read):

- **Arguments are one record expression,** `{job: name, tries: 2}`, not a stored record of literals and expressions: the language already reads records, so script, watch tracking and the confirm's event words follow it with no new argument form. The connection and the tool are constants, so the confirm can name both.
- **One writer of a run's variables,** `withVariable`: count, 32 KiB a variable, 128 KiB across a run's frames. A tool's answer holding a task key is never stored. It replaced two hand checks, and a `variable` step's bound rose from 1,024 bytes with it.
- **The result lands with the step's end,** in `landAnswers`. A value too large to keep fails the step saying the call ran.
- **Checked before it leaves:** the tool list is read when older than a day, so the argument check does not depend on what a restart forgot. The save does not check arguments, since they are an expression.
- **One table from a call's failure to a step's word** (`mcpAttempt`): a failure to read the key or the tool list is tried again; once the request is being sent, never, a failed connect included.
- **A key read is bounded** at 10 seconds, and a call past its bound never leaves.
- `mcp_call` is also a flat action; its arguments are read at the fire.
- Not built: a save-time warning when the tool list is not cached.

- **A row gives:** `mcp_call` is the first row of `AUTOMATION_ACTIONS` with `gives`. `gives` gains a JSON type beside device, text and number; a runner's answer carries the result; and the commit that ends the step stores it under `as` in the frame's variables, within the result bounds. A step whose call landed and whose result was never stored ends `no_answer` at a restart, as a claimed send does.
- **The action:** connection, tool and a record of arguments, each a literal or an expression; `confirm` always, its label naming the connection and the tool; `doing` is `mcp.call`. Two parameter kinds join the catalogue for them, and `mcp_call` joins `FUNCTION_STEP_KINDS`. Arguments are checked against the tool's cached input schema at every read; with no cache the save warns.
- **The runner:** one attempt inside the automation bound. A call that was written is never sent again; one that never left retries by the table. A tool's error ends the step failed, caught by a `try` as any failure.
- **Script:** prints and reads `mcp.call("Name", "tool", {key: value})`, names for ids by the rule devices have, and `name = mcp.call(...)` for a step with `as`, which the printer declines today.
- **Suggestions:** `console_ids` answers connections with their tools and each tool's arguments; the hint and completions offer them at the first bracket and in each parameter's place, keys inside the record included.

### Phone (Opus, forms by OpenCode) ✅

- The card of the mockup: connection, tool with its annotation tags, arguments from the input schema, the result's variable. `StepDraft.Action` carries `as`, which reads unsupported today. The save's confirm names the call.
- The completion kinds and the assist twin for a record's keys.

## Phase 5 - A programmer's wording for the automations UX

One slice (Opus): list every string the automation editor, its cards, its map and its lists show; propose each in the register ruled here, on Designer cards by screen; apply what the owner rules, with the Gateway's served labels and sentences in the same pass.

**The first list was too terse.** 198 proposals went to the owner on a card. Ruled:

> yeah far too terse. There's a line between programmer friendly, and just machine symbols.

So: the right technical term where one helps, in a full readable phrase. No bare pattern as a message, no clipped fragment in place of a sentence that was clear. A second, shorter card holds only the changes that are clearly better.

**The second card (80 changes) was accepted, with one more rule:**

> ok that was better.
>
> but for all showing like:
> Last run: the condition was true
>
> make it instead:
> Last run evaluated: `true`
>
> the true should be a color code span. colored to the type. so Boolean or number.
>
> find similar lines that need similar treatment

So a line that reports a value shows it as a code span coloured by its type, with the Console's own paint, and every such line is found and treated alike. Row 9 reads "{functions} is no longer run by this automation. Your edits to it won't be saved." The list is `wording.json` in the session scratchpad until it is applied; the phone's own strings first, the Gateway's served strings once the call step's Gateway slice is committed.

## Audit, lap 1

Seven Codex readers, one angle each (gate, expression engine, client and stores, call step, phone, gates and security, scope), ranked by Opus with the cited code opened (run `a672ab46`). The top claims were checked again against the code: a variable holds 1,024 bytes, a tell's field 1,000 characters, the script printer and the phone both decline an action with `as`, and service grants answer only at the assistant's home.

Folded in above: what a row that gives must build and its bounds; the tell's bound for `json`; an edit as a new baseline; one ordered read per expression; no trigger reading its own state; what a hold stores and what ends it; the connection's grant road; when each gate time moves; one gate decision per poll; the shared part of the silence rule; results in memory and unknown when stale; https only; Value left out of the new fields; a run by hand skipping the gate; `as` in script and on the phone; `value` as the number; the slot that seeds an Expression; the confirm label; arguments checked against the cached schema; the old times' mapping; the type mismatch's level; `AUTOMATION_TRIGGER_GIVES` and `FUNCTION_STEP_KINDS`.

Not taken: a separate structured field on a tell (question 3 puts the object in the message); a retry that could resend a call (the `sends` nature already retries only what never left); address checks after DNS resolution as a plan item (the fetch policy stands, and the client's tests cover it); what an older phone drops (the Gateway and the one phone update together).

