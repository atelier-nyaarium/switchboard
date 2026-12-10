# Questionaire

The Tapo camera (`Tapo_Cam_D5AB`, currently unconfigured) as a Switchboard integration. Scouting handoff: `temp/CAMERA-HANDOFF.md`, probe scripts and logs beside it.

## Facts in hand

- Local, not cloud-bound. Control API is JSON-RPC on 443 behind an RSA key-exchange login; the challenge was captured live (512-bit RSA key, nonce, `device_confirm`, `encrypt_type: ["3"]`). This is the transport pytapo and Home Assistant's tapo_control drive; RTSP on 554 (`stream1`, `stream2`) and ONVIF on 2020 sit behind the same device's Camera Account.
- Correction to the handoff, recorded: Switchboard has no KLAP or Tapo-AES code. The in-tree Kasa driver is legacy XOR over TCP 9999. This driver writes the repo's first Tapo transport; the P105's future KLAP driver shares nothing with it except the brand.
- Community-documented post-login surface (to be confirmed on this unit): `getDeviceInfo`, lens mask (privacy shutter), detection configs (motion, person, pet, vehicle), alert config (siren and light on detection), manual alarm (`play_alarm`), LED status light, night vision mode, PTZ move and presets on pan models, SD card state, `getLastAlarmInfo` (last alarm, poll-able with no SD card), clock, reboot.
- Pre-login surface is minimal: every probed method except `login` answers `-40209` unknown, so the method list needs a completed handshake to enumerate.
- Open from scouting: confirm on this unit what the community proved elsewhere (the V3 default credential and the onboarding method spellings), identify ports 8443 and 8800, and reverse the 20002/udp discovery payload. The admin password and the Camera Account can both be set over the local API per kennedn's onboarding scripts.
- The device layer today: kinds `switch` and `sensor`, drivers `kasa` and `govee`, brands declared in `INTEGRATIONS` with the phone registry generated from it, and the road every driver handler takes. A camera adds a kind, a driver, a brand entry, and possibly new capabilities in `DEVICE_CAPABILITIES`.

## Question 1 - What should the camera do in Switchboard?

A: Capability scope deferred. The first build is the add-and-pair flow with a driver that can poll the camera, so the unit's real surface can be enumerated. The scope question returns once the camera is paired and polled.

> "Very debatable. I have a lot of plans. But we need the driver made so we can at least poll it for what we CAN do. So finish the setup part of Switchboard where we add the device and pair with it?"

## Question 2 - How does the camera get onto the home WiFi?

A: Switchboard drives it, no Tapo app anywhere in the flow.

> "no Tapo app. Switchboard driven only. analyze how the other Kasa and Tapo setup works."

## Question 3 - What local credentials does Switchboard give the camera during setup?

