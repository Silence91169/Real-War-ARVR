# Light Wars AR — on-screen gun motion & feel: measured spec + original implementation plan

Status: research + implementation spec for **Real War** (UI-3D owns `Stage3D.kt`, `SoloGameScreen.kt`, `ArScreen.kt`).
Source of truth: on-device Light Wars AR **8.0.1** (`com.lasertag.lightwars`, OnePlus CPH2585, 2376×1080 landscape) plus supporting Unity asset inspection.
Everything Real War builds from this must be **original** (models, textures, audio, hand meshes, HUD art, code). This document only reproduces behaviour, timing and screen-space targets.

Evidence bundle: `reverse-engineering/lightwars/motion/` (clips, sheets, keyframes, `measurements.json`, `INDEX.md`). Asset findings: `reverse-engineering/lightwars/motion/analysis/asset_findings.json`.

---

## 1. Executive summary — what Light Wars actually does

| Area | What the reference does (short) | Confidence |
|---|---|---|
| **Home / armory hero** | Gun floats as a **static 3/4 hero render** left of centre over the city/class backdrop; **no auto-rotation, no visible idle float** (accent marker std 0.30 / 0.11 px, range 3 px x / 1 px y over 8.37 s). Home bbox ≈ 24–54 % W × 29–75 % H. | measured |
| **Gameplay rest pose** | First-person gun + right glove anchored bottom-centre/right; gun body ~52–66 % W, top ≈ 49 % H, grip/glove to bottom edge; orange slide/grip accent lock point at **60.5 % W, 70.5 % H**. **No persistent centre crosshair**. | measured / estimated bbox |
| **Fire cadence** | Single taps fire immediately; holding FIRE auto-fires at **305.5 RPM mean → 196.4 ms/shot** (armoury stat 306 RPM; 17-round mag empties in 2.55 s). | measured |
| **Recoil** | Each shot snaps the gun **up ≈ 15 % of screen height** (+0.3 % W right) in **65 ms**, then settles: 90 % recovered by **~198 ms**, visually at rest by ~0.30 s. Peaks look ~10–15 % larger (comes toward camera) and pitched up; automatic fire never fully recovers between shots, so the gun rides high and jumps every 196 ms. | displacement measured via accent marker; rotation/scale estimated |
| **Reload (the key one)** | On empty, after a short settle, a gloved **left hand enters from lower-left** and the gun **rolls/cants ~30–45° and rises to the centre-right**, held around 64–74 % W / 44–66 % H. It then swings far right/down (accent reaches 83.7 % W, 83.9 % H — near the FIRE button), returns to centre for “work”/rack with the left hand sweeping across, dips once more, then rotates upright and drops back to rest. **Reload motion = 2.14–2.17 s** for VIPER, ammo refills 0 → 17 at the end. Firing is locked out; FIRE dims; ammo ticks/digit go amber at ≤5 and red at 0; a red circular reload button appears above FIRE. | measured (+ asset clips match) |
| **Aiming / ADS** | Hold **AIM** (bottom-left circle) to aim; armoury stat **AIM 0.15 S** (VIPER). No Viper ADS animation clip exists → ADS is procedural (camera/viewmodel/FOV), with optic-zoom shader/asset strings (`GZoom`, `Holo`, `Aim`, `OpticBlend`, `scope_4x`, `LightWars/ScopeLens`) used for other guns. **Actual ADS FOV, pose, sensitivity and spread changes could not be captured** (dark-room gate, §6). | transition time + control measured; ADS look inferred |
| **Idle / look sway** | Very subtle: accent drift generally ≤10 px (≤1 % H) at ~0.15–0.3 Hz; std ≈ 1–3 px. No exaggerated breathing/bob. | measured (accent proxy) |
| **Muzzle / hit feedback** | From behind, **no prominent muzzle flare** is visible; instead each shot throws **brass casings up and to the right** (crossing near the ammo HUD), a warm **impact flash** at the hit point, a **red-orange 4-stroke hit X**, and target shield/armour ring. Red translucent edges when damaged. | visual, measured timing estimated |
| **HUD style** | Minimal circular outline buttons (AIM, FIRE), big ammo number + **17-segment vertical tick column** top-right, pause top-left, health rail + number left. Contextual controls: circular reload button appears above FIRE after any shot; red “RELOAD” prompt near centre when low/empty. | measured |

**Asset cross-check (supporting).** The Unity data pack contains the full first-person rig and `A_FP_WK-11_Viper_*` clips: `Idle_Pose` 0.1667 s, `Quick_Draw` 0.8333 s, `Reload_Tactical` 3.4667 s, `Reload_Empty` 4.1667 s. Armoury “RELOAD 1.78 S” equals the tactical clip played at **≈1.948×**; the empty clip at that speed is **2.139 s**, which matches the on-device **2.165 s**. So Light Wars plays the longer full empty-reload choreography at ~1.95× speed; its armory stat is the tactical reload. (It also links the third-party `RecoilAnimation.Runtime.dll` string in `libil2cpp.so`; parameters are unreadable because IL2CPP metadata is encrypted.)

---

## 2. Evidence base, method, and what is missing

### 2.1 Captures that worked

| File | What it contains | Notes |
|---|---|---|
| `motion/lw_home.mp4` | 8.37 s, 2376×1080, 495 native VFR frames (~59 fps; resampled to 503 frames at 60 Hz for analysis), home/hero screen, no input | Captured with scrcpy-server v3.3.3 (`--no-window -N --record ... --max-fps=60`). `adb shell screenrecord` itself is broken on this unit (SELinux denials for `screen_record`), so scrcpy was used. |
| `motion/lw_solo_fire_explore.mp4` | 15.73 s, 876 native VFR frames, median **60.08 fps**, Solo training AR with room-lit camera feed | Timeline: 0–1.0 s idle; 1.10 / 2.44 / 3.80 s single shots; 5.46–8.01 s hold-FIRE auto burst (14 rounds, mag empties); 8.25–10.40 s **empty auto-reload**; 10.415 s refill to 17/17; rest of clip bonus (not used for cadence). |
| `motion/lw_armory_reference.png` | Armoury stitched reference with VIPER stat panel | Same pose as home, class-coloured backdrop, stats panel. |
| `reverse-engineering/lightwars/screens/lw_solo3.png` | Solo blocked state (“MORE LIGHT NEEDED”) | Shows HUD with AIM/FIRE dimmed in dark-room gate. |
| `motion/sheets/*`, `motion/keyframes/*` | Curated contact sheets, 10 % grid keyframes, trajectory chart | See `motion/INDEX.md`. |

### 2.2 What did **not** work on device

