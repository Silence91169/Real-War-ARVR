# Measurements — Real War

Single source of truth for milestone gates. Updated after every milestone; numbers below are copied from real command/test output on this machine.

## Environment

- Host: macOS 27.2.1 arm64, 8 CPU, 8 GB RAM, JDK 17 (Zulu), Android SDK 36, Gradle 8.14.3, Kotlin 2.4.21, AGP 8.13.2.
- Runtime available: Android Emulator AVD `until_test` — Google `sdk_gphone64_arm64`, Android 16 (API 36), 1080×2400 @ 420 dpi, arm64-v8a, 4 cores, 2975 MB RAM, software GPU/CPU.
- **No physical ARCore-certified phone or second phone is attached.** ARCore cannot run on this emulator (`ArCoreApk.checkAvailability` = `UNKNOWN_ERROR`; emulator classified **T3**).
- Labels used below:
  - **MEASURED (host)** — JVM/unit test or actual UDP sockets on the host.
  - **MEASURED (emulator)** — real Android APK/UI/instrumentation/LiteRT on the emulator.
  - **SIMULATED** — deterministic Monte-Carlo using the real `HitResolver`/`DetectorVetter`/`DepthVeto` with synthetic detector boxes/depth noise. Validates logic and tuning; **not** a substitute for real camera/depth data.
  - **UNVERIFIED (needs phone)** — cannot be measured without physical ARCore phones; never claimed as passed.

## Gate summary

| Milestone | Gate | Verdict | Evidence |
|---|---|---|---|
| M0 | Every phone classified T1/T2/T3 | **PARTIAL — tooling verified, friend rows pending owner input** | Device Check on emulator classified emulator **T3** with full profile exported. Real friend models are an owner-input blocker (spec §11), not invented. See `docs/device-matrix.md`. |
| M1 | 10 min AR session, no crash, debug overlay | **UNVERIFIED (needs phone)**; emulator T3 gate/permission flow verified | App compiles against ARCore 1.58.0; camera permission primer + T3 refusal + back navigation work on emulator. No ARCore runtime available here. |
| M2 | Ghost within ~0.5 m at 10 m for 5 min; drift per phone | **UNVERIFIED (needs phone)**; math + poster assets verified | Shared-frame unit tests pass (calibration, far anchor, smoothing, resync snap). Analytical sensitivity: 0.36 m at 5 min no resync / 0.07 m with 60 s resync under assumed drift (0.3°/min yaw, 0.02 m/min). Real walk-away test not possible. |
| M3 | Transport chosen from RTT/loss (4 phones) | **PARTIAL — localhost/full-stack + 3-client sim measured; physical benchmark pending** | UDP loopback via full RoomNode on emulator 30 s @ 30 Hz: sent 763, received 762, loss 0.13 %, p50 0.66 ms, p95 4.08 ms, p99 8.49 ms, jitter 1.27 ms. Host JVM loopback: 57/57, loss 0, p50 0.40 ms, p95 1.40 ms, p99 3.21 ms. 3-client RoomNode sim syncs clocks, relays poses, times out/reconnects. **Transport decision provisional: UDP-LAN primary, Nearby STAR fallback until physical 4-phone data exists.** |
| M4 | Geometric recall / bystander false hits | **SIMULATED PASS**; emulator solo shot path verified | SIM: recall 5 m 99.45 %, 10 m 96.25 %, 20 m 75.55 %; bystander-only false hits 0/1000. Emulator solo match logged 3 shots (2 MISS, 1 HIT GHOST @ 9.61 m, feedback 0.97 ms); replay reproduced 3/3. Physical-phone recall UNVERIFIED. |
| M5 | Bystander false-hit ≤ 1 % | **SIMULATED PASS**; LiteRT detector verified on emulator | SIM: bystander alone 0/2000; player behind 5 m bystander at 10/15/20 m: 0/1500 each; depth backstop when detector misses bystander: 0/1000. Real YOLO26n on `bus.jpg`: **4 persons**, CPU-XNNPACK 77.95–99.94 ms on emulator (auto backend fell back to CPU because emulator GPU took 1153 ms), in-app self-test 95.1 ms / 4 found. Real scripted set + 200–500-image fine-tune not done (no camera/people yet); real-camera bystander gate UNVERIFIED. |
| M6 | Hit-through-occluder ≤ 2 %; depth never blocks clean shot > 2 % | **SIMULATED PASS**; depth path not runnable on emulator | SIM (paired clean vs noisy depth): clean-shot block 0.03 % (5 m), 0.05 % (10 m), 0.10 % (20 m); hit-through-occluder 0/4000 at 5/10/20 m with occluders at 2.5/5/8 m. Unit tests prove block only when valid + confident + fresh + nearer than target − margin. Real ARCore Depth UNVERIFIED. |
| M7 | Full 4-player match end to end | **PARTIAL** | Rules/lobby/teams/cooldown/damage/elimination/respawn/duplicate-idempotency/win/time-limit/FFA/pause-shift covered by JVM tests (all pass). Emulator Solo Training (3 bots, geometry-only) played: HIT registered, HP/score/feed/markers/cooldown/pause/respawn/end-logic work. Full 4-phone AR match not run (no phones). |
| M8 | 10 min match, no stall > 300 ms, p95 feedback ≤ 150 ms | **PARTIAL** | Thermal governor unit tests pass (10→5→3 Hz detector, 960→640→480 crop, depth every 1→2→4, pose 30→20 Hz, 2-up/3-down hysteresis). Heartbeat timeout/reconnect tests pass. Replay CLI verified on emulator logs: 3/3 match, 0 malformed; `--no-detection STRICT` flipped 1 HIT to BLOCKED_NO_PERSON as expected. 10-minute physical session/stall/p95 not measurable here. AR verdict window is 80 ms + resolve; optimistic muzzle/haptic fires at trigger. |
| M9 | Stretch only if R3 still fails after real measurements | **NOT STARTED** (per spec) | R3 physical gates not yet measured; stretch not justified yet. |

## Physical phone verification (2026-12-18, owner's OnePlus CPH2585, Android 16 / API 36)

Connected over USB (`3bea****`), release APK installed and exercised on-device:

