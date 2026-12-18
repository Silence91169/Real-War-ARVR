# Real War — UI-3D Overhaul Research (Night Ops / Neon Arsenal)

Research pass: 2026-12-18. Scope: what current shooters do in lobbies/HUDs, Android real-time 3D options, where to get models/HDRIs, optional ML-model equivalents for ARVR, and the design tokens for our "Night Ops / Neon Arsenal" UI pass.
Method: direct `curl`/GitHub API/Maven Central/Google Play/Store API fetches only (web search tool had no credits; `gameuidatabase.com` returned HTTP 403). Everything marked **[unverified]** was not seen in a fetched source.

---

## 1. What popular mobile/PC shooters do (2025–2026)

### 1.1 Sources actually fetched
- **Google Play listings** (en_US, fetched 2026-12-18; "What's new" is the live edit text):
  - Delta Force — `https://play.google.com/store/apps/details?id=com.proxima.dfm` ("Updated on Oct 30, 2026"; "New Season — AURORA Is Live!", Delta Force × Phantom Blade Zero collab, new operator Martelo, Brakkesh map upgrade, new Warfare map Zenith Port).
  - Call of Duty: Mobile — `https://play.google.com/store/apps/details?id=com.activision.callofduty.shooter` ("Updated on Nov 9, 2026"; themed season, 50-tier Battle Pass).
  - PUBG Mobile — `https://play.google.com/store/apps/details?id=com.tencent.ig` ("Updated on Nov 3, 2026"; "V4.7 … Arctic Chronicles themed mode and Erangel Subzero", Bentley collaboration).
  - Free Fire — `https://play.google.com/store/apps/details?id=com.dts.freefireth` ("Updated on Nov 28, 2026"; "Winterlands … Snowy Owl flights, a themed CS map", safe-zone countdown/event timeline added to HUD).
  - Arena Breakout — `https://play.google.com/store/apps/details?id=com.proximabeta.mf.uamo` ("New Map: Airport", "C2S0 Battle Reignition").
  - Standoff 2 — `https://play.google.com/store/apps/details?id=com.axlebolt.standoff2` ("Winter Shine update … Battle Pass featuring knives, 5 Spin Wheels, new Agents … stickers anywhere, StatTrack counters").
- Official sites: `https://www.playdeltaforce.com/en/` (modes Warfare 24v24, Operations), `https://www.marvelrivals.com/` (patch notes dated 2026/12/16, version 20261217; hero/team-up/season/store nav).
- **Screenshots inspected visually** (downloaded at 1280×720 from the Play listings above: 6 Delta Force, 6 COD Mobile, 6 PUBG Mobile, 6 Arena Breakout promo/store frames; not raw lobby captures — Play creatives mix in-game HUD shots with key art).
- UI galleries: `https://interfaceingame.com/` reachable; FPS genre index lists 25 titles incl. `call-of-duty-mobile`, `the-finals`, `valorant`, `apex-legends`, `overwatch`, `fortnite`, `halo-infinite`, `tom-clancys-rainbow-six-siege` (game pages carry screenshot galleries such as `apex-legends-armory`, `apex-legends-apex-packs`).
- **Could not verify:** Valorant Mobile has no Google Play US listing (Play search "valorant mobile" returns the Riot Mobile companion app, not a game), so no first-hand Valorant Mobile client UI; `gameuidatabase.com` blocked (403); no direct lobby screen recording for any title, so "turntable in lobby" claims below are **inferred from store framing**, not observed motion.

