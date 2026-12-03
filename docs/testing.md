# Testing

How the wire is tested: one composed federation in a vitest process, two minted fixture corpora,
and two Bun smoke gates.

## Gates

| Command | Proves |
|---|---|
| `bun run lint` | Biome and `tsc` |
| `bun run test` | Vitest under Node, including the harness scenarios and both fixture replays |
| `bun run check:fixtures` | Regenerating the TS wire fixtures changes no byte. Every committed fixture and manifest entry on both sides parses under the schema |
| `./scripts/kotlin-gate.sh` | Kotlin import guard, `Protocol.kt` regenerated unchanged, Kotlin fixtures regenerated unchanged, the unit tests, the emulator source set's compile |
| `bun run check:pinning` | The shipping runtime pins the Router certificate |
| `bun run check:boot` | The real entry points boot under Bun and answer one console op |

## The fixture world

`tests/fixtures/identity/set.json`, minted once by `scripts/gen-identity-set.ts` through
`mintIdentitySet`: the Router identity, the Domain and its owner, the gateway and console
identities with their admissions, the three bearer tokens, and the epoch 1 content key. Everything
below reads this one file; the harness mints further sets with the same function for its friend
Domains.
`src/shared/fixture-identity.ts` names its signing keys; `main-federation` and `composeGateway`
refuse them unless `ALLOW_FIXTURE_IDENTITY=1`, which only the harness and the boot smoke set.
Re-minting the set invalidates every derived fixture.

Each runtime builds one `FixtureWorld` from the identity set. It asserts that the content key is
derived from the Domain owner and that both admissions verify, and assembles the values its
participants have: TS the gateway boot and content key store, Kotlin the phone boot and client.
`FixtureDraws` gives each case one counter. Draws are the first N bytes of
`sha256("<producer>:<composer>:<case>:<n>")`, recorded in `inputs.draws` by index. `WireSealed`
blocks on both producers (`phone.sealed` on TS fixtures, `sealed` on Kotlin ones) declare every
envelope path, its AAD kind, and the plaintext, JSON subset, or decode class the other runtime
checks; each reader scans its frame for undeclared envelopes.

## The harness

`src/testing/federationHarness.ts` composes a real `RouterServer` on port 0 and a real gateway
graph through `composeGateway`, joined by the real pinned client over loopback. The host daemon
and the sessions are fake sockets at the gateway's own WebSocket handlers (`fakeHost.ts`,
`fakeSession.ts`); two phones, `phone` and `phone2`, are TypeScript drivers on `RouterServer.handle`
(`phoneDriver.ts`), and `consoleSocket.ts` opens a console socket against the Router's TLS listener
when a test needs one.
`restartGateway` recomposes over the retained directories. `restartHost`
reconnects the daemon, and with `newDaemon` as a fresh process. The harness reaches no network unless a scenario hands
`startFederationHarness` a `fetch`, which the Gateway then uses for its outbound requests (an IFTTT post): `assistantSources` replaces the built-in sources with a scenario's own.

`src/testing/fakeKasaPlug.ts` is a Kasa plug on a loopback TCP port speaking the XOR protocol, with a behaviour per request: `hold` applies the command and withholds only the reply, and one `waitForHeldReply` takes one hold; `disconnect`, `error` with an `err_code`, `differentMac`, `changeMacAfter` and `changeRelayStateAfter`. The harness takes a `kasaPort` and builds the transport; the stage tests pass a transport directly.

Bluetooth is faked below the D-Bus client, never above it. `bluez-coordinator.test.ts` drives `createBluezCoordinator` over a `FakeTransport` that answers BlueZ's method calls and emits its signals, including one landing in the same read as a reply, with a `FakeClock` for the backoff and stable timers. `dbus-wire.test.ts` pins the marshalling byte for byte. `device-advert.test.ts` drives the Gateway's watch frame and ingest through the host stage with a fake host socket. On the phone, `PhoneRadioTest` and `PairRulesTest` run the radio owner and the coalescer over a fake `BlePlatform`, and the emulator build's `SandboxBlePlatform` hears canned sightings, so Scan and Pair with draw with no radio.