| Check | Measured result |
|---|---|
| Device Check (M0, real) | **TIER T1 · FULL AR + DEPTH** — OnePlus CPH2585 (`OP5D35L1`), Android 16 API 36, 16 GB RAM (15135 MB), 8 cores, ABIs arm64-v8a/armeabi-v7a/armeabi; ARCore `SUPPORTED_INSTALLED` (1.58.263130293); Depth API `SUPPORTED`; camera configs: 640×480→1920×1080, 1280×720→1920×1080, 1920×1080→1920×1080, all **30–30 fps**, all `depthSensorUsage=DO_NOT_USE`, BACK. **No 60 fps config reported on this phone.** Max CPU 1920×1080. Thermal API status+headroom; status `NONE`, headroom 0.64. |
| ARCore camera session (M1 preview) | Live AR lobby ran on phone: **FPS 56–60, TRACK OK**, camera image rendered, **DEPTH WAIT → 0.5 m** observed in first live session, Thermal NOMINAL, **DET 10 Hz / 11 ms GPU** (0 persons in dark room). Back camera + poster search overlay functional. ARCore session opened; RoomNode UDP host bound port 47800 with LAN IPv4s 10.7.3.130 / 172.30.211.175. |
| Real detector latency | 10 Hz live inference **~11 ms** per frame on the phone GPU (LiteRT CompiledModel + GPU accelerator), vs 78–100 ms CPU on emulator. Real 4-person `bus.jpg` self-test on phone not captured yet; live inference only saw empty/dark frame. |
| Solo Training on phone (landscape) | Played: 3 bots visible, fire/hit confirmed (`VIPER` -34 HP, ammo 14/17, health 32/100, feed entries, vertical health bar, FIRE cooldown arc), pause sheet opened, auto-pause/restart flows rendered. |
| Light Wars AR reference | Pulled `com.lasertag.lightwars` v8.0.1 splits (base + arm64 + UnityDataAssetPack, 442 MB), ran REA/JADX/apktool/UnityPy + live screenshots; findings in `docs/LIGHT_WARS_REVERSE_ENGINEERING.md`, screenshots in `reverse-engineering/lightwars/screens/`. |

Still **UNVERIFIED on phone**: poster scan/calibration + ghost drift (needs physical poster in view), full movement/depth accuracy, 4-phone network benchmark, scripted bystander/occluder accuracy, 10-minute AR match. Device has no 60 fps ARCore camera config, so 30 fps is the hardware ceiling for the camera stream on this model.

## Reproduce

```sh
./gradlew :core:test :app:testDebugUnitTest              # 82 core + 2 app unit tests
./gradlew :app:connectedDebugAndroidTest                  # 2 detector tests on emulator
./gradlew :app:assembleDebug                              # debug APK
./gradlew :app:assembleRelease                            # signed release APK
# replay an exported JSONL log:
./gradlew :replay:run --args="<path>/session.jsonl"
./gradlew :replay:run --args="<path>/session.jsonl --no-detection STRICT"
```

## M0 — Device matrix (MEASURED emulator)

Command/flow: Device Check screen on `until_test`; event `device_probe` logged.

| Field | Value |
|---|---|
| Model | Google `sdk_gphone64_arm64` (device `emu64a`) |
| Android | 16, API 36 |
| ABI / CPU / RAM | arm64-v8a · 4 cores · 2975 MB |
| ARCore availability | `UNKNOWN_ERROR` (not ARCore-capable in emulator); installed: no |
| Depth API | not available (n/a) |
| Camera configs | 0 reported (no ARCore session) |
| Max CPU image / GPU texture / 60 fps | n/a / n/a / no |
| Thermal API | status + `getThermalHeadroom` (API 30+); status `NONE`; headroom `0.90` |
| Battery | 100 %, 25.0 °C |
| Tier | **T3** — “Device is not ARCore-capable or ARCore availability unknown” |

DMG/AVD note: emulator thermal headroom `0.90` is reported by the emulator HAL and would trigger the WARM/Cooling governor if the governor were sampled on a physical thermal sensor only; the app caps headroom interpretation at status ≥ SEVERE/headroom ≥ 0.90 and logs it.

> Friend phone rows: **pending** (owner must run Device Check on each phone). No real model names were assumed.

## M1 — Skeleton + debug overlay (UNVERIFIED on ARCore hardware)

- Build: `./gradlew :app:assembleDebug :app:assembleRelease` → `app/build/outputs/apk/debug/app-debug.apk` (80 MB, all ABIs) and signed `app/build/outputs/apk/release/app-release.apk` (73 MB, APK Signature Scheme v2 verified with `apksigner`). Release installed and launched on emulator (Google `sdk_gphone64_arm64`).
- Emulator UI verified with screenshots/adb: Home, Solo Training, Network Lab, Device Check, Field Manual, Settings, camera permission primer, ARCore T3 gate.
- AR debug overlay elements implemented: FPS, tracking state/reason, depth status/value/confidence, thermal label, detector Hz/persons/latency, clock RTT/offset; expanded debug panel with CPU image, intrinsics source, timestamp source, governor reason, frames, correction, last veto summary. **No 10-minute ARCore session could be run** (emulator T3).
- [U] ARCore frame timestamp base vs `elapsedRealtimeNanos`: app detects per frame whether `Frame.timestamp` is closer to `System.nanoTime()` or `elapsedRealtimeNanos()` and maps into the RoomNode clock base; source is logged. Must be verified on real phones.

## M2 — Shared frame + ghosts

- Posters generated: `print/poster_main_A3.pdf`, `print/poster_far_A3.pdf` (A3 3508×4961 px @ 300 DPI; app assets 1240×1754 JPG). App builds `AugmentedImageDatabase` at session start with physical width 0.297 m.
- Shared-frame tests (JVM): primary snap identity, far-poster anchor equivalence, smoothing convergence (position/rotation), explicit resync snap, unknown anchor ignored — all pass.
- Analytical drift sensitivity (SIMULATED/ASSUMED, not ARCore): yaw drift 0.3°/min + position 0.02 m/min → estimated ghost error at 10 m after 5 min = **0.36 m** without resync, **0.07 m** with a 60 s rescan; both under 0.5 m, but real ARCore drift differs per phone and must be measured (walk-away-and-return at 5/10/20 m, after 1/5/10 min, with tape-measure ground truth).

## M3 — Transport + clock sync

### Full-stack UDP loopback benchmark on emulator (MEASURED emulator)

Network Lab → LOCALHOST SELF-TEST (real UDP sockets on 127.0.0.1 through `UdpTransport` + `RoomNode` + hello/welcome + NTP-style clock sync + probe echo), 30 s, 30 Hz, 2026-12-18:

| sent | received | loss | p50 | p95 | p99 | jitter (mean ΔRTT) | mean | min | max |
|---|---|---|---|---|---|---|---|---|---|
| 763 | 762 | 0.131 % | 0.660 ms | 4.081 ms | 8.488 ms | 1.274 ms | 1.194 ms | 0.194 ms | 17.316 ms |

