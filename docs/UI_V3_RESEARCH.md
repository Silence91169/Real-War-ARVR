# Real War UI v3 Research — 2026 Game/App Benchmarks and a Minimal “Carbon Ember” Direction

Research pass: **18 Dec 2026**. Scope: how current mobile shooters and design-led apps are built and styled, extracted colour palettes, declutter rules for lobbies/HUDs, and a v3 recommendation for Real War (792×360 dp landscape).

Method and evidence labels: official docs and announcements, US App Store lookup API metadata/icons/screenshots [A], official site CSS [C1–C9], Wikipedia for engine/platform cross-checks [1–10], Interface In Game UI catalogues [I1–I3], and local repo inspection [L1–L2]. **“Site CSS”** means raw hex occurrences in a public marketing page/stylesheet, not an official brand guideline. **“Icon quant”** means median-cut quantisation of the official App Store icon. Anything not confirmed by a fetched source is marked **unverified**.

---

## 1. How famous mobile games are built today (2025–2026)

| Game (maker) | Engine / stack (source) | Live in 2026 — latest US App Store update, fetched 18 Dec 2026 [A] | UI / architecture observation |
|---|---|---|---|
| **Call of Duty: Mobile** (TiMi Studio Group; Activision) | **Unity** [1]; Windows and HarmonyOS also listed [1] | iOS v1.0.59 (9 Nov 2026): “new themed season”, 50-tier Battle Pass, new maps/characters/events | Interface In Game separates Main menu, Lobby, Loadout, Store, Battle pass, Daily missions from In game, Death, MVP [I1] — a large meta-layer plus a separate match HUD. |
| **PUBG Mobile** (LightSpeed Studios / PUBG Corp; Tencent) | **Unreal Engine 4** [2] | iOS v4.7.0 (12 Nov 2026): “Arctic Chronicles” mode, Erangel Subzero, new PvE mode, Bentley collaboration | 3,747 MB US listing footprint; Dec-2026 icon is ice-blue/white seasonal art [A]. |
| **Free Fire** (Garena) | **Unity** [3] | Store title **“Free Fire: Winterlands”**, v1.135.1 (16 Dec 2026): capture/collapse BR mechanics, themed CS map/weapons, character Frey | 1,540 MB [A]; title and winter-character icon reskinned for the season [A]. |
| **Delta Force** (Team Jade / TiMi Studio Group) | **UE4 multiplayer, UE5 single-player** [4]; Wikipedia’s “multiplayer UE5 from 2026” note is tagged *citation needed*, so treat that move as **unverified** | Mobile launched 21 Apr 2025 [4]; iOS v1.202.37119 (10 Nov 2026): “Season Aurora”, Phantom Blade Zero wuxia weapon appearances | 1,343 MB [A]; official site uses mint + orange accents over dark media [C2]. |
| **Arena Breakout** (MoreFun Studios / Tencent; Level Infinite) | **Unreal Engine 4** [5] | iOS v1.0.516 (2 Nov 2026): “Chapter 2 Season 0”, new Airport map | 3,754 MB [A]; current icon is a steel-grey operator with sand “NEW ERA” title [A]. |
| **Standoff 2** (Axlebolt) | **Unity** [6]; Android/iOS/HarmonyOS [6] | iOS v1.2.0 (16 Dec 2026): “Winter Shine”, Disco Villa map, 4 festive locations, Battle Pass with knives/Spin Wheels/Agents | 2,216 MB [A]; Dec-2026 icon is violet/magenta winter art, not the older orange/black look [A]. |
| **Valorant Mobile** (Riot Games; Tencent in China) | PC Valorant: **UE4 (2020–2025) → UE5 (2025–)** [8]; mobile engine **unverified** | China launch 19 Aug 2025; global release “later” per Wikipedia [8]; current US listing not checked | Valorant’s meta screens (lobby, buy, agents, arsenal, combat report) sit apart from the match HUD [I2]. |
| **Fortnite** (Epic Games) | **Unreal Engine 5** [9]; iOS/Android among listed platforms [9] | Current US mobile listing not checked | Cross-platform seasonal reskin benchmark; Unreal’s widget layer is UMG [U2]. |
| **Marvel Rivals** (NetEase Games) | **Unreal Engine 5** [7] | Wikipedia lists PS5, Windows, Xbox Series X/S, PS4; Switch 2 TBA. **No mobile platform listed** [7], so mobile status is **not found**, not confirmed absent | PC/console reference only in this pass; official site palette extracted in §3 [C8]. |
| **The Finals** (Embark Studios) | **Unreal Engine 5** [10] | Windows/PS5/Xbox only [10]; no mobile build listed | Two HUD captures inspected [I3] show team/score pips at top, HP bottom-left, four gadget slots bottom-right, world objective markers; no full minimap in either capture. |

### Architecture takeaways (verified vs inferred)

