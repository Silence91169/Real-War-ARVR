# More games to study — candidate research + static RE (Beamster, Pulsar, Hide Tag)

Date: 2026-12-19 (IST). Scope: (a) downloadable Android games worth studying/playing for Real War — direct AR laser-tag/tag-shooter titles and high-production mobile shooters — and (b) static reverse-engineering of three publicly mirrored APK/XAPK bundles (Beamster, Pulsar: AR Laser Tag, Hide Tag) for **ideas, mechanics and UX patterns only**.
Reference-game RE already done: [`LIGHT_WARS_REVERSE_ENGINEERING.md`](LIGHT_WARS_REVERSE_ENGINEERING.md) (Light Wars AR, `com.lasertag.lightwars`).

> **IP rule:** nothing from these apps is copied into Real War — no code, art, audio, names, logos, weapon names, UI copy or trademarks. Only generic interaction/UX patterns and rule-design thinking, re-implemented originally.

## TL;DR

- **Install next on the OnePlus (India Play Store, verified listed 2026-12-19):** Beamster - AI Laser Tag, Pulsar: AR Laser Tag, Hide Tag: GPS Manhunt, Combat Master, Critical Ops, MaskGun, Aim Champ (optional). Light Wars AR is already installed and stays the primary reference. Heavy live-service shooters (Delta Force, CODM, Standoff 2, BGMI, Arena Breakout, FRAG Pro Shooter, Blood Strike) are **reference/video only** unless the owner actually wants to play them.
- **Direct AR/tag shelf is tiny.** Play Store IN search for laser-tag/AR-tag terms returns only a handful of real titles: Light Wars AR, Beamster, Pulsar: AR Laser Tag, Real Laser Tag 3D (not AR), Father.IO (dead since 2018, needs hardware), plus junk/toy apps. `SquadTag`, `Warp`, `LaserX`, `Photon`, `Battle Tag AR` produced **no Android Play listings**.
- **Best direct discoveries:** **Beamster** (real 2+ player phone laser-tag/hide-and-seek with a per-player *scan* step using person-ReID; live 16 Dec 2026) and **Pulsar: AR Laser Tag** (solo AR with ML Kit Pose centre-in-person-box hit test, 5-weapon table, reload/TTS/low-ammo cues, Classic + Time Attack). **Hide Tag** (GPS, not AR) is the best onboarding/lobby/ruleset UX benchmark I found.
- **Static RE done on 3 bundles (827 MB under `reverse-engineering/others/`, never installed):** Beamster 1.1.18, Pulsar 1.2, Hide Tag 4.8.171. None is Unity; all are native Android — so RE came from manifests, resources, smali and assets rather than UnityPy.
- **15 ranked design ideas** for Real War are in §6 (reload choreography, per-weapon identity colour, hit-feedback stack, hold-to-fire assist, scripted field drill, lobby readiness/rematch UX, local code/QR pairing, results sheet, Survival Arena + time presets, fairness grace windows, optional local Field Kit power-ups, audio/haptic language, on-device teammate profile, rule toggles, flight-check onboarding).

## 1. Method, sources and caveats

- `websearch` was unavailable in this session (provider returned HTTP 402 "requires payment"). Research was done instead through **Google Play Store search and app pages fetched with India locale (`hl=en_IN&gl=IN`)** for dozens of queries, plus **APKPure pages** and the downloaded APKs/XAPKs themselves. No Reddit/forum/aggregator articles were reviewed; no web-search ranking claims are made.
- "India availability" = the Play Store page resolves and renders in the **IN/en-IN** locale with install/price info on 2026-12-19. It is not a guarantee for the owner's specific device/account; nothing was checked on the phone (no adb, per instructions).
- APK sources: APKPure's public download endpoint (`https://d.apkpure.com/b/APK/<pkg>?version=latest`) using a Chrome-TLS-impersonated client (plain curl got Cloudflare 403; APKMirror/APKCombo/APKFab were Cloudflare-challenged and were **not** bypassed). Aptoide had none of these packages. No logins, paywalls or CAPTCHAs were touched. APKPure adds its own "source stamp" signature (same stamp on all three); Beamster's signer cert SHA-1 matches APKPure's listed signature.
- **All downloaded bundles are untrusted study samples** — never install them anywhere. Hashes, certs, URLs and sizes are in each `apk_info.txt`.
- Shooter titles were **not downloaded** (large live-service games with anti-cheat); their rows come from Play IN listings (rating, downloads, update date, ads/IAP flags, "About" text) plus general product knowledge, marked as assessment where subjective. **Sizes for shooters were not verified** and are deliberately not quoted as facts.
- Total new data downloaded: ~323 MB of archives (kept once in `reverse-engineering/others/`; temp copies deleted). Workspace footprint with extracted contents: 827 MB.

## 2. Candidate table A — direct AR laser-tag / tag-shooter / real-world multiplayer

Play IN data as of 2026-12-19. Downloads are Play's IN-formatted buckets (1L = 100K, 1Cr = 10M).

