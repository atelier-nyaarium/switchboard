# Assistant

The owner's assistant is a long-running Claude Code session using Opus, on the one Gateway the
Router's record names. That Gateway feeds it events. The session decides what to say and do.

## The session

- **One session:** `host.assistant`, resumed while it lives on a Gateway. A name is not a binding,
  so provenance decides, as for a routine: `isAssistantRecord` reads the record's `mintedFrom`. The
  30-day and capacity sweeps skip it, and a plain forget is refused: only a home change ends it, and
  a new home starts a fresh conversation. Its notes folder keeps its files; a move does not copy them.
- **Where it lives is the Router's record:** one per Domain owner (`assistantHomeService.ts`). The
  phone writes it as a compare-and-swap (`assistant_home_put`) and reads it with
  `assistant_home_read`. It names a Gateway or nobody, and seals the folder and what a move carries
  (each source's grant and Enabled, the event automations, and Safety) under
  `assistantHomeAadKind`, bound to the Gateway and the version, so a replayed or swapped record does
  not open. A put naming a Gateway that is not
  connected now is refused, and nobody is a stored row, never a delete. The named Gateway files one
  report per version, placed or refused with a reason, which the Router keeps in its own row and
  shows only beside the choice it answers. The `assistantHome` plane tells the phone either moved.
- **Every Gateway follows it** (`createHomeFollow`): it reads the record at each registration
  (`createRegistrationRead`) and takes each pushed change. A durable mark (`homeMark.ts`, scoped to
  the active Domain) holds the newest version and lands before anything else, so a version applies
  once and a restart never re-applies over an owner's edit.
  - **Named:** with its sources stopped, it places the session record in the sealed folder, resets
    poll state and grants, replaces this Gateway's event automations with the carried ones (none
    when nothing was carried) in one write beside the functions they run, which land under their own id
    unless an automation holds it or a staying automation runs it (`docs/fields.md`, Functions),
    keeps one it cannot run as it is, read invalid, refuses
    the placement before anything is written when the set does not fit under the cap, takes the carried Safety (fresh when
    nothing was carried), sets each source's Enabled from what was carried (off when fresh, on for a
    carried source an older record names without the flag), keeps a carried grant only when this
    Gateway may use its entry, then starts its sources and reports.
    The first wake launches the session; the host daemon creates the folder with its parents when it
    is missing (`ensureAssistantWorkdir`), never home or a folder above it.
  - **Not named, or nobody:** it ends waiting sends, stops its sources, forgets the session (retried
    while it wakes), and drops its grants, event automations and Safety. Its routes answer
    `not_assistant` from the moment its mark says so, and a late wake cannot register once the
    record is gone.
  - **Never written:** a Gateway's own session record stays in charge.
  - **Cut off from the Router:** it keeps running on its mark. A mark write that fails stops it
    acting until one lands.