- **Engine split among these 10 titles:** 3 Unity (CoD Mobile, Free Fire, Standoff 2); 7 Unreal (PUBG Mobile, Delta Force, Arena Breakout, Valorant PC, Fortnite, Marvel Rivals, The Finals). Unity and Unreal both target mobile, so engine choice is not what makes a lobby feel “2026”.
- **UI layers are engine-native options:** Unity documents three UI systems — **UI Toolkit** (editor + runtime, web-inspired), **uGUI** (GameObject/Canvas runtime UI), and IMGUI [U1]. Unreal’s visual widget system is **UMG** [U2]. No fetched source shows React Native or Flutter as the core HUD layer of these titles; that is not evidence they never use them for webviews/companion features (**unverified**).
- **Meta-layer vs in-match HUD is real at product level:** CoD Mobile’s catalogue spans loadout, store, battle pass, missions and MVP screens alongside in-game screens; The Finals adds store, battle pass, progression and character customisation [I1][I3]. The exact internal split (separate Compose/Unity scenes, prefabs, or data tables) is **not disclosed**.
- **“3D hero + 2D overlay” is a product pattern, not a proven shared architecture:** live 3D weapon/operator showcases with overlaid 2D buttons are observable in store art and Real War’s own Filament stage [L2], and both engines support widgets over a 3D scene [U1][U2]. Whether any named competitor renders its lobby hero in-engine versus as baked art/video is **unverified** from public sources.
- **Seasons are metadata-and-content reskins:** every live shooter checked shipped a named update in Oct–Dec 2026, and several changed the store title or icon for the season (Free Fire: Winterlands; PUBG Arctic; Standoff Winter Shine; Delta Season Aurora) [A]. The stable core is the HUD grammar; seasonal cadence shows up in naming, art, cosmetics, store/battle-pass catalogues and mode rules. Code-level “data-driven skins” architecture is **inferred** from this behaviour, not inspected.
- **Asset weight and frame budget:** US listing sizes range from 1,343 MB (Delta Force) to 3,754 MB (Arena Breakout), with CoD Mobile at 3,092 MB, Standoff 2 at 2,216 MB, Free Fire at 1,540 MB and PUBG Mobile at 3,747 MB (`fileSizeBytes`, [A]). That implies heavy live content pipelines; specific streaming middleware for each title was **not verified**. Frame maths is objective: 60 Hz = 16.7 ms/frame, 30 Hz = 33.3 ms/frame. Keeping lobby spectacle out of the match HUD is the transferable budget rule.

---

## 2. How famous non-game apps are built/designed today (UI side, 2025–2026)

Consumer app stacks are rarely published; the table separates fetched evidence from stack claims, which are **unverified** unless stated.

| App / product | What a fetched source verifies | UI direction observed |
|---|---|---|
| **Instagram (Android)** | Meta Engineering post, 24 Jan 2025, on bringing **Jetpack Compose** into the existing Android app [N1] (a podcast episode page; no migration percentage verified) | Native declarative UI migration continues at scale. |
| **Linear / Linear Mobile** | Official page: iOS + Android, “from-the-ground-up redesigned user interface” [N2]; site CSS dominated by `#08090A` (195 occurrences), muted `#9C9DA1`, light `#F7F8F8` [C5]; stack not disclosed (**unverified**) | Near-black monochrome, tiny type, colour used sparingly. |
| **Apple Sports** | US listing v4.7 (17 Dec 2026), copy “Real-time scores. Fast and simple.” [A]; icon is a green field with white line art; store art puts a black/white editorial frame around team-coloured score cards [A]; stack not disclosed (**unverified**) | Editorial monochrome frame, saturated data inside. Apple’s 2025 platform material direction is Liquid Glass [N4]. |
| **Spotify** | Web-player CSS: `#1ED760` (48×), `#282828` (27×), `#121212` (22×), `#B3B3B3` (22×) [C6]; listing v9.2.10 (17 Dec 2026) [A]; stack not disclosed (**unverified**) | Dark-first surface with one green signal. |
| **Strava** | Icon quant: orange `#ED4E03` + white `#FEF6F1` [A]; v494.0.1 (16 Dec 2026) release notes promote “2026 Year in Sport” recap cards [A]; stack not disclosed (**unverified**) | One energetic accent on neutral white/black. |
| **Notion** | Icon quant: white `#FEFEFE`, black `#262626`, grey `#595959`/`#DFDFDF`; listing positions an “AI-powered all-in-one workspace”, v1.7.361 (17 Dec 2026) [A]; stack not disclosed (**unverified**) | Light editorial monochrome. |
| **Arc Search** | Listing calls it a “modern, minimalist mobile browser” and “clutter-free” [A]; icon quant `#2C01B8` indigo, `#FA4F65` coral, `#012DE5` blue on off-white `#F6F1F6`; arc.net CSS is monochrome `#0B0B0B`/`#1A1A1A`/`#F4F4F4`/`#D2D2D2` [C7]; stack not disclosed (**unverified**) | Monochrome web, colour as icon/brand pop. |
| **Vercel Geist (design system)** | Geist Colors: 10 scales (backgrounds, gray, gray-alpha, blue, red, amber, green, teal, purple, pink); gray is the default for text/icons/fills/borders/dividers; “Draw each border once”; P3 colours on supported browsers [N3]. Typefaces include Geist Sans, Mono, Serif, Pixel [N3] | Tokenised neutral system + wide typographic range. |

### Design-system signals worth borrowing

