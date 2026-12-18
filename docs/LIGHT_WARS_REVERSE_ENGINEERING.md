# Light Wars AR 8.0.1 — reverse-engineering notes (reference only)

Target: `com.lasertag.lightwars` v8.0.1 (versionCode 67), installed on the owner's OnePlus CPH2585 (Android 16 / API 36), pulled to `reverse-engineering/lightwars/apk/` on 2026-12-18.

Tools used: **REA** (`morluto/rea`, via `npx rea-agents@latest`), JADX headless MCP 0.8.0 (SHA-256 verified), apktool 3.0.3 through REA, UnityPy 1.25.4, adb screenshots while running the game on the owner's phone.

## Artifact facts

| Item | Finding |
|---|---|
| APK set | `base.apk` 93 MB, `split_config.arm64_v8a.apk` 41 MB, `split_UnityDataAssetPack.apk` 308 MB |
| Engine | Unity (IL2CPP), native `libil2cpp.so` 83 MB + `libunity.so`; `UnityARCore`, `libarpresto_api.so` (ARCore C API bridge) |
| Runtime evidence | REA `inspect-android-package` (permissions/components), `decode-android-resources` (836 decoded files), `inspect-android-class` (`com.lasertag.lightwars.LwCompiledModel`), `inspect-il2cpp-metadata` (blocked: metadata/global-metadata.dat is encrypted/obfuscated, magic not `0xFAB11BAF`; most MonoBehaviours in the data pack are also encrypted) |
| Min/target SDK | 34 / 36 |
| Permissions | CAMERA, VIBRATE, POST_NOTIFICATIONS, FINE/COARSE location, INTERNET, ACCESS_NETWORK_STATE, **UWB_RANGING, RANGING**, BILLING, WAKE_LOCK, AD_ID/AD SERVICES, FCM |
| Services/libs | Firebase (App, Messaging, Firestore, AppCheck, Crashlytics), Rejourney telemetry, Unity Ads, Google Play Billing, Unity IAP, UWP/ranging backend |
| Vision assets (base.apk `assets/vision/`) | `yolox_tiny_pp_416_fp16.tflite` 10.1 MB, `yolox_tiny_pp_416_int8.tflite` 5.3 MB, `rtmpose_s_body7.tflite` 10.9 MB (pose), `room_moge2_android_w8.tflite` 34 MB (monocular geometry/depth) |
| Custom native | `liblwroomdepthmemory.so` exports JNI `LwCompiledModel_openNative/runNative/runPreparedNative/packRgbaNative/closeNative`; links LiteRT 2.x (`libLiteRt.so`, `libLiteRtClGlAccelerator.so`, `liblitert_jni.so`) |

### What Light Wars runs in the hit/camera path (concepts)

- ARCore session + Depth via UnityARCore / arpresto; a custom JNI wrapper (`LwCompiledModel`) runs LiteRT models with OpenCL/GL GPU acceleration and packs RGBA input for them.
- Person detection: YOLOX-tiny 416 (FP16/INT8), not YOLO26n as we chose; pose model RTMPose-S (body 7 keypoints) for hit zones; MoGe-2 W8 model for room/depth memory. This is evidence that a detector + pose + depth stack is the direction the original product converged on; our spec's choice of YOLO26n + optional segmentation/pose + ARCore Depth is a leaner version of the same idea.
- Online live-service: guest accounts, cloud profile, store/skins, Shaka Pass (battle pass), soft currency (L), Firebase, leaderboards, UWB/ranging. Our app intentionally stays local-only/friends-only and has none of that.

## Game look & flow (captured from the live app on the owner's phone)

Screens saved in `reverse-engineering/lightwars/screens/` (`lw_home*.png`, `lw_armory.png`, `lw_standings.png`, `lw_store.png`, `lw_settings.png`, `lw_solo3.png`, `lw_pause.png`, `lw_after_solo.png`, `lw_after_leave.png`).

