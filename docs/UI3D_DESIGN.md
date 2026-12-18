> **Superseded (UI v3 — "Ember Carbon", 2026-12-18 evening):** the navy/bright-green "Night Ops" look described below was replaced after owner feedback (too clustered; wanted a different famous-game-inspired theme). See **`docs/UI_V3_DESIGN.md`** for the shipped minimal Ember Carbon system (carbon + bone + one ember accent, Barlow Condensed, declutter per screen) and `docs/UI_V3_SPEC.md` + `docs/UI_V3_RESEARCH.md`. The Filament 3D pipeline (`ui/gl/Stage3D.kt`, GLB/HDRI assets) still underpins v3; only palette/lighting/staging changed.

# UI-3D overhaul — "Night Ops / Neon Arsenal" (design + engineering notes)

Goal (owner): the Light-Wars-style UI was clean but flat and 2D. Make it a current, 3D-native
mobile-shooter lobby/HUD using real-time PBR, downloadable models, and a popular game-design theme,
while keeping every existing gameplay hook and the local-only / friends-only privacy stance.

Research evidence, sources and asset survey: [`docs/UI3D_RESEARCH.md`](UI3D_RESEARCH.md).

## Theme

"Night Ops / Neon Arsenal" — the 2025-26 shooter lobby grammar (Delta Force / COD Mobile / Arena
Breakout store frames, see research doc): one rim-lit PBR hero object on a dark plate, translucent
glass cut-corner panels, condensed bold-italic display type + tracked mono eyebrows, accent colour
reserved for state and the single primary CTA, corner-bracketed viewfinder chrome, tactile press /
sweep / stagger motion, hologram HUD glyphs in game.

## What is now 3D / new (all original or CC0)

| Area | Before | Now |
|---|---|---|
| 3D engine | none (Canvas vectors) | **Google Filament 1.71.5** (`filament-android`, `gltfio-android`, `filament-utils-android`; Apache-2.0) |
| Weapon art | flat `WeaponArt` silhouette | 3 bundled PBR GLBs recoloured from Kenney Blaster Kit (CC0): `mk17_pulse.glb`, `raptor50.glb`, `hornet9.glb` — palette remap to gunmetal + brand accent, emissive mask texture, metallic/roughness, KHR_materials_emissive_strength |
| Lighting | — | Original procedural studio HDRI (`tools/ui3d/make_hdr.py`: navy dome, cool overhead strip, cyan/amber softboxes, neon kickers, sparkle hotspots) → pre-filtered with Filament `cmgen` into `assets/env/studio_ibl.ktx` (KTX1 IBL, 2.0 MB); 4 directional lights (key/fill/warm rim/top) |
| Home hero | static vector gun | live turntable stage (`WeaponStage3D`): auto-spin, drag-to-spin with fling inertia, tap pulse, accent-coloured holographic pedestal, spotlight glow, loading indicator, fade-in on first frame |
| Armory | flat vector gun + static cards | live 3D showcase (drag/tap) with pedestal; animated segmented stat bars; 3D-rendered thumbnails in weapon cards; FIELD KIT module cards |
| Choose Mode | flat Canvas illustrations | layered vector scenes + 3D-rendered subjects: PBR target (`art_target.png`), crossed PBR RAPTOR/HORNET, crystal crests; stagger-in, framed glass cards, sweep buttons |
| Solo Training | 2D vector gun, flat arena | **real-time 3D first-person viewmodel** (Filament, transparent `TextureView` over the HUD) with spring recoil on every shot, idle bob/sway, AIM pull-in; depth-layered arena (aurora, 2-layer skyline, horizon bloom, pulsing perspective grid, side light pillars, dust, animated scanlines in hologram bots with lock brackets); glass HUD pods (HP, timer, ammo, kill feed), circular glass AIM/FIRE, pause & end-of-run glass sheets |
| AR lobby / match HUD | vector gun | 3D-rendered thumb in lobby; live 3D viewmodel in match HUD with recoil from `firePulseAtMs`; glass scoreboard/health pods |
| Backdrop (all screens) | static photo + beams | slow drift/zoom photo, swaying beams, rising motes, holo floor grid, vignette; animated tab indicator, glass header with quick icons (Network Lab, Device Check, Settings) |
| Shared chrome | flat buttons/panels | gradient+gloss+sweep `LwButton`, glass `GlassPanel` + corner brackets + scan shine, `StatSegments`, `TechChip`, `PulseDot`, `MicroLabel` (JetBrains Mono), restyled `RwTopBar`/`Panel`/`PrimaryButton`/`SecondaryButton`/`StatTile` so Settings, Field Manual, Network Lab, Device Check inherit the system |

## Architecture

- `app/src/main/java/com/realwar/app/ui/gl/Stage3D.kt`
  - `StageCore` — process-wide `Engine` (created on first stage), shared KTX1 IBL (`studio_ibl.ktx`), `UbershaderProvider`, `AssetLoader`, `ResourceLoader`, cached GLB bytes.
  - `WeaponStageView` (`TextureView`, non-opaque) — owns SwapChain/Scene/View/Camera/Renderer, `UiHelper` + `DisplayHelper`, Choreographer loop capped at ~60 fps (14.5 ms), transparent clear, ACES + FXAA + subtle bloom. Two modes:
    - `TURNTABLE`: orbits the camera around the model bounding sphere (fit via the narrower FOV half-angle), drag → yaw/pitch + fling, tap → pulse + spin kick, gentle idle pitch return.
    - `VIEWMODEL`: fixed first-person camera behind/left/above the rear of the weapon, spring-damper recoil (`kick`), bob/sway, `setAiming` pulls the gun toward centre.
  - Compose API: `WeaponStage3D(...)` (hero/armory), `WeaponViewmodel3D(assetPath, recoilSignal, aiming, modifier, fov)` (solo + AR HUD), `weaponModelAsset(id)`, `weaponAccent(id)`.
  - Rendering only; never touches ARCore/camera/GL renderer in `ar/**`.