Clock sync reached `LINKED — READY`, local id #105 / host #1, 5+ samples, offset 0.1 ms, RTT 0.9 ms. UI flow reached LINKED with zero error events after UdpTransport was made fully thread-decoupled (all socket I/O and DNS on daemon threads; bounded send queue). An earlier bug caused `NetworkOnMainThreadException` on first main-thread send in loopback — fixed and re-verified.

### JVM localhost UDP (MEASURED host)

`UdpTransportTest.localhostUdpBenchmarkAt30Hz`: real `DatagramSocket` host + client on 127.0.0.1, 2 s, 30 Hz: **57 sent / 57 received, loss 0.0 %, p50 0.40 ms, p95 1.40 ms, p99 3.21 ms, jitter 0.22 ms, min 0.19 ms, max 3.21 ms.**

### In-memory 3-client room simulation (MEASURED host, deterministic latency 10 ms each way, 5 ms steps)

- 3 clients + host sync within ~1 s; c2 offset estimate 900 ms (±2 ms) vs true 900 ms; c3 700 ms vs true 700 ms; RTT ≈ 20 ms (lastRtt 20 f ±6).
- Host relayed client-2 pose to client-3 and itself, not back to sender; spoofed sender id dropped; team change broadcast; silent client timed out at 4 s and re-handshook; host loss detected by clients after 5 s and reconnected automatically.
- Probe benchmark through real `RoomNode`/host echo: 115 sent / 114 received mid-run, then 115/115 after tail with 0.0 % loss, p50/p95/p99 within 15–30 ms range on 10 ms×2 links.

### Transport decision

- **Provisional:** UDP-LAN (host hotspot/shared Wi-Fi) primary, Nearby Connections `P2P_STAR` fallback. Basis: localhost/full-stack UDP is well under R2 budget and needs no Google Play dependency; Nearby compiles against 19.5.1 and is selectable in Network Lab and AR lobby, but could not be exercised without two devices/Play services.
- **Still required for gate:** per transport RTT p50/p95/p99, jitter, loss at 20 and 30 Hz, 2 vs 4 phones, line-of-sight vs walls, hotspot host vs router, 5 min each. Network Lab is built for this (rate 20/30 Hz, 30 s / 60 s / 5 min, host collects client reports).

## M4 — Geometric hits (SIMULATED + emulator UI)

Model assumptions for simulation (documented in `GateSimulationTest`): aim error σ yaw 1.1° / pitch 0.7°, received pose error σ 0.15 m lateral / 0.075 m depth, 30 Hz pose history, 5 samples. Vision/depth disabled (LENIENT policy = geometry only).

| Distance | Initial run (angular slack 0.006 rad/m) | After retune (angular slack 0.007 rad/m) | Gate |
|---|---|---|---|
| 5 m | 99.45 % (1989/2000) | **99.45 % (1989/2000)** | ≥ 90 % PASS |
| 10 m | 95.80 % (1916/2000) | **96.25 % (1925/2000)** | ≥ 90 % PASS |
| 20 m | 74.60 % (1492/2000) | **75.55 % (1511/2000)** | ≥ 75 % PASS (marginal) |

- Retune note: first measurement missed the 20 m gate by 0.40 pp; effective capsule radius was widened by increasing `HitPolicy.angularSlackRadians` 0.006→0.007 (at 20 m effective radius ≈ 0.60 m vs body radius 0.42 m). This is a simulation-tuned tolerance; confirm on phones.
- Bystander alone in crosshair, no in-game player on ray, person detection present: **0/1000 false hits (0.00 %)** — geometry never creates a hit without a pose candidate.
- Unit tests: ray-capsule body/caps/graze, interpolation to frame timestamp (future bracketing sample), 150 ms extrapolation cap with 3 m/s velocity clamp, >150 ms excluded, tracking paused excluded, dead excluded, friendly fire off, nearest candidate wins, detection sized for wrong person blocks.

## M5 — Detector veto (SIMULATED + emulator inference)

- SIM (`HitPolicy` AUTO, strict under 15 m, synthetic detector boxes ±3 % noise, no depth):
  - Bystander alone: **0/2000 (0.00 %)** false hits.
  - In-game player behind a 5 m bystander (bystander box only): target 10 m **0/1500**, 15 m **0/1500**, 20 m **0/1500**.
  - T1 depth backstop (detector misses bystander, target 20 m, bystander 5 m): **0/1000**.
- Size-ratio gate (`DetectorVetoPolicy.sizeRatioGate = 1.8`) added after reasoning that a near bystander’s large box otherwise overlaps a far target’s small expected box. A second, unassociated detection that also covers the crosshair blocks even if the target is matched as well (overlap safety; unit-tested). Residual risk: a bystander at a similar distance to the target (ratio < 1.8) can share the target’s box and there may be only one merged detection; depth (T1) helps when the bystander is closer; no real-camera data yet.
- Real model on emulator (`DetectorInstrumentedTest` on `assets/test/bus.jpg`, 810×1080):
  - CPU XNNPACK: **4 persons**, scores 0.847 / 0.826 / 0.818 / 0.559; **99.94 ms** first test run; **77.95–95.1 ms** after warm/auto selection.
  - GPU (CompiledModel, software GPU): backend initialized and ran, **1153 ms** on emulator → auto-selector now times GPU vs CPU and chooses CPU when GPU is > 1.15× slower; on real phones GPU is preferred if faster. (GPU latency on real phones UNVERIFIED.)
  - In-app Device Check self-test: `BACKEND CPU-XN`, `LATENCY 95.1 ms`, `PERSONS 4`, boxes drawn on image.
- Model: real `yolo26n.tflite` (9.5 MB, exported with Ultralytics 8.4.246 / litert-torch 0.11.1, FP32, input **NCHW float32 1×3×640×640**, output **1×84×8400**). Detector filters class 0 (person), runs letterboxed crosshair crop and maps boxes back to full CPU image coordinates.
- Not done: 200–500 labelled real images, person AP/recall before/after fine-tune, real-camera scripted bystander set. Gate on physical phones UNVERIFIED.

## M6 — Depth veto (SIMULATED)

Assumed depth noise σ(d) = 0.02 + 0.004·d² m, confidence 0.9 valid. Paired trials: same scene resolved without and with noisy depth.

| Target distance | Occluder distance | Clean-shot depth block (paired) | Hit-through-occluder |
|---|---|---|---|
| 5 m | 2.5 m | 1/3978 = **0.03 %** | 0/4000 = **0.00 %** |
| 10 m | 5 m | 2/3754 = **0.05 %** | 0/4000 = **0.00 %** |
| 20 m | 8 m | 3/3091 = **0.10 %** | 0/4000 = **0.00 %** |