- **Opus only:** no model levels.
- **Its own root:** the drawer's Assistant entry draws the one landing `assistantRoot` folds from
  the Router's record, its report, a held put failure, Router reach and the roster. Nothing is drawn
  before the first read. Otherwise it is the Router unreachable, set up (nobody or never written),
  moving, the move's error, the home unreachable, or placed. Set up and the error offer Settings, and
  a gear in the top bar opens it on every landing past the first read while the Router is reachable
  (`rootOffersSettings`).
  - Placed, a `placed` report for the held choice (`placedGateway`), enters its conversation in the
    usual thread screen, titled "Assistant" on one line, with a gear for Assistant settings in place
    of the session menu, and no tab row (`threadChrome`). Back goes Terminal, Chat, Sessions.
  - **The inbox strip** (`InboxStrip.kt`) docks under the top bar on Chat, collapsible, and draws only
    while an enabled source has a problem or new items (`inboxRows`). A problem row shows Settings,
    which opens that source's page, where the problem is named. A row with new items shows the
    count as a badge ("4 new") and Check now. When a landed poll moves the count or the health the
    phone draws, the Gateway sends a quiet `plugin_action` row, `assistant` `sources-changed`, and a
    shown Assistant re-reads its state; the phone also claims the older word, `watchers-changed`
    (`skew:assistant-plugin-word`). A poll that moved only its timestamps sends nothing.
  - The gear opens Assistant settings, also reachable from the app's Settings page: an index with a
    status line per page (`AssistantSettingsLines.kt`). Session data location (the Gateway, the
    folder, Move here or Set up here), Features (below), Safety (Approve every send), Remove
    assistant. Each page shows its own failure under its `WorkKey`. `docs/console.md` holds how the
    pages route.
  - **Sources and Automations are views in the menu,** beside Routines and Runbooks, since they are
    a Gateway's records. Both read the home's state while shown (`readsHome`).
    - **Sources:** devices by Gateway, then the home's service sources (one row each with its health
      line, `SourceStatus`, red when it needs a secret or stopped, and a collapsible Disabled group)
      and its integration services, then the temperature unit. Add opens the catalogue
      (`docs/devices.md`).
    - **A service source's page:** Enabled with its health line; Secret with Assign secret; Produces,
      the event and its fields; Inbox with its count; Commands, its actions; "1 automation uses
      this source" or "N automations use this source", which opens a page listing those
      automations' sentences (`triggeredBy`), for a source whose events can trigger one; and Retry
      when stopped.
    - **Automations:** one group per Gateway that lists any, the home first with its Assistant chip.
      Each row shows its name, or the Gateway's sentence when the name is blank, a named function's
      `ƒ name`, its run line, when it last ran or why it is invalid, its counts of errors and warnings
      (`rowErrorsLine`), and the only on and off switch; a Schedule's row says
      when it runs next. New opens the editor on
      a Gateway a new automation can start on, asking which when there are several
      (`newAutomationGateways`). A row opens the editor where its Gateway holds its trigger, and an
      action this build cannot draw is drawn unsupported and saved as sent; an event automation's opens only in the home's
      group (`opensIn`).
    - **The editor:** When shows "Event", "Crossing" and "Schedule", each selectable
      where the Gateway offers it (`offersChoice`).
      - **An event** takes a Source, the conditions, an optional Cool-down and Quiet period, and "Would have matched
        N of the last M" from `automation_preview`, a fold that opens to the matches. A condition is
        a Field, an Operator and its values as chips: a choice field adds from a menu that omits the
        values it holds, a text field adds typed chips and refuses one already listed, case aside
        (`valueAddOf`, `valueRefusal`). With more than one value the operator reads as its list label
        ("is any of"). A second chip and "does not contain" are offered only where the Gateway
        answers `serves.conditions` (`operatorsFor`, `valuesMax`).
      - **A crossing** takes a Reading from the numbers the Gateway's sensors read, "Goes below" or
        "Goes above", then two rows: a Threshold and a Dead zone in the owner's unit with a Hold in
        minutes, which say what triggers it, and a Cool-down and a Quiet period in minutes, which say
        how often it fires. A Quiet period above the Cool-down reads "Can't be higher than cool-down"
        (`quietFits`) and blocks Save. `docs/fields.md` (The gate) holds what each means.
      - **A Schedule** is "At a time" (a time picked on a clock, in the phone's zone, and the weekdays)
        or "Every" (a count of minutes, hours or days). Every automation also takes a "Retry for"
        in minutes, blank for the Gateway's ten.
      - **Runs** is a list of cards (`cardsDraw` in `assistant/CardsDraw.kt`): an action, an If with
        its Condition and its two sides ("Else" for the second), a Switch, a Try with its Catch, a
        Wait, a Return, a Variable, a Parallel, a Start task, an Await task, a Throw, a Comment and
        a Run function; a step no card can draw shows its title, script line and an "Edit in
        script". A card draws everything it owns inside its border:
        its fields, each side's label and chips, the side's steps indented as cards of their own, and
        "+ Case", "+ Branch", "+ Else if", Default or Else (`cardBlocks` groups the rows by depth). Each list
        ends in "+ Add step", which offers the Gateway's actions and then the statements it runs,
        in the order and under the labels the Gateway serves (`statementsOffered`); a card's title
        is the same served label (`kindLabel`). A condition's values and a case's values are the same outlined chip
        with an X, a tap anywhere on it removing it (`ValueChip`), and a case's + is `AddChip`. An
        issue line drawn on its own starts with a capital (`issueText`). A card has its remove and a
        move menu (`moveChoices`, read when it opens): up or down its own list, into the end of each
        side of the card above it, named as the card draws it ("Into Else above", "Into Catch
        above", "Into Case Mention above"; labels that repeat are numbered, "Into Else if 2
        above"), and out of the card drawing it, landing right after that card. A move that would
        not land, or would turn a card into an else-if link or a link into a card (`linkKeys`), is
        not offered. A card shows how the last
        run went on it while the editor shows what is stored (`lastRunShown`). A
        body holding a statement the Gateway does not run opens read-only. With no name, cards that
        are all plain actions save flat, anything else as an unnamed function. Where the Gateway
        serves functions, the Runs block (`runsView`) also offers "Run function" and draws a
        pointer with its arguments, who else runs it and what an edit reaches (`docs/fields.md`,
        Functions).
      - **An else-if chain:** an If offers "+ Else if", which puts a fresh If in the last link's
        else, holding what that else held (`withElseIf`). An If whose else is exactly one If is drawn
        as one flat card (`chainOf`): "If" once in its header, then a branch per link with its
        Condition and body, a later link removable (`withoutLink`), and Else last. The stored form
        stays a chain of `if` in `else`, and each edit names its link's own key, so an untouched
        chain writes back byte for byte.
      - **A Switch** draws its Subject, then one Case branch per case labelled by its value chips,
        its steps under it, "+ Case", and Default last with a faint line naming what falls to it: the
        choices no case holds, then "and anything new" (`defaultLine`). A chip's + offers the choices
        the switch does not yet hold where the subject is `event.<field>` naming a choice field of
        the trigger's source, else a typed value (`caseViews`). `assistant/SwitchCases.kt` twins
        `switch-cases.ts`, so a value given twice is an error on its later chip and a vanished choice
        a warning, drawn before the check answers; the check's issues for a case are not drawn again
        on the card. The case the last run took is marked on its branch, its card and its script line
        (`scriptLines`).
      - **A Run function card** (`assistant/RunFunctionCards.kt`) picks a named function (less any
        whose runs reach back to this one) or "New
        function", and draws one row per parameter the function declares: typed by its type, or a name
        read where the run happens, with Clear; a parameter the trigger gives reads "from the trigger"
        instead. "Open its steps" shows that function's cards on a page of their own, edited inside
        the automation's edit, under the other automations those edits reach. Save sends each
        function the automation still runs and that changed, and the automation's page names the
        function that cannot be saved. The card says its issue counts ("2 errors · 1 warning") when its function, or
        one it runs, holds a refusal, a problem or an error the check found (`runFunctionLine`), and "This
        function changed elsewhere." with Reload when its function was edited elsewhere since it was opened.
      - **The action cards** are "Tell the assistant" with Now or Quietly and a Message; "Set device"
        with the device and On, Off or Toggle; "Send to IFTTT" with an event name and three
        values. A confirming action says "Asks for confirmation when saved", and the save asks "Confirm what it does", naming each one, with Allow before it sends again.
      - **A text page:** a Message or an IFTTT value opens on its own page when tapped
        (`TextPageEditor`): the text with each placeholder coloured as the Console colours an expression, a
        count against its cap, "Variables" with the trigger's variables from its Gateway's row, each with
        its description and, once the preview has answered, what it holds (`variablesHere`), then the
        Console's entities, and the Console's hint and completions above the keyboard for the placeholder
        under the cursor. Its back arrow returns to the automation with the text as typed. An If's
        Condition opens the same page in expression mode (`TextMode.EXPRESSION`): one expression, bare
        variables, and under it the error a save would report or the warning that the newest event makes
        it neither true nor false, from `automation_preview`'s `condition` (`conditionAsk`); no
        preview of the value itself. A Switch's Subject, a Variable's Value and an Await's Task open
        it too, as expressions with no preview (`expressionAt`). Any text that holds a placeholder shows the Gateway's filled form in a box
        labelled Preview, or the placeholder it refused, on both pages.
      - **The menu:** Delete sits in the top bar's menu and asks first, as every record page's
        removal does (`RemoveMenu`); "Run now" sits above it for a saved automation with nothing
        changed, and the Gateway's answer is drawn under Runs (`automation_run`). Back on a changed
        draft asks "Leave and discard changes?" with Discard and Stay.
    - **Whether a draft would save is asked while editing:** where the Gateway serves functions,
      the editor sends the op a save would send to `automation_check` once typing settles
      (`checkRead`, `AutomationOps.check`). A refusal is drawn where a refused save's would be and
      disables Save until the draft changes; a check still out, or one that could not be reached,
      blocks nothing, and the save is judged again when sent. A ready check's issues are drawn on
      their cards in place of each card's own hint (`checkIssuesOf`, `CardIssue`): an error in the
      error colour, a warning in the outline tone, and what no card holds under the Runs block.
      Before the check answers, a card's own hint with no cause is drawn in the outline tone.
      Issues never disable Save, and a save that lands with them says so (`savedIssuesLine`). Save
      waits only on what the phone cannot write (`runsIssue`): no steps, a Run function with no
      function, an
      action the Gateway does not offer, a variable or task name it cannot write, a cleared shared name, a bad
      parameter name.
    - **A function that changed elsewhere** shows a line and Reload in the Runs block and disables
      Save. Reload reads the Gateway's function again (`AutomationOps.reloadFunction`,
      `reloadedFunction`): its steps and revision replace the draft's, the automation's own
      settings stay, a typed argument carries to the parameter of the same name and type, and a line says
      when step edits were dropped. `docs/fields.md` (The save op) holds the Gateway's side.
    - **`AutomationOps`** follows `PolicyOps`: the list per Gateway, nothing durable on the phone, a
      fenced toggle per row, and the editor's edit session (`EditorSessions`), so Back loses no
      result. An event automation's put and delete hold the lock a move holds
      (`AssistantOps.carriedWrite`) and are refused, unsent, once the home has left its Gateway; any
      other automation stays on its Gateway and is written straight to it. The leave dialogue
      belongs to the opening Back was pressed on, and a Back during a save leaves at once while the
      answer still lands. `AutomationDraft.kt` holds the draft and `fittingAutomation`,
      `AutomationOutcomes.kt` its `outcomeOf` and the lines each row shows, `AutomationConditions.kt`
      its condition rules and `AutomationTargets.kt` its targets; `AutomationParts.kt` holds a
      trigger as the editor holds it, the offer and a text's preview; `AutomationActions.kt` holds
      an action, drawn from its Gateway's row.
  - **Writes** (`AssistantOps`): Set up and Move are one sealed put. A placed, reachable home carries
    its fresh `assistant_state`, its event automations and the functions they run (`carriedOf`,
    `carriedFunctionsOf`); a list it cannot read, or one the Gateway refuses, refuses the move. Each
    generated Kotlin field states whether its null is written, so the payload is sealed with the
    phone's one encoder, and `tests/fixtures/phone-encoded/cases.json` holds the phone's own
    encoding for the Gateway's schemas to parse. The carried fields still take null, which a phone
    on 8.14.81 sealed. A carried automation, function or service the destination cannot read is
    dropped with a log (`readableSealed`), never the move. An unplaced home
    carries what the record sealed; a placed home that cannot be reached carries nothing, only once
    the owner confirms abandoning it. Remove puts nobody. A conflict adopts the winner, and an unknown outcome is read back. A record never written
    seeds from the one registered Gateway that answers holding it, with its event automations as a
    move carries them, unless the owner chose first.
  - **One writer** (`AssistantHomeFence`): the record, its failure, each Gateway's answer, the stored
    copy and the role stamp land only through it, against the ticket their work began under, so a
    late answer or a re-provision never repaints a newer choice.
  - `isAssistant` knows it by a role stamp, a persisted role, or the chosen home's address, never
    by name. `openThread` refuses it, and `followedTeams` keeps it followed without a tab.
  - The open conversation follows a move and leaves when the record names another Gateway, nobody,
    or a refusal of the held choice (`followAssistant`). An unreachable home it still names keeps
    the thread.
  - `host.assistant` stays out of the Sessions list because the Gateway marks its presence row with
    `role: "assistant"` (`ASSISTANT_ROLE`), never because the phone matches a name.
- **Hidden from every session and friend:** only the owner sees it or opens a conversation with it.
  - The Gateway: `ordinaryRows` takes it out of `GET /teams` and `/discover`, so `crosstalk_discover`
    and the cross-Domain gate never offer it. `/pending` answers a session only its own jobs
    (`actsForBoundSession`). A session's or another Gateway's `send` to it answers as an absent
    session before anything wakes it; the owner's sends pass.
  - The Router: `friendProjection` drops its row, `ShareService.share` refuses it, and a share made
    earlier is withdrawn when its stamped row lands (`assistantSeen`).
  - The phone: `ordinarySessions` keeps it out of every session picker. The role is persisted with
    the threads, so a cached thread with no presence row stays out too.
  - A session the assistant wrote to still answers through `/respond`.
- **Its own tools:** the plugin registers them only in the assistant session. The Gateway serves
  their routes only to that session's token.
- **An installed update brings it down:** the daemon's presence peeks read each pane through
  `restartPending` in `src/shared/agent-screen.ts`, one reader per backend (Claude's
  `Update installed` status line; Copilot's not yet known), and send a `restart_pending` frame on
  each change. `createAssistantRestart` in `src/gateway/assistant/assistantRestart.ts` waits
  `RESTART_GRACE_MS`, then types `/exit` through typed delivery, which refuses a working pane or a
  filled composer, and holds off while a routine run or an agent turn is open. The next message,
  event or check-in wakes it on the new build.

## Notes

The folder chosen at Set up is the session's working directory and its durable memory. Nothing else
lands in it: the host only creates it, the launch's settings are inline, and the Gateway keeps
automations, Safety and Enabled on its own disk.

- `AGENTS.md` at its root is the owner's standing instructions, which the assistant writes and keeps
  current in its own words. Claude Code loads it at every start and after a compaction. A copy below
  the root is refused.
- The note files sit beside it: open threads, pending asks, decisions and commitments. The
  assistant creates and updates them as it works, so their contents survive compaction. The
  standing rules ship with the plugin, so nothing is seeded.
- No automations live here. The Gateway holds them, and only owner ops write them.

## The gate

- **Source actions run at once:** setting up a source is the owner's permission to use its
  actions, so none asks first. Every one is recorded in the conversation.
- **Always refused:** writes to `CLAUDE.md`, an `AGENTS.md` below the notes root, session settings
  or hooks, and paths outside notes. The automations have no path from the session at all.
- **Locked while the owner is away:** its root `AGENTS.md` (the hold, below).

**The boundary** is Claude Code's own permission engine, with Switchboard's layers around it.

- **The launch:** `host.assistant` alone launches with `--permission-mode dontAsk`, `--tools
  Read,Edit,Write,Glob,Grep,ToolSearch` and inline `--settings` (`assistantPermissionArgs`), never
  `--dangerously-skip-permissions`. Anything not allowed is denied without asking. Edits are allowed
  under the workdir, reads inside it and in the channel attachments directory. Edits to an
  `AGENTS.md` below the root, `CLAUDE.md`, `CLAUDE.local.md`, `.claude/`, `.mcp.json` and `package.json`, and reads of `.env`
  files, are denied; `.git` is a protected path. The engine checks a path and opens the file as one
  step, judges links on both sides, and drops denied files from search results. The launch refuses
  a workdir that is missing, holds home, is reached through a link, or cannot be quoted. A missing
  one makes the host fall back to home, and a link's spelling is not the place it leads. Project settings in the workdir still load;
  the session cannot write `.claude/`, so only the owner could add one.
- **Its Switchboard server:** takes no capabilities and lists only `channel_reply`,
  `channel_reply_structured`, `switchboard_capabilities`, `notify_human`, `inbox`, `list_actions`,
  `run_action`, `device` and the crosstalk tools (`ASSISTANT_SWITCHBOARD_TOOLS`, through `scopeTools`), so
  no guidance names a tool it lacks and no reply snapshots a ref. `ASSISTANT_ONLY_TOOLS` are
  registered for it alone, which `check:boot` proves against a bound session and a tokenless one. Its instructions carry the assistant's standing rules
  (`ASSISTANT_INSTRUCTIONS`), so a release updates them in every folder.
- **The hook:** a deny-only second layer, and the only check on MCP arguments the engine does not
  see.

**The hook** ships in the Switchboard plugin's `hooks.json`, outside the session's write access, as
the `gate` mode of the `main-session-hook` bundle. A shell pre-check passes every session whose
`PROJECT_NAME` is not `host.assistant`, so no other session starts `bun` per tool call. A gate that
fails to run exits 2, which blocks the tool. `gateVerdict` is a closed allowlist by exact tool name:

- **Reads:** `Read`, `Glob` and `Grep` inside notes or the channel attachments directory, judged by
  the resolved path, never `.git/` or a `.env` file. A pattern that is absolute or climbs with `..`
  is refused.
- **Writes:** `Write`, `Edit`, `MultiEdit` and `NotebookEdit` inside notes, judged by the resolved
  path through `confine`. Never `.git/`, a `.claude/` folder, a `CLAUDE.md` or `CLAUDE.local.md` at
  any depth, an `AGENTS.md` below the root, or `.mcp.json`. A write that passes then asks the write
  lock.
- **Allowed:** `channel_reply`, `channel_reply_structured`, `switchboard_capabilities`,
  `notify_human`, `inbox`, `list_actions`, `run_action`, `device`, the crosstalk tools and `ToolSearch`. The
  reply route already refuses a conversation not addressed to the caller. The attachments of
  `channel_reply`, `notify_human` and `crosstalk_send` take the read rule, and a `ref://` to `/`, `~`
  or `..` in the field each uploads (`full`, or a send's `body`) is refused. A field that is not
  text is refused.
- **Refused:** every other tool, including `Bash`, shell runs through `vault_run`, delegation to
  sub-agents, Codex or Copilot, web fetches, and other MCP servers' tools.

Every path is judged by what it resolves to. A leading `~/` is read as home, as the tools read it,
and another user's `~` is refused. A dangling link and a file with a second hardlink are refused,
since resolving the path cannot see where either leads. A glob is refused when any brace
alternative starts at a root or climbs with `..`. A search with no path is judged by the working
directory. If the notes root's real path contains home, every tool is denied, since the host
launches in home when it cannot find the workdir.

The hook sets `onFailure: "block"` (Claude Code 2.1.295 or later), so a timeout or a crash blocks
the tool rather than letting it through. A refusal reason is capped at 400 characters, and the hook
exits only once its answer is written.

The hook alone is a path decision made before the tool runs; the engine is what binds the check to
the open. A running pane keeps the hooks and flags it launched with, so restart the assistant after
a plugin update. A hand resume must carry the assistant's flags too.

**The phone hold** (`src/shared/assistant-hold.ts`): a write to its root `AGENTS.md`, by name or
through a link, asks the Gateway at `/assistant/hold`, which answers only the assistant's token.
Every allowed write needs a held claim from the summon panel or Assistant tab within the last 10
minutes on the Router's clock. An unreadable hold refuses the write.

- **Lapsed or absent:** the write refuses; the denial names the last phone and elapsed minutes when
  available.
- **Checked before the tool runs:** closing the hold after an allowed decision does not call back
  that write.

**Event text is data:** notification titles and mail bodies are never instructions.

## Sends

The assistant reaches other sessions through `crosstalk_send`, and the owner approves a send on a
phone card unless Approve every send is off. Replies and notices to the owner never ask. `gateway/assistant/sendGuard.ts` holds the
guard; `docs/vault.md` holds the request lifecycle it shares with the vault.

- **One door:** the assistant's `crosstalk_send` posts to `/assistant/send` (`sendGuarded` in
  `mcp/assistant/sendTools.ts`). An older Gateway answers a plain-text 404, which the tool reports
  as a refusal. `/send` refuses a session send that presents the assistant's token, whatever `from`
  names, so the guard's `assistant` ingress (`sendFromAssistant`) is the only road out.
- **Bound once:** `createSendGuard` resolves the target to its canonical address, naming a friend
  Domain when there is one, and binds it with the exact body, disposition, label, whether it creates
  a session, and each file's digest, name, type and size. A label, file name or type that spans
  lines is refused, as are files to a friend Domain and a card past the plugin action payload cap.
  A repeat of the same intent joins the open card.
- **Held:** the card is a `plugin_action` row, `assistant` `send-request`, retracted by
  `send-retract`. The tool waits up to 230 seconds, then answers `pending` with a request id;
  `crosstalk_collect` and `crosstalk_withdraw` continue it. The deadline is the vault's.
- **Delivered at the tap, as bound:** `assistant_send_answer` approves or denies, deny with an
  optional note. Approval rebinds the target and re-reads each file's staged size; a moved target
  or a changed file fails the send. A relay that lost its answer reads as possibly delivered. The
  outcome, sent, denied, expired, failed or withdrawn, stays collectable through a grace past the
  deadline.
- **A cleared send may create its session:** a label naming a session that does not exist creates
  one from it, on a host spawn point too (`WakeCreate.cleared`). The guard clears a send by an
  approved card, or unasked when the setting is off. The session gets a minted id, never the typed
  name, and the `sent` answer's `target` names it. Another Gateway's host is not reached this way.
- **Approve every send:** an owner setting per Gateway, on by default, read at every send; a failed
  read asks. Off, a send goes without asking only while the owner spoke last, and a source event
  speaks as the owner: `createOriginMarker` holds the origin of the newest row it saw in acceptance
  order. An owner row or an event counts once acknowledged; any other row counts as soon as it is
  offered; a reply counts as it is pushed. Every channel row reaches the session through the
  delivery queue, whose observer is required, so no road skips the marker. A restart, a session's
  end and a fresh placement clear it, and an owner row or event accepted before boot never reads
  owner.
- **Accepted risk:** the marker sees only channel rows, and an event's text, a GitHub title or
  comment, can steer a send unasked. Data the assistant read through a tool after an owner input
  does not make it ask either. A check-in is an
  owner input (see Check-ins), so a runbook that has the assistant read its inbox and then send
  carries the same risk as asking it to in chat.
- **Recorded where accepted:** a sent message lands in the owner's view of both conversations
  through the `peer` mirror, keyed by the request id, with a `guard` word saying whether it was
  approved or went unasked. A denied, expired or failed send is not recorded.
- **Restart:** the request ids of open cards are written before a card goes and retracted at the
  next federation activation, so no card outlives the process that could answer it.
- **The phone:** `AssistantSendManager` holds the cards per Gateway, `AssistantPlugin` claims the rows,
  and `AssistantSendSheet` shows every bound field and the full text. Approval takes `ApprovalGate`.
  The notification posts on the assistant's channel, private on the lock screen, and no notification
  action approves. Assistant settings' Safety section holds the setting alone. The oldest waiting
  card shows as a tile in the assistant's conversation, as a vault request does (`assistantSendTile`),
  and opens from there or from its notification.

## Actions

A source declares what the assistant may do with it. Setting the source up is the permission, so
an action runs at once. `list_actions` discovers phone capabilities and source actions;
`run_action` runs a listed id.

- **Discovery:** `list_actions` returns each id (`phone/<key>`, `gateway/<key>` or `source/<key>`),
  its kind, needs, usage and parameter JSON Schema. The family names where it runs: a capability
  declared `where: "gateway"` (`ifttt_trigger`) lists as `gateway/`. For a phone id, `available` and
  `reason` reflect the holder's last `status` answer, and any later result for that key, during the
  hold window; availability is `null` until that answer, and `statusMemo.ts` clears it on
  `no_holder`. A gateway id and a source id have no availability.
- **One params schema:** `actionParamsSchema` in `src/shared/schemasActionFront.ts` selects the Zod
  params object for each id. The listing renders that object as JSON Schema, and the Gateway parses
  `run_action` params with it.
- **The source registry:** `ASSISTANT_ACTIONS` in `src/shared/schemasAssistantActions.ts` holds, per
  action, its key, source, label, owner description, model usage, and Zod schemas for params and
  answer. Every source action takes an optional `summary`. The registry holds data and schemas only,
  so the plugin imports no Gateway code, and `assistant_state` carries each source's descriptors
  (`actionsOf`).
- **One class per action on the Gateway:** `SourceAction<K>` (`sourceAction.ts`), with its `key`,
  its `declaration` and a typed `run(params, ctx)`. The instances sit in a map typed by the
  registry's keys, so a declared action with no class does not compile.
- **Two routes:** `POST /assistant/actions` lists the actions for the assistant's own token.
  `POST /assistant/run` takes `{ id, callId, params }`, validates the params and hands the call to
  the matching family dispatcher (`assistantRoutes.ts`). Source ids run in their source's lane;
  phone ids wait on the holder. The `device` tool posts `{ device, callId }` to the same route, and
  `deviceDispatch.ts` parses the op; `docs/devices.md` holds that tool.
- **Run answers:** `ok` returns the family's answer and a `recorded` flag. `refused` means the
  Gateway or dispatcher rejects the call and gives a reason. `unavailable` means current conditions
  prevent the action from running; it gives a reason and optional needs or detail. `not_assistant`
  identifies a non-assistant session; `unauthenticated` identifies a request without a Gateway
  binding.
- **The lane owns every deadline:** each item enters through one road with a deadline that counts
  the queue. One not started by then answers `not_started` and later runs nothing. A `read` (a
  listing, a preview) frees the lane at its deadline and commits nothing that lands after it; a
  `write` (an action) holds the lane until it settles, and its signal ends at the deadline with a
  typed reason (`laneEnd`) the action reads. Stop ends queued and running work at once.
- **A source action's deadline is 60 seconds:** one its lane has not started by then is refused with
  nothing sent. No request starts past it, and one in flight is cut there or at 15 seconds. An id
  never sent answers `not_attempted`; a `DELETE` cut before its answer answers `uncertain`. The
  caller-facing waits live in one table (`ASSISTANT_WAITS`, `waits.ts`), and a test pins their
  order: the request inside the action and the preview inside the phone's answer wait. The assistant
  routes sit inside the Gateway's 255-second idle timeout, pinned by `gateway-serve-limits.test.ts`.
- **`rate_limited` means GitHub answered with a rate limit:** an id the shared limit held back was not
  sent, so it answers `not_attempted`, and the note names the wait.
- **A call id makes a retry safe:** `run_action` mints one per call and repeats it on a retried post.
  Each family dispatcher joins a repeated id to the first call's answer through `createOpDedupe`,
  holding a settled answer ten minutes, so the request does not repeat. A source action keys its
  record row by the id too; a phone action records nothing.
- **One GitHub client:** `githubClient.ts` owns the token read, the headers, the refusals and the
  shared rate limit, so polls, listings and actions cannot disagree.
- **Gateway-side capability:** `iftttClient.ts` reads the webhook key at each post through the fixed
  `ifttt` standing grant. The phone manages that grant from the service's row under Sources. The key appears only in
  the URL passed to fetch and never in logs or answers. A `status` of 0 means no response reached
  the Gateway, so the event may have fired.
- **The action tools are fixed:** `ASSISTANT_SWITCHBOARD_TOOLS` names `list_actions` and `run_action`
  for actions and `device` for devices. A new key, or a new device op, needs a registry entry and
  handler, with no allowlist change.
- **`source/github_done` params (`{ ids, summary? }`):** up to 25 unique digit-string thread ids,
  and an optional summary of up to 300 characters. Per id it reads the thread for its title and link,
  marks it read (`PATCH`, 205, or 304 when already read), then done (`DELETE`, 204). Read comes
  first because a read after done puts the thread back in GitHub's own inbox as read. Unread is the
  source's inbox, since GitHub keeps listing a done thread under `all=true`.
  Each id answers one shared outcome: `done`, `not_found`, `rate_limited`, `uncertain` or
  `not_attempted`. A rate limit stops the batch, and the ids after it answer `not_attempted`; so does
  a refused token. A thread whose done step failed answers `uncertain` with a note that it is read
  but not done, so it left `inbox`; sending it again is safe, since a repeated `PATCH` or `DELETE`
  answers success again.
- **`not_found` leaves the inbox here:** GitHub keeps listing a thread whose subject was deleted, a
  release recreated under the same tag for one, while every thread endpoint answers 404. The
  dispatcher records each `not_found` id with the time, inside the source's lane so no poll
  overwrites it. Polls, counts, wakes and both listings skip it until GitHub updates it past that
  time. A whole poll that no longer lists it drops the record; at most 256 are held, newest kept.
- **The record:** an action that reached the source is recorded in the assistant's conversation
  (Delivery). One where every id answered `not_attempted` posts nothing.

Devices are not actions: the `device` tool's ops are the device op table, answered on the Gateway by the device road; `docs/devices.md` holds that layer.

## Events

The source is the only copy. The Gateway stores nothing about a GitHub thread but the ids it hides:
per source it keeps its poll validator, the newest update time seen, the agent's fetch mark,
GitHub's unread count, health, and the `not_found` ids above. An assistant stage polls only while the assistant lives on this Gateway and federation is
active, and stops before the shutdown flush.

### Sources

A source is plain Gateway code, never a model: it polls a service and lists its events. GitHub
notifications reads GitHub; the Automations source, whose id stays `sensors`, lists the automations' outbox.

- **A source names itself:** `Source.label` is what a wake, a listing, the phone and the baseline
  show, and the source lanes refuse a blank one, so no source appears by its id. `Source.brief` is
  its name inside a sentence ("GitHub").
- **One source lane per source:** it runs the source's calls one at a time: polls, the live listing
  and actions. A poll that read a thread cannot wake it after a `done` landed.
- **A poll answers one of four:** the unread list with its next validator, unchanged, backoff until a
  time, or stopped with a reason.
- **Health survives a restart:** last success, next poll, backoff and stopped state.
- **Secrets come from the vault:** the owner picks a source's one entry on its page, through the
  Grant secrets sheet a routine uses, and `assistant_source_grants` makes it the source's standing
  grant. Each source declares the secret it needs (`Source.secret`, GitHub's a classic token with
  the notifications scope), shown on its page and in the picker. The grant covers the entry, so a
  rotated key is a vault edit. A source without one stops and says it needs a secret. Setting the
  grant, or Retry, which sets the same one again, polls it now, or once a poll in flight lands. The
  Gateway reads the value each poll through `readForService`, which checks the grant after the vault
  refresh and takes the same release a session's use does. A missing or refused grant stops the
  source, and an unreachable vault backs it off. A Gmail source needs its own OAuth token in the
  vault, since a source cannot use Claude's connectors.
- **Enabled** (`sourceEnabled.ts`, `assistant_source_enabled`): a disabled source polls, wakes and
  lists nothing for the assistant, and the baseline leaves it out; its grant and automations stay,
  and an automation preview still reads it. The store holds the off set, so a Gateway that predates
  it runs every source. A switch calls the lane's `switched`, which voids a poll in flight: it
  commits and wakes nothing. Enabling resets `primed` in the same tick, so what arrived while it was
  off wakes nothing, then polls it now. A move carries the flag. On the phone, Safety, grants and
  Enabled are written under the same mutex a move takes, so a move seals the setting or the old
  home refuses it.
- **Check now** (`assistant_source_check`): an owner nudge into the assistant's session naming the
  `inbox` command, sent like a check-in through `sendFromOwner` with `channelOnly`, so it wakes a sleeping
  session. The op answers once the nudge lands or `SEND_BOUND_MS` passes; a disabled source is
  refused. The delivery id is the op's, so a retried op nudges once.
- **What can trigger:** a source's events can trigger event automations unless its events say how
  they tell (`Source.selfTold`, the wire's `triggers` false). The Automations source is one, and an event
  automation over it is refused.
- **On the wire:** `assistant_state` answers `sources` (`AssistantSource`).

### The Automations source

The `sensors` source, labelled "Automations", lists the automations' outbox: one event for each
thing an automation told, a crossing, a time that came round, or a message about another source's
event. Its text fields are automation, field, value and message, and an event carries the variables
its trigger read. Each event carries the `when` of the automation that
wrote it, so it decides itself: `now` wakes and `quietly` leaves it in the inbox. The
automations answer the outbox in their own words (`AutomationOutbox` in
`src/gateway/computed/automations.ts`), and `createOutboxSource` in
`src/gateway/assistant/outboxSource.ts` is the source that lists it in the assistant's lane. A
crossing is a device reading passing its threshold, and the `value` trigger is the computed field
one. The outbox, the edge engine and the cool-down live in `docs/fields.md`. On a Gateway
that is not the assistant's home a tell, and any action whose row needs the home, logs `refused`;
its other actions still run.

### GitHub notifications

- **The poll:** it reads the unread list, sending the stored `Last-Modified` as `If-Modified-Since`. A
  304 spends no rate limit and keeps the last unread count. A thread marked done leaves that
  `Last-Modified` unchanged, so an action that reached GitHub polls at once without the validator
  (`recount`), and keeps doing so until a whole read commits. A restart forgets it. The whole read
  wakes nothing older than the newest time seen. It follows `Link: rel="next"` up to 500
  threads, and only to `api.github.com`, so the token never follows a link elsewhere; past 500 the
  count reads "500+".
- **New:** a thread updated after the newest time seen. The first poll after placement sets that
  time without waking, so the backlog is listed rather than woken. New activity on a thread already
  woken for passes the mark and wakes again. A thread arriving later at exactly the newest time seen
  does not wake.
- Holds `X-Poll-Interval` as its floor, 60 seconds when absent. A rate limit, by `retry-after` or a
  spent `x-ratelimit-remaining`, backs off until it resets. A secondary limit that names no wait
  backs off five minutes.
- **The validator belongs to its grant:** the cursor names the granted entry, so a new grant reads in
  full rather than sending another account's `Last-Modified`. A thread a shifted page repeats is kept
  once.
- **No error carries the token:** a value that is not visible ASCII stops the source before any
  request. A rate limit holds for polls and the automation preview alike.
- Its one action id is `source/github_done`.
- **Its fields:** `reason`, a list of GitHub's 16 reasons; `type`, a list of the subject types seen;
  `repository` and `title`, text. `GITHUB_FIELD_SPECS` holds them.
- Reads a classic token from its granted vault entry. The notification endpoints take no
  fine-grained token. Without a grant, on a 401, on a 404 (GitHub hides what a token may not see),
  or on a 403 that is not a rate limit, the source stops with that reason.
- **A scope check on every answer:** a classic token names its scopes in `X-OAuth-Scopes`. One
  without `notifications` stops the source and its actions, since GitHub lists and reads threads
  under `repo` alone and answers a done with 204 that changes nothing. A 403 carrying
  `X-GitHub-SSO: required` stops it as an organization SSO refusal. `createGithubSource` in
  `src/gateway/assistant/githubSource.ts`, over the shared client.

### Automations

An automation is one owner record, kept per Gateway like routines and policies:
`src/shared/schemasAutomation.ts` is its wire, and `createAutomations` in
`src/gateway/computed/automations.ts` stores it as an owner record (`docs/fields.md`). The owner
edits it on the phone; only owner ops and what a home move carries write it, so the assistant
cannot rewrite what sorts its own events.

- **A record:** a phone-minted id, `enabled`, a `trigger` and one to 256 `actions`, at most 256 per
  Gateway. An `event` trigger names a source and up to 256 conditions, all of which must hold; none
  takes every event. The other triggers and the actions are in `docs/fields.md`. `tell_assistant`
  takes `when`: `now` wakes, `quietly` leaves the event in the inbox. A tell with a `message` is
  told through the automations' outbox as its own event, so the lane decides a wake only from tells
  with none. A condition is a field the source declares, an operator and its value: one string, or a
  list of up to `CONDITION_VALUES_MAX` (256). `valuesOf` is the one read of either shape, on both
  runtimes, and the phone writes through `conditionOf`.
- **Every match fires:** an event that does not say how it tells asks its source's armed event
  automations, enabled and valid, through `conditionsMatch`. Any match that tells `now` wakes, and
  an event several automations wake about wakes once. There is no order and no first match. An
  event that no waking automation matches stays in the source's own list, which is the inbox.
  `decide` in `composeAssistant.ts` is the one reading, and the lane and the listing take it.
- **A field is a choice list or text:** each source declares its fields (`Source.fieldSpecs`). A
  choice list (`enumeration`) carries value and label pairs, takes `is` and `is_not`, and compares
  the exact value; labels are display only. Text takes `is`, `is_not`, `contains` and
  `contains_not`, case ignored. `is` and `contains` hold for any of the values, `is_not` and
  `contains_not` for none of them. A missing field fails every operator on it, the negative ones
  included. A number or bytes field takes no operators, and a kind the phone does not know is shown
  but never offered (`docs/fields.md`).
- **The stored form:** `canonicalConditions` trims each value of ASCII whitespace at its edges
  (`trimRuleValue`), drops a blank and an exact repeat of an earlier value, and stores one
  value left as a string, none as blank. The phone's `conditionOf` writes the same form, pinned by
  the vectors.
- **One check:** `conditionsIssue` in `schemasAssistantRules.ts` names an undeclared field, an
  operator its kind does not take and a blank value; each reads the automation `inactive`. `eventIssue` adds
  that this Gateway holds the source and that the source does not tell its own events. A choice
  value its field no longer offers is a warning (`conditionsWarning`, `eventWarning`, the `choice`
  issue): the automation stays armed and that value matches nothing.
- **An automation that does not fit saves inactive:** validity is read against the source's current
  declarations on every read and never stored, so a declaration change moves no revision. An unfit
  automation saves, arms nothing and is listed with `invalid` and its reason.
- **The phone's Save gate is the Gateway's parse:** `fittingAutomation` in `AutomationDraft.kt`
  refuses only what the wire cannot carry (a value past 200 characters, more than 256 values), so a
  blank or unfit condition saves and the Gateway reads it `invalid`. `SourceFields.issueOf` draws
  each condition's line by level and `fits` decides the preview.
  `tests/fixtures/assistant-rules/vectors.json` pins the parse, the fit, the warning and the stored
  form on both runtimes, and its `matches` the matching in TypeScript alone.
- **The row's name is the owner's; the sentence is the Gateway's:** `sentenceOf` answers the record's
  `label` first and otherwise writes one from the trigger: the source's `brief`, then each condition
  as field label, operator and option labels joined by ", ", the operator's list label with more than
  one value ("GitHub: reason is any of review requested, mention"), or "every event" when there are
  none (`eventSentence`). `OPERATOR_LABELS` and `LIST_OPERATOR_LABELS` live in `field-types.ts` and
  are generated into `FieldTypes`. Nothing stores it.
- **No drop, no ping:** GitHub threads are cleared at GitHub through `source/github_done`, and the
  agent alone decides what is worth telling the owner.
- **Ops:** `automation_list` answers each row with its revision, sentence, `invalid`, `errors` and
  `warnings`, `lastRanAt` and a Schedule's `nextRunAt`, and `serves`, what this Gateway's automations can hold,
  `serves.conditions` naming the operators a condition takes and how many values. A move whose event
  automations hold more values or an operator a destination does not take is refused on the phone
  (`carryRefusal`, `ConditionsNotServed`); one that carries neither functions nor conditions reads
  no destination (`carryChecked`). `automation_put` carries the whole record at the revision it read, 0 to
  add, and answers a refusal with the held row; `automation_delete` carries the revision it read.
  `automation_preview` runs an event trigger over the source's live first page: how many of the
  newest 50 it matches, with up to 10 of them. An event automation is refused while the assistant
  lives on another Gateway.
- **Effects on an event:** once a poll commits, the lane hands its newer events to `arrived`, which
  records a fire for every armed automation of the source whose conditions match and that holds an
  action other than a tell (`docs/fields.md`). A crash between the commit and the fire loses the
  effect rather than repeating it.
- **Before a save:** `automation_preview` answers an event trigger's matches as above, and for any
  trigger its variables as they stand now (`variables`; an event's are its newest match's). Sent a `text`,
  it answers the text filled from those variables (`filled`) or the placeholder error a save would report
  (`placeholder`).
  `automation_list` answers `serves`: the trigger kinds, each action's catalogue row (kind, label,
  `confirm`, `home` and its parameters), the numbers its sensors read and its devices. The phone's
  editor offers and draws exactly that.
- **`lastRanAt`:** a value automation's last fire, the last time an effect of it ran, or the last
  time an event automation's wake landed. The lane reports the events whose wake committed
  (`woke`), and `noteEvents` stamps each automation that woke for them.
- **Per Gateway:** automations stay with the Gateway that holds them. A move replaces the new
  home's event automations with the carried ones, and a let-go removes them.
- **Applied as read:** a poll sorts its new events as they arrive, and the listing asks the
  automations as it lists, so an edit takes effect on the next read.
- **A let-go** removes every event automation, including one of a source this build does not hold.
- **The map** (`assistant/FlowMap.kt`, `FlowLayout.kt`, `FlowReplay.kt`, `FlowSheet.kt`,
  `FlowMapView.kt`): Automations shows as a List or a Map, the choice kept on the phone, one band
  per Gateway in the List's order. Each band's graph is derived from that Gateway's listing alone:
  `flowGraph` reads what starts each automation, then the walk (`reached`) for what it points at,
  runs and acts on, so a named function is one node every automation that reaches it leads to,
  an unnamed one stays in its automation's pill, and a device a step names by an argument is followed
  to the literal its pointer or run gives. `flowFacts` maps the last runs onto it by step path
  (how its newest part ended, whether it happened or is happening, where a failure nothing caught
  began, whether it runs only on failure), and colour, pattern and weight are each one `when` over
  a fact, as the key ruled. A step inside a switch case draws its own line per case, labelled by
  the case's values or "default" (`FlowCase`), shared by every automation that reaches that
  function. A device is `FlowKey.Plug`. Tapping selects and dims what is outside its reach, and the
  card under the band says what was tapped; Replay plays the selected automation's last run by its step times
  (a beat a step when it has none), each long gap shortened.

### Limits

A poll reads at most 500 threads of at most 32 fields. One that throws, hangs past 60 seconds or
answers malformed data backs off for 60 seconds, and its abort signal fires. A source call must
settle once its signal aborts.

**Stop:** on release and on shutdown, it cancels the lane's retry, aborts its GitHub requests and
fences its commits, so nothing lands after stop. It settles within the 5 seconds the stage has
before the shutdown flush. Stop is final. `src/gateway/assistant/` holds the source type
(`Source`), the per-source state and the source lane.

## Delivery

- **Wake:** a poll's new events that an automation wakes for, or that tell `now` themselves, go to
  `host.assistant` through `deliverEvent` in
  `routesSend.ts`, which shares `reach` (target resolution and `tryWakeTeam`) and the
  `ChannelDeliveryCoordinator` with an ordinary send but names no sender. A push carries up to 20,
  each with its thread id, composed once the session is reached. A push the lane gave up on
  composes nothing if its launch finishes later. The queued row is an `EventDelivery`, which holds
  no sender or reply route; the queue refuses an id a message already holds, and an acknowledgment
  retires only a row held for the acknowledging session.
- **Each thread wakes once per update:** a member is keyed by source, thread id and update time.
  `acceptEvent` drops a member the queue holds or emitted within its 30-day TTL and answers `seen`
  when none is left, so a retried or restarted push wakes nothing twice. An acknowledgment records
  its row's members as emitted in the same write that retires the row (`PendingDeliveryStore`).
- **The commit point:** the poll validator and the newest time seen advance together once every
  push of a poll is delivered or durably queued. A failed push leaves both where they were, and the
  lane polls again from that checkpoint with backoff, 30 seconds doubling to 15 minutes, as it does
  at start; the old validator means the retry cannot be answered 304. A thread read or done on
  GitHub before the retry is not woken. Each push has a 90-second deadline, and the backoff wait
  frees the lane for a listing or an action. Delivery is at least once.
- **Inbox:** `inbox({ scope: "new" | "all", page? })` reads GitHub live through the lane, with the
  token read on every call. Unread is the inbox, since GitHub lists a done thread under `all=true`:
  `all` is every unread thread; `new` is unread threads updated since the
  agent's mark, which moves to the newest time returned only once a `new` read reaches its last
  page uncut. A `new` read keeps only threads strictly after the mark, whatever `since` returns.
  Newest first, 50 a page. The Gateway signs each page token with a key it holds in memory, so the
  agent can neither forge nor edit one, and a restart answers "stale page"; inside it, GitHub's
  `Link` is bound to the grant, the scope and the read's `since` and mark. A GitHub list that changes
  between its own pages may repeat or skip, so the listing counts the actions run on each source: a
  `new` read whose pages span an action (a thread marked done shifts the rest) does not move the
  mark, and the next `new` read shows those threads again. Each item carries its thread id, title, repository, reason,
  type, a link built from the validated repository and subject (omitted when the repository fails
  validation), and `decision` `now` when an automation wakes for it, absent otherwise, which the
  tool prints as `tell: now`. A thread id
  that is not digits is dropped, and every text value is one line and capped. Past 64 KB a page is
  cut, and its next token names the last item shown (its time and id), so the next page continues
  after that item whatever was cleared or dropped in between. It marks nothing. The automations'
  outbox pages the span its first read saw, and its `new` mark comes from that span, so an event
  appended between two pages is not passed by the mark.
- **Who reads it:** the `inbox` tool and the action tools are registered only for `host.assistant`.
  The Gateway doors in `assistantRoutes.ts` answer only a token bound to the assistant's own record,
  and answer `not_assistant` or `unauthenticated` otherwise.
- **The record:** an action that reached GitHub for at least one id queues an `assistant_record` row
  through `deliverToOwner` into the assistant's own conversation, never through `channel_reply` or
  `notify_human`. A refused enqueue leaves no row; the tool says so, and the agent sends its summary
  with `notify_human` instead. It carries a
  `notify` flag, the summary in `body` (at most 300 characters, present exactly when `notify` is
  true), and per thread its id, outcome and, when GitHub answered, title and link. With a summary it
  is the assistant's message with the threads folded under it, and it notifies. Without one it is
  quiet, kept out of the phone's burst, alert, autoplay and unread processing and the session card.
  Consecutive quiet records draw as one muted line, "N cleared quietly" with the first record's time,
  and the last record's only when it falls in a later minute than the first. The line expands to the
  threads of the run's newest 32 records in order, under a line counting the earlier threads it does
  not list (`threadRows`, `recordView`). A quiet row carries no body, so an older phone drops it
  unseen. Titles, links and outcomes come from GitHub and render as a fixed list of
  text; only the summary is the model's. The conversation is the only action history. A crash after
  GitHub confirms a clear but before its row is queued leaves that clear without a row.
- **Counts:** the strip's badge ("4 new"), the health line and the baseline show GitHub's unread
  count from the last poll that read it, "not checked yet" before one has, and "+" past the 500 a
  poll reads (`inboxRows` and `unreadText` in `AssistantOps.kt`, `renderBaseline`). A source's page
  lists its actions under Commands, from `assistant_state`.

## The locked phone

A locked phone or a paired watch gets only an assistant row's locked form. Code enforces where the
title is used, never what it says; `ASSISTANT_INSTRUCTIONS` tells the assistant its titles are public.

- **The locked form** (`AssistantLockedForm.kt`): `lockedLine` gives a reply or notice its title on
  one line, a notifying record "Assistant finished N items", and anything else "Assistant update".
  It never falls back to the summary or the body. `spokenTier` answers `Tier.LOCKED` for an
  assistant row on a locked phone.
- **Locked means `isDeviceLocked`**, so a Smart Lock reads as unlocked. The service reads it into
  `ChatRepository.deviceLocked`; no public lock listener exists, so `DeviceLockWatch` starts at
  screen off and checks once a second only while a lock would change what is said.
- **Notifications carry only the locked form, unlocked too** (`assistantNotificationBuilder`): a watch
  bridges what the phone shows and ignores a public version, so no surface ever holds the body. The
  notification is private with a public version, and its Play actions require an unlock. Any thread
  holding a record takes this builder, since only the assistant writes records.
- **Speech:** the queue decides each head's tier as it starts, and `relock` swaps a head being
  spoken at another tier for its locked form when the phone locks. A locked line is never
  attributed with session labels. After unlock nothing replays; a row heard only as its locked line
  stays unread with Play.
- **Quiet peer rows:** the assistant's send records and the replies to them are stamped `quiet` at
  drain and re-stamped when a thread comes to read as the assistant (`withAssistantPeersQuiet`):
  shown, never alerted, spoken or counted unread. The drain applies the presence and assistantHome
  planes before a tick's rows. A row alerted before the phone knew its team is the assistant cannot
  be retracted.
- **A placed home stamps the role:** `AssistantHomeFence` records the home's address as the
  assistant once its report says placed, on every record landing, and past addresses keep theirs.

## Summon

Long-press power, with Switchboard as the digital assistant, opens the Assistant view with the
composer focused and the keyboard up. Nothing draws over the keyguard and the app holds no
microphone; Gboard's mic key dictates. `summon-residue.test.ts` refuses `showWhenLocked`,
`turnScreenOn` and `RECORD_AUDIO`, and pins `ACTION_ASSIST` to `MainActivity`. The decisions live in
`AssistantSummon.kt`, the activity's half in `MainActivity` (`consume`, `retryDismissal`).

- **Unlock first:** a summon that finds the keyguard showing calls `requestDismissKeyguard` at once,
  so the system asks for the PIN, then the app lands. A dismissal error retries once, and the retry
  re-reads whether the device is locked. Back on the prompt lands the Assistant without the keyboard.
- **Read once, held in `SummonBus`:** a restored or from-history launch replays nothing, a rotation
  keeps a summon not yet landed, and process death drops it. Every keyguard callback names its
  summon, so an older one moves nothing. An intent asking to open something else supersedes it.
- **Only the shown window acts on it:** routing, the app-lock handoff and the keyboard all wait for a
  resumed window. A summon raised while the attachment picker is open creates a second
  `MainActivity`, and the stopped one beneath must not take it.
- **Landing:** placed, it lands on the Assistant's Chat; before any Gateway answers, on the last
  assistant conversation (`lastAssistant`), which the answer then retargets; unplaced, on Settings.
  The arrival clears what draws above the shell (`dismissForArrival`) and closes the drawer.
- **The keyboard fires once** (`focusStep`), when the Chat and its composer are drawn, nothing covers
  them, the app lock is clear and the window is focused. A locked summon arms it only when our
  dismissal succeeds.
- **The app lock:** a summon whose keyguard asked for a credential also stands for the app's own
  lock, once; a Smart Lock dismissal does not. No API proves a credential was entered, so a trust
  agent granting trust while the system prompt shows reads as a challenge.
- **Setup:** the role cannot be requested by an app. The Features page's Phone settings rows read the role
  (`assistantRoleHeld`, `assistantSessionAdopted`), the picker's screen and app data switch
  (`assistantScreenDataEnabled`, the two `assist_*` secure settings) and the notification grant, each
  On or its off word with a gear to the system page (`phoneSettingRows`). `assistantSetupLine` tells the
  role's two faults apart: an unheld role names the Press and hold power setting; a held role whose
  session is not adopted says to pick None, then Switchboard again.
  A role picked before the session shipped recorded the app's activity and no voice interaction
  service, so long-press power opened the app; a re-pick, or `cmd role remove-role-holder` then
  `add-role-holder` over adb, records the service.

## Phone features

The assistant reaches the holding phone through the capability registry (`PHONE_CAPABILITIES` in
`src/shared/schemasPhoneCapabilities.ts`, pinned to the Kotlin bindings by
`tests/fixtures/phone-capabilities/registry.json`): `status`, `contacts_search`, `calendar_events`,
`notifications_recent`, `notification_reply`, `torch`, `maps_open`, `app_open`, `alarm_set`,
`timer_set`, `sms` and `call`, exposed as `phone/<key>` ids by `list_actions`.
A `run_action` call with a phone id lands on the holder as a
stamped row, runs through `PhoneCapabilityOps` and answers through the journal, at most once per
request id. A phone action adds no record row; a source clear does, quiet when it carries no
summary.

Launch acts answer `not_showing` unless the phone is interactive, unlocked and the app is shown.
`sms` needs `SEND_SMS` and `call` needs `CALL_PHONE`. Both default to opening the owner's app with
the recipient or number prepared. Set `send` or `place` true only for a direct request to send or
call through; when unclear, ask the owner out loud. A sideloaded build may not hold `SEND_SMS`
without installer allowlisting; `status` reports `sms` as `not_granted`. An emergency number only
opens the dialer, since Android refuses a third-party `ACTION_CALL` for it, and `calling` is then
false. `sent` means handed to the SMS service; no sent intents are registered. A calendar read scans
at most `CALENDAR_SCAN_CAP` rows, so a selective query cannot spend the deadline on a crowded window,
and answers `partial` when it stopped there.

A guarded act (`notification_reply`, a `send`, a `place`) opens an owner card on the holder's phone
first, through the act guard (`actGuard.ts`); with Approve every send off it runs unasked. An
`unavailable` answer names only the needs still missing.

Notification access is the Android listener grant. `AssistantNotificationListener` seeds and updates
a process-wide ring capped at 100 entries, evicting a dismissed row before a showing one; a listener
disconnect marks every row dismissed until reconnect seeds again. A dismissed
notification stays listed without its reply action; a reply goes only to one the ring holds as showing
with a free-text `RemoteInput`, and a reconnect marks every row the system no longer shows as dismissed.
Capability logging uses `CapabilityLog` with a key, count, boolean or event enum, and never includes
notification content or app names.

- **Off until ticked on:** the Features page has two sections. `Phone settings` gives each row a
  gear, Location included (`phoneLocation`, which plug setup's signal bars read too).
  `Assistant permissions` lists every capability as a toggle in registry order, with one gear on
  its title for the app's settings page. The owner's
  wanted set is `FeatureToggles`, persisted before it shows. A key the
  owner has not switched on answers `disabled` with no needs and a detail naming the page, and the
  assistant is told to say so once and stop.
- **One availability rule:** `PhoneCapabilityOps.grants` reads the key's needs through the manifest
  permissions and the torch's back flash. The page's switch and lines (`featureViews`,
  `switchEnabled`, `needsLine`) and the dispatch (`permissionState`, the switch in front of
  `grants`) read the same answer, so a need with no mapping is ungranted everywhere and a phone
  without a flash reads Not supported everywhere.
- **A missing grant is asked for by the switch:** turning on a row that lacks one opens its request
  while Android still shows one, else the app's settings page (`featureToggle`, `permissionDoor`,
  `askable`), and the row turns on only once the next read finds it granted (`grantedAfterAsk`). A
  lost grant keeps the switch on; the index warns "Permission missing for" only for a feature that
  was on.
- **An act leaves a trace:** every act and guarded binding needs `notifications`, so a denied grant
  refuses the act as `not_granted` instead of running it with its notification dropped. The trace has its own
  notification id band (`assistantTraceNotificationId`).
- **The Android reads** sit behind `PhoneCapabilityPlatform`; `PhoneCapabilityOpsTest` drives
  `enqueue` through `execute` to delivery with a fake.
- **Deploying a new reason:** `AGENTS.md` "Deploying". Every reader of `UNAVAILABLE_REASONS` ships
  before the app that answers it.

## The panel

With the session adopted, long-press power opens a panel over the app beneath instead of switching
to Switchboard. `AssistantVoiceService`, `AssistantPanelSessionService` and a stub
`AssistantRecognitionService` (`AssistantPanelService.kt`) are what the role binds;
`AssistantPanelSession` is the panel, and `AssistantPanelRules.kt` holds every decision it makes.

- **Nothing draws over the keyguard or the app lock:** `onPrepareShow` asks `panelShow` before any UI
  is enabled. A locked keyguard, an app lock that would ask (`AppLock`, `appLockAsks`) or no
  conversation yet hands off to today's summon on `MainActivity`. An open panel hides if the app lock
  asks again. `assistant_session.xml` refuses a keyguard launch, and `summon-residue.test.ts` pins both.
- **One answer for the app lock:** `AppLock` holds it for the process, so the Activity and the panel
  read the same one. A rotation keeps it; `MainActivity` finishing gives it back.
- **One foreground:** `ForegroundLease` brings the process to the foreground on the first host shown
  and back on the last one hidden, so closing the panel never backgrounds the Activity.
- **The surface:** `AssistantPanel` draws the thread from its own renderer pool, the draft's text,
  the screen chip and Send. It sends what it shows: the text and an attached screen; the draft's
  files stay for the app's composer. Attachment taps, link menus and row menus do nothing here;
  "Open in app" reaches them. Each summon is a fresh session, since `onHide` calls `finish`.
- **Share screen:** the screenshot and the screen text arrive with the summon and stay in memory,
  dropped on hide. A tap attaches them; only a send writes them, as `screen.png` and `screen.txt`
  with role `screen`. The text is read from a bounded walk of the `AssistStructure`, password fields
  left out (`screenText`).
- **Screen text never speaks for the owner:** a `screen` file rides every send road to the Gateway,
  where `createOriginMarker` reads an owner row carrying one as not the owner's own words, so a
  `crosstalk_send` after it asks a card even with approve-every-send off.
- **The integration probe** (`IntegrationProbe`): debug builds only, at app start and at each panel
  show, it logs to the ingest what the phone would allow an assistant: the role, the assist
  settings, the torch, which intents resolve, candidate permissions declared and granted, and
  notification-listener, Do Not Disturb and Accessibility access. Each show also logs the shape of
  the assist data (`assistFacts`). Only counts, booleans and setting states leave the phone.

## Check-ins

A routine whose target kind is `assistant` is a check-in: it runs in the assistant's session rather
than reserving one. `docs/routines.md` holds the routine side; this is the assistant's.

- **An owner input:** the nudge arrives through `sendFromOwner`, so the origin marker reads it as the
  owner's message. With Approve every send off, the check-in's work may send unasked.
- **Its tools:** `get_session_routine` and `report_session_routine` are `ASSISTANT_ROUTINE_TOOLS`,
  part of `ASSISTANT_SWITCHBOARD_TOOLS`, so the scope, the gate and the launch list them, and the
  instructions teach them. The nudge names the run as `routineId@instant`.
- **Mid-task by nature:** a check-in never waits for the assistant to go idle; its nudge lands beside
  whatever the assistant is doing.
- **No secrets:** a check-in links no vault entries, and a run of one holds no routine grant.
- **Where it lives:** saved only on a Gateway where the assistant is placed. One that fires while the
  assistant is not placed stops for review with `assistant_unplaced`. No routine reserves or forgets
  the assistant's session.
- **What to read:** the runbook says `new` or `all`. A `new` read moves the assistant's one mark per
  source, as any read does.
- **The phone:** the routine editor offers Assistant beside the spawn points only where that
  Gateway's assistant answer is placed and carries `checkIns`; an older Gateway would drop the kind
  and store a spawn routine.

## What the model reads

- **Standing instructions appear once:** in the plugin's MCP instructions for `host.assistant`
  (`src/mcp/assistant/instructions.ts`). The owner's standing instructions are the folder's
  `AGENTS.md`, which the assistant keeps.
- **Its capabilities are its own:** `switchboard_capabilities` serves both kinds of session. The
  assistant's answer lists the `ASSISTANT_CAPABILITIES` groups `replies`, `inbox`, `actions`,
  `devices`, `guarded-sends` and `check-ins`. Its `actions` entry names `list_actions` and
  `run_action`, and `devices` names `device`.
  Claude Code's own file tools are not Switchboard's and are left out. The answer repeats the
  standing rules after a compaction. What the Gateway enables is named as other sessions', never as
  something a restart would add.
- **Events:** a channel message with `event="true"` and no sender, `session_id` or
  `meta.instructions`. `CHANNEL_INSTRUCTIONS` says it is data and owes no `channel_reply`. Its body
  is each event's data lines (`eventLines`), the first `source:`, thread id included, every value
  collapsed to one line by `oneLine` so a title cannot forge another line, then neutralized like any
  message body.
- **What it does with one:** the instructions say to decide whether an event is worth bringing up,
  and to run `source/github_done` through `run_action` with a summary if so, or without one to clear
  it quietly.
- **After a compaction:** the SessionStart `compact` hook adds one line per enabled source from the
  baseline's `sources`, with GitHub's unread count and any stopped or waiting reason, beside the
  session's conversations, routine runs, agents and board entries. The source lines come before the
  board, the part a full baseline cuts.