- **AIM/ADS capture and manual-reload capture were blocked** once the room went dark: the rear ambient-light sensor read 0–4 lux, the AR camera preview went black, the game displayed **“MORE LIGHT NEEDED — Turn on a light or face a brighter area.”**, and both FIRE and AIM were dimmed and inert. A 22 s probe clip confirmed taps/holds/AIM did nothing (`lw_solo_probe.mp4`, discarded). The earlier room-lit clip did not include an AIM hold.
- `TRY` in Armoury did not open a usable trial range (taps produced no screen change; Founder's Deluxe upsell modal had to be dismissed first and then the button was unresponsive on this build/state).
- Phone state at end: Light Wars left via `am start com.realwar.app/.MainActivity`; Real War is foreground. No Light Wars data cleared, no system settings changed.

### 2.3 Measurement method (all reproducible)

Script: `motion/analysis/analyze_motion.py` → `motion/measurements.json`.

1. **Frame extraction:** native VFR frames + `ffprobe` PTS. Screen coords are pixels in 2376×1080; `_pct` values are normalised to width/height.
2. **Ammo / shot timing:** 17 fixed HUD tick slots at x 2204–2232, y centres 258…574; active if mean luma > 160 or saturated amber (R > 200, G > 150, B < 120). One frame = 16.7 ms at 60 fps. Cross-checked against crop strips (`sheets/07_ammo_hud_states.jpg`).
3. **Gun accent tracking:** orange accent pixels (R > 170, G 110–180, B 55–130, R−G > 42, G−B > 35), connected components, primary + nearby components → centroid, PCA angle, bbox. This is a **proxy marker** on the gun (rear orange block/slide highlights); it tracks translation precisely and hints at tilt, but it is not a rigid 3D pose. Rotation and scale numbers marked “estimated” come from visual review of gridded keyframes.
4. **Asset validation:** UnityPy 1.25.4 on `split_UnityDataAssetPack.apk → assets/bin/Data/datapack.unity3d` (extracted to a private temp folder). The first-person rig lives under `Arms/root/...`; animation bindings are CRC32 hashes of rig-relative paths, resolved against the serialised `Transform` hierarchy. `AnimationClip` streams were decoded (streamed cubic keys + dense + constant clips) at 60 Hz for Viper clips. Details in §11 / `analysis/asset_findings.json`.

### 2.4 Confidence key

- **measured** — direct frame/UI measurement; repeatable from the clips; timing ±1 frame (≈17 ms), positions ±2–10 px.
- **estimated** — read from gridded frames (rotation, scale, bboxes) or inferred by combining measurements; ±10–20 %.
- **inferred (assets/UI)** — read from readable UI text, clip durations, config JSON, or asset names; no frame capture.
- **proposed (original)** — not a Light Wars measurement; baseline chosen for Real War.

---

## 3. Screen anchors and rest composition

All anchors refer to the 2376×1080 landscape frame.

| Element | Anchor / extent | Confidence |
|---|---|---|
| **Gameplay gun + right glove** | bbox ≈ x 48–73 % W, y 49–100 % H (glove/grip fills bottom edge). Gun body alone ≈ x 52–66 % W, top ≈ 49 % H. Orange slide/grip accent lock point **60.5 % W, 70.5 % H** (x 1438, y 762 px; y range 759–764 during idle). | bbox estimated; accent measured |
| **Crosshair** | **None visible at rest** (no dot, no cross) in any of 876 gameplay frames reviewed. Aiming reference is the target itself; hit feedback appears at the target. | measured |
| **AIM button** | circular outline, centre ≈ **(9.7 % W, 67.1 % H)** = (230, 725), radius ≈ 96 px (4.0 % W / 8.9 % H). Hold control. | measured |
| **FIRE button** | circular outline, centre ≈ **(80.0 % W, 67.1 % H)** = (1900, 725), radius ≈ 96 px. | measured |
| **Circular reload button** | appears above-right of FIRE (84 px right and 196 px above the FIRE centre) after any shot while mag not full and not reloading; centre ≈ **(83.5 % W, 49.0 % H)** = (1984, 529), radius ≈ 73 px (3.1 % W / 6.8 % H); white ring + “C-arrow” when usable, **red ring/icon at empty**. | measured |
| **Ammo readout** | big current-ammo digits at x ≈ 90.7–92.4 % W, y ≈ 16–20 % H; “/17” small to right; **17-segment vertical tick column** x ≈ 92.6–94.0 % W, y ≈ 21.9–54.6 % H (ticks 13–14 px tall, ≈19–20 px pitch). | measured |
| **Pause** | top-left circle, centre ≈ (3.8 % W, 7.4 % H), r ≈ 45 px. | estimated |
| **Health** | big number below pause, left edge; vertical rounded rail x ≈ 1.4–1.9 % W starting y ≈ 20.5 % H. | estimated |
| **Red “RELOAD” prompt** | upper-case red text below-left of centre, around x ≈ 43–49 % W, y ≈ 66–68 % H, shown when ammo low/empty. | estimated |
| **Home hero gun** | bbox ≈ **x 24–54 % W, y 29–75 % H**; centre ≈ **39 % W, 52 % H**; occupies ≈ 30 % W × 47 % H; 3/4 side profile, muzzle to the right, grip lower-left. Title “VIPER” top-left, rarity bottom-left, PLAY bottom-right. | estimated from grid sheet, accent measured |
| **Armoury gun** | same static pose, rendered over class-colour backdrop, stats panel top-right. | measured |

---

## 4. Reload — “the gun comes to the centre”

### 4.1 Measured timeline (VIPER, 17-round magazine, empty auto-reload)

Capture times from `lw_solo_fire_explore.mp4`:

| Event | Capture time | Offset from empty shot | Offset from lift start | Confidence |
|---|---|---|---|---|
| Last (17th) shot; ammo 1 → 0, digit/bars red | **8.012 s** | 0.000 s | — | measured |
| Recoil settles / trigger held; red reload ring button already shown | 8.04–8.24 s | +0.03–0.23 s | — | measured |
| **Lift starts** (left glove rising at lower-left; gun still upright) | **≈ 8.25 s** | **+0.238 s** | 0.00 s | measured (±1–2 frames) |
| **Raise peak / canted hold begins**: gun jumps to centre-right, rolled; accent at (73.9 % W, 44.5 % H); gun-body top ≈ 20–22 % H; left hand gripping/working magazine | **8.39–8.47 s** | +0.38–0.46 s | **0.14–0.22 s** | measured (accent), estimated (bbox/roll) |
| Canted hold / left hand works magazine | 8.39–8.81 s | +0.38–0.80 s | 0.14–0.56 s | measured |
| **Swing far right/down**: accent peaks at **(83.7 % W, 83.9 % H)** around 9.17–9.20 s; left hand withdraws (mag out); gun sits near FIRE button | 8.81–9.43 s | +0.80–1.42 s | 0.56–1.18 s | measured |
| **Return to centre**: accent (68.3 %, 59.6 %) at 9.67 s → (69.4 %, 55.4 %) at 9.77 s; left hand re-enters from bottom-left | 9.47–9.77 s | +1.46–1.76 s | 1.22–1.52 s | measured |
| **Centre work / rack**: gun canted, pulled closer; accent (63.7–66.5 % W, 64.7–65.4 % H); left hand open/sweeping across lower-centre then withdraws | 9.77–10.08 s | +1.76–2.07 s | 1.52–1.83 s | measured |
| **Second dip right-down** before upright return: accent (69.7 %, 83.8 %) at 10.22 s | 10.08–10.25 s | +2.07–2.24 s | 1.83–2.00 s | measured |
| **Upright & rest**: gun rotates back, glove returns to grip; accent back to rest (60 %, 75 %→70.5 %) | 10.25–10.39 s | +2.24–2.38 s | 2.00–2.14 s | measured |
| **Ammo refills 0 → 17**; bars white, red reload icon gone | **10.415 s** | **+2.403 s** | **2.165 s** | measured |
| Hold-FIRE still held from burst; no shots accepted during reload. (After refill, manual review shows ammo dropping 17→13 by 14.5 s with no scripted input — unverified/latched hold-fire artifact; do not copy.) | 10.4–15.7 s | — | — | measured visually, cause unverified |

**Motion duration:** **2.14–2.17 s** (8.25 → 10.40–10.415). Asset empty clip 4.1667 s at implied speed **1.948×** = **2.139 s**; difference 1.2 %. Tactical reload (not captured on device) = 3.4667 / 1.948 = **1.78 s** = armoury “RELOAD 1.78 S”.

### 4.2 Accent trajectory (measured proxy for “where the gun is”)

Normalised screen coordinates (% W, % H); rest lock point R = **(60.5, 70.5)**. Chart: `sheets/05_reload_accent_trajectory.jpg`.

| Capture t | Phase | Accent (x % W, y % H) | Offset from rest (+right % W, +up % H) |
|---|---|---|---|
| 8.34 | lift leaving rest | 70.7, 50.9 | +10.2, +19.6 |
| 8.39–8.44 | **raise peak** | 73.4–73.9, 44.5–45.7 | +13.0–13.4, +24.8–26.0 |
| 8.49–8.68 | canted hold (accent mask flickers as hand covers slide) | 70.3–73.0, 45.8–61.4 | +9.8–12.5, +9.1–24.7 |
| 8.79–8.81 | hold end | 73.5–74.4, 54.8 | +13.0, +15.7 |
| 8.91 | swing starts | 80.0, 65.0 | +19.5, +5.5 |
| 9.01 | swinging right-down | 82.2, 76.6 | +21.7, −6.1 |
| 9.12–9.22 | **far right-down peak** | 83.6–83.9, 81.7–84.3 | +23.1–23.4, −11.2 to −13.8 |
| 9.34 | still right | 82.5, 78.4 | +22.0, −7.9 |
| 9.44 | rising back | 79.0, 69.0 | +18.5, +1.5 |
| 9.55 | returning | 73.5, 65.6 | +13.0, +4.9 |
| 9.65–9.77 | **centre / hold** | 68.3–69.4, 55.4–60.8 | +8.0–8.9, +9.7–15.1 |
| 9.98–10.08 | **centre work** | 64.0–67.0, 64.9–66.6 | +3.5–6.5, +3.9–5.6 |
| 10.18–10.22 | **second dip low-right** | 69.3–69.7, 80.0–83.8 | +8.8–9.2, −9.5 to −13.3 |
| 10.31 | return swing | 64.5, 82.1 | +4.0, −11.6 |
| 10.36 | nearly upright | 61.3, 77.3 | +0.8, −6.8 |
| 10.40+ | rest | 60.0, 74.9 → 60.5, 70.5 | ≈0, ≈0 |

**Envelope:** accent x spans **59.4–83.9 % W**, y spans **44.4–86.8 % H**; total travel 24.5 % W × 42.4 % H. Gun body top rises from ≈49 % H at rest to **≈20–22 % H** at the raise peak; the two-hand group spans up to **38–98 % W × 16–100 % H** (fills the lower/right half and reaches top-centre). The **“centre”** the owner remembers is the 8.39–8.81 hold and 9.5–10.1 work: gun body sits in the middle-right of the screen (centre roughly 62–68 % W, 40–55 % H), with the left glove sweeping across the lower-centre — not the dead centre of the frame.

### 4.3 Phase table normalised to reload progress `p = (now − reloadStart) / reloadMs`

`p` derived from the asset clip (same clip, played faster) and verified against capture times using 2.165 s. Use this table directly for Real War keyframes. Times in `ms@…` columns = `p × reloadMs`.

| p | Phase name | Capture (VIPER, 2.165 s) | What the gun does | What the left hand does | HUD / input | ms@1400 | ms@1800 | ms@1200 |
|---|---|---|---|---|---|---|---|---|
| 0.00–0.10 | **A. Lift & enter** | 8.25–8.46 (0–0.21 s) | From rest: slight recoil settle, then in ~0.10–0.13 s rolls/yaws and rises to centre-right. Top reaches ≈20–22 % H; accent (70.7, 50.9) → (73.9, 44.5). Suggested roll −40°, pitch +16°, yaw −20°, scale 1.30. | Glove/forearm enters from bottom-left (x≈38–55 % W, y 55→100→up). | FIRE disabled/dim, ADS forced off, firing ignored. Red reload ring at empty; otherwise white. | 0–140 | 0–180 | 0–120 |
| 0.10–0.22 | **B. Canted hold / mag out** | 8.46–8.72 (0.21–0.47 s) | Holds canted at centre-right; small sway; accent around (73, 45–55 %). | Grips magazine/mag well, pulls it down/out (hand moves down-left around 8.7–8.8 s). | Same; ammo remains 0/17 (or old count for tactical). | 140–308 | 180–396 | 120–264 |
| 0.22–0.45 | **C. Swing right-down** | 8.72–9.22 (0.47–0.97 s) | Gun swings down/right toward FIRE: accent 73→**83.7 % W**, y 55→**83.9 % H**; roll unwinds to ≈−28°, yaw turns +15–18° right, scale ≈1.20. | Leaves frame at bottom-left with old mag (by ~9.0 s). | FIRE button may be visually overlapped by hand/gun; keep it disabled. | 308–630 | 396–810 | 264–540 |
| 0.45–0.60 | **D. Return to centre** | 9.22–9.55 (0.97–1.30 s) | Gun comes back up/left: accent 83.6→73.5 % W, y 84→66 % H; roll −32°, yaw back to 0/−5°, scale 1.28. | New mag/left hand re-enters from lower-left at ~9.3–9.45 s. | Same. | 630–840 | 810–1080 | 540–720 |
| 0.60–0.70 | **E. Centre / mag insert** | 9.55–9.77 (1.30–1.52 s) | Gun at centre: accent 68.3–69.4 % W, 55–60.8 % H; canted ~−38°, pitch +14°, scale 1.32. | Hand under magazine well, seats mag (9.6–9.75 s), then opens/sweeps. | Same. | 840–980 | 1080–1260 | 720–840 |
| 0.70–0.85 | **F. Centre work / rack** | 9.77–10.10 (1.52–1.85 s) | Held canted/closer at centre (accent 64–67 % W, 65–66 % H), small jerk as slide/hand cycles; scale ≈1.34. | Left hand sweeps across lower-centre (palm up/open) and racks/clears, then withdraws left. | Same. | 980–1190 | 1260–1530 | 840–1020 |
| 0.85–1.00 | **G. Dip, upright, settle** | 10.10–10.40 (1.85–2.14 s) | Brief dip right-down (accent 69.7 % W, 83.8 % H at p≈0.91), then rolls upright and drops back to rest by 10.35–10.39; tiny overshoot/settle. | Withdraws fully; at ~10.25 s the right glove is alone again. | At p=1.00 (10.415 s) **refill ammo** to 17/17, ticks white, reload ring removed. | 1190–1400 | 1530–1800 | 1020–1200 |

**Relative timings on device vs asset:** asset `A_FP_WK-11_Viper_Reload_Empty` reaches max gun tilt at 10–20 % of the clip, keeps the left hand fully on the magazine 10–20 %, withdraws it by 35–45 %, briefly returns around 55–60 %, and is back at rest by 85–90 %. This lines up frame-for-frame with the capture at 1.948× speed, so the normalised table is high-confidence even where the accent mask flickers.

**Manual (tactical) reload:** asset clip `A_FP_WK-11_Viper_Reload_Tactical` = 3.4667 s raw → **1.78 s** at 1.948×. It is the same choreography with the magazine swap compressed; the empty-only slide-lock/rack beat is shorter (left hand peaks ~0.61 m at 30–35 %, gone by 80 %). On device, the circular reload button appears after any shot; “FLICK TO RELOAD” is ON by default in the Pause menu (captured in `screens/lw_pause.png`). **Tap on the reload button vs flick gesture was not captured** (dark-room gate hit before the reload-button test); treat the button and a downward flick on FIRE as equally valid manual triggers.

**Input / lockout rules (measured + inferred):**
- While reloading, FIRE does not fire (no ammo change, no muzzle/shot event) and ADS is unavailable; FIRE looks dimmed; HUD keeps the reload ring/icon or relabels FIRE.
- Auto-reload triggers when the last round is fired, after ~0.2 s of recoil/hand-enter; tactical can be triggered at any time when `0 < ammo < mag`, and should not cancel/restart while already reloading.
- After refill, FIRE works again only on a fresh press/hold state. **Do not copy the apparent latched-hold-fire** seen after our scripted hold: Real War must clear the trigger on pointer-up during reload.

---

## 5. Fire, cadence, recoil, muzzle & hit feedback

### 5.1 Cadence

| Metric | Light Wars measured | Confidence |
|---|---|---|
| Magazine | 17 rounds (VIPER) | measured |
| Auto-fire intervals (13 intervals, 5.459→8.012 s) | 199, 215, 187, 245, 149, 166, 214, 217, 182, 216, 182, 182, 199 ms | measured |
| Mean / std | **196.4 ms / 24.4 ms** → **305.5 RPM** | measured (matches 306 RPM stat) |
| Time to empty 17 rounds from full | 17 × 196.4 ms ≈ **3.34 s** (observed burst: 14 rounds in 2.55 s) | measured/derived |
| Single tap shots | 1.100, 2.442, 3.802 s (scripted intervals 1.34 / 1.36 s; immediate response) | measured |

### 5.2 Single-shot recoil (shot at 1.100 s; `sheets/06_recoil_single_shot.jpg`)

| Time (s) | ms after shot | Accent y (px) | Δy from rest | Δy % H | Notes |
|---|---|---|---|---|---|
| 1.066 | −34 | 759 | 0 | 0 | rest |
| 1.100 | 0 | 731 | −28 | −2.6 % | shot frame; hit X + flash appear; gun already rising |
| 1.149 | 49 | 604 | −155 | −14.4 % | gun huge, canted up-right; hit marker/flash |
| **1.165** | **65** | **596** | **−163** | **−15.1 %** | **peak (accent x +8 px = +0.3 % W)** |
| 1.182 | 82 | 602 | −157 | −14.5 % | near peak |
| 1.198 | 98 | 635 | −124 | −11.5 % | falling |
| 1.231 | 131 | 731 | −28 | −2.6 % | ~83 % recovered |
| 1.257 | 157 | 735 | −24 | −2.2 % | |
| 1.298 | 198 | 744 | −15 | −1.4 % | **90 % recovered** |
| 1.331 | 231 | 750 | −9 | −0.8 % | |
| 1.381 | 281 | 753 | −6 | −0.6 % | visually settled |
| 1.679 | 579 | 754 | −5 | −0.5 % | new rest baseline (camera/gun drift −5 px) |

- **Shape:** sharp snap up in 2–4 frames (**peak 50–65 ms** after shot; first frame after the shot already shows the gun raised), then a quick initial drop (≈80 % recovered by ~130 ms) and a slower final settle over ~150–300 ms. This is consistent with a slightly under-damped spring: **ωn ≈ 13–14 rad/s, ζ ≈ 0.55–0.65**.
- **Displacement:** accent rises **15.1 % H**; gun body fills more of the right side (estimated **scale +10–15 %**, **pitch +12–18°** muzzle-up, roll ±2–4°). Horizontal accent shift is small at peak (+8 px measured; visual gun appears to shift right ~20–40 px because it grows/pitches while pivoting near the grip).
- **Collision with HUD:** at peak the gun reaches x≈66–70 % W, y≈33–45 % H; it covers the target area but never the ammo column.

### 5.3 Automatic fire

- Each shot repeats the same kick every 196 ms; the next shot arrives before the spring settles. Accent y between shots rides roughly **60–100 px (6–9 % H) above rest**, and per-shot peaks reach **~180–260 px (17–24 % H) above rest** (tracker approximate; target/hit flashes overlap the accent mask). Visually the gun climbs and stays elevated while held, kicking up/right on each round, and settles over ~150 ms after the burst stops.
- Rendering of the mural/frame shows no camera-space measurement here; a small visual camera kick is plausible but **not measured** (mark inferred). Muzzle/casing/hit visuals continue every shot.

### 5.4 Muzzle, casings, hit markers, crosshair

| Effect | Observation | Timing | Confidence |
|---|---|---|---|
| Centre crosshair | **None** at rest, firing, or reloading (no fixed centre reticle in 876 frames). Hit marker appears at impact/target point. | — | measured |
| Hit marker | 4 diagonal red-orange strokes forming an X around the hit point; bright white/warm impact flash at centre; blue circular ring/bar on drone (shield/armour state) also visible on some hits. | visible from shot frame through ~1.15 s; estimated 120–180 ms flash | measured visually; duration estimated |
| Impact / flash | Warm white-orange starburst at impact point (e.g., (≈45 % W, 37 % H) at 1.15 s). **No distinct large muzzle star at the gun** is visible from behind; the gun itself shows a bright rim/edge at shot start. | 2–3 frames (~33–50 ms) | estimated |
| Shell casings | Brass/orange particles eject **up and to the right**: a sparkle spray beside the gun on shot frame, then individual casings arc across the right side and appear near the ammo HUD (global ≈ x 86–95 % W, y 24–31 % H) ~0.2–0.45 s later. Visible at 1.10, 1.23, 7.30, 7.50, 7.90, 8.01 s. | lifetime ≈ 0.35–0.5 s | measured visually, estimated timing |
| Damage vignette | Translucent red gradient around frame edges (strong at top-right/left-bottom) when hit; health number drops (484 → 476 …). | as damage events | measured visually |
| Low-ammo prompt | Red uppercase **RELOAD** text near centre-bottom-left; amber bars/digit ≤5; at 0 bars empty + digit red, reload ring red. | starts at 5 remaining (29 % of mag) | measured |

---

## 6. Aiming / ADS

### 6.1 What is actually established

| Item | Evidence | Confidence |
|---|---|---|
| Control | Bottom-left circular **AIM** button, hold (press → release). Dimmed/inert when blocked. | measured |
| Transition time | Armoury stat **AIM 0.15 S** for VIPER. | measured UI text |
| Animation | **No Viper ADS clip** among 223 clips; only `A_FP_WK-11_Viper_Idle_Pose`, `Quick_Draw`, `Reload_Tactical`, `Reload_Empty`. Only RPG90 has `LowReadyToAds` / `AdsToLowReady` clips. → ADS for pistols is procedural (camera FOV / viewmodel transform / optional hand support). | inferred (assets) |
| Hand support | `SupportHolds.json` provides left/right support-hand poses for every gun (including `s03x_w01`); `PackHandSeats` gives two-handed hold seats. Likely used when the support hand comes onto the weapon, but not verified on screen. | inferred (assets) |
| Zoom implementation | Shader/string evidence: `LightWars/ScopeLens`, `GZoom`, `Holo`, `Aim`, `OpticBlend`, `scope_4x`; RPG90 ADS clips. So Light Wars implements at least FOV/optic zoom for scoped weapons. | inferred (assets) |
| On-device ADS look | **Not measured.** Blocked by MORE LIGHT NEEDED (rear ambient light 0–4 lux, camera black, FIRE/AIM inert). | gap |

**Do not present guessed FOV/pose numbers as Light Wars measurements.** What we can say from the HUD and stat: ADS is a hold state with a ~0.15 s blend, likely pulling the gun toward centre and tightening the scene; the AIM button stays visible, and fires are still manual taps (no auto-fire observed in UI copy).

### 6.2 Proposed ADS design for Real War (original baseline — tune in playtest)

This is the section UI-3D should implement for “how aiming happens” in Real War, labelled clearly as our own design following the reference's *structure* (hold button, timed blend, centre posture, tighter reticle, zoomed scene).

| Parameter | MK-17 PULSE | RAPTOR-50 | HORNET-9 | Notes |
|---|---|---|---|---|
| `aimMs` (enter) | **150 ms** (matches VIPER stat) | 200 ms | 110 ms | Exit = 0.75 × enter (~110 / 150 / 80 ms). |
| ADS blend curve | smoothstep 0→1 over `aimMs` | same | same | `ads` 0..1; block ADS while reloading/dead/paused. |
| Viewmodel anchor | rest accent (60.5 %, 70.5 %) → **(50.0 %, 66.0 %)** | → (50.0 %, 64.5 %) scope-centre | → (51.0 %, 67.0 %) | Move gun 10 % W left toward centre, 4–6 % H up. |
| Viewmodel scale / FOV | +12 % scale, viewmodel FOV 40°→36° | +16 %, FOV 40°→33° | +10 %, FOV 40°→37° | Feels like the gun squares up to camera. |
| Pose | roll 0°, pitch −1°, yaw 0° | roll 0°, pitch −1° | roll 0°, pitch −1° | Straightens the rest-pose cant. |
| Scene zoom (`Canvas`) | 1.22× | 1.80× (scope) | 1.28× | Zoom around screen centre; clamp so bots fit; hide/dim peripheral HUD slightly. |
| Look sensitivity | ×0.70 | ×0.50 | ×0.78 | While `ads > 0.5`. |
| Sway amplitude | ×0.50 | ×0.30 | ×0.55 | Kill subtle idle bob at full ADS. |
| Crosshair / reticle | compact 4-tick reticle, gap 10 dp × (1−ads) + spread | scope reticle with finer centre dot | 4-tick reticle, gap wider | Hip has no big cross — see §10.9. |
| Recoil kick | ×0.72 | ×0.60 | ×0.80 | ADS still fires on FIRE tap/hold. |
| Left hand | optional support-hand overlay moves in from lower-left to foregrip at 0.18 s | same (under handguard) | same | Only if original left-hand asset exists. |

**Timeline:** Enter: AIM down → `adsTarget=1`; blend `ads` over `aimMs`; scene zoom + viewmodel glide concurrently; reticle contracts. Hold: FIRE remains enabled; sway and recoil are attenuated; look sensitivity reduced. Exit: release → `adsTarget=0`; everything returns in 0.75×`aimMs`. Forced exit: reload start/death/pause → `ads` eases out in ≤80 ms and input to re-enter is ignored while reloading. While dead/blocked (`MORE LIGHT` equivalent in Real War), AIM/FIRE are not reachable because the same controller guards apply.

---

## 7. Idle / look sway

| Metric | Measured (accent marker) | Interpretation |
|---|---|---|
| Idle 0.0–1.0 s (pre-shot) | mean (1438.1, 761.7) px; std x **0.6 px**, y **1.0 px**; range x 2 px, y 4 px | essentially still; tiny breathing |
| Post-reload 10.6–11.7 s | mean (1436.7, 760.0); std x **2.9 px**, y **3.0 px**; range x 11 px, y 9 px | gentle slow drift ≈ 0.15–0.3 Hz, ≤1 % H |
| Home hero (8.37 s) | orange marker x 896–899 px, y 369–370 px; std 0.30 / 0.11 px | static; no rotation/float |

**Look/drag relation:** not captured (no scripted look drag ran on a room-lit capture; the probe that included a drag occurred during the dark-room block). From observed idle/pose and typical first-person viewmodels, implement gun **lag + spring-back**: dragging look rotates the scene first and the gun lags by ~35–60 ms, offset ±2–3 % W/H, settling in ~180–250 ms; while reloading sway is reduced to 20 %; ADS reduces sway 50 %. Mark this as **proposed (original)**, not measured.

---

## 8. Menu / armory showcase

| Item | Light Wars | Proposed Real War (original) |
|---|---|---|
| Hero motion | **Static 3/4 render**. No turntable, no hover, no auto-spin. Only UI accents/beams animate. | Set `autoSpinDeg = 0f` for home/armory hero (current default 16°/s in `WeaponStage3D` is unlike the reference). On entry, play a single 260 ms settle: fade 0→1, y +6 dp→0, scale 1.02→1.0. Optional ±1.5° slow sway at 0.07 Hz if the screen feels dead; keep <2°. |
| Placement | Home bbox x 24–54 % W, y 29–75 % H, centre (39 %, 52 %); left-of-centre, muzzle right, grip lower-left; title top-left, emblem right, PLAY bottom-right. Armory same pose with stats top-right. | Keep current left-of-centre hero geometry (already close to LW composition); render with our original models on ember-carbon/neutral studio stage, never Light Wars blue city/skyline palette or orange hex logo. |
| Lighting | Strong key + cool rim, orange accent emission, grounded dark outline; no floor reflection. | Existing StageCore 4-light rig + studio IBL is fine; add a slow subtle rim intensity shift only if desired. Avoid copying LW’s blue diagonal beams/paint-splash icon. |
| Armory stats | RM 306, MAG 17, RELOAD 1.78 S, AIM 0.15 S panel top-right with segmented cyan bars. | Real War already shows our own stats (rpm, mag, reload, range). Add an **AIM** row when `aimMs` is exposed (e.g., “AIM 0.15 S”), original styling. |
| Hero rendering | — | Stay with Filament turntable code; for static pose just pass `autoSpinDeg = 0f`; drag-to-inspect can stay enabled (bonus, doesn't copy anything). |

---

## 9. HUD elements worth emulating (concepts only — redraw originally)

Light Wars-specific HUD cues tied to gun motion that make the feel read clearly:

1. **No persistent centre crosshair at hip.** Alignment is read from the target; feedback lives on the target. (Real War can keep a very faint 2 dp centre dot for accessibility — optional setting — rather than a full cross.)
2. **Contextual circular reload button** above-right of FIRE: appears only after a shot while mag isn't full and not reloading; turns red ring at empty; disappears during reload and when full.
3. **Vertical segmented ammo ticks** with top=full; **amber at ≤ ~30 % mag** (5/17 in LW), digit amber too; **all bars empty + red digit at 0**.
4. **Red RELOAD prompt** near centre-bottom-left when low/empty.
5. **FIRE dims/locks during reload**; an unmistakable progress indicator on/near FIRE.
6. **Hit marker X** in 4 diagonal strokes + target impact flash; shell casings eject up-right; red edge vignette on damage. No heavy screen-filling muzzle flash from behind.
7. **Big spacing, outline-only circular controls** (AIM/FIRE), health rail + number at left, ammo panel top-right, pause top-left. Real War's existing HUD is already structurally similar; refine hierarchy to match the *clarity*, not the artwork.

---

## 10. Implementation spec for Real War

Current state (read-only for this spec): `Stage3D.kt` has `WeaponStageView` with TURNTABLE / VIEWMODEL modes, `kick()`, `setAiming()`, spring recoil (`kickPos/kickVel/kickRot/kickRotVel`, stiffness 150, damping 13), exponential `aim` smoothing (factor 10/s), and viewmodel camera offsets (closer by 20 % when aiming). `WeaponViewmodel3D(assetPath, recoilSignal, aiming, modifier, fov)` is rendered in `SoloGameScreen` as a **BottomCenter 46 % W × 186 dp** strip, and `SoloMatchController.state` already exposes `reloadStartedAtMs`, `reloadDurationMs`, `reloadCount`, `reloadingFraction` (note: `reloadingFraction` is **remaining** fraction, 1→0, and 0 when idle — do not pass it as progress). `ArScreen` hard-codes `aiming = false`.

> **Key insight:** a 186 dp-tall bottom strip cannot show the gun rising to 20–22 % of screen height. Make the viewmodel a **full-screen transparent layer** (or at least ≥ 90 % W × 88 % H bottom-aligned) and drive the camera inside Stage3D; the weapon at rest still sits in the lower-right/centre region.

### 10.1 Layer & viewport (Compose)

In `SoloGameScreen.kt`:

```kotlin
// after arena Canvas, before HUD controls (so buttons draw above the gun)
if (state.phase != GamePhase.ENDED && state.playerAlive && !state.paused) {
    WeaponViewmodel3D(
        assetPath = weaponModelAsset(weapon.id),
        modifier = Modifier.fillMaxSize(),          // was BottomCenter 46%W x 186dp
        recoilSignal = state.shotsFired,
        aiming = state.aiming && state.reloadStartedAtMs == 0L,
        reloadSignal = state.reloadCount,
        reloadStartedAtMs = state.reloadStartedAtMs,
        reloadDurationMs = state.reloadDurationMs,
        reloadEmpty = state.reloadWasEmpty,         // new Boolean in state
        aimMs = weapon.aimMs,                       // new WeaponSpec field
        cooldownMs = weapon.cooldownMs,
        autoFire = weapon.id == "hornet",
        fov = 40.0,
    )
}
```

- `WeaponStageView` clears with transparent black (`Renderer.ClearOptions.clearColor = (0,0,0,0)`), so a full-screen TextureView overlays the Canvas without hiding it. Render order: arena/bots/reticle Canvas → viewmodel layer → HUD overlay.
- Remove the old `graphicsLayer` 0.8°/4 dp shot pulse from `WeaponViewmodel3D` usage; recoil is now handled inside Stage3D + one visual camera kick on the arena Canvas.
- `ArScreen.kt`: move its viewmodel to the same full-size modifier and pass reload/aim params from `ArController` self state when available; until AR exposes reload state, keep `aiming = false` and static reload defaults so the call compiles. (AR multiplayer uses unlimited/legacy mags in places — handle `reloadDurationMs <= 0` as “no reload”.)

### 10.2 New `WeaponViewmodel3D` / `WeaponStageView` API

```kotlin
@Composable
fun WeaponViewmodel3D(
    assetPath: String,
    recoilSignal: Int,
    aiming: Boolean,
    modifier: Modifier = Modifier,
    fov: Double = 40.0,
    reloadSignal: Int = 0,             // state.reloadCount; one-shot trigger
    reloadStartedAtMs: Long = 0L,      // SystemClock.uptimeMillis() at reload start; 0 = idle
    reloadDurationMs: Long = 0L,       // weapon.reloadMs
    reloadEmpty: Boolean = true,       // empty vs tactical (controller must latch at trigger)
    aimMs: Long = 150L,                // ADS enter time; exit = 0.75x
    cooldownMs: Long = 450L,           // for burst recoil ramp / auto fire
    autoFire: Boolean = false,
)
```

Add on `WeaponStageView` (VIEWMODEL state):

| Field / method | Purpose |
|---|---|
| `fun setReload(active: Boolean, startedAtUptimeMs: Long, durationMs: Long, empty: Boolean)` | Called from `update`; Stage3D derives `p` each frame from `SystemClock.uptimeMillis()`. No per-frame Compose recomposition needed. |
| `fun setAimConfig(aimMs: Long, zoomAdd: Float)` | ADS timing and optional viewmodel FOV target. |
| `fun onLookDelta(dxPx: Float, dyPx: Float)` | Feed from the same drag handler as `controller.onLookDrag` (multiply by 0.015–0.03) → adds to `swayTargetX/Y`; spring returns to 0. |
| `fun onShotFlash(strength: Float = 1f)` | Called with `kick`; emits muzzle flash/casing events (or Compose handles casings; Stage3D can expose `lastShotUptimeMs`). |
| internal `reloadProgress` | `if (startedAt == 0L || duration <= 0) 0f else ((now - startedAt) / duration).coerceIn(0,1)`; when it reaches 1, hold at rest; Compose/controller handles ammo refill. |
| internal `ads` | 0..1 toward `adsTarget = if (aiming && reloadProgress == 0f) 1f else 0f`, linear step `dt/aimSec` × (1 on enter, 1/0.75 on exit), visuals use `smoothstep(ads)`. |
| internal `swayX, swayY, swayVX, swayVY` | spring ω≈14 rad/s, ζ≈0.75, rest 0; clamp ±0.035 W/H. |
| internal `equip` | optional 0→1 over 420 ms from `equipSignal` (start of round / weapon switch): gun rises from below (dy −0.35 H → 0), yaw −25°→0, roll −10°→0; block fire until 60 % done. |

Keep the existing `kick(strength)` entry point; extend it (below). Existing `configure` still handles asset load / projection.

### 10.3 Per-frame state machine (VIEWMODEL)

```
now = SystemClock.uptimeMillis()
p   = reloadProgress(now)                     // 0..1, 0 when idle
ads = approach(ads, adsTarget, dt / (aimMs/1000f * (if enter 1 else 0.75)))
update spring kick (see 10.5), sway spring, equip timer

pose = mix(poseHip, poseAds, smoothstep(ads)) // base pose
if (p > 0f) pose = applyReloadTrack(pose, p, reloadEmpty)   // replaces base (blend in at p<0.03)
pose = applyRecoil(pose, kick)
pose += sway * (1 - 0.5*ads) * (if (p>0) 0.2f else 1f)
applyPoseToCamera(pose)
```

Rules:
- `aiming=true` is ignored (target 0) while `p>0`; if reload starts during ADS, exit at 1.33× normal exit speed (≤80 ms).
- `recoilSignal` changes → `kick(1f * burstRamp)`; ignore if `p>0` (no shots during reload anyway).
- `equip` blocks ADS and heavily damps recoil until complete.
- `reloadSignal` changes while `reloadStartedAtMs == 0L` can fall back to `startedAt = now` for previews.

### 10.4 Pose representation and applying it in Stage3D

Define one structure (all values normalised screen fractions unless degrees):

```kotlin
data class VmPose(
    val dx: Float,       // + = gun moves right, fraction of viewport width
    val dy: Float,       // + = gun moves UP, fraction of viewport height
    val rollDeg: Float,  // rotation in screen plane, + clockwise
    val pitchDeg: Float, // + = muzzle pitches up (toward camera/up)
    val yawDeg: Float,   // + = muzzle swings screen-right
    val scale: Float,    // 1 = rest; >1 = closer/larger
    val hand: Float,     // 0..1 left-hand overlay visibility (optional)
    val magDrop: Float,  // 0..1 magazine-out amount for separable magazine models
)
```

**How to apply with the existing camera rig** (no Filament scene-graph changes needed):

- Let `E` = eye, `T` = look-at target, `D = |T−E|`, vertical FOV `fovDeg` (40°). Build basis `F = normalize(T−E)`, `R = normalize(cross(F, up))`, `U = cross(R, F)`.
- Scale: `E' = E + F * D * (1 − 1/scale)`, `T' = T + F * D * (1 − 1/scale)` (camera gets closer → gun bigger).
- Screen translation: move **both** `E'` and `T'` opposite to the desired gun motion:
  `halfH = D/scale * tan(fov/2)`, `halfW = halfH * aspect`; `E'' = E' − R*(dx*2*halfW) + U*(dy*2*halfH)`, `T'' = T' − R*(dx*2*halfW) + U*(dy*2*halfH)`.
  (Gun moves right when camera moves left; gun moves up when camera moves down.)
- Rotation: roll = rotate `R,U` about `F` by `−rollDeg` (so positive `rollDeg` looks clockwise on screen); yaw = rotate `T''` about `U` around the gun pivot; pitch = rotate about local `R`. For small angles, rotate `E` around `T` (or orbit target) with Rodrigues; order: yaw → pitch → roll. Tune signs against `sheets/04_reload_keyframes_grid.jpg`.
- **Calibration target:** the gun's orange/highlight reference point (Real War equivalent: top-rear sight/ember accent) should land on the measured **(x %, y %)** column in §4.2; the rest lock point is **(60.5 %, 70.5 %)**. Iterate pose until rest + reload keyframes match the sheets.
- For separable magazine models (`hornet9.glb` has nodes `blaster-p`, `magazine`; `raptor50.glb` has `blaster-e`, `scope`, `magazine`; `mk17_pulse.glb` is a single `blaster-g` node): if the Filament version exposes named nodes (`asset.asset.getFirstEntityByName` / equivalent), translate the `magazine` entity down by `magDrop × 0.25 × modelHeight` and hide it/scaled 0 below 0.62 during mag-out; otherwise skip and use whole-gun + optional Compose overlay. **Do not** require asset re-authoring for the first pass.
- **Left hand/forearm overlay (optional, original art):** since Real War glbs contain no arms, build an original dark tactical-glove/forearm vector or 3D mesh as a separate Compose overlay or glb. Drive it from `hand` + `p`: enters from bottom-left (`-30 % W, -45 % H`) during p 0.00–0.10; holds near the gun at offset (−10 % W, −8 % H) p 0.10–0.25; leaves down-left p 0.25–0.42; re-enters p 0.50–0.62; sweeps across to centre-left p 0.70–0.82 (open palm/rack gesture); leaves p 0.84–0.96. If no hand art ships, the gun-centre choreography alone still reads correctly.

### 10.5 Reload keyframe track (VIPER-calibrated; use for all Real War weapons)

Keyframe values below are offsets from the rest pose; `p=0` and `p=1` are exactly rest. **Accent target** is the measured screen position of the gun's orange reference mark (rest = 60.5 %, 70.5 %). `dx/dy` = accent target minus rest in screen fractions. `roll/pitch/yaw/scale` are suggested pose values (estimated) – if the accent does not land on target after applying rotation/scale, adjust `dx/dy` slightly.

| p | ms@1400 (MK-17) | ms@1800 (RAPTOR) | ms@1200 (HORNET) | Accent target (x% W, y% H) | dx (%W) | dy (%H, +up) | roll° | pitch° | yaw° | scale | magDrop | Notes |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 0.00 | 0 | 0 | 0 | 60.5, 70.5 | 0 | 0 | 0 | 0 | 0 | 1.00 | 0 | rest / lift begins |
| 0.04 | 56 | 72 | 48 | 70.7, 50.9 | +10.2 | +19.6 | −24 | +12 | −14 | 1.20 | 0 | rising fast |
| **0.07** | **98** | **126** | **84** | **73.9, 44.5** | **+13.4** | **+26.0** | **−38** | **+16** | **−20** | **1.30** | 0 | **raise peak / start of canted hold** |
| 0.10 | 140 | 180 | 120 | 73.2, 44.6 | +12.7 | +25.9 | −40 | +16 | −20 | 1.30 | 0 | hold |
| 0.15 | 210 | 270 | 180 | 72.0, 58.0* | +11.5 | +12.5 | −42 | +12 | −16 | 1.30 | 0.35 | mag being pulled (accent mask partially covered) |
| 0.20 | 280 | 360 | 240 | 70.3, 57.0* | +9.8 | +13.5 | −42 | +10 | −12 | 1.30 | 0.85 | mag out |
| 0.25 | 350 | 450 | 300 | 73.5, 54.8 | +13.0 | +15.7 | −38 | +8 | −6 | 1.27 | 1.0 | begin swing right |
| 0.30 | 420 | 540 | 360 | 80.0, 65.0 | +19.5 | +5.5 | −32 | +6 | +6 | 1.24 | 1.0 | swinging down-right |
| 0.35 | 490 | 630 | 420 | 82.2, 76.6 | +21.7 | −6.1 | −29 | +3 | +14 | 1.21 | 1.0 | near far point |
| **0.43** | **602** | **774** | **516** | **83.7, 83.9** | **+23.1** | **−13.4** | **−28** | **+2** | **+18** | **1.20** | 1.0 | **far right-down peak** (near FIRE) |
| 0.50 | 700 | 900 | 600 | 82.5, 78.4 | +22.0 | −7.9 | −30 | +4 | +14 | 1.22 | 0.9 | starting return |
| 0.60 | 840 | 1080 | 720 | 73.5, 65.6 | +13.0 | +4.9 | −34 | +10 | −4 | 1.28 | 0.4 | left hand re-entering, new mag |
| **0.70** | **980** | **1260** | **840** | **69.4, 55.4** | **+8.9** | **+15.1** | **−38** | **+14** | **−16** | **1.32** | 0 | **hold at centre / mag seat** |
| 0.80 | 1120 | 1440 | 960 | 64.0, 64.9 | +3.5 | +5.6 | −36 | +12 | −12 | 1.34 | 0 | centre work / rack |
| 0.85 | 1190 | 1530 | 1020 | 67.0, 66.6 | +6.5 | +3.9 | −36 | +10 | −10 | 1.32 | 0 | rack end |
| 0.89 | 1246 | 1602 | 1068 | 69.3, 80.0 | +8.8 | −9.5 | −26 | +4 | +2 | 1.22 | 0 | dip right-down |
| **0.91** | **1274** | **1638** | **1092** | **69.7, 83.8** | **+9.2** | **−13.3** | **−22** | **+2** | **+6** | **1.20** | 0 | **second dip peak** |
| 0.95 | 1330 | 1710 | 1140 | 64.5, 82.1 | +4.0 | −11.6 | −14 | 0 | +2 | 1.10 | 0 | rotating upright |
| 0.98 | 1372 | 1764 | 1176 | 61.3, 77.3 | +0.8 | −6.8 | −4 | −1 | 0 | 1.03 | 0 | settling |
| **1.00** | **1400** | **1800** | **1200** | **60.5, 70.5** | **0** | **0** | **0** | **0** | **0** | **1.00** | 0 | **rest; refill ammo** |

\* Accent mask at p=0.15–0.20 is partly occluded by the glove; values are smoothed targets, not raw frames. `magDrop` only applies when a separable magazine node exists.

Interpolation: use monotone cubic/Catmull-Rom in `p` or smoothstep lerp between adjacent keys; cubic ease at raise (fast attack, 0→0.07) and settle (0.91→1.0). Do **not** loop/sine the reload. Tactical reload (`reloadEmpty=false`): same track, but skip/de-emphasise the slide-rack segment (p 0.70–0.85) by scaling yaw/pitch amplitudes ×0.8 and setting `magDrop` timeline slightly earlier; total duration stays `reloadMs` to keep gameplay consistent (optional: controller may shorten tactical to `0.83 × reloadMs` like the reference clip ratio, in which case the same normalized track plays faster).

### 10.6 Recoil, springs, camera kick, muzzle FX

**Stage3D spring (replace current two under-damped springs):**

```kotlin
// ωn = 16.7 rad/s, ζ = 0.57  → impulse peak ≈ 70 ms, 90 % envelope settled ≈ 200–230 ms
private val K = 280f      // ωn^2
private val C = 19f       // 2 ζ ωn
private var kickPos = 0f; private var kickVel = 0f   // vertical + pushback
private var kickRot = 0f; private var kickRotVel = 0f
private var kickYaw = 0f; private var kickYawVel = 0f
private var kickScale = 0f; private var kickScaleVel = 0f
private var lastKickMs = 0L
private var burstRamp = 1f

fun kick(strength: Float = 1f) {
    if (mode != Mode.VIEWMODEL) { pulse = max(pulse, 1f); flingVel += 140f * strength; return }
    val now = SystemClock.uptimeMillis()
    burstRamp = if (autoFire && now - lastKickMs < (cooldownMs * 1.6).toLong())
        (burstRamp + 0.14f).coerceAtMost(1.45f) else 1f
    lastKickMs = now
    val s = strength * burstRamp * (if (ads > 0.5f) 0.72f else 1f)
    kickVel   += 11.5f * s          // unit impulse → peak kickPos ≈ 0.43
    kickRotVel += 12.5f * s         // peak kickRot ≈ 0.47
    kickYawVel += 3.0f * s * (if ((shotCount++ and 1) == 0) 1f else -1f)  // peak ≈ ±0.11
    kickScaleVel += 5.0f * s        // peak kickScale ≈ 0.19
}
```

In `step(dt)` (VIEWMODEL): `kickVel += (-K*kickPos - C*kickVel) * dt; kickPos += kickVel*dt` (same for rot/yaw/scale; clamp `dt` ≤ 0.033).

Apply after reload/ADS base pose:

| Term | Peak target (single shot, hip) | Mapping (using the unit peaks above) |
|---|---|---|
| Vertical up | **+15 % H** | `dy += 0.35f * kickPos` (0.43 → 0.150) |
| Horizontal | +0.4 % W | `dx += 0.010f * kickPos` (0.43 → 0.0043) |
| Pitch up | +14–16° | `pitchDeg += 30f * kickRot` (0.47 → 14.1°) |
| Roll | ±3° | `rollDeg += 5f * kickRot` (0.47 → 2.35°) |
| Yaw | ±2° | `yawDeg += 18f * kickYaw` (0.11 → 2.0°) |
| Scale | +10–13 % | `scale += 0.60f * kickScale` (0.19 → 0.114) |

Tune with `sheets/06_recoil_single_shot.jpg` and the peak numbers in §5.2. For auto fire the ramp lifts the gun 6–9 % H between shots and peaks 17–24 % H above rest; if it feels too strong, drop the ramp increment to 0.10 and cap 1.30.

**Camera/arena kick (Compose, visual only so hit geometry stays honest):** on each `shotsFired` increment set `camKickT0 = nowMs`; in `drawArena`/`drawBots` apply `pitchOffsetDeg = A * exp(-t/90ms) * (1 - cos(t/35ms))` (or simple spring) with `A = 1.6°` hip single, `1.0°` auto/ADS, plus horizontal `0.5° * randomSign`. Decay over ~260 ms. Do not alter `controller` aim ray unless you accept aim displacement; the reference visibly moves the gun more than the world.

**Hit marker / reticle kick:** reticle gap expands +6 dp on shot (spring back 140 ms). On hit, trigger 4 diagonal ticks (45°, 10–14 dp radius) at hit point or centre: scale 0.65→1.0 over 50 ms, hold to 90 ms, fade to 0 by 200 ms; colour ember/danger. No crosshair at hip; a 2 dp centre dot at 20 % alpha is optional for accessibility.

**Muzzle flash & casings (Compose Canvas, original art):** 1 pooled warm flash sprite at muzzle for 1–2 frames (16–33 ms) + 1 brass-coloured casing particle per shot emitted from the gun's right side (x≈62 % W, y≈55 % H at rest): initial velocity up-right (450–650 px/s x, −650 to −850 px/s y), gravity +1500 px/s², lifetime 0.42 s, spin 720–1080°/s, size 8–12 px, fade last 25 %. Cap 8 live casings. Optional tiny smoke wisp 250 ms.

### 10.7 Per-weapon tuning table (proposed baselines; tied to `Weapons.kt`)

| | MK-17 PULSE | RAPTOR-50 | HORNET-9 |
|---|---|---|---|
| `cooldownMs` / RPM | 450 ms / 133 | 900 ms / 67 | 280 ms / 214 |
| `magSize` / `reloadMs` | 17 / **1400 ms** | 8 / **1800 ms** | 24 / **1200 ms** |
| Fire mode | semi (tap) | semi (tap) | **full-auto** (add hold-to-fire in `FireButton` / pointer loop calling `controller.fire()` every `cooldownMs`) |
| Recoil strength × | 1.00 | 1.20 | 0.60 |
| Vertical peak target (hip) | **15 % H** | **18 % H** | **9 % H** |
| Peak time / 90 % settle | ~70 / 230 ms | ~70 / 230 ms (same spring; bigger kick) | ~70 / 230 ms (residual + ramp rides high at 280 ms cadence) |
| Auto ramp | n/a | n/a | +0.14/shot, cap 1.45 (resets after 1.6×cooldown gap) |
| `aimMs` / zoom add | **150 ms** / +0.22× | 200 ms / +0.80× | 110 ms / +0.28× |
| ADS anchor / scale | (50.0 %, 66.0 %), 1.12 | (50.0 %, 64.5 %), 1.16 | (51.0 %, 67.0 %), 1.10 |
| Reload track | full table §10.5 | same normalized table ×1800 ms | same ×1200 ms |
| Equip (`Quick Draw`-like, original) | 420 ms | 520 ms | 340 ms |

Reload milestone times for quick reference: p = 0.07 / 0.20 / 0.43 / 0.70 / 0.91 / 1.00 →
MK-17: 98 / 280 / 602 / 980 / 1274 / 1400 ms; RAPTOR: 126 / 360 / 774 / 1260 / 1638 / 1800 ms; HORNET: 84 / 240 / 516 / 840 / 1092 / 1200 ms.

### 10.8 Controller & state changes

`SoloMatchController.kt` already has most hooks; add/adjust:

1. **`reloadWasEmpty: Boolean`** in `SoloMatchState` (default false), set in `beginReload(t, empty)`: `true` when triggered by `ammoLeft <= 0`, `false` for manual `reload()`. Clear when reload ends. This drives `reloadEmpty` (different left-hand/rack emphasis).
2. **Debug the “fraction” naming:** `reloadingFraction` is remaining fraction (`(reloadEnd − t)/reloadMs`, 1→0). Keep it for countdown rings if desired, but Stage3D must use `reloadStartedAtMs` + `reloadDurationMs`. In `SoloGameScreen`, if `FireButton(progress=…)` is meant to fill, pass `1f - state.reloadingFraction`; otherwise leave as countdown.
3. **`WeaponSpec.aimMs: Long`** add to `Weapons.kt` (MK-17 150, RAPTOR 200, HORNET 110) and optionally `adsZoomAdd: Float`.
4. **Hold-to-fire for HORNET:** `FireButton` currently calls `onClick` once. Add press/hold semantics (e.g., `detectTapGestures(onPress = { controller.setTriggerHeld(true); tryAwaitRelease(); controller.setTriggerHeld(false) })` or a coroutine loop while pressed) and in controller `setTriggerHeld(held)` attempt `fire()` immediately, then every `cooldownMs` until release/empty/reload. Only for auto weapons. Ensure release during reload clears the held flag (**explicitly avoid the reference’s latched-trigger artifact**).
5. **Manual reload affordance:** add `ReloadChip` above-right of FIRE when `ammoLeft < magSize && reloadStartedAtMs == 0L && phase == PLAYING && playerAlive`; onClick `controller.reload()`. Optional setting “Swipe down on FIRE to reload”: detect a downward drag ≥ 48 dp within 220 ms starting on the FIRE button when the reload chip is visible; call `controller.reload()` and swallow the tap (original implementation of the optional flick gesture).
6. **Firing during reload:** controller already returns early when `reloadEndNs > 0`; keep that. On reload completion, do not auto-fire from a stale hold flag.
7. **Auto reload timing:** current controller calls `beginReload(t)` immediately when the last shot empties. The reference visually starts lifting ~0.24 s later, but our normalized reload track already spends p 0.00–0.07 on the recoil settle/hand-enter, so immediate trigger is fine. If desired, add a 160 ms arming delay in controller; then reduce the lift segment accordingly.
8. **Aim:** `state.aiming` already exists; `setAiming(true)` should be ignored while reloading (or Stage3D forces exit). Add `viewmodel look swizzle`: pass drag deltas to `WeaponStageView.onLookDelta` from the same pointerInput that calls `controller.onLookDrag`; keep `onLookDrag` gaze semantics. ADS look-sensitivity multiplier can be applied in `onLookDrag` (`if (state.aiming) *0.7f` for MK-17 etc.).
9. **`reloadCount`** already increments at every `beginReload` — perfect one-shot trigger.
10. **Telemetry:** add `reloadStarted/Completed` events if useful for validating timing against `reloadMs`.

### 10.9 HUD & overlay changes (Compose)

| Element | Change |
|---|---|
| **Arena camera kick** | Apply visual kick offset around shot time (see §10.6); keep `drawArena`/`drawBots` deterministic. |
| **Crosshair** | Replace the always-on crosshair with: hip → nothing or optional 2 dp dot at 22 % alpha; ADS → compact 4-tick reticle whose gap = `(6 + 10*(1-ads)) dp`; reload → fade to 0 over 80 ms. Expand gap 6 dp on each shot, spring back 140 ms. |
| **Hit marker** | 4 diagonal ticks at hit point/centre, ember/danger, 50 ms in / 90 ms hold / fade out by 200 ms; impact flash quad for 40 ms. |
| **Ammo panel** | Keep big count + `/ magSize` + segmented column top-right. Set thresholds in **fractions of mag**, not fixed numbers: low = `ammoLeft <= max(1, (magSize * 0.3f).roundToInt())`; low → amber digits/ticks; empty (`0`) → danger red, ticks ghost. During reload show remaining ticks ghost/amber and a small ring/progress near the reload button; refilled ticks return white. |
| **Reload chip** | Add circular 52–60 dp outline button above-right of FIRE (screen ≈ 80–84 % W, 46–50 % H; relative to the current FIRE disc: about +22 dp x / −56 dp y, so it stays inside the right inset). White ring + original rotate-arrow glyph; turns danger red when `ammoLeft == 0`; hides while reloading/full/dead/paused. On tap → `controller.reload()`. Optional rotate/tap animation 180 ms. |
| **FIRE button** | While reloading: disabled, dim outline, label “RELOAD”, progress arc = `(1 - state.reloadingFraction)` (or keep label FIRE and show small spinner). While `ammoLeft == 0` and not reloading: danger ring. While ADS enabled, optionally keep ember fill at 80 % alpha. For HORNET, support press-and-hold. |
| **AIM button** | Active state while `state.aiming`: ember ring + subtle fill; disabled while reloading. Add `aiming` state ring already exists as `AimButton(active=…)`. |
| **Reload prompt** | Show red uppercase “RELOAD” near (46 % W, 67 % H) when `ammoLeft <= lowThreshold && !reloading`, pulsing alpha 0.65–1.0 at 1.2 s if empty; hide during reload. Real War typography/colour, not LW font art. |
| **Low/dead state** | Existing LOW AMMO/RELOADING flat tags can remain, but avoid duplicating with the red prompt; keep chip + prompt + FIRE state consistent. |
| **Viewmodel layering** | Weapon layer above Canvas, below HUD controls; transparent background; `fillMaxSize()`. Remove the old 46 %-wide strip and its Compose graphicsLayer recoil. |
| **Landscape & insets** | Use current `displayCutoutPadding()` for HUD; Stage3D full-screen fills behind cutout safely on the left/right (weapon at rest sits away from notch). |
| **Performance** | Stage3D already caps ~60 fps; adding pose math is trivial. Particles (casings/hit flash) are Compose Canvas draws with a pooled list; invalidate only while particles are alive (`withFrameNanos` loop or reuse existing `nowMs` tick). Avoid allocations per frame. |

### 10.10 Acceptance checklist (manual QA)

- [ ] Home/armoury hero no longer auto-spins on Home; sits static 3/4 with a short entry settle; still looks like Real War.
- [ ] Solo viewmodel is full-screen/transparent; rest gun sits lower-right (accent ~60 % W, 70 % H) and doesn’t collide with HUD; portrait/landscape unaffected.
- [ ] Single shot: gun snaps up ~15 % H in ~65 ms, 90 % back by ~200 ms; camera visual kick subtler; brass casing arcs up-right; hit X appears/fades.
- [ ] Hold FIRE (HORNET add hold-to-fire): cadence equals `cooldownMs`; gun stays elevated, no gun drift below rest, trigger releases cleanly even if released mid-reload.
- [ ] Empty magazine: auto reload starts, gun goes canted to centre (raise at ~7–10 % of `reloadMs`, centre hold, swing right-down at ~43 %, back to centre ~70 %, rack ~80 %, upright by ~100 %); ammo refills only at 100 %.
- [ ] Manual reload chip appears after any shot; tapping it runs the reload; optional swipe-down on FIRE runs the reload; no reload when full, paused, dead, or already reloading.
- [ ] During reload: ADS drops, FIRE is disabled/dim, crosshair fades, reload chip/animation progress shown; releasing FIRE mid-reload never auto-fires after completion.
- [ ] AIM hold: 150 ms (MK-17) blend to centred gun + zoomed scene + compact reticle; reduced recoil/sway/sensitivity; exit on release; blocked during reload.
- [ ] HUD thresholds: amber at ≤30 % mag, red at 0, red prompt near centre, chip red ring at 0; values work for all three magazine sizes (17 / 8 / 24).
- [ ] `ArScreen` still compiles and behaves; no changes to hit ray/geometry from visual-only camera kick.

---

## 11. Asset inspection notes (supporting only)

- **Data:** `split_UnityDataAssetPack.apk` → `assets/bin/Data/datapack.unity3d` (305,130,645 B) contains `sharedassets1.assets`, `level1`, `resources.assets`; 223 `AnimationClip`, 3 `AnimatorController` (`AC_FPS_SciFi`, `AC_Overlay_SciFi_RPG90`, `AC_Magazine`), 1,964 GameObjects, 1,818 Transforms. Full numbers in `analysis/asset_findings.json`.
- **Viper rig:** scene hierarchy `Arms/root/...` with `ik_hand_root/ik_hand_gun/ik_hand_l|r`, `hand_l/r`, `weapon_r`, `Camera`, `camera_bone`. Clip bindings are CRC32 path hashes (case-sensitive, relative to `Arms/`); streamed curves are Unity's frame list (`float time`, `int keyCount`, keys `int curveIndex + 4 cubic coeffs`), concatenated after the dense clip and before the constant clip. Streamed/dense curve channel maps flatten `genericBindings` in order (attribute 1 = position 3, 2 = quaternion rotation 4, 3 = scale 3, 4 = Euler 3).
- **Viper FP clips:** durations above; `Reload_Empty` IK tracks: gun target rises 0.06–0.08 m with 64–94° pitch in 10–20 %, left-hand target reaches 0.71 m / 170–177° at 10–20 %, withdraws to 0.18 m by 40 %, briefly returns at 55–60 %, gun target small 15–20° adjustments 65–80 %, settle by 85–90 %. Right-hand IK target does not move. `Quick_Draw` 0.833 s moves gun target +3.93 units (rig space) peaking ~0.30 s, settled by ~0.50 s.
- **Viper weapon-only clips:** `Fire` / `Fire_Empty` 0.667 s; bolt blowback visible at 0.033 s, held to 0.067 s, back by 0.133 s; hammer/trigger cycle 0.133 s; empty variant leaves trigger pulled. `Idle` 0.083 s. `Reload_Empty` 4.167 s, `Reload_Tac` 3.467 s animate bolt, charging handle, magazine, cartridge.
- **Animator parameters / Aim:** no ADS clip for WK-11; aim is procedural. Global assets include optic shaders/textures (`GZoom`, `Holo`, `Aim`, `OpticBlend`, `scope_4x`, `LightWars/ScopeLens`) and RPG90 low-ready↔ADS clips. `RecoilAnimation.Runtime.dll` appears in `libil2cpp.so`; its serialized parameters and all weapon stat tables live in encrypted IL2CPP metadata/MonoBehaviours and were not read.
- **Config JSON TextAssets parsed:** `PackHandSeats.json` (left reload hand-seat overrides for `s03x_w01` at phase 0.20 / 0.45 / 0.70 empty & tactical; right override at 0.70; hold/shift/anchor), `SupportHolds.json` (s03x_w01 two-hand support poses), `TacticalGripFits.json` (finger fits), `remoteconfig.s1.json` (no aim/recoil/FOV keys found), `shot_mix.json` (audio mix only). These are useful evidence of how Light Wars seats hands, not code/art to copy.

### Open questions / gaps

1. **ADS on device unmeasured** — need a room-lit phone capture of AIM hold + fire + reload-while-aiming to replace the proposed §6.2 numbers with Light Wars measurements.
2. **Manual reload trigger** — is it tap-on-circular-button, downward flick on FIRE, or both? Pause toggle “FLICK TO RELOAD” is ON; button exists. Test in a lit room.
3. **Look/sway coupling** — drag-look on the weapon is unmeasured; proposed lag/spring model is original.
4. **Reload cancellation rules** — whether manual reload can be interrupted by pause/death (likely yes on death) or restarted; whether firing after reload resumes while holding (our capture suggests latched fire; do not copy).
5. **Exact 3D weapon rotation during reload** — accent trajectory is 2D; roll/pitch/yaw in §10.5 are estimated. If UI-3D wants tighter match, iterate against `sheets/04_reload_keyframes_grid.jpg` / `05_reload_accent_trajectory.jpg` with the calibration targets.
6. **HORNET hold-to-fire** — Real War currently fires once per tap; full-auto behaviour must be added in UI if the design wants LMG-like hold fire. This spec assumes yes.

---

## 12. What must NOT be copied from Light Wars

- No Light Wars weapon models, textures, materials, shaders, animations, animation clips/names, hand/glove meshes, skeletons, rig data, or prefab/transform values as assets.
- No Light Wars HUD art: hexagon logo, Shaka Pass wolf emblem, orange/purple crests, paint-splash icon, card illustrations, font files, buttons, icons, background city skyline/beams, crate art, store/pass art.
- No Light Wars audio, music, SFX, or `shot_mix` data.
- No Light Wars code, IL2CPP dumps, decompiled logic, metadata, config JSON (`PackHandSeats`, `SupportHolds`, `TacticalGripFits`, `remoteconfig`) or RecoilAnimation middleware package source.
- No Light Wars brand strings, tab names/structure copied verbatim, “FLICK TO RELOAD” copy, or exact screen layouts. Implement **behaviour principles and original mechanics** described above with Real War's own models (`mk17_pulse.glb`, `raptor50.glb`, `hornet9.glb`), palette, typography, icons and hand/particle art.
- No account, store, battle pass, currency, ads, telemetry, or online features.

---

## 13. Evidence index

See `reverse-engineering/lightwars/motion/INDEX.md` for the complete list. Highlights:

- Clips: `motion/lw_home.mp4`, `motion/lw_solo_fire_explore.mp4`
- Sheets: `sheets/01_home_idle.jpg`, `02_solo_overview_0.5s.jpg`, `03_reload_phases_15fps.jpg`, `04_reload_keyframes_grid.jpg`, `05_reload_accent_trajectory.jpg`, `06_recoil_single_shot.jpg`, `07_ammo_hud_states.jpg`, `08_centre_hitmarker_reloadprompt.jpg`, `09_home_armory_grid.jpg`
- Keyframes: `keyframes/kf_*.jpg` (12 gameplay + home + armory)
- Data: `measurements.json`, `analysis/asset_findings.json`, `analysis/analyze_motion.py`, `analysis/build_sheets.py`