- **Material 3 Expressive (13 May 2025):** the official M3 post is dated 13 May 2025 [N5]; Android’s Compose Material 3 page calls M3 Expressive “research-backed updates to theming, components, motion, typography” and the next evolution of Material 3 [N6]. Implication: platform expression is moving toward shape/motion, so app-specific chrome can afford to be quieter.
- **Apple Liquid Glass (9 Jun 2025):** Apple describes an “entirely new material called Liquid Glass” that “reflects and refracts its surroundings, while dynamically transforming to help bring greater focus to content”; it extends from buttons/sliders/text to tab bars and sidebars [N4]. Implication: depth should come from one adaptive layer, not stacked glass cards, brackets and glow.
- **Neutral canvas + one accent + typographic hierarchy** is the common thread in fetched Linear, Spotify, Arc, Notion, Apple Sports and Geist evidence [C5–C7][N3][A].
- **Declutter is explicit product positioning:** Arc Search “minimalist / clutter-free”, Apple Sports “Fast and simple”, Linear Mobile’s ground-up redesign [A][N2]. These are marketing claims, but they match the visual evidence in their store art and CSS.
- **Not found / not verified in this pass:** SwiftUI vs UIKit, Kotlin vs KMP, React Native or Flutter choices for Linear, Apple Sports, Spotify, Strava, Notion, Arc Search, Revolut, Whoop or Nike. Direct fetches for Revolut and Whoop returned HTTP 403, and Nike was not directly fetched (RSS search only); detailed M3 Expressive component catalogues and Apple HIG body pages are JS-rendered, so only the official summaries above are used.

---

## 3. Colour themes / palettes in 2026 (extracted, not invented)

| Example | Extracted colours (hex) | Direction | Source / method |
|---|---|---|---|
| **Valorant** | `#0F1923` (76×), `#ECE8E1` (49×), `#FF4655` (43×), `#FF6B77` (8×) | (e) red on navy-black; bone text | Official site CSS [C1] |
| **Delta Force** | `#E7E7E7` (25×), `#0FF796` (12×), `#11F89E` (11×), `#FF6C00` (6×) | mint + orange dual signal over dark media | Official site CSS [C2] |
| **Call of Duty: Mobile (current site)** | `#FFE93C` (39×), `#FFE700` (25×), `#282828` (36×), `#353535` (24×), plus `#FFFFFF`/`#000000` | (b-adjacent) charcoal black + electric yellow — **not orange in this fetch** | Official site CSS [C3] |
| **Free Fire** | `#FFBA00` (8×), `#FFAF00` (4×) | warm amber-yellow on dark | Official Garena site CSS [C4] |
| **Marvel Rivals (site)** | `#181A26` (13×), `#090C12` (10×), `#F4F8F0` (9×), `#A2C381` (9×), `#F7DC2A` (4×) | ink navy-black + ivory/yellow/sage | Official site CSS [C8]; page-level theme, not verified as HUD tokens |
| **PUBG Mobile (Dec-2026 icon)** | `#59A2DC`, `#368ACE` ice blue; `#E6EBEE` white; `#A0A1A5` steel | seasonal Arctic blue-white | Icon quant [A]; core amber not verified this pass |
| **Standoff 2 (Dec-2026 icon)** | `#9839CB`, `#E460E8` violet/magenta; `#21102E` plum; `#E6E1F5` off-white | seasonal violet/magenta | Icon quant [A]; core orange/black not verified this pass |
| **Arena Breakout (Dec-2026 icon)** | `#151D24`, `#39464E`, `#535F65` charcoal/steel; `#DCE9F0` mist; sand-gold “NEW ERA” lettering | (c-adjacent) cold steel + sand, not pure obsidian+gold | Icon quant + visual [A]; pre-register page CSS instead uses `#FF733A` orange + `#2B333F` slate [C9] |
| **Linear** | `#08090A` (195×), `#9C9DA1` (30×), `#191D20` (8×), `#F7F8F8` (2×); sparse `#0052FF` and `#E4F222` (3× each) | obsidian neutral + rare accents | Official site CSS [C5]; accents are page-level, not documented brand tokens |
| **Spotify** | `#1ED760` (48×), `#282828` (27×), `#121212` (22×), `#B3B3B3` (22×) | near-black + single green signal | Official web-player CSS [C6] |
| **Arc (site)** | `#1A1A1A` (14×), `#0B0B0B` (11×), `#D2D2D2` (10×), `#F4F4F4` (8×), `#7F7F7F` (6×); icon adds indigo/coral/blue | monochrome + icon colour pop | Official site CSS [C7] + icon quant [A] |
| **Notion (icon)** | `#FEFEFE` white, `#262626` black, `#595959`/`#DFDFDF` greys | (d) light editorial/bone | Icon quant [A] |
| **Apple Sports (icon)** | `#04840A`, `#026D11` green, `#DCF1E5` pale green, white line art | single green accent on white/black | Icon quant [A] |
| **Strava (icon)** | `#ED4E03` orange, `#FEF6F1` white, `#F69262`/`#F6B290` warm tints | (a-adjacent) orange ember + white | Icon quant [A] |

*The Finals* is deliberately absent from the palette table: hexes in its fetched page source sat inside ad-overlay and can-video scripts, not brand tokens, so that extraction is discarded as unreliable.

