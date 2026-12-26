# RealWar baseline report (before stabilization changes)

Recorded 2026-12-20 (UTC) in the cloud build workspace, before any stabilization edit.

| Item | Value |
|---|---|
| Repository | `Silence91169/Real-War-ARVR` (fork of `aryankinha/Real-War-ARVR`) |
| Local path | `/home/user/real-war-arvr` (cloud workspace, not the user's Mac) |
| Branch | `claude/project-thread-uewuz0` |
| Commit | `1408811e9d5ba09b2fcd60c9b66b584b0b9465b2` |
| Working tree | clean (no staged, unstaged or untracked files) |
| Fork main / upstream main | both `2e5306d` (identical); branch is 21 commits ahead, 0 behind |
| PRs | #1 `claude/project-thread-jotx3c` → `feature/pickups-ammo-fixes` (open, clean). #2 `claude/project-thread-uewuz0` → `claude/project-thread-jotx3c` (open, clean). Fast-forward into main possible. |
| JDK / Gradle / AGP / Kotlin | OpenJDK 17, Gradle wrapper 8.14.3, AGP 8.13.2, Kotlin 2.4.21 |
| Android SDK | `/opt/android-sdk` (platform 36, build-tools 36) |
| Devices (`adb devices -l`) | **none**. This is a cloud container; no phone can be attached here. |

## Results

| Command | Result |
|---|---|
| `./gradlew :core:test :app:testDebugUnitTest --rerun-tasks` | AUTOMATED PASS: core 191, app 43 (234), 0 failures, 0 skipped |
| `./gradlew :app:lintDebug` | BUILD PASS: 0 errors, 192 warnings (134 UnusedResources, mostly the audio loaded by name), 8 hints |
| `./gradlew :app:assembleDebug` | BUILD PASS: `app/build/outputs/apk/debug/app-debug.apk`, 101,995,141 bytes, SHA-256 `a6e33c208592fc927c21a3624091c868d3ede6b94a0fc987a6c19db8965ce991` |
| `./gradlew :app:assembleRelease` | BUILD PASS: unsigned, 93,479,249 bytes; no `CombatRangeActivity` in its manifest |
| `./gradlew :app:assembleDebugAndroidTest` | BUILD PASS (1 instrumentation test class, `DetectorInstrumentedTest`). Running it needs a device: UNVERIFIED |
| GitHub Actions | not run for this branch (workflow only ran on PRs into main) |

## Known limitations at baseline

Listed in `COMBAT_TEST_REPORT.md`: no phone test of any combat change, fixed screen muzzle anchors, whole-gun reload animation only, client reload audio up to one snapshot late, Freesound sources are HQ previews.
