# Tapo camera: findings

The camera is a Tapo C216 (`ac:a7:f1:d9:d5:ab`, firmware 1.0.4 Build 250208, US), on the LAN at 192.168.1.165, paired through Switchboard with its credential sealed in one vault entry granted to the service `tapo`. Built in `966d5a85`, `b456fb40`, `415dc443`; the design is `docs/devices.md`.

## Rulings

- **No Tapo app, no cloud.** Switchboard drives setup: the phone joins the camera's AP, logs in with the factory default, mints the admin password and media account, then sends the WiFi join.
- **The factory default never survives setup.** `admin` / `TPL075526460603` at first login only.
- **The credential is one granted vault entry** holding the admin password and the media account; the record names the entry, never a secret.
- **Capability scope waits on evidence.** What the camera can do is decided from what the unit answers, not from the app's menu.

## What the scout proved (2026-12-08)

- **Login:** V3 two-phase (SHA256 hashes, `lsk`/`ivb` from the challenge, `securePassthrough` with `tapo_tag` and `seq`). The factory default was confirmed by the camera's own `device_confirm`.
- **Onboarding:** bare unwrapped calls only on this firmware (`scanApList`, `getConnectStatus`, `connectAp` need no session); the wrapped forms refuse inside the encryption.
- **The scan row is the connect row:** `connectAp` takes the camera's own `{ssid, bssid, auth, encryption, rssi}` plus `unique_key` and the RSA-encrypted WiFi password.
- **`connectAp` answers before it joins:** `{"result":{"onboarding":{"connect":{"connect_time":60000,"mac":"...","support_ap":"true"}}},"error_code":0}`, then the camera leaves its AP within the minute if it joins. A malformed request answers `-40209`.
- **Discovery is keyed:** the camera answers 20002 only TP-Link's request carrying a real RSA key (16-byte header, CRC32); the plugs' XOR payload is ignored.

## Inputs and outputs

Observed against the live camera (`temp/tapo-observe.json`, `temp/tapo-write.json`).

**Session.** The two-phase login works on the LAN exactly as on the setup AP. Error codes this firmware gives, learned by probing: `-40210` no such method (name not in this build); `-40101` the method exists but the arguments do not fit its module or section; `-40106` a further refusal (a table the method does not take, a name it does not know inside a known module). Method names are case-sensitive; the Kasa-style `get_device_info` is unknown here.

**Reads that answer.**