### What the palette data actually supports

- **(a) Dark carbon + warm ember/orange:** Strava owns orange in apps [A], Delta uses `#FF6C00` only as a secondary to mint [C2], Free Fire leans amber-yellow [C4]. **No fetched game uses carbon + one warm ember as its primary UI accent** — an open, differentiated lane for Real War.
- **(b) Black + volt/lime:** no true lime token surfaced; the closest are CoD Mobile’s `#FFE700`/`#FFE93C` and Marvel Rivals’ `#F7DC2A`, both electric yellow on near-black [C3][C8].
- **(c) Obsidian + gold:** no clean token set surfaced. Arena Breakout reads charcoal steel + sand in its icon [A]; treat “obsidian + gold” as a premium convention, **not verified evidence**.
- **(d) Light editorial/bone:** Notion and Apple Sports’ store art go light/editorial [A]; games stay dark, and Valorant’s `#ECE8E1` is bone **text** on navy-black, not a light UI [C1].
- **(e) Red on navy-black:** Valorant is the cleanest example (`#FF4655` on `#0F1923`) [C1]; CoD Mobile’s current icon is a red-lit operator (`#571B1C`/`#271718` dominant) even though its site CSS is yellow [A][C3]. Strong, but Riot-coded.
- **Seasonal skins override icons/titles, not the base:** PUBG’s ice-blue icon, Standoff 2’s violet icon and Free Fire’s winter-character icon all reflect Dec-2026 seasons [A]. Marketing CSS can also mix two accents (Delta mint+orange), while HUD captures stay far more restrained [I3]. Copy the restraint, not the campaign palette.

---

## 4. Declutter/minimal patterns that work in shooter lobbies & HUDs

Evidence base: two The Finals HUD captures, one older Valorant Act I main-menu capture used only as a layer example, 12 App Store listing image sets/icons, official accessibility guidance, and token evidence [I1–I3][A][N3][W][W2][A11y]. Each item notes whether it is observed or a design synthesis.

1. **Omit aggressively, then group by job [observed in part].** The Finals HUD captures show team/score chips at the top, HP bottom-left, four gadget slots bottom-right and objectives marked in the world; no full minimap appears in those captures [I3]. CoD Mobile and Valorant keep loadout, store, battle pass, buy and agents screens separate from the match HUD [I1][I2]. Lobby = showcase; HUD = only what is needed to act.
2. **One focal CTA and one hero object per screen [synthesis].** A lobby should sell one thing: the hero weapon/operator plus one filled primary button. Secondary actions (Try, Refresh, Join) are ghost/text controls. Competing filled buttons in one view erase hierarchy.
3. **No chrome on chrome [evidence + synthesis].** Vercel Geist tells designers to use gray by default for borders/dividers and “Draw each border once” [N3]. Apple’s Liquid Glass puts focus on content through one adaptive material layer [N4]. Stacking border + glass + glow + bracket + scan line on the same card is the opposite direction.
4. **Spacing and touch honesty [official guidance].** Use a 4 dp scale with 8/12/16/24 steps. Android recommends each interactive element have a touch target of at least **48×48 dp** [A11y]. Keep primary/destructive areas clearly separated and never shrink a visual button below that hit area.
5. **HUD corner discipline [observed + synthesis].** Fix persistent anchors: top-left pause/back; top-centre timer/objective/score; top-right ammo (and one compact score strip in team modes); bottom-left HP and AIM; bottom-right FIRE; centre only crosshair + world-anchored markers. Colour belongs to world/team identity and state changes (damage, low ammo, reload), not decoration or labels.
6. **Typography: condensed display + mono data, two voices [synthesis from tokens/type systems].** Use one heavy condensed italic for titles/CTA labels and one monospaced/tabular face for numbers, timers and distances; body copy stays in a neutral UI face (Vercel makes the same separation with Sans, Mono, Serif and Pixel [N3]). Replace full-sentence HUD explanations with labels and numerals; never set paragraphs in a bold italic display face.
7. **Motion minimalism is selective, not absent [official direction + synthesis].** Material 3 Expressive invests in motion/typography [N6]; Liquid Glass adapts to context [N4]. Reserve expressive motion for state change: tab underline settling, weapon inspect/drag inertia, FIRE recoil/press, damage flash. No ambient animation behind text, and no continuously moving background in the match HUD.
8. **Colour budget: neutral canvas, one signal, data colours only in data [observed across tokens].** Linear, Spotify, Arc and Notion run neutral surfaces with colour used sparingly, and Vercel’s Geist tokens make gray the default [C5–C7][N3][A]. Rarity dots, team pips and hologram bot colours should live on the object/data they describe, not on headings, panels or button fills.

### Accessibility floor (non-negotiable)

- **Text contrast:** WCAG 2.2 AA requires **≥4.5:1** for normal text and **≥3:1** for large text (defined as 18 pt regular or 14 pt bold) [W]. Apply the 4.5:1 floor to all body/muted text and to mono labels at 10 sp.
- **Non-text/control contrast:** visual information needed to identify a control or its state needs **≥3:1** against adjacent colours [W2]. Decorative hairlines can be lower contrast; control outlines/focus indicators cannot.
- **Don’t encode state by colour alone:** pair ember vs danger vs success with position, icon, label or shape, especially where hues sit near each other (weapon accents vs UI chrome).