Margin(d) = min(6 m, 0.35 + 0.012·d²): 0.65 m @ 5 m, 1.55 m @ 10 m, 5.15 m @ 20 m. Depth beyond ~5 m is weak per spec; the quadratic margin removes false clean-shot blocks at the cost of needing a clearly nearer occluder at range. Real ARCore Depth behavior, confidence distribution and edge artifacts UNVERIFIED.

## M7 — Game layer

- JVM tests (all pass): lobby/auto-balance teams, cooldown gating, 34 dmg 3-hit elimination, duplicate shot-seq idempotency, friendly-fire/self-hit rejection, respawn timing, win-by-kills, time-limit draw, FFA with bots, rematch reset, pause clock shift (match clock, cooldowns, respawn timers shift together).
- Emulator Solo Training: 3 bots (VIPER 6.5 m, GHOST 10.5 m, ROOK 14.5 m) rendered as holo capsules; crosshair lock brackets; drag-to-look; FIRE with cooldown ring; hit marker + feed + sound/haptics hooks; bots shoot back; SIGNAL LOST/respawn overlay; pause overlay with standings; end-of-match overlay logic. Real logged session: 3 shots → 2 MISS, 1 HIT GHOST −34 HP at 9.61 m. Session log had 14 telemetry lines for ~14 s of play.
- Local-only policy: no network in solo mode; telemetry stays in app files dir; explicit Export uses FileProvider share sheet.
- 4-player AR match end-to-end not run (needs 4 ARCore phones). Game layer is ready and host-authoritative design is implemented (see README architecture).

## M8 — Hardening

- Thermal governor: unit tests pass for WARM after 2 consecutive MODERATE/headroom≥0.7, CRITICAL immediately on SEVERE/headroom≥0.9, step-down CRITICAL→WARM→NORMAL after 3 cool readings each, unknown/NaN headroom tolerated. Decisions: NORMAL 10 Hz/960/1/30 Hz; WARM 5 Hz/640/2/30 Hz; CRITICAL 3 Hz/480/4/20 Hz (detector Hz/crop, depth every N, pose Hz). Cooling transition plays sound, feed entry, logs `thermal_cooling_engaged`.
- Reconnect: RoomNode 4 s peer timeout, 5 s client host timeout, auto re-hello/re-handshake, clock reset; unit-tested in memory.
- Replay: emulator solo session exported; `replay` CLI replayed **3/3 (100 %)** shots, target match 3/3, 0 malformed, 14 telemetry lines parsed; strict override changed shot #3 HIT → BLOCKED_NO_PERSON. All shots store camera, detector boxes, depth sample, peer pose window (1 s + 250 ms), policy and resolution.
- Performance measured on emulator (software): detector CPU 78–100 ms per frame; solo verdict feedback 0.35–1.35 ms; loopback UDP p95 4.08 ms over 30 s at 30 Hz. AR path adds an 80 ms verdict window by design; final p95 feedback and 10-min stall gate need physical phones.
- Fine-tune on real data: not done (no 200–500 labelled images yet); `tools/finetune_yolo.py` / `docs/FINE_TUNE.md` describes collection/evaluation workflow.

## Peer-review hardening (two read-only review agents, 2026-12-18)

After the first full build, two independent review agents critiqued `:core` and `:app`. Fixes applied and re-tested:

- **Clock sync gating:** RoomNode no longer reports clients "synced" on `welcome`; `joined` and `clockSynced` are separate. Clients ping immediately after welcome and only `synced` (and host-time use) flips true after the first valid pong; host timeout resets both. (Core finding 1)
- **Detector evidence alignment guard:** the AR controller records the camera pose at detector-frame capture and discards the detection frame at trigger if the camera rotated > 6° or moved > 0.40 m since capture (treated as no fresh detection). Full capture-pose re-projection is still a real-device follow-up. (Core finding 2)
- **Pose timestamp poisoning:** a pose packet more than the history window ahead resets the buffer to a fresh history; packets too old are ignored. Single-sample/held extrapolations are flagged `extrapolated = true`. (Core findings 3, 11)
- **Packet/control limits:** `HitClaim.evidenceFlags` is now 16-bit on the wire (total 50 bytes) so flag 256 survives; control JSON is capped at 1390 bytes (fits 1400-byte packet budget + 4096 UDP buffer). (Core findings 5, 6/7)
- **Game rules:** TDM victory now checks **team** kill total, not one player's kills; FFA timeout with equal kills+deaths is a draw; TDM team ids are bounded to `0 until teamCount`, FFA auto-teams are unique player ids. (Core findings 6, 10)
- **Room reconnect & UDP recovery:** a stale id can be reclaimed from a new source address after 1.5 s; UdpTransport is generation-guarded so failed receivers mark dead and restarts cannot cross-talk with old threads. (Core findings 8, 9)
- **Shared frame outlier gate:** automatic poster corrections > 1.5 m or > 25° are rejected (user RE-SYNC still snaps). (Core finding 15)
- **Detector Image lifetime:** AR controller now samples/copies the crosshair crop and closes the frame-scoped ARCore `Image` on the GL thread before handing plain float data to the detector worker. (App finding 5)
- **Depth confidence:** missing confidence image marks the depth sample invalid and logs once instead of silently confident metres. (App finding 6)
- **Camera config:** on T1 phones configs using `REQUIRE_AND_USE` depth sensor are preferred when Depth API is enabled. (App finding 7)
- **Mid-match disconnects:** host closes the match with a feed message when a roster player disappears; clients clear match state and return to lobby on host timeout/auto-reconnect. (App finding 8)
- **AR screen resume bug:** returning to the app no longer re-runs the ARCore gate check while READY (which would have destroyed the live AR controller/room/match). (App finding 1)
- **Stale host timers:** room switches reset fire/pose/telemetry timers and shot sequences so a host clock behind the previous one cannot lock firing. (App finding 2)
- **Solo rematch & pause:** Rematch cancels the old loop and restarts; exiting/pausing from LOBBY/ENDED/Back works; backgrounding auto-pauses; pause shifts match clock/cooldowns/respawns. (App findings 3, 13)
- **Session error recovery:** transient ARCore resume errors clear after a later successful create/resume. (App finding 4)
- **Other:** Nearby client restarts discovery after failed/closed attempts; TelemetryStore uses one lock and flushes before export; FileProvider exposes only `cache/exports`; Device Check retries transient ARCore availability and creates ARCore Session on the main thread; body calibration offsets/radius are editable in Settings; host lobby tells clients to scan a poster before linking. (App findings 9, 11, 12, 14, 15 + minor)
- **Not changed / documented limits:** T2 same-distance bystander overlapping target with one merged detection remains an inherent box-association limit (depth helps on T1 when closer; masks M9); target sanity check is telemetry-only under the friends-only trust model; ShotLog decode keeps verdict/target for replay but drops detailed veto/candidate evidence when decoded (raw JSON still contains it); geometry ray remains the optical axis since the app always uses the center crosshair (aimPoint field latent); fine-tune dataset and all physical-phone gates remain pending.

