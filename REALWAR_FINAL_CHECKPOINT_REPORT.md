# RealWar final checkpoint report: combat stabilization

## A. Repository state
- Repository: `Silence91169/Real-War-ARVR` (fork; upstream `aryankinha/Real-War-ARVR`, both mains at `2e5306d`)
- Branch: `claude/project-thread-uewuz0`, in the cloud workspace `/home/user/real-war-arvr`
- Starting commit: `1408811` (pushed, PR #2 head)
- Code commits this pass: `658fe13`, `7bcc0bf`, `b1f36b6`, plus one docs commit (this file), tagged locally as `cp-09-stabilization`
- Working tree: clean after the docs commit
- **Nothing pushed or merged.** On GitHub, PR #1 (→ `feature/pickups-ammo-fixes`) and PR #2 (→ `claude/project-thread-jotx3c`) are unchanged, open and mergeable. The new commits are local only.

## B. Changes completed
See `REALWAR_REMAINING_WORK.md` for evidence and files. In short:
1. Audio bookkeeping race (GL-thread cue vs main-thread playback): synchronized engine.
2. Combined-mix clipping: measured +1.15 dBFS worst case, now -0.66 dBFS.
3. Stale host snapshots restored spent client ammo, and client reload audio waited one snapshot: `ClientPrediction`.
4. The idle effects layer redrew every frame: it now redraws only while effects are alive.
5. Five unreferenced legacy synth sounds removed.
6. Magazine drop and insert synced to the reload sound stages (12 models).
7. Flash and tracer start at the projected 3D muzzle when the gun is visible.
8. Debug range diagnostics; CI workflow covers every PR, plus lint, release build and a release-exclusion check (unpushed).

## C. Test results
| | Before | Now |
|---|---|---|
| Tests | 234 (core 191, app 43) | **249** (core 195, app 54): 249 passed, 0 failed, 0 skipped |
| Lint (`:app:lintDebug`) | 0 errors, 192 warnings | 0 errors, 187 warnings |
| Debug build | BUILD PASS | BUILD PASS |
| Unsigned release build | BUILD PASS | BUILD PASS (not a signed production release) |
| GitHub CI | not run | not run (workflow change unpushed) |

## D. Physical-device results
None. No device was reachable (`adb devices -l` is empty in the cloud workspace). Every device row in `REALWAR_DEVICE_TEST_REPORT.md` is UNVERIFIED. That covers audio listening, visual review, AR stability, multiplayer and performance.

## E. APK
- File: `/mnt/project-files/real-war/RealWar-Combat-Alpha-Checkpoint-debug.apk` (project files; on your Mac it appears in the project Library)
- Size: 101,023,336 bytes
- SHA-256: `211fb2916a0d39d28792dd92f8e0287efb3eb8eecec7410e7a6e80bfa8fee6ae`
- App: `com.realwar.app.debug`, versionName `1.0.0-debug`, versionCode 1
- Source: built from `b1f36b6`; the commit after it changes only documentation
- Build: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease`
- Contents checked: 127 OGG, 16 GLB (15 weapons + drone); the debug range is in the debug manifest and absent from the release manifest
- Unsigned release (not exported): 93,387,041 bytes, SHA-256 `9b5fadd6a01277b39afd60e535ba2f66283fe275d31ce2b02731a705b353e406`

## F. Remaining work
P0: device validation (one phone), two-phone multiplayer, CI run on GitHub (needs a push). P1: listening test, latency, 30-minute performance and stability, muzzle check on 3 older models, HUD reload bar timing on clients. P2: lint warnings, Freesound preview sources, extra model parts. P3: burst mode, new modes, internet relay. The reason and the evidence needed for each item are in `REALWAR_REMAINING_WORK.md`.

## G. Verdict
**STABLE DEVELOPMENT CHECKPOINT — DEVICE VERIFICATION PENDING**