- `ui/components/Premium.kt` — `HoloPedestal`, `GlassPanel`, `ScanShine`, `WeaponThumb`, `StatSegments`, `CornerBrackets`, `Modifier.staggerIn`, `TechChip`, `SlashDivider`, `StageLoadingIndicator`, `PulseDot`, `MicroLabel`.
- `ui/theme/Theme.kt` — added Night Ops tokens (`Void`, `Deep`, `Steel`, `Glass`, `Ice`, `Gold`, `Violet`, `Magenta`, `Silver`), `MonoTech`/`MicroTech` (JetBrains Mono).
- `ui/screens/HomeLightWars.kt`, `ChooseModeScreen.kt`, `SoloGameScreen.kt`, `ArScreen.kt`, `ui/components/{LightComponents,Components}.kt` — redesigned.
- Unchanged hooks: `LightHomeShell`/`SoloGameScreen`/`ArScreen` signatures, `AppGraph`, `AppSettings`, `Weapons`, controllers, `LwButton`/`LwSquareButton`/`BrandMark`/`ModeArt`/`WeaponArt` (kept for compatibility), `assets/models/yolo26n.tflite` untouched (3D models live under `assets/models3d/`).

## Assets & licences

- `assets/models3d/*.glb` — derived from Kenney Blaster Kit v2.1 (CC0), see `assets/models3d/CREDITS.txt`.
- `assets/env/studio_ibl.ktx` — generated from our own procedural HDRI (no third-party licence).
- `res/drawable-nodpi/thumb_{mk17,raptor,hornet}.png`, `art_target.png` — software-rendered from the same GLBs/target model by `tools/ui3d/softrender.py`.
- Pipeline & tunables: `tools/ui3d/README.md`.

## Size / performance

- Release APK 81 MB (was 73 MB; +8 MB net). Filament adds ~6.65 MB raw native per ABI, so `ndk.abiFilters` is limited to `arm64-v8a` (phones; ARCore is 64-bit) + `x86_64` (emulator) — dropped 32-bit copies.
- Stage loop caps at ~60 fps and stops when the view is hidden/detached; one Engine shared across all stages; GLBs are 61–85 KB each; thumbnails are static PNGs for card rows/ranking.
- Untested on physical hardware in this pass: the phone (`3bea****`) was unplugged from USB around 21:08 and never came back during the UI session. See verification matrix below.

## Verification (this session)

| Check | Result |
|---|---|
| `:app:compileDebugKotlin`, `:app:assembleDebug`, `:app:assembleRelease` (signed), `:core:test`, `:app:testDebugUnitTest` | **pass** (21:30) |
| Release APK install + launch on emulator (`until_test`, arm64-v8a, API 36, SwiftShader GLES) | **pass** — Home renders live PBR MK-17 via Filament, 0 crash |
| Home hero (MK-17 & RAPTOR-50) 3D stage, pedestal accent swap, gradient title, Veto Core, glass log tile, PLAY | **pass on emulator** — `docs/screens/ui3d_home_raptor_emulator.png` |
| Armory 3D stage, animated stat bars, TRY/EQUIPPED, thumbs, FIELD KIT | **pass on emulator** — `docs/screens/ui3d_armory_emulator.png` |
| Choose Mode (SOLO/FFA/TEAMS) + Safety modal | **pass on emulator** — `ui3d_choose_mode_emulator.png`, `ui3d_safety_emulator.png` |
| Solo Training HUD + 3D viewmodel + pause sheet + firing/ammo/cooldown | **pass on emulator** — `ui3d_solo_viewmodel_emulator.png`, `ui3d_pause_emulator.png` (shots fired, ammo 17→15, cooldown ring, lock brackets, bots) |
| Rankings empty state, Guide, Settings, Network Lab, Device Check render with new chrome | **pass on emulator** (Rankings/Guide/Settings viewed) |
| Drag-to-spin fling + tap pulse on stage | **pass on emulator** (touch event spin observed) |
| Physical phone (CPH2585) smoke + FPS/thermal telemetry | **not run — phone disconnected** (USB gone 21:08; ARVR notified; `adb devices` only `emulator-5554`) |
| AR lobby / AR match HUD on ARCore hardware | **not run** (unchanged code paths + new viewmodel; needs phone/posters) |

## Known limits / next tweaks

- Emulator uses SwiftShader (software GLES): frame rate numbers there are not meaningful; check FPS/thermal on the real phone, and if a device is slow, `StageCore`/`WeaponStageView` can drop to lower bloom/`View` settings or show `WeaponThumb` instead (`stageReady` pattern already fades from loading indicator).
- `WeaponViewmodel3D` camera constants sit in `WeaponStageView.applyCamera()` — tuned on the 2400×1080 emulator viewport; may want ±5% on the 2376×1080 phone.
- The blaster palette is brighter/more mint than the original dark gunmetal preview because emissive mask adds glow — tune `process_glb.py` (`build_palette` value ranges, emissive strength) and re-run pipeline if a darker stealth skin is wanted.
- Filament 1.71.5 is used deliberately for stability; latest is 1.82.0 (2026-12-14) if an upgrade is ever justified.
