# Bluetooth repair when frozen, and a Sources settings page

Approved by the owner 2026-12-03. Mockup: Designer card "Sources settings". Rolls out with loops.

## The failure

bluetoothd stays active, Powered and Discovering, and hears nothing. Seen twice after out-of-memory kills (2026-11-15, 2026-12-03). `systemctl restart bluetooth` fixed both. Whether a scan restart or an adapter power cycle fixes it is unknown: neither was tried first.

## Rulings

- A setting per Gateway, on a Settings page a gear in the Sources top bar opens: "Restart Bluetooth when frozen", and when on, a "Sudo password" picker from the vault.
- Temperature moves to that page, at its top, and leaves the Sources list.
- With the setting off the steps that need no root still run.
- The sudo password is used for one command fixed in the code.

## Design

### Daemon: the coordinator's watchdog (`src/mcp/devcontainer/bluetooth/bluez.ts`)

- **Frozen:** discovery is held and on, and no device signal at all arrived for `FROZEN_MS` (3 minutes).
- **The ladder, one step at a time, each judged by whether anything is heard after it:**
  1. `scan`: stop discovery, and the reconcile loop starts it again. Judged after 60 s.
  2. `adapter`: set the adapter's `Powered` false, then true. Judged after 90 s. A refused call skips to 3.
  3. emits `frozen`: the steps without root are spent. The host may restart the service and calls `serviceRestarted()`; judged 120 s after discovery is on again.
- **Heard after a step:** emits `repaired` naming the last step taken, and the ladder and its backoff reset.
- **Still silent after the ladder:** the next ladder starts after a backoff of an hour, doubling to a day, so a radio in a truly silent place (one paired sensor with a dead battery) is cycled a few times a day at most.
- Events through `onRepair(listener)`; all time through the injected clock; every call through the one reconcile loop.

### Wire

- Daemon to Gateway frame `radio_repair`: `{ type, event: "repaired" | "frozen", by?: "scan" | "adapter" | "service", silentMs }` (`schemasDeviceBluetooth.ts`).
- Host op `restartBluetooth { password }`, answered `{ restarted: true }` or `{ reason: "wrong_password" | "not_allowed" | "unsupported" | "failed" }`. The daemon runs `sudo -S -k -p "" systemctl restart bluetooth` with the password on stdin: never in argv, never logged, the command never built from input.
- Console ops (device op table): `radio_settings` reads `{ restart, entryId?, revision, last? }`; `radio_settings_put { restart, entryId?, baseRevision }`. Neither is offered to the assistant's device tool.

### Gateway

- A store `radio-repair.json`: the setting, its vault entry and revision, and the last repair (`event`, `by`, `at`, `outcome`).
- The vault entry is granted to the service `bluetooth` (`setServiceGrants`), read with `readForService` at the moment of use, as an MCP connection's key is.
- On `frozen`: with the setting on and a key granted, read the key and send `restartBluetooth`; record the outcome. Off, or no key: record that the steps without root did not help.
- Nothing is told to the assistant (owner, 2026-12-03: "it shouldn't message assistant anymore. cut that code out"). The last repair shows on the Settings page. Asked whether the older sensor-silence notice goes too.

### Phone

- Sources: a gear in the top bar opens Settings. Temperature at the top (moved from the Sources list). A section per Gateway on the roster: "Restart Bluetooth when frozen" switch; when on, "Sudo password" `PickMenu` of vault entries allowed on that Gateway; an unreachable Gateway reads Offline; a Gateway that does not serve the op shows no row.
- The vault's grants page labels the service `bluetooth` as "Bluetooth restart".
- Rules beside the ops class with JVM tests; sandbox answers.

## Slices

1. Wire and Gateway ✅
2. Daemon watchdog ✅
3. Phone ✅
4. Audit ✅: eight findings fixed (a fixed PATH and an absolute sudo; an adapter the watchdog powered off is owed its power-on through a link drop, a close and a late-landing off; heard means an advert; a refusal tied to the setting it met; a save that lands its grant first; an event from a clock set back; a result kept though its write failed; the Gateway's wait past the daemon's).
5. Also cut, on the owner's word: every silence message to the assistant (sensors and MCP watches).

## Left

- The walkthrough, after one rollout. The host daemon must be restarted for the watchdog (`./start-host-daemon.sh`), with no agent running.
- Unknown until it happens: whether the steps without root fix the real failure. The last repair on the Settings page will say which step worked.

## Memory rule

One heavy job at a time on this machine: never Gradle beside the emulator, another Gradle run or the full test suite.
