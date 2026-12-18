# Real War — FPS Hand & Weapon Animation Design Research

Status: **research + original design proposal only** (no app code, assets, Gradle files or tests were changed; nothing here is implemented).
Date: 2026-12-19. Scope: first-person hand/forearm animation, real-world weapon handling, modern FPS animation craft, and a proposed Real War design for the three existing archetypes (MK-17 PULSE, RAPTOR-50, HORNET-9).
Reference: Light Wars AR 8.0.1 on-device capture (`reverse-engineering/lightwars/motion/`) plus read-only Unity asset inspection of the reference data pack. All Real War models, meshes, textures, rigs, animations and audio must remain **original**; no Light Wars values, clips, names, config data or glove/weapon art may be copied.

Confidence labels used throughout:

| Label | Meaning |
|---|---|
| **measured (LW)** | Directly observed/measured from the on-device Light Wars capture or bundled evidence (`measurements.json`, `LIGHT_WARS_GUN_MOTION_SPEC.md`). One frame = 16.7 ms at 60 fps. |
| **asset-derived (LW)** | Read from Unity objects in the reference data pack (names, counts, durations, FOV, rig structure). Not necessarily the exact runtime binding; MonoBehaviours/IL2CPP are encrypted. |
| **estimated (LW)** | Read visually from keyframes (roll, bbox, coverage) — ±10–20 %. |
| **proposed (RW)** | Original Real War design target, not a Light Wars measurement and not yet playtested. |
| **web** | Public real-world/FPS-craft reference (links in §5). |

---

## 0. Executive summary

**What Light Wars actually does.** In the captured Solo clip the "realistic hands" effect comes from a full-finger, hard-padded black tactical glove, a big screen-space reload ballet, and clean 60 fps follow-through — not from continuous two-handed weapon handling. **Only the right hand is on the VIPER pistol at rest and during fire.** The left hand appears only during the empty reload: it enters from lower-left, cups the magazine/magwell as the right hand cants and raises the pistol, withdraws with the old magazine, re-enters with a fresh one and seats it under the magwell, then opens with an extended index finger and withdraws while the gun rotates upright. On screen there is **no clearly visible slide rack or charging-handle pull**; the weapon-only asset clip animates bolt/charging handle/magazine/cartridge, and the empty-reload motion lasts **2.165 s** (asset clip 4.167 s played at ≈1.948×). The arm rig is substantial: a 163-transform first-person skeleton with 38 finger/thumb bones, a 67-bone skinned glove/arm mesh (`BlueArms`, 2 material slots), dense baked clips (523 bindings on the idle pose; 162 unique paths), hand-seat/grip/finger-pose configs for 22 guns, and a 510 KB binary `GloveMotion` blob with per-gun attachment keys.

**What Real War should do instead.** Keep the *principles* — full-finger gloved hands, a strong canted reload silhouette, readable hand paths, baked contact beats, 60 fps secondary motion, restrained idle sway — but make an original, more realistic design suited to shoulder-fired long guns:

1. **Art pivot:** realistic semi/AAA-style PBR weapons with separate working parts + original dark tactical gloves/forearms (charcoal/black, subtle ember-orange cuff/knuckle tab, graphite/ash sleeves). No floating guns, no low-poly shapes, no neon panels.
2. **Two-handed rest and ADS for all three weapons.** Unlike Light Wars' pistol (one-handed at rest), MK-17 (carbine), HORNET-9 (PDW) and RAPTOR-50 (precision rifle) are long guns: support hand stays on the handguard/foregrip at rest, fire and ADS, and leaves it only to reload.
3. **Layered animation architecture:** baked full-body clips for discrete actions (`Equip`, `Reload_Empty`, `Reload_Tactical`, optional `Inspect`); static/looping base poses (`HIP_IDLE`, `ADS_IDLE`) with pose blending (`ADS_IN/OUT`); additive clips for fire/dry fire; procedural springs for recoil, sway, breathing and look lag applied at the viewmodel root so hands never slide off the gun; event tracks for sound/haptic/VFX.
4. **Three distinct manual-of-arms (controls visible in first person):** MK-17 = AR-pattern straight mag insert + **bolt-catch slap**; HORNET-9 = HK-style paddle release + **charging-handle slap** after empty lock; RAPTOR-50 = heavy box-mag rock/seat + **side charging-handle pull and release**. This makes each archetype readable by silhouette and beat pattern, a principle Valorant's weapon team and DICE's Battlefield V blog both describe.
5. **Gameplay timings:** author the empty reload beats against the *current* `reloadMs` (MK-17 1400 ms, RAPTOR 1800 ms, HORNET 1200 ms) for the first pass so gameplay/tests do not churn. Flag that these are arcade-fast versus real-world/reference cadence; a later "realism" retune to **MK-17 1900 ms empty / 1600 ms tactical, HORNET 1700 / 1400 ms, RAPTOR 2500 / 2100 ms** is recommended only as a deliberate balance change. Never fake a shorter reload by globally speeding up a clip (DICE: it just looks sped up).
6. **First-light recommendation:** shared 44–56-bone arm rig + realistic weapons + two-handed hip/ADS poses; bake the three **empty reloads** first (signature moments), proceduralize recoil/sway/ADS blend/equip raise and simple bolt/trigger cycles. Add tactical reload variants next; cut inspect/sprint/swap/melee first. Target budgets: 35–55k tris and 3–4 draw calls for weapon + arms, 50° viewmodel vertical FOV, 2K weapon PBR atlases + 1K shared glove atlas, 60 fps mid-range.

**Top five recommendations**

1. **Ship hands before "more gun":** a realistic weapon with a static two-handed gloved rig and good recoil reads better than a detailed gun that floats.
2. **Bake the reload contact beats; proceduralize everything continuous.** Hand-to-mag, palm-seat, bolt-catch/slap and charging-handle contacts need authored key poses and event markers; recoil, breathing, look-lag and ADS blend should stay spring/pose math.
3. **Keep the centre corridor and HUD safe.** Two-handed long guns sit lower-right with the muzzle left of centre; optics align at (50 %, 50 %) only in ADS; FIRE/AIM/ammo/pause zones stay clear at rest.
4. **Keep causal order honest:** trigger finger leaves the receiver after the shot → gun cants → old mag is out before the new one enters → mag seats before bolt/slap/charge → hands return → gun settles upright. Arcade compression is fine; reversed or simultaneous "magic" steps destroy credibility.
5. **Sync by event, not by feel:** sound, haptic and VFX fire on clip event markers (derived from host-authoritative reload progress where applicable), and HORNET-9's auto cycle matches its 280 ms cooldown exactly.

---

## 1. Light Wars hands on screen — measured analysis

### 1.1 What the VIPER is and how big the viewmodel is

- The VIPER is a **large futuristic semi-auto pistol**, not a stocked SMG: long boxy slide with angled serrations and a grey side panel, top rail, orange accent block at the rear of the slide, orange trigger-guard/backstrap loop, long grip with magazine baseplate, 17-round magazine. Armoury stats: 306 RPM, MAG 17, RELOAD 1.78 S, AIM 0.15 S. In Solo, holding FIRE produced a 14-round burst at **305.5 RPM** mean (196.4 ms/shot), so the game permits hold-fire from this pistol.
- Capture: 2376×1080 landscape, ~60 fps. Rest composition (**measured/estimated**): gun + right glove bbox ≈ **x 48–73 % W, y 49–100 % H**; gun body alone ≈ **x 52–66 % W**, top ≈ **49 % H**; orange accent lock point **(60.5 % W, 70.5 % H)**. At rest the gun+hand fills roughly a quarter of screen width and the lower half of screen height, entering from the bottom edge.
- Viewmodel camera (**asset-derived**, active runtime camera not directly verified): the `Arms/Camera` object has **vertical FOV 80°**, near 0.01 (the `AR Camera` is 60°, `ScopeCamera` 20°). That wide first-person camera plus a close model makes hands/weapon look large and gives strong forearm foreshortening. No camera FOV setting was readable in remote config.

### 1.2 The glove, fingers and arm coverage

| Attribute | What the capture shows | Confidence |
|---|---|---|
| **Glove style** | Thick, full-finger tactical gloves. Black/charcoal pebbled leather or synthetic leather; visible stitched/ribbed panels; a large hard grey-bronze knuckle/thumb guard sits on the back of each hand; reinforced fingertips; glove gauntlet/cuff exits the bottom edge. No bare skin anywhere. | measured/estimated (visual) |
| **Colour** | Near-black leather with warm specular highlights from room lighting; hard pad is mid-grey/gunmetal, not ember orange. Dark glove reads as a solid silhouette against light room backgrounds and as texture against the dark weapon. | estimated |
| **Finger modelling** | Four fingers and thumb are individually modelled and skinned. Fingers look thick and slightly stylised ("sausage" proportions) rather than anatomically slender, but knuckle breaks are clear. In the reload hold (8.49–8.81 s) the support hand's four fingers read as four separate curled cylinders around the magazine/grip base; thumb is mostly on the far side or hidden. | measured/estimated |
| **Right hand (strong hand)** | Visible at rest, fire and reload. High grip on the pistol grip, back of hand toward lower-right camera, thumb/guard pad on the left/rear of the grip. It stays essentially locked to the weapon through recoil and reload; the gun rotates *inside/with* the grip. Trigger finger is not distinctly readable under the glove during fire. | measured |
| **Left hand (support hand)** | **Absent at rest and during fire.** Appears only during reload, entering from the bottom edge at centre-left/lower-left. Forearm is visible from the bottom edge up to the wrist (roughly 15–25 cm at the cant peak; no elbow/upper arm ever enters frame). In the work beat (≈10.05 s) the left hand lies beside the right, fingers wrapped at the magwell, index extended leftward. | measured/estimated |
| **Visible arm length** | Right: glove plus wrist/cuff only; forearm is mostly off-screen bottom-right. Left during reload: hand + distal/mid forearm; background HUD/pause remains clear. No sleeve insignia or fabric detail is prominent; the glove dominates. | estimated |
| **Handedness / sidedness** | Right-handed shooter. No mirror variant observed. | measured |

### 1.3 Screen coverage and HUD interaction

All coordinates are 2376×1080 % of width/height. HUD anchors from the existing motion spec: AIM circle ≈ (9.7 %, 67.1 %), FIRE circle ≈ (80.0 %, 67.1 %), contextual reload ring ≈ (83.5 %, 49.0 %), ammo digits/ticks x ≈ 90.7–94.0 %, y ≈ 16–55 %, pause top-left.

| Moment | Gun / hands coverage (estimated unless noted) | HUD / layering observation |
|---|---|---|
| **Rest / fire** (0.40 s, 1.15 s) | Gun body x 52–66 %, top ≈ 49 % H; right glove + gun bbox x 48–73 %, down to bottom edge. Left hand absent. | Does not touch FIRE (right edge of glove ≈73 % W), AIM, reload ring or ammo. HUD buttons sit clear of the gun. No centre crosshair (measured). |
| **Reload lift / raise peak** (8.30–8.49 s) | Left hand enters from bottom-left/centre; gun rises/rolls to centre-right. At raise peak (8.39–8.47 s) gun body top ≈ 20–22 % H (measured spec); accent at 73.9 %, 44.5 %. At 8.49 s the two-hand group spans roughly x 29–78 % W, y 16–100 % H. | Gun rises into the playfield/drone area (under the Wave pill), but stays left of the ammo column. Reload ring near (83.5 %, 49 %) sits just right of the gun; red RELOAD prompt at ≈43–49 % W, 66–68 % H can be covered by the left glove. HUD draws above the viewmodel. |
| **Canted hold / mag out** (8.49–8.81 s) | Gun canted heavily, top of slide pointing upper-left; slide/body spans ≈ x 45–80 % W, y 20–72 % H. Right hand x ≈52–80 %, left hand + forearm x ≈25–55 %, filling the lower-centre. | Left hand stops at ≈x 25–30 % W, far from AIM (9.7 %). FIRE button remains visible/disabled. Reload progress ring/icon drawn above. |
| **Swing far right-down** (8.81–9.22 s) | Gun swings right/down to accent (83.7 %, 83.9 %) at 9.17–9.20 s; gun body roughly x 63–87 % W, y 55–81 % H; right glove x ≈66–85 % W at bottom. Left hand absent. | Gun/glove passes directly behind/near the **FIRE** button at (80 %, 67 %); FIRE circle is dimmed and drawn above the gun. Ammo panel untouched. |
| **Return to centre + work** (9.35–10.08 s) | Left hand re-enters; at 9.70 s both hands and gun at centre: gun body ≈ x 49–70 % W, y 35–60 % H; at 10.05 s left hand spans ≈33–54 % W, y 56–100 %, right glove ≈53–71 % W, y 50–100 %. | Centre-left/centre-bottom screening; HUD remains legible; top-right reload ring is clear. |
| **Second dip / return** (10.15–10.36 s) | Left hand opens and withdraws; gun rotates upright, brief dip low-right (accent 69.7 %, 83.8 % at 10.22 s), back to rest by 10.39–10.40 s. | FIRE area briefly near gun again; gone before refill 10.415 s (17/17, ticks white). |
| **Refilled** (10.448 s) | Back to one-handed rest pose; only right glove and gun visible. | 17/17 white, reload ring gone. |

**Layering takeaway:** the 1P viewmodel is the bottom visual layer; HUD controls stay above it. Light Wars tolerates the gun passing behind the disabled FIRE button during reload, but at rest keeps the gun left of FIRE and clear of the ammo column, AIM and pause.

### 1.4 Firing and recoil: what the hands do

- **Single shot (1.100 s; measured):** recoil peak **+65 ms** after the shot. Orange accent rises **163 px = 15.1 % H**; horizontal shift is only **+8 px (+0.3 % W)**. 90 % recovered by **+198 ms**; visually settled by ≈280–300 ms. Gun appears ~10–15 % larger, pitched up ~12–18°, slight roll (estimated); it pivots near the grip so the camera-facing rear grows and shifts within the screen.
- **Right hand during recoil:** the glove stays anchored in the lower-centre/lower-right, fingers wrapped; all visible motion is the gun rising/rotating/enlarging against the glove. No trigger-finger release or reset is readable at 60 fps (the glove/hand occludes it). No support hand appears.
- **Auto fire (5.459–8.012 s; measured):** 196.4 ms/shot mean (std 24.4 ms); each shot repeats the kick, with the gun riding 6–9 % H above rest between shots and peaking ~17–24 % H above rest; alternating frame-to-frame pose (up-left / up-right-ish) is visible around the burst. Right hand remains bottom-centre; the support hand never comes up during the burst.
- **Visual effects that sell shots:** brass casings eject up-right across the right side toward the ammo HUD over ≈0.35–0.5 s; a warm starburst/hit X appears at the target; **no large muzzle flash is visible at the gun from behind**; a warm rim/edge appears on the gun at the shot frame. This keeps the screen cleaner than a centre-screen muzzle flare.
- **After the last (17th) shot at 8.012 s:** ammo goes 0, digit/bars red, reload ring red; recoil settles; **visible lift starts at ≈8.25 s (+0.238 s)** when the left hand enters. So Light Wars does not start the hand animation on the exact empty frame; there is ~0.24 s of recoil/feedback before the reload gesture visibly begins (the asset clip itself starts with a short settle segment, so triggering gameplay reload immediately is still compatible with the normalized track).

### 1.5 Empty reload at 60 fps — observed choreography

Reference clip times; reload start 8.25 s, duration 2.165 s, refill 10.415 s. `p = (t − 8.25) / 2.165`. The asset clip is 4.1667 s and plays at ≈1.948×, so normalized phases below match `A_FP_WK-11_Viper_Reload_Empty` (asset-derived) frame-for-frame.

