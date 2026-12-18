# Real War — design reiteration: realistic first-person hands & weapons (research synthesis)

**Status: research only — nothing implemented, no app code/assets/tests/Gradle changed.**
Date: 2026-12-19. Owner verdict: the current low-poly, no-hands gun style is **not suitable**; it
should feel like **Light Wars AR** (realistic tactical-gloved hands manipulating detailed firearms).

Deep-dive evidence (read these for detail):

- [`FPS_HAND_ANIMATION_DESIGN_RESEARCH.md`](FPS_HAND_ANIMATION_DESIGN_RESEARCH.md) — Light Wars hand
  analysis, real gun handling, FPS animation craft, clip list & choreography.
- [`HAND_ANIMATION_ASSET_RESEARCH.md`](HAND_ANIMATION_ASSET_RESEARCH.md) — 22 candidate assets,
  licences, verified Filament 1.71.5 APIs, Blender workflow, mobile budgets, download checklist.
- Existing reference evidence: `docs/LIGHT_WARS_GUN_MOTION_SPEC.md`, `reverse-engineering/lightwars/motion/`.

---

## 1. Why the current look falls short

- The current viewmodel is **one rigid low-poly gun with no hands**. Reload/ADS/recoil are whole-gun
  transforms; nothing physically handles the weapon. It reads as a toy compared with the reference.
- Light Wars' realism comes from **thick, full-finger black tactical gloves** (pebbled leather,
  knuckle pads, ribbed panels) + a detailed pistol (slide serrations, rails, emissive accents, 2K
  maps) + a **full two-hand reload ballet** at a wide ~80° viewmodel FOV, captured at 60 fps:
  - right hand locked on the grip; left/support hand absent at rest and during fire, enters from
    lower-left only for the empty reload, cups the magwell while the gun cants/raises, pulls the old
    mag out, re-enters with a fresh mag, seats it, then opens with an extended index finger and
    withdraws as the gun settles. Slide/bolt/mag internals are animated in the weapon-only clip —
    no clear on-screen slide rack is visible at 60 fps. Gun rolls/cants 30–45° and crosses the
    screen; 0.83 s draw, 3.47 s tactical / 4.17 s empty clips played at ~1.95× (2.14–2.17 s empty
    reload on device). The skinned glove/arm mesh is driven by a 67-bone arms rig (38 finger/thumb
    bones, `ik_hand_root → ik_hand_gun → ik_hand_l/r`, `weapon_r`) plus per-gun hand-seat data.
  - Rig structure: `Arms/root/...` with IK hand bones (`ik_hand_root`, `ik_hand_gun`,
    `ik_hand_l|r`, `hand_l/r`, `weapon_r`) plus per-hand finger pose libraries
    (`SupportHolds.json` 10 finger quats + tips, `PackHandSeats.json` reload seat overrides,
    `TacticalGripFits.json` 5+7 grip presets). I.e. **per-finger, seated-hand animation baked from
    IK**, not a whole-gun wiggle.
- Real War's own three weapons are long guns (carbine, precision rifle, PDW), so the target is not
  a copy of the pistol pose: it is **two-handed long-gun handling** with full gloves/forearms.

## 2. What the research found

### 2.1 Assets (sourcing reality)
- **No CC0 realistic finger-rigged animated FP-arms pack exists** in the open repositories checked
  (OpenGameArt, Quaternius, Kenney, Xonotic, etc.). CC0 hits are low-poly, rig-only, or 2D.
- **Free realistic material exists on Sketchfab under CC-BY 4.0** (attribution required, commercial
  OK; **manual login needed to download** — nothing downloaded in this research):
  - **Cransh** — "Animated FPS hands (rifle animation pack)" (8 clips, 26.7k faces, CC-BY 4.0),
    plus AK-74m (8 clips, 40k), pistol (Makarov/P9/FN 502), SMG (29k), sniper rifle (8 clips),
    shotgun packs. Builds on DJMaesen's FP arms rig.
  - **BarcodeGames** — "M4 – FPS Weapon Animations Pack v.1" (Draw/Fire/Reload/Reload Empty/Holster,
    14.8k faces, CC-BY 4.0), Kriss Vector animated (CC-BY 4.0).
  - **DJMaesen** — "First Person arms" rig (7k faces, CC-BY 4.0), animated pistol/AK variants.
  - **David Fischer** — "First Person hands rigged" (8.1k faces, `.blend`+`.fbx`, CC-BY 4.0).
  - **Vlasov Daniil** — animated AKs-74u / Pistol 43 Tactical (CC-BY 4.0).
  - Quality level: modern mobile/indie FPS (PS3-era+), not AAA; inspect/clean in Blender before
    committing; some uploads credit third-party weapon meshes — verify lineage for each.
