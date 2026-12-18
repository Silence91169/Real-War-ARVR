# Real War — local-only AR laser tag for Android

[![Android CI](https://github.com/aryankinha/Real-War-ARVR/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/aryankinha/Real-War-ARVR/actions/workflows/ci.yml)

Personal, friends-only AR laser-tag game. Native Kotlin + ARCore + LiteRT + Nearby Connections, Filament for the 3D UI stage only (no game engine), no cloud, no accounts, no anti-cheat.

**Core principle:** player identity comes from shared phone poses. A shot is a ray against peers' body capsules interpolated to the camera-frame timestamp. A person detector (YOLO26n) and ARCore Depth can only **veto** a geometric hit; they never create one. A person at the crosshair who matches no in-game player is a bystander and never registers.

Source of truth: [`docs/LIGHTS_WAR_AR_SPEC.md`](docs/LIGHTS_WAR_AR_SPEC.md) (copy of the root spec). Gate evidence: [`docs/measurements.md`](docs/measurements.md). Reference-game reverse engineering: [`docs/LIGHT_WARS_REVERSE_ENGINEERING.md`](docs/LIGHT_WARS_REVERSE_ENGINEERING.md).

**Look & feel (updated 2026-12-18, "Night Ops / Neon Arsenal" 3D pass):** landscape Light-Wars-style flow (HOME / ARMORY / RANKINGS / GUIDE tabs, weapon hero + PLAY, SOLO / FREE FOR ALL / TEAMS cards, local Rankings, safety sheet, pause & end-of-run sheets) rebuilt with real-time 3D and depth: each phone renders a **Filament 1.71.5 PBR weapon stage** on Home/Armory (turntable, drag-to-spin, fling inertia, tap pulse, holographic pedestal, procedural studio IBL), 3D-rendered thumbnails and mode art, a live **3D first-person weapon viewmodel** with recoil/bob/aim pull-in in Solo Training and AR HUD, an animated night-city backdrop with beams, motes and holo floor grid, glass HUD pods and corner-bracket chrome. Design/engineering notes: [`docs/UI3D_DESIGN.md`](docs/UI3D_DESIGN.md), research: [`docs/UI3D_RESEARCH.md`](docs/UI3D_RESEARCH.md). All models are original or CC0 (Kenney Blaster Kit, recoloured); no Light Wars assets are bundled.

## Status at a glance

| Area | State |
|---|---|
| Builds | `:core` (JVM), `:replay` (CLI), `:app` debug + signed release APK |
| Automated tests | **119 core JVM tests** (20 classes) + **7 app unit tests**; 2 emulator instrumented tests (real LiteRT YOLO26n inference) |
| Emulator-verified | 3D pass (release APK, 81 MB): Home 3D weapon stage, Armory stage + stat bars + cards, Rankings, Guide/Field Manual, Settings, Network Lab, Device Check (T3), Choose Mode, safety modal, Solo Training HUD + 3D viewmodel firing/ammo (17→15/17) + death overlay + pause sheet + end-run confirm, camera-permission sheet + T3 ARCore gate; zero crashes. Earlier pass also ran the YOLO self-test + 3-bot match. |
| Verified on owner phone | OnePlus CPH2585 (Android 16) re-checked **T1 Full AR + Depth**. **"Tactical Slate" UI** + logic-hardened release `63eeeb94…` (supersedes UI v3 `7aafc330…`): REAL WAR header, Home with HORNET-9 3D hero, Armory, Choose Mode, Solo (`HIT GHOST -22`, `4 ELIMS · 00:16 · HORNET-9`, 0 crashes), live-camera AR lobby (`Searching for a feature-rich poster…`), `LEAVE AR SESSION?`. Earlier UI v3 pass verified: Home warm-lit 3D hero, Armory (TRY/EQUIPPED visible on 792×360 dp), Choose Mode, Solo (geometry-only bots with grace, 2 shots 17→15/17, bot hit −34, respawn refill, pause sheet, BANK & EXIT partial run in Rankings), Device Check T1, AR lobby v3 + UDP room open (`ROOM OPEN · UDP host :47800`, LINKED, RTT 0.0 ms). Earlier sessions: live TRACK OK 56–61 fps, Depth 0.5 m, detector 10 Hz ≈12–15 ms GPU. Zero crashes. See `docs/measurements.md` and `docs/screens/arvr_v3_verify_*.png`. |
| Physical-phone gates (poster scan/calibration/ghost drift, 2-phone host-claim re-verify, 4-phone network benchmark, 4-player match, 10-min session) | **UNVERIFIED** — tooling is built and ready; the owner phone is attached (T1) but no second ARCore phone or physical poster test has been run |

Do not read "built" as "measured on phones": read `docs/measurements.md` for what was actually measured vs simulated vs unverified.

**Game-logic accuracy audit (2026-12-18):** a full pass over `core/**`, `replay/**` and the non-UI app packages fixed two Critical integrity bugs (Solo bot damage was an RNG roll rather than shared-pose geometry; the AR host trusted a client's claimed target without geometric re-verification) plus per-player loadouts, host shot-authorisation, wrong-attacker feedback, Solo fairness/pause/banked-run fixes, timestamp-overflow/NaN guards, aim-pixel ray and wire/JSON fuzz hardening. Findings, fixes and remaining items: [`docs/GAME_LOGIC_AUDIT.md`](docs/GAME_LOGIC_AUDIT.md). Follow-up: host-authoritative **AR ammo/reload** (GL-19), HORNET-9 full-auto hold-to-fire hooks, reload/aim animation state and per-weapon aim/recoil metadata; gun-motion reference study in [`docs/LIGHT_WARS_GUN_MOTION_SPEC.md`](docs/LIGHT_WARS_GUN_MOTION_SPEC.md) and more-games study in [`docs/MORE_GAMES_REVERSE_ENGINEERING.md`](docs/MORE_GAMES_REVERSE_ENGINEERING.md).

## Repository layout

```
docs/            spec copy, measurements, device matrix, assumptions/open questions, fine-tune guide, existing-app review
core/            pure Kotlin/JVM: math, pose history, clock sync, packets, transports, RoomNode, HitResolver,
                 DetectorVetter, DepthVeto, GameEngine, SharedFrame, ThermalGovernor, telemetry/replay models
app/             Android app (Compose UI, Solo sim, ARCore controller + GL renderer, LiteRT detector, Nearby, Network Lab)
replay/          offline replay CLI (re-runs HitResolver on exported JSONL shot logs)
tools/           poster generator, sound generator, YOLO26n export/fine-tune script
print/           print-ready A3 posters (PDF + 300 DPI JPG)
yolo26n.tflite   exported FP32 LiteRT model (also bundled in app/src/main/assets/models/)
```

## Build & run

Requirements: macOS/Linux, JDK 17, Android SDK 36 (`local.properties` with `sdk.dir`). Gradle wrapper 8.14.3; Kotlin 2.4.21; AGP 8.13.2.

```sh
./gradlew :core:test                     # pure logic + gate simulation
./gradlew :app:assembleDebug             # debug APK
./gradlew :app:assembleRelease           # signed with local keystore if keystore.properties exists
./gradlew :app:connectedDebugAndroidTest # detector tests on a connected emulator/device
./gradlew :replay:run --args="path/to/RW-*.jsonl"
```

Sideload `app/build/outputs/apk/release/app-release.apk` (~81 MB, signed with the local personal key in `keystore/realwar-release.jks`; credentials in `keystore.properties`) or the debug APK on friends' phones. ARCore-certified phones with Google Play Services for AR are required to shoot in AR; any Android 10+ phone can run Solo Training, Network Lab and Device Check.

## Using the app

1. **Deploy // AR Match** — opens the AR session. Print `print/poster_main_A3.pdf` (ALPHA) and `print/poster_far_A3.pdf` (BRAVO) at 100 % A3. Mount A at eye level (origin), B 8 m behind the start facing the same way (re-sync anchor). Scan a poster on every phone. Open a **UDP Host** room (share the IPv4 shown) or use **Nearby Host/Join**, then host starts a 2v2 TDM once a client is linked. Clients auto clock-sync to the host. Firing before match start is **Free-fire check** (resolves/logs, no damage). Debug overlay toggle (`DBG`) shows FPS, tracking, depth, thermal, detector, RTT, intrinsics/timestamp source, last veto.
2. **Solo Training Sim** — offline 3-bot FFA training using the real `GameEngine` + `HitResolver` with geometry only (no camera/depth veto, labelled `SIM · GEOMETRY ONLY`). Bots fire **geometry-only** shots: `BotShotSolver` aims a real camera pose at your body capsule with Gaussian yaw/pitch aim error scaled to the capsule's angular half-width, and only a `HitResolver` HIT applies damage (no RNG damage rolls). Bots use a fixed training loadout and pacing (1.4–2.4 s between shots, 4.0–5.5 s opening grace, hold fire while you're down, 2.7–3.6 s respawn grace). Landscape HUD: circular pause, vertical HP bar, bottom-centre weapon, top-right ammo, hold **AIM** to tighten FOV, tap **FIRE**; magazine auto-reloads. Drag to look; bots strafe and shoot back. Pause freezes match clock, cooldowns, respawns, reload and bot timers; pause sheet offers Sound/Haptics toggles, reset calibration and restart; BANK & EXIT / leaving mid-match banks a partial run (with duration). Finished runs are saved to local Rankings. Weapons: **MK-17 PULSE** (34 dmg, 450 ms, 17 mag), **RAPTOR-50** (50 dmg, 900 ms, 8 mag), **HORNET-9** (22 dmg, 280 ms, 24 mag) — Armory stats map directly into `GameEngine` per-player.
3. **Network Lab** — M3 benchmark. Modes: UDP Host / UDP Join / Nearby Host / Nearby Join / Localhost self-test. Rate 20/30 Hz, duration 30 s / 60 s / 5 min. Clients measure RTT p50/p95/p99, jitter, loss and report to host; every run is logged.
4. **Device Check** — M0 probe: ARCore availability, Depth, all camera configs (CPU image/GPU texture/fps/depth sensor), 60 fps, thermal API/status/headroom, battery; tier T1/T2/T3; CSV/JSON export; YOLO26n self-test on a bundled people photo with preview boxes.
5. **Field Manual** — hit pipeline, poster setup/share, network, rules, tiers, safety, assumptions.
6. **Settings** — callsign, audio/haptics, debug overlay, detector enable, thermal governor, veto policy (AUTO/STRICT/LENIENT), strict distance, depth base margin, body calibration summary/reset.

## Hit pipeline (why bystanders are safe)

```
camera frame f (t_f) ──► ARCore pose ──► shared frame (poster anchor) ──► PosePacket @20-30Hz (host clock)
peers' pose histories (1 s) + own snapshot
trigger ──► optimistic muzzle/haptic immediately
         ──► wait verdict window (~80 ms)
         ──► HitResolver:
               GEOMETRY (only hit generator): ray vs each eligible tracked peer's capsule at t_f
                 (interpolate; extrapolate ≤150 ms with ≤3 m/s; widen by slack)
                 no candidate ─► MISS
               DETECTOR VETO (YOLO26n on high-res crosshair crop):
                 person at crosshair matches target ─► confirm
                 person at crosshair matches nobody ─► BLOCKED_BYSTANDER
                 no person at crosshair ─► strict <15 m: BLOCKED_NO_PERSON; ≥15 m: lenient if pose confident
               DEPTH VETO (ARCore Depth at crosshair):
                 valid + confident + fresh + depth < targetDist − margin(d) ─► BLOCKED_OCCLUDER
                 otherwise no opinion (never blocks)
               HIT only if geometry exists and no veto blocks
         ──► client sends ShotEvent + HitClaim; host authorises the shot seq (tryFire) and re-resolves
             the claim ray geometrically against its own pose histories (HostClaimVerifier, nearest
             target, fresh frame) — a claim is rejected unless geometry confirms it on the host
         ──► host GameEngine.applyHit (authorised shot, alive, team, duplicate seq, shooter's own
             loadout damage/cooldown, respawn 3 s, first to 25)
             broadcasts HitAck (with real shooterId) + compact game_state (per-player loadout) at 4 Hz
         ──► every shot + per-second telemetry appended to JSONL; replay re-runs HitResolver
```

Body model: capsule height 1.72 m, radius 0.42 m; phone pose shifted back 0.50 m along horizontal forward and down 0.55 m (calibratable; spec initial guesses). Effective radius adds base 0.04 m + distance·0.007 rad (capped 0.25 m) + drift/low-confidence slack.

Defaults (owner answers still pending; isolated in `GameRules`/Settings): 4 players 2v2 (supports 2–8/FFA), indoor+outdoor, hitscan Pulse Rifle 34 dmg / 450 ms cooldown, 100 HP, 3 s respawn, 5 min or first to 25, any phone may host/hotspot.

## Privacy & limits

- All processing is on-device. No analytics, ads, accounts, cloud anchors or upload. Logs are JSONL in the app's private files dir, exportable only by explicit user share.
- Logs contain shot geometry, pose histories, detector boxes, depth samples, clock/thermal metrics — no images or audio.
- The app is a game, not a weapon. Play in a safe agreed area; bystanders never register and should never be targeted.
- Known limits: ARCore-certified phones only for AR; Depth weak beyond ~5 m; detector box association can confuse a bystander at the same distance as a target (depth/segmentation would be needed — M9 stretch); YOLO fine-tune on real friends pending; physical gates pending.

## Third-party assets

- Fonts: Barlow Condensed (Tactical Slate display, SIL OFL), Rajdhani (body/headings, SIL OFL), Chakra Petch, JetBrains Mono (SIL OFL; licenses in `app/src/main/assets/licenses/`).
- 3D: Google **Filament 1.71.5** (`filament-android`, `gltfio-android`, `filament-utils-android`, Apache-2.0). Weapon GLBs under `app/src/main/assets/models3d/` are recoloured/derived from Kenney "Blaster Kit" (CC0 1.0; see `assets/models3d/CREDITS.txt`). Studio environment map `assets/env/studio_ibl.ktx` was generated procedurally for this project. Backdrop photo is Unsplash-licensed (blue-tinted city skyline); cards, emblems, icons and HUD art are original.
- YOLO26n (Ultralytics, exported to LiteRT; the bundled model weights remain subject to Ultralytics' licensing terms, AGPL-3.0 for open-source use) and `bus.jpg` test image from Ultralytics assets; posters use Unsplash-licensed photographs (free to use); ARCore, LiteRT and Nearby Connections are Google libraries. See `docs/measurements.md` for versions.
- Reverse-engineering notes (Light Wars AR and other games) are behavioural studies only; no third-party APKs, extracted assets, code, audio or trademarks are included in this repository.

## Repository scope (public mirror)

This repo holds the app source, tests, docs and our own screenshots. Excluded via `.gitignore` and kept local only: signing keys (`keystore/`, `keystore.properties`), the `reverse-engineering/` workspace (third-party APKs/assets/venvs), build outputs, local model downloads, and captures that show a live camera view of the owner's room. `app/src/main/assets/models/yolo26n.tflite` (required by the detector at runtime) is intentionally tracked.
