# M0 — Device Matrix

Gate: **every friend's phone classified into T1 / T2 / T3**.

Classification rule (from `docs/LIGHTS_WAR_AR_SPEC.md` §7.10 and `DeviceProbe`):
- **T1** — ARCore certified + Google Play Services for AR installed + Depth API (`AUTOMATIC`) supported. Full geometry + detector + depth veto.
- **T2** — ARCore certified + Play Services for AR installed, no Depth API. Geometry + detector veto; depth has no opinion.
- **T3** — No ARCore / not certified / ARCore package missing. Not a shooter; can use Solo Training, Network Lab, Device Check, replay and scoreboard.

## How to collect a row (per phone)

1. Sideload `realwar-*.apk` (release or debug).
2. Open **Device Check**. It probes: model, Android release/API, ABIs, RAM/cores, ARCore availability, Depth API, all supported camera configs (CPU image size, GPU texture size, fps range, depth sensor usage, facing), 60 fps availability, thermal API/status/headroom, battery/temperature.
3. Tap **Export CSV** (or JSON) and share/save the row; append it below.
4. The app writes the full profile to the session JSONL (`device_probe` event).

CSV columns: `captured_at, manufacturer, model, device, android, sdk, abis, cpu_cores, ram_mb, arcore_availability, arcore_installed, depth_supported, depth_note, tier, tier_reason, max_cpu_image, max_texture, supports_60_fps, camera_configs, thermal_api, thermal_status, thermal_headroom, battery_pct, battery_temp_c, errors`

## Collected rows

| Date | Owner / callsign | Phone model | Android (API) | ARCore | Depth | Max CPU image | 60 fps config | Thermal API | Battery temp | Tier | Notes |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 2026-12-18 | Automated emulator (`until_test`) | Google sdk_gphone64_arm64 (emulator) | 16 (API 36) | not installed / no ARCore | n/a | n/a | n/a | status + headroom | see row | **T3** | Emulator row — **not a friend phone**; measured via Device Check on emulator (see measurements.md). |
| 2026-12-18 | Aryan (owner) — **MEASURED on phone** | OnePlus CPH2585 (`OP5D35L1`) | 16 (API 36) | SUPPORTED_INSTALLED (ARCore 1.58.263130293) | **SUPPORTED** (AUTOMATIC) | 1920×1080 CPU (also 1280×720, 640×480; max TEX 1920×1080) | **NO** (all 3 configs report 30–30 fps) | status + headroom (API 30+) | 17 % at capture, thermal NONE, headroom 0.64 | **T1** | **MEASURED.** 16 GB RAM (15135 MB), 8 cores, ABIs arm64-v8a + armeabi-v7a + armeabi. All 3 camera configs report `depthSensorUsage=DO_NOT_USE` (no ToF sensor) — ARCore Depth still works via `AUTOMATIC` depth-from-motion (live depth seen). Real AR session: 56–60 UI fps, tracking OK, Depth 0.5 m returned, detector 10 Hz 0 persons / 11 ms GPU in the dark room. Screenshot `docs/screens/device_check_t1_real_phone.png`, `docs/screens/ar_lobby_real_phone.png`. |
| _pending_ | Friend 2 | _run Device Check_ | | | | | | | | | |
| _pending_ | Friend 3 | _run Device Check_ | | | | | | | | | |
| _pending_ | Friend 4 | _run Device Check_ | | | | | | | | | |

> Owner phone is measured and classified **T1**. The M0 gate is **not fully passed** until the real friend phone rows replace `_pending_` (3 more rows). The probe, classification and export tooling is built and verified; exact friend phone models are an owner-input blocker (spec §11) and were not invented.