## The ambient

The gateway and the Router read the clock, the entropy, the ids, and the timers only through an
injected `Ambient` (`src/shared/ambient.ts`). `processAmbient()` is the one reader of `Date.now`,
`crypto.randomBytes`, `crypto.randomUUID`, and the global timers; every timer it hands back is
unref'd. `ambient-residue.test.ts` fences direct reads across `src/gateway`, `src/federation-server`,
and `src/shared`, and names the reason for each of its nine allowed files.

`fakeAmbient` (`src/testing/fakeAmbient.ts`) is the harness's. Its clock is an offset on the
harness `now`, and its entropy is a per-instance stream seeded from a fresh draw, so two peers in
one scenario never mint the same nonce. Its timers have two drives:

- **"real"**, the harness default. Timers ride the process ones, so the persist tick, the presence
  watch, the awareness tick, and the inbox pump fire on their own cadence and every
  scenario makes progress with no sleeps.
- **"manual"**, per scenario. Nothing fires until `advance(ms)`, which runs each timer at its own
  deadline (intervals repeating) and yields to the event loop between firings, so the I/O and
  promises a real elapsed second would have settled do settle. A timer that throws still lets the
  rest of that move's due timers run, then rejects the `advance`. `startFederationHarness({ drive:
  "manual" })` selects it; the fake is exposed as `h.ambient` for the harness's own Gateway,
  `h.routerAmbient` for the Router, and `peer.ambient` for a Domain added with `addDomain`. A
  scenario that moves the harness `now` by hand leaves held intervals behind it; `advance(0)` then
  fires each once and resumes it from the clock, as a platform interval does after a suspended
  process, rather than once per period missed.

Only a scenario that must move a deadline needs manual drive. The handshake re-send window, the
handshake expiry sweep, and a routine's own timer reaching its slot are the three that do.

The fake host builds `createAgentDaemonRuntime` for every backend, so the target manager, the daemon
service, its outbox and its hello are the shipping code. The only double is a backend's own child:
`scriptedAgents()` supplies a driver per backend, and `h.agents.of(backend)` records what that
backend was asked.

- **A turn:** completes at once with `done: <prompt>` unless `onTurn` scripts its outcome.
  `onSteer`, `onInterrupt`, `startError`, `launchError` and `models` configure other outcomes.
- **A child:** `h.agents.exitChild(backend)` kills it, and the supervisor's next launch is another
  generation. `h.agents.skip(ms)` moves the daemon's clock past a crashed target's backoff.
- **The daemon:** it persists across socket and Gateway restarts. `restartHost({ newDaemon: true })`
  replaces it. Scripted threads persist.
- **Kill replies:** `holdKills` holds `killSession` replies until `releaseKills()`; `heldKills()` counts them.
- **The link:** `host.handlers.loseAgentFrames`, `loseAgentAcks` and `loseAgentCommands` each drop
  one direction. `host.daemonFrames` lists runtime frames carried by the link.
  `host.agentCommands(backend)` lists Gateway commands.

A fake session can answer the lead handshake as a worker, present a binding token, or name a
project path.

`createFakeOpencodeServer` (`src/testing/fakeOpencodeServer.ts`) is OpenCode's local server as a
`fetch` function: sessions, prompts that drop a repeated id, pending permissions, a replayable log,
and `cutStreams` to drop the event stream. The plugin's real client and session run against it. It
cannot see CLI drift, auth, the MCP child's environment or the terminal UI.

`addDomain` roots a second Domain in the Router under a minted identity set and composes its own
gateway, host, and phone; `link(receiver, requester)` runs the real listening-token handshake
through the Router and submits both owner-signed link edges. The phone driver's `console()` posts
any console-surface body and `enroll()` an enroll op, so tenant provisioning, first root, device
approval, and the trust rendezvous run against the real surfaces.

Each scenario asserts what the phone, a session, or the daemon observes, never a fake's
bookkeeping:

| File | Covers |
|---|---|
| `federation-harness.test.ts` | One Domain: send and reply, host launch, presence, board, notices, a queued reply across a gateway restart, the empty keyring |
| `federation-harness-boot.test.ts` | Reach before roster, the bounded bootstrap install, Router and gateway restarts, a notice held through a Router outage |
| `federation-harness-sessions.test.ts` | Session bindings and impostors, worker answers, transcript handover, duplicated deliveries, reply authority, the wake boundary, the console's create, rename, close, forget, tmux, peek, and notify rules, daemon capabilities |
| `federation-harness-handshake.test.ts` | A session verifying before its lead confirms, a reconnect within retention, a stale close under a newer registration; under manual drive, the re-send throttle window and the expiry sweep |
| `federation-harness-domains.test.ts` | Two and three Domains: the handshake, shares and the Router record, cross-Domain send and reply, opaque refusal, unshare, unlink, colliding gateway ids, forged replies, a repeated send opId |
| `federation-harness-xdomain.test.ts` | The share gate, a share refused for a session the Gateway never reported, the Gateway's copy learning a share and its withdrawal by revision and reading the whole set after a restart, a cross-Domain wake, return-route authentication, a relay retried across a Router restart, unlink of in-flight work, share auto-forget |
| `federation-harness-router.test.ts` | Router-only: tenant provision, first root, rename and its refusals, removal, deletion, replay across a restart, device approval, the trust rendezvous |
| `federation-harness-opencode.test.ts` | An OpenCode session through its plugin: launch under a minted id, state, delivery, a permission answer, its own baseline, the session ingress and its refusals |
| `federation-harness-codex.test.ts` | Codex through the gateway and the daemon: start, message, list, stop, replayed frames, gateway and daemon restarts |
| `federation-harness-workflows.test.ts` | Workflow scripts through the agent backends, thread reuse, schema correction, retry, cancellation, skill refusal and notice ownership |
| `assistant-phone-harness.test.ts` | Phone capabilities through two phone drivers: no holder, a status row stamped to the holder and the other phone's answer refused, a malformed answer refused at once, a registered act run, a call id replayed without a second row, a read anchor handed across the plane, a lapsed hold named |
| `federation-harness-vault.test.ts` | A phone's sealed put read back by the gateway, the AAD binding, delta lists, the CAS conflict carrying the winner, delete and revive through the tombstone, the gateway's create-only road, the fence refusing a create, and the Router's sweep held under the fence |
| `federation-harness-vault-requests.test.ts` | The loopback routes: search as a bound session, the sealed allowlist, a request row answered once, a window across a gateway restart and its revoke, a capture with its notice, the helper's askpass resolved through a policy or typed, a title that selects nothing, a capture that changes nothing, and the allowlist read again at the tap |

`startRouterOnly` composes the Router without a gateway, so a scenario can add an arming or active
gateway itself. `restartRouter` replaces the Router on its port over a store reopened from disk.
The phone driver's `reach()` is the token-gated reach and gateway roster. A friend Domain from
`addDomain` shares the Router identity and app token and carries its own host token.

The coordinators and services behind the scenarios keep pure-rule suites beside them:
`cross-domain-handshake` (limits, cancellation, mismatch refusals), `router-coordinators`
(rendezvous, approval, and tenant limits), `owner-op-intake` (in-flight duplicates, caps,
admission refusals, quarantine), `cross-domain-presence` (the projection a friend is shown),
`share-rules`, `cross-domain-share-state` (the copy fails closed until a snapshot lands, a delta at
the next revision only, a snapshot replacing an older copy), `vault-service` (caps, tombstones, the delta floor, quarantine), `vault-client` (the
delta copy, the revision reset, unavailable answers), `vault-decisions` (shapes, tiers, reopen, a
poisoned file), `vault-requests` (single-use answers, the deadline under manual drive, collect by
session, session end), `versioned-list` (the fold every Router-held list consumer applies, driven
by `tests/fixtures/versioned-list/vectors.json` on both runtimes), and `versioned-slot` (the fold
every reader of a Router-held plane applies, driven by `tests/fixtures/versioned-slot/vectors.json`
on both runtimes). The phone's own benches are
`VaultManagerTest`, `VaultDraftTest`, and `ApprovalGateTest`. Codex on the host daemon has its own bench in
`codex-agent-daemon.test.ts`: the generic daemon service over the real Codex driver,
`ThreadLifecycle`, tracker, and JSONL transport, on a scripted App Server child with only the
launcher as a double.

## Minted wire fixtures

Each runtime drives its real composers under the identity set, a fixed clock, and deterministic
nonces, and commits what they produced; the other runtime consumes it with its real parser.

- `scripts/gen-wire-fixtures.ts` writes `tests/fixtures/wire/ts/<composer>/<case>.json`: the
  gateway frames (owner rows, presence, session registry, key requests, board writes, value
  results, registration). `src/__tests__/wire-fixtures-ts.test.ts` feeds every frame through the
  live pinned link; `WireFixturesDecodeTest.kt` opens every phone-bound answer.
- `WireFixtureGenerator.kt` writes `tests/fixtures/wire/kotlin/<composer>/<case>.json`: the signed
  owner ops of the real phone composers (hello, key request and receipt, cursor translation, board
  write, the board read, the vault put and list, the four inbox ops, a scheduled send's delivery, a value op, the key
  grant answering a gateway's request, the read report, the capabilities report) and the transport
  request family. Regenerate with `./gradlew :app:generateWireFixtures` from `android/`. An
  ordinary unit-test run asserts the committed files, and `kotlin-gate.sh` diffs a fresh
  regeneration against them. `src/__tests__/wire-fixtures-kotlin.test.ts` replays every request
  through `RouterServer.handle` at the fixture clock in manifest order, so the board read follows
  the board write. It also replays the socket upgrade against the real listener, reproduces every
  signed op through the phone driver, and opens every phone-sealed envelope (the key grant with the
  gateway's box key, the delivered row, the value payload, the board title) with the content key.

Fixture shape is `src/shared/schemasWireFixture.ts`, generated into Kotlin as `WireFixture`:
`producer`, `composer`, `case`, `clock`, `inputs`, `expect` (the real peer's answer as a subset),
then `frame` (TS) with an optional `phone` block naming the decode target (`RowEnvelope`,
`ContentEnvelope`, `BoardOp`) and its `sealed` values, or `request` (Kotlin) with its `sealed`
values. Each generator builds the value through the
schema and derives the manifest from it. `check:fixtures` validates every committed file and
manifest entry on both sides. The n-th random draw of a case is the first N bytes of
`sha256("<producer>:<composer>:<case>:<n>")`, recorded in `inputs`.

## Protocol fixtures

`tests/fixtures/protocol/_manifest.json` names each fixture's schema and whether it parses. An
`expect` of `{ ts, kotlin }` sets each runtime apart: a future-kind fixture of a `preserve` root is
refused by the TS schema and decodes to `Unknown` on the phone (`docs/fields.md`).

## What an automation's state and walk are pinned by

`tests/fixtures/automation-state/` holds two stored states, `flat-8.14.87` in the shape a flat-only
build wrote and `functions` in the shape this build writes (frames, `functionVersions`,
`unusedFunctions`), and `automation-restore.test.ts` restores each with nothing dropped and asserts
that the second holds every key a flat-only reader needs, unchanged. The older build's own read of it
is not run in this repository. The walk, the fit rule and the carry's choice
of functions each have a vector file both runtimes replay: `automation-walk/vectors.json`
(`AutomationWalkVectorsTest`), `automation-fit/vectors.json` (`FunctionFitVectorsTest`) and
`automation-carry/vectors.json` (`FunctionCarryTest`), and `automation-walk-residue.test.ts` refuses a
second reader of an automation's actions.

## What the phone encodes

`tests/fixtures/phone-encoded/cases.json` holds values the Kotlin phone encodes, each named by the
schema the Gateway parses it with. `PhoneEncodedFixtureTest.kt` writes it with the phone's own
encoder (`UPDATE_FIXTURES=1 ./gradlew :app:testDebugUnitTest --tests '*PhoneEncodedFixtureTest*'`)
and fails when the committed file differs; `phone-encoded.test.ts` parses every case. It is the gate
for a null written where the Gateway wants the field absent, or left out where it is required.
`kotlin-null-encoding-residue.test.ts` holds the other half: every nullable field in the generated
`Protocol.kt` states whether its null is written, and no phone `Json` sets `explicitNulls`.

## The emulator sandbox

The `emulator` variant draws every phone screen with no onboarding and no Gateway, so a screen that
appears only on a refusal is reachable at all. `SandboxSeeder.kt` holds the boot and the network
doors; `SandboxGateways.kt` answers the Gateway calls as ports rather than sockets, and
`SandboxModules.kt` holds one canned module per path, so the Files tree walks real folders rather
than answering one outline for every file. `SandboxFacets.kt` holds invented drill-in data and
`SandboxFacetRules.kt` turns it into answers by the plugin's rules, pinned by
`tests/fixtures/workspace-facets/vectors.json`: `bun run gen:facets` runs the plugin's
`facets.ts` over invented inputs and writes the corpus, `workspace-facet-vectors.test.ts` replays it
against the plugin, `SandboxFacetVectorsTest` runs the same inputs through the sandbox's rules, and
`bun run check:facets` in CI regenerates and diffs. Columns, line text and paint are left out, since
those come from the file and `code-spans/vectors.json` pins the paint. `SandboxFacetsTest` still
asserts every count equals what its drill-in lists, so a screen cannot claim a number the next screen
contradicts.

Three rules hold across every case. The index answers references by module, then line, then character,
so both runtimes sort before they page and a case's rows are authored in whatever order reads best. A
use from a subject is written inside it, in its module, since the index reads only that module and
keeps only rows held by the subject or something declared in it; the generator refuses a case that says
otherwise. A case may declare `usePage` or `targetPage`, standing in for the 100,000 rows the plugin
asks for, since no fixture fills that and the refusal past it would be unreachable. The comment page is
200 on both sides, Lexicon's cap and this plugin's bound alike.

| case | pins |
|---|---|
| withheld rows | a withheld module's rows dropped before any row is built, and counted nowhere |
| supertype count | direct supertypes, ancestors and unbound names counted together, a repeated direct one twice and a repeated unbound name once |
| own comments | every own leading comment is documentation, not only the first a scan matches |
| comment page | the page caps at 200, and the total drops only the own comments the page held |
| holder fallback | a holder and a top level read on their own, whether absent or present and withheld |
| target statuses | grouping by target when bound and by spelling when not, ambiguous kept as it stands |
| counts after filter | every count taken after the filter, never from what the index answered |
| bulk and secrets | `node_modules` served and counted, a `.env` leaf dropped and counted nowhere |
| truncated page | a truncated read refused whole, counting the page's served rows, opening no file and answering no counts |

| case | module | shows |
|---|---|---|
| `LocalBackendSession` | `src/mcp/local/localAgentSession.ts` | every fact row with a count: 14 uses over 8 files, 9 dependents, 2 bound targets, 7 members, 3 implementations, 5 comments, 3 commits |
| withheld and unlisted | `src/config/.env.ts`, `node_modules/local-agent/index.ts` | the secret's use dropped and counted nowhere; the bulk folder's use served and counted, its folder hidden from the tree |
| reached use | `LocalAgentHandlers.start` | the reached card, the jump to its line, and a source window opening at the declaration |
| zero rows | `LOCAL_IDLE_REAP_MS` | every dim row: `none`, `not a type`, no chevron |
| unresolved base | `SourceMoved` in `mutateFile.ts` | a dashed hierarchy node that does not open |
| Kotlin | `crypto/ContentSealing.kt` | Kotlin spans, two subtypes in two files, and deep paths cut at the front |
| hub | `src/hub/hub.ts` `hubEvent` | 1,200 uses over 90 files, sticky group headers, module-level uses |
| too large | `HubRegistry` | the two refusals: rows with a size, and rows as a floor |
| older plugin | `src/shared/schemasRoutine.ts` | knowledge without counts, so the facts read as `Uncounted` and nothing opens |
| note | `routineRefusal` in `src/shared/schemasRoutine.ts` | a note with every badge |
| untracked | `scratch/probe.ts` | `untracked` on the row and on the outline strip |
| second session | `.other` | every workspace read refused |

A sandbox Create takes 20 seconds to settle, so the thread's `Starting...` dock is on screen long
enough to look at. A Create that picks Copilot never comes up: it settles asleep with a held failed
launch, which is the only road to the dismissible dock and the card's failure headline here.

The session `Tiles` sleeps in `godot-game`, a stopped container whose start fails. Forgetting it
opens the stopped-container prompt: Start container fails after the build delay and leaves the
session with its failure line, and Forget anyway drops it. The offline-Gateway prompt is not
reachable, since no seeded session lives on a disconnected Gateway; `ForgetRulesTest` holds its
decision.

Each seeded Gateway answers differently, or a grouping bug has nowhere to show: one holds the full
set, one holds the same record ids as different records in another zone, and one answers empty,
which is not a Gateway that could not be read.

| case | Gateway | behavior |
|---|---|---|
| a function changes under its editor | full | the automation at 23:00 runs "Night lamp" (`SANDBOX_CHANGING_FUNCTION`); the first check asked about it moves that function once, so the editor shows the changed line and Reload, and a reload draws the new steps |

**What it cannot show.** The sandbox answers after a round trip rather than at once, which is what
makes a screen keyed on its own load visible here, but it is still one process with no socket: a
dropped plane, a re-provision landing mid-read, a stale fence and a Gateway that answers slowly are
none of them reachable. Those live in the JVM benches beside their ops classes. No gate here renders
a Composable either, since there is no `androidTest` source set, so layout, sticky headers, scroll
restoration and every colour are proven by an emulator walk, and the decisions behind them are
pulled out into the `Facet*Rules` files, `CodePaint` and `WorkspaceNav`, where a JVM test can call
them.

**The owner-presence prompt can be walked here with a device PIN.** With no screen lock the app is
let through unasked, which is one case. Set a PIN on the emulator
(`adb -s emulator-5554 shell locksettings set-pin 1234`, and `clear --old 1234` when done) and the
system shows its own PIN screen for the app lock, an approval and a reveal: `input text 1234` then
`input keyevent 66` passes it, Back cancels it (twice when the keyboard is up). The prompt's window
is secure, so a screenshot of it is black; read its title from the node dump. What this cannot
reach: a fingerprint, the overlay's prompt over another app, and the "Problem reading biometrics."
line, since too many wrong PINs makes the system lock the device, which the app reads as a cancel.

## Wire vocabulary

`src/shared/wire-vocabulary.ts` declares the Router paths, the console header and Bearer prefix,
the signing tags, the outcome and reason constants, the bridge's refusals, and the nonce lengths. The owner-op kinds
come from `src/federation-server/ownerOpRegistry.ts`, the catalog every kind registers through.
`scripts/codegen-kotlin.ts` emits both as `Protocol.Wire`, with the console op kinds, socket
frame types, and key op kinds from the Zod literals. `wire-vocabulary-residue.test.ts` rejects
the literals anywhere else on either runtime.

`object Protocol` also carries the shared values the phone reads, such as `CONSOLE_ANSWER_WAIT_MS`.
`cross-runtime-twin-residue.test.ts` refuses a Kotlin constant named like a `src/shared` export that
neither reads `Protocol` nor holds a named exemption. It also refuses a Kotlin comment quoting a TS
declaration and a TS test capturing a Kotlin initializer. A copy under another name is not visible to it.
