# Combat audit (before the overhaul)

Audit of branch `claude/project-thread-jotx3c` at `7934404`, read before any change. "Before" describes what the code actually did; "Change" is what this overhaul did about it.

## How shots worked

There were three separate fire paths with no shared code:

| Mode | Where | Ammo / reload owner | Fire feedback |
|---|---|---|---|
| Solo training (bots) | `game/SoloMatchController` | core `GameEngine.tryFire` (auto-reload on empty) | `sound.fire()` + Canvas muzzle flash + a muzzle-to-crosshair line in `SoloGameScreen` |
| AR drone solo | `drone/DroneSoloSim` + `DroneSoloController` | the sim's own `ammo` / `reloadEndMs` fields | `sound.fire()` + laser tracer and muzzle block in `DroneSoloArt.drawArShotFx` |
| AR multiplayer | `ar/ArController` | host `GameEngine` (authoritative over the network), clients predict | `sound.fire()` + a thick orange line from the bottom edge to the reticle in `ArScreen.ArReticle` |

## Findings

1. **One sound for every gun.** `SoundEngine.fire()` played `laser_shot.wav` with a random rate in 0.96 to 1.04 for all 15 weapons. There were no reload, empty, equip, casing or impact sounds. Hit, blocked, kill and damage were electronic beeps.
2. **Laser look.** All three modes drew a solid line from the bottom of the screen to the crosshair on every shot, which read as a laser beam.
3. **No material impacts.** A hit showed an X marker. A miss showed nothing, and nothing knew what a virtual target was made of.
4. **Reload had no stages.** The reload was a single timer. The viewmodel animated it (`WeaponStageView` keyframes), but no sound or event matched those keyframes.
5. **Three ammo implementations.** The drone sim kept its own magazine logic, separate from `GameEngine`, so there were two places where ammo math could drift apart.
6. **Fire mode metadata.** Every `WeaponSpec` had `autoFire = true` (an earlier request: hold-to-fire on every gun). There was no weapon class, fire mode or reload type to drive per-weapon feel.
7. **Feedback wasn't deduplicated.** In multiplayer the client played `hitConfirm()` as soon as it *sent* a claim, before the host accepted it, and could play again on the ack.
8. **Lifecycle.** No audio focus, and no stopping of in-flight sounds on pause or match end.
9. **Haptics.** These were fixed waveforms in `SoundEngine`, with no per-weapon profile and no rate limit during full-auto fire.

Things that already worked and were kept: host-authoritative ammo and reload in multiplayer, the `GameEngine` auto-reload rule, the spawn shield, the hit resolver, Filament viewmodel recoil and reload choreography, every balance value and the weapon order (`Weapons.all` is the network index).

## Planned changes (all done; see COMBAT_TEST_REPORT.md)

- A `core/combat` package with a deterministic `WeaponStateMachine`, `ReloadTimeline` (one schedule for ammo, audio and animation), `CombatEvent`s with unique shot ids, a feedback planner, a deduper and FX profiles per weapon class.
- `WeaponSpec` gains `weaponClass`, `fireMode` and `reloadAction`, plus `combatConfig()`. Balance numbers are unchanged.
- Solo and drone modes run their ammo through the state machine. In multiplayer, ammo stays with the host engine, and the client presents only accepted shots.
- `CombatPresenter` turns events into audio, haptics, flash, tracers, recoil and impacts, the same way in every mode.
- `CombatAudioEngine` uses a preloaded SoundPool with voice groups, panning, distance attenuation and audio focus.
- 127 CC0 assets, normalized, with a reproducible build script and credits.
- Laser lines are removed and replaced by narrow warm tracers drawn from a bounded particle pool.
- A debug-only combat range, plus tests for every weapon.