### 1.2 Patterns observed in the fetched creatives/HUD shots
1. **Hero-object-first composition.** Every shooter's store frame puts one large, high-detail 3D object in the foreground — an operator bust or a weapon held in gloved hands — lit with a clear key + rim light, overlapping a real gameplay/HUD plate behind it (Delta Force operator frames show minimap, compass "250", squad list, ammo "43/106" behind the character; Arena Breakout shows a masked operator left with an in-game street + compass "240 255 W 285 300" behind; PUBG V4.7 puts an ice dragon + two characters over a snow map). Real-time 3D is used for the product; 2D chrome wraps it.
2. **Season as a named reskin.** The visible 2026 updates are named seasons with co-branded art: "AURORA" (Delta Force), "V4.7 Arctic Chronicles" (PUBG Mobile), "C2S0 Battle Reignition" (Arena Breakout), "Winterlands" (Free Fire), "Winter Shine" (Standoff 2). Seasonal key art changes palette/typography, not just a banner.
3. **Two display voices.** Military/spec-ops titles use heavy condensed uppercase sans (Delta Force, Arena Breakout "BATTLE REIGNITION") with small tracked eyebrow labels ("CHAPTER 2: 2026", "SEASON 0"); fantasy/seasonal art (PUBG Mobile) pairs a high-contrast italic serif ("ANCIENT BEAST STRIKES") with a separate logo lockup top-left. Buttons and captions are one-line, all-caps, high-contrast.
4. **In-game HUD is corners + thumbs, centre is sacred.** COD Mobile's raw gameplay shots: score/timer plate top-left, square minimap + POI label ("SURVEY STATION", "CARGO LAND") top-right, big first-person weapon viewmodel with gloved hands bottom-centre, ammo "30/30" plate bottom-right, weapon-slot row + HP bar bottom-centre, and low-opacity grey circular touch buttons with white glyphs (fire, ADS, crouch, jump, reload, operator skill, grenade) sitting where thumbs rest. Arena Breakout: compass strip across the top-centre, minimap top-right.
5. **Translucent or flat dark plates behind text, accent only for state.** On HUD plates, numbers/letters are white on dark; orange/red/green are reserved for score, "low", or branding. Store captions use a white slab over a darkened lower-third of the frame for guaranteed contrast.
6. **Tactile feel comes from visible control presence + weapon kick.** The controls are always-on, large, labelled targets; the viewmodel visibly dominates the lower third. Haptics, press-scale, rarity color systems and audio cues are standard practice but were **not verifiable** from the fetched pages in this pass.

### 1.3 Takeaways for Real War
- Put a real PBR 3D weapon stage at the visual centre of Home and Armory with a dark rim-lit plate behind it — do not compete with it using busy 2D illustration.
- One focal CTA per screen (green PLAY), everything else quieter and cut-corner; keep the Light-Wars-style shell the owner already approved.
- Give the HUD corner discipline borrowed from COD Mobile / Arena Breakout, and reserve the centre/reticle zone for the viewmodel + markers only.
- Name and theme seasons locally (e.g. "Season 01 — Night Ops"), since competitors drive freshness through named reskins.

---

## 2. Android real-time 3D rendering options compared

| Option | Version facts (verified 2026-12-18) | Size cost | Fit for Real War |
|---|---|---|---|
| **Filament (direct)** — chosen | Latest release **v1.82.0** (2026-12-14, GitHub API); we pin **1.71.5**, released **2026-05-27** (`https://api.github.com/repos/google/filament/releases/tags/v1.71.5`). Maven Central `filament-android/maven-metadata.xml` lists 1.71.5 … 1.82.0 (lastUpdated 2026-12-15). README: "real-time physically based rendering engine … designed to be as small as possible and as efficient as possible on Android"; Java/JNI API; **OpenGL ES 3.0+ and Vulkan 1.0**; Maven artifacts `com.google.android.filament:{filament-android, gltfio-android, filament-utils-android, filamat-android}`; Apache-2.0. | arm64 `.so` from our cached 1.71.5 AARs: `libfilament-jni.so` **3,012,616 B** (~3.0 MB), `libgltfio-jni.so` **3,079,144 B** (~3.1 MB), `libfilament-utils-jni.so` **553,632 B** (~0.55 MB) → **~6.65 MB raw arm64** (+ small `classes.jar` and other ABIs inside the AAR). `filament-android-1.71.5.aar` from Maven Central is 5.2 MB all-ABIs. `minSdk 29` / `targetSdk 36` in `app/build.gradle.kts` is well above Filament's GLES 3.0 floor. | Full control of Engine/Renderer/View/IBL/bloom/ACES; glTF PBR via gltfio; works on a `TextureView` inside Compose (`AndroidView`) for both turntable and first-person viewmodel. Cost: we own the `UiHelper` lifecycle code (`ui/gl/Stage3D.kt`, 601 lines). |
| **SceneView** | `io.github.sceneview:sceneview:2.3.0` POM (Maven Central): depends on **Filament 1.56.0** (filament-android, gltfio-android, filament-utils-android 1.56.0), ARCore 1.48.0, Kotlin 2.0.21, Compose UI 1.7.8; GitHub release **v2.3.0 published 2025-04-19**. Current latest is **v4.81.0** (2026-12-17) with POM deps Filament **1.77.3**, sceneview-core 4.81.0, Compose BOM 2026.06.01. | Adds SceneView classes + ARCore dependency (only needed for `ARSceneView`); Filament libs still pulled transitively. | Compose-first wrapper around Filament (ModelNode/ViewNode2, camera manipulators, AR placement). Good if we wanted AR scene placement; for a TextureView hero stage + viewmodel it adds an API layer and a second release cadence without replacing Filament. 2.3.0 is ~1.5 years old and on Filament 1.56.0. |
| **Custom GLES / OpenGL ES** | No dependency; GLES 3.0 available since API 18. | ~0 MB native libs. | Would require writing glTF loading, PBR shader, IBL prefiltering (cmgen equivalent), tone mapping, bloom and a first-person viewmodel rig by hand — weeks of work for a worse result than Filament. Not justified. Keeping Compose Canvas/AGSL for 2D backdrops is still the right call for non-3D layers. |

