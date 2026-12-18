# UI v3 — "Ember Carbon" (declutter + re-theme)

Supersedes the "Night Ops / Neon Arsenal" look described in `docs/UI3D_DESIGN.md` (kept for history).
Research: `docs/UI_V3_RESEARCH.md` · Audit + spec: `docs/UI_V3_SPEC.md` · Target box: phone 792×360 dp.

## Why

Owner: the Night Ops UI was **too clustered** (6–20 bordered boxes and 4–7 accent hues per screen:
navy city photo, green/cyan/orange/pink/blue, glass panels, corner brackets, ticks, pulse dots,
glows, sweep highlights); wanted it **minimised** with a **different colour theme** inspired by
current famous games. Research verdict: 2026 shooters/apps converge on dark carbon + bone white +
**one** signal accent (plus a danger colour), flat surfaces, hairline separators, typography-led
hierarchy, minimal chrome. Recommendation implemented: **Carbon Ember**.

## Theme tokens (`ui/theme/Theme.kt`)

| Role | Hex | Use |
|---|---|---|
| bg | `#0B0C0E` / `#0E0F11` / `#141518` | near-black carbon backdrop |
| surface | `#17181B` / `#1F2126` / `#2A2D33` | flat cards, rows, inputs |
| sheet | `#131417` @96% | modals, pause/end sheets, scoreboard, menu |
| line | `#2C2E34` / `#202226` | 1 dp hairlines / tracks |
| text | `#F2EFE9` (bone) | titles, numbers, active |
| muted / dim | `#9B9EA4` / `#666A70` | secondary, micro labels |
| **accent** | `#FF6B1A` (ember) | the single action/active colour (pressed `#E2560C`) |
| danger | `#E5484D` | destructive actions, SIGNAL LOST, low HP/ammo, errors only |
| stage bone | `#E8E4DC` | neutral 3D stage pad (not a screen accent) |

- Legacy `Rw.*` names are aliases of these tokens, so untouched screens/components re-skin instantly;
  no cyan/royal-blue/violet/magenta/pink/mint/gold as decoration remain.
- Type: **Barlow Condensed Bold / Bold Italic** (SIL OFL, `res/font/barlow_condensed_*`, license
  `assets/licenses/OFL-BarlowCondensed.txt`) for display, buttons, tabs; **Rajdhani** for body copy;
  **JetBrains Mono** for all numbers/micro-labels.
- Rules: max 1 focal bordered/filled component per screen (primary ember button); max 2 accents
  (ember + danger); 4/8/16/24 spacing; flat surfaces, no gloss/sweep/scan-shine/brackets/glow.
- Backdrop: flat carbon gradient + faint hairline grid + one soft ember glow + single sheen; city
  photo/beams/motes/pulse animations removed.

## What changed per screen (phone-verified)