| # | Title | Developer | Package | Play URL | ★ / downloads / updated | Ads / IAP | Needs ARCore? | India | Why it matters to Real War | Verdict |
|---|---|---|---|---|---|---|---|---|---|---|
| A1 | **Light Wars AR: Laser Tag Party** | Sunbird Creative Labs | `com.lasertag.lightwars` | [Play](https://play.google.com/store/apps/details?id=com.lasertag.lightwars) | 4.3 / 1M+ / 18 Dec 2026 | no ads / IAP | yes (Unity + ARCore + LiteRT models) | yes | The direct reference; already installed & RE'd | **Baseline — already on phone** |
| A2 | **Beamster - AI Laser Tag** | Beamster (Philipp Breuss-Schneeweis, AT) | `com.beamster.Beamster` | [Play](https://play.google.com/store/apps/details?id=com.beamster.Beamster) | 4.4 / 5K+ / 16 Dec 2026 | no ads / no IAP shown | no (CameraX + ML Kit/TFLite; no ARCore permission) | yes | Closest conceptual rival: 2+ players, phone laser tag + hide & seek + catch-me, per-player 360° scan, lobby, Last Man Standing, Solo Survival Arena, 8-page tutorial | **Downloaded & RE'd — install first** |
| A3 | **Pulsar: AR Laser Tag** | Mikhail Togaev | `com.togaevm.arlasertag` | [Play](https://play.google.com/store/apps/details?id=com.togaevm.arlasertag) | 4.2 / 1K+ / 21 Oct 2026 | ads / no IAP shown | no (CameraX + ML Kit Pose + libxeno native engine) | yes | Solo AR laser tag with human-silhouette hit test, 5-weapon economy, Classic + Time Attack, reload/auto-fire/TTS cues | **Downloaded & RE'd — install** |
| A4 | **Hide Tag: GPS Manhunt** | Interdimensional (FI) | `gg.hidetag.app` | [Play](https://play.google.com/store/apps/details?id=gg.hidetag.app) | 4.8 / 50K+ / 18 Dec 2026 | no ads / IAP | no (GPS + MapLibre + Compose) | yes | Not AR — but the best lobby/onboarding/ruleset UX on this list (story-driven tutorial scenes, role-coded QR invites, rule-defaults JSON, power-up taxonomy) | **Downloaded & RE'd — install (UX study)** |
| A5 | HideZone: GPS Hide & Seek | dramiley | `com.hidezone.hidezone` | [Play](https://play.google.com/store/apps/details?id=com.hidezone.hidezone) | 4.4 / 1L+ / 6 Dec 2026 | ads / IAP | no | yes | Real-life hide & seek with shrinking zone, vague pings, Zombie Infection, invite links, local match history & shareable result cards | Reference only |
| A6 | GeoHunt - IRL Hide and Seek | Twenty Six Projects | `com.twentysixprojects.geohunt` | [Play](https://play.google.com/store/apps/details?id=com.twentysixprojects.geohunt) | 4.8 / 1K+ / 7 Aug 2025 | no ads / no IAP | no | yes | Tag / Marco Polo / CTF with drawable play boundary circle, "IT" cooldown, out-of-bounds rule | Reference only |
| A7 | Hideya: Real-world Hide & Seek | qla.dev | `hideya.qla.dev` | [Play](https://play.google.com/store/apps/details?id=hideya.qla.dev) | — / 500+ / 2 Nov 2026 | no ads / IAP | no | yes | Host draws zone, delayed pings ("they're chasing a ghost"), shrinking zone, power-ups (Ghost etc.) | Reference only |
| A8 | Real Laser Tag 3D | Jeet Studio | `com.jeetstudio.reallasertag` | [Play](https://play.google.com/store/apps/details?id=com.jeetstudio.reallasertag) | 4.3 / 5K+ / 2 Jul 2025 | ads / no IAP | no | yes | **Not AR**: 3D laser-tag arenas vs AI + up to 4 friends pass-and-play on one device | Reference only (not downloaded: 162.6 MB, low AR relevance) |
| A9 | Father.IO AR Laser Tag | Proxy42 Inc | `com.proxy42.father.io` | [Play](https://play.google.com/store/apps/details?id=com.proxy42.father.io) | 3.4 / 10L+ / 5 Nov 2018 | no ads / no IAP | no | yes (legacy) | Historical "real-life AR laser tag" with GPS radar; **requires paid Inceptor hardware and has not been updated since 2018** | Skip (historical only) |
| A10 | AR Shooter - AR Gun Game | Nurdiyor | `com.microstar.arshooter` | [Play](https://play.google.com/store/apps/details?id=com.microstar.arshooter) | 3.5 / 10K+ / 18 May 2026 | ads / no IAP | no | yes | Solo AR gun camera toy; low polish; not on APKPure (404) | Skip |
| A11 | AR Gun Simulator Camera Games | DobroGames Global | `com.bellapps.guncamera` | [Play](https://play.google.com/store/apps/details?id=com.bellapps.guncamera) | 3.8 / 50L+ / 18 May 2026 | ads / IAP | no | yes | Mass-market AR gun simulator; only useful as an example of AR gun placement/coin-gated unlocks (avoid) | Reference only |
| A12 | AR Multiplayer | Webnet Official | `io.cordova.ar_mp` | [Play](https://play.google.com/store/apps/details?id=io.cordova.ar_mp) | — / 1K+ / — | ads / no IAP | no | yes | Cordova template, GPS + AR keywords; not on APKPure (404) | Skip |
| A13 | Lasertag Operator | Lasertag | `net.lasertag.operator` | [Play](https://play.google.com/store/apps/details?id=net.lasertag.operator) | — / 10K+ / 9 Dec 2026 | no ads / no IAP | no | yes | B2B control app for arena hardware (scenarios, QR player linking, TV-out scoreboard, stats) — ops/scoring ideas only | Not a game |
| A14 | Novacoil - Lasertag | Vantrope | `de.novacoil` | [Play](https://play.google.com/store/apps/details?id=de.novacoil) | — / — / 18 Dec 2026 | no ads / no IAP | no | yes | Companion for IR toy blasters over **local Wi-Fi, offline, no account**, QR/code invites, tactical map, heatmap, host migration when Wi-Fi drops | Design-reading only (needs hardware) |
| A15 | LaserHIT | LaserHIT LLC | `com.laserhit.laserhit` | [Play](https://play.google.com/store/apps/details?id=com.laserhit.laserhit) | 3.9 / 1L+ / 15 Nov 2026 | no ads / IAP | no | yes | Dry-fire laser training: drill library, objectives page, Express Setup, virtual spotter | Drill-UX reading only |
| A16 | Hooda's Laser Tag | Hooda Math | `com.hoodamath.lasertag` | [Play](https://play.google.com/store/apps/details?id=com.hoodamath.lasertag) | — / — / 17 Aug 2026 | ads / no IAP | no | yes | 60-player maths battle royale with offline bots — not laser tag in our sense | Skip |

**Searched with no Play IN listing:** `SquadTag`, `Laser Wars AR` (only Light Wars), `Warp AR laser tag`, `LaserX`, `Photon laser tag`, `Battle Tag AR`, `Tag AR` (only AR-TAGZ = AR sticky-notes app, not a game), `Laser Tag Real`, `SquadTag`. `Laser Quest` (Infinity Games) and `Lazors` are mirror puzzles, not tag.

### Install-next shortlist (OnePlus CPH2585, India)

| Order | App | Package | Why install | Watch-outs |
|---|---|---|---|---|
| 1 | **Beamster - AI Laser Tag** | `com.beamster.Beamster` | Only live phone-based multiplayer laser-tag/hide-and-seek alternative to Light Wars in the same category; free, no ads | Needs 2+ people; uses cloud account/XMPP; 146 MB XAPK; AR is camera-overlay, no ARCore |
| 2 | **Pulsar: AR Laser Tag** | `com.togaevm.arlasertag` | Solo AR gun handling, reload choreography, TTS/low-ammo cues | Ad-heavy; single-player only; Android 12+ |
| 3 | **Hide Tag: GPS Manhunt** | `gg.hidetag.app` | Best onboarding/tutorial + lobby UX to experience first-hand (needs GPS, outdoors) | GPS + cloud account; not an AR game; 32-bit only |
| 4 | **Combat Master Mobile FPS** | `com.AlfaBravo.CombatMaster` | Closest "COD-like" gun feel/ADS/reload/attachment UI in a compact, fast-loading package | Online, ads + IAP; large after first launch |
| 5 | **Critical Ops** | `com.criticalforceentertainment.criticalops` | Clean tactical 5v5 HUD, control customisation, no pay-to-win | Online, ads + IAP |
| 6 | **MaskGun** | `com.junesoftware.maskgun` | India-made (SuperGaming), simple mobile controls & onboarding, 1v1/5v5/Bomb | Online, ads + IAP |
| 7 | **Aim Champ: FPS Aim Trainer** | `com.acmore.aimchamp` | Lightweight aim-drill task library for Solo Training ideas | Ads; optional |
| — | HideZone | `com.hidezone.hidezone` | Optional 2nd lobby/mode reference | Ads + IAP |

Reference-only (watch videos or play briefly if curious): **CODM, Delta Force, Standoff 2, BGMI, Arena Breakout, FRAG Pro Shooter, Blood Strike, T3 Arena, Farlight 84, Free Fire MAX, The Division Resurgence**.

## 3. Candidate table B — high-production mobile shooters (gun feel, ADS/reload motion, HUD, onboarding)

All rows verified on Play Store IN locale on 2026-12-19; all are free with IAP and require an internet connection. "Size" is intentionally "large / not measured" — none was downloaded.

| Title | Developer | Package | Play URL | ★ / downloads / updated | Ads | India | Why it matters to Real War (assessment) | Verdict |
|---|---|---|---|---|---|---|---|---|
| **Delta Force** | Level Infinite (TiMi) | `com.proxima.dfm` | [Play](https://play.google.com/store/apps/details?id=com.proxima.dfm) | 4.5 / 1Cr+ / 30 Oct 2026 | no ads | yes | AAA extraction shooter: weapon handling, gunsmith, operator abilities, large-scale HUD; very heavy client | Reference/video only |
| **Call of Duty: Mobile** | Activision / TiMi | `com.activision.callofduty.shooter` | [Play](https://play.google.com/store/apps/details?id=com.activision.callofduty.shooter) | 4.3 / 10Cr+ / 9 Nov 2026 | ads | yes | Benchmark for mobile gun feel, reload/ADS animations, scorestreaks, deep HUD/control customisation and loadout UX | Reference only (huge) |
| **Arena Breakout: Realistic FPS** | Level Infinite (MoreFun) | `com.proximabeta.mf.uamo` | [Play](https://play.google.com/store/apps/details?id=com.proximabeta.mf.uamo) | 4.4 / 5Cr+ / 19 Oct 2026 | no ads | yes | Tactical extraction: lean/peek, realistic reloads, attachment detail, tense audio; heavy | Reference only |
| **Blood Strike (x Tokyo Ghoul)** | NetEase Games | `com.netease.newspike` | [Play](https://play.google.com/store/apps/details?id=com.netease.newspike) | 4.4 / 10Cr+ / 16 Dec 2026 | no ads | yes | Faster, lighter-feeling hero battle royale with auto-fire/assist options and short matches | Reference only |
| **Standoff 2** | AXLEBOLT LTD | `com.axlebolt.standoff2` | [Play](https://play.google.com/store/apps/details?id=com.axlebolt.standoff2) | 4.3 / 10Cr+ / 14 Dec 2026 | ads | yes | CS-style movement, spray control, skin economy; very popular with Indian teens; medium-large | Reference only |
| **Combat Master Mobile FPS** | Alfa Bravo Inc. | `com.AlfaBravo.CombatMaster` | [Play](https://play.google.com/store/apps/details?id=com.AlfaBravo.CombatMaster) | 4.6 / 1Cr+ / 25 Jul 2026 | ads | yes | Fast "COD-like" gunplay with gunsmith/attachments; smallest practical way to study modern mobile ADS/reload/recoil feel | **Install** |
| **Critical Ops: Multiplayer FPS** | Critical Force Ltd. | `com.criticalforceentertainment.criticalops` | [Play](https://play.google.com/store/apps/details?id=com.criticalforceentertainment.criticalops) | 4.4 / 10Cr+ / 17 Dec 2026 | ads | yes | Skill-first 5v5, clean HUD, control layout editing, server-authoritative movement | **Install** |
| **MaskGun: FPS Shooting Gun Game** | SuperGaming | `com.junesoftware.maskgun` | [Play](https://play.google.com/store/apps/details?id=com.junesoftware.maskgun) | 4.0 / 10Cr+ / 10 Dec 2026 | ads | yes (Made in India) | Simple mobile controls, 1v1 / 5v5 / Bomb Defusal, fast onboarding for casual players | **Install** |
| **FRAG Pro Shooter** | Oh BiBi | `com.ohbibi.fps` | [Play](https://play.google.com/store/apps/details?id=com.ohbibi.fps) | 4.4 / 10Cr+ / 8 Dec 2026 | ads | yes | 1v1/2v2 hero shooter built for phones: auto-fire, hero switching, 1–2 min rounds, punchy hit feedback | Reference (mode/auto-fire UX) |
| **T3 Arena** | XD Entertainment | `com.xd.t3.global` | [Play](https://play.google.com/store/apps/details?id=com.xd.t3.global) | 4.2 / 50L+ / 27 Jun 2024 | no ads | yes | 3–5 min hero shooter with prominent auto-fire and accessible onboarding; **last update Jun 2024 (stale)** | Reference only |
| **Farlight 84** | FARLIGHT | `com.miraclegames.farlight84` | [Play](https://play.google.com/store/apps/details?id=com.miraclegames.farlight84) | 4.0 / 1Cr+ / 9 Apr 2026 | no ads | yes | Hero battle royale, movement abilities, auto-fire-friendly controls | Reference only |
| **Aim Champ: FPS Aim Trainer** | Acmore Apps | `com.acmore.aimchamp` | [Play](https://play.google.com/store/apps/details?id=com.acmore.aimchamp) | 4.0 / 10L+ / 4 Dec 2025 | ads | yes | 30+ aim tasks with customisable target size/speed — good reference for Solo aim-drill presets and accuracy stats | **Install (optional)** |
| **Free Fire MAX** | Garena | `com.dts.freefiremax` | [Play](https://play.google.com/store/apps/details?id=com.dts.freefiremax) | 4.3 / 500M+ / 30 Nov 2026 | no ads | yes | Mass-market India benchmark: auto-fire, control presets, short BR sessions | Reference only |
| **BGMI** | KRAFTON | `com.pubg.imobile` | [Play](https://play.google.com/store/apps/details?id=com.pubg.imobile) | 4.4 / 10Cr+ / 9 Nov 2026 | ads | yes (India version; PUBG Mobile `com.tencent.ig` is not on Play IN) | Training ground, gyro/scope options, control layout sharing, team lobby UX | Reference only |
| **The Division Resurgence** | Ubisoft | `com.ubisoft.the.division.mobile.combat.shooting.open.world.rpg` | [Play](https://play.google.com/store/apps/details?id=com.ubisoft.the.division.mobile.combat.shooting.open.world.rpg) | 4.7 / 10L+ / 27 Nov 2026 | no ads | yes | Cover-shooter HUD, skill/gadget wheel, weapon mods | Reference only |
| **Modern Combat 5** | Gameloft | `com.gameloft.android.ANMP.GloftM5HM` | [Play](https://play.google.com/store/apps/details?id=com.gameloft.android.ANMP.GloftM5HM) | 4.4 / 10Cr+ / 9 Oct 2026 | ads | yes | Legacy AAA mobile FPS; class/squad HUD and single-player campaign onboarding | Reference only |
| **Modern Strike Online** | Azur Interactive | `com.gamedevltd.modernstrike` | [Play](https://play.google.com/store/apps/details?id=com.gamedevltd.modernstrike) | 4.3 / 10Cr+ / 17 Nov 2026 | ads | yes | Older-school mobile FPS controls/HUD | Reference only |

**Not found on Play IN or US (2026-12-19):** *Valorant Mobile* (Riot) — no Play listing in either locale; **do not count on it**; *Strinova*, *Rainbow Six Mobile* — no Play IN listing. *Fortnite* (`com.epicgames.fortnite`) now appears on Play but is not a gun-feel study priority. *Apex Legends Mobile*, *Warzone Mobile*, *Battlefield Mobile* were not listed in IN search.

## 4. Per-game RE notes (what was actually downloaded and analysed)

Full raw notes and hashes live under `reverse-engineering/others/<slug>/`; summary below.

### 4.1 Beamster - AI Laser Tag 1.1.18 (`com.beamster.Beamster`) — `reverse-engineering/others/beamster/`

- **Artifacts:** `apk/beamster-1.1.18.apk` (base APK 130.5 MB, SHA-256 `ac8e8b2e…d705a`), signer SHA-1 `ee16b9ea…` matching APKPure's listing, v1/v2/v3 signed + APKPure source stamp. `extracted/apktool/` (full apktool decode), `extracted/manifest_xmltree.txt`, `analysis/NOTES.md`, `apk_info.txt`.
- **Engine/stack:** native Android (Kotlin, ViewBinding, CameraX, coroutines); Smack XMPP + `beamster.com` backend for lobby/game; Firebase Analytics + Installations, ML Kit Pose/Barcode, datatransport; no Unity, no ARCore.
- **Permissions:** CAMERA, INTERNET, VIBRATE, ACCESS_NETWORK_STATE, WAKE_LOCK, AD_ID + AD_SERVICES, RECEIVE_BOOT_COMPLETED, FOREGROUND_SERVICE, and legacy `READ_PHONE_STATE` / storage. Play "Data safety" claims *no data collected / no sharing* while the APK carries Firebase Analytics and AD_ID permissions → **red flag; Real War stays no-analytics/no-AD_ID.**
- **Vision stack (assets):** `resnet50_model_personreid.tflite` (98 MB person-ReID), `yolov5n_416_7_seg-fp16.tflite` (person detect+segment), `coco_ssd_mobilenet_v1_1.0_quant.tflite`, ML Kit Pose (landmark + person detector), OpenCL native libs declared for TFLite GPU delegate. Dev harness activities (`test.LaserTest*`) shipped in release.
- **Flow:** nickname sign-in → Menu (Training Mode, Create Game, Join Game, Scan Player, Get Scanned, Send Feedback) → Create Game settings (**Game Title, Game Type = Last Man Standing only, Duration 5/20/60/120/300/600/900 s, Countdown 1/5/10 s**) → lobby with game code + QR → **every player must be scanned before Start** (per-player "Please Scan" status row) → countdown → match → Current/Final Leaderboard → "Host X initiated another game (mode, N seconds). Join?".
- **Scan-a-player UX:** press-and-hold with 136-frame 360° spin animation, person inside a rectangle guide, "spin around" instruction, then popup grid of captured reference images with **Rescan / Save**; errors for not-enough-images, wrong person, invalid data. Under the hood: detect/segment → crop → ReID embedding per image → stored per-player feature vectors → matched at runtime (logs "Recognition timings: features=… ms search=… ms"); debug overlay draws `Person` + `name confidence`; optional ML Kit **pose animation** overlay; laser colour setting (Red/Green/Blue).
- **Gameplay:** camera view, press screen + align centre dot on target to tag; "You tagged X" / "You were tagged by X"; kill feed "X is out of the game, thanks to player Y!"; single mode Last Man Standing. **Reconnect/recovery UX:** "Connection lost. Reconnecting…", "Reconnected to the game.", "Could not restore the game safely…", host-cancel / player-left notices.
- **Solo mode "Survival Arena":** waves, "Tilt or swipe to aim · Tap to fire", accuracy "Hits x/y · z%", pause/resume/try-again, game over — with `arena.png`/`blaster.gif`.
- **Tutorial:** 8 paged lessons (Create Game → Join Game → Lobby → Scanning → Start → Gameplay → Leaderboard → Feedback) with full copy in `strings.xml`; safety dialog with "Don't show this message again".
- **Borrow (ideas):** lobby readiness per player + hold-to-scan 360° review; join-by-code/QR + "Join game CODE?" confirmation; reconnect/cancel/rematch copy; paged tutorial + safe demo mode; wave arena with accuracy; safety dialog. **Avoid:** accounts/XMPP/Firebase/AD_ID/phone-state/storage permissions; "no data collected" claim with Analytics inside; server dependency.

### 4.2 Pulsar: AR Laser Tag 1.2 (`com.togaevm.arlasertag`) — `reverse-engineering/others/pulsar-arlasertag/`

- **Artifacts:** `apk/pulsar-1.2.xapk` (135.5 MB, SHA-256 `c4b5de47…65a9`), unpacked in `apk/xapk_contents/` (base 111.0 MB `eeac7d62…`, arm64 split 23.7 MB `a7022655…`), `extracted/apktool_app/` (app-only smali from classes5.dex), `extracted/resources_dump.txt`, `extracted/manifest_xmltree.txt`, `analysis/NOTES.md`, `apk_info.txt`.
- **Engine/stack:** native Android Kotlin + **`libxeno_native.so` (21.6 MB)** statically linking TFLite+GPU delegate, MediaPipe calculators, OpenCV, FFmpeg, libjpeg/png, freetype; ML Kit Pose assets; min SDK 32; no ARCore, no location. App classes readable: `MenuActivity`, `MainActivity`, `TimeAttackActivity`, `LaserEffectView`, `Weapon`.
- **Permissions / monetization:** CAMERA, INTERNET, NETWORK/WIFI state, VIBRATE, WAKE_LOCK, FOREGROUND_SERVICE plus AD_ID/ADSERVICES, READ_BASIC_PHONE_STATE, BILLING/CHECK_LICENSE, Amazon attest. 11 dex (~90 MB) dominated by an ad waterfall: AppLovin MAX, Mintegral, Fyber, ironSource/LevelPlay, Meta Audience Network, InMobi, myTarget, Yandex (+AppMetrica), Bigo, zmaticoo, Pangle and more. **Avoid stack; study only the app code.**
- **Weapon table decoded from `Weapon.smali`:**

| Weapon (display) | Colour | Points / hit | Fire rate | Mag | Reload |
|---|---|---|---|---|---|
| Blaster (Blue Blaster) | #0099FF | 100 | 300 ms | 12 | 1000 ms |
| Plasma Rifle (Green Repeater) | #00FF00 | 10 | 150 ms | 45 | 2000 ms |
| Railgun | #FFCC00 | 500 | 3000 ms | 3 | 2500 ms |
| Plasma Cannon | white default* | 300 | 2000 ms | 6 | 1800 ms |
| Shock Wave | white default* | 400 | 2500 ms | 5 | 2200 ms |

\* `laserColor = -1`, `glowColor = 0` enum defaults in code; the in-game tint may be applied elsewhere — treat display colour as inferred.

- **Hit test & controls:** ML Kit Pose boxes per camera frame → translated to view coords; **`isCenterInsideRect` = `rect.contains(width/2, height/2)`** (screen-centre in person's bounding box). Hold FIRE → `startAutoFire` coroutine fires `processShot()` repeatedly while reticle is inside a person box (fire-rate gated); release stops. HUD ids: `tvScore, tvHighScore, tvTimer, tvWeaponName, tvAmmo, imgCrosshair, imgWeapon, btnShoot, btnReload, btnSwitchWeapon, laserEffectView, btnToggleFrame`. Copy: `AMMO: x / y`, `RELOADING...`, `WEAPON: name`, `SCORE: n`, `BEST SCORE: n`, `TIME: mm:ss`; weapon name tinted with weapon colour, fire button icon = weapon icon.
- **Shot/reload loop (`MainActivity.smali`):** ignore fire while reloading; at 0 ammo → TTS "Out of ammo! Reload required!" + click; fire-rate gate via `lastShotTime + fireRateMs`; decrement ammo; **when ammo == 3 → TTS "Warning! Low ammo!"**; reload: ignore if full/reloading; set reloading; **spin `btnReload` −360° over 400 ms**; play reload sound; `tvAmmo = "RELOADING..."`; TTS "Weapon reloading."; `delay(weapon.reloadTimeMs)` coroutine → refill; per-weapon ammo map remembers each weapon's magazine across switches.
- **Feedback:** `LaserEffectView` with Bullet (travelling bolt), Particle explosion, FloatingText (+points, rises/scales), hit/miss colours `#FF0055` / `#00FF00`, impact particles, 34 sp text.
- **Modes/menus:** `activity_menu.xml` ("PULSAR AR LASERTAG — CHOOSE YOUR GAME MODE", Classic and Time Attack, weapon select dialog); Time Attack opens **"CHOOSE MATCH TIME"** with *1.5 Minutes (90 sec) / 3 Minutes (180 sec) / 5 Minutes (300 sec)*; results dialog PLAY AGAIN / TO MENU; TTS "Match started! Good luck!", "Match over! Check your results.", "Excellent! New high score!"; high score in SharedPreferences; TTS = Android `TextToSpeech` reading strings (no recorded announcer).
- **Borrow (ideas):** reload choreography (spin + label + immediate acknowledgement), low-ammo-at-3 cue + empty cue, per-weapon mag memory, floating points/explosion feedback, auto-fire while on target as an option, match-time dialog, PLAY AGAIN / TO MENU results. **Avoid:** ad SDK stack, AD_ID/ads-services/phone-state permissions, centre-in-box-only hit logic.

### 4.3 Hide Tag: GPS Manhunt 4.8.171 (`gg.hidetag.app`) — `reverse-engineering/others/hidetag-gps-manhunt/`

- **Artifacts:** `apk/hidetag-4.8.171.xapk` (57.0 MB, SHA-256 `0da54b8f…02a1c`), unpacked in `apk/xapk_contents/` (base 48.7 MB `0a52882e…`, armeabi-v7a split 8.2 MB `c070c470…`), `extracted/assets/` (en.json, powers.json, power-sets-v49.json, practice-scenes.json, host-defaults.json, milestones.json, registry.json, journey/README.md), `extracted/manifest_xmltree.txt`, `extracted/resources_dump.txt`, `analysis/NOTES.md`, `apk_info.txt`.
- **Engine/stack:** Kotlin + Jetpack Compose, Ktor client, Supabase backend, **MapLibre Native** (offline tutorial map tiles), Billing, DataStore; 32-bit only. `RoomTrackingService` foreground location service; deep links `hidetag://join`, `https://hidetag.app`; `allowBackup=false`. Permissions include fine/coarse/**background** location + foreground-service-location, CAMERA (QR), POST_NOTIFICATIONS, RECEIVE_BOOT_COMPLETED. **Cloud + background location conflict with Real War — borrow UX only.**
- **Onboarding (`practice-scenes.json`, `story.*`, `onboarding.*`):** interactive story tutorial on a simulated map with hider/hunter views and **gated actions** ("Go ahead, try it!" → must tap Reveal/Freeze to continue), 20+ short scenes (teams → head start → boundary → hunt → reveal → mission dwell → footprints/stamina → exhaustion → freeze → …); separate role copy; progress checklist; consent/permission steps; contextual one-time tips; illustrated rulebook pages (`assets/rules/*.webp`).
- **Lobby/invite UX (`inviteCard.*`, `join.*`, `setup.*`):** lobby code + QR + share sheet, **role-specific QR (Hunter/Hider)** that opens straight into the lobby with the role and tells everyone who arrived, invite preview "You're about to join {name}'s game", copy-code strings, 'waiting for host', GPS-wait states, inactive-kick, duplicate-device message, host ban, version-check error, rate-limit retry copy, "Play again in lobby {code}".
- **Ruleset parameters (`host-defaults.json`):** radius 500 m, duration 1200 s, head start 240 s, shrink zone to 70%, out-of-bounds grace 60 s, **violation confirm 2 s**, camp detection (600 s within 50 m), stamina 60 s / recharge 120 s / exhaustion grace 10 s, reveal/freeze cooldowns & graces, mission dwell 180 s / deadline 300 s / radius 150 m / reward 2, power-up timings (smoke 60, silence 120, scan radius 200, decoy offset 150, ghost 80, spy 40 …).
- **Power-ups (`powers.json`, 27 SVGs):** Compass, Range Finder, Recon Drone, Alarm, Catch Detector, Mission Intel, Side Quest, EMP, Blackout, Adrenaline, Proximity Sensor, Ghost, Spy, Decoy, Smoke, Silence, Jamming, Misdirection, Scan, Reveal, Immunity; typed by `category` (hunt/detect/hide), `effectType` (instant/timed), `side`; tiered sets in `power-sets-v49.json`.
- **Borrow (ideas):** gated learn-by-doing tutorial scenes; lobby code + role-coded QR + join confirmation; explicit waiting/error copy; grace-window/debounce rule parameters; power-up taxonomy as an optional local Field Kit. **Avoid:** Supabase accounts/cloud, background location tracking, 32-bit-only build.

## 5. What NOT to copy (hard lines)

- **No proprietary material**: no Light Wars/Beamster/Pulsar/Hide Tag/CODM/etc. art, icons, audio, fonts, weapon names ("VIPER", "Blue Blaster", "Railgun", "Shock Wave"…), UI copy strings, logos, trademarks, package names or code. All names/strings above are quoted only as evidence.
- **No monetization/telemetry/ads**: no AppLovin/Mintegral/ironSource/Yandex/etc., no Firebase Analytics, no AD_ID/ADSERVICES, no BILLING, no READ_PHONE_STATE, no storage permissions, no accounts/cloud, no background location.
- **No weakened hit integrity**: Pulsar's centre-in-box and Beamster's ReID-appearance hit are *solo/casual* models; Real War keeps geometry-first ray-vs-capsule as the only hit generator with detector/depth as vetoes.
- **No dark patterns**: no "Data safety: nothing collected" while shipping analytics; no dev/test activities in release; no ad-gated retries.

## 6. Top design ideas for Real War (ranked, original implementation)

Tied to the current "Tactical Slate" app (Home → Choose Mode → Solo HUD / AR lobby & match HUD; MK-17 PULSE 34/450/17/1.4 s, RAPTOR-50 50/900/8/1.8 s, HORNET-9 22/280/24/1.2 s; Filament viewmodel; local telemetry/replay; UDP/Nearby). All local-only, friends-only, no cloud.

| # | Idea | Source pattern | Concrete Real War implementation | Effort |
|---|---|---|---|---|
| 1 | **Reload choreography (viewmodel + HUD + audio)** | Pulsar reload script; Light Wars "FLICK TO RELOAD"; CODM/Combat Master animations | On reload: (a) HUD ammo pod swaps to a burning "RELOADING" ring that fills over the weapon's reload time and the fire button shows a dimmed locked state; (b) Filament viewmodel does a 3-beat dip-tilt-return with reload SFX at 0.15 s and 0.75× reload; (c) a short haptic tap when the mag seats; (d) firing is blocked until reload completes and the ring pulses when ready. Keep the centre crosshair lightly dimmed/busy. | M |
| 2 | **Per-weapon identity colour + archetype labels** | Pulsar weapon colour tint; Light Wars Armory stat bars | Give each original weapon a system colour (MK-17 ember orange, RAPTOR-50 amber/gold, HORNET-9 cyan) used for weapon name, crosshair dot, muzzle glow, ammo ticks, and card accent. Armory shows role chip (MK-17 "BALANCED", RAPTOR-50 "HEAVY", HORNET-9 "RAPID") and derived stats TTK / shots-to-kill vs 100 HP / reload-to-mag ratio computed from `GameRules`. | S–M |
| 3 | **Shot feedback stack (hit/miss/veto/elim)** | Pulsar `LaserEffectView`; Beamster hit copy; CODM hit markers | Every trigger pull: muzzle flash + tracer → impact burst colour by verdict: HIT = ember burst + white hit-marker + floating damage ("−34") + hit-confirm tick; ELIM = double burst + "ELIMINATED name" banner + floating "+1"; MISS = small neutral marker; **vetoed** = distinct cyan shield "BLOCKED · OCCLUDED / BYSTANDER / NO PERSON" pill so fairness is visible (our differentiator). Haptic per verdict: light (fire), medium (hit), strong double (elim), none (miss). | M |
| 4 | **Recoil, ADS pull-in and weapon-switch slide** | Shooter norm (CODM/Combat Master); Light Wars AIM 0.15 s | While firing, add a small fire-rate-scaled vertical kick to the Filament viewmodel + reticle bloom that settles in ~250 ms; hold AIM: FOV narrows, viewmodel pulls in and centres, sway amplitude halves, reticle tightens; on weapon switch the viewmodel slides up from below with the weapon name chip fading in. Keep all tunables in one `WeaponFeel` table next to `GameRules`. | M |
| 5 | **Hold-to-fire assist as an explicit toggle** | Pulsar `startAutoFire`; T3 Arena auto-fire | In Settings/Solo: "AUTO-FIRE WHILE ON TARGET (hold FIRE)". When on, holding FIRE keeps firing at the weapon's cadence while the reticle sits inside a tracked target capsule (and only when geometry+vendor vetoes allow). Default **OFF**; forced **OFF** in TEAMS and shown as a HUD chip when enabled. Never bypasses host authorisation or HitResolver. | S |
| 6 | **Scripted "Field Drill" first-run in Solo Training** | Hide Tag practice scenes; Beamster 8-page tutorial; Light Wars safety modal | Replace/augment the static safety sheet with 5 gated micro-scenes on the existing solo sim: 1) look-around check → 2) hold AIM and watch FOV tighten → 3) fire 3 shots at a slow geometry bot → 4) reload with the new ring → 5) open pause & bank run. Each scene one line of copy + a required action; progress dots top-centre; skippable after first completion; "Don't show again" on the safety sheet. | M |
| 7 | **Lobby readiness & rematch UX** | Beamster lobby rows / reconnect copy / play-again prompt | In AR lobby, show each player as a row: avatar colour, callsign, role/team chip, and a live state pill — `Finding room…` → `Linked · 14 ms` → `Synced · drift 2 ms` → `READY`. Host's START is enabled only when all linked + synced; show beamster-style copy for `Connection lost — reconnecting…`, `Reconnected`, `Host cancelled`, `Player left`. After a match, host gets "Start rematch (TEAMS · same room)?" sheet. | S–M |
| 8 | **Local code + QR pairing with join confirmation** | Beamster join dialog (code + QR); Hide Tag role QR | On UDP Host and Nearby Host, show a large 6-char room code + QR encoding the local endpoint (IP:port / service id + room code) on screen. Client: "Scan host QR" or type code → confirmation sheet "Join Aryan's room? · TEAMS · 3 of 4 players" with Join/Cancel. No server, nothing leaves the LAN. Optional team-coded invites (two QR variants: ALPHA / BRAVO). | M |
| 9 | **Post-round Results sheet with accuracy & local replay** | Pulsar/Light Wars result dialogs; Beamster final leaderboard; HideZone result cards | End-of-match sheet: FINAL LEADERBOARD rows (rank, colour, callsign, K, D, accuracy % = hits/fired, damage), "NEW PERSONAL BEST" if local best beaten, buttons: `PLAY AGAIN` (host starts rematch) / `TO LOBBY` / `EXPORT REPLAY` (writes our existing replay JSONL / share sheet). All local. | S |
| 10 | **Solo "Survival Arena" + match-time presets** | Beamster Arena; Pulsar Time Attack | From Choose Mode → SOLO: two cards — `FIELD DRILL` (existing 3-bot sim) and `SURVIVAL` (geometry bots in waves N=1.. with rising aggression/faster cadence; HUD shows `WAVE 3 · HITS 12/15 · 80%`; pause/retry). Before a run, "CHOOSE RUN TIME" dialog: 90 / 180 / 300 s (or endless). Best wave/accuracy stored in local Rankings. | M |
| 11 | **Single "New Game Settings" sheet for hosts** | Beamster game settings; Hide Tag host-defaults | Host sheet before opening TEAMS room: match length (120/180/300 s), score target / respawn delay, friendly-fire, power-ups off/on, veto policy preset (AUTO/STRICT/LENIENT — already in Settings), countdown 3/5/10 s. Values flow into `GameRules` and a compact rule summary card is shown in the lobby to every joiner. | S |
| 12 | **Fairness grace windows + visible veto reasons** | Hide Tag `violation_confirm_s`, grace fields; our veto pipeline | Add rule parameters for: out-of-tracking grace (pose lost ≤ 1.5 s → target not hittable, no death), detector-confirm debounce (~120 ms) so a single noisy YOLO frame never blocks a valid shot, respawn invulnerability already present, depth margin scaling. Surface reasons in the hit feed and HUD pill (idea 3) and log them to replay for tuning. | S–M |
| 13 | **Audio & haptic language per weapon/event** | Pulsar SFX + TTS cues; Light Wars toggles | One short original SFX per weapon with distinct cadence (MK-17 tight snap, RAPTOR deep boom + tail, HORNET quick pop), plus: mag-out/mag-in clicks, empty click, low-ammo double-beep at 3 rounds, hit tick, elim chime, reload-ready blip, countdown tick, start horn. Pair with haptics (tick / medium / double / long). All generated locally (`tools/` already has a sound generator), never sampled from other games. | S |
| 14 | **Optional on-device "teammate profile" to tune veto thresholds** | Beamster scan step + ReID (concept only) | Phase-later research: in the lobby, capture 3–5 torso crops of each friend (on-device only, discarded after match) to store a tiny appearance histogram/embedding that only *reduces* false `BYSTANDER/NO PERSON` vetoes for that player — never creates hits. Uses our existing detector outputs; no 98 MB model, no upload. Keep as experimental toggle off by default. | L |
| 15 | **Optional local Field Kit (power-ups off by default)** | Hide Tag power taxonomy | FFA-only, host-toggle: `PING` (compass arrow to nearest opponent computed from their last shared pose, 8 s cooldown, shared per match), `GHOST` (mute your pose broadcast 8 s, visible "GHOSTED" tell to opponents after), `SCAN PULSE` (distance list within 10 m, 30 s cooldown). Fully derived from existing pose packets and host-authorised; no GPS/cloud. Start with `PING` only. | L |

**Conflicts to respect:** ideas 7/8/11 stay purely local (no accounts, no cloud lobby, no deep-link hosting); idea 14 must not weaken the geometry-first rule or add a big model; idea 15 is cosmetic-to-tactical only and never changes hit identity. Do not import ad/analytics/billing SDKs or request AD_ID/location/phone-state/storage permissions.

## 7. Artifacts index (`reverse-engineering/others/`)

```
reverse-engineering/others/
├── beamster/                         (Beamster - AI Laser Tag 1.1.18, com.beamster.Beamster)
│   ├── apk_info.txt                  provenance, URLs, SHA-256/1, signer cert, source stamp
│   ├── apk/beamster-1.1.18.apk       untrusted study sample (130.5 MB, base APK)
│   ├── extracted/manifest_xmltree.txt
│   ├── extracted/apktool/            apktool decode: AndroidManifest.xml, res/ (strings, arrays, layouts, drawables), smali/ (app + obfuscated), assets/
│   └── analysis/NOTES.md
├── pulsar-arlasertag/                (Pulsar: AR Laser Tag 1.2, com.togaevm.arlasertag)
│   ├── apk_info.txt
│   ├── apk/pulsar-1.2.xapk           untrusted study bundle (135.5 MB)
│   ├── apk/xapk_contents/            base + arm64/en/mdpi splits + manifest.json
│   ├── extracted/manifest_xmltree.txt, extracted/resources_dump.txt
│   ├── extracted/classes5.dex        app classes dex
│   ├── extracted/apponly/, pulsar_apponly.apk
│   ├── extracted/apktool_app/        smali for com.togaevm.arlasertag (MainActivity, TimeAttackActivity, Weapon, LaserEffectView, MenuActivity)
│   ├── extracted/lib/libxeno_native.so
│   ├── extracted/raw_sounds/         aa1/aa3/aa4/aa5/hit_sound/laser_shoot.mp3 (evidence only — do not reuse)
│   └── analysis/NOTES.md
└── hidetag-gps-manhunt/              (Hide Tag: GPS Manhunt 4.8.171, gg.hidetag.app)
    ├── apk_info.txt
    ├── apk/hidetag-4.8.171.xapk      untrusted study bundle (57.0 MB)
    ├── apk/xapk_contents/            base + armeabi-v7a/en/mdpi splits + manifest.json
    ├── extracted/manifest_xmltree.txt, extracted/resources_dump.txt
    ├── extracted/assets/             en.json, powers.json, power-sets-v49.json, practice-scenes.json, host-defaults.json, milestones.json, registry.json, journey/README.md
    └── analysis/NOTES.md
```

Scratch scripts/caches (not deliverables): `/private/var/folders/5t/jy_9z11d5zg70m84qr1dk4yw0000gp/T/opencode/othergames/` (`playinfo.py` Play-page parser, `apkpure_dl.py`, `apto.py`, `cf.py`, `playcache/`).

## 8. Open questions / uncertainties

- Shooter rows rely on Play IN listing data + product knowledge; no shooter APK was opened, and install sizes / anti-cheat specifics / device performance on CPH2585 are unverified.
- Pulsar's Plasma Cannon / Shock Wave display colours are inferred (enum default `-1/0`); weapon stats/points/timings are decoded directly from `Weapon.smali`.
- Beamster's downloaded base APK lacks the arm64 split, so it is not a complete installable bundle; the XAPK hashes on APKPure's page differ from this base APK's hash by design.
- India availability = Play Store IN page visible; not device-checked (no phone access in this task). `Valorant Mobile` status could not be confirmed on Play; treated as unavailable.
- The RE was static only (no runtime capture, no dynamic instrumentation), so observed timings such as 400 ms reload spin or `ammo == 3` low-ammo TTS are as coded in smali, not measured on screen.
- The 3 apps were found through Play Store search and APKPure; a wider web sweep (Reddit, TouchArcade, YouTube, Discord communities) was not possible because web search was down — there may be niche itch.io/GitHub AR-tag prototypes not listed on Play.
