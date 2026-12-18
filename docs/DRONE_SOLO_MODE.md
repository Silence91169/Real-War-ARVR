# AR Drone Solo — "Drone Assault" (Light Wars-style real-room solo mode)

Owner request: Light Wars AR's Solo is not a flat arena — it is an **ARCore camera view of your real
room with virtual drones flying in it**. Real War's Solo is now that mode by default (original
implementation; no Light Wars art/code/audio). The earlier offline simulated arena remains as the
automatic fallback on devices without ARCore / camera permission (emulator, Tier T3 phones).

## Flow

`Home → PLAY → Choose Mode → SOLO` ("AR drones · real room · wave defense") → `ArSoloScreen`:

1. ARCore availability is checked first (`ArCoreApk.checkAvailability`). Only `SUPPORTED_INSTALLED`
   proceeds; `UNSUPPORTED_*`, `SUPPORTED_NOT_INSTALLED`, `APK_TOO_OLD` or a check timeout
   auto-route to the offline simulator (`Screen.SoloSim` → existing `SoloGameScreen`).
2. Camera permission is requested once; denied → gate with **Ask again / Open app settings / Use
   Offline Sim / Back**.
3. ARCore session starts on a `GLSurfaceView` camera background (own `DroneSoloRenderer`, adapted
   from the AR lobby renderer; no network, no room, no detector/depth veto needed — drones are
   virtual). Once tracking is good, **WAVE 1 starts automatically**.
4. Tracking loss pauses the simulation (camera preview stays live) with a hint; it resumes when
   tracking returns. Backgrounding auto-pauses and shows the pause sheet on return.

## Gameplay rules (original)

- **Drones:** wave `N` contains `2 + N` drones (W1 = 3), max 7 alive at once, waves 6+ keep
  reinforcing. Drone HP = `60 + 12·N` (W1 = 72). Anchors spawn 2.45–4.95 m from the camera within
  ±26° yaw and ±1.05 m eye height, so a centre-slot drone sits above the weapon viewmodel; drones
  hover/orbit/bob around their anchor and face the player. Rendered as original vector quadcopters
  (body, arms, spinning rotors, ember accents, shield ring = projected hit sphere, HP arc).
- **Hits = geometry only:** tapping FIRE casts a ray through the AR camera centre
  (`CameraModel.rayThroughNormalized(0.5, 0.5)`) and takes the **nearest** drone whose 0.42 m hit
  sphere is intersected within 8 m. No RNG hit rolls or aim assist; the shield ring is the hit
  sphere projection.
- **Weapons:** equipped `Weapons.byId(settings.weaponId)` — damage, cooldown, mag size, reload time
  and `autoFire` are used exactly. Auto-reload on the last round, manual reload via the chip (also
  during intermission), dry-fire click, HORNET-9 press-and-hold fire (released/blocked on reload,
  wave clear, death, pause, tracking loss — no latched trigger).
- **AIM:** hold-to-aim visual tightening (compact reticle + edge tunnel + lock highlight); AR
  pointing is physical phone orientation, so no scene zoom.
- **Drone attacks:** windup 950→800 ms telegraphed by a red glow/beam + edge arrows for off-screen
  attackers, then deterministic damage 8→12 (`min(12, 7 + wave)`) at 4.8→2.4 s intervals unless the
  drone is destroyed first. Player HP 100, +10 on wave clear (capped at 100); HP 0 ends the run.
  Killing a drone during windup cancels its shot.
- **Waves & score:** kill = `100 × wave`; wave-clear bonus = `250 × wave`; WAVE / WAVE CLEAR italic
  banners; 2.2 s intermission; 10 s/… wave pacing tuned for ~10–25 s per wave.
- **Banking:** on elimination or PAUSE → BANK & EXIT → LEAVE, a run is recorded once via
  `settings.recordSoloRun(SoloRunRecord(...))` (kills = drones destroyed, shots, accuracy, weapon,
  duration) and a `drone_solo_end` telemetry event logs wave/score/kills/shots. So drone runs appear
  in local Rankings.

## HUD & feedback (Compose overlay over the AR view)

- Full-screen transparent **3D viewmodel** with the shared animation engine (reload choreography,
  ADS pose, recoil, burst ramp, equip, sway) — reload timestamps converted from the paused-aware
  sim clock to uptime.