| Time (s) | p | Gun (estimated unless noted) | Left hand / forearm | Right hand | HUD / other |
|---|---|---|---|---|---|
| 8.012 | — | Last shot recoil begins; accent peak region until ≈8.05. | Absent. | Locked on grip; recoil. | Ammo 0, red digit, red reload ring. (measured) |
| 8.20 | — | Recoil settled; gun upright at rest. | Fingertips not yet in frame. | Rest grip. | Red ring at ≈(83.5 %, 49 %); red RELOAD prompt visible. |
| 8.25 | 0.000 | Lift starts; gun still mostly upright. | Fingertips/knuckles enter from bottom centre-left, fingers half-curled in a loose "C". | Starts rotating wrist. | Reload begins; FIRE disabled/dim. (measured lift start) |
| 8.28–8.31 | 0.014–0.028 | Gun begins to cant/rise. | Left hand rises to lower-left of gun, open, thumb up/inside; first clear forearm. | Grips and rolls gun; gun top still low. | — |
| 8.33–8.39 | 0.037–0.065 | Fast cant/raise: gun rolls strongly counter-clockwise on screen, muzzle up-left; accent (70.7 %, 50.9 %) → (73.9 %, 44.5 %). | Left hand reaches under grip/magwell, fingers curling. | Right glove rotates with gun; back of hand faces camera lower-right. | Gun top approaches ≈20–22 % H. |
| 8.40–8.44 | 0.069–0.088 | **Raise/cant peak**: heavily canted, larger/closer; slide top facing upper-left. | Fingers wrap under magwell; old magazine mostly occluded in palm. | Stable master grip; thumb/knuckle guard prominent. | Peak of first raise. |
| 8.45–8.51 | 0.092–0.120 | Held canted at centre-right; accent around (71–73 %, 46–55 % H). | Left fingers clearly cupped around magazine base below grip; forearm crosses lower-left. | Holds cant with micro-sway. | Reload ring still top-right. |
| 8.52–8.66 | 0.125–0.189 | Gun starts easing down/out of the peak, still canted; accent descends toward (70–73 %, 55–61 %). | Left hand pulls magazine down-left; magazine body visible between fingers; hand travels left/down. | Holds cant; slight counter-rotation. | No fresh mag yet. |
| 8.67–8.76 | 0.194–0.236 | Cant peak ends; accent ≈(73.5–74.4 %, 54.8 %); gun still canted, magazine well empty. | Left hand and old magazine withdraw down-left, exiting bottom edge by ≈8.75–8.82 s. | Right hand alone on canted gun. | FIRE dim. |
| 8.81–8.85 | 0.259–0.277 | **Swing right/down begins**: accent (80.0 %, 65.0 %) at 8.91. | Absent. | Right wrist swings the gun toward lower-right. | — |
| 8.90–9.05 | 0.300–0.370 | Gun sweeps down/right toward FIRE; accent (82.2 %, 76.6 %) at 9.01. | Absent (withdrawn). | Right glove fills lower-right behind gun. | Gun crosses toward disabled FIRE. |
| 9.17–9.20 | 0.425–0.439 | **Far right-down peak**: accent (83.7 %, 83.9 %); gun body ≈ x 63–87 %, y 55–81 %. | Absent. | Right glove lower-right; gun rests near FIRE circle. | FIRE circle drawn above gun. |
| 9.28–9.33 | 0.476–0.499 | Gun still low-right, beginning to lift back; accent (82.5 %, 78.4 %) → rising. | Left fingertips re-enter at bottom center-left ≈9.33–9.38, index extended. | Starts bringing gun back up/left. | — |
| 9.38–9.47 | 0.522–0.564 | Gun returns toward centre canted; accent (79.0 %, 69.0 %) → (73.5 %, 65.6 %). | Left hand rises with index finger leading (pointing right/up); fresh magazine hidden/occluded in palm. | Rolls gun into second cant. | — |
| 9.50–9.63 | 0.577–0.637 | **Centre return**: gun at centre-right, accent (68.3–69.4 %, 55.4–60.8 %). | Left hand reaches under magwell and wraps fingers around grip base; fresh mag seats under/inside magwell (mostly hidden). | Right hand holds gun canted at centre. | HUD target area partially covered by gun/hands. |
| 9.67–9.80 | 0.656–0.716 | Centre hold, accent ≈(68–69 %, 55–61 %). | Four left fingers clearly stacked around the front/bottom of the grip; thumb/guard pad visible; palm pushes mag home. | Right hand steady. | — |
| 9.83–10.05 | 0.730–0.831 | Small re-tilt/closer hold; accent drifts to (64–67 %, 65–66 %); gun top ≈35–40 % H. | Left hand shifts to an open/braced pose at the lower grip: index finger extended left, other fingers curled/relaxed; still touching the gun. **No visible charging-handle or slide pull.** | Right hand holds; gun re-orients slightly. | Red damage vignette may appear (unrelated drone hits in capture). |
| 10.06–10.17 | 0.836–0.887 | Gun begins to rotate upright; accent (69.3 %, 80.0 %) at ≈10.18. | Left hand opens fully (palm/guard pad toward camera), fingers extend and drop away from gun. | Right wrist unrolls gun and dips it slightly. | Left hand leaves the magwell before gun upright. |
| 10.20–10.26 | 0.898–0.926 | **Second dip right-down**: accent ≈(69.7 %, 83.8 %) at 10.22 s; gun canted less, rolling upright. | Absent by ≈10.25 s. | Right hand alone, rotating gun upright. | FIRE dim; red ring still visible. |
| 10.30–10.38 | 0.949–0.986 | Gun rises back to upright rest; accent (64.5 %, 82.1 %) → (61.3 %, 77.3 %) → rest (60.0 %, 74.9 %). | Absent. | Right glove returns to the one-handed rest pose. | — |
| 10.39–10.40 | 0.988–0.994 | Rest pose; accent returns to (60.5 %, 70.5 %). | Absent. | Rest grip. | Ammo still 0/17, red ring. |
| **10.415** | **1.000** | Ready. | Absent. | Rest grip. | **Refill 0 → 17/17**; ticks white; reload ring gone. (measured) |

### 1.6 Support-hand timeline — the short version

| Phase | Interval (p) | Left hand | Magazine |
|---|---|---|---|
| **Enter + cant** | 0.00–0.09 | Enters bottom-left, loose C-shape, moves under grip as gun rolls/raises. | Old mag still in gun. |
| **Grab + extract** | 0.09–0.19 | Fingers cup magazine base; pulls down-left. | Old mag pulled out; visible briefly, exits frame with hand. |
| **Exit / swing** | 19–0.43 | Absent (off-screen retrieving fresh mag). | Old mag gone; empty well visible in canted gun. |
| **Re-enter + insert** | 0.43–0.64 | Index leads; hand rises, wraps under magwell. | Fresh mag mostly hidden in palm; seated under magwell. |
| **Hold / "work"** | 0.64–0.83 | Fingers wrapped; then index extends left and palm opens while still beside grip. | Fresh mag in gun (hidden). No visible bolt/slide manipulation. |
| **Release / settle** | 0.83–1.00 | Opens, withdraws down-left; gone by ≈0.92. | Gun rotates upright and settles. |

### 1.7 What the Light Wars capture does **not** show (avoid over-interpreting)

1. **No sustained two-handed grip.** The support hand is absent for ~85 % of the captured clip (all of rest, single shots and auto burst). Support-hand assets exist for every gun (`SupportHolds`), but in this Solo capture they are not used outside reload; ADS was never captured (dark-room gate), and `SupportHolds` may be used there or on other weapons.
2. **No visible slide rack / slide release by the hand.** Earlier notes called the 9.8–10.1 s beat "rack/clears", but 60 fps frame review shows the left hand remaining at the lower grip, opening with an extended index finger and withdrawing. Any bolt/charging-handle/cartridge motion belongs to the weapon-only clip or is occluded. Claim only what is visible: **support hand seats the mag, holds, opens and leaves; gun re-tilts**.
3. **No visible trigger-finger discipline.** The right glove hides the trigger finger; firing is readable from gun recoil, casing eject and target hit effects, not from finger motion.
4. **Fresh magazine is not showcased.** It enters already in the palm and is largely covered by fingers/grip; only the old magazine is briefly visible during extraction.
5. **No audio measurement in this pass.** Beat timings in §4 tables are proposed cues, not claims about Light Wars audio.
6. **Only one weapon and one empty reload were captured.** Tactical reload is known only from asset clip duration (3.4667 s → ≈1.78 s at 1.948×); ADS pose/FOV/sensitivity on device are unknown.
7. **The glove hides finger joints at rest.** Individual fingers read clearly only when the support hand cups the magwell; the right hand reads as a solid gloved fist/paddle shape, which helps silhouette clarity.

### 1.8 Rig, hand-seat configs and why baked IK clips matter (asset-derived, read-only inspection)

Read-only UnityPy inspection of `split_UnityDataAssetPack.apk → assets/bin/Data/datapack.unity3d` (223 AnimationClips, 1,964 GameObjects, 1,818 Transforms; 22 weapon families, including `WK-11`/Viper). Only names, structure and counts are summarised here; no asset data is reused.

**Scene structure under `Arms/`**

| Item | Finding | What it implies |
|---|---|---|
| `Arms/root/...` | **163 transforms**; pelvis → `spine_01..05` → clavicles/upperarms/lowerarms → `hand_l/r`. Per arm: `upperarm` + twist/corrective bones, `lowerarm` + twist/corrective bones, `hand` with metacarpal + 3-joint chains for four fingers and a 3-joint thumb → **38 finger/thumb bones** total in the rig. | A full-body-style FP arm rig (unusual fidelity for mobile) with twist/corrective bones to keep wrists/forearms from collapsing visually. |
| IK / weapon hooks | `root/ik_hand_root` → `ik_hand_gun` → children `ik_hand_l`, `ik_hand_r`; `weapon_r` is a child of `hand_r`; `weapon_l` under `hand_l`; `Arms/Camera`, `Arms/camera_bone`, `IK weapon_bone`, `ik_hand_gun_additive`. | The animator authored gun and hand targets in rig space; the weapon attaches to the right hand; an additive gun/hand IK container exists (`ik_hand_gun_additive`). |
| `Arms/UltimateArms/...` | **72 transforms**, pelvis → `spine_01..03`; 3-joint fingers (no metacarpals/twists) = **30 finger/thumb bones**. Its `SK_Glove_01` GameObject has a `SkinnedMeshRenderer` bound to mesh **`BlueArms`**, **67 bones**, **2 submeshes/material slots**. | The only skinned glove/arm mesh found under Arms: a 2-material (likely glove + sleeve) arm mesh with full finger chains. `SKM_SciFi_Arms` has only a Transform in the static scene. |
| Clip binding targets | `A_FP_WK-11_Viper_Idle_Pose` has **523 generic bindings**, resolving to **162 unique transform paths** under `root/...` (IK targets, both arm chains, twist/corrective bones, fingers, weapon hooks). `Reload_Empty` uses **198 streamed curves** (asset_findings). | Clips animate essentially the whole rig densely, not just two hand targets. Because the packaged clips bind `root/...` while the skinned mesh sits under `UltimateArms`, some runtime retarget/driver logic (not readable in encrypted MonoBehaviours/IL2CPP) must map them. |
| Camera FOV | `Arms/Camera` **80°** near 0.01; `AR Camera` 60°; `ScopeCamera` 20°. | Viewmodel authored for a very wide first-person camera; this contributes to the dramatic close-up scale. |

**VIPER first-person clips (asset-derived; all sampled at 60 Hz)**

| Clip | Duration | Note |
|---|---|---|
| `A_FP_WK-11_Viper_Idle_Pose` | 0.1667 s | Rest pose identical to first/last frame of reload/draw clips. |
| `A_FP_WK-11_Viper_Quick_Draw` | 0.8333 s | Equip: gun IK target travels ~3.93 rig units, peaks ~0.30 s, settled ≈0.50 s. |
| `A_FP_WK-11_Viper_Reload_Tactical` | 3.4667 s | Tactical reload; armory "RELOAD 1.78 S" = this clip at 1.948×. |
| `A_FP_WK-11_Viper_Reload_Empty` | 4.1667 s | Empty reload; at 1.948× = **2.139 s** vs **2.165 s** measured on device. |
| Weapon-only: `A_W_WK-11_Viper_Fire` / `_Fire_Empty` | 0.6667 s | Bolt blowback starts ≈33 ms, held to ≈67 ms, back by ≈133 ms; hammer/trigger cycle ≈133 ms; rest is idle tail. Empty variant leaves trigger pulled / no hammer reset. |
| Weapon-only: `_Reload_Tac`, `_Reload_Empty` | 3.4667 / 4.1667 s | Animate bolt, charging handle, magazine, cartridges separately from the FP arms clip. |

The reload IK-track summary from `asset_findings.json`: gun target rises 0.06–0.08 m with 64–94° pitch in 10–20 %; left-hand target reaches ~0.71 m / 170–177° at 10–20 %, withdraws to ~0.18 m by 40 %, briefly returns at 55–60 %; gun has small 15–20° adjustments in 65–80 %; right-hand IK target does not move at all. This matches the visual: **right hand is the anchor, left hand does all manipulation, gun is the stage**.

**Hand-seat / grip configuration JSON (structure only)**

| TextAsset | Guns | Structure | Interpretation |
|---|---|---|---|
| `PackHandSeats` | 22 | Per gun: left/right `hold`, `shift`, `anchor` vectors; `left.reload` overrides (**105 total** across guns, empty and tactical, phases 0.10–0.90; common 0.20/0.45/0.70); `right.reload` overrides (**47**). VIPER (`s03x_w01`): left overrides at 0.20/0.45/0.70 for both empty and tactical; right override at 0.70. | Key hand-seat poses at reload phase anchors: the choreography interpolates/derives hand placement from these per-gun seats. The right hand has far fewer overrides because it mostly holds the weapon. |
| `SupportHolds` | 27 guns (50 entries: 27 left, 23 right) | Each entry: `from`, `wrist`, `turn` quaternion, **10 finger quaternions** (5 digits × 2), **5 tip quaternions**. | Ready-made two-handed support grips per weapon (and attachment): wrist position/orientation + finger curls + fingertip targets. Existence is certain; gameplay use outside reload is unverified. |
| `TacticalGripFits` | 21 guns | Per gun: left and right finger-fit presets (counts vary 1–8 left, 0–10 right); each preset has 10 finger joint angles (deg), wrist, orientation, shift, turnDegrees. | A pose library of alternative support-hand grips (e.g., foregrip/attachment variations). Lets one 67-bone glove serve many weapon shapes. |
| `GloveMotion` | 22 gun ids | 510,294-byte binary beginning `S1G4`; contains 22 weapon ids and attachment/state keys (`ub_vertical`, `ub_angled`, `ub_stubby`, `ub_mounted`, `ub_stubby8`, `carry`, `Pump`). Not decoded in this pass. | Almost certainly pre-baked glove/finger motion data keyed by gun and attachment (name + size + keys). Shows Light Wars avoids runtime finger solving by storing per-gun hand motion data. |

**Why baked IK clips matter**

- **Authoring with IK, playing back baked.** Animators pose hand and gun IK targets against weapon contact points (magazine, magwell, charging handle) and bake the resulting finger/arm rotations into dense 60 Hz curves. Playback needs no runtime IK solver, no collision checks and no per-frame allocations; every game sees exactly the authored contact.
- **IK controls still visible in data.** The clips carry curves for `ik_hand_gun`, `ik_hand_l`, `ik_hand_r` *and* the final per-bone transforms of arms/fingers. Whether the game uses the IK targets live or simply plays the baked FK is hidden in encrypted code, but the data is authored as a complete baked performance either way.
- **Per-gun reuse through configs.** One glove mesh + one shared rig serves 22 guns because per-gun wrist seats (`PackHandSeats`), support-hold finger quats (`SupportHolds`), grip-fit presets (`TacticalGripFits`) and baked glove data (`GloveMotion`) isolate the gun-specific part.
- **Runtime speed-up vs authored weight.** Light Wars authors a 4.17 s empty reload and plays it at 1.948× so the armory stat (tactical 1.78 s) controls gameplay. That is why the motion reads fluid but slightly accelerated. For Real War, better practice is to author at the target duration so contact beats keep their weight (DICE makes the same point about speeding up reloads).
- **Separate weapon-only clips.** The gun's bolt/trigger/charging handle/mag parts are animated independently of the arms clip, letting the same arm performance drive weapon-only mechanics and letting fire have its own 0.667 s weapon clip. Real War can reproduce this cleanly by making weapon parts child bones/nodes of one rig and animating them in the same baked reload clip (simpler, deterministic) plus a short additive fire cycle.

### 1.9 Reference lessons for Real War — take principles, not assets

| Light Wars principle worth keeping | How Real War applies it originally | Do **not** copy |
|---|---|---|
| Full-finger gloved hands, visible forearm, hard pad silhouette | Original charcoal tactical glove with segmented knuckle/thumb protection, subtle ember cuff tab; two full arms | Glove shape, hard-pad design, grey-bronze colour scheme, arm mesh, skin, animations |
| Big, readable canted presentation during reload | Each Reload_Empty pulls the gun inboard, cants 18–32°, and keeps mag-out/bolt beats in the lower-centre stage | Exact canted trajectory (§4.5 track), 83.7 %/83.9 % hit points |
| Right hand anchors, left hand stages the show | Two-handed rest; during reload right hand keeps master grip/trigger control and rolls weapon, left hand does mag/bolt work | One-handed pistol rest (not appropriate for carbines/rifle) |
| Restrained idle sway, strong recoil snap | 0.3–0.5 % breathing; ~65–80 ms recoil peak and ~220–300 ms settle, damped in ADS/reload | Exact LW piston/accent numbers; our values are tuned per archetype |
| HUD stays above viewmodel; rest stays clear of controls | Keep rest geometry out of FIRE/AIM/ammo zones; permit crossing disabled FIRE only during reload | Reload ring placement/copy, "RELOAD" prompt styling |
| Baked dense clips + per-gun hand seats | Shared arm rig + baked per-weapon reload clips + authored event markers | `PackHandSeats`, `SupportHolds`, `TacticalGripFits`, `GloveMotion` data or values |

---

## 2. Real-world weapon handling reference

This section summarises publicly documented technique and manual-of-arms; it is the physical basis for the choreography in §4.

### 2.1 Handgun grip, trigger discipline and recoil management

