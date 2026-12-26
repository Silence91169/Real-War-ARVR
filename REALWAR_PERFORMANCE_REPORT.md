# Performance report

**No on-device measurements exist.** FPS, frame times, memory, thermal, battery and tap-to-audio latency are all UNVERIFIED.

## What was measured (offline, cloud workspace)

| Item | Value | Method |
|---|---|---|
| Debug APK size | 101,023,336 bytes before the docs commit (see final report for the packaged build) | `stat` |
| New audio in APK | 127 OGG files, 1,318,131 bytes; all decoded into SoundPool memory per weapon at match start | `ffmpeg` decode + sum |
| Worst-case combined audio peak | -0.66 dBFS (was +1.15 dBFS) | `tools/audio/mix_headroom_sim.py` |
| Effect pool bound | ≤ 256 live effects over 5,000 simulated frames | `WeaponCombatMatrixTest.fxPoolStaysBoundedUnderSustainedFire` |
| Fire dispatch time | shown live in the debug range (`dispatch … ms`). This is accept-to-`SoundPool.play` time, **not** audible latency | instrumentation only |

## Changes made for performance, with evidence

- The effects layer no longer redraws when idle (D4 in `REALWAR_REMAINING_WORK.md`). The benefit hasn't been measured.

## How to measure on the Pixel (proposed)

- FPS / jank: `adb shell dumpsys gfxinfo com.realwar.app.debug framestats` before and after a 60 s fight; the debug range fps counter.
- Memory growth: `adb shell dumpsys meminfo com.realwar.app.debug` every 5 minutes over 30 minutes.
- Thermal: `adb shell dumpsys thermalservice` (the app also logs `thermal_cooling_engaged`).
- Tap-to-audio latency: film the screen and the speaker at 240 fps and count frames from touch to the waveform onset. Or use a loopback mic and the debug range. Report the method alongside the number.