- Pause circle (top-left) → flat pause sheet: RESUME / RESTART / BANK & EXIT → END THIS RUN?
  STAY / LEAVE; sound & haptics toggles; pause freezes sim timers and attacks (camera preview
  stays live by design).
- HP number + vertical rail with damage vignette; wave + score + DRONE ASSAULT micro-label.
- Ammo digit + segmented ticks (amber at ≤30 %, red at 0, amber ghost ticks while reloading),
  reload progress bar, reload chip, FIRE disc (label RELOAD + arc while reloading, ember ring ready).
- Crosshair/hit feedback: centre reticle, 4-stroke hit X, floating `+score`, tracers, kill-burst
  particles, off-screen attack edge arrows, tracking hints ("move phone slowly / more light").
- Sheets: run-over results (wave reached, kills, accuracy, score, shots) with TRY AGAIN / LEAVE.

## Files

- `app/src/main/java/com/realwar/app/drone/` — `DroneSoloModels.kt`, `DroneHitMath.kt`,
  `DroneSoloCameraMath.kt`, `DroneSoloSim.kt` (pure, JVM-tested), `DroneSoloArt.kt` (Canvas
  quadcopters/FX), `DroneSoloRenderer.kt` (GL camera background), `DroneSoloController.kt` (ARCore
  session + frame loop + permissions/lifecycle).
- `app/src/main/java/com/realwar/app/ui/screens/ArSoloScreen.kt` — gate/fallback, AR scene canvas,
  viewmodel, HUD, pause/confirm/results/error sheets.
- `app/src/main/java/com/realwar/app/MainActivity.kt` — `Screen.Solo → ArSoloScreen`,
  `Screen.SoloSim → SoloGameScreen` fallback.
- `app/src/main/java/com/realwar/app/ui/screens/ChooseModeScreen.kt` — Solo card copy.
- `app/src/test/java/com/realwar/app/drone/DroneSoloSimTest.kt` — 13 unit tests (projection math,
  ray-sphere nearest/miss/behind/range, spawn envelope, weapon cadence/ammo/reload/dry-fire, kills/
  scoring, wave clear/heal/intermission, waves 1–6 scaling/cap, telegraph→damage→death determinism,
  aiming, seed determinism).
- Optional original quadcopter GLB `app/src/main/assets/models3d/drone_quad.glb` (built by
  `tools/ui3d/build_models.py`; not wired into the vector scene yet).

## Verification status

- `:core:test` 119/119, `:app:testDebugUnitTest` 20/20 (7 `ArModelsTest` + 13 `DroneSoloSimTest`),
  `:app:compileDebugKotlin` clean.
- **Emulator (API 36 AVD, no ARCore):** tapping SOLO auto-falls back to the offline Solo sim —
  verified running with the new procedural weapon models and full-screen viewmodel.
- **Physical OnePlus CPH2585 (release `c8920e11…`, Android 16, ARCore 1.58): VERIFIED LIVE.**
  Installed at 01:59:35; Home → PLAY → SOLO → camera permission already granted → ARCore session
  started (`SCANNING ROOM` / `MORE LIGHT NEEDED` hint while the view was dark/untextured), then
  tracking locked and the game ran in the real room. Observed live on the phone: original orange
  ringed quadcopter drones over the camera feed, WAVE 3 → WAVE 4 progression, `SCORE 1,850 → 4,100`,
  `KILLS 7 → 12`, `HOSTILES 3–6`, HP 87 → 67, HORNET-9 `9/24 → 24/24` rounds, WAVE / INCOMING
  banners, full HUD + viewmodel; transient tracking loss showed `TRACKING PAUSED · MORE LIGHT
  NEEDED` and resumed when tracking returned; **zero FATAL exceptions** (PSS ~413 MB during the AR
  session). The session was played on the owner's phone while this verification was running.
- Still worth tuning from real play: some drones cluster high/near the top HUD edge when close
  (spawn height/yaw envelope), and the AR match reload-viewmodel path still needs a 2-phone match.

## Not done / limits

- Drone rendering is 2D-projected vector art (no occlusion against room geometry or depth-driven
  hiding; drones draw over the camera view). `drone_quad.glb` is not yet rendered in-scene.
- No drone-vs-drone or physical-room-cover logic; attacks are telegraphed and deterministic, no
  line-of-sight occlusion by real furniture.
- No online leaderboard; runs save locally (Privacy unchanged: all on-device, no network).
