# Questionaire

Scope, from the owner: loops in automation scripts and cards, with branching inside them. No stepper cycle; built the way the MCP plan was (Gateway, then phone, audits, one rollout at the walkthrough).

Mockups: Designer cards "Loop card" and "Trigger variables".

## Question 1 - One Loop card, and which kinds?

Q: Is one Loop card with a kind picker (While, Do while, For, For each) the right shape, and is For each kept?
A: Yes, as drawn, all four.

> ohh nice. cleanly done. Build it, similar dev patterns to before. no need to call nyaaskills stepper though

A picker, not toggles, so each kind is one script form: `while (c) { }`, `do { } while (c)`, `for (init; c; inc) { }`, `for (v in list) { }`. Break and Continue are steps offered only inside a loop.

## Question 2 - Does anything end a run for its age?

Q: Confirm no whole-run timeout always kills a run; if one exists it must be configurable.
A: None exists, and loops add none.

> also confirm that we don't have a whole run timeout that always kills it. Or if there is such a timeout mechanic, it's configurable to the user's expectations.

A planned cap of 10,000 passes was dropped. A loop that spins is paced (1,000 passes at once, then one a second), never ended. Switching the automation off stops a run.

## Decided while building, to list for the owner

- A `start` (task) inside a loop is an error at save: a pass keeps nothing beneath the loop, and a task would outlive its pass. A function run from the body may start tasks.
- Variables stay across passes; everything else beneath the loop is fresh each pass.
- A for each reads its list once, at most 32 KiB of JSON.
- A failed step in the body is remembered and the pass carries on, as outside a loop.
- A break or continue cannot leave a loop through a Parallel or Start branch.
- `while`, `do`, `for`, `break`, `continue` are now reserved words; a stored variable so named reads only in Script view.

## Parked, to raise after the walkthrough

- Variables set in an Expression trigger and kept for the run, with a visible `return` when the trigger is more than one line (task board, "Names set in an Expression trigger").
- A watch's faster interval while a condition holds: a loop with a Wait and a call does this, so it was not built.

# Plan

## Phase 1 - Loops ✅

- **Gateway** ✅: the `loop`, `break` and `continue` steps; the mover's `again`; `passAgain`; the reads; the save checks; pacing; Script view; `passes` on the last run. `docs/fields.md` (Loops) holds the rules.
- **Phone** ✅: the Loop card with its picker, Break and Continue, the walk twin, the map, the last-run line, the sandbox.
- **Audit** ✅: Codex readers and an Opus judge on the Gateway slice. Two findings fixed (a for loop's assignment lost on a failed condition; a last run that outlived an edit of a function run inside a loop), three rejected.

## Phase 2 - Walkthrough

One rollout, then build the owner's replication loop on the phone: tell once over 10,000, poll every minute while it stays over, tell when it has caught up.