**Why Filament was chosen:** it is the same engine SceneView wraps, but pinned directly so we get a 2026.05 engine (gltfio, KTX1 IBL, bloom, ACES) on 1.56.0+ APIs, without an ARCore/Compose wrapper we don't use (ARCore work lives in ARVR's `ar/**`, not in the UI stage). Version lag is real (1.71.5 vs 1.82.0 latest, 11 minor releases) but there is no blocking issue; upgrade only for a concrete fix and re-test on the phone.

**Current 3D implementation facts** (`app/src/main/java/com/realwar/app/ui/gl/Stage3D.kt`, verified):
- Shared `Engine`, KTX1Loader IBL from `assets/env/studio_ibl.ktx`, `AssetLoader` + `UbershaderProvider`, bloom, ACES, drag-to-spin turntable and first-person viewmodel modes (`WeaponStageView.Mode.TURNTABLE` / `VIEWMODEL`).
- Compose entry points: `WeaponStage3D(assetPath, modifier, initialYaw=158f, initialPitch=-10f, autoSpinDeg=16f, zoom=1f, interactive=true, fov=30.0, onStageReady)` and `WeaponViewmodel3D(assetPath, recoilSignal, aiming, modifier, fov=40.0)` (calls `kick(1f)` per recoil increment, pulls to centre when aiming); `weaponModelAsset(id)` and `weaponAccent(id)` map weapon ids to `models3d/{mk17_pulse,raptor50,hornet9}.glb` and accents.
- Assets: `studio_ibl.ktx` 2,095,444 B (procedurally generated HDRI, prefilters via Filament `cmgen` from the 1.71.5 mac release); GLBs 61,048 / 80,308 / 85,344 B; soft-rendered PNG thumbnails `thumb_mk17.png`, `thumb_raptor.png`, `thumb_hornet.png`, `art_target.png` in `res/drawable-nodpi/`. Image-generation model was unavailable (no balance), so no AI art this pass.

---

## 3. Downloadable model / asset sources