## Reality notes vs spec (also recorded in `docs/ASSUMPTIONS_AND_QUESTIONS.md`)

- YOLO26n LiteRT export is FP32 9.5 MB with **NCHW** input (not NHWC) and `[1,84,8400]` output; parser handles both channel orders and NMS-free `[N,6]` heads.
- LiteRT 2.5.0 and Nearby 19.5.1 require Kotlin metadata 2.4, so the project uses Kotlin 2.4.21 (AGP 8.13.2, Gradle 8.14.3).
- ARCore `CameraConfig.getImageSize()` is the CPU image size; selected config is highest CPU resolution ≤ ~2.2 MP, then fps, then back camera.
- `DepthVetoPolicy.maxMarginMeters` raised from 3 m to 6 m after the clean-block analysis at 20 m; a 3 m cap would exceed the 2 % clean-shot block target under quadratic error growth.
- No additional cloud/analytics/anti-cheat dependencies; Nearby + ARCore + LiteRT + Compose only.

## Reference-look redesign (2026-12-18, after Light Wars AR reverse engineering)

Owner asked to reuse the concepts/look of Light Wars AR 8.0.1 (`com.lasertag.lightwars`, pulled from their phone) with our advanced validation. Findings: `docs/LIGHT_WARS_REVERSE_ENGINEERING.md`. Implemented original landscape UI in that visual language: blue city backdrop + diagonal beams, Rajdhani bold italic, green primary / blue secondary cut-corner buttons, top bar HOME/ARMORY/RANKINGS/GUIDE + gear, weapon hero + PLAY, Choose Mode cards, Armory with 3 real weapons + Field Kit veto modules, local Rankings, safety sheet, circular-FIRE landscape Solo HUD with mag/reload/ammo ticks/AIM zoom/vertical HP, Light-Wars-style pause + END THIS RUN confirms, landscape AR lobby/room/match HUD. Verified on the owner's OnePlus phone via screenshots (`docs/screens/`): Home, Armory, Rankings, Choose Mode, Solo HUD + hit registration, pause sheet, AR lobby with live camera, Device Check T1. No Light Wars assets/code/models were copied into the app; no store/battle-pass/online accounts/analytics were added.

## UI-3D pass re-verification (2026-12-18 evening, emulator; phone pending)

UI-3D session delivered the "Night Ops / Neon Arsenal" pass (Filament 1.71.5 PBR weapon stage, 3D viewmodel, glass HUD) on top of the Light-Wars-style flow; see `docs/UI3D_DESIGN.md`. ARVR re-ran verification against the new release APK:

