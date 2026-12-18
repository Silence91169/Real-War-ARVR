# Owner questions and working assumptions

Section 11 questions (asked in the milestone report; defaults below are used so the build is not blocked):

1. **Existing app / repo?** None found: repo contained only the spec. Working assumption: greenfield native Kotlin.
2. **Friend phone models and player count?** Unknown. Default match size: **4 players (2v2)**; lobby supports 2–8. Real models are collected by **Device Check** on each phone and pasted into `docs/device-matrix.md` (M0 template is ready; no phone models will be invented).
3. **Indoor, outdoor, or both?** Default: **both**, designed for an indoor arena first (4–10 m) with outdoor/20 m support when the poster is visible and depth is available. Transport benchmark UI supports testing both.
4. **Game rules?** Default: **hitscan only** — Pulse Rifle, 34 damage, 100 HP, 450 ms cooldown, 3 s respawn, 5-minute Team Deathmatch (first to 25 kills or highest score at time). No projectiles/power-ups yet.
5. **Can one friend's phone host / hotspot?** Default: **yes**. UDP host mode binds port 47800 on the host phone; any phone can host. Nearby STAR is the fallback transport when no shared LAN/hotspot is available.

These defaults are isolated in `GameRules` and UI settings so changing them later does not touch the hit resolver.

## Decisions when reality differed from the spec

- ARCore `1.58.0` (current stable at build time) exposes CPU image size as `CameraConfig.getImageSize()` (not a separate named API); high-res CPU stream is requested by choosing a supported `CameraConfig`.
- LiteRT `2.5.0` ships both the classic `org.tensorflow.lite.Interpreter` and the modern `CompiledModel` API; the detector uses classic CPU `Interpreter` as the always-available path and modern GPU `CompiledModel` as the accelerated path.
- ARCore Augmented Image database is built on-device at session start from bundled JPG posters with known physical width (A3, 0.297 m), so no prebuilt `.imgdb` binary tool is required.