| Read | Shape |
|---|---|
| `getDeviceInfo` | `device_info.basic_info`: `device_type` `SMART.IPCAMERA`, `device_model` C216, `sw_version`, `hw_version`, `mac`, `dev_id`, `region`, `device_alias` |
| `getAppComponentList` (`system.name.sys`) | `system.sys`: `dev_alias`, `diagnose_mode`, `avatar`, `longitude`, `latitude` |
| `getClockStatus` | `system.clock_status`: `seconds_from_1970`, `local_time` (correct on the LAN; NTP works once joined) |
| `getLastAlarmInfo` | `system.last_alarm_info`: `last_alarm_type`, `last_alarm_time` (`0` until something fires) |
| `getLensMaskConfig` | `lens_mask.lens_mask_info.enabled` `on`/`off` (the privacy shutter) |
| `getDetectionConfig` | `motion_detection.motion_det`: `enabled`, `sensitivity` (`low`/`medium`/`high`), `digital_sensitivity` `0..100`, `people_enabled`, `vehicle_enabled`, `non_vehicle_enabled`; plus `region_info` rows of `x_coor`, `y_coor`, `width`, `height` in `0..10000` |
| `getPersonDetectionConfig` | `people_detection.detection`: `enabled`, `sensitivity` `0..100` |
| `getTamperDetectionConfig` | `tamper_detection.tamper_det`: `enabled`, `sensitivity`, `digital_sensitivity` |
| `getAlertConfig` | `msg_alarm.chn1_msg_alarm_info`: `enabled`, `light_alarm_enabled`, `alarm_mode` `[sound,light]`, `alarm_type`, `light_type`, `sound_alarm_enabled`, `alarm_volume` (`high`/`low`), `alarm_duration` |
| `getAlertEventType` | `msg_alarm.msg_alarm_type`: one row per event (`people_detection`, `motion_detection`, `tamper_detection`, `sound_detection`) with `enabled` |
| `getSdCardStatus` | `harddisk_manage.hd_info[0].hd_info_1`: `status` `offline`, space fields in `0B` |
| `getRecordPlan` | `record_plan.chn1_channel`: `enabled` `off`, each day a JSON string of ranges (`["0000-2400:2"]`) |
| `getDayNightModeConfig` | `image.common`: exposure, white balance, `inf_type`, `wtl_type`, thresholds, `smartir`, `style` |
| `getNightVisionCapability` | `image_capability.supplement_lamp`: `supplement_lamp_type` `[infrared_lamp, white_lamp]`, `night_vision_mode_range` `[inf_night_vision, wtl_night_vision, md_night_vision]` |
| `getPresetConfig` | `preset.preset`: parallel arrays `id`, `name`, `read_only`, `position_pan`, `position_tilt`, `position_zoom` (pan and tilt are floats like `-0.139126`) |
| `getSmartTrackCapability` | `smart_track.smart_track_capability`: `people_support` `0`, `pet_support` `0`, `vehicle_support` `0` |
| `getLedStatus` | `led.config.enabled` `on`/`off` |
| `getWhitelampConfig` | `image.switch`: `wtl_force_time` `300`, `wtl_intensity_level` `3`, `night_vision_mode` `inf_night_vision`, `rotate_type`, `flip_type`, `ldc`, `image_scene_mode`, `overexposure_people_suppression`, schedule times |
| `getWhitelampStatus` | `{status, rest_time}`: the manual spotlight's state and remaining seconds |
| `getWhitelampCapability` | `image_capability.white_lamp`: `reverse_support` `1`, `time_limit_support` `1`, `time_limit_max_sec` `3600`, `wtl_intensity_range` `5` |
| `getAudioConfig` | `audio_config`: `speaker` (`volume`, `mute`, `output_device_type`), `microphone` (`sampling_rate`, `encode_type` `G711alaw`, `volume`, `noise_cancelling`, `bitrate`, `echo_cancelling`), `record_audio` |
| `getVideoQualities` | `video.main`: `quality` `5`, `bitrate` `1228`, `frame_rate` `65551`, `encode_type` `H264`, `resolution` `2304*1296`, `bitrate_type` `vbr` |
| `getVideoCapability` | `video_capability.main`: `encode_types` `[H264, H265]`, `resolutions` `[2304*1296, 1920*1080, 1280*720, 640*360]`, `bitrates`, `bitrate_types`, `qualitys` `[1,3,5]`, `minor_stream_support` `1` |
| `getTimezone` | `system.basic`: `timing_mode` `ntp`, `zone_id` `Europe/London`, `timezone` `UTC-00:00` |
| `getAlertTypeList` | `msg_alarm.alert_type.alert_type_list`: `["Siren", "Emergency", "Red Alert"]` |
| `getOsd` (`name: logo`) | `OSD.logo`: `x_coor` `0`, `y_coor` `9150`, `enabled` `on` |
| `getCloudConfig` | `cloud_config.upgrade_info`: `type`, `location` |

**Reads that refused.** `getVehicleDetectionConfig`, `getPetDetectionConfig`, `getLinecrossingDetectionConfig`, `getWhitelampConfig` with `image.name.supplement_lamp`, `getMediaEncrypt`, `getFirmwareAutoUpgradeConfig`, `getDiagnoseMode` answer `-40101` with these parameters; `getSirenConfig`, `getSirenStatus`, `getLightTypeList`, `getNightlightStatus`, `getAllChnInfo`, `getMotorCapability` under every name tried answer `-40210`; `getWhitelampStatus` with `wtl_status` answers `-40106`, its real key being `get_wtl_status`. So this model has no vehicle, pet or line-crossing detection, no separate siren module (the siren lives in `msg_alarm`), and no nightlight module.