- **Orientation:** landscape (2376×1080 framebuffer). Entire UI is landscape.
- **Home:** deep-blue night city skyline background with translucent diagonal light beams and a thin parallel-line diagonal motif top-right. Top bar: orange hexagonal chevron logo (left); tabs HOME / ARMORY / STANDINGS / STORE; currency pill ("L 142 +"); gear icon. Centre-left: large italic bold weapon name "VIPER" and a 3D weapon render; right: Shaka Pass emblem ("TIER 2"); bottom-left: paint icon + rarity "UNCOMMON" + skin "FACTORY"; bottom-right: large bright-green cut-corner **PLAY** button; small "9+" crate icon beside it.
- **Choose Mode:** header "CHOOSE MODE" with back tile; three large slightly skewed illustrated cards: **SOLO** (orange sunset, quadcopter drone), **FREE FOR ALL** (pink sunset, crossed shotguns), **TEAMS** (purple lightning, two stylised wolf/fox crests) with green **CREATE ROOM** and dark-blue **JOIN ROOM** buttons.
- **Safety modal:** "CHECK YOUR SURROUNDINGS" with four clear-space/permission/awareness/seizure bullets, blue BACK and green I AGREE.
- **Armory:** weapon render centre-left, top-right stat panel with cyan segmented bars (DAMAGE 25, FIRE RATE 306 RPM, MAG 17, RELOAD 1.78 S, AIM 0.15 S); category tabs PRIMARY (green active) / SECONDARY / FIELD KIT; weapon cards bottom with green/blue rarity gradients, check/lock icons, name + rarity; TRY and blue GUNSMITH buttons.
- **Standings:** SOLO / SQUADS toggle, "BEST WAVE / TOP 50", FIND ME / REFRESH, blue list rows with rank, weapon thumbnail, player name, country flag, score (W200).
- **Settings:** left vertical category rail (ACCOUNT active, GAME, ALERTS, PRIVACY, HELP); right panels (username, session guest profile, link Google/Apple); version/SEASON in header; green primary, blue-grey secondary, cut-corner tiles.
- **Gameplay HUD (Solo):** black/AR camera; circular outline **pause** top-left; vertical **health** bar on far left with number 500; first-person **weapon + gloved hand** centred at bottom; top-right **ammo counter "17 / 17"** with vertical segmented tick column and red low-ammo marker; bottom-left circular outline **AIM** button; bottom-right circular outline **FIRE** button; centre message when the room is too dark ("MORE LIGHT NEEDED — Turn on a light or face a brighter area. Equip a flashlight for dark rooms.").
- **Pause:** large navy cut-corner panel: left "SOLO / PAUSED", "NEXT BONUS · WAVE 3", green **RESUME**, blue **BANK & EXIT** (pink text); right options RECENTER GRIP, RESET TRACKING, SOUND toggle, FLICK TO RELOAD toggle. Secondary confirm modal "END THIS RUN?" with green STAY and blue LEAVE.
- **Visual system:** navy/royal-blue palette; bright green primary buttons, vivid blue secondary buttons, pink accent text, orange logo, cyan stats; Rajdhani (SIL OFL) font in bold with synthetic italic for headings/buttons; cut/trapezoid corners on cards and buttons; uppercase labels; diagonal slashes/streaks; flat, high-contrast illustrated cards.

## What we borrow for Real War (concepts/look, original implementation and art)

1. Landscape layout and the "home hero": blue city backdrop + diagonal beams, top tab bar (HOME / ARMORY / STANDINGS / GUIDE + gear), big weapon showcase, Shaka-Pass-like slot replaced by our own **Veto Systems** badge, bottom-left rarity/loadout label, bottom-right green **PLAY** button.
2. **Choose Mode** with three skewed art cards: SOLO training, FREE FOR ALL and TEAMS; TEAMS card offers CREATE ROOM / JOIN ROOM and launches our UDP/Nearby AR lobby; FFA and Teams map onto our `GameMode`.
3. **Armory** with original weapons (MK-17 PULSE, RAPTOR-50, HORNET-9) and real stat differences wired into `GameRules` (damage, cooldown, magazine, reload), plus an original Field Kit tab exposing our actual veto modules (person detector, depth veto, thermal governor, clock sync).
4. **Standings** repurposed as a local-only leaderboard of best Solo runs stored on-device (no online accounts/telemetry).
5. **Safety modal** before first deployment; **pause menu** with green RESUME / blue leave, sound/haptics toggles, calibration reset; "END THIS RUN?" confirm.
6. **Landscape HUD**: circular pause, vertical health bar, bottom-centre original vector weapon, ammo ticks top-right (mag + reload), circular FIRE (and AIM/reticle), hit/blocked markers, kill feed, respawn banner, end-of-round modal.
7. **Settings/Guide/Network Lab/Device Check** restyled with the same navy/green/blue system and reachable from the top bar / home shortcuts.

## What we do NOT copy

- No Light Wars art, logos, wolf crests, weapon renders, music/SFX, fonts files, models, code, or data. All new art is original vector/Canvas work plus Unsplash-licensed city photography; Rajdhani is fetched directly from Google Fonts under SIL OFL.
- No store, purchases, currencies, battle pass, ads, analytics, Firebase, accounts, cloud sync, UWB, or online leaderboards. Real War stays local-only, friends-only.
- Our hit identity/validation remains our own advanced design (shared poses create hits; person detector + depth only veto), which is the stated advancement over Light Wars' behaviour.
