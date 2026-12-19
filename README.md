# Real War — local-only AR laser tag for Android

[![Android CI](https://github.com/aryankinha/Real-War-ARVR/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/aryankinha/Real-War-ARVR/actions/workflows/ci.yml)

Personal, friends-only AR laser-tag game. Native Kotlin + ARCore + LiteRT + Nearby Connections, Filament for the 3D UI stage only (no game engine), no cloud, no accounts, no anti-cheat.

**Core principle:** player identity comes from shared phone poses. A shot is a ray against peers' body capsules interpolated to the camera-frame timestamp. A person detector (YOLO26n) and ARCore Depth can only **veto** a geometric hit; they never create one. A person at the crosshair who matches no in-game player is a bystander and never registers.

Source of truth: [`docs/LIGHTS_WAR_AR_SPEC.md`](docs/LIGHTS_WAR_AR_SPEC.md) (copy of the root spec). Gate evidence: [`docs/measurements.md`](docs/measurements.md). Reference-game reverse engineering: [`docs/LIGHT_WARS_REVERSE_ENGINEERING.md`](docs/LIGHT_WARS_REVERSE_ENGINEERING.md).

**Look & feel (updated 2026-12-19):** bright **Cobalt** tactical FPS look (royal/cerulean backdrop with skyline + light shafts, vivid orange accent, Barlow Condensed headings, system sans body, JetBrains Mono numerals), plus the full-screen **3D weapon viewmodel** on Solo and AR: measured centre-reload choreography (lift / canted hold / swing right-down / centre mag-rack work / second dip / settle), aim-down-sights pose blending, spring recoil with full-auto burst ramp, idle breathing and look-drag sway (see `docs/GUN_VISUALS_IMPLEMENTATION.md`). Three original procedural PBR weapons (MK-17 PULSE carbine, RAPTOR-50 scoped rail rifle, HORNET-9 autocarbine) rendered live with Filament; original procedural quadcopter drone art for the new **AR Drone Solo**. No Light Wars assets are bundled.

## New in this branch (2026-12-19)

- **Camera colour hits (default, no poster, no line-up):** each player wears a different bright solid colour on the chest (red, blue, green, yellow, purple, pink, cyan, orange). The host gives everyone a colour in the lobby (CHANGE MY COLOUR to swap). Aim the + at a person and fire: the phone's person detector finds the body under the crosshair, reads the torso colour, and the colour owner loses health. Aim at the top of the body for a headshot. The front-most (largest) person under the + is the one you hit, so if dead player A is standing in front of B, or B is hidden behind a wall and only A is visible, the shot is a miss and B is untouched. Teammates, your own colour, unclear colours and colours nobody wears are also misses. Turn it off in Settings > Camera colour hits to go back to the position-based mode. Medkits and ammo crates still need ALIGN (or the poster) because they have fixed spots in the room.
- **Shots can't pass through bodies:** a dead player (still standing in the room, out of the game) or a teammate now blocks the shot, so a live player behind them is never damaged. B shooting dead A never touches C.
- **Medkits and ammo crates in the room:** the host places 2 medkits (+50 HP) and 2 ammo crates (+2 spare magazines) around the play area in front of the ALPHA poster. Walk within ~0.9 m to grab one; they respawn after 20 s. A compass on the HUD points to the nearest one you need.
- **Spare ammo:** you spawn with 3 spare magazines; the HUD shows `magazine / spare`. Run dry and you need an ammo crate.
- **Room codes:** the host sees a 6-digit code; friends type it (older letter codes and IPs still work). Up to 8 players on the same Wi-Fi or hotspot.
- **Match report:** K/D, accuracy, damage dealt and taken, best streak, medkits and ammo packs, plus full 8-player standings.
- **No printing needed:** everyone stands on the same spot, aims the + at the same wall mark and taps ALIGN HERE. The printed poster is now optional (more accurate). Also fixed: ARCore's image axes (+Y = image normal) are now converted to the poster frame (+Y up), so poster-calibrated players stand upright in the shared frame.
- **Rapid fire:** every gun keeps firing while FIRE is held, at its own rate. The AR-556 is the default and fires about 750 rounds a minute.
- **Clean AR view:** the 3D gun model is hidden in AR by default (Settings > Show gun in AR).
- **Profile:** name, region and a rank (RECRUIT to GENERAL) earned from lifetime eliminations, shown on Home.
- **Screen previews without a phone:** `./gradlew :app:testDebugUnitTest --tests '*ScreenPreviewsTest*'` writes PNGs to `app/build/previews/` (Robolectric + Roborazzi).
- **Simple lobby:** just HOST GAME and JOIN GAME (Wi-Fi by default, with a "No Wi-Fi?" link for direct phone-to-phone mode). Room codes are 6 digits, e.g. `018 068` (last two parts of the host's Wi-Fi address; the joiner's phone fills in the rest).
- **How to play guide:** shown the first time you open Choose Mode, and from HELP in the AR lobby. It walks through printing Poster A (A3, or A4 with "fit to page"), mounting it, scanning, hosting/joining and playing. Poster B is optional.
- **Home-room arena:** medkits and ammo crates now sit within about 1.3 m sideways and 3.4 m out from Poster A.
- **Tap to join:** a host on the same Wi-Fi or hotspot broadcasts its room; friends on the UDP Join tab see `NAME 3/8` buttons and tap one. No typing. If the router blocks broadcasts, the room code still works.
- **15-gun armory:** pistols, a revolver, SMGs, rifles, a bullpup, shotguns, a DMR, a sniper and an LMG, each with its own damage, fire rate, magazine, reload and effective range (original names and models).
- **Damage falloff and headshots:** full damage inside a gun's range, dropping to half at twice the range; hits on the top 28 cm of the body capsule do 1.5x damage.
- **Kill streaks and spawn shield:** DOUBLE KILL, TRIPLE KILL, RAMPAGE, UNSTOPPABLE, LEGENDARY callouts; a respawned player is shielded for 2 s (ends early if they fire).
- **Realistic gun finishes:** black anodised aluminium, polymer, parkerised steel and FDE accents instead of glowing orange strips (original models).

## Status at a glance

| Area | State |
|---|---|
| Builds | `:core` (JVM), `:replay` (CLI), `:app` debug + signed release APK |
| Automated tests | **119 core JVM tests** (20 classes) + **20 app unit tests** (2 classes: `ArModelsTest` 7, `DroneSoloSimTest` 13); 2 emulator instrumented tests (real LiteRT YOLO26n inference) |
| Emulator-verified | 3D pass (release APK, 81 MB): Home 3D weapon stage, Armory stage + stat bars + cards, Rankings, Guide/Field Manual, Settings, Network Lab, Device Check (T3), Choose Mode, safety modal, Solo Training HUD + 3D viewmodel firing/ammo (17→15/17) + death overlay + pause sheet + end-run confirm, camera-permission sheet + T3 ARCore gate; zero crashes. Earlier pass also ran the YOLO self-test + 3-bot match. |
| Verified on owner phone | OnePlus CPH2585 (Android 16, T1). **Gun-visuals + AR Drone Solo release `c8920e11…`** (installed 01:59): new procedural weapon models on Home & viewmodel; **AR Drone Solo played live on the phone** — live camera + ringed quadcopter drones, Wave 3→4, 12 kills, SCORE 4,100, HORNET-9 hold/reload HUD, 0 FATALs. Earlier passes verified: "Tactical Slate" UI + logic-hardened release `63eeeb94…` (supersedes UI v3 `7aafc330…`): REAL WAR header, Home with HORNET-9 3D hero, Armory, Choose Mode, Solo (`HIT GHOST -22`, `4 ELIMS · 00:16 · HORNET-9`, 0 crashes), live-camera AR lobby (`Searching for a feature-rich poster…`), `LEAVE AR SESSION?`. Earlier UI v3 pass verified: Home warm-lit 3D hero, Armory (TRY/EQUIPPED visible on 792×360 dp), Choose Mode, Solo (geometry-only bots with grace, 2 shots 17→15/17, bot hit −34, respawn refill, pause sheet, BANK & EXIT partial run in Rankings), Device Check T1, AR lobby v3 + UDP room open (`ROOM OPEN · UDP host :47800`, LINKED, RTT 0.0 ms). Earlier sessions: live TRACK OK 56–61 fps, Depth 0.5 m, detector 10 Hz ≈12–15 ms GPU. Zero crashes. See `docs/measurements.md` and `docs/screens/arvr_v3_verify_*.png`. |
| Physical-phone gates (poster scan/calibration/ghost drift, 2-phone host-claim re-verify, 4-phone network benchmark, 4-player match, 10-min session) | **UNVERIFIED** — tooling is built and ready; the owner phone is attached (T1) but no second ARCore phone or physical poster test has been run |

Do not read "built" as "measured on phones": read `docs/measurements.md` for what was actually measured vs simulated vs unverified.

**Game-logic accuracy audit (2026-12-18):** a full pass over `core/**`, `replay/**` and the non-UI app packages fixed two Critical integrity bugs (Solo bot damage was an RNG roll rather than shared-pose geometry; the AR host trusted a client's claimed target without geometric re-verification) plus per-player loadouts, host shot-authorisation, wrong-attacker feedback, Solo fairness/pause/banked-run fixes, timestamp-overflow/NaN guards, aim-pixel ray and wire/JSON fuzz hardening. Findings, fixes and remaining items: [`docs/GAME_LOGIC_AUDIT.md`](docs/GAME_LOGIC_AUDIT.md). Follow-up: host-authoritative **AR ammo/reload** (GL-19), HORNET-9 full-auto hold-to-fire hooks, reload/aim animation state and per-weapon aim/recoil metadata; gun-motion reference study in [`docs/LIGHT_WARS_GUN_MOTION_SPEC.md`](docs/LIGHT_WARS_GUN_MOTION_SPEC.md) and more-games study in [`docs/MORE_GAMES_REVERSE_ENGINEERING.md`](docs/MORE_GAMES_REVERSE_ENGINEERING.md). Gun-visuals pass (2026-12-19): [`docs/GUN_VISUALS_IMPLEMENTATION.md`](docs/GUN_VISUALS_IMPLEMENTATION.md), [`docs/DRONE_SOLO_MODE.md`](docs/DRONE_SOLO_MODE.md), [`docs/ASSETS.md`](docs/ASSETS.md).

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

1. **Solo — AR Drone Assault** (default when ARCore + camera are available): live camera view of your real room with world-anchored virtual drones, wave defense (Wave 1 = 3 drones, +1 per wave), geometry-only centre-ray hits, equipped weapon stats (auto/manual reload, HORNET-9 hold-to-fire), HP/score/wave HUD, hit markers, tracers, damage vignette, pause and local run banking. Backed by ARCore session + original Compose vector art; see `docs/DRONE_SOLO_MODE.md`. If ARCore is unavailable (emulator/T3) or camera permission is denied, SOLO falls back to the **offline Solo Sim** below.
2. **Solo Training Sim (fallback)** — offline 3-bot FFA training used automatically when ARCore or camera permission is unavailable. Uses the real `GameEngine` + `HitResolver`, geometry only. Bots fire geometry-only `BotShotSolver` shots (Gaussian aim error scaled to capsule half-width; only a `HitResolver` HIT applies) with a fixed 34 dmg loadout, 1.4–2.4 s cadence, 4.0–5.5 s opening grace, hold fire while you're down and 2.7–3.6 s respawn grace. Landscape HUD: full-screen 3D viewmodel with recoil/reload/ADS animation, ammo ticks, reload chip, hold **AIM** to focus, press **FIRE** (hold for HORNET-9 auto), magazine auto/manual reload, hit markers/casings/tracers/camera kick. Pause freezes match clock/cooldowns/respawns/reload; BANK & EXIT banks a partial run. Finished runs save to local Rankings.
3. **Deploy // AR Match** — opens the AR session. Print `print/poster_main_A3.pdf` (ALPHA) and `print/poster_far_A3.pdf` (BRAVO) at 100 % A3. Mount A at eye level (origin), B 8 m behind the start facing the same way (re-sync anchor). Scan a poster on every phone. Open a **UDP Host** room (share the IPv4 shown) or use **Nearby Host/Join**, then host starts a 2v2 TDM once a client is linked. Clients auto clock-sync to the host. Firing before match start is **Free-fire check** (resolves/logs, no damage). Debug overlay toggle (`DBG`) shows FPS, tracking, depth, thermal, detector, RTT, intrinsics/timestamp source, last veto.
4. **Network Lab** — M3 benchmark. Modes: UDP Host / UDP Join / Nearby Host / Nearby Join / Localhost self-test. Rate 20/30 Hz, duration 30 s / 60 s / 5 min. Clients measure RTT p50/p95/p99, jitter, loss and report to host; every run is logged.
5. **Device Check** — M0 probe: ARCore availability, Depth, all camera configs (CPU image/GPU texture/fps/depth sensor), 60 fps, thermal API/status/headroom, battery; tier T1/T2/T3; CSV/JSON export; YOLO26n self-test on a bundled people photo with preview boxes.
6. **Field Manual** — hit pipeline, poster setup/share, network, rules, tiers, safety, assumptions.
7. **Settings** — callsign, audio/haptics, debug overlay, detector enable, thermal governor, veto policy (AUTO/STRICT/LENIENT), strict distance, depth base margin, body calibration summary/reset.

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
- 3D: Google **Filament 1.71.5** (`filament-android`, `gltfio-android`, `filament-utils-android`, Apache-2.0). `app/src/main/assets/models3d/*.glb` (MK-17 PULSE, RAPTOR-50, HORNET-9, drone_quad) are **original procedural PBR models** generated by `tools/ui3d/forge.py` + `build_models.py` (see `docs/ASSETS.md`, `assets/models3d/CREDITS.txt`); earlier revisions were Kenney "Blaster Kit" (CC0 1.0) derivatives and Kenney remains credited for the lineage. Studio environment map `assets/env/studio_ibl.ktx` was generated procedurally. Backdrop photo is Unsplash-licensed; cards, emblems, icons, drone and HUD art are original.
- YOLO26n (Ultralytics, exported to LiteRT; the bundled model weights remain subject to Ultralytics' licensing terms, AGPL-3.0 for open-source use) and `bus.jpg` test image from Ultralytics assets; posters use Unsplash-licensed photographs (free to use); ARCore, LiteRT and Nearby Connections are Google libraries. See `docs/measurements.md` for versions.
- Reverse-engineering notes (Light Wars AR and other games) are behavioural studies only; no third-party APKs, extracted assets, code, audio or trademarks are included in this repository.

## Repository scope (public mirror)

This repo holds the app source, tests, docs and our own screenshots. Excluded via `.gitignore` and kept local only: signing keys (`keystore/`, `keystore.properties`), the `reverse-engineering/` workspace (third-party APKs/assets/venvs), build outputs, local model downloads, and captures that show a live camera view of the owner's room. `app/src/main/assets/models/yolo26n.tflite` (required by the detector at runtime) is intentionally tracked.