| Source | Status (fetched 2026-12-18) | License / formats | Used? |
|---|---|---|---|
| **Kenney Blaster Kit** — `https://kenney.nl/assets/blaster-kit` | Reachable. Page: "3D Blaster Kit, CC0 License, 40 assets, Animated, Released May 30, 2022, Last update 2.1 July 31, 2025". Local zip `kenney_blaster_kit.zip` **1,724,676 B** (~1.7 MB); unzipped 4.8 MB; `Models/` 4.2 MB containing **40 GLB**, plus FBX/OBJ formats and a Textures folder. | **CC0 1.0**. GLB needs no conversion → ideal for gltfio. | **Yes.** `blaster-g/e/p` recoloured (palette remap, PBR metal/rough, emissive mask) → `mk17_pulse.glb`, `raptor50.glb`, `hornet9.glb`; provenance in `assets/models3d/CREDITS.txt`. |
| **Quaternius** — `https://quaternius.com/` | Reachable. "Animated Guns Pack" page `https://quaternius.com/packs/animatedguns.html`: "Models 6, Animated, Textured, Formats FBX OBJ Blend, License CC0, June 2018" — P90, revolver, pistol, shotgun, sniper rifle. Download button opens Google Drive folder `https://drive.google.com/drive/folders/1ICYTdMXQqhkhrh8Fzjx9D0ozJuONwtC4?usp=sharing`; **not downloaded**, no GLB offered. Other packs listed: Animated Tanks, Animated Mech, Animated Robot, Cyberpunk Game Kit, Downtown City MegaKit, Universal Animation Library 2, Universal Base Characters, Weapons (fantasy). | CC0; FBX/OBJ/Blend → would need Blender → glTF conversion. | No (Kenney GLBs were ready-to-use). Good fallback for animated NPC/weapon variety. |
| **Poly Pizza** — `https://poly.pizza/` | Reachable (200): "Free 3D models for everyone … 10,800+ free models", has API link in footer. Did not exercise downloads/API. | Per-model CC0/CC-BY attribution models (not verified in detail). | No — low-poly library; below our current PBR target for hero weapons (opinion). |
| **Sketchfab API** — `https://api.sketchfab.com/v3/search?type=models&q=rifle&downloadable=true&license=cc0&count=24` | Search works anonymously (200). CC0 + downloadable + "rifle" returned 24 mostly museum scans (e.g. "Special Sniper Rifle VSS Vintorez" by ArmsMuseum, 35,960 faces, 319 likes; "Shotgun" by WirtualneMuzeaMalopolski, 326,272 faces; tiny props by treehero 264–360 faces). `q=blaster&downloadable=true&sort_by=-likeCount` returned loosely matched items (cars, props, characters) mostly CC-BY / CC-BY-NC. Download endpoint needs Sketchfab OAuth login (not exercised). | Mixed CC0 / CC-BY / CC-BY-NC; topology varies wildly. | No. Few game-ready CC0 sci-fi weapons; attribution burden and auth make it a poor fit for a friends-only local app. |
| **Khronos glTF-Sample-Assets** — `https://api.github.com/repos/KhronosGroup/glTF-Sample-Assets/contents/Models` | Reachable: **169 model folders** (`ABeautifulGame`, `AnimatedCube`, `AnisotropyDiscTest`, `ClearCoatCarPaint`, …). Repo docs CC-BY-4.0; README: "see the README.md in each model's directory for detailed license information" (per-model licenses vary). | Test/reference assets, not weapons. | No — useful later to validate Filament material features (clearcoat, transmission, anisotropy) when upgrading. |
| **Poly Haven** — `https://api.polyhaven.com/assets?t=hdris&c=studio` | Reachable: **96 studio HDRIs** (e.g. `blocky_photo_studio`, `blue_photo_studio`, `brown_photostudio_01..07`). Khronos README confirms "Poly Haven offers CC0 … HDRIs, PBR textures, and glTF models". | CC0. | No — we generated an original procedural studio HDRI and prefilted it with `cmgen` (`studio_ibl.ktx`, no third-party licence). Poly Haven is the fallback if a photographic studio look is wanted. |
| **ambientCG** — `https://ambientcg.com/api/v2/full_json?type=HDRI&limit=3&include=downloadData&sort=Popular` | Reachable; returned `NightEnvironmentHDRI011`, `EveningSkyHDRI049B`, `DayEnvironmentHDRI113`. | CC0 (ambientCG standard; not re-verified from response). | No. |
| Filament repo environments | README: `environments/` maps and `textures/` are CC0, usable with `cmgen`. | CC0. | No (listed as an alternative). |

**Gap:** no source fetched this pass offers free, CC0, game-ready, PBR **sci-fi blasters** better than Kenney's kit; Kenney (GLB + CC0) plus our recolour/emissive pass was the right pick. Quaternius is the only verified CC0 source with **animated** guns (FBX, Google Drive).

---

## 4. Optional ML-model note for the other agent (ARVR) — not part of the UI pass

From `docs/LIGHT_WARS_REVERSE_ENGINEERING.md`: Light Wars 8.0.1 ships `assets/vision/yolox_tiny_pp_416_fp16.tflite` (10.1 MB), `yolox_tiny_pp_416_int8.tflite` (5.3 MB), `rtmpose_s_body7.tflite` (10.9 MB, pose) and `room_moge2_android_w8.tflite` (34 MB, monocular geometry/depth), executed through a custom JNI wrapper on LiteRT 2.x with OpenCL/GL GPU acceleration. **No weights were downloaded in this pass.** Public equivalents verified from GitHub/HuggingFace API listings on 2026-12-18:

- **RTMPose (body pose):** `https://github.com/open-mmlab/mmpose` (8,125★, Apache-2.0; trains/exports RTMPose). On-device builds on HuggingFace: `litert-community/RTMPose-s-LiteRT` (LiteRT, keypoint-detection), `mlboydaisuke/RTMPose-s-Body-ExecuTorch`, `qualcomm/RTMPose-Body2d`, `fastforks/rtmpose`. LiteRT builds fit our existing LiteRT detector stack most directly.
- **MoGe-2 (monocular geometry/depth):** `https://github.com/microsoft/MoGe` (3,250★, CVPR'25 Oral; GitHub reports license as "NOASSERTION" — read the repo LICENSE before shipping). HuggingFace: `litert-community/MoGe-2-LiteRT` (LiteRT, depth-estimation), `bonsaiai/moge-2-vitl`, `bonsaiai/moge-2-vits`, `mlboydaisuke/MoGe-2-ViT-S-ExecuTorch`.
- **YOLOX-tiny (detector):** `https://github.com/Megvii-BaseDetection/YOLOX` (10,755★, Apache-2.0; exports ONNX/TensorRT/ncnn/OpenVINO). HuggingFace: `litert-community/yolox-tiny-litert`, `mlboydaisuke/yolox-tiny-litert`, `litert-community/yolox-nano-litert`, `OpenVINO/yolox_s-int8-ov` (yolox_s, not tiny).
- **Caveats:** we already ship `app/src/main/assets/models/yolo26n.tflite`, so YOLOX is a comparison/fallback only. RTMPose/RTMPose-s + MoGe-2 would be new capabilities (hit zones from pose, room depth memory) that need their own accuracy, latency and thermal evaluation on the target phone and ARVR's ownership of `vision/**` / `core/**`; treat this section as a reading list, not a task.

---

## 5. Design synthesis — "Night Ops / Neon Arsenal"

Goal: kill the "flat 2D" feel with **real PBR 3D stages + layered depth + disciplined motion**, while keeping the owner-approved shell (deep-blue night city, Rajdhani bold-italic, bright-green primary CTA, cut-corner cards, flat vector support art). Palette names/values below are the existing `ui/theme/Theme.kt` `Rw` tokens (verified) and stay the single source of truth.

### 5.1 Tokens
- **Surface / depth:** `Void #030916`, `Ink #050F26`, `Ink2 #081A3A`, `Panel #0F2850`, `PanelHigh #173666`, `PanelTop #1E467F`, `Line #2D579A`, `LineSoft #1D3D72`.
- **Action:** `Signal #1FC160` (primary CTA, PLAY/RESUME/FIRE-adjacent confirm), `SignalDeep #129A49`, `Blue #2E67F0` / `BlueDeep #1E48AE` (secondary: JOIN/GUNSMITH/BACK).
- **Data / accents:** `Cyan #6FE3FF` (stat bars, aim, RAPTOR accent), `Amber #FFB13B` (ammo ticks, HORNET accent), `Orange #FF8A2A` (emblem, Team Bravo), `Success #2ED47A` (MK-17 accent), `Danger #FF5C7A` / `Pink #FF6B8B` (low ammo, leave/exit text).
- **Text:** `Text #F4F8FF`, `TextSoft #C9D9F2`, `Muted #93AAD0`, `Dim #6683B3`. White text only on Ink/Panel; accents carry state, never body copy.
- **Type:** Rajdhani (SIL OFL) Bold Italic for display headings/CTA and hero weapon names (uppercase, tight tracking, max 3 display elements per screen); Rajdhani SemiBold/Bold upright for buttons and data; wide-tracked uppercase 11–12sp eyebrow labels for context ("PRIMARY · PULSE CARBINE", "SEASON 01"); tabular bold numerals for ammo, stats, timers, scores. Italic is the signature — don't dilute it with other display faces.

### 5.2 Five depth layers (back to front)
1. **L0 Backdrop:** night-city gradient (`Void → Ink2`), parallax skyline at ≤2dp/px pointer or slow drift, diagonal light beams at 8–16% opacity, bottom vignette into `Void`.
2. **L1 Stage light:** radial accent glow (weapon accent at 20–30% alpha) + faint floor ellipse + floating dust specks behind the 3D model — sells the model as lit, not pasted.
3. **L2 Real 3D:** `WeaponStage3D` (hero turntable, largest contiguous region, model never cropped, never under text) or `WeaponViewmodel3D` (in-match only, bottom-centre). One hero `TextureView` per screen; thumbnails/secondary cards use `thumb_*.png` renders.
4. **L3 Glass panels:** cut-corner cards (`Panel` at 70–85% over L0, 1dp `Line` border, top-edge `PanelTop` highlight at 20%, soft inner shadow) — used for top bar, stat panels, modal sheets, mode card footers.
5. **L4 Chrome:** headings, CTA, labels, chips with a 2–4dp drop shadow + 1px diagonal streak motif. Modals dim the backdrop with `Ink` at 55–65% so the 3D behind reads as depth, not clutter.

### 5.3 3D stage rules
- Home: hero stage for the selected weapon (default MK-17), `autoSpinDeg ≈ 14–18`, drag-to-spin interactive, accent glow follows `weaponAccent(id)`, bottom-left rarity/skin label, green PLAY bottom-right. Armory: same stage inside the stat panel's left column, with the selected card's accent colour feeding L1 and stat bars.
- Entry: stage fades/scales in over 240ms with a one-shot 120° settle spin; on weapon switch, the glow flashes in the new accent and the model swaps behind a 120ms luminance wipe. `initialYaw ≈ 158°`, `pitch ≈ -10°` gives the 3/4 hero pose already used by the thumbs.
- In-match (Solo/AR): `WeaponViewmodel3D` only — recoil via `recoilSignal`, aim pull via `aiming`; no bloom-heavy hero lighting, lower emissive, and a soft shadow plate so the gun separates from bright camera frames. Never place HUD text over the viewmodel silhouette or the centre reticle zone.
- Fallback: if Filament init fails or the view detaches, show the matching `thumb_*.png` art at the same bounds (no layout jump).

### 5.4 Motion & micro-interactions
- Durations 160–260ms, ease-out cubic; staggered list/card entrance ≤40ms per item, never blocking input.
- Press: scale 0.97 + 6% brightness lift; CTA has a slow 2.4s breathing glow (opacity only, no layout); weapon card select = accent underline sweep + haptic tick.
- No infinite motion behind text; pause all stage animation when the screen is not resumed, the pause modal is open, or a modal sheet covers the stage.

### 5.5 Performance & thermal budget
- Hero stages: 24–30 fps target is acceptable for a turntable; viewmodel: ≥30 fps during play (raise only if the device sustains it without thermal throttle).
- Pause rendering when hidden/covered (`onRelease` + visibility checks); **max 1 active 3D `TextureView` per screen**, max 2 app-wide (hero + viewmodel); bloom only on hero stage, no realtime shadows, 1 key light + `studio_ibl.ktx`.
- Thermal governor: at moderate or worse thermal status, drop auto-spin, disable bloom, and fall back to the static PNG thumb if the stage still stresses the device. AR camera + viewmodel is the first place to shed load.
- Memory: `studio_ibl.ktx` ~2.0 MB, three GLBs ~0.06–0.085 MB each; keep gltfio asset instances released on `onRelease`.

### 5.6 HUD readability rules (from §1.2)
- Anchors: pause/back top-left, vertical health far-left, ammo ticks + counter top-right, compass/reticle centre, circular FIRE bottom-right and secondary action bottom-left, viewmodel + weapon slots bottom-centre. Hit/blocked markers hug the reticle; kill feed and respawn banner sit in the top-centre band below the compass.
- Plates: `Ink` at ≥60% alpha, 1dp `Line` border or none, 8–10dp corner cut; numerals Rajdhani Bold tabular ≥24sp; labels uppercase ≥11sp with +0.08em tracking; state colours only on the changed value (low ammo → `Danger`, reload → `Amber`, kill → `Success`).
- Touch targets ≥56dp with visible circular outline + glyph; keep 64dp clear of edge gesture insets in landscape.

### 5.7 Open items for the next pass
- On-device verification of the Filament stages (FPS, heat, first-frame latency, TextureView re-attach after pause) once the phone is back on USB.
- Optional: Season 01 "Night Ops" local theming (named season label on Home/Armory + matching mode-card palette) to mirror the named-season pattern competitors use.
- Optional: consider Filament 1.77+/1.82 only if a concrete rendering bug appears on the device; SceneView is not needed unless AR-placed 3D objects become a requirement.

---

## Appendix — URLs fetched this pass (HTTP 200 unless noted)

- https://play.google.com/store/apps/details?id=com.proxima.dfm (Delta Force listing, en_US)
- https://play.google.com/store/apps/details?id=com.activision.callofduty.shooter (COD Mobile listing)
- https://play.google.com/store/apps/details?id=com.tencent.ig (PUBG Mobile listing)
- https://play.google.com/store/apps/details?id=com.dts.freefireth (Free Fire listing)
- https://play.google.com/store/apps/details?id=com.proximabeta.mf.uamo (Arena Breakout listing)
- https://play.google.com/store/apps/details?id=com.axlebolt.standoff2 (Standoff 2 listing)
- https://play.google.com/store/search?q=valorant%20mobile&c=apps&hl=en_US&gl=US (no Valorant Mobile game result)
- https://www.playdeltaforce.com/en/ and https://www.marvelrivals.com/ (official sites)
- https://interfaceingame.com/ , https://interfaceingame.com/games/ , https://interfaceingame.com/games/?genres=fps , game pages for valorant / apex-legends / overwatch / call-of-duty-modern-warfare / call-of-duty-mobile / the-finals
- https://www.gameuidatabase.com/ — **HTTP 403**, not used
- https://api.github.com/repos/google/filament/releases?per_page=5 and .../releases/tags/v1.71.5 (latest v1.82.0 2026-12-14; v1.71.5 2026-05-27)
- https://raw.githubusercontent.com/google/filament/main/README.md (PBR engine, GLES 3.0+/Vulkan, Maven artifacts, CC0 environments)
- https://repo1.maven.org/maven2/com/google/android/filament/filament-android/maven-metadata.xml and .../gltfio-android/maven-metadata.xml (1.71.5 … 1.82.0; lastUpdated 2026-12-15)
- https://api.github.com/repos/SceneView/sceneview-android/releases/tags/v2.3.0 (published 2025-04-19) and .../tags/v4.81.0 (published 2026-12-17)
- https://repo1.maven.org/maven2/io/github/sceneview/sceneview/2.3.0/sceneview-2.3.0.pom (Filament 1.56.0, ARCore 1.48.0, Kotlin 2.0.21, Compose 1.7.8)
- https://repo1.maven.org/maven2/io/github/sceneview/sceneview/4.81.0/sceneview-4.81.0.pom (Filament 1.77.3, Compose BOM 2026.06.01)
- https://repo1.maven.org/maven2/com/google/android/filament/filament-android/1.71.5/filament-android-1.71.5.aar (5,220,720 B all-ABI AAR)
- https://kenney.nl/assets/blaster-kit (CC0, 40 assets, v2.1 2025-07-31)
- https://quaternius.com/ and https://quaternius.com/packs/animatedguns.html (CC0, 6 animated guns, FBX/OBJ/Blend, drive folder link)
- https://poly.pizza/ (reachable, "10,800+ free models")
- https://api.sketchfab.com/v3/search?type=models&q=rifle&downloadable=true&license=cc0&count=24 and ...q=blaster&downloadable=true&count=12&sort_by=-likeCount
- https://api.github.com/repos/KhronosGroup/glTF-Sample-Assets/contents/Models (169 models) and https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/README.md
- https://api.polyhaven.com/assets?t=hdris&c=studio (96 studio HDRIs)
- https://ambientcg.com/api/v2/full_json?type=HDRI&limit=3&include=downloadData&sort=Popular
- https://api.github.com/repos/microsoft/MoGe , https://api.github.com/repos/open-mmlab/mmpose , https://api.github.com/repos/Megvii-BaseDetection/YOLOX
- https://huggingface.co/api/models?search=rtmpose , ...?search=moge-2 , ...?search=yolox (model metadata only; no weights downloaded)
- Local checks (no build/device commands): `app/build.gradle.kts` (minSdk 29, target 36, Filament 1.71.5 deps), `ui/gl/Stage3D.kt`, `ui/theme/Theme.kt`, Gradle-cache AAR listings, `kenney_blaster/` (40 GLB, 4.2 MB Models dir), `assets/models3d/*` + `CREDITS.txt`, `assets/env/studio_ibl.ktx`.