---

## 5. Recommendation for Real War v3

### 5.1 Constraints from the app (snapshot at pass start; verified locally)

- **Legacy “Night Ops” palette being replaced [L2]:** navy `Ink #050F26`, `Panel #0F2850`, `Line #2D579A`; bright green `Signal #1FC160`; royal blue `#2E67F0`; orange `#FF8A2A`; amber `#FFB13B`; cyan `#6FE3FF`; `Text #F4F8FF`; plus cut-corner shapes, glass panels, corner brackets, scan shine, gradient/gloss buttons and the blue night-city photo/beams [L2]. *File-timestamp note:* `Theme.kt` still matched this palette when first read for this pass, but a concurrent session rewrote it at 22:59 (after that read); at 23:08 the file already carried an independently named “Ember Carbon” palette (`#0B0C0E`, `#141518`, `#FF6B1A`, `#F2EFE9`, Barlow display). The token values in §5.4 are this research pass’s recommendation, not a claim about the current file.
- **3D accents that must keep working [L2]:** MK-17 **green** (`#1FC160`/`#2ED47A` family), RAPTOR-50 **cyan** (`#6FE3FF`), HORNET-9 **amber** (`#FFB13B`); hologram bots are ROOK **pink** (`#FF6B8B`), GHOST **amber** (`#FFB13B`), VIPER **cyan** (`#6FE3FF`). The studio IBL is a navy dome with cyan/amber softboxes and neon kickers [L2], so a neutral UI alone will not stop blue reflections unless the lighting is also neutralised.
- **Target:** 792×360 dp landscape (2.2:1). System bars and cutout insets are expected to leave roughly **300–312 dp** of usable content height — an estimate, not a device measurement in this pass. Current emulator screenshots show 4–6 competing clusters plus a footer strip on that height budget [L2].
- **Backdrop:** the supplied blue night-city photo may be dropped or darkened; it is the main source of navy atmosphere and should not survive as-is.

### 5.2 Candidate palettes (order: bg / surface / line / text / muted / accent / CTA (onCTA) / danger / success)

| Candidate | bg | surface | line | text | muted | accent | primary CTA (onCTA) | danger | success | Fit |
|---|---|---|---|---|---|---|---|---|---|---|
| **A. Carbon Ember (recommended)** | `#0A0B0D` | `#131518` | `#252A30` | `#F3EFE6` | `#9EA2A8` | `#FF5A1A` | `#F3EFE6` (`#0A0B0D`) | `#FF4455` | `#5FD38D` | Neutral carbon + bone CTA + ember signal; least colour collision with 3D assets; clearly not Night Ops. |
| **B. Volt Carbon** | `#08090A` | `#121316` | `#24262B` | `#F2F2EE` | `#9A9CA1` | `#D6FF3F` | `#D6FF3F` (`#08090A`) | `#FF3B4E` | `#45D6A0` | Electric-yellow/volt CTA is loud and current (cf. CoD site yellow [C3]), but sits between green MK-17 and amber HORNET and is close to the old green Signal. |
| **C. Obsidian Sand** | `#0B0B0A` | `#151512` | `#2B2A24` | `#F1ECE0` | `#A39E92` | `#D8B36C` | `#F1ECE0` (`#0B0B0A`) | `#FF5545` | `#74C98F` | Premium tactical/extraction tone, but gold competes with amber HORNET + amber bot and reads military-sim rather than AR laser tag. |

*A light “Bone Editorial” direction (off-white canvas, black type, ember accent) was also considered and rejected:* it would be the most distinct from Night Ops, but fights glowing PBR weapon accents, dark-room AR play and dark translucent HUD/pause sheets. Keep bone for text and CTAs only.

### 5.3 Evaluation against Real War’s four constraints

- **Weapon accents:** on carbon, green MK-17, cyan RAPTOR-50 and amber HORNET-9 all read as the most saturated object in the frame; the old navy chrome competed with cyan and blue. Ember `#FF5A1A` vs amber `#FFB13B` has only **1.72:1** luminance contrast, so never encode a binary state as “ember vs amber”; ember belongs to chrome, amber stays on the weapon/world.
- **Hologram bots:** cyan/amber/pink remain world colours. In-match HUD should use neutral bone plates and bot-coloured name/ring only; do not put ember on enemy labels. Use `danger #FF4455` strictly for incoming damage/low HP and `success #5FD38D` for health/confirm. This keeps the arena readable while lobby chrome is ember.
- **792×360 dp:** Carbon Ember relies on high contrast (`#F3EFE6` on `#0A0B0D` = **17.16:1**; muted = **7.68:1**) rather than glow/brackets/chrome to read. At this height the lobby should be: 44 dp top bar → flexible hero band → 48 dp bottom action row, with 16 dp outer gutters / 12 dp column gaps and no footer or stacked eyebrow blocks.
- **Photo backdrop + 3D stage:** drop the blue night-city photo and beams/motes completely. Use `bg` carbon with a low-opacity warm radial pool **under the 3D hero only** (never behind body text), and keep the pedestal glow driven by the selected weapon’s accent colour. Retint the studio IBL key/fill toward neutral warm grey and reduce the blue dome/kickers [L2]; otherwise the carbon UI and neutral backdrop will still frame navy-blue reflections. If a legacy screen must keep the photo, desaturate it to carbon monochrome and overlay carbon so no blue survives.