- **Mixamo is not a fit** for first-person arms (bipedal third-person only, Adobe login, not open).
- **Open-source FPS games** (Xonotic GPLv3+, Tremulous/Red Eclipse CC-BY-SA, Urban Terror etc.) are
  stylised 2000s-era and/or copyleft/non-free — not a foundation.
- **Paid fallback** (Fab, verified starting prices): FPS Arms Rigged $6.99, FPS Arms 01 $13.99,
  FPS Arms Procedural Animations $16.99, Animated First Person Arms Pack $34.99, Tactical FPS
  Animation Pack – Assault Rifle $59.99.
- **Recommended sourcing:** Path A hybrid — acquire one or two **CC-BY Sketchfab packs** as hand/
  animation reference + BASE (Cransh rifle hands + BarcodeGames M4 or DJMaesen arms) → rebuild in
  Blender as **original Real War rig with our own three guns** (and original gloves/ember accents),
  attributing CC-BY authors in `CREDITS`/`docs/ASSETS.md`. Keep Fab paid packs as fallback if the
  free packs fail QA. Custom-build from MakeHuman (CC0) forearms is Path B if full originality is
  required.

### 2.2 Filament 1.71.5 & pipeline (verified from the exact AARs / v1.71.5 source)
- Skeletal animation works with the existing `AssetLoader` + `UbershaderProvider` + `ResourceLoader`:
  `asset.getInstance().getAnimator()` → `applyAnimation(index, seconds)` (optionally
  `applyCrossFade(prevIdx, prevTime, alpha)`) → `updateBoneMatrices()`.
- No additive layers/IK/state machine in Filament: **bake discrete actions, keep recoil/ADS/sway/
  breathing procedural** on a non-animated wrapper above the asset root (`TransformManager.setTransform`).
- Separate rigid weapon attached to a hand bone is possible (`getFirstEntityByName("hand_r")`,
  `setParent(tm.getInstance(child), tm.getInstance(bone))`), **but the recommended architecture is
  one skinned GLB per weapon** (arms + gloves + weapon + `magazine`/`bolt`/`trigger`/`hammer`
  bones + all clips), matching Light Wars' structure and enabling real mag/bolt choreography.
- Limits/rules: no Draco/KTX2/BasisU/meshopt (stick to embedded PNG/JPEG);
  `KHR_materials_emissive_strength` already used; Blender 4.5 LTS (GPL tool only) FBX/GLB → glTF 2.0
  with baked Actions; budget **18–30k tris per weapon set, 44–56 bones (≤64–80), 1 skinned arm mesh
  with 2 materials, 2K weapon atlas + 1K shared glove atlas (~ASTC), 60 fps target** (unmeasured).
- `websearch` was partly unavailable during the research; Sketchfab/Fab/Filament facts were verified
  by direct API/source fetches; login-gated details (Sketchfab file contents, Mixamo clip inventory,
  Fab licence tiers, RPM docs) remain unverified.

### 2.3 Real-weapon & FPS craft takeaways
- **Three distinct manuals of arms** (visible controls) for Real War's long guns:
  - **MK-17 (AR-pattern carbine):** mag release → old mag drops → fresh straight mag in → palm seat
    → support hand slaps **bolt catch paddle** → back to handguard. Bolt locks back on empty; dry
    fire = click only.
  - **HORNET-9 (HK-style PDW):** **paddle release** inside trigger guard → old stick mag drops →
    new straight mag in → palm slap **charging handle** (the HK-slap silhouette) → handguard.
  - **RAPTOR-50 (precision semi-auto rifle):** lower/cant off cheek, big box mag out (rock/lug),
    fresh box mag in, palm strike, heavy **side charging-handle pull & release**, re-shoulder.
  - Tactical (partial) reloads skip bolt/charging-handle work; distinguish empty vs partial clips.
- **Real technique:** trigger finger indexed straight along the receiver at hip/rest, moves to the
  trigger only when ready to fire; support hand controls the muzzle end; stock/cheek weld in ADS;
  recoil impulse into shoulder/forearm; mag swap in the "workspace" in front of the face; visible
  contact beats (mag seat slap, bolt paddle slap/charge handle) with weight.
- **FPS craft pattern (DICE Battlefield V / Riot Valorant / Bungie / Blizzard GDC talks):** layered
  architecture = authored core poses (hip/ADS) + baked discrete one-shots (reload/equip/inspect) +
  short additive actions (fire, bolt, dry-fire) + procedural modifiers (sway, breathing, bob, recoil
  settle, ADS blend) + camera/VFX/audio on event markers. Don't "speed-scale" a reload clip — retime
  or author at gameplay duration. Keep centre aim corridor & HUD clear; read hand silhouette on a
  6–7" phone; hold contact beats 1–2 frames longer than desktop instinct; sound/haptic on beats.