- **High grip, thumbs forward.** The web of the strong hand sits as high on the backstrap as the beavertail allows; the support palm fills the gap on the grip side (forward of the strong-hand knuckles), with both thumbs pointing forward along the frame, strong thumb stacked over support thumb. More contact area and a higher grip shorten the lever arm around the web, reducing muzzle flip. ([MantisX](https://mantisx.com/blogs/news/holding-a-handgun-for-maximum-accuracy-try-these-3-tips); [Airsoft Shot Timer grip guide](https://airsoftshottimer.com/en/posts/pistol-grip-technique-guide/))
- **Pressure and wrists.** Around 60 % of maximum crush, split roughly 60 % support / 40 % strong (some competitive shooters go 70/30), lets the strong-hand trigger finger move independently. Over-gripping (>70 %) causes tremor, sympathetic finger movement and fatigue. Wrists stay straight and locked so recoil travels into the forearm's skeletal structure; the support hand provides most of the clamping force. ([Airsoft Shot Timer grip guide](https://airsoftshottimer.com/en/posts/pistol-grip-technique-guide/); [MantisX](https://mantisx.com/blogs/news/holding-a-handgun-for-maximum-accuracy-try-these-3-tips))
- **Recoil path.** Because the bore axis sits above the grip, recoil rotates the pistol upward around the web. The goal is not to push the gun down while firing (causes anticipation/low shots) but to be a stable "vice": high grip, no gaps, isometric push-pull between hands, firm pinky, and letting the sights settle back on target. ([MantisX](https://mantisx.com/blogs/news/holding-a-handgun-for-maximum-accuracy-try-these-3-tips); [Airsoft Shot Timer grip guide](https://airsoftshottimer.com/en/posts/pistol-grip-technique-guide/))
- **Trigger discipline.** Until the sights are on the target and the decision to shoot is made, the trigger finger is straight and indexed along the frame, outside the trigger guard — also during movement, reloads and malfunction checks. ([Blue Alpha — Trigger Discipline](https://www.bluealphabelts.com/trigger-discipline-firearm-safety-habit/))
- **Trigger control and reset.** Apply smooth, continuous rearward pressure without disturbing sight alignment; let the finger reset forward just enough to hear/feel the click after the shot, without fully removing it during sustained fire. ([MCRP 3-01A §4003](https://www.marines.mil/Portals/1/MCRP%203-01A%20z.pdf), mirror [globalsecurity.org](https://www.globalsecurity.org/military/library/policy/usmc/mcrp/3-01a/mcrp3-01a.pdf))
- **What is visible in first person:** the trigger finger's transition from straight/indexed to on the trigger; the trigger moving rearward; the muzzle climbing along an arc; the whole pistol+wrist rotating slightly; recoil impulse traveling up the forearm; then muzzle return and finger reset. On a mobile screen, the most readable cues are trigger/index change, muzzle climb, and case ejection — not micro wrist flexion.

### 2.2 Carbine / rifle: contact points, sight alignment and recoil

- **Four contact points (UF PRO / Rick Crawley):** (1) fire-control hand on the grip below the trigger, (2) support hand on the handguard/vertical foregrip, (3) stock weld in the crook of the strong-side shoulder, (4) cheek weld on the stock. Drive the rifle/optic straight up to the eye rather than tilting the head to find the optic. ([UF PRO — Rifle Fundamentals: Stance and Grip](https://ufpro.com/blog/shooting-stance-grip))
- **Who controls muzzle rise:** the fire-control (strong) hand establishes a high, firm purchase and runs the trigger; it is *not* the hand driving the gun back into the body. The **support hand** controls the front end: thumb over the bore / handguard, four fingers wrapped below (or wrapping a vertical grip that abuts the rear of the palm), elbow tucked in, with push-pull isometric tension between the hands. Pulling the support hand back into the grip/shoulder stabilises the muzzle; a relaxed support hand or elbows-out position allows nose rise. ([UF PRO](https://ufpro.com/blog/shooting-stance-grip))
- **Stock weld and cheek weld (USMC MCRP 3-01A):** stock weld is firm contact between cheek and stock; it fixes eye relief (normally 2–6 inches from the rear aperture) and, with correct butt placement in the shoulder, lets the rifle come up to the same sight picture quickly. Sight alignment (front sight centered in rear aperture, top of front post level with aperture centre) is more critical than sight picture (placing aligned sights on target). ([MCRP 3-01A §4001](https://www.marines.mil/Portals/1/MCRP%203-01A%20z.pdf))
- **Breathing, trigger, follow-through, recovery:** hold breath around the natural pause for precise shots; apply uninterrupted smooth rearward trigger pressure; keep the trigger finger off the receiver/trigger guard so it does not drag the rifle; continue the fundamentals through follow-through until the round exits; recovery to the next sight picture starts as soon as the shot breaks. ([MCRP 3-01A §4002–4004](https://www.marines.mil/Portals/1/MCRP%203-01A%20z.pdf))
- **First-person translation:** at hip/ready the support hand stays visibly clamped on handguard/foregrip; in ADS the strong-side shoulder and cheek carry the stock, the head does not bob, and the support forearm pulls rearward. On a shot, the rifle translates back into the shoulder first, then the muzzle rises; the support hand counter-pulls the front end down while the strong wrist flexes; the optic/reticle jumps and settles; the support hand does not slip.

### 2.3 Manipulation mechanics and timings by platform

#### (a) AR-pattern carbine / modern carbine

- **Controls:** magazine release button on the right side of the receiver (right index finger); bolt catch/release paddle on the left side; charging handle at the rear of the receiver; bolt locks to the rear on an empty magazine. ([Crate Club — How to Reload an Assault Rifle](https://crateclub.com/blogs/loadout/mastering-how-to-reload-an-assault-rifle-a-comprehensive-guide))
- **Emergency (empty) reload:** recognize click/bolt lock → bring the rifle into the "workspace" roughly 8–12 inches in front of the face while keeping eyes up → support hand indexes a fresh magazine (index finger flat along the front spine pointing at the top round) → right index presses mag release, empty mag falls free → drive fresh magazine straight up until it seats firmly → release bolt (support-hand thumb/palm hits bolt catch paddle — "slap" — faster; or pull and release charging handle — slower, gross-motor backup) → drive rifle back to sight picture. Do not overlap "out, in, release" so closely that the bolt closes on an unseated magazine. ([Crate Club](https://crateclub.com/blogs/loadout/mastering-how-to-reload-an-assault-rifle-a-comprehensive-guide))
- **Tactical reload (round still in chamber):** fresh mag brought up first; old partial mag is removed and retained/tucked into a dump pouch (L-shape or swap method), never dropped; fresh mag inserted; **no bolt manipulation** (bolt is already closed). ([Crate Club](https://crateclub.com/blogs/loadout/mastering-how-to-reload-an-assault-rifle-a-comprehensive-guide))
- **First-person beats that matter:** hand leaves handguard → old mag falls → fresh mag enters from lower-left, top round/front spine visible → straight-up insertion → palm strike/baseplate seat → hand travels to left-side bolt paddle → bolt slams forward → hand returns to handguard → rifle rolls upright.

#### (b) Pistol

- **Controls/mechanics:** slide locks to the rear on empty; magazine release button at the trigger guard; magazine inserts straight until it clicks; chamber a round with the slide release lever (strong-hand thumb or support-hand thumb — faster) or by pulling the slide back and releasing (overhand/backstrap method — more reliable under stress). ([Airsoft Shot Timer — Pistol Reload Times](https://airsoftshottimer.com/en/posts/magazine-reload-guide/))
- **Emergency / slide-lock reload standard steps:** perceive slide lock → trigger finger off trigger → press magazine release (no grip change) → empty mag falls free → support hand grabs fresh mag from pouch with index along front edge → tilt gun slightly toward support hand so magwell faces it (gun still close to vertical; no exaggerated "tactical flip" is needed for a free-falling mag) → insert firmly until click → release slide (lever faster; pull-and-release safer) → push gun toward target and reacquire sights. ([Airsoft Shot Timer — Pistol Reload Times](https://airsoftshottimer.com/en/posts/magazine-reload-guide/))
- **Tactical reload / reload with retention:** keep gun pointed at threat; bring fresh mag up held in fingers; pinch/strip old mag with support hand, insert new mag, stow old mag in pouch. RWR stows the old mag first, then fetches new; slower and leaves the gun empty longer. ([Airsoft Shot Timer — Pistol Reload Times](https://airsoftshottimer.com/en/posts/magazine-reload-guide/))
- **Timings (shot-to-shot, shot timer, belt pouch; web):** typical carry shooter **2.5–3.0 s**; deliberate dry-fire practice **1.8–2.2 s**; solid club competitor **1.5–1.8 s**; A-class **1.2–1.5 s**; top tier **<1.2 s**. Tactical reload: beginner <4.0 s, intermediate <3.0 s, advanced <2.5 s. Isolated "fresh mag from pouch to bottom of grip" par time for a Grandmaster is ~0.6 s. ([Airsoft Shot Timer — Pistol Reload Times](https://airsoftshottimer.com/en/posts/magazine-reload-guide/))
- **Light Wars comparison:** VIPER tactical 1.78 s / empty 2.14 s is faster than an average shooter and near a good club competitor's slide-lock reload — believable for a trained character, and much slower than a typical arcade 1.0–1.3 s reload.

#### (c) SMG / PDW — MP5 / MP7 style

- **HK MP5-family manual of arms (closed-bolt, roller-delayed):** magazine release is a paddle inside/behind the trigger guard; cocking lever on the left front of the handguard can be locked into a notch. The HK operator manual's RELOAD sequence: **lock cocking lever to the rear → remove magazine → insert fresh magazine → give a tug down on the fresh magazine → vigorously slap the cocking lever out of its notch so the bolt flies forward** (do not ride it). The LOAD procedure similarly seats the mag (two-stage lock), checks it, then slaps the cocking lever. ([HK Submachine Gun Operator manual](https://hk-manuals.s3.amazonaws.com/files/Instruction/Training_Division/HK_SUBMACHINE_OPERATOR.pdf), pp. Load/Unload/Reload; [HK MP5/SP5 operator manual](https://hk-usa.com/wp-content/uploads/2025/01/SP5-Series-Operators-Manual.pdf))
- **HK MP7A1-style PDW:** last-round bolt hold-open on an empty magazine; the bolt catch/release lever and charging handle allow manual lock-back; pressing the bolt release (or slapping/releasing the charging handle) sends the bolt forward. Paddle-style magazine release; stick magazine inserts straight and seats with a palm push. ([HK MP7A1 Operator's Manual PDF](https://s3.amazonaws.com/hk-manuals/files/Military/MP7/MP7A1_Operators_Manual.pdf); [Heckler & Koch MP7 product page](https://www.heckler-koch.com/en/Products/Military%20and%20Law%20Enforcement/Submachine%20guns/MP7))
- **Why SMGs differ in games/cinema:** the "HK slap" is an open-hand palm strike forward on the cocking handle, not a pinch-and-pull; it is fast, loud and silhouettes beautifully because the support hand separates from the gun and sweeps forward. On a closed-bolt gun emptied to bolt-closed, the player must first lock/pull the handle back before slapping; on a hold-open empty state, the handle is already latched rearward and the slap simply releases it. Pick one consistent model per weapon and show it in the empty state (bolt/charging handle visibly locked back).
- **DICE's MP40 example (Battlefield V):** some guns need a different reload when empty vs partial because the bolt/action does not end in the same state after the last shot. The empty version was authored first and is longer; the partial version drops the empty-only action. ([DICE — Animating weapons for Battlefield V](https://ea_dice.artstation.com/blog/jMao/animating-weapons-for-battlefield-v))

#### Consolidated manipulation table

| Platform | Empty-state gun condition | Emergency reload (empty) | Tactical reload (partial) | Realistic trained cadence (web-derived; proposed for Real War v2) |
|---|---|---|---|---|
| **AR-pattern carbine (MK-17)** | Bolt locked back; magazine empty | Cant inboard; support hand fetches fresh mag; right index hits mag release; old mag drops; fresh mag straight in; palm seats; support hand slaps bolt catch paddle; back to handguard | Fresh mag up first; old partial mag stripped and tucked off-screen; fresh mag in; no bolt action | Emergency ~1.9–2.2 s; tactical ~1.6–1.9 s. Real War v2 proposal: **1900 / 1600 ms**. |
| **Pistol (reference / VIPER)** | Slide locked back | Cant slightly; mag release; fresh mag in; slide release lever or pull-and-release | Retain partial mag; swap; no slide action | Avg 2.5–3.0 s; trained 1.8–2.2 s; tactical 2.5–4.0 s. LW VIPER: **2.14 s empty / 1.78 s tactical** (played at 1.95×). |
| **SMG/PDW, HK style (HORNET-9)** | Bolt/charging handle locked back; mag empty | Cant; right index presses paddle; old stick mag drops; fresh mag straight in; palm seats; support palm slaps locked charging handle forward; back to angled foregrip | Fresh mag up; old partial mag retained/tucked; fresh mag in; no slap | Emergency ~1.7–2.0 s; tactical ~1.4–1.7 s. Real War v2 proposal: **1700 / 1400 ms**. |
| **Precision rifle, semi-auto (RAPTOR-50)** | Bolt locked back; big box mag empty | Lower/cant rifle off cheek; release big mag; fresh box mag in (front lug then rock/seat); palm strike; support hand pulls side charging handle full stroke and releases; settle behind scope | Fresh box mag up; old partial mag retained; fresh mag in; no charging action | Emergency ~2.3–2.8 s; tactical ~2.0–2.4 s. Real War v2 proposal: **2500 / 2100 ms**. |

Timings in the last column are **proposed Real War v2** targets combining the pistol/AR training ranges above with weapon weight and animation readability; they are not measured Light Wars values.

### 2.4 The firing cycle visible in first person

| Phase | Timing (real mechanical / visual) | What the player sees on the viewmodel | What it should trigger in animation |
|---|---|---|---|
| **Trigger take-up + break** | 0–15 ms before shot | Trigger finger draws rearward (if previously indexed, first 1–2 frames move it in); trigger rotates; rifle nudges rearward | Fire event at gameplay timestamp; muzzle flash/casing event 1–2 frames later |
| **Bolt / slide / carrier travel** | ~20–70 ms rearward, ~20–70 ms forward (semi-auto) | Ejection port opens/flashes brass; charging handle twitches on AR; bolt carrier visible through port; slide full travel on pistol | Weapon part bone `bolt`/`slide` travels; casing eject event at rear-most |
| **Recoil impulse into shoulder / grip** | Peak 50–80 ms after shot | Whole viewmodel translates back toward camera (scale +3–8 %), pitches up, stock seats into shoulder; hands stay clamped; support forearm pulls down | Additive root spring + optional baked upper-body additive; camera bump subtle, visual-only |
| **Follow-through / recovery** | 80–250 ms (heavier gun 300–350 ms) | Muzzle arcs back down; sight/reticle settles; support hand re-tensions; trigger finger resets and either stays on trigger (auto/follow-up) or lifts to index after cooldown | Spring settle; reticle kick/gap recovery; finger reset clip |
| **Auto-fire** | Repeats every `cooldownMs` (HORNET 280 ms) | Each cycle stacks before full settle; gun climbs, bolt cycles, casings eject | Additive auto clip matched to 280 ms; burst ramp; settle on release |
| **Empty lock / dry fire** | Last shot → bolt holds open; dry trigger → click | No bolt cycle on dry fire (already locked); trigger breaks with tiny nose dip; reload prompt | `Fire_Empty` additive; auto reload after ~80–150 ms or immediately |

### 2.5 Real-world handling vs "cool game" exaggeration

| Element | Real world | Game/cinema exaggeration | Recommended Real War balance |
|---|---|---|---|
| Reload speed | 1.5–3 s depending on skill/gear; heavy rifle slower | 0.8–1.4 s arcade reloads, often globally sped up | Current 1.2–1.8 s is arcade; keep for v1 gameplay, offer v2 1.7–2.5 s. Author for the real duration. |
| Gun cant | Slight tilt (pistol) or inboard roll (carbine) so magwell faces support hand | 40–90° showy roll, gun flying across screen | 18–32° inboard cant, in-place pull toward centre; no 80°+ spin except RAPTOR scope clearance (still ≤30°). |
| Magazine drop | Empty mags fall to ground in speed reloads; partial mags retained | Mag vanishes instantly; fresh mag teleports | Show old empty mag falling clear (0.15–0.25 s) then off-screen; fresh mag visibly carried from lower-left, never teleports. |
| Slide / bolt action | Lock-back or rack as separate step after mag seats | Hand waves near gun; slide racks itself mid-air with no hand contact | Explicit visible contact: MK-17 bolt paddle slap, HORNET charging-handle slap, RAPTOR charging-handle pull. |
| Trigger finger | Off trigger until on target | Finger permanently on trigger, even while reloading/sprinting | Indexed along receiver at hip/rest, on trigger in ADS/ready-to-fire, visibly off during reload. |
| Recoil | Mostly straight back into shoulder, muzzle rise, quick sight recovery | Camera screen-shake, huge vertical gun bounce | Gun/stock impulse + moderate muzzle rise; no violent full-screen shake; ADS attenuation; RAPTOR reticle jump. |
| Weapon scale | Real proportions | Oversized gun filling half the screen, tiny hands | Realistic long-gun proportions; both hands sized so grip circumference matches. |
| One-handed/dual-wield | Not for shoulder-fired long guns | Dual-wield SMGs, pistol twirl | Two-handed for all Real War long guns; one-handed only if a sidearm archetype is added later. |

---

## 3. Modern FPS first-person animation craft

### 3.1 Layered viewmodel architecture (industry pattern)

Top shooters separate **base poses**, **discrete authored actions** and **continuous procedural/additive layers** rather than authoring every outcome as one clip.

```
World camera (aim ray, arena zoom, visual-only kick)
└── Viewmodel layer (own FOV/near plane, full-screen transparent)
    ├── Base pose blend: HIP_IDLE  ← ads →  ADS_IDLE   (+ optional LOWERED/SPRINT)
    ├── Action state (one-shot, high priority): EQUIP | RELOAD_EMPTY | RELOAD_TACTICAL | INSPECT
    ├── Additive actions (on top of base or allowed states): FIRE | FIRE_AUTO | FIRE_EMPTY
    └── Procedural additive root: recoil springs, breathing, look-lag, movement bob, camera bumps
```

| Layer | Authored or procedural? | Examples | Why |
|---|---|---|---|
| **Core poses** | Authored full-body poses | `IdlePose` (hip/ready), `ZoomPose` (ADS), `SprintPose`/lowered | DICE calls these the core of the weapon set; all firing, reloads etc. are layered on them. Small weapons sit closer to centre, larger weapons further right; hands must look like they grip tightly with natural wrists. ([DICE](https://ea_dice.artstation.com/blog/jMao/animating-weapons-for-battlefield-v)) |
| **Discrete one-shots** | Baked full-body clips + event markers | Equip/draw, Reload_Empty, Reload_Tactical, Inspect, (Melee/Swap) | Contact-heavy phases need exact hand/mag/bolt alignment; playback is deterministic, cheap and jitter-free. |
| **Additive actions** | Short additive clips | Fire kick, bolt cycle, trigger pull, dry-fire click | Repeat at fire cadence; combine with any base/ADS pose without re-authoring reload-length clips. |
| **Continuous modifiers** | Procedural springs/curves | Look sway, breathing, bob, recoil settle, ADS pose blend | Organic variation and immediate input response; no extra memory; easy to damp per state/weapon. |
| **Camera/VFX/audio** | Procedural + event triggers | Visual camera bump, reticle gap, casings, muzzle flash, mag-drop mesh, click/thunk/slap sounds, haptics | Keeps feel synced to authored frames; camera motion must never desync aim geometry. |

**Light Wars already follows a variant of this pattern:** baked dense FP arm clips (Idle_Pose, Quick_Draw, Reload_Empty/Tactical), separate weapon-only Fire/Reload clips, per-gun hand-seat data, and a third-party `RecoilAnimation.Runtime.dll` string in the binary (parameters unreadable) — i.e., authored arm choreography plus a procedural recoil layer.

### 3.2 Timing, key beats and animation principles for first-person hands

**What top shooters optimise for**

- **Clarity of state.** Valorant's weapon team gives each gun a recognisable beat pattern: "two or three-beat" reloads, with visual and audio beats telling the player what state the gun is in and when it is ready to fire. ([Riot — How the VALORANT Arsenal was built](https://playvalorant.com/en-gb/news/dev/how-the-valorant-arsenal-was-built/)) Real War should make empty vs tactical reload and each archetype's bolt action audible/visible, not generic.
- **Holds + fast transitions.** DICE breaks reload flow "by hitting/holding strong actions and moving efficiently between those"; overall feel is stressed, tactical, weighty, with timing contrast. ([DICE](https://ea_dice.artstation.com/blog/jMao/animating-weapons-for-battlefield-v))
- **Immediate feedback.** GDC's "The Art of Destiny's First-Person Animation" (Bungie) and "The First Person Animation of Overwatch" (Blizzard) both stress responsiveness and readability of the player's action; the Overwatch talk covers subframe interpolation in the engine and pose layers so fast actions do not feel stepped or lose their silhouettes. ([GDC — Destiny 1P](https://www.youtube.com/watch?v=CXFLu8cityA); [GDC — Overwatch 1P](https://www.youtube.com/watch?v=7t0hLZd_8Z4); [GDC Vault session page](https://gdcvault.com/play/1017633/Animation-Bootcamp-Giving-Purpose-to))
- **First-person reference, not third-person reference.** Respawn's animators capture 1P reference with a phone held at mouth/eye level because hands/objects look different at 1P distances; that reference reveals small secondary motions that add "oomph". ([Game Developer — Apex mouth cameras](https://www.gamedeveloper.com/art/the-secret-to-apex-legends-gorgeous-first-person-animation-mouth-cameras))
- **Craft over speed-scaling.** DICE explicitly warns that making a reload play faster by scaling the clip "will probably just look sped up"; retime or re-author instead. ([DICE](https://ea_dice.artstation.com/blog/jMao/animating-weapons-for-battlefield-v))

**Beat structure for an authored reload (use, don't copy)**

| Beat purpose | Typical length @60 fps | Animation rule |
|---|---|---|
| Recognition / follow-through tail | 2–4 frames (33–67 ms) | Last shot settles; trigger finger indexes; hands start moving before the tail ends (overlap). |
| Anticipation / pull-in | 3–6 frames (50–100 ms) | Gun pulls inboard, rolls; elbow/forearm leads hand; small counter-move before the big rise/cant. |
| Primary presentation pose | hold 2–4 frames | Clear silhouette of gun + working hand; no drift during essential contact. |
| Contact / action | 2–4 frames in, 1–2 frame accent | Mag release, mag clear, mag seat, bolt slap: fast in, crisp stop, 1–2 frame impact accent (gun jolt/camera bump). Overshoot 1–3 %, do not smoothstep through the hit. |
| Confirm hold | 2–4 frames (33–67 ms) | "Weight" beat after seat/bolt; on phone hold 1 frame longer than feels natural on desktop. |
| Transition to next pose | 4–8 frames (67–133 ms) | Hand follows an arc (down-left → up → in), not a linear slide; secondary parts (mag baseplate, charging handle, sling/cuff) lag 1–2 frames. |
| Return / overshoot / settle | 8–14 frames (133–233 ms) | Roll unrolls with 1–2 % overshoot; support hand lands on foregrip before gun is upright; tiny settle. |

**Key animation principles in 1P terms**

- **Anticipation:** pull-in/roll before the hand rises; trigger finger lifts before the hand leaves the foregrip.
- **Overshoot / follow-through:** gun rolls 1–3 % past rest then settles; palm stays on the magazine baseplate for 1–2 frames after the strike; charging handle slaps forward and hand follows through slightly; cuff/sleeve/forearm rotation lags the wrist.
- **Arcs:** the support hand travels a curved path from foregrip → down-left → magwell → left receiver side → foregrip. Think of a loop, not a straight tween.
- **Weight:** RAPTOR-50 accelerates slower, has longer confirm holds and a heavier settle than HORNET-9; its bolt pull is a deliberate full-stroke motion. HORNET-9 is tight and quick; MK-17 is between the two.
- **Asymmetry:** strong hand anchors and rolls the gun; support hand does the acting and leads the return; gun motion and hand motion are offset by 1–3 frames, never rigidly locked together unless the hand is gripping.
- **Silhouette / staging:** keep the working hand and magazine visible against background or clear of the gun body during out/in beats; don't hide the mag behind the receiver. Hold the key pose long enough to read on a 6" screen.
- **Secondary action:** trigger finger reset, bolt/charging handle bounce, magazine wobble as it drops, casing ejection, slight sling/stock settle, breathing.
- **Appeal/personality:** one signature per weapon (MK-17's crisp paddle slap, HORNET's forward palm slap, RAPTOR's heavy pull-and-release) — not random flourish.

**Frame-count cheat sheet (60 fps = 16.67 ms per frame)**

| Frames | 1 | 2 | 3 | 4 | 5 | 6 | 8 | 9 | 12 | 15 | 18 | 27 | 33 | 54 | 72 | 84 | 102 | 108 | 114 | 126 | 150 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| ms | 17 | 33 | 50 | 67 | 83 | 100 | 133 | 150 | 200 | 250 | 300 | 450 | 650 | 900 | 1200 | 1400 | 1700 | 1800 | 1900 | 2100 | 2500 |
| Typical use | 1-frame accent | fast contact | 50 ms snap | recoil peak | short hold | 100 ms hold | bolt return | HORNET ADS | RAPTOR ADS | 90 % settle (light) | full settle (light) | MK-17 cooldown | HORNET slap/bolt beat | RAPTOR cooldown | HORNET reload | MK-17 reload | HORNET v2 empty | RAPTOR reload | MK-17 v2 empty | RAPTOR v2 tactical | RAPTOR v2 empty |

### 3.3 Camera and viewmodel tricks

| Trick | How top shooters use it | Application to Real War |
|---|---|---|
| **Separate viewmodel FOV / layer** | Viewmodel rendered with its own FOV and near plane, independent of world camera; GDC's Overwatch talk devotes a section to the FOV discussion. | Keep the existing full-screen transparent viewmodel layer; set viewmodel vFOV ≈ **50°** (not 80°, not world FOV); world Canvas zoom stays separate. |
| **Low ready/hip framing** | DICE: avoid screen centre for the gun at hip; smaller weapons nearer centre, larger further right; elbows low in screen space. | Receiver lower-right, muzzle left of centre, centre aim corridor clear; RAPTOR longest, receiver slightly further right/lower. |
| **Zoom/ADS pose** | Authored ZoomPose, FOV/optic zoom, reduced sway; pivot moved to front sight for aim-lag so cursor movement doesn't throw off aim. | Blend to optic-centred ADS pose; procedural sway/lag pivots around optic; RAPTOR uses scope overlay. |
| **Camera bumps, not float** | DICE: use the camera to emphasise actions as quick bumps that recenter; avoid floating camera that messes with aim; especially near reload end. | Optional 0.3–0.7° visual-only bumps on mag seat and bolt slap/charge; arena camera kick stays visual-only (hit ray unchanged). |
| **First-person reference** | Apex animators used mouth/eye-level phone camera to study 1P hand motion. | Capture Real War rig tests from a phone at arm's length/eye height; also use the 60 fps phone capture plan in §4.20. |
| **Clipping avoidance** | Keep near plane small, keep elbows below frame, keep stock/hand exits cleanly at bottom; hide/push weapon when close to walls in world FPS. | Near plane 0.04 (current); arms exit bottom edge; no geometry poking through bottom/left cutout; RAPTOR muzzle never enters top-left HUD. |
| **Screen-space silhouettes** | Weapon gets a unique marker (shape, mag, charging handle, colour accents); hands add shape clarity. | Ember-orange accent on each Real War gun's optic/receiver edge; distinct magazine lengths and bolt handles. |
| **Motion sickness** | GDC Destiny talk includes a dedicated "How to avoid motion sickness" section; avoid unnecessary view roll/bob. | Keep hip bob tiny, camera bumps on viewmodel root only, no world-FOV FOV pumping beyond existing ADS zoom; add "reduce camera motion" option. |

### 3.4 Hands and forearm art direction

- **Gloves solve more than looks.** Full-finger gloves hide skin deformation at knuckles, provide material contrast against metal/polymer guns, add silhouette mass and a natural place for hard protection, stitching and grip texture. Real War identity: charcoal/black glove, matte palm and articulated finger pads, dark graphite/ash sleeve, one thin ember-orange pull-tab or stitch line at the cuff/knuckle — visible but not copying Light Wars' large bronze-grey pad.
- **Forearm length:** show enough forearm to anchor the hands to the bottom edge of the frame (wrist to about mid-forearm; ~12–20 cm visible; elbow never visible in normal poses, may enter only as a brief corner shape in RAPTOR reload cant). Model sleeve geometry past the visible cut so no gap opens when the wrist rotates.
- **Finger readability:** 3-joint fingers on both hands; fingers curled into distinct segments, no merged "mitten" masses on the support hand. A slightly heavier glove/finger silhouette reads better at 6–7" than thin anatomically perfect fingers that turn to noise.
- **Materials:** weapon = graphite/anodized aluminium, polymer, steel, bone/bone-polymer accents, carbon weave (RAPTOR), ember emissive strips; gloves = rough leather/textile, subtle specular on pads; sleeves = matte woven fabric. Keep value separation: glove darker than metal highlights, weapon lighter edge highlights than glove, ember accent as the brightest saturated spot.
- **Hands never look "clean-room":** add edge wear, slight asymmetry in glove wear, a little weight in the fingers (not perfectly rigid). Avoid over-animating fingers at idle; small grip micro-adjustments during reload are enough.

### 3.5 State machine, priority and interruptions (craft baseline)

- **Priority:** one-shot actions own the body; additive actions only play where allowed. DICE switches off "fluff" layers (idle breathing, sprint camera, hit reactions) while a complex reload plays via a flag; it also defines **enter points** (saved phases to resume after interruption, e.g., after mag out) and **end branches** (early branch into sprint, end branch into idle settle). ([DICE](https://ea_dice.artstation.com/blog/jMao/animating-weapons-for-battlefield-v))
- **Interruption rules:** ADS must be blockable/cancellable; reload is not interruptible by fire/ADS; finish-of-reload must not inherit a stale trigger hold (the Light Wars capture's apparent post-reload firing with no input is an artifact to avoid). Weapon switching/melee (if later added) can use enter/exit branch points rather than restarting clips.
- **Input buffering:** buffer fire/ADS pressed during the last ~100 ms of equip or reload completion, but require a fresh press after reload for held triggers (except deliberate auto-fire hold on HORNET after reload completes with the button still held? Recommend fresh press, as Real War already clears held trigger on reload).
- **Blend durations:** loops 120–200 ms; ADS enter = gameplay `aimMs`, exit 0.75×; reload in 50–70 ms, out 70–100 ms; equip out 60 ms; inspect cancel 100 ms. Forced ADS exit on reload start ≤80 ms.

### 3.6 Mobile constraints and feel

| Constraint | Practical target for Real War | Notes / sources |
|---|---|---|
| Frame rate | 60 fps sustained on mid-range devices; 16.7 ms total frame budget | Viewmodel design budget: ≤3–4 draw calls, ≤60k tris, single skinned arm mesh. Validate on device; do not infer from emulator. |
| Animation data | Baked clips for reload/fire/equip; keyframe-reduced idle loops | TechArtHub/Unity example: a 71-frame, 30 fps, 53-bone clip had >11k keys and 249 KB uncompressed; 0.5° error tolerance cut it to 119 KB, 10° to 69 KB with drifting. Use tight error on hands, looser on upper arms. ([TechArtHub](https://techarthub.com/animation-compression-unity/); [Unity Optimal compression](https://docs.unity3d.com/6000.0/Documentation/ScriptReference/ModelImporterAnimationCompression.Optimal.html)) |
| Skinning | 44–56 bones, ≤4 weights/vertex, one arm mesh, 2 materials; weapon parts as bones | GPU skinning cost scales with bones × skinned vertices × draws; keep arm mesh single draw, avoid separate per-finger or per-part skinned meshes. |
| Textures | 2K PBR atlas per weapon; 1K shared glove/arm atlas; compressed ASTC 6×6 (ETC2 fallback at 1K) | ~1.9 MB per 2K ASTC 6×6 map; 3 maps ≈5.6 MB/weapon; all viewmodel textures ≤22 MB VRAM. |
| Additive vs full clips | Full clips only for reload/equip/inspect; additive/procedural for fire, recoil, sway, bob, ADS | Saves memory and authoring time; avoids re-authoring reload per weapon variant. |
| Readability on 6–7" landscape | Big shapes, holds 1–2 frames longer than desktop instinct, high contrast glove/mag path, avoid tiny finger wiggles, sound + haptic reinforce beats | Phone is held 25–35 cm away in AR; AR camera feed background is visually noisy, so silhouette must read against arbitrary room backgrounds. |
| Audio/haptic sync | Event markers, preloaded one-shots; haptic 12–35 ms ticks/thumps | No audio work was done in this research; proposed cue map in §4.16. |
| Thermal/battery | No per-frame allocations in pose math; avoid blur/motion-blur postprocessing; pool casings/particles; cap live particles | Existing code already uses preallocated arrays and pooled Compose casings; keep that discipline. |

### 3.7 Reference library (links)

See §5 for the full citation list with notes. High-value starting points: DICE's Battlefield V weapon animation blog (the single best public end-to-end 1P weapon animation/implementation write-up), GDC's Overwatch 1P animation talk (pose layers, subframe interpolation, FOV), GDC's Destiny 1P animation talk (immediate feedback, action animation, motion sickness), Apex's mouth-camera 1P reference technique, Valorant's Arsenal article (beat patterns and visual/audio state cues), Insurgency: Sandstorm's animation modding guide, Hozq's CS2 viewmodel walkthrough, and 80.lv's weapon animation/rig breakdowns. For real handling: USMC MCRP 3-01A, HK's MP5/MP7 operator manuals, DICE's research note on real guns, and current training guides cited in §2.

---

## 4. Proposed Real War design (original — not implemented)

### 4.1 Visual direction pivot

| Element | Current (owner verdict: not suitable) | Proposed Real War target |
|---|---|---|
| Weapons | Low-poly procedural guns (~11–17k tris, 9–12 materials each), floating, no hands | Realistic semi/AAA-style PBR weapons (~22–40k tris, 1–2 opaque materials + lens/emissive), layered receivers, normal/roughness detail, edge wear, separate working parts |
| Hands | None | Original dark tactical gloves + forearms, full-finger 3-joint hands, shared across all guns; two-handed rest/ADS |
| Colour identity | Graphite + ember strips | Keep ember-orange accents (optic/rail/bolt/charge-strip/cuff tab) on graphite, anodized steel, matte polymer, bone-polymer furniture; RAPTOR carbon weave; no Light Wars palette/copy |
| Motion source | Camera-anchor hacks on one rigid gun; left-hand overlay not built | Skinned viewmodel rig: baked full-body clips for reload/equip, pose blend for ADS, procedural additive root springs for recoil/sway |
| Feel | Gun floats and animates alone | Two-handed weight, locked grip, visible trigger discipline, distinct manual-of-arms per weapon, 60 fps contact beats |

### 4.2 Framing, viewmodel camera and HUD safe zones (proposed)

- **Viewmodel layer:** full-screen transparent Filament layer (as today), drawn below HUD. **Suggested viewmodel vertical FOV 50°** (range 45–55°), near plane 0.04; retune distance/anchor so 2K textures/hands read well. Decouple from world/arena zoom. (Light Wars' asset camera is 80°; 50° gives natural long-gun/forearm proportions without telephoto flatness.)
- **Rest anchors** (landscape 20:9 reference, % of W/H; tune against 2376×1080 and 16:9 captures). "Anchor" = receiver/trigger-group visual centre. Both hands on the gun at rest/fire.

| Weapon | Rest receiver anchor | Muzzle direction | Support hand | Stock / right forearm exit | ADS target |
|---|---|---|---|---|---|
| **MK-17 PULSE** | ≈ (57 %, 67 %) | towards (39 %, 49 %) | handguard ≈ (45 %, 58 %), thumb over | bottom-right, below y ≈ 84 % | reflex window at **(50 %, 50 %)**, receiver ≈ (50 %, 58 %), scale ×1.10 |
| **HORNET-9** | ≈ (58 %, 68 %) | towards (42 %, 52 %) | angled foregrip ≈ (47 %, 60 %) | bottom-right, below y ≈ 84 % | optic window at **(50 %, 50 %)**, receiver ≈ (51 %, 58 %), scale ×1.08 |
| **RAPTOR-50** | ≈ (56 %, 70 %) | towards (30 %, 47 %) | carbon forend ≈ (41 %, 61 %) | bottom-right; long stock exits low-right | scope ocular aligned centre, overlay fades in; scale ×1.12, scene zoom 1.80× |

- **HUD safe rules:** keep rest/ADS geometry clear of FIRE (≈80 % W, 67 % H, r≈4 % W), reload chip (≈83.5 %, 49 %), AIM (≈9.7 %, 67 %), ammo column (x ≥ 90.7 %, y 16–55 %) and pause. Hip centre corridor **x 44–56 %, y 34–62 %** stays free except the thin muzzle/optic edge; RAPTOR's long muzzle sits left of centre at y ≈ 45–49 %. During reload, crossing behind disabled FIRE is allowed (HUD above viewmodel); left hand never goes left of ≈27 % W, so AIM stays clear. Reload chip hides while reloading (current Real War behaviour), so no chip collision. Testing must cover 16:9, 19.5:9, 20:9 and display cutouts.
- **Depth/size:** barrel length and grip circumference must match the hand mesh (do not scale hands per weapon; scale weapon to real dimensions). MK-17/HORNET visible weapon+arms ≈ 45–58 % W × 42–60 % H at rest; RAPTOR longer and slightly lower.

### 4.3 Asset requirements from animation (hand-off to asset/pipeline subagent)

| Part / node (per weapon) | Type | Required behaviour |
|---|---|---|
| `root` / `weapon` | bone/node | Viewmodel placement, baked hip/ADS/reload poses; procedural root recoil/sway is applied above/at root |
| `mag` | bone/node, pivot at magwell | Visible travel: old mag falls clear; fresh mag carried in by left hand and inserted; remains a child of weapon/hand during seating |
| `bolt` (and `slide`/`bolt_carrier` where modelled) | bone/node | Cycles on fire (visible through ejection port); locks back on empty; slams forward on bolt release/slap |
| `trigger` | bone/node | Rotates on trigger pull; returns on reset; dry-fire pull |
| `charging_handle` / `bolt_catch` / `mag_paddle` | bone/node (moving where visible) | MK-17 bolt-catch paddle + optional rear charging handle; HORNET left-shroud charging handle that locks back and slaps forward; RAPTOR left-receiver side charging handle with full-stroke travel; visible mag releases |
| `selector` (optional) | bone/node | Static/safe→fire if inspect added |
| `muzzle`, `eject_port` | empties/sockets | Attach muzzle flash, tracer origin, casing spawn |
| `optic_center` / `scope_ocular` | empty/socket | ADS alignment + scope overlay anchor |
| `grip_r`, `grip_l_fore`, `mag_grab`, `bolt_knob` | empties/sockets | Authoring IK/contact targets (baked offline; not solved at runtime) |

New weapon models must ship these as animatable nodes/bones (current GLBs only have `magazine` and `scope`). If the pipeline keeps parts as rigid child nodes rather than skeleton bones, they can still be animated via the same authored clip timeline; the important thing is **separate, correctly pivoted moving parts**.

### 4.4 Geometry, texture and rig budgets + finger fidelity (proposed)

| Item | Budget | Notes |
|---|---|---|
| Weapon mesh | 22–35k tris (RAPTOR 28–40k), 2–4k verts for hands-on parts | Single PBR atlas per weapon; separate lens/emissive only if unavoidable |
| Arms + gloves mesh | 10–16k tris total, 1 skinned mesh, 2 material slots (glove, sleeve) or one atlased set | Shared across all three weapons; sleeves to upper forearm/mid-bicep so no gap opens at extreme wrist poses |
| Draw calls / materials | ≤3–4 viewmodel draw calls; ≤4 materials | One skinned arm draw + 1–2 weapon draws + optional lens/emissive; scope overlay is a HUD/Compose layer, not 3D glass |
| Textures | Per weapon: 2048² base colour, normal, ORM (ASTC 6×6 ≈1.9 MB/map → ≈5.6 MB); shared arms/gloves: 1024² base/normal/ORM (≈1.5 MB); optional 512–1024 emissive/optic | ≤22 MB VRAM total for all viewmodel textures; ETC2 fallback at 1024²; no per-gun glove atlas |
| Skeleton | **44–56 bones total**: 2 arms × (upperarm, lowerarm, hand, 5 digits × 3 joints = 15 → 18) = 36, + root/weapon/IK/optic ≈ 4–6 = 40–42; optional +4 metacarpals per hand +2 forearm twist = 52–54 | ≤4 skin weights/vertex; no runtime IK solver; bake bones densely for reload/fire, compress idle |
| Fingers | **Full 3-joint fingers + 3-joint thumb on both hands** (15 finger bones per hand) | Do **not** use a mitten/merged support hand; it reads low-poly on a 6–7" screen and undermines the whole pivot. Metacarpals/forearm twist are the first optional bones to drop. Right-hand index/thumb are essential for trigger discipline; support-hand all five digits are essential for mag/bolt contact |
| Animation memory | Reload/fire/equip sampled at 60 Hz; idle/inspect 15–30 Hz, keyframe-reduced | Keep hand rotation error tight (≈0.25–0.5°), upper-arm/torso looser; aim <1.5 MB total viewmodel clips |

### 4.5 Rig & animation architecture (conceptual, no code)

- **Layers:** (0) base pose blend `hip ↔ ADS`; (1) one-shot full-body action overlays (`equip`, `reload_empty`, `reload_tactical`, optional `inspect`); (2) additive fire/dry-fire/auto-cycle clips; (3) procedural additive root (recoil spring, breathing, look-lag, optional step bob); (4) event/VFX/audio/haptic/camera layers.
- **Single armature per weapon viewmodel:** root → weapon → weapon parts (mag, bolt, charging handle, trigger, selector) and arms → gloved hands. The left hand is not a separate overlay; both hands and gun are one skinned performance. Procedural recoil/sway is added at **root**, so weapon + both hands move as one unit and never slide apart. Tiny optional additive wrist/grip give (1–2° on forearms) can sell absorption without breaking contact.
- **ADS as a pose variable:** `ads` 0→1 (gameplay `aimMs` enter, 0.75× exit) blends baked `HIP` pose → `ADS` pose (including arms, finger-on-trigger, shoulder/cheek tuck). No separate ADS clip needed; supports reversing mid-transition. Forced exit on reload start completes in ≤80 ms.
- **Event markers (normalized `p` or ms):** every reload/fire clip carries markers such as `recoil_tail_start`, `trigger_index`, `cant_start`, `mag_release`, `mag_clear`, `fresh_mag_enter`, `mag_contact`, `mag_seat`, `confirm_hold`, `bolt_contact`, `bolt_release`, `hand_foregrip`, `settle_start`, `ready`, `casing_eject`, `trigger_break`. Sound, haptics, camera bumps, casing spawn, mag visibility and HUD cues subscribe to these; **no per-frame audio polling**. In AR host-authoritative matches derive `p` from the existing host-synced reload start/duration so sound stays synced across clients; firing events from snapshots.
- **Interpolation:** contacts use fast ease-in → crisp stop → hold; settles use ease-out with 1–3 % overshoot; loops use linear/cubic. Authored at 30 fps with holds, exported/baked at 60 Hz. Do not globally time-scale clips.

### 4.6 Viewmodel state machine, priorities and interruptions (proposed)

| State | Entry | Exit / allowed transitions | Fire | ADS | Reload | Notes |
|---|---|---|---|---|---|---|
| `LOWERED / EQUIP` | Round start, weapon change | → `HIP_IDLE` when equip timer ends; ADS allowed after 60 % (existing); optional fire after 75 % | Buffered ≤120 ms or dropped | Buffered, applies at 60 % | Blocked until ≥70 % | Equip clip raises gun/arms from below; 1–2 % overshoot settle |
| `HIP_IDLE` | Base | → `ADS`, `RELOAD_*`, optional `INSPECT` | Allowed (additive) | On AIM press | On manual chip/flick or auto on 0 ammo | Trigger finger indexed on receiver; both hands on gun |
| `ADS_IN / ADS_OUT` | Aim press/release | Reversible any time; → `ADS_IDLE` at 1; → `HIP_IDLE` at 0 | Allowed (uses current pose + ADS-scaled recoil) | — | Reload press forces exit ≤80 ms, then reload | Sway/sensitivity scale with `ads` |
| `ADS_IDLE` | `ads`=1 | → `ADS_OUT` on release; → reload if fired empty/manual | Allowed | Held | Forced out ≤80 ms | Trigger finger on trigger; optic centred; RAPTOR overlay visible |
| `RELOAD_EMPTY` | Auto when ammo 0 (immediate; clip's first 3–4 frames = recoil/index), or manual at 0 | → `HIP_IDLE` at `p`=1; cancel only on death/pause/round end | **Blocked**; latch cleared on pointer-up | **Blocked** (forced exit); require fresh AIM press after | Locked | Bolt/charging handle visibly locked back; ammo refills at `p`=1.00 |
| `RELOAD_TACTICAL` | Manual when 0 < ammo < mag and not reloading | → `HIP_IDLE` at end; cancel only death/pause/round end | Blocked | Blocked | Locked | Old partial mag retained/tucked; no bolt action; duration same as current `reloadMs` in v1 (optional 0.82–0.85× later) |
| `FIRE` / `AUTO` (additive) | Trigger while ammo > 0 in allowed base state | Overlays base/ADS; auto loops at 280 ms while held | — | Allowed | Ignored while reloading | HORNET auto clip locked to 280 ms; burst ramp; settle on release |
| `FIRE_EMPTY` (additive) | Trigger with 0 ammo (before auto reload starts) | → `RELOAD_EMPTY` immediately/after ≤80 ms | Dry click only | Blocked on reload start | — | Trigger breaks, no bolt cycle; tiny nose dip, reload prompt |
| `INSPECT` (optional) | Idle >3 s, no recent fire/ADS; dedicated input if added | Any fire/ADS/reload cancels in 100 ms | Cancels | Cancels | Cancels | Low priority; not in v1 MVP |
| `SPRINT / LOWERED` (optional, future) | Movement/sprint input | 120 ms blends; fire/ADS cancels in 140–160 ms | Cancel sprint then fire | Cancel sprint then ADS | Cancel sprint | Not needed until a sprint/movement state exists |
| `SWAP / MELEE` (optional, future) | Loadout change / melee | One-shot; blocks fire; uses reload-style lockout | Blocked | Blocked | Blocked | Out of scope for v1 |

**Global rules:** after reload ends, FIRE and AIM need fresh presses (prevent latched fire/aim); while reloading, suppress idle breathing/camera fluff (DICE `ComplexAnimation.Active` equivalent); pause/background freezes all timers; death/lower cancels reload without refill.

### 4.7 Master clip set, durations and blend timings (proposed)

`Current` durations are tied to existing gameplay values; `V2` are the optional realism retune (§4.12). Blends are crossfades; "additive" clips overlay the current base pose.

| Clip | Type | MK-17 PULSE | RAPTOR-50 | HORNET-9 | Blend in / out | Loop / notes |
|---|---|---|---|---|---|---|
| `VM_Equip_<w>` | One-shot full-body | 420 ms | 520 ms | 340 ms | 0 / 60 ms | Matches existing equipMs; raise from below with −20° yaw/−8° roll → settle; hands already gripping; ADS gate 60 % |
| `VM_Hip_Idle_<w>` | Loop | 2.4 s | 2.8 s | 2.2 s | 150 / 150 ms | Static base pose + procedural breathing/sway (loop is just pose reference; no visible seam) |
| `VM_Ads_In_<w>` | Pose blend | 150 ms | 200 ms | 110 ms | `ads` 0→1 smoothstep | Matches existing aimMs; exit 0.75× (112/150/82 ms); reversible |
| `VM_Ads_Idle_<w>` | Loop | 3.2 s | 4.0 s | 2.8 s | 150 ms | Small breathing/sway; trigger finger on trigger; RAPTOR overlay in last 45 % of ADS blend |
| `VM_Fire_Add_<w>` | Additive one-shot | 260 ms | 340 ms | 220 ms (or auto cycle below) | 0 / 80 ms | Trigger break 0–20 ms, bolt travel, finger reset, casing event; overlay on hip/ADS |
| `VM_Fire_Auto_Add_HORNET` | Additive loop | — | — | **280 ms**, locked to cooldownMs | 0 / 80 ms on release | Full-auto cycle: trigger held, bolt 25–75 ms, casing, settle segment; burst ramp via additive root spring |
| `VM_Fire_Empty_<w>` | Additive one-shot | 160 ms | 180 ms | 150 ms | 0 / 80 ms | Dry click, no bolt cycle; trigger break + tiny nose dip; enters reload |
| `VM_Reload_Empty_<w>` | One-shot full-body | **1400 ms** (V2 1900) | **1800 ms** (V2 2500) | **1200 ms** (V2 1700) | 50–60 / 80 ms | Signature clip; locks fire/ADS; event track; ammo refill at p=1.00 |
| `VM_Reload_Tactical_<w>` | One-shot full-body | 1400 ms (or 1180 ms if 0.84×; V2 1600) | 1800 ms (or 1510 ms; V2 2100) | 1200 ms (or 1010 ms; V2 1400) | 50–60 / 80 ms | No bolt/charging action; old mag retained/tucked; same seat beat structure |
| `VM_Inspect_<w>` | One-shot full-body (optional) | 2000 ms | 2400 ms | 1800 ms | 120 / 150 ms | Cancel 100 ms on fire/ADS/reload; cut from v1 MVP |
| `VM_Sprint_Lower_<w>` | Loop (optional, future) | 0.8 s | 1.0 s | 0.8 s | 120 ms | Only if sprint/lowered state is added; not required now |
| `VM_Swap / VM_Melee` | Optional future | — | — | — | — | Out of scope for v1; no code hooks today |
| Camera bump / reticle / VFX | Procedural + events | per event | per event | per event | — | Visual-only; see §4.13–4.16 |

**Frame counts @60 fps for durations:** 110 ms=7f, 120=7f, 150=9f, 160=10f, 200=12f, 220=13f, 260=16f, 280=17f, 340=20f, 420=25f, 520=31f, 1200=72f, 1400=84f, 1700=102f, 1800=108f, 1900=114f, 2500=150f.

### 4.8 Archetype manual-of-arms (proposed, distinct and visible)

| Weapon | Mechanism | Rest support hand | Empty-reload final action | Signature motion | ADS presentation |
|---|---|---|---|---|---|
| **MK-17 PULSE** (carbine, 450 ms, 17 rds, 1400 ms) | AR-pattern: right-side mag release button, left-side bolt catch paddle, bolt locks back on empty, straight-insert 17-rd polymer cell | Handguard, thumb over bore, four fingers wrapped | Support palm/thumb **slaps bolt catch** (bolt slams forward) | Crisp inboard cant → straight mag in → paddle slap | Reflex window centred, HUD 4-tick reticle |
| **RAPTOR-50** (semi-auto precision rifle, 900 ms, 8 rds, 1800 ms) | Large-calibre semi-auto: right-side mag release, heavy box mag (front lug + rock/seat), bolt holds open, left-receiver side charging handle | Carbon forend, thumb over, fingers wrapped | Support hand **pulls side charging handle full stroke and releases** | Slow heavy lower/cant, deep seat thunk, long charging-handle pull | Scope overlay + ocular alignment; scene zoom 1.80× |
| **HORNET-9** (full-auto PDW, 280 ms, 24 rds, 1200 ms) | HK-style: paddle mag release in trigger guard, long stick mag straight-in, charging handle on left shroud locks back on empty | Angled foregrip, fingers under/through, thumb over | Support palm **slaps locked charging handle forward** | Quick tight cant → stick mag → palm slap | Reflex optic centred, HUD 4-tick reticle |

Each gun's empty state must be shown visibly before reload starts: MK-17 bolt open through ejection port; RAPTOR bolt locked back/side handle latched; HORNET charging handle latched rearward.

### 4.9 Empty reload beat tables (tied to current `reloadMs`)

Conventions: `ms` = milliseconds from reload start; `f` = frames @60 fps; `p` = normalized progress; receiver anchor coordinates are proposed calibration targets (see §4.2). Sound/haptic cues are proposed. Beat boundaries are also the event markers.

#### A. MK-17 PULSE — Empty reload, **1400 ms** (84 f @60)

Rest anchor A0 = (57 %, 67 %); canted hold target ≈ (61 %, 55 %), scale ×1.12, roll −24°, pitch +8°, yaw −6°.

| ms (f) | p | Beat | Weapon pose | Right hand | Left hand / magazine | Body / camera hint | Sound / haptic (proposed) |
|---|---|---|---|---|---|---|---|
| 0 (0) | 0.000 | Last shot settled / empty lock | A0 + residual recoil; bolt locked back, ejection port open | Master grip high; trigger finger lifts off trigger and straightens along receiver by ~40 ms | On handguard, fingers begin loosening | Stock in shoulder; hold 2 f | Bolt-lock "tink" tail; quiet |
| 55 (3) | 0.039 | Anticipation / pull-in | A0 → (59 %, 63 %), scale ×1.03, roll −6°, pitch +2° | Clamps, wrist starts CCW roll | Breaks handguard grip, fingers extend, forearm drops | Tiny 0.2° viewmodel dip (optional) | Glove/cloth slide (soft) |
| 110 (7) | 0.079 | Cant peak / hand drops | (61 %, 56 %), ×1.11, roll −24°, pitch +8°, yaw −6° | Holds cant; index moves toward right-side mag release | Hand exits bottom-left edge by ~150 ms | Stock relaxes slightly toward shoulder | Soft glove tap on receiver |
| 200 (12) | 0.143 | Mag release / old mag out | (61 %, 55.5 %); 1° roll jolt on release | Right index presses mag release button (mostly hidden on right side) | Off-screen, reaching for fresh mag; old mag drops from magwell 210–330 ms, falls down-right out of frame | Optional 0.2° viewmodel bump | Sharp release "click" + light spring "shhk"; **haptic 12 ms** @200 |
| 330 (20) | 0.236 | Fresh mag enters | (60.5 %, 56 %), ±0.4 % sway; magwell visibly empty before entry | Holds cant | Left hand re-enters from bottom-left holding fresh 17-rd mag, index flat along front spine, top round visible, aimed at well | — | Cloth/mag whoosh (quiet) |
| 450 (27) | 0.321 | Mag aligns under well | (60 %, 56 %), roll −22°, pitch +8° | Counter-stabilises roll | Mag top meets magwell opening; front lug indexes | — | Soft polymer "tok" (contact) |
| 540 (32) | 0.386 | Mag drive & seat | Jolt to (60 %, 54.8 %), scale ×1.12, roll −22°, pitch +7.5° | Absorbs upward jolt | Left palm/heel drives mag straight up 450–520 ms; heel seats baseplate at 540 ms; fingers wrap base | Stock nudges shoulder; optional 0.5° visual bump | Firm **"thunk-clack"** @540 + latch tick; **haptic 25 ms** |
| 620 (37) | 0.443 | Seat confirm hold | (60 %, 55 %), steady | Holds | Palm stays flat on baseplate 2 f, then slides up toward left receiver side | Weight beat, no camera motion | Brief silence / room tone |
| 700 (42) | 0.500 | Bolt-catch prep | (59.8 %, 55.2 %) | Holds | Left thumb/palm opens toward bolt catch paddle on left receiver; index clear | — | Light glove slide on metal |
| 780 (47) | 0.557 | **Bolt release slap** | Jolt to (59 %, 56.5 %), scale ×1.09 → ×1.04; bolt carrier snaps forward 760–820 ms (visible through port) | Absorbs recoil jolt; grip stays locked | Left palm/thumb strikes bolt catch paddle at ~760–780 ms, follows through slightly forward | Shoulder/stock small forward jolt; optional 0.4° bump | Loud metallic **"clack-clack"** (paddle + bolt slam) @780–800; **haptic 30 ms** @780; chamber glint |
| 900 (54) | 0.643 | Hand returns to handguard | (58 %, 60 %), ×1.06, roll −12°, pitch +3° | Trigger finger returns to receiver index (not trigger) | Left hand swings down/under onto handguard, fingers wrap, thumb over bore | — | Glove pat on polymer handguard |
| 1080 (65) | 0.771 | Unroll / rise to ready | (57.5 %, 65 %), ×1.02, roll −4°, pitch +1° | Steady | Tightens handguard grip, pulls rearward into shoulder | Stock snugs into shoulder pocket; soft exhale | Gear/fabric rustle (soft) |
| 1250 (75) | 0.893 | Overshoot settle | (57 %, 68.2 %), roll +1.2°, scale ×1.0 → A0 | Holds; index on receiver | Firm two-handed grip | Soft settle; 1–2 f overshoot | Quiet gear settle |
| **1400 (84)** | **1.000** | Ready / refill | A0 (57 %, 67 %), roll 0, pitch 0, ×1.0 | Master grip, index indexed | Handguard grip | — | Ammo refills 17/17; HUD white; FIRE/ADS unlock; subtle HUD tick |

#### B. HORNET-9 — Empty reload, **1200 ms** (72 f @60)

Rest anchor A0 = (58 %, 68 %); canted hold target ≈ (62 %, 56 %), scale ×1.11, roll −20°, pitch +7°, yaw −5°. Charging handle is latched rearward on the left shroud on empty.

| ms (f) | p | Beat | Weapon pose | Right hand | Left hand / magazine | Body / camera hint | Sound / haptic (proposed) |
|---|---|---|---|---|---|---|---|
| 0 (0) | 0.000 | Empty lock / follow-through | A0 + recoil tail; bolt open, charging handle latched back | Master grip; trigger finger lifts to receiver index by ~30 ms | Wrapped on angled foregrip; fingers loosen | Shoulder load; 2 f tail | Dry click/bolt-lock tail |
| 40 (2) | 0.033 | Anticipation / pull-in | A0 → (60 %, 64 %), ×1.03, roll −5°, pitch +2° | Clamps, wrist rolls | Breaks foregrip, fingers open, elbow drops | Optional 0.2° dip | Cloth slide |
| 95 (6) | 0.079 | Cant peak / hand drops | (62 %, 56 %), ×1.10, roll −20°, pitch +7°, yaw −5° | Holds cant; index extends toward paddle inside trigger guard | Hand exits bottom-left by ~130 ms | Stock slightly unseated | Soft glove tap |
| 165 (10) | 0.138 | Paddle press / old mag out | (62 %, 56 %); 1.5° roll jolt on release | Right index presses HK-style paddle in trigger guard | Off-screen fetching fresh stick mag; old long stick mag drops straight down 170–270 ms, exits bottom edge | Optional 0.2° bump | Polymer click + sliding "shhk"; **haptic 12 ms** @165 |
| 260 (16) | 0.217 | Fresh mag enters | (61.5 %, 56.5 %), ±0.4 % sway | Holds | Left hand re-enters from bottom-left with fresh stick mag, index along front spine, top round/ember follower visible | — | Light cloth/mag rattle |
| 340 (20) | 0.283 | Align under well | (61 %, 56.5 %), roll −18°, pitch +6.5° | Counter-stabilises | Mag top meets well opening; long mag base visible below | — | Soft "tok" contact |
| 430 (26) | 0.358 | Mag drive & seat | Jolt up to (61 %, 55.5 %), ×1.11, roll −18°, pitch +6° | Absorbs jolt | Left palm drives mag straight up 370–420 ms; heel seats baseplate at 430 ms; fingers stay wrapped briefly | Stock nudge; optional 0.4° bump | Hollow polymer **"thunk"** + latch tick; **haptic 22 ms** |
| 500 (30) | 0.417 | Confirm hold / hand releases | Holds (61 %, 56 %) | Holds | Palm leaves baseplate, rises toward left-shroud charging handle; fingers open | Weight beat, 2 f | Quiet |
| 590 (35) | 0.492 | Charging-handle contact | (60.8 %, 56.5 %); handle still latched back | Holds | Left palm cups/wraps charging-handle knob on left shroud; elbow lifts slightly | — | Metal tick on contact |
| 650 (39) | 0.542 | **HK slap / bolt home** | Jolt to (60.5 %, 58 %), ×1.08 → ×1.03, roll −15°, pitch +4°; charging handle driven forward 610–650 ms; bolt slams forward 640–680 ms | Absorbs jolt | Left palm drives handle forward 30 mm through 610–650 ms, fingers open with follow-through | Shoulder/stock forward jolt; optional 0.5° bump | Loud metallic **"clack-clack"** @650 + ring; **haptic 32 ms** @650; chamber glint |
| 760 (46) | 0.633 | Hand returns to foregrip | (60 %, 62.5 %), ×1.05, roll −9°, pitch +2° | Index returns to receiver | Left hand swings down/under onto angled foregrip 720–790 ms, fingers wrap through/under, thumb over | — | Glove on polymer grip |
| 920 (55) | 0.767 | Unroll / rise | (58.8 %, 66.5 %), ×1.02, roll −3°, pitch +0.8° | Steady | Tightens foregrip; pulls rearward into shoulder | Stock seats; exhale | Soft gear rustle |
| 1070 (64) | 0.892 | Overshoot settle | (57.5 %, 69.2 %), roll +1.3° → A0 | Holds | Firm two-handed grip | 2 f settle | Quiet |
| **1200 (72)** | **1.000** | Ready / refill | A0 (58 %, 68 %) | Indexed | Angled foregrip | — | Ammo 24/24; HUD white; FIRE/ADS unlock; HUD tick |

#### C. RAPTOR-50 — Empty reload, **1800 ms** (108 f @60)

Rest anchor A0 = (56 %, 70 %); canted hold target ≈ (60 %, 60 %), scale ×1.10, roll −28°, pitch +7°, yaw −5.5°. Scope clears the eye line; heavy, deliberate beats.

| ms (f) | p | Beat | Weapon pose | Right hand | Left hand / magazine | Body / camera hint | Sound / haptic (proposed) |
|---|---|---|---|---|---|---|---|
| 0 (0) | 0.000 | Empty lock / follow-through | A0 + heavy recoil tail; bolt locked back, side handle rearward; scope steady | Master grip; trigger finger lifts to receiver index by ~45 ms | On carbon forend, fingers begin relaxing | Cheek/stock weld still loaded; 3 f hold | Heavy dry click + bolt-lock tail |
| 70 (4) | 0.039 | Anticipation / pull-in | A0 → (58 %, 66 %), ×1.03, roll −8°, pitch +2.5° | Clamps, wrist rolls | Breaks forend, elbow drops heavily | Cheek lifts off stock; optional 0.3° dip | Heavy cloth/sling shift |
| 160 (10) | 0.089 | Cant peak / scope clears | (60 %, 60 %), ×1.09, roll −28°, pitch +7°, yaw −5.5° | Holds cant; trigger finger stays indexed on receiver | Left hand/forearm drops from forend, exits bottom-left by ~220 ms | Stock slides slightly down/in shoulder; no cheek weld | Soft gear/stock movement |
| 280 (17) | 0.156 | Mag release / old mag out | (60 %, 60.5 %); 1.5° roll + 0.8° pitch jolt | Right index presses mag release lever (right side) | Off-screen fetching fresh box mag; old heavy box mag drops 290–430 ms, exits bottom edge | Slight weight sway as mag leaves | Heavy **"clack"** release + magazine slide/thump; **haptic 14 ms** @280 |
| 470 (28) | 0.261 | Fresh mag enters | (59.5 %, 60.5 %), ±0.3 % sway | Holds cant | Left hand re-enters bottom-left cradling large box mag, index along front spine, top round visible, angled for front lug | — | Heavy cloth/mag rattle |
| 590 (35) | 0.328 | Align / front lug engages | (59 %, 60.5 %), roll −26°, pitch +6.5° | Counter-stabilises | Left hand brings mag top under well; front lug contacts/engages at 590 ms; begins rocking rearward 610–680 ms | — | Metal "tink" (front lug) |
| 730 (44) | 0.406 | Mag drive & seat | Jolt up to (59 %, 59 %), ×1.11, roll −26°, pitch +6° | Absorbs jolt | Left palm strikes mag baseplate 710–730 ms; heavy box mag locks home; fingers wrap base | Stock/shoulder jolt; optional 0.6° bump | Deep **"clunk"** @730 + latch click; **haptic 28 ms** |
| 820 (49) | 0.456 | Confirm hold / weight settle | Dips 0.8 % to (59.2 %, 60 %) then recovers; roll −27° | Holds | Palm stays on baseplate 2 f, then slides up toward left-receiver side charging handle | Weight beat, 3 f | Heavy settle, quiet |
| 920 (55) | 0.511 | Charging-handle grip | (59 %, 61 %); handle latched rearward | Holds | Left hand wraps side charging handle/ember knob on left receiver; elbow lifts; index/thumb seat on handle | — | Metal tick |
| 1050 (63) | 0.583 | **Charge pull** | Shifts back/down to (59.5 %, 61.5 %), roll −25°, pitch +8°; bolt carrier visibly travels rearward 980–1055 ms | Braces/receives load | Left hand pulls handle full rearward stroke (~65 mm) 980–1055 ms; holds at rear 1055–1070 ms; fingers tight | Shoulder absorbs pull; head stays up; optional 0.2° dip | Metallic **"shhhk"** + spring tension 980–1055; **haptic 18 ms** @1050 |
| 1120 (67) | 0.622 | **Bolt release / return** | Jolt forward to (59 %, 60.5 %), ×1.08, roll −24°, pitch +5°; bolt/handle slam forward 1070–1120 ms | Absorbs forward jolt | Left hand releases handle at ~1070 ms, opens slightly, follows through forward | Stock jolt; optional 0.7° bump | Heavy metallic **"clack"** @1110 + ring; **haptic 35 ms** @1110; chamber glint |
| 1300 (78) | 0.722 | Hand returns to forend | (58 %, 65 %), ×1.04, roll −12°, pitch +2° | Index returns to receiver index | Left hand swings down/under onto carbon forend, fingers wrap, thumb over; gun rises toward shoulder | Stock approaches shoulder; controlled exhale | Glove pat on carbon forend |
| 1600 (96) | 0.889 | Upright / stock weld | (56.2 %, 69.5 %), roll −1.5° → 0, pitch 0, ×1.0 | Steady master grip | Firm forend grip, slight rearward pull | Stock seats in shoulder; cheek returns to stock; scope eye line reacquired | Soft gear/sling settle |
| **1800 (108)** | **1.000** | Ready / refill | A0 (56 %, 70 %) | Indexed | Carbon forend | — | Ammo 8/8; HUD white; FIRE/ADS unlock; HUD tick |

**Note on v2 durations:** if gameplay moves to 1900/2500/1700 ms, treat the tables above as layout templates: keep contact transitions 70–130 ms and add the extra time to **anticipation/hand travel, confirm holds, and post-bolt settle**, not uniform slow motion. Do not run the 1400 ms clip at 0.74× to fill 1900 ms.

### 4.10 Tactical reload template (partial mag retained, no bolt action)

Applies to all three; support hand brings a fresh mag up first, retains/tucks the partial mag off-screen (gameplay does not track retained mags).

| p (normalized) | Beat | Weapon / right hand | Left hand / magazine | Cue |
|---|---|---|---|---|
| 0.00–0.08 | Index + pull-in | Trigger finger lifts to receiver; gun pulls inboard, starts canting 15–22° | Leaves handguard/foregrip, begins move toward belt/off-screen | Cloth |
| 0.08–0.26 | Fresh mag up / old mag released | Cant held ~18–24°, muzzle up ~5°; right index presses mag release | Fresh mag arrives in left hand (lower-left); old partial mag stripped and tucked off-screen/dump — **never dropped** | Release click, soft mag slide |
| 0.26–0.48 | Insert + seat + hold | Jolt at seat; index back to receiver index | Fresh mag indexes under well, straight up (RAPTOR front lug + rock), palm seats; 2–3 f confirm hold | Mag contact "tok", seat thunk; haptic 22–25 ms |
| 0.48–0.64 | Hand returns | Gun starts unrolling | Left hand returns to handguard/foregrip, wraps, pulls rearward | Glove pat |
| 0.64–0.90 | Unroll + settle | Roll → 0 with 1–2° overshoot; gun returns to A0 | Grip firm, both hands on gun | Soft gear settle |
| 0.90–1.00 | Ready / refill | Rest pose | Rest pose | Ammo refills to full; HUD tick |

- **Duration:** v1 can reuse current `reloadMs` (same as empty) to avoid gameplay/test churn; authoring the tactical variant without the bolt segment means it must include extra hold/confirmation time or an earlier unlocked refill. If the controller later supports a separate tactical duration, use **0.82–0.85× empty** (≈1180 ms MK-17, ≈1510 ms RAPTOR, ≈1010 ms HORNET) or the v2 values in §4.12. Ammo still refills at 100 %.
- **Input rule:** if a manual reload starts at 0 ammo (or ammo hits 0 during it), use `Reload_Empty`.

### 4.11 Other state choreography (beyond reloads)

| State / clip | Choreography | Notes |
|---|---|---|
| **Equip** (420 / 520 / 340 ms) | Starts lowered below bottom-right: gun low, muzzle angled down-left, hands already gripping (no magic mid-air catch); rises with 20° yaw/8° roll unwind; support hand settles on handguard; slight 1–2 % overshoot at 80 %, settle to A0. | ADS allowed after 60 %; fire additive scaled by equip progress; no centre crossing. |
| **ADS enter/hold/exit** | `ads` blends HIP→ADS pose: gun moves left/up so optic window reaches (50 %, 50 %), roll 0, yaw 0; right elbow lifts slightly, trigger finger enters guard/trigger; support hand tightens and pulls rearward; RAPTOR lowers head to stock, scope overlay fades in last 45 %. Exit reverses in 0.75× aimMs. | 150 / 200 / 110 ms enter; 112 / 150 / 82 ms exit. Reversible; forced reload exit ≤80 ms. |
| **Semi single shot** | Additive 260/340 ms: 0–20 ms trigger break; 20–70 ms bolt/charge handle cycles (MK-17 bolt travel / RAPTOR heavy bolt); casing ejects at ~30 ms; gun/root spring peaks ~65–80 ms; finger resets by ~100 ms, stays on trigger ~200 ms then lifts to index if no follow-up. | Overlay on HIP or ADS; casings/muzzle events separate. |
| **HORNET-9 auto fire** | 280 ms cycle locked to cooldown: trigger held, bolt/handle cycles 25–75 ms, casing at ~30 ms, spring kick repeats; gun climbs 4–6 % H with burst ramp; on release, finger lifts, bolt finishes cycle if mid-cycle, gun settles 90 % by ~220 ms. | If magazine empties mid-burst: stop on bolt lock/empty lock, support hand enters reload. Held trigger cleared on release/reload. |
| **Dry fire** | `Fire_Empty` 150–180 ms: trigger rotates, no bolt cycle; gun nose dips ~0.5 %, RAPTOR scope reticle blips; then auto reload begins (can overlap first reload frames after ~80 ms). | Only when trigger pressed at 0 ammo; FIRE dims/RELOAD prompt. |
| **Inspect** (optional) | Gun rolls 30–45° to show left side/ejection port; support hand checks chamber/bolt, then rolls back; 2.0–2.4 s; cancels on any action. | Low priority; cut from v1. |
| **Sprint / lowered** (optional future) | Gun dips 12–18 % H, muzzle down-left, left hand stays on handguard; loop bob; fire/ADS cancels in 140–160 ms. | Only if gameplay adds sprint. |

### 4.12 Gameplay timing flags — keep current first, realism optional

| Weapon | Current `reloadMs` (empty = tactical) | Current cadence/mag | Realism v2 empty | Realism v2 tactical | Reference cadence | Recommendation |
|---|---|---|---|---|---|---|
| **MK-17 PULSE** | 1400 ms | 450 ms / 17 | **1900 ms** | **1600 ms** | Trained pistol/AR reload ≈1.5–2.2 s | Ship v1 at 1400 ms; if animations feel rushed in playtest, switch to 1900/1600 and update armory HUD, AI/controller, tests |
| **HORNET-9** | 1200 ms | 280 ms / 24 (auto) | **1700 ms** | **1400 ms** | Light Wars VIPER 1.78/2.14 s; PDW trained ≈1.7–2.0 s | 1200 ms is the most arcade timing; v2 1700/1400 recommended after balance review |
| **RAPTOR-50** | 1800 ms | 900 ms / 8 | **2500 ms** | **2100 ms** | Heavy rifle, big mag + charging handle ≈2.3–2.8 s | 1800 ms is tight for the heavy choreography; v2 2500/2100 is the strongest realism win |

**What changing timings touches (design flag, not a request to edit now):** `WeaponSpec.reloadMs`, armory/stat bars ("RELOAD" currently formats `reloadMs` as single value), Solo/Drone Sim controllers (`beginReload` timing and `reloadWasEmpty`), AR host-authoritative `GameEngine`/snapshots and tests; a separate tactical duration additionally needs a `reloadKind` flag in state/snapshots (AR clients must agree on reload end time). If only one value must remain, use empty duration for both and keep tactical's missing bolt beat compensated by a longer confirm/hold so both fill `reloadMs`. If durations change, update controller timing and audio event expectations together; do not time-scale clips in the viewmodel.

### 4.13 ADS integration (hands/arms/gun)

- **Common:** `ads` 0→1 over `aimMs` (existing 150/200/110 ms), exit 0.75×; smoothstep blend between full-body HIP and ADS poses. Sway/lag ×0.5 (MK-17), ×0.30 (RAPTOR), ×0.55 (HORNET); recoil attenuated; look sensitivity ×0.70/0.50/0.78 (already in current spec); reload forces exit in ≤80 ms; ADS blocked while reloading; require fresh AIM press after reload.
- **MK-17 / HORNET (reflex):** modelled optic window/housing centres at (50 %, 50 %) of the viewmodel viewport; HUD draws the crisp reticle dot/ticks at screen centre (keep model emissive dot off or dim during ADS to avoid a double dot). Support hand stays wrapped and pulls rearward; right index moves into trigger guard. The gun should not sit so high that the hands disappear; support hand/forearm appears lower-left, right hand lower-right of centre.
- **RAPTOR-50 (scope):** first 55 % of `ads`: viewmodel moves scope ocular toward centre (scale ×1.12), left hand settles on forend, right hand on trigger; last 45 %: Compose scope overlay fades in (static black peripheral mask + ocular ring framing + fine reticle + subtle vignette texture; no expensive real-time blur) while scene zoom goes to 1.80×. On exit, overlay fades out first, then pose returns. Reticle kicks on shot (2–3× viewmodel kick) with spring settle.
- **Alignment:** the sight/optic centre must land exactly at the viewport centre in ADS at every aspect ratio; verify with a 1 px centre mark in debug only. Canvas reticle/zoom and viewmodel are separate layers, so the world/arena can keep hit geometry unchanged.

### 4.14 Recoil integration and propagation

Keep the existing spring architecture as the **additive root layer** (`K=280, C=19` ≈ ωn 16.7 rad/s, ζ 0.57, peak ≈65–70 ms, 90 % settle ≈200–230 ms) but apply it to the whole viewmodel root (arms + weapon), not a floating gun. Retune per archetype (proposed starting points; then tune against capture):

| Weapon | Recoil strength | Peak rise (hip) | Back/depth (scale) | Pitch up | Roll/yaw | 90 % settle | ADS multiplier |
|---|---|---|---|---|---|---|---|
| MK-17 | ×1.00 | **12–15 % H** | +4–5 % scale | +3–5° weapon; reticle +1.2° | ±0.8° roll, ±1.2° yaw alternate | ≈220 ms | ×0.72 |
| RAPTOR-50 | ×1.20 (heavier, slower: try ω≈15, ζ≈0.62; peak ~75–85 ms) | **16–18 % H** | +6–8 % scale | +5–7° weapon; scope reticle +2.5–3° jump, plus 1–2 f overlay kick | ±1.0° roll, ±0.8° yaw | ≈300–350 ms | ×0.55–0.60 |
| HORNET-9 (auto, 280 ms) | ×0.60, burst ramp +0.10/shot cap 1.30 | **8–10 % H** per shot; rides 4–6 % H between shots | +3–4 % | +2–3° per shot | ±0.6° roll, ±1° yaw alternate | ≈220 ms after release | ×0.80 |

**Visible propagation (hand/arm choreography on each shot):**

1. **Trigger break (0–20 ms):** trigger finger draws back; trigger rotates; gun starts rearward; muzzle flash/casing event at ~30 ms. Hands do not open or slide.
2. **Impulse (20–80 ms):** whole rig moves back toward camera (scale/back), stock drives into shoulder; muzzle rises. Right wrist flexes up slightly; elbow/shoulder absorb. Support forearm tugs rearward/down 1–2 % then holds, visually countering muzzle rise. Right hand stays locked; index finger stays on trigger for auto/follow-up.
3. **Settle (80–250/350 ms):** muzzle arcs down, 1–2 % overshoot; support hand re-tensions; trigger finger resets, then lifts to receiver index after ~200–350 ms if no follow-up; brass already ejected. In HORNET auto, shots stack before full settle and the gun climbs; on release it settles as the finger lifts.
4. **Camera:** viewmodel root spring handles the visible gun/hand motion; optional viewmodel-only bump 0.3–0.5° synced to shot; world-camera visual kick stays as existing (1.1° hip, 0.75° auto, 0.7° ADS, decay ~0.3 s) and **never changes aim rays/hit geometry**. Reticle gap expands and springs back (~140 ms; RAPTOR larger).
5. **Layer rule:** additive fire clip animates bolt/trigger/forearm tension; procedural spring adds root motion; never bake recoil into the reload clips and then add the spring again. Reload clips start/end at the rest pose without residual kick.

### 4.15 Sway, breathing, bob and look lag (proposed)

| Layer | Hip | ADS | Reload | Implementation intent |
|---|---|---|---|---|
| Idle breathing | ±0.35–0.45 % W/H, ~0.25–0.35 Hz; tiny forearm/stock rise | ×0.45–0.55 | ×0.20–0.25 | Procedural additive at root; zero at p=0/1 continuity |
| Look-drag lag | Viewmodel root lags look 30–60 ms, offset ±2–3 %, spring ω≈14, ζ≈0.75, settle 180–250 ms | ×0.35–0.5, pivot around optic (DICE: move pivot to front sight in zoom) | ×0.20 | Feed from same drag handler via `WeaponViewmodelHandle.onLookDelta`; keep gaze/aim logic unchanged |
| Movement/step bob (optional, only if player locomotion exists) | 1.2–1.8 Hz; vertical 0.6–1.0 % H, horizontal 0.4–0.7 % W, roll 2–3°, forearms lag 1–2 frames | ×0.35–0.45 | ×0.20 | Currently not needed for physical AR walking; add only for a virtual locomotion state |
| Reload/equip damping | — | — | Idle fluff off during reload (weight beats read cleanly) | Event-driven; resume sway smoothly after settle |

### 4.16 Sound / haptic cue map (proposed; audio work not started)

| Cue | MK-17 | RAPTOR-50 | HORNET-9 | Haptic |
|---|---|---|---|---|
| Mag release | Crisp light "click" + spring "shhk" | Heavy metallic "clack" + slide/thump | Polymer click + slide "shhk" | 12–14 ms tick |
| Mag align / front lug | Soft polymer "tok" | Metal "tink" (front lug) | Soft polymer "tok" | — |
| Mag seat | Firm mid "thunk-clack" + latch tick | Deep low "clunk" + latch click | Hollow polymer "thunk" + tick | 22–28 ms thump |
| Bolt / charging action | Paddle tap + bolt "clack-clack" | Long "shhhk" pull (≈75 ms) + heavy "clack" + ring | HK slap "clack-clack" + metallic ring | 28–35 ms (charging pull 18 ms) |
| Hand to foregrip | Polymer glove pat | Carbon/glove pat | Polymer/glove pat | — |
| Fire | Tight mechanical crack + casing ping | Deep boom + long casing ring | Rapid short crack + brass | Per-shot short tick optional (respect settings) |
| Dry fire | Light "tick" | Low "tock" | Light "tick" | 8–10 ms |
| HUD completion | Subtle UI tick | Subtle UI tick | Subtle UI tick | — |

Use clip event markers, not wall-clock timers, and preload all cues. Emphasise 500 Hz–2.5 kHz clicks/slaps on phone speakers; low "thunk/clunk" is reinforced with haptics. Respect silent/haptics-off settings.

### 4.17 First-light plan — what to fake vs bake

| Level | Deliverable | Baked | Procedural / fake | Exit criterion |
|---|---|---|---|---|
| **MVP-0** (rig & scale) | Realistic PBR weapon + original two-handed gloved arms in static HIP/ADS poses | One static full-body pose per weapon (or shared arms + per-weapon hand IK poses) | Look sway, breathing, recoil root spring, ADS pose blend, equip raise | Hands read at 6–7"; scale/FOV/HUD safe zones; 60 fps on device |
| **MVP-1** (first real reload) | MK-17 PULSE empty + tactical, full HUD/events | `Reload_Empty`, `Reload_Tactical`, fire additive/bolt/trigger, mag drop mesh | Recoil, sway, ADS, equip, casings, camera bumps, reticles | 60 fps contact beats legible; events synced; no clipping; FIRE/ADS locks correct |
| **MVP-2** (full archetype set) | HORNET-9 and RAPTOR-50 empty + tactical; scope overlay; auto-fire cycle | All 6 reload clips, auto cycle, RAPTOR scope pose | Same procedural stack | 3 distinct silhouettes/beats; HORNET 280 ms hold-fire loop clean; RAPTOR scope alignment |
| **MVP-3** (polish/cut list) | Optional inspect, equip polish, accessibility "reduce camera motion", audio/haptic pass | Inspect clips if approved | Polish | Cut first if time is tight: inspect, sprint/lowered, swap, melee, tactical separate duration |

**If full hand animation is hard:** never fall back to a floating gun. Minimum acceptable is the two-handed rig + realistic weapon with recoil/sway/ADS pose blend. The next must-have is the **MK-17 empty reload**; then HORNET and RAPTOR empty reloads. Tactical variants can initially play the empty structure with the bolt/slap segment removed via a masked additive suppression + slightly earlier settle (first-light only) until dedicated clips exist — but do not let the bolt visibly cycle on a tactical reload.

### 4.18 Risks and mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| Hand/mag/gun interpenetration or floating grip during reload | Breaks realism instantly, worse than no hands | Author with IK contact empties; check 60 fps frames at magwell, palm seat, bolt catch, charging handle; keep holds; add 1–2 mm clearance; bake and lock |
| Covering centre aim corridor / HUD controls | Hurts usability, especially AR where targets live at centre | Hip centre corridor clear; rest anchors left of FIRE; HUD above viewmodel; test 16:9/20:9/cutouts; RAPTOR scope only covers centre in ADS |
| Performance (draws, skinning, texture VRAM, fill rate) | Dropped frames on mid-range phones | ≤3–4 draw calls, 2–3 materials, 1 arm skinned mesh, ATLASed 2K textures, no blur, pooled VFX, pool/number budgets; device profile before/after |
| Animation feels sped-up / weightless at current 1200–1800 ms | Looks arcade, defeats pivot | Author at target duration; strong holds; cut extra beats rather than scale time; offer v2 timings |
| Finger fidelity too low (mitten/3-finger hands) | Reads low-poly/cheap on a 6–7" screen | Keep 15 finger bones per hand; drop metacarpals/forearm twist before fingers; thick glove silhouette helps |
| Skin/wrist collapse (candy-wrapper) at extreme reload roll | Ugly forearm/hand deformation | Limit roll ≤32°, add forearm twist/upper-arm assist, test wrist extremes, sleeve geometry overlaps cuff |
| Filament/glTF skinning/animation integration limits | Pipeline delays | Asset subagent to validate glTF skins, multiple joints/weights, node animations, material count; fallback: separate rigid part nodes animated in the same timeline or CPU-sampled transforms |
| Double transforms / old camera-anchor hacks | Recoil or reload moves twice or breaks HUD calibration | New rig replaces anchor/scale hacks; keep procedural spring only at root; map existing ADS `ads` and reload progress `p` into new pose/action layers |
| Gameplay/animation desync (AR host timing, frame drops) | Audio/visual beats off, ammo refills early/late | Derive `p` from authoritative reload start/duration; event markers; clamp dt; refill only at p=1; tests for host/client offsets |
| Latched trigger/aim after reload | Unwanted shots or stuck ADS | Clear held flags on reload start; require fresh presses; existing Real War fix must be preserved |
| Scope/overlay mismatch, banding, GPU cost | RAPTOR ADS looks fake or slow | Static mask/vignette, crisp HUD reticle, test on device; no live refocus/blur |
| Licensing/legal contamination | Cannot ship | Original or permissively licensed models/hands/audio; no Light Wars meshes, rigs, clips, config values or glove/weapon trade dress; keep reverse-engineering summary-only |
| Motion sickness / camera shake | Discomfort in AR | Viewmodel-only bumps, world kick unchanged/subtle, option to reduce camera motion |
| v2 timing change ripples across Solo/AR/Drone/tests | Regressions | Separate change after visual pass; update `WeaponSpec`, controllers, HUD stat format, AR snapshot reload kind/duration, tests together |

### 4.19 QA checklist

**Art/rig**
- [ ] Both hands visible and gripping at HIP_IDLE for all 3 weapons; no hand floating, no fingers inside weapon; right index visibly indexed along receiver at hip/rest and during reload.
- [ ] Glove/sleeve colour and materials read as Real War (charcoal/black + ember accent), not Light Wars copy; no bare-skin seams or wrist gaps at extreme poses.
- [ ] Weapon parts (mag, bolt, charging handle, trigger, paddle/catch, scope) exist, pivot correctly and are visible when they should be.
- [ ] Budgets: weapon 22–40k tris; arms ≤16k tris; ≤4 materials/draw calls; ≤4 skin influences; textures ≤22 MB; 60 fps target verified on mid-range device.

**Framing/HUD**
- [ ] Rest poses clear FIRE, AIM, reload chip, ammo column, pause on 20:9, 19.5:9, 16:9; centre corridor clear at hip; no geometry through cutouts.
- [ ] ADS optic window/reticle exactly centred for MK-17/HORNET; RAPTOR ocular/overlay centred, scene zoom 1.80×, exit clean.
- [ ] Reload hand/casing/gun never covers ammo/pause; crossing FIRE only while disabled; HUD renders above viewmodel.

**Reload/beat correctness**
- [ ] Empty: old mag exits before fresh enters; fresh mag seats before bolt/slap/charge; hand returns to foregrip before gun is fully upright; ammo refills only at p=1.00; FIRE/ADS unlock cleanly; fresh press required.
- [ ] MK-17 bolt-catch slap, HORNET palm-slap on locked charging handle, RAPTOR charging-handle pull-and-release all visibly contact their parts; no "invisible rack".
- [ ] Tactical: partial mag retained/tucked (not dropped), fresh mag in, no bolt/slide/charging-handle action, refill at end.
- [ ] Confirm holds visible (2–4 f); no 150+ ms dead air; beat timings within ±1 frame of event markers.
- [ ] HORNET empty mid-burst, hold-to-fire after refill (does not auto-fire from stale hold), single-shot MK-17/RAPTOR rapid taps, reload while ADS, reload while FIRE held, pause/death during every reload phase leave consistent state.
- [ ] Ammo 0 auto-reload and AMR/FIRE lock; HORNET reload holds 280 ms loop sync.

**Recoil/ADS/feel**
- [ ] Single-shot peaks ≈65–85 ms, 90 % settle ≈220–350 ms per weapon; auto climbs/rides and settles; reticle kicks/settles; casings eject right/up from port; trigger finger resets/lifts.
- [ ] ADS sway/look-lag damped, recoil reduced, look sensitivity scaled; viewmodel/hands stay locked in ADS fire.
- [ ] Camera kicks visual-only: hit ray / target hit positions unchanged (automated or manual compare).
- [ ] No phantom recoil accumulated before/after reload; springs reset properly after switching states.

**Audio/haptic/events**
- [ ] Release click, mag contact, mag seat, bolt/slap/charge events fire at contact frames; no double-fire on frame skip/resume; events silent for skipped past during mid-reload join.
- [ ] Haptic ticks/thumps respect settings; mute/silent works; no runaway vibration.

### 4.20 Phone capture & verification plan (60 fps)

1. **Before implementation (art/rig proof):** capture 60 fps (scrcpy v3.3.3 worked for Light Wars on this unit; or built-in recorder at 1080p60) of HIP_IDLE, ADS hold, single shot, full auto, empty reload, tactical reload for each weapon in a bright room, on Solo/Drone Solo (no dark-room gate). Record separate 3–5 s idle clips for loop/sway checks.
2. **Extract frames with PTS** (`ffprobe` + `ffmpeg -fps_mode passthrough` or 60 Hz resample) — never judge from 30 fps contact sheets. Build contact sheets at 16.7 ms / 33 ms / 50 ms around each event for fine review, plus 100–200 ms strips for rhythm.
3. **Frames to inspect per event:**
   - Fire: trigger-break frame, +33, +67 (peak), +100, +150, +200, +300 ms; check bolt/slide travel, ejection port, casing spawn, finger reset, scope/reticle kick, no hand slip.
   - Empty reload: last shot, +100/+200 ms pre-lift; hand first visible, cant peak; mag release contact; old mag clear; fresh mag first visible; mag align contact; seat/palm strike; confirm hold; bolt-catch/charging-handle contact; bolt closed; hand on foregrip; overshoot; rest + refill. Compare actual ms to event markers (±1 frame ideal, ±2 max).
   - ADS: 0 %, 25 %, 50 %, 75 %, 100 % enter; held sway; 50 % exit; RAPTOR overlay onset/full/off; alignment against centre cross.
   - Auto fire: first 5 shots at 60 fps, mid-burst, release+100/+200 ms, empty lock.
4. **Quantitative checks:** muzzle/optic screen displacement at peak and 90 % settle; reload total duration vs `reloadMs`; beat timing vs markers; HUD overlap rectangles per weapon; frame-time p50/p95 and GPU/CPU cost over 3–5 min sustained play; thermal throttling check.
5. **Multi-aspect/cutout pass:** 20:9 (2376×1080), 19.5:9, 16:9, tablet/landscape cutout; verify optic centre, HUD safety and forearm exits in each.
6. **Side-by-side reference:** compare beat rhythm/readability against Light Wars `03_reload_phases_15fps.jpg` / keyframes for *feel only*; never compare/copy silhouettes or asset data. Record 60 fps clips for final owner review and a top-10-frame contact sheet per weapon (4 sheets: HIP/ADS, fire, empty reload, tactical reload).

---

## 5. References

Accessed 2026-12-19. Web sources are public technique/craft references; game-video links are used as public reference reels, not asset sources.

### 5.1 Local Light Wars evidence (read-only)

- `reverse-engineering/lightwars/motion/lw_solo_fire_explore.mp4`, keyframes, sheets (`03_reload_phases_15fps.jpg`, `04_reload_keyframes_grid.jpg`, `05_reload_accent_trajectory.jpg`, `06_recoil_single_shot.jpg`, `07_ammo_hud_states.jpg`), `measurements.json`, `analysis/asset_findings.json`, `INDEX.md`.
- `docs/LIGHT_WARS_GUN_MOTION_SPEC.md` (§3–§6, §11), `docs/LIGHT_WARS_REVERSE_ENGINEERING.md`, `docs/GUN_VISUALS_IMPLEMENTATION.md` (current Real War baseline), `docs/ASSETS.md` (current model budgets).
- Read-only UnityPy inspection of `reverse-engineering/lightwars/extracted/assets/assets/bin/Data/datapack.unity3d`: transforms/rig paths, `SK_Glove_01` renderer, AnimationClip binding counts, TextAssets `PackHandSeats` / `SupportHolds` / `TacticalGripFits` / `GloveMotion`, Camera objects. No reference assets were copied or modified.

### 5.2 Real-world handling

- US Marine Corps, **MCRP 3-01A Rifle Marksmanship** (sight alignment, stock weld, eye relief, breath control, trigger control, follow-through/recovery). https://www.marines.mil/Portals/1/MCRP%203-01A%20z.pdf ; mirror used for text extraction: https://www.globalsecurity.org/military/library/policy/usmc/mcrp/3-01a/mcrp3-01a.pdf
- UF PRO / Rick Crawley, **Rifle Fundamentals — Shooting Stance and Grip** (four contact points, drive rifle to eye, support hand controls muzzle rise, elbows). https://ufpro.com/blog/shooting-stance-grip
- MantisX, **Holding a Handgun for MAXIMUM Accuracy: Try These 3 Tips** (thumbs forward, high grip, recoil axis, isometric push-pull, pinky, do not anticipate). https://mantisx.com/blogs/news/holding-a-handgun-for-maximum-accuracy-try-these-3-tips
- Airsoft Shot Timer, **How to Grip a Pistol: Grip Pressure Numbers, Thumbs Forward & 4 Grip Styles Compared** (60/40 pressure, high grip, wrist alignment, support hand placement, split-time standards). https://airsoftshottimer.com/en/posts/pistol-grip-technique-guide/
- Blue Alpha, **Trigger Discipline: The #1 Firearm Safety Habit Every Shooter Must Learn** (finger straight along frame until ready to shoot, including reloads/movement). https://www.bluealphabelts.com/trigger-discipline-firearm-safety-habit/
- Airsoft Shot Timer, **Pistol Reload Times 2026: Average, Fast & Sub-1.5s (Speed vs Tactical)** (reload types, target times, slide-lock steps, tactical/RWR steps, mechanics of grip/tilt). https://airsoftshottimer.com/en/posts/magazine-reload-guide/
- Crate Club, **How to Reload an Assault Rifle** (AR emergency/tactical reload, workspace, index grip, bolt catch slap vs charging-handle rack, common errors). https://crateclub.com/blogs/loadout/mastering-how-to-reload-an-assault-rifle-a-comprehensive-guide
- Heckler & Koch, **HK Submachine Gun Operator** training manual (LOAD / UNLOAD / RELOAD: lock cocking lever rear, remove mag, insert fresh, tug, slap cocking lever). https://hk-manuals.s3.amazonaws.com/files/Instruction/Training_Division/HK_SUBMACHINE_OPERATOR.pdf
- Heckler & Koch, **SP5 Series Operator's Manual** and **MP7A1 Operator's Manual** (paddle release, bolt hold-open/lock-back, charging handle/bolt release). https://hk-usa.com/wp-content/uploads/2025/01/SP5-Series-Operators-Manual.pdf ; https://s3.amazonaws.com/hk-manuals/files/Military/MP7/MP7A1_Operators_Manual.pdf ; product page: https://www.heckler-koch.com/en/Products/Military%20and%20Law%20Enforcement/Submachine%20guns/MP7

### 5.3 Modern FPS animation craft and reference reels

- EA DICE / Oskar Wetterbrandt, **Animating weapons for Battlefield V** (ArtStation blog, 2019): research, rigging/skinning, IdlePose/ZoomPose/SprintPose, 1P guidelines, reload holds, camera bumps, enter points, early/end branches, LAG pivot, no global speed-scaling. https://ea_dice.artstation.com/blog/jMao/animating-weapons-for-battlefield-v
- GDC, **Animation Bootcamp: The First Person Animation of Overwatch** (Matthew Boehm, Blizzard, 2017; chapters include subframe interpolation in engine, pose layers, FOV discussion). https://www.youtube.com/watch?v=7t0hLZd_8Z4
- GDC, **The Art of Destiny's First-Person Animation** (David Helsby, Bungie, 2015; immediate feedback, animating actions, motion sickness). https://www.youtube.com/watch?v=CXFLu8cityA
- GDC Vault, **Animation Bootcamp: Giving Purpose to First-Person Animation** (Ryan Duffin, EA/Danger Close, 2013; hands, bodies, weapons in 1P). https://gdcvault.com/play/1017633/Animation-Bootcamp-Giving-Purpose-to
- GDC Vault, **Animation Summit: Sustained Animation Excellence in 'Apex Legends'** (Alejandro Potter, Respawn, 2022). https://gdcvault.com/play/1027904/Animation-Summit-Sustained-Animation-Excellence
- Game Developer / Bryant Francis, **The secret to Apex Legends' gorgeous first-person animation? Mouth cameras** (GDC 2024 1P reference technique). https://www.gamedeveloper.com/art/the-secret-to-apex-legends-gorgeous-first-person-animation-mouth-cameras
- Riot Games / Sean Marino, **How the VALORANT Arsenal was built** (weapon pillars, unique silhouettes, beat patterns, visual+audio state cues). https://playvalorant.com/en-gb/news/dev/how-the-valorant-arsenal-was-built/
- Hozq, **How I make my Viewmodel Animations — A Walkthrough** (planning, blocking, retiming, splining, finger polishing). https://www.youtube.com/watch?v=ImV0knkwedU
- Insurgency: Sandstorm, **Animations + Blueprint Guide** (mod.io animation modding guide). https://mod.io/g/insurgencysandstorm/r/animation-modding-guide
- Second Wind, **The Underappreciated Art of the Reload | Semi-Ramblomatic** (2026 commentary on reload animation craft). https://www.youtube.com/watch?v=e_y8uOL5a2s
- 80 Level, **Autofire Animation Setup with Call of Duty: Infinite Warfare's Gun** (twohat; reload + autofire rig breakdown). https://80.lv/articles/autofire-animation-setup-with-call-of-duty-infinite-warfare-s-gun
- 80 Level, **Reload Animation with Impressively Detailed Finger Motion**. https://80.lv/articles/check-out-this-reload-animation-with-detailed-finger-movement
- 80 Level, **Complete FPS Arms Rig and Animation Tutorial from 3ds Max to UE4**. https://80.lv/articles/complete-fps-arms-rig-and-animation-tutorial-from-3ds-max-to-ue4
- Public animation reference reels: Game Informer, **The New Animations of Call of Duty: Modern Warfare** https://www.youtube.com/watch?v=qmRp58sePT4 ; **Modern Warfare (2019) All Weapon Reload Animations** https://www.youtube.com/watch?v=EvPfUIDMY2E ; **Battlefield 2042 All Weapon Reload Animations** https://www.youtube.com/watch?v=jfv586XytwU ; **Insurgency: Sandstorm All Weapons Reload Animations** https://www.youtube.com/watch?v=Z9NwRHfjtGY ; **Battlefield V — all weapon reloads in 9 minutes** https://www.youtube.com/watch?v=7vyMPR13bB8 .
- Adobe, **Understanding the 12 principles of animation** (timing, anticipation, follow-through, arcs, staging). https://www.adobe.com/creativecloud/animation/discover/principles-of-animation.html

### 5.4 Technical / performance

- Unity Documentation, **ModelImporterAnimationCompression.Optimal** (keyframe reduction + best curve representation; generic/humanoid). https://docs.unity3d.com/6000.0/Documentation/ScriptReference/ModelImporterAnimationCompression.Optimal.html
- TechArtHub / Nick Mower, **Animation Compression in Unity** (53-bone, 71-frame, 30 fps mocap example: >11k keys, 249 KB uncompressed → 119 KB at 0.5 error, 69 KB at 10, 14 KB at 100; fidelity trade-offs). https://techarthub.com/animation-compression-unity/
- Open/free reference/asset sources (for the asset-sourcing subagent; verify licences per asset): Mixamo (Adobe), Quaternius (CC0 packs), Blender Studio open assets, Sketchfab Creative Commons filters, OpenGameArt, Poly Haven (environment/HDRI), Freesound (audio, licence varies). Nothing from these sources is included in this report or yet in the project.

---

## 6. Appendix — unresolved questions and next research steps

1. **ADS on Light Wars was never captured** (dark-room gate) — whether `SupportHolds` drives a two-handed ADS pose for VIPER/pistols remains inferred. It does not affect the measured reload findings.
2. **GloveMotion binary format is undecoded** — only its header, size, 22 gun ids and attachment keys are known. Treat any statement about its internal encoding as inference.
3. **Which arm skeleton is actually rendered** (`Arms/root` clips vs `UltimateArms/SK_Glove_01` mesh) could not be resolved statically because MonoBehaviours/IL2CPP are encrypted. The 163-transform FP rig and the 67-bone, 2-material glove mesh are both present in the scene; the 38 finger/thumb bones and 523-binding dense clips are facts.
4. **Hand/arm art and animation budget must be validated on hardware** (mid-range Snapdragon/MediaTek, 60 fps sustained, thermal). Budgets in §4.4 are starting targets, not measured results.
5. **Realism v2 reload timings require a gameplay decision** (Solo, Drone Solo, AR host-authoritative reload sync, armory stat, balance tests). The design supports either current or v2 timings without changing the beat order.
6. **Audio/haptic direction needs a dedicated pass** — §4.16 is a cue plan, not a sound design spec; no Light Wars audio was analysed or copied.
7. **Before authoring:** asset/pipeline subagent must confirm the chosen weapon/hand assets support the required moving part nodes, skeleton/finger count, glTF skin + clips in Filament, and the material/draw-call budgets above; otherwise adjust budgets before animation production starts.

