# Device test report

**Status: BLOCKED / UNVERIFIED. No physical device has tested this build.**

`adb devices -l` in the cloud workspace lists no devices: a phone can't be attached to a cloud container. Testing on your Pixel 11 needs one of these:
1. You install the APK and run the steps below yourself, or
2. You approve a session on your Mac with the phone connected over USB, so the commands run there.

No result below may be marked DEVICE PASS until it was actually observed.

## Install

```
adb install -r RealWar-Combat-Alpha-Checkpoint-debug.apk
adb shell am start -n com.realwar.app.debug/com.realwar.app.MainActivity
```
The application ID is `com.realwar.app.debug` (debug suffix). Check the launcher activity with `adb shell cmd package resolve-activity --brief com.realwar.app.debug`.

Debug combat range (debug builds only):
```
adb shell am start -n com.realwar.app.debug/com.realwar.app.debug.CombatRangeActivity
adb logcat -s CombatAudio Stage3D AndroidRuntime
```
Instrumentation (needs the device): `./gradlew :app:connectedDebugAndroidTest`

## Checklist (fill in from a real run)

| Area | Steps | Result |
|---|---|---|
| Device | model, Android version, ARCore version (`adb shell dumpsys package com.google.ar.core \| grep versionName`) | UNVERIFIED |
| Startup and permissions | first launch, camera permission allow and deny | UNVERIFIED |
| Debug range: 15 weapons | for each weapon: fire, hold, empty, reload, cancel reload (switch weapon mid-reload), check counters (`missing 0`, `notReady 0` after one second) | UNVERIFIED |
| Debug range: materials and outcomes | every material × HIT/KILL/MISS_SURFACE/MISS_AIR/BLOCKED/SHIELD/DRONE | UNVERIFIED |
| Listening | weapons distinct? reloads in time? harsh or repetitive full-auto? comfortable volume? | UNVERIFIED (needs your ears) |
| Solo training | 1 full match; pause/resume; app to background mid-reload | UNVERIFIED |
| Magazine animation | in Solo with the 3D gun: magazine drops and seats with the reload sounds (12 weapons) | UNVERIFIED |
| Muzzle flash position | flash at the rendered barrel tip, hip and ADS | UNVERIFIED |
| AR Drone | 1 run; tracking loss; rotate; background/foreground | UNVERIFIED |
| AR multiplayer | 2 phones: host, join by code and tap, match, reload, disconnect host and client | UNVERIFIED (needs a second phone) |
| Stability | 30 minutes of play, no crash; `adb shell dumpsys meminfo com.realwar.app.debug` at start and end | UNVERIFIED |