**The names that were wrong at first.** From pytapo's source: the LED is `getLedStatus`/`setLedStatus` under `led.config`; the spotlight is `getWhitelampConfig` under `image.switch`, its manual trigger `reverseWhitelampStatus` under `image.reverse_wtl_status`, its state `getWhitelampStatus` under `image.get_wtl_status`; audio is `getAudioConfig` with an inner `method: "get"` beside `audio_config`; video is `getVideoQualities`/`getVideoCapability`; the timezone is `system.basic`; the preset methods are `addMotorPostion` (the firmware's own typo), `deletePreset` under `preset.remove_preset`, `motorMoveToPreset` under `preset.goto_preset`; a PTZ step is `relativeMove` under `motor.movestep.direction`, where 0 and 180 step horizontally and 90 and 270 vertically.

**Inputs that take, read back, and restore.** Each was written, confirmed by a fresh read, and put back:

| Input | Write |
|---|---|
| Privacy | `setLensMaskConfig` `lens_mask.lens_mask_info.enabled` |
| Motion sensitivity | `setDetectionConfig` `motion_detection.motion_det` (`enabled`, `sensitivity`) |
| Person detection | `setPersonDetectionConfig` `people_detection.detection` (`enabled`, `sensitivity`) |
| Tamper detection | `setTamperDetectionConfig` `tamper_detection.tamper_det` (`enabled`) |
| Siren volume | `setAlertConfig` `msg_alarm.chn1_msg_alarm_info.alarm_volume` |
| LED | `setLedStatus` `led.config.enabled` |
| Speaker volume | `setSpeakerVolume` `audio_config.speaker.volume` `0..100` |
| Spotlight | `reverseWhitelampStatus` `image.reverse_wtl_status` toggles it on for `wtl_force_time` seconds (300 default, 3600 max) and off again |
| PTZ step | `relativeMove` `motor.movestep.direction` `0`/`90`/`180`/`270`, each one step |
| PTZ preset | `addMotorPostion` `preset.set_preset` (`name`, `save_ptz: "1"`) answers `{name, id}`; `motorMoveToPreset` `preset.goto_preset.id`; `deletePreset` `preset.remove_preset.id` (a list) |
| Timezone | `setTimezone` `system.basic`: `timing_mode` `ntp`, `zone_id` (Olson id), `timezone` (`UTC-08:00`); sent by setup from the phone's zone |

The setters accept the partial object the read shape shows and answer `error_code` 0; the read-back is the proof. A short write answers `-40210` like any unknown name. The spotlight toggle and the PTZ steps were each reversed in the same run, and the preset created, visited and removed, so nothing is left on the camera.

**Siren, untested:** `play_alarm` exists in the community clients and takes `alarm_duration`, `alarm_type` (one of Siren, Emergency, Red Alert) and `alarm_volume`. It was not fired, since it makes noise in the room.

**The zone is set by setup now.** The camera's own zone was the factory `Europe/London`; the Tapo driver sends `setTimezone` with the phone's zone id and its offset (`phoneZone`, DST included) after the credential changes and before `connectAp`, and logs what the camera answered without failing the hand over a refusal. This unit reads `America/Los_Angeles` `UTC-08:00` and its clock shows local time. The offset is written once, so a DST change leaves that field an hour off until something rewrites it; the zone id is what decides the timestamps, and NTP keeps the clock exact.

**Still open.** Whether detections are only pollable (`getLastAlarmInfo`) or pushed, since no event channel has been found; the record plan write, which needs a card; the image switches behind `setWhitelampConfig` `image.switch` (`rotate_type`, `flip_type`, `ldc`, `night_vision_mode`, `image_scene_mode`); and the manual siren.