| Screen | Before (Night Ops) | UI v3 (Ember Carbon) |
|---|---|---|
| Shell / top bar | brand + 4 tabs + dot/gradient underline + LOCAL·LOG pill + 3 square icon buttons | brand + 3 text tabs (HOME/ARMORY/RANKINGS) with 2 dp ember underline + one gear → flat `HomeMenuSheet` (Field Manual / Network Lab / Device Check / Settings + muted log footer) |
| Home | gradient title, kicker, rarity check ring, FACTORY, slash divider, 3 vertical stats, pedestal rings/ticks, drag pill, Veto Core emblem + claims, log glass tile, PLAY w/ subtitle + gloss/sweep | weapon name (Barlow 42 italic), rarity tag, 3/4 hairline stats (DMG/MAG/RPM), live 3D stage on quiet bone pad, one ember **PLAY** (56 dp). Everything else deleted |
| Armory | glass panel, 5×12-block stat confetti, blurb truncation, square field-kit cards duplicated, locked SIDEARM card, chips | title + text tabs WEAPONS/FIELD KIT; stage left; 3 flat weapon cards (graphite/ember PBR thumbs, 3 dp ember selected bar, check when equipped, no SIDEARM slot); right: 5 thin `StatRow`s (4 dp ember bars), 2-line blurb, ghost TRY + ember EQUIPPED (fits on 792×360 dp — fixes ARVR phone bug #1); FIELD KIT = 2×2 flat mini bars + one description (no duplicate cards) |
| Choose Mode | kicker, right privacy meta, gradient borders, tags, brackets, tag pills, chevron boxes, multi-hue cards | minimal header, 3 flat carbon cards (target on ember glow / crossed ember-trim PBR weapons / bone-vs-ember crystal crests), title + one-line desc; TEAMS has ember CREATE ROOM + ghost JOIN ROOM (both fit — no "JOIN RO…") |
| Safety modal | glass panel + brackets + 3 accent hues | flat sheet, 2×2 rule grid with ember mono indices, ghost BACK + ember I AGREE |
| Solo Training | glass timer/ammo/HP pods, brackets, aurora sky, skyline, stars, pillars, beams, motes, coloured bots, lock banner, SIM label, ticks | carbon arena with ember horizon + hairline grid; **neutral bone bots** (bone capsule outline, scanlines, bone name/HP bar; ember brackets + ring only on locked target; nameplates clamped below timer); HUD = pause glyph, timer `MonoL` + 2 dp ember progress + "FIRST TO 15", big ammo `17/17` (reload/low bar), HP number + slim bar, ghost AIM ring, ember FIRE disc, 2 plain feed lines; live 3D viewmodel (Filament) with recoil/aim; lock banner & sim line deleted |
| Pause / Confirm / End | 3 nested glass bordered sheets, ambiguous toggles | one flat `EmberSheet` (12 dp): PAUSED + meta + ember RESUME + ghost BANK & EXIT; flat reset/restart rows; `MinSwitch` toggles (fixes ARVR #3); END THIS RUN? ghost STAY / danger LEAVE; end sheet verdict + 3 `EmberStat`s + REMATCH / RETURN TO BASE + hairline standings |
| Rankings | coloured chips (dead SQUADS), bordered rows, glass empty panel, pedestal, rank colours | title + "TOP 10 · THIS PHONE", refresh ghost icon; empty state = target render + 2 lines; flat rows (ember rank 1 only, thumb, callsign, weapon, ACC, KILLS) with hairlines |
| Settings | cyan/green/amber/success sliders & chips, saved-note panel + LOCAL ONLY tag, DONE | minimal header + ember section rules; flat panels; callsign field; `MinSwitch` toggles; all sliders one ember style; saved note as muted text; single ember DONE at end (scroll keeps `navigationBarsPadding`) |
| Field Manual / Network Lab / Device Check | old chrome | inherit new flat `RwTopBar`/`Panel`/`SectionLabel`/buttons/theme automatically; bottom insets already `navigationBarsPadding()` + trailing spacer (ARVR #1) |
| AR lobby / match HUD / gates | 6 telemetry `MonoBadge`s always on, glass lobby sheet, bordered chips, scoreboard box, HP pod, weapon thumb 310 dp | minimal top row (ghost back, title + status, RE-SYNC text, DBG text toggle); **all telemetry badges + DebugPanel behind DBG**; flat lobby sheet (flat `EmberTabs` link modes, `EmberField`, ember CTA, flat player rows); HUD = flat scoreboard pill, HP rail number+bar, viewmodel, ember FIRE disc, 2-line feed + single lock line, text-only marker/respawn; end + confirm reuse `EmberSheet`; camera/ARCore gates flat with `navigationBarsPadding()` + 28 dp spacer (ARVR #1). Lobby thumb repositioned into free bottom-right gap |

New shared components: `ui/components/Ember.kt` — `MinButton` (PRIMARY/GHOST/DANGER/TEXT),
`GhostIconButton`, `FlatTag`, `Hairline`, `StatBar`, `StatRow`, `EmberStat`, `EmberTopBar`,
`EmberSection`, `EmberTabs`, `MinSwitch`, `EmberField`, `EmberSheet`, `EmberCollapse`, `RwSheet`.
Legacy `GlassPanel`/`ScanShine`/`CornerBrackets`/`SlashDivider`/`StatSegments`/`LwButton`/
`LwSquareButton`/`PulseDot` remain as thin flat/no-op shims (no visual noise); `ModeArt`, `SafetyModal`
rewritten; `BrandMark` is a minimal ember hex + bone chevrons.

## 3D assets re-themed (ARVR #2)

- `tools/ui3d/process_glb.py` palette: steel cells → neutral graphite (`h 220°, s .07, v .09–.39`),
  brown cells → warm graphite, all accents (warm+cool buckets) → **ember** (`h 22–30°`, fade into
  gunmetal down the ramp), `emissive (1.0,0.42,0.10)` @ 0.30, metal 0.55 / rough 0.46. Regenerated
  `assets/models3d/{mk17_pulse,raptor50,hornet9}.glb` (61.8 / 81.0 / 85.9 KB) and software-rendered
  `res/drawable-nodpi/thumb_*.png` via `tools/ui3d/make_thumbs.py`.
- `tools/ui3d/make_hdr.py`: original studio HDRI re-authored warm/neutral (graphite dome, warm-white
  key/strip, ember rim/kicker; no cyan/green/magenta) → `cmgen` → `assets/env/studio_ibl.ktx`
  (removes the green reflections the cool HDRI cast on the new graphite body).
- `ui/gl/Stage3D.kt`: `weaponAccent()` = ember (mk17), bone (raptor), steel (hornet); `StageBone`
  for pads; same Filament 1.71.5 engine/pipeline.

## Verification (2026-12-18 evening, phone `3bea****` CPH2585 792×360 dp + emulator)

- Builds/tests: `:core:test` 82/82, `:app:testDebugUnitTest` 2/2, `:app:assembleDebug`,
  `:app:assembleRelease` pass. Release APK 81 MB; checksums in `docs/checksums.sha256`
  (release `272f165d…`, debug `2a6b6c7b…`); `yolo26n.tflite` untouched.
- **Phone (release `272f165d…`, lastUpdateTime 2026-12-18 23:22:56, debug package removed):**
  Home (3D stage warm-lit, graphite+ember), Armory (stats/bars/blurb/TRY+EQUIPPED/cards all visible),
  Rankings empty, Choose Mode (3 cards; CREATE ROOM + JOIN ROOM fit), Safety modal, Solo Training
  (viewmodel, fire, ammo 17→15, pause sheet), End-this-run confirm, settings/menu, Field Manual,
  Network Lab, Device Check (T3 on this phone: "ARCore session unavailable: SecurityException";
  emulator earlier T3 too), menu sheet. Zero crashes; Stage3D swapchain/asset logs normal.
  Screenshots: `docs/screens/ui3d_v3_*.png`.
- Emulator ARCore path (T3 gate) and earlier AR lobby/match flows verified by ARVR on the previous
  build; AR lobby/match UI was restyled here and compiles — needs ARCore hardware to re-verify
  visuals. Phone currently cannot open an ARCore session (SecurityException), so AR lobby/match
  visuals remain unverified on-device this pass.
- Not re-verified: emulator full pass on this v3 build (optional; phone covered the main flows).

## Handy tuning knobs

- Palette: `ui/theme/Theme.kt` (`Rw.*`). Accent swap = change `Signal`/`SignalDeep` (+ ember literals
  in `Ember.kt`/`ModeArt`).
- 3D look: `tools/ui3d/process_glb.py` (palette/accent/emissive/metal/rough) + `make_hdr.py` (lights)
  → rerun `tools/ui3d/make_thumbs.py`. Filament camera framing/light intensity: `ui/gl/Stage3D.kt`.
- Layout budget target: 792×360 dp landscape (phone); emulator 914×411 dp.