### 5.4 Recommended tokens — CARBON EMBER

| Token | Hex | Name | Measured contrast | Use rule |
|---|---|---|---|---|
| **bg** | `#0A0B0D` | Carbon | — | Full-screen base on every lobby/menu; replaces the city photo. |
| **surface** | `#131518` | Graphite | 1.08:1 vs bg (group with layout/line, not contrast) | Cards, rows, bottom action plate. |
| **surfaceRaised** *(opt.)* | `#1B1E22` | Gunmetal | Text 14.58:1; muted 6.52:1 | Selected card, sheets, inputs. |
| **line** | `#252A30` | Hairline | 1.36:1 on bg | Decorative separators only; never the sole cue for a control. |
| **lineStrong** *(opt.)* | `#646C76` | Steel | 3.70:1 bg / 3.44:1 surface / 3.15:1 raised | Control outlines and focus/boundary indicators (≥3:1 [W2]). |
| **text** | `#F3EFE6` | Bone | 17.16:1 bg / 15.94:1 surface | Headings, body, active nav label. |
| **muted** | `#9EA2A8` | Ash | 7.68:1 bg / 7.13:1 surface | Secondary copy, units, inactive icons, mono eyebrows. |
| **accent** | `#FF5A1A` | Ember | 6.31:1 bg / 5.86:1 surface; `onAccent #0A0B0D` 6.31:1 | Active underline, selected border, focus, key numeric highlight, press feedback; never body copy, large fills or enemy coding. |
| **primaryCTA** | `#F3EFE6` | Bone | 17.16:1 with `onCTA #0A0B0D`; pressed `#D8D2C6` | The single filled button per screen (PLAY/EQUIP); no gradient, gloss, sweep or glow. |
| **danger** | `#FF4455` | Flare | 5.82:1 bg / 4.95:1 raised | Damage, low HP, END RUN/destructive actions; never decorative. |
| **success** | `#5FD38D` | Jade | 10.49:1 bg / 8.91:1 raised | Health, reload complete, positive confirmation. |

Optional states: `onAccent #0A0B0D`, CTA pressed `#D8D2C6`, `surfaceRaised #1B1E22`, `lineStrong #646C76`. Every required text/state colour clears its applicable WCAG AA floor for its stated role; `line` is decorative only (use `lineStrong` for control boundaries). Validate any future pair before use.

### 5.5 Typography (files inspected in the downloaded fonts folder + bundled app fonts)

- **Available in `…/T/opencode/ui3d/v2_assets`:** `barlow_condensed_bold.ttf`, `barlow_condensed_bolditalic.ttf`, `saira_condensed_bold.ttf`, `teko_variable.ttf`, `oxanium_variable.ttf`, `rajdhani_bold.ttf`, `chakra_petch_bolditalic.ttf` (OFL texts present). **Bundled in `res/font` at 23:08:** Barlow Condensed Bold/Bold Italic, Chakra Petch (Bold/Medium/SemiBold), JetBrains Mono Medium, Rajdhani (Bold/Medium/SemiBold); the concurrent `Theme.kt` rewrite now binds display to Barlow, body to Rajdhani and data to JetBrains Mono [L1].

| Role | Face | Size / line (sp) | Case & tracking | Use limit |
|---|---|---|---|---|
| Hero display (weapon name) | **Barlow Condensed Bold Italic** (`barlow_condensed_bolditalic.ttf`, OFL) | 40–44 / 0.9× line height | UPPERCASE, +0.4 sp | 1 per screen; replaces Rajdhani-italic hero glow text. |
| Screen/section title | **Barlow Condensed Bold Italic** | 26–28 / 28 | UPPERCASE, +0.3 sp | ≤3 display strings visible including hero and CTA. |
| Primary CTA label | **Barlow Condensed Bold Italic** (fallback Rajdhani Bold 18 sp) | 24 / 24 | UPPERCASE | One filled CTA; label ≤10 characters (PLAY, EQUIP, DEPLOY). |
| Nav / buttons / body | **Rajdhani SemiBold** (nav, buttons) + **Rajdhani Medium** (body), bundled | 13–15 nav/buttons; 15 / 20 body | Nav/buttons UPPERCASE +0.5–0.8 sp; body sentence case | Body ≤2 lines; no ellipses or truncated sentences. |
| Telemetry / labels | **JetBrains Mono Medium/Bold**, bundled | 10 / 12 labels; 22–28 numerals | Labels UPPERCASE +1.2 sp; numerals upright, tabular | ≤1 mono eyebrow per screen; timers, ammo, distances, stats. |

Do not add Chakra Petch, Saira Condensed Bold, Teko or Oxanium to display in v3 (avoid a fourth and fifth voice; keep any licence files still shipped). Barlow adds athletic condensation and a clear break from the earlier Rajdhani-italic look while Rajdhani keeps body legibility.

