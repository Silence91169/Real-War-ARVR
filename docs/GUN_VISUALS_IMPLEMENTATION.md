# Gun visuals & feel — implementation notes (2026-12-19)

Source of truth for the reference behaviour: [`LIGHT_WARS_GUN_MOTION_SPEC.md`](LIGHT_WARS_GUN_MOTION_SPEC.md).
Everything here is an **original** Real War implementation (own models, camera math, art, code); no
Light Wars assets, textures, animation clips or code were copied.

## 1. What is implemented

### 1.1 Viewmodel animation engine — `ui/gl/Stage3D.kt` (`WeaponStageView`, `WeaponViewmodel3D`)
The viewmodel is now a **full-screen transparent Filament layer** (the stage already cleared to
alpha 0) instead of a 46 %-wide bottom strip. The camera is positioned around the gun's bounding-box
centre so every motion is expressed in the measured **screen-space channels** from the spec:

- **Anchor-rig camera:** gun centre is anchored to a screen fraction `(ax, ay)` with scale `sc`;
  camera basis is yaw-left / pitch-up / roll around the gun; camera position = `C − xc·R − yc·U − d·F`
  with `xc=(2ax−1)·d·tan(vFov/2)·aspect`, `yc=(1−2ay)·d·tan(vFov/2)`, `d = 3.65·radius / sc`.
  Rest anchor `(0.605, 0.705)`; calibrated on the 2376×1080 (792×360 dp) frame so the rest gun spans
  ≈ 52–74 % W, 54–95 % H (reference bbox 48–73 % W, 49–100 % H, accent lock 60.5 %, 70.5 % H).
