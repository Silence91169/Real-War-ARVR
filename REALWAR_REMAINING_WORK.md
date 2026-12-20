# RealWar: audit findings and remaining work

The source audit of `1408811` looked at the combat path in all three modes (Solo: `SoloMatchController` → `WeaponStateMachine` → `CombatPresenter`; Drone: `DroneSoloSim.gun` → `drainCombatEvents` → `DroneSoloController.pumpCombat` → presenter; AR multiplayer: `ArController.fire/fireColor` → host `GameEngine` or client prediction → `presentShot` / `presentResolution` → presenter). It also covered audio (`SoundEngine.kt`, `WeaponAudio.kt`), effects (`CombatFxPool`, `CombatFxLayer`), the viewmodel (`Stage3D.kt`), the debug range, lint output and the test suites. There are no TODO, FIXME or HACK markers in `app/src` or `core/src`.

Status words: IMPLEMENTED, AUTOMATED PASS, BUILD PASS, DEVICE PASS, UNVERIFIED, BLOCKED.

## Defects found and fixed in this pass

| # | Pri | Finding (evidence) | Fix | Files | Status |
|---|---|---|---|---|---|
| D1 | P1 | `CombatAudioEngine` kept its voice and sample bookkeeping in unsynchronized `HashMap`/`ArrayDeque`. `ArController.sampleThermalIfDue` runs on the GL thread and calls `sound.coolingAlert()` while the main thread plays combat audio. That is a data race, so a concurrent modification could corrupt the voice queues. | Every method that touches the bookkeeping is now `@Synchronized` | `audio/SoundEngine.kt` | IMPLEMENTED, BUILD PASS; the race itself is UNVERIFIED on a device |
| D2 | P1 | Clipping risk in the combined mix. With the old gains, a simulated worst case (full-auto, max jitter, impact and hit tick on every round, a damage cue every 8th round) peaked at **+1.15 dBFS** for AR-556 | `masterGain` 0.85 → 0.78, damage cue 0.8 → 0.55. The same simulation now peaks at **-0.66 dBFS** | `audio/SoundEngine.kt`, `tools/audio/mix_headroom_sim.py` | IMPLEMENTED; measured offline. On-device loudness is UNVERIFIED |
| D3 | P1 | Every client `game_state` wiped the local ammo and reload prediction. A snapshot sent before the host processed our shot restored spent ammo locally, which allowed an extra shot the host refused but that still showed fire feedback. Client manual reload audio also waited for the next snapshot (up to about 250 ms) | `ClientPrediction.reconcile`: a young prediction survives stale snapshots, expires after 600 ms, never adds ammo, and gives way to the host's reload timing. The client manual reload starts its presentation immediately | `ar/ClientPrediction.kt`, `ar/ArController.kt` | AUTOMATED PASS (`ClientPredictionTest`, 6 tests). Multi-device: UNVERIFIED |
| D4 | P2 | `CombatFxLayer` invalidated its canvas every frame even with no live effects, so an idle combat screen kept redrawing | Redraws only while effects are alive (plus one clearing frame) | `ui/fx/CombatFxLayer.kt`, `core/.../CombatFxPool.kt` | IMPLEMENTED, BUILD PASS; the frame-time gain is UNVERIFIED |
| D5 | P2 | Five synthesized legacy sounds (`laser_shot`, `hit_confirm`, `hit_blocked`, `elimination`, `damage`) were packaged but no longer referenced. Checked with lint and grep | Deleted; `tools/make_sounds.py` no longer writes them | `res/raw`, `tools/make_sounds.py` | AUTOMATED PASS (`DebugReleaseSeparationTest.legacyLaserSoundIsGone`) |

## Quality work done in this pass

| Item | What | Status |
|---|---|---|
| Magazine reload motion | 12 of the 15 GLBs have a separate `magazine` node. It now drops out at MAG_OUT, is hidden while the new one is fetched, and seats exactly at MAG_IN, using the same stage fractions as the reload audio (`MagazineChoreography`). Anvil and Hammer-12 have no separate node. Kodiak's node is a small latch, not the cylinder. Those three keep the whole-gun animation | AUTOMATED PASS (`MagazineChoreographyTest`, 4 tests), BUILD PASS; looks UNVERIFIED (Filament can't render on the JVM) |
| Muzzle-attached effects | When the 3D gun is visible, the stage projects the muzzle (model +Z bore, front of the bounding box) to the screen each frame, and the flash and tracer start there. Otherwise they fall back to the old anchors | AUTOMATED PASS (`MuzzleTrackerTest`, 3 tests); alignment on screen UNVERIFIED |
| Debug range | Shows fps, last event id, last sample played, fire dispatch time, loaded, missing and not-ready counts, and effect pool usage | BUILD PASS |
| CI | The workflow now runs on every PR (any base), adds lint, an unsigned release build, and a check that the debug range is absent from the release manifest | Local edit only, **not pushed**: GitHub results UNVERIFIED |

## Remaining work

| Pri | Item | Why it remains | Evidence needed to close |
|---|---|---|---|
| P0 | Physical-device test of everything combat-related (install, launch, 15 weapons in the debug range, Solo, Drone, AR lifecycle) | No phone is reachable from the cloud workspace; device access needs your approval | `REALWAR_DEVICE_TEST_REPORT.md` filled from a real run, with logcat |
| P0 | Two-phone multiplayer (host/join, combat, reload sync, disconnects) | Needs two phones on one Wi-Fi | Session log from both phones |
| P0 | CI on GitHub | The workflow change is unpushed (pushing needs your approval) | A green Actions run on PR #2 |
| P1 | Listening test: are the weapons distinct, is reload timing right, is anything harsh or repetitive, is the volume comfortable | Needs human ears | Your notes per weapon |
| P1 | Tap-to-audio latency | Needs hardware (high-speed video or loopback) | Method plus numbers |
| P1 | FPS, memory, thermal and battery over 30 minutes | Needs a device and profiler | `REALWAR_PERFORMANCE_REPORT.md` measurements |
| P1 | Check the muzzle projection on the three oldest models (`mk17`, `raptor`, `hornet`, from `build_models.py`) | Their bore might not sit exactly on y = 0 | A screenshot with the 3D gun visible |
| P1 | The AR HUD reload bar still follows the host snapshot, while client reload audio now starts at the request | The HUD wasn't changed, to avoid a UI change | Device check; if the mismatch is visible, drive the bar from the prediction |
| P2 | 187 lint warnings (unused-resource false positives from name-based audio loading, `UseKtx`, dependency updates, 3 `scheduleAtFixedRate` uses) | None are errors; dependency bumps are out of scope for stabilization | — |
| P2 | Freesound assets come from HQ MP3 previews | Original WAVs need a Freesound login; the auth wall wasn't bypassed | Your Freesound login, if you want them re-sourced |
| P2 | Weapon parts beyond the magazine (slides, bolts, pump, cylinder) don't move | The models have no such nodes | Regenerate the models with separate nodes (`tools/ui3d`) |
| P3 | Burst mode for MK-17, elimination mode, internet relay | Design decisions you haven't approved | Your decision |