### 5.6 Layout and behaviour at 792×360 dp landscape

- **Vertical plan (use system insets):** one 44 dp top bar, hero band flexes, one 48 dp bottom action row. No footer strip, no second eyebrow row, no stacked trust badge. 48×48 dp minimum touch targets [A11y].
- **Horizontal plan:** 16 dp outer gutters (plus `WindowInsets` around the landscape cutout/camera), 12 dp column gaps on a 4 dp scale with 8/12/16/24 steps. Home at 792 dp: compact brand + four text tabs + one gear icon; left identity column ~180 dp; centre 3D hero ≥55% width; right bottom-aligned 48 dp Bone CTA ~176 dp wide.
- **Shape and depth:** 4 dp squared radii, flat fills, no cut-corner trapezoids, brackets, blur/glass, scan lines or headline glow. One hairline or none; separate groups with spacing first.
- **Motion:** press scale/opacity, 160–220 ms tab underline/selection settle, weapon drag inertia/tap inspect, FIRE/recoil feedback. No looping particle/beam/skyline motion behind copy; pause ambient motion during match HUD.

### 5.7 Eight “minimise” rules — what to delete per screen

1. **Home — keep only the hero and PLAY.** Delete the `VETO CORE / POSE-LOCKED · TIER READY` panel, `LIVE SESSION / HOST LOCAL` card, `LOADOUT // ACTIVE WEAPON · 50 DMG · 8 MAG · 67 RPM` line, DMG/MAG/RPM mini-table, `DRAG TO INSPECT` caption and duplicate active-tab dot/glow. Keep hero + weapon name/rarity + one Bone PLAY, using the top bar from rule 2.
2. **Top bar — one row, one utility.** Delete the `LOCAL 1 LOG` chip and three square icon buttons; keep one small Ash status dot for local-only plus one gear icon opening a sheet with Network Lab, Device Check and Settings. Active tab = Bone label + 2 dp Ember underline only; shrink the emblem to a 28 dp monochrome mark.
3. **Armory — compare, don’t decorate.** Delete `DRAG TO ROTATE · TAP TO PULSE`, the outlined `UNCOMMON` chip (render a 10 sp mono label), `RANGE / ARENA` (not a numeric stat), the truncated description (rewrite to one ≤60-character line), `SELECT A LOADOUT` and the locked `SIDEARM — IN DEVELOPMENT` card. Keep four stats (DAMAGE, FIRE RATE, MAG, RELOAD) as single 4 dp bars; one filled CTA (`EQUIP`, or state `EQUIPPED ✓`), `TRY` as ghost; three weapon cards only.
4. **Choose Mode — no card-inside-card.** Delete corner brackets/bracket art, per-card arrow chips, mixed accent gradients and the top-right trust sentence (use one `LOCAL ONLY` micro line only if essential). One `surface` card per mode, 1 title + 1 short line with no truncation (`3-BOT FFA · OFFLINE`). Show `CREATE ROOM` / `JOIN ROOM` only after TEAMS is selected, in one bottom action strip.
5. **Rankings & empty states — text first.** Delete the target/pedestal illustration (or replace with a 40 dp monochrome glyph), `STANDINGS // EMPTY` and the footer `LOCAL ONLY · NO ACCOUNT · NO CLOUD LEADERBOARD`. Keep SOLO/SQUADS, ghost REFRESH, one title + one sentence; populated rows use one line per run with Hairline separators, no boxes.
6. **Solo/AR HUD — corner discipline.** Delete the `SOLO // TRAINING // FIRST TO 15` eyebrow (timer + objective line carry it), `RAPTOR-50` under ammo, the bottom `SIM // GEOMETRY-ONLY TRAINING · RAPTOR-50` strip (a single `SIM` chip beside the timer or pre-run sheet is enough) and per-bot `HP 100` text (name + one bar + distance only). Keep pause TL, timer/objective TC, ammo TR, HP + AIM BL, FIRE BR; AR teams get one top score strip with team colour only as pips/rings.
7. **Delete ambient and glass chrome.** Remove the city photo, motes, beams, skyline, pedestal rings/ticks, scan shine, corner brackets, glass blur/glow, cut-corner shapes and gradient text glow. Use solid `surface` on `bg`, 4 dp radii, Hairline or no border; only the low-opacity radial glow under the 3D hero may stay.
8. **One display voice, one signal.** Cap at 3 display strings and 1 mono eyebrow per screen, body ≤2 lines, zero ellipses. Delete blue/pink/cyan/green decorative text; Ember appears only on active/selected/focus/press, never on enemy labels; weapon/bot colours come only from the 3D/model layer; CTA is always Bone. Move display headings from Rajdhani italic to Barlow Condensed Bold Italic and keep body/data on Rajdhani + JetBrains Mono.

---

## 6. Sources fetched (all 18 Dec 2026)