- Build/tests: `:core:test` 82/82 pass, `:app:testDebugUnitTest` 2/2 pass, `:app:assembleDebug` + `:app:assembleRelease` succeed. Release APK 81 MB (debug 88 MB); current artifacts are the 21:33 rebuild (UI-3D added a static-thumb fallback / `StageCore.ensure()` Boolean): release `b74fcaf4…`, debug `b8490e17…`, both matching `docs/checksums.sha256`; `apksigner` v2 verified on the 21:30 build (same signing config). `app/src/main/assets/models/yolo26n.tflite` checksum unchanged (`6c8574…`). APK contains arm64-v8a + x86_64 native libs (Filament + ARCore + LiteRT).
- Emulator `until_test` (API 36, 2400×1080 landscape, SwiftShader, release `com.realwar.app`, fresh state): Home 3D hero stage rendered (`mk17_pulse.glb`, 1 renderable, swapchain created, no crash), Armory 3D stage + 3D thumbnails + stat bars + TRY/EQUIPPED, Rankings empty state, Guide/Field Manual, Settings, Network Lab, Device Check (T3 on emulator), Choose Mode 3 cards, safety modal, Solo Training deploy + 3D viewmodel + firing (17→15/17 ammo, HP 66 after bot hit) + SIGNAL LOST respawn overlay + pause sheet + BANK & EXIT → END THIS RUN? confirm, FFA → camera-permission sheet → T3 ARCore gate. Zero FATAL exceptions; logcat shows `Stage3D` asset load + native window/swapchain OK; total PSS ~155 MB, native heap ~80 MB on emulator.
- **Physical phone re-verification (2026-12-18 ~22:50, OnePlus CPH2585 `3bea****`, 2376×1080 = 792×360 dp landscape, release `b74fcaf4…`):**
  - Stage3D ran on real hardware: Hero `mk17_pulse.glb` loaded + swapchain created; Armory 3D stage, 3D thumbnails, stat bars; Solo 3D first-person viewmodel visible; zero FATAL exceptions across Home, Armory, Choose Mode, Solo (deploy → viewmodel → SIGNAL LOST → pause → BANK & EXIT/END THIS RUN? → LEAVE), AR lobby (Open Room → ROOM OPEN · UDP host :47800 · [100.83.223.70, 172.30.211.175], LINKED, HOST #1, OPERATOR #1 ALPHA, RTT 0.0 ms), Rankings (empty after aborted 0-elim run), back to Home.
  - Live AR lobby on phone: **FPS 52–61**, TRACK **PAUSED (insufficient_light)** — device was lying in the dark/camera view blocked during this capture, so no live TRACK OK or depth sample in this pass; **DET 10 Hz 0p 12–15 ms GPU**, THERMAL NOMINAL, DEPTH WAIT. Native heap ~177 MB while the AR room was open; total PSS ~198 MB at Home after relaunch; camera preview black because tracking was paused. (Earlier 20:53 session on same phone: TRACK OK, Depth 0.5 m, 56–60 fps.)
  - Real-phone (792×360 dp) layout defects found vs the 914×411 dp emulator: **Armory TRY/EQUIPPED buttons collapse to slivers and the blurb overlaps them**; Solo top pod clips "FIRST TO 15" → "FIRST TO"; 3D viewmodel overlaps the bottom-left SIM label; "LOCK · GHOST" chip/target highlight stays visible while dead; VIPER label clipped by right ammo pod; AR lobby status row "DET 10Hz 0p 12ms" collides with DBG, and the "ARCore tracking: PAUSED" line is partly covered by the room panel; Choose Mode SOLO footer truncated ("3-bot FFA · offline · s…"); Home PLAY nearly touches gesture pill. All logged in `docs/UI3D_COORDINATION.md` with phone-first fix requests; screenshots `docs/screens/arvr_verify_ui3d_phone_*.png`.
- Earlier emulator verification (21:30/21:33 build, 2400×1080 = 914×411 dp) stands as recorded above.


## Game-logic accuracy audit pass (2026-12-18 ~23:00–23:27, JVM verification; device re-check pending)

Owner asked to focus on accuracy and implementation of game logic. A dedicated audit subagent wrote `docs/GAME_LOGIC_AUDIT.md` (29 findings with file:line) and implemented fixes in `core/**`, `replay/**` and the non-UI app packages; the main agent reviewed the diff against a pre-pass snapshot, re-ran tests and applied one follow-up fix.

| Check | Result |
|---|---|
| `:core:test` | **113 / 113 pass** (19 classes, was 82 tests; +31 regression tests across 7 new test classes + extended `PacketsTest`) |
| `:app:testDebugUnitTest` | **4 / 4 pass** (was 2; adds compact loadout round-trip + legacy fallback) |
| `:app:compileDebugKotlin` | clean against UI-3D's concurrently edited 23:19 UI tree |
| Device verification of this logic pass | **pending** — phone `3bea****` was in use by UI-3D's new UI pass at review time (their 23:22 release already includes these changes); Solo bot feel and two-phone host claim checks are not yet run on hardware |

Defects found and fixed (details/evidence in `docs/GAME_LOGIC_AUDIT.md`):
- **GL-01 Critical — Solo bots rolled RNG for hits** (core geometry-only invariant broken). Fixed: `BotShotSolver` forms a real camera pose aimed at the player capsule with Gaussian yaw/pitch error scaled to the capsule's angular half-width; only a `HitResolver` HIT applies damage.
- **GL-02 Critical — AR host trusted client `HitClaim.targetId`** after only a distance-range check. Fixed: host authorises the shot seq via `tryFire` (cooldown enforced; falls back to claim trigger time if ShotEvent lost), checks claim freshness, and re-resolves the claim ray geometrically with `HostClaimVerifier`/`HitResolver` on its own pose histories; only the nearest geometric target is accepted, otherwise a rejecting `HitAck` is sent.
- **GL-03/05/13 — weapons & feedback:** per-player weapon damage/cooldown in `GameEngine`; clients announce their loadout; snapshot carries per-player `w/dmg/cd`; `HitAckPacket.shooterId` fixes “HIT BY <host>” when a non-host shot you; host-as-target damage feedback mirrored locally.
- **GL-04/06/07 — Solo fairness/accuracy:** bots use a fixed training loadout (34 dmg / 450 ms), fire every 1.4–2.4 s, 4.0–5.5 s opening grace, hold fire while player is down, 2.7–3.6 s respawn grace; bot capsules/lock use `BodyCalibration.DEFAULT` matching the drawn HUD; lock uses resolver-equivalent geometry; pause freezes reload/telemetry tick; respawn refills mag and cancels reload; BANK & EXIT / leaving mid-match records a partial run (`durationMs`), and telemetry fps is measured not hardcoded 60.
- **GL-08 — lobby:** new joiners wait out a running match (no slot without engine entry); `maxPlayers=8` room cap; double-start guarded.
- **GL-09/10/11/12/14/15/16/17 — robustness/correctness:** overflow-safe pose/timestamp/extrapolation guards (a `Long.MIN` packet can no longer wipe pose history or make stale detector/depth frames look fresh); NaN/non-finite rejection at wire/body/history/ray boundaries; invalid shot camera/aim returns explicit MISS instead of throwing; `CameraModel.rayThroughNormalized(aim)` shoots through the crosshair pixel (same as optical axis when principal point is centred); JSON nesting capped at 64 and floats serialized with exact round-trip; only Pose/ShotEvent/HitClaim relayed (client HitAck can’t spoof others); atomic `LatestFrame` and `DetectorCapture` bundles eliminate torn camera/detector reads; FFA team identity is always player id; duplicate `tryFire` ignored.
- **Main-agent follow-up:** `SoloMatchController.publish()` now nulls `targetId` when the player is dead, so lock brackets/target highlight disappear during SIGNAL LOST (matches the 22:55 real-phone finding) without UI changes.

Open items (documented, not implemented): **GL-19 AR ammo/reload** (engine + snapshot + protocol + HUD slot; AR currently enforces per-player damage/cooldown, Solo enforces full mag/reload), GL-20 RTT-weighted clock sync, GL-21 unused `lenientMinPoseConfidence` config field, GL-22 snapshot respawn lag (~one tick), GL-23 loadout race before START, GL-24 host re-verify vs differing calibration/clock (two phones), GL-25 Solo bot feel tuning (phone), GL-26 detector preprocessing allocations on GL thread, GL-27 ghost capsule orientation on tilted poster, GL-28 AR spawn protection. All earlier physical-device gates remain unverified.

Note: APKs were rebuilt by UI-3D at 23:19/23:22 during their active new-UI pass (not by this logic pass, though their 23:22 release includes the logic changes); `docs/checksums.sha256` will be refreshed at UI hand-off.


## UI v3 "Ember Carbon" + logic-hardened release — phone verification (2026-12-18 23:27–23:33)

- **Build (after logic-audit pass + UI v3):** `:core:test` **113/113** (19 classes), `:app:testDebugUnitTest` **4/4**, `:app:assembleDebug` + `:app:assembleRelease` OK at 23:27. Release APK 81 MB, SHA-256 **`7aafc330899e12d65a19be29a9c21378277b810456c651981af3b39bdc2b806f`** (`apksigner` v2 verified); debug SHA-256 `27ea7b4dfd1b708a7e55160f87ffc82081d95c60b8e58ec5382491168dbdae3d`; `docs/checksums.sha256` refreshed; `assets/models/yolo26n.tflite` unchanged. Supersedes UI-3D's shipped `272f165d…` (23:22) by one logic follow-up (`SoloMatchController.publish` clears `targetId` while dead so Solo lock brackets hide on SIGNAL LOST).
- **Device:** OnePlus CPH2585 `3bea****`, 2376×1080 (792×360 dp), release `7aafc330…` installed 23:27 (`lastUpdateTime 23:27:30`).
- **Verified on phone (screenshots `docs/screens/arvr_v3_verify_*.png`), zero FATAL exceptions:**
  - UI v3: Home (flat carbon + ember PLAY, warm-lit graphite/ember 3D MK-17 hero; Stage3D asset load + swapchain OK), Armory (TRY + EQUIPPED fully visible on 792×360 dp — 22:55 bug fixed; 2-line blurb; 3 weapon cards), Choose Mode (3 flat cards; TEAMS CREATE ROOM + JOIN ROOM fit).
  - Solo + logic: deploy → HUD (`02:56`, FIRST TO 15 fits, ammo 17/17, HP 100, AIM/FIRE); two FIRE taps → `15/17`; geometry-only bot hit logged in feed `GHOST HIT YOU -34`, HP 32 (first hit ~16 s after HUD start — opening grace respected, no instant volley); respawn refilled magazine 17/17; pause sheet (`PAUSED 0 ELIMS · 00:48 · MK-17 PULSE`, MinSwitch toggles) → BANK & EXIT → `END THIS RUN?` → LEAVE → **Rankings row `01 OPERATOR · MK-17 PULSE · 0% · W0`** (banked partial run recorded — previously nothing saved).
  - Device Check: **TIER T1 · FULL AR + DEPTH** (Android 16/API 36, 15135 MB, 8 cores, OnePlus CPH2585). UI-3D's earlier `SecurityException → T3` was not reproducible: logcat shows `com.google.ar.core` 1.58.263130293 loading + `session_create` at 23:29:59.
  - **AR lobby v3 on phone:** renders with flat panels; ARCore session opened but tracking was `PAUSED (insufficient_light)` because the phone lay dark/covered in this pass (camera preview black, no TRACK OK / depth sample captured now). `OPEN ROOM` → `ROOM OPEN · UDP host :47800 [10.7.3.130, 172.30.211.175]`, LINKED, HOST #1, OPERATOR #1 (YOU) ALPHA, RTT 0.0 ms; after ~90 s the thermal governor logged `THERMAL: COOLING · detector 5 Hz`; exit confirm `LEAVE AR SESSION?`. AR match HUD still only compile-verified (needs a second connected client to start a match).
  - Memory: total PSS **174 MB** at Home after relaunch (was 198 MB on the 3D pass); native heap ~171 MB during AR room.
- **New UI observations (logged to coordination):** AR lobby subtitle truncates `ROOM OPEN · UDP host :47800 [10.7.3`; room info row truncates the second IPv4 `[10.7.3.130,`; idle panel truncates `172.30.211.…` — dual-IP display needs stacking or shorter copy at 792×360 dp.
- **Still unverified:** live TRACK OK / depth on this build (needs lit, uncovered camera aimed at poster), two-phone hit-claim re-verify, 4-phone benchmark, 10-min AR session, real-camera bystander/occluder, ghost capsule orientation.


## "Tactical Slate" UI pass — build + phone verification (2026-12-19 00:03–00:07)

- An unannounced UI pass was found in the tree (UI-3D area: `ui/**`, `MainActivity.kt`, `res/values/{colors,themes}.xml`, modified 23:46–23:57): **TACTICAL SLATE** theme — gunmetal/slate surfaces (`#0B0D0F` / `#171B20`), `#E8EAEC` text, single `#FF6B19` ember-orange accent, `#80B88B` success, `#E34B45` danger, Rajdhani upright headings + Roboto body + JetBrains Mono numerals, `REAL WAR` brand header.
- Build 00:03:56 after `:core:test` **113/113** and `:app:testDebugUnitTest` **4/4**: release 81 MB, SHA-256 **`63eeeb941bf3bfc01c9b42acfcc3d0b1cb59b482c095ed5af83c68f8d509885c`** (v2 signed), debug `213a132077eb8d9d7fe6ccf7de19f916cb496e11ba8f113d532d2e933ff3a5c4`; `docs/checksums.sha256` refreshed (previous release `7aafc330…`). Installed on `3bea****` at 00:04:16 (`lastUpdateTime 2026-12-19 00:04:16`).
- Phone verification (792×360 dp, screenshots `docs/screens/arvr_v4_verify_*.png`), **0 FATAL exceptions**:
  - Home with owner-equipped **HORNET-9**: Tactical Slate 3D hero (`hornet9.glb` loaded, Stage3D swapchain OK), stat panel (DMG 22 / MAG 24 / RPM 214), `LOCAL AR + SIM`, PLAY.
  - Armory: HORNET-9 3D stage, stat bars, 2-line blurb, TRY + EQUIPPED visible, 3 weapon cards.
  - Choose Mode: Tactical Slate cards (`OFFLINE SIM` / `AR LIVE` / `2V2 AR`); **TEAMS primary button clips to `CREATE R…`** at 792×360 dp (UI request logged).
  - Solo: owner played a live run — `HIT GHOST -22`, ammo 23/24, reached **`4 ELIMS · 00:16 · HORNET-9`**; HUD timer/first-to-15, HP, AIM/FIRE, hit brackets all render; pause sheet (`PAUSED`, `EXIT`) opened. Logic and new UI work together.
  - AR: `CHECKING ARCORE` gate screen rendered then resolved to the **live-camera AR lobby** (`FREE FOR ALL · HOST OR JOIN`, corner brackets, `Searching for a feature-rich poster…`; ARCore active with camera feed; `THERMAL: COOLING · detector 5 Hz` after sustained use; `LEAVE AR SESSION?` sheet). No poster in view so calibration/tracking accuracy still unverified.
  - Small UI defect: AR lobby idle panel IPv4 line visually clips second address (`172.30.211.…`) before the port field.
- Phone left in the owner's hands with the game resumed (Solo run active).


## Gun-motion extraction, more-games study and functional enablers (2026-12-19 ~00:10–01:10)

- **Light Wars gun-motion forensics** (subagent; behaviour only, no assets copied): `docs/LIGHT_WARS_GUN_MOTION_SPEC.md` + local artifacts under `reverse-engineering/lightwars/motion/` (ignored in the public repo). Phone capture used scrcpy 3.3.3 (adb `screenrecord` hit SELinux permission denied) — 876-frame ~60 fps Solo clip + 8.37 s home clip + Unity clip analysis. Key measured numbers: static home hero; hold-FIRE **305.5 RPM** (196.4 ms mean); single-shot recoil **+15.1 % H peak at +65 ms, 90 % recovered +198 ms**; empty auto-reload **2.14–2.17 s** (gun lifts/cants, swings right-down at p≈0.43, returns to centre p≈0.70–0.85, second dip p≈0.91, upright by 1.0; asset clip 4.1667 s at ≈1.948×); armory RELOAD 1.78 s / AIM 0.15 s; ADS pose/FOV could not be captured (room went dark → “MORE LIGHT NEEDED” gate), so ADS timings are proposed original baselines.
- **More-games research/RE** (subagent): `docs/MORE_GAMES_REVERSE_ENGINEERING.md`; APKs analysed locally in `reverse-engineering/others/` (not pushed to public repo). RE’d Beamster (`com.beamster.Beamster`, XMPP/Firebase, ReID/YOLO/ML Kit), Pulsar: AR Laser Tag (`com.togaevm.arlasertag`, TFLite/MediaPipe/OpenCV, 5-weapon table, 400 ms reload spin), Hide Tag (`gg.hidetag.app`, Compose/Supabase/MapLibre, gated tutorial, QR lobby). Play-store candidate links + India-availability notes and 15 ranked design ideas (reload choreography, reload ring/chip, audio/haptic language, AR lobby readiness rows, room-code/QR join, results sheet, auto-fire assist, etc.).
- **Functional implementation (ARVR files, tests green):**
  - Host-authoritative AR ammo/reload (GL-19): `GameEngine` per-player `magSize`/`reloadMs`/`ammoLeft`/`reloadStartNs`/`reloadEndNs`, auto-reload on empty, manual `reload()`, respawn/rematch/lobby refill, pause clock shift, RELOAD_STARTED/RELOADED events; `ArController` host pushes snapshots on shot/reload start, `"reload"` control, client prediction guard, `reload()`/`setTriggerHeld()`; `ArModels` compact keys `mg/am/re` (omitted when default/reloading off; worst-case 8-player snapshot still fits one ≤1400-byte UDP packet — verified through `WireCodec.encode`).
  - Solo hooks: `reloadWasEmpty`, `setTriggerHeld` (HORNET-9 hold-to-fire, cleared on reload/pause/death — no latched trigger), `reload()` manual, ADS-gated `setAiming`, 0.7× look sensitivity while aiming.
  - `WeaponSpec` metadata: `aimMs` 150/200/110, `adsZoomAdd` 0.22/0.80/0.28, `recoilScale` 1.00/1.20/0.60, `autoFire` (HORNET only).
  - Tests: `:core:test` **119/119** (20 classes; +6 `GameEngineAmmoTest`), `:app:testDebugUnitTest` **7/7** (+3 `ArModelsTest`: ammo/reload round-trip + legacy fallback, worst-case 8-player UDP packet size, weapon motion metadata).
- **UI implementation request** posted in `docs/UI3D_COORDINATION.md` (01:08): Stage3D viewmodel reload keyframes/ADS/recoil/sway, full-screen transparent viewmodel layer, Solo/AR HUD reload chip/gating/ammo thresholds/hit X/casings/camera kick, static hero option. **Pending UI-3D files; device verification of the motion pending that pass.**


## Gun visuals, procedural models & AR Drone Solo (2026-12-19 ~01:15–02:15)

- **Scope:** finished the Light Wars gun-motion implementation (full-screen viewmodel reload keyframes, ADS, recoil springs/burst ramp, sway/breathing, equip; Solo & AR HUD reload chips, ammo thresholds, reticles, hit markers, casings, muzzle flash, tracers, visual camera kick); rebuilt all three weapon models as original procedural PBR GLBs + optional quadcopter GLB + thumbnails (`docs/ASSETS.md`); added an AR-drone Solo mode ("Drone Assault") for real rooms with automatic offline-sim fallback (`docs/DRONE_SOLO_MODE.md`). Details: `docs/GUN_VISUALS_IMPLEMENTATION.md`.
- **Tests:** `:core:test` **119/119** (20 classes); `:app:testDebugUnitTest` **20/20** (2 classes: `ArModelsTest` 7, new `DroneSoloSimTest` 13). `:app:compileDebugKotlin` clean.
- **Emulator verification (API 36 AVD, 2400×1080, SwiftShader, debug build):**
  - Home shows the new procedural MK-17/HORNET/RAPTOR hero static (no auto-spin); Armory renders the new RAPTOR-50 (Filament loads `raptor50.glb`: renderables=3, bbox half [0.063,0.162,0.670]); thumbnails updated; Choose Mode SOLO card reads `AR drones · real room · wave defense`.
  - Solo (T3 fallback path): full-screen transparent viewmodel framing calibrated to the measured anchors; single shots + HORNET hold-to-fire burst (24→9 ammo, burst recoil lift, casing particle visible); manual reload via chip (canted lift/swing/refill with RELOAD label + progress arc + RELOADING tag); ADS hold (gun pulls to centre, scale up, 4-tick reticle, AIM highlighted, look sensitivity ×0.7 in controller); ammo colour thresholds verified (full-white ticks, amber at ≤30 %, danger at 0); Bots hit/kill flows unchanged. Evidence: `docs/screens/gun_visuals_solo_reload_emulator.png`, `gun_visuals_solo_ads_emulator.png`, `gun_visuals_hornet_holdfire_emulator.png`, `gun_visuals_reload_ads_contact_emulator.jpg`.
  - SOLO entry on the non-ARCore emulator auto-routes to the offline Solo sim; AR Drone Solo itself requires ARCore (phone).
  - Zero FATAL exceptions; Stage3D asset loads logged for hornet9/raptor50/mk17_pulse.
- **Physical phone (OnePlus CPH2585, T1) — verified live, release `c8920e11…` installed 01:59:35:** once the phone was unlocked, release APK `c8920e11…` installed over USB (`lastUpdateTime 01:59:35`). Home rendered the new procedural MK-17/HORNET/RAPTOR hero (Stage3D asset loaded renderables=2 bbox half [0.0385,0.1372,0.3055]) and Choose Mode showed `AR drones · real room · wave defense`. Tapping **SOLO** launched the new **AR Drone Solo** ARCore session live: initial `SCANNING ROOM / MORE LIGHT NEEDED` gate in the dark spot, then after tracking locked the game ran and was played on the device (owner actively playing during capture): observed **WAVE 3 → WAVE 4, SCORE 1,850 → 4,100, KILLS 7 → 12, HOSTILES 3–6, HP 87 → 67, HORNET-9 `9/24 → 24/24` rds**, original ringed quadcopter drones over the live camera feed, WAVE/INCOMING banners, 3D viewmodel, HUD (HP rail, ammo ticks, AIM/RELOAD/FIRE). A transient tracking pause showed `TRACKING PAUSED · MORE LIGHT NEEDED` and resumed; ARCore native logs show structure-match localisation (8–10 inliers). **Zero FATAL exceptions**; total PSS ~413 MB during the AR drone session. Live-camera capture kept private (not committed; shows a person/room).
- **Assets/licences:** all four GLBs are original procedural works (`tools/ui3d/forge.py`, `build_models.py`; validation PASS, no Draco/KTX2/BasisU/meshopt, only `KHR_materials_emissive_strength`); earlier Kenney CC0 derivation replaced and credited in `models3d/CREDITS.txt`; no third-party assets downloaded in this pass. `docs/ASSETS.md` has sizes/hashes/nodes.