- **Realistic vs arcade timing:** reference empty reload 2.14 s / tactical 1.78 s ≈ good club shooter
  (real carry shooters 2.5–3 s; top tier 1.2–1.5 s). Real War's current gameplay timings (MK-17 1.4 s,
  RAPTOR 1.8 s, HORNET 1.2 s) are arcade-fast; first pass should author the clips to those exact
  gameplay durations so mechanics/tests do not churn (consider slightly longer realistic reloads
  later as a game-rules change).

## 3. Proposed design reiteration (v2 "realistic hands + detailed guns")

### 3.1 Visual direction
- **Full-finger tactical gloves + forearms** on both hands: charcoal/black pebbled leather or
  synthetic, hard grey knuckle/thumb guards, ribbed finger panels, **small ember-orange cuff/knuckle
  tab** for Real War identity; sleeves only where visible at frame bottom.
- **Detailed original weapons** (replacing the current simple procedural meshes): separate visible
  parts — receiver, rail, optic lens (RAPTOR scope), barrel/brake, handguard, **detachable magazine
  (own bone)**, **bolt/slide or charging handle (own bone)**, trigger, safety/bolt-catch paddle,
  ember emissive accents; 2K PBR atlas each.
- **Two-handed long-gun framing:** rest at lower-right/centre, support hand always visibly on the
  handguard/foregrip (unlike the reference's one-handed pistol rest); ADS brings the optic to screen
  centre with cheek-weld implication, support hand pulling rearward; keep aim corridor & HUD zones
  (AIM/FIRE/reload chip/ammo) clear. Viewmodel FOV/budget tuned on device (reference uses a wide
  ~80° FP FOV; our camera rig can keep 40–55° and adjust framing; evaluate both).
- Original "inspect" not required at launch; no dual-wield/sidearm in scope.

### 3.2 Rig & asset structure (one skinned GLB per weapon)
- `viewmodel_<weapon>.glb`: skeleton `root → cmp_root → weapon → {mag, bolt/charging_handle,
  trigger, hammer, scope}` + `hand_r`/`hand_l` → forearms → 3-joint fingers (15 bones/hand);
  **44–56 deform bones total**, ≤4 weights/vertex, single arm mesh (2 materials) + skinned weapon
  meshes; clips stored as named glTF animations.
- Runtime per frame: `Animator.applyAnimation(clip, t)` (+ `applyCrossFade` on transitions) →
  `updateBoneMatrices()` → apply **procedural wrapper** offsets (ADS blend, recoil spring/burst ramp,
  sway, breathing, equip) → render. 2D muzzle flash/casings/hit markers stay as overlays.
- Budgets: 18–30k tris per weapon+arms set (lower than the 27–40k Sketchfab packs where possible),
  ≤64–80 bones, 2K weapon + 1K glove textures (~ASTC), 60 fps target; measure on OnePlus CPH2585.

### 3.3 Animation clip set (per weapon, authored at current `reloadMs`)
| Clip | Type | Length (target) | Notes |
|---|---|---|---|
| `HIP_IDLE` | loop/base pose | 2–4 s loop | breathing + micro grip adjust; support hand on handguard |
| `ADS_IDLE` | loop/base pose | 2–4 s loop | optic centered, cheek weld pose, tighter grip |
| `ADS_IN` / `ADS_OUT` | blends/procedural | 150/200/110 ms (weapon `aimMs`; exit 0.75×) | repurpose existing aim blend; can be pose blend or short clips |
| `FIRE` | additive/short | ≤ cooldown (HORNET 280 ms; MK-17 450; RAPTOR 900) | trigger pull, bolt/slide cycle ~33→67→133 ms, muzzle rise |
| `FIRE_AUTO` | additive (HORNET) | 280 ms cycle | matches cooldown; stacks burst climb |
| `FIRE_EMPTY` | additive | ~120 ms | dry click, trigger break, tiny dip; bolt already locked back |
| `RELOAD_EMPTY` | one-shot baked | = `reloadMs` (1400/1800/1200 ms) | signature choreography with mag drop + bolt slap/charge |
| `RELOAD_TACTICAL` | one-shot baked | = `reloadMs` (or slightly shorter) | retain old mag, no bolt cycle |
| `EQUIP` | one-shot baked | 420/520/340 ms | raise from below with hand/forearm lead |
| `HOLSTER`/`LOWER` | optional | 250–350 ms | between screens/menus not needed |

**Empty reload beats (proposed % of reload duration; full ms tables in the design research §4):**
- 0–6 % recognition/follow-through: trigger finger indexes, muzzle dips slightly, support hand
  releases handguard, gun rolls inboard 15–25°.
- 6–14 % workspace pull-in: gun cants up/left toward centre, left hand leaves to the magwell.
- 14–20 % mag release: strong-hand index presses mag release; old magazine unseats (mag bone).
- 20–36 % old mag drop + fresh mag: spent mag falls clear; support hand fetches fresh mag from
  lower-left (visible top round/index finger along spine), arc up to magwell.
- 36–50 % insert & seat: straight insertion, palm/baseplate **firm slap** at ~50 % (1-frame accent,
  gun jolt).
- 50–62 % confirm hold: magazine seated; support hand leaves magwell toward action.
- 62–80 % bolt/charging action: MK-17 **bolt-catch paddle slap**; HORNET **charging-handle HK slap**
  (hand releases grip, palm strikes forward, follow-through); RAPTOR heavy side handle pull +
  release; 1-frame impact accent.
- 80–100 % return & settle: support hand arcs back to handguard, roll unrolls with 1–2° overshoot,
  trigger finger indexes or ADS-ready; ammo refills at 100 % (existing rule).

Tactical reload keeps beats except the bolt/charging action and swaps mag retention. Sound/haptic
cues fire on the seat slap, mag-out, mag-in, bolt slap/rack, and refill.

### 3.4 State machine & procedural interplay
- Priority: one-shot (equip / reload / inspect) > ADS pose blend > additive fire > procedural
  breathing/sway; reload blocks ADS & fire; reload clears held trigger (no post-reload auto-fire);
  equip blocks ADS until ~60 %.
- Recoil/ADS/sway/burst stay procedural (existing `WeaponViewmodel3D` springs) and

  live on a wrapper above the animated asset; they layer on any clip pose.
- Per-weapon character: HORNET tight/fast + HK slap; MK-17 balanced + paddle slap; RAPTOR slower,
  heavier, scope re-shoulder.

### 3.5 Existing functionality to preserve
Gameplay stats (`Weapons.kt` damage/cooldown/mag/reload/aimMs/recoilScale/autoFire), host-authoritative
AR ammo/reload sync, Solo/AR/Drone hit logic (unchanged; hand animation is purely visual), HUD
reload chip/ammo thresholds/retry reticles, local-only privacy, CI/tests. Firing/aiming ray geometry
must never depend on animation state.

## 4. Suggested phased plan (not started)

1. **Phase 0 — asset acquisition & QA (1–2 days):** log into Sketchfab and download 1–2 CC-BY packs
   (Cransh rifle hands, BarcodeGames M4, DJMaesen arms) into a local `reverse-engineering/vm_refs/`
   working folder (not shipped); audit rigs/bone names/animation quality in Blender; verify licence
   provenance for every mesh; record credits. Decide free CC-BY base vs paid Fab vs custom.
2. **Phase 1 — first realistic viewmodel (2–4 days):** build original rig + gloves/forearms +
   MK-17 detailed mesh in Blender; export one skinned GLB with `HIP_IDLE`, `ADS_IDLE`, `FIRE`,
   `FIRE_EMPTY`, `RELOAD_EMPTY`; integrate `Animator` playback + wrapper procedural layers in
   `Stage3D`/`SoloGameScreen`; verify framing, HUD clearance, 60 fps on phone.
3. **Phase 2 — complete weapon set (3–5 days):** RAPTOR-50 & HORNET-9 geometry + their clip sets
   (distinct bolt actions), tactical reloads, equip; audio/haptic markers; Drone Solo/AR HUD
   integration; polish reload beats against 60 fps phone capture.
4. **Phase 3 — tuning & QA:** real-device 60 fps/thermal check, texture memory, animation glitches,
   phone capture review; update docs/credits/checksums; GitHub commits.

## 5. Open decisions for the owner

1. **Asset path:** (A) CC-BY Sketchfab base packs (~free, attribution required, manual downloads),
   (B) custom-built original hands on MakeHuman/CC0 base (more original, more time), or (C) paid Fab
   pack ($7–60). Recommendation: try **A as reference/base + rebuild original gloves/weapons**; fall
   back to C if the free packs don't hold up in Blender.
2. **Reload timing:** keep current arcade times (1.4/1.8/1.2 s) for v2 clips, or lengthen to more
   realistic values (e.g., 1.8/2.3/1.5 s) as a gameplay change? Recommendation: keep current for
   first pass (no mechanics churn), revisit after feel test.
3. **Gun archetypes:** keep the three existing long guns and make all two-handed; do not add a
   pistol unless wanted.
4. **Fidelity budget:** target 2K weapon atlas + 1K glove atlas, 18–30k tris per set, 44–56 bones;
   confirm acceptable on the OnePlus (60 fps target).
5. **Reference/inspiration boundaries:** CC-BY assets must be credited and licence recorded;
   Light Wars remains behaviour/reference only (no assets/code).

## 6. What was NOT done

No app code, assets, GLBs, Gradle files, tests or Builds were changed for this reiteration. No
third-party models were downloaded into the repository (Sketchfab downloads need a logged-in account
and were not attempted). Nothing was committed or implemented.