**Game engine/platform cross-checks (Wikipedia raw wikitext, secondary):** [1] https://en.wikipedia.org/w/index.php?title=Call_of_Duty:_Mobile&action=raw · [2] https://en.wikipedia.org/w/index.php?title=PUBG_Mobile&action=raw · [3] https://en.wikipedia.org/w/index.php?title=Free_Fire_%28video_game%29&action=raw · [4] https://en.wikipedia.org/w/index.php?title=Delta_Force_%282025_video_game%29&action=raw · [5] https://en.wikipedia.org/w/index.php?title=Arena_Breakout&action=raw · [6] https://en.wikipedia.org/w/index.php?title=Standoff_2&action=raw · [7] https://en.wikipedia.org/w/index.php?title=Marvel_Rivals&action=raw · [8] https://en.wikipedia.org/w/index.php?title=Valorant&action=raw · [9] https://en.wikipedia.org/w/index.php?title=Fortnite_Battle_Royale&action=raw · [10] https://en.wikipedia.org/w/index.php?title=The_Finals&action=raw

**[A] US App Store lookup API** (metadata, icon/screenshot URLs; fetched via `curl`/Python): CoD Mobile https://itunes.apple.com/lookup?id=1287282214&country=us · PUBG Mobile https://itunes.apple.com/lookup?id=1330123889&country=us · Free Fire https://itunes.apple.com/lookup?id=1300146617&country=us · Delta Force https://itunes.apple.com/lookup?id=6451399876&country=us · Arena Breakout https://itunes.apple.com/lookup?id=1560765304&country=us · Standoff 2 https://itunes.apple.com/lookup?id=1359706682&country=us · Linear Mobile https://itunes.apple.com/lookup?id=1645587184&country=us · Apple Sports https://itunes.apple.com/lookup?id=6446788829&country=us · Strava https://itunes.apple.com/lookup?id=426826309&country=us · Notion https://itunes.apple.com/lookup?id=1232780281&country=us · Spotify https://itunes.apple.com/lookup?id=324684580&country=us · Arc Search https://itunes.apple.com/lookup?id=6472513080&country=us

**Official game sites / CSS:** [C1] https://playvalorant.com/en-us/ · [C2] https://www.playdeltaforce.com/en/ · [C3] https://www.callofduty.com/mobile · [C4] https://ff.garena.com/en/ · [C8] https://www.marvelrivals.com/ · [C9] https://www.arenabreakout.com/ (pre-register page). PUBG Mobile, Standoff 2 and Arena Breakout live-game pages returned a redirect, HTTP 462/404 or pre-register shell, so those palettes rely on [A].

**App sites / design systems:** [C5] https://linear.app/ and [N2] https://linear.app/mobile · [C6] https://open.spotify.com/ · [C7] https://arc.net/ · [N3] https://vercel.com/geist/colors and https://vercel.com/geist/introduction · [N1] https://engineering.fb.com/2025/01/24/android/bringing-jetpack-compose-to-instagram-for-android/ (“Bringing Jetpack Compose to Instagram for Android”, 24 Jan 2025)

**Platform design and toolkits:** [N4] https://www.apple.com/newsroom/2025/06/apple-introduces-a-delightful-and-elegant-new-software-design/ (datePublished 2025-06-09) and https://developer.apple.com/documentation/technologyoverviews/adopting-liquid-glass (title fetched; body JS-rendered) · [N5] https://m3.material.io/blog/building-with-m3-expressive (datePublished 2025-05-13; body JS-rendered) · [N6] https://developer.android.com/develop/ui/compose/designsystems/material3 · [U1] https://docs.unity3d.com/6000.0/Documentation/Manual/UIToolkits.html and https://docs.unity3d.com/Packages/com.unity.ugui@2.0/manual/index.html · [U2] https://dev.epicgames.com/documentation/en-us/unreal-engine/creating-widgets-in-unreal-engine (title fetched; body JS-rendered)

**Accessibility:** [W] https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html · [W2] https://www.w3.org/WAI/WCAG22/Understanding/non-text-contrast.html · [A11y] https://developer.android.com/guide/topics/ui/accessibility/apps (48×48 dp touch target)

**Game UI catalogues (screens/categories inspected):** [I1] https://interfaceingame.com/games/call-of-duty-mobile/ · [I2] https://interfaceingame.com/games/valorant/ · [I3] https://interfaceingame.com/games/the-finals/ (two HUD captures downloaded/viewed; Valorant main-menu capture viewed is an older Act I lobby, used only as a layer example)

**Local repo inspection (not remote):** [L1] `app/src/main/java/com/realwar/app/ui/theme/Theme.kt` (initial Night Ops snapshot, then concurrent rewrite checked at 23:08) and `app/src/main/res/font`; [L2] `docs/UI3D_DESIGN.md`, `docs/UI3D_RESEARCH.md`, `docs/screens/ui3d_home_raptor_emulator.png`, `ui3d_armory_emulator.png`, `ui3d_choose_mode_emulator.png`, `ui3d_solo_viewmodel_emulator.png`, `ui3d_rankings_emulator.png`, plus the font filenames listed in §5.5.

*Not verified in this pass:* per-title streaming/performance internals; 3D hero rendering method for competitors; code-level skin/season systems; app UI stacks listed as unverified in §2; mobile status for Marvel Rivals beyond its Wikipedia platform list; current US mobile listings for Fortnite and Valorant Mobile; delta-force multiplayer UE5 timing.