A: Mint both. The setup logs in with the V3 factory default once (`admin` / `TPL075526460603`), then mints a strong admin password for the control API and a Camera Account (username and password of Switchboard's choosing) for RTSP and ONVIF. The factory default never survives setup.

> "ohh ok. A it is."

## The two setup flows**Kasa in Switchboard (`PlugSetupOps`):** five stages.

1. `start`: read the Gateway's home SSID, join the plug's setup AP through the system picker (no location permission), read sysinfo over the XOR protocol for identity (MAC, model, alias).
2. Scan WiFi from the plug's own radio (`netif.get_scaninfo`), merge the phone's signal bars, pre-pick the Gateway's network. The WiFi password is typed or read from a vault entry.
3. `hand`: set the alias, send `netif.set_stainfo` (SSID, password, key type), close the link.
4. `await`: poll the Gateway's LAN scan every 8 seconds up to 90; when the plug appears as a candidate, `devices.add` stores the record.
5. A generation bump on cancel means a late answer lands nothing; a rejoined link is re-checked as the same plug by MAC.

**Tapo, as the app drives it and as the community reversed it:** the camera's setup AP puts it at 192.168.191.1 (our probe confirmed), and its control API answers the V3 login challenge (RSA key, nonce, `device_confirm`, `encrypt_type 3`, captured in `probe-api.log`). Three independent sources prove the app-free path:

- kennedn/tapo-onboarding: bash scripts that log in with the encrypt_type 3 default credential (username `admin`, password `TPL075526460603`, decompiled from the Tapo app and carried in python-kasa as `DEFAULT_CREDENTIALS["TAPOCAMERA_LV3"]`), then `scanApList`, `changeThirdAccount` (the RTSP/ONVIF camera account), `changeAdminPassword`, `connectAp`.
- The tapo Rust crate's `SetupHandler`: "puts the device on one of the Wi-Fi networks it sees, without the Tapo app", and the credentials "need not be those of a TP-Link account, because the device does not check them with TP-Link".
- liamjack (pytapo issue 24): the onboarding methods (`scanApList`, `getConnectStatus`) needed no authentication at all on his unit, and answer `-40101` once the camera is configured.

**The mapping:** the PlugSetup shape carries over stage for stage. Two deltas.

1. The phone's requests are no bare XOR JSON. The camera login is the two-phase RSA and AES handshake, then calls ride the `securePassthrough` channel at `/stok=<token>/ds`. A `KasaCodec`-style Tapo transport twin, pinned by vectors, is the phone's codec work.
2. The hand step is more than one call: scan, the credential mints, `connectAp`, then `getConnectStatus` to watch the join. Onboarding methods exist only while the camera is unconfigured, and TP-Link says a WiFi change needs a factory reset, so the flow must get it right the first time.

**Drift to note:** newer camera firmware moves to TPAP (SPAKE2+, answering `-40211` to the V3 login). Our unit answered V3, so the driver targets V3 and names TPAP a future transport, not a blocker.

## Question 4 - Where does the Gateway keep the minted admin password?

A: A vault entry with a standing grant. The setup hands the minted password and the Camera Account over with the device add; the Gateway seals them as one vault entry and the tapo driver reads it through a standing grant, the road the IFTTT key takes. Visible and revocable from the phone's vault list.

> "A"

Question 1's capability scope is deferred by its own answer: it returns once the camera is paired and its real surface is polled.

## Ruling - no refinement cycles

The plan is not run through nyaaskills refinement. It refines as the scout lands evidence, with adversarial reads and questions raised as they come.

> "skip refinement. we refine as we scout with more adversarials and questions as we go"

## Ruling - one build

Phases 2 and 3 build together, one road: the setup flow lands the real camera on the LAN through the one-shot onboarding door, and the driver's polling is built against the live camera rather than a fake.

> "do phase 2 and 3 together."

# Plan

## Live run, 2026-12-09

The first walk through the real camera proved the read half and found two faults.

- **Proven live:** the phone read the camera on its AP (C216, MAC matching), the camera's own scan answered the WiFi list, and Thangs was pre-picked. The hand's credential half landed: the camera now logs in with the minted password (probed from the host), so `changeAdminPassword` and the mint hold both work against hardware.
- **Fault, the join answer was ignored:** `connectAp` answers `{"result":{"onboarding":{"connect":{"connect_time":60000,"mac":"...","support_ap":"true"}}},"error_code":0}` when it takes the request, and a malformed request answers `-40209`. The first build sent the join and then waited 90 seconds without reading that answer, so a refusal and a wrong password both looked like a timeout. Fixed: `connectRefusalOf` reads the answer, and a refusal now fails at once with the camera's code (`NOT_WIFI`).
- **Fault, the vault row had no label:** the chosen vault entry was drawn as its bare title ("Home WiFi"), which reads as a network name. It now draws "Password" with the entry's title beneath. The plug page has the same bare row and wants the same wording.
- **Diagnosis of the failed join:** the request shape is right (the camera accepted it and spent its 60-second `connect_time`), Thangs is WPA2 on 2.4 GHz channel 9 (the camera's band), so the password value is the suspect: a stale vault entry, or a value carrying a pasted newline.
- **Open risk:** the await trusts the Gateway's 20002 scan to find the camera on the LAN, and the camera answered nothing on 20002 while in AP mode. If a provisioned camera does not answer there either, a successful join would still read as "not joined". Verify 20002 against the camera once it is on Thangs, and if it is silent, the await needs another way to see the camera (a LAN probe on 443 with the mint, or a scan the daemon can do).

## As built (2026-12-10)

The camera is live: `ac:a7:f1:d9:d5:ab` at 192.168.1.165, credential sealed in one vault entry granted to the service `tapo`. Landed in `966d5a85` (camera and one setup engine), `b456fb40` (keyed discovery, stuck camera, vault-held credentials) and `415dc443` (removal offers the entry's delete).

- **One engine, a driver per protocol.** `DeviceSetupOps` runs every setup; the catalogue's `setup.protocol` picks a `SetupDriver` (`KasaSetupDriver`, `TapoSetupDriver`) through `setupDrivers`, a `when` with no else. My two parallel pages and ops classes became one pair. `SetupLane` owns the generation, the flight and the link, so a run's pending join dies with it.
- **What the hand mints is held until the Gateway has it.** `PendingStore` writes a `PendingSetup` per MAC before the camera changes and drops it only on a stored add; the brand page's Add reads it (`adopt`), so a cut hand, a dead app or a second camera loses nothing.
- **The login sends no wrong password.** `TapoSession.login` takes candidates and sends only the one the camera's confirm proves, so a held credential, the factory default or a vault-held one is tested without spending the camera's lockout.
- **The discovery is keyed, not the legacy payload.** TP-Link answers 20002 only a request carrying a real RSA public key in a 16-byte CRC32 header (`tapoDiscoveryRequest`); the camera ignores the plugs' XOR payload entirely. My flat-JSON guess was wrong and the scanner was rewritten.
- **A camera's credential is one granted entry.** `CameraVault` seals, opens and releases; an add of a stored camera rotates the entry and releases the old grant, a failed store write releases the new one, and removing the camera releases the grant (the Gateway cannot delete an entry).
- **Still open, small:** `DeviceSetupPage` draws the chosen vault entry as its bare title, so an entry named "Home WiFi" reads as a network rather than the password. A "Password" label with the title beneath is the fix, and the plug page wants it too.

## Phase 1 - Scout the unit, reads only ✅ (scouted 2026-12-08)

The unit: Tapo C216, hardware 1.0, firmware 1.0.4 Build 250208, US region, MAC `AC:A7:F1:D9:D5:AB`, device type `SMART.IPCAMERA`. Evidence in `temp/scout-tapo.log`, `temp/scout2-tapo.log`, `temp/scout3-tapo.log`; the probe scripts beside them.

- The V3 login is proven end to end: the factory default (`admin` / `TPL075526460603`) confirmed by the device's own `device_confirm` before any encrypted call, and the session answers `user_group: root`. The exact crypto (two-phase SHA256 login, `lsk`/`ivb` from the challenge, AES-128-CBC `securePassthrough` with the `tapo_tag` and `seq` headers) ran against the unit in TypeScript.
- Control reads answering through `securePassthrough`: `getDeviceInfo`, `getLensMaskConfig` (privacy shutter), `getDetectionConfig` (motion, medium sensitivity, people/vehicle/non-vehicle switches), `getPersonDetectionConfig` (on), `getAlertConfig` (sound and light alarm, volume high, off), `getDayNightModeConfig`, `getClockStatus`, `getLastAlarmInfo` (the poll-able motion signal, empty and unconfigured), `getPresetConfig` (pan/tilt preset structure, none saved), `getSdCardStatus` (offline: no card in the unit).
- Onboarding is the legacy path on this firmware: the wrapped onboarding calls refuse with `-40210` inside the encryption, and the bare anonymous calls to `POST /` answer. `scanApList` returns the camera's own radio view (Thangs at the strongest signal), `getConnectStatus` answers `status: 0`. No device `public_key` in the scan answer, so the WiFi password rides `connectAp` encrypted with the static third-account key from the Tapo APK (saved at `temp/pubkey_third_account.pem`, RSA-1024, to vendor with the setup flow).
- The provisioning recipe is pinned, kennedn's legacy shapes: `connectAp` takes the chosen scan row plus `unique_key` and the RSA-encrypted password; `changeAdminPassword` takes old and new SHA256 hashes plus an RSA ciphertext of the new password; `setAccountEnabled` plus `changeThirdAccount` take the MD5 hash plus an RSA ciphertext with the same static key. Bare calls exist only while the camera is unconfigured, and TP-Link says a WiFi change needs a factory reset, so the flow gets one shot.
- Still open, none blocking: `getAppComponentList` and `getWhitelampConfig` param shapes (`-40101`), the LED method spelling (`-40210`), UDP 20002 discovery silent in AP mode (retry once the camera is a station), and RTSP stays untested until a Camera Account exists. The camera's clock reads March 2025 (no NTP while unconfigured); it should right itself on the LAN.

## Phase 2 - The driver on the Gateway

- The Tapo V3 transport: two-phase RSA login, then calls on the `securePassthrough` channel at `/stok=<token>/ds`. A sibling of the Kasa transport, pinned by vectors.
- The camera driver: kind `camera`, driver `tapo`, identity read before every effect by MAC from `getDeviceInfo`, on the one road every driver handler takes.
- The catalogue: a Tapo brand entry in `INTEGRATIONS` with the access-point setup kind and the `Tapo_Cam_` prefix. Capabilities wait for Q1's return.
- The scan: the daemon's LAN scan op broadcasts 20002 beside 9999; candidates carry their encrypt scheme so the driver knows the transport.
- The credential: `device_add` accepts the minted admin password and Camera Account, seals them as one vault entry, and the driver reads it through a standing grant.
- The phone: the camera's page draws identity, reachability, and the privacy shutter as the on/off state; the Sources view lists it beside the plug.

## Phase 3 - Setup, the PlugSetup mirror

- The phone's Tapo transport twin: the V3 login and `securePassthrough` in Kotlin, pinned by the same vectors the Gateway reads.
- The flow: join the camera AP through the system picker, log in with the factory default, scan (`scanApList`) merged with the phone's signal bars, pre-pick the Gateway's network. Hand: `changeAdminPassword` with the mint, `setAccountEnabled` plus `changeThirdAccount`, `connectAp` with the home WiFi password (typed or vault), close the link. Onboarding is one-shot, so the hand step checks what it sends.
- The await: back on home WiFi, poll the Gateway's scan until the camera appears, add with the credential handover into the vault.
- The sandbox: a fake camera answering the emulator's setup path.

## Phase 4 - Acceptance

The real camera beside the phone: setup on the bench, the driver polling, the page drawing state. The camera section in the devices doc. The assistant's device tool lists the camera through the existing registry rules. Q1's capability scope returns here with the poll's answer in hand.