- **Reload choreography** (normalised `p = (now − reloadStartedAtMs) / reloadDurationMs`, driven
  per frame from `SystemClock.uptimeMillis()`): 20-key track from spec §10.5 — lift to centre-right
  at `p=0.07`, canted hold `0.10–0.20`, swing right-down to the far peak `p=0.43`, return to centre
  `p=0.70`, mag/rack work `0.80–0.85`, second dip `p=0.91`, upright settle to `1.0`.
  Per-channel: anchor dx/dy (tuned ×0.88 W / ×0.84 H for our model's anchor), roll −42…+18°,
  pitch, yaw, scale 1.20–1.34; smoothstep interpolation between keys. Duration = equipped weapon
  `reloadMs` (MK-17 1400, RAPTOR 1800, HORNET 1200 ms). ADS is dropped while reloading.
- **Recoil spring:** impulse per shot with `K=280`, `C=19` (ωn≈16.7 rad/s, ζ≈0.57 → peak ≈65–70 ms,
  90 % recovered ≈200–230 ms). Channels: up `0.35·kickPos` (peak +15 % H), right `0.010·kickPos`,
  pitch `30·kickRot` (≈14°), roll `5·kickRot`, yaw `±18·kickYaw` (alternating sign), scale
  `+0.60·kickScale` (≈+11 %). Full-auto burst ramp: `+0.14` per shot inside 1.6× cooldown, cap 1.45,
  reset after a pause. ADS attenuation ×0.72, per-weapon `recoilScale` (MK-17 1.00, RAPTOR 1.20,
  HORNET 0.60), equip ramp.
- **ADS / aim hold:** linear blend `ads` 0→1 over `aimMs` (enter), exit at 0.75×; forced exit in
  ≤80 ms when a reload starts. Per-weapon anchor/scale: MK-17 (50 %, 66 %, 1.12), RAPTOR (50 %,
  64.5 %, 1.16), HORNET (51 %, 67 %, 1.10); aim times 150/200/110 ms.
- **Sway / idle:** quaternion-free spring `K=196`, `C=21` (ω≈14 rad/s, ζ≈0.75) fed by look-drag
  deltas (`WeaponViewmodelHandle.onLookDelta`), clamped ±3.5 % of viewport; subtle idle breathing
  (±0.35–0.45 % at 0.78/1.47 rad/s); halved in ADS, ×0.2 during reload.
- **Quick-draw equip:** 420/520/340 ms per weapon; gun rises +35 % H from below with −25° yaw and
  −10° roll settle; ADS blocked until 60 % done; recoil damped until complete.
- **New `WeaponViewmodel3D` parameters** (all optional, source-compatible): `reloadSignal`,
  `reloadStartedAtMs`, `reloadDurationMs`, `reloadEmpty`, `aimMs`, `cooldownMs`, `autoFire`,
  `recoilScale`, `adsX`, `adsY`, `adsScale`, `equipMs`, `handle: WeaponViewmodelHandle?`.
  Helpers: `weaponAdsAnchor(weaponId)`, `weaponEquipMs(weaponId)`.
- `StageCore`/turntable rendering unchanged; Home/Armory hero now uses `autoSpinDeg = 0f`
  (static 3/4 hero with a brief load pulse, drag-to-inspect still works) per the reference.

### 1.2 Solo HUD & feedback — `ui/screens/SoloGameScreen.kt`
- Full-screen transparent viewmodel drawn between the arena Canvas and HUD controls; old 46 % strip
  + Compose `graphicsLayer` shot pulse removed.
- **Press/hold FIRE:** press fires immediately (no click-on-release lag); HORNET-9 (`autoFire`)
  holds via `controller.setTriggerHeld(true/false)` and repeats at cooldown; release/finally always
  clears the held state. Reload clears the trigger (no latched fire after reload).
- **AIM:** hold-to-aim; blocked while reloading; 30 % tighter look sensitivity while aiming.
- **ReloadChip:** circular outline rotate-arrow button above-right of FIRE when
  `ammoLeft < magSize && !reloading`; danger ring when empty; tap → `controller.reload()`.
- **FIRE while reloading:** disabled, label `RELOAD`, arc = elapsed `1 − reloadingFraction`.
- **Ammo thresholds (fractions of magazine):** low at ≤30 % → amber digits/ticks and `LOW AMMO` tag;
  empty → red digit, amber-ghost ticks, pulsing red `RELOAD` prompt near centre; reloading → amber
  remaining ticks + `RELOADING` tag. Full magazine ticks are bone-white (no tint).
- **Reticle:** hip = dim 2 dp centre dot only (reference has no hip crosshair); ADS = compact 4-tick
  reticle with gap expanding +6 dp on each shot (springs back ~140 ms); reticle hidden during reload;
  signal-coloured lock ring when a target is under the reticle.
- **Hit marker:** 4 diagonal strokes, scale 0.65→1.0 over 50 ms, hold to 140 ms, fade to 0 by 200 ms;
  ember for kills.
- **Casings:** pooled brass casing per shot (max 8 live), deterministic per shot index, arcing
  up-right from the ejection port with gravity + spin, fading out over 0.42 s.
- **Muzzle flash:** warm 45 ms flash + cross-streaks at the muzzle (overlay Canvas above the gun).
- **Shot tracer:** ember→bone line from muzzle to aim point (120 ms fade).
- **Visual-only camera kick:** arena/bots translate by a decaying pitch kick per shot (1.1° hip,
  0.75° HORNET hold, 0.7° ADS; ~0.3 s settle); hit geometry/aim ray is NOT altered.
- Damage vignette, countdown, pause/exit/end sheets unchanged (still the offline fallback sim).

### 1.3 AR HUD — `ui/screens/ArScreen.kt` (`ArMatchHud`)
- Viewmodel is full-screen and uses the **host-assigned loadout** (`Weapons.byIndex(self.weaponId)`).
- Host-authoritative ammo/reload wired to UI: `hostNowNs = elapsedRealtimeNanos + clock.offsetNs`;
  reloading when `self.reloadEndHostNs > hostNowNs`; viewmodel reload timestamps converted to uptime
  (`reloadStartedAtMs = uptime − (hostNowNs − reloadStartHostNs)/1e6`, duration `self.reloadMs`,
  empty = ammo 0). ReloadSignal = reloadStartHostNs ms.
- FIRE disc: press fires immediately; holds for `autoFire` weapons (`controller.setTriggerHeld`);
  disabled/label `RELOAD` + elapsed arc while reloading; enabled during cooldown so held fire works
  (ready ring/colour only when cooldown is 0).
- Ammo readout above FIRE (`ammo / mag`, amber ≤30 %, red at 0, `RELOADING` amber); reload chip
  (`controller.reload()`) when partial; lobby FIRE also supports hold-fire.
- Server gating: `canAct` (playing/alive/tracking/calibrated/room synced) + `!reloading` +
  `magSize == 0 || ammoLeft > 0`.

### 1.4 Controller / data hooks (ARVR files, earlier in this pass)
- `SoloMatchController`: `reload()`, `setTriggerHeld()`, `setAiming` gated by reload/death/pause,
  reload clears ADS + held trigger, `reloadWasEmpty`, `reloadStartedAtMs`, `reloadDurationMs`,
  `reloadCount`, measured fps, look sensitivity ×0.7 while aiming.
- `ArController`: host-authoritative magazines (`GameEngine`), `reload()`/`setTriggerHeld()`,
  `"reload"` control packet, immediate snapshot push on shot/reload start, client ammo prediction
  guard, `reloadStartHostNs`/`reloadEndHostNs` in snapshots.
- `Weapons.kt`: `aimMs`, `adsZoomAdd`, `recoilScale`, `autoFire` per weapon.

### 1.5 AR Solo "Drone Assault" (real-room drones)
See [`DRONE_SOLO_MODE.md`](DRONE_SOLO_MODE.md): ARCore camera view with virtual quadcopter drones
anchored in the real room, waves, score, health, reload, hit markers, casings/tracers, damage
vignette and original vector drone art — replacing the flat sim as the default Solo when ARCore +
camera are available; the offline sim remains the automatic fallback. `ArSoloScreen` now also uses
the full-screen viewmodel with this animation engine (reload timestamps converted from the paused-
aware sim clock to uptime; `aiming = sim.aiming && !reloading`; per-weapon anchors/aimMs/recoilScale/
equipMs).

### 1.6 Original procedural PBR weapon & drone models (`tools/ui3d/forge.py`, `build_models.py`)
Subagent "asset forge" rebuilt all 3 weapons and added an original quadcopter from scratch (no
third-party downloads; earlier Kenney CC0 derivatives fully replaced, lineage credited):
- **MK-17 PULSE** (646 KB): machined upper/lower receiver, anodized side plates, ejection port +
  serrated bolt, charging handle, vented 5-rib handguard with exposed barrel + ember charge strips,
  full-length Picatinny rail, reflex optic + iron sights, 3-baffle brake, skeleton stock, 30-rd
  curved magazine (node `magazine`) with ember baseplate/glow strips.
- **RAPTOR-50** (841 KB, 1.34 m): carbon-weave M-LOK forend, long rail, bolt raceway + steel bolt
  with ember knob, **lathed precision scope** (node `scope`: objective bell, coated lens, ember
  rings, knurled turrets, diopter, clamp rings), banded barrel + big brake, folded bipod, skeleton
  precision stock with bone cheek riser, box magazine (`magazine`).
- **HORNET-9** (595 KB, 0.61 m): twin ember anodized side panels, **round vented shroud** over
  barrel with glowing energy coils + twin tie rods, 3-baffle brake, angled foregrip, PDW skeleton
  stock, reflex optic + iron sights, long stick magazine (`magazine`).
- **drone_quad.glb** (504 KB, optional, not wired to the vector AR Solo yet): wedge hull, canopy,
  ember dorsal spine, sensor eye, 4 arms, landing skids, `rotor_1..4` pivoted motor/blade nodes.
- Embedded procedural PNG textures (`detail_base`, `detail_mr`, `carbon_base`); only extension
  `KHR_materials_emissive_strength`; validated `tools/ui3d/validate_glb.py` 0 errors/warnings;
  thumbnails regenerated (`res/drawable-nodpi/thumb_*.png`). Inventory & hashes: `docs/ASSETS.md`.

## 2. Testing & verification (so far)

- `:core:test` **119/119** (20 classes) — includes `GameEngineAmmoTest`, geometry/solver/engine tests.
- `:app:testDebugUnitTest` **20/20** (2 classes) — `ArModelsTest` (7) + `DroneSoloSimTest` (13).
- Emulator (API 36 AVD, 2400×1080, SwiftShader): Solo viewmodel renders full-screen with the
  original procedural MK-17 / HORNET-9 / RAPTOR-50 models (Filament loads all three: renderables
  2/2/3, bbox logged). Reload choreography (canted lift → swing right-down → centre/rack → settle),
  ADS pull-in with 4-tick reticle, HORNET hold-to-fire burst (24→9 ammo, burst recoil + casing),
  manual reload chip, FIRE progress arc, ammo threshold colours (amber ≤30 %, red at 0), pause all
  observed in screenshots/screen-recording frames (`docs/screens/gun_visuals_*.png|jpg`).
- AR Solo fallback verified on emulator: tapping SOLO with no ARCore routes straight into the
  offline Solo sim (no crash). AR match HUD changes compile + unit-tested; AR match still needs a
  second ARCore phone.
- **Physical OnePlus CPH2585 (release `c8920e11…`, installed 01:59:35):** the new procedural
  HORNET-9 model rendered on Home and in the AR Drone Solo viewmodel; SOLO launched the live ARCore
  drone mode and was played on-device (Waves 3–4, 12 kills, score 4,100 observed, zero FATALs).
  AR match HUD (ammo/reload chip/gating/hold-fire) still needs a second ARCore phone for a live
  match; it compiles and is unit-covered. The offline-sim Solo visuals were verified on the
  emulator (contact sheet + screenshots in `docs/screens/gun_visuals_*`).
- AR HUD logic is compile- and unit-tested; full match HUD requires a second ARCore phone.

## 3. Known limits / not implemented

- Reload left-hand/forearm overlay and per-weapon separable-magazine keyed drop (mag GLB node) are
  not animated yet; the whole-gun choreography is. Models carry a `magazine` node where separable.
- ADS on the AR match viewmodel stays `false` (AR aiming is physical phone pointing; no camera zoom).
- Tactical vs empty reload currently shares one choreography (empty/ tactical flag is passed and
  available for a hand/rack variation).
- Manual reload trigger is the reload chip; swipe-down-on-FIRE gesture was not added.
- Light Wars ADS FOV/pose could not be measured (dark-room gate in the reference); ADS anchors/zoom
  are original baselines from the spec.
- Audio uses the existing `SoundEngine` events (fire/hit/elimination/damage/ui) — no new gun sample
  assets were added.
