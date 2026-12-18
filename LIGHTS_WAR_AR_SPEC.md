# Lights War AR — Architecture & Build Spec (v1, 2026-12-18)

Personal, local-only AR laser-tag game for the owner (Aryan) and friends. Not published, not commercial. This file is the single source of truth: research findings, decisions, architecture, build plan, tests, risks, and sources.

**Evidence tags used throughout**
- `[S]` = taken from a source listed in section 13 (paraphrased).
- `[I]` = my inference or design decision. Reasoned, not measured.
- `[U]` = unverified. Must be tested on real devices before relying on it.

---

## 0. How an agent should use this file

1. Read the whole file before writing code.
2. Inspect the existing project (if any) and compare it to section 7. Report differences before changing things.
3. Work milestone by milestone (section 9). Each milestone has acceptance gates. Do not start the next milestone until the gate numbers are measured and written down.
4. Anything tagged `[U]` is a hypothesis. Turn each into a measurement (section 10) and record the result in `docs/measurements.md`.
5. Keep the code lean: native Kotlin, few dependencies, no engine unless section 7.8 says otherwise.
6. If this file and reality disagree, reality wins. Update this file with what you measured.

---

## 1. Context and constraints

- Game: players open the phone camera and shoot each other in real life (AR laser tag). Reference product: **Light Wars AR** (iOS, by Sunbird Creative Labs). `[S]`
- Use: owner + friends only. Local network play. No store publishing. Licenses such as AGPL are therefore not a blocker. `[stated by owner]`
- Platform: **Android**, many device models and versions. Not the very oldest, but reliable. `[stated by owner]`
- Models: any open-source model is allowed. `[stated by owner]`
- Interpretation of "natively accessible": a native Android app (APK sideloaded to friends' phones) that runs on a wide range of ordinary certified phones without special hardware or accounts. `[I]` If the owner meant something else, correct this line.

### The three requirements (owner's words, turned into targets)

| # | Requirement | Proposed measurable target `[I]` |
|---|---|---|
| R1 | Natively accessible | Runs on Android 10+ (API 29+) ARCore-certified phones; installs from an APK; works without internet |
| R2 | Fast and reliable latency | Trigger-to-hit-feedback p95 <= 150 ms (stretch <= 100 ms); network RTT p95 <= 40 ms on the chosen transport; no stalls > 300 ms during a 10-minute match |
| R3 | High accuracy | Bystander false-hit rate <= 1%; hit-through-occluder rate <= 2%; true-hit recall >= 90% at <= 10 m and >= 75% at 10–20 m |

These are starting gates, not facts. Re-tune after the first measurements.

---

## 2. The problem to fix

Observed bug (owner): shooting a person who is **not in the game** still marks them as a player, and a real player who is hidden behind another person can be hit through that person. Overall hit accuracy is low. Also seen: location and latency issues.

### Root-cause hypothesis `[I]`
The current game appears to decide "who got hit" from what the camera sees (a generic "person" detection), not from who the players actually are. Appearance has no identity, so any bystander looks like a player, and nothing checks what is in front of what.

### The principle that fixes it `[I]`
**Identity comes from the phones (shared positions). Vision only vetoes bad hits. Depth decides what is in front.** Never let a "person" detection alone create a hit.

---

## 3. Product landscape (what exists)

| Product | What it does | Takeaway |
|---|---|---|
| **Light Wars AR** (Sunbird Creative Labs, iOS 18+, 543 MB) | Free-for-all up to 4, teams up to 6, solo vs drones, private server room per match, internet required, coarse location collected. Version history shows repeated "targeting" and "steadier AR" fixes and a note about "fairer hits when everyone has this update". `[S]` | Hit logic seems to run per device; accuracy and fairness were recurring problems. Old listing claimed offline play up to ~100 ft; the current one requires internet. `[S]` Its internals are closed; everything about how it works is inference. |
| Flash Tag AR (iOS) | Uses the phone flash to shoot at other phones, up to 10 players. `[S]` | Active light signal is a valid identity channel. |
| RealTag (iOS) | Shoot players seen in the camera; QR code to join. `[S]` | Pure camera hit detection exists but quality is mixed in reviews. |
| LegitLaser (iOS) | Claims computer-vision hit detection, no hardware. `[S]` | Vision-only is the common approach, and the weak one. |
| LightClash AR | Location-based challenges, teams / battle royale. `[S]` | Location-based, needs network. |
| Wizard's Duel AR (GitHub `kennethlng/WizardsDuelAR`) | Cross-platform AR brawler; shared cloud anchor as common reference; author documents pose drift. `[S]` | Shared-frame approach works but drifts. |
| AR Collaborative (GitHub `liggiorgio/ar-collaborative`) | Unity library; shared anchor from photos of flat markers; LAN state sync, no internet. `[S]` | Offline shared frame from images is a known pattern. |
| Zap Bam Pow (GitHub `thisolivier/iOS-Secret-Master`) | Old iOS laser tag over sockets. `[S]` | Historical reference only. |

Not found: any open-source Android AR laser-tag with solid hit validation. We are building the validation layer ourselves.

---

## 4. Research: R1 — Native reach and device compatibility

### 4.1 Android version reach
Google's own distribution data (1 Oct 2026): `[S]`

| minSdk | Android | Share of active devices that can run it |
|---|---|---|
| 28 | 9 | 97.0% |
| **29** | **10** | **93.9%** |
| 30 | 11 | 88.2% |
| 31 | 12 | 77.7% |

**Decision `[I]`: minSdk 29.** It keeps ~94% reach and gives the Thermal status listener. `getThermalHeadroom` needs API 30, so treat it as optional and feature-detect.

### 4.2 ARCore is the compatibility gate
- ARCore needs minSdk 24 or higher, and the device must pass Google's certification (camera quality, motion sensors, design, CPU). `[S]`
- The **Depth API** is supported on over 85% of active devices as of Nov 2026, but is not universal. `[S]`
- Therefore: **ARCore-certified phones only.** Phones without ARCore (or without Google Play Services for AR) cannot join as players. This is the biggest coverage hole and is accepted for a friends-only game. `[I]`
- First task: list every friend's phone model and check it against Google's supported-devices list. `[I]`

### 4.3 Camera access (important for the vision layer)
- ARCore gives a **CPU image stream, VGA 640x480 by default**, plus a ~1080p GPU texture. `[S]`
- ARCore can be configured to add a **higher-resolution CPU image stream** (for example 1920x1080), but it costs more because an extra stream must be captured. `[S]`
- ARCore camera configs can be filtered for 30 fps vs 60 fps and for depth-sensor use. `[S]`
- Shared camera mode lets the app use Camera2 alongside ARCore, except it must not call `setRepeatingRequest` while ARCore is active. `[S]`
- Frames expose an Android camera timestamp, which we need to pair detections with poses. `[S]`

**Design consequence `[I]`:** 640x480 is too small to see a person at 15–20 m. Use the high-res CPU stream and run the detector on a **crop around the crosshair**, not on the whole frame.

### 4.4 Distribution and permissions `[I]` (verify `[U]`)
- Sideload a signed APK. No Play Store needed.
- Permissions: camera, nearby-devices / Wi-Fi permissions (Android 12+), and fine location for Nearby Connections on Android 10+ (`[S]` for the Nearby requirement).

---

## 5. Research: R2 — Latency and reliability

### 5.1 Where time goes (hit path) `[I]` (budget to be measured)

| Stage | Budget |
|---|---|
| Camera frame to ARCore pose + CPU image | ~33 ms at 30 fps (16 ms at 60 fps) |
| Crosshair crop + detector | 10–40 ms depending on phone |
| Depth sample at crosshair | ~1 ms (already computed by ARCore) |
| Network (pose of peers arrives) | 5–30 ms on LAN, unmeasured |
| Verdict wait window for late peer packets | 50–100 ms |
| **Target total** | **<= 150 ms** |

### 5.2 Transport options

| Option | Notes |
|---|---|
| **Wi-Fi LAN or phone hotspot + UDP** (one phone hosts) | Most control, likely lowest latency. `[I]` Needs one phone to host a hotspot or a shared router. |
| **Nearby Connections** (Google Play services) | Works offline, zero-setup pairing, bytes payloads up to 32 KB. `[S]` |
| Nearby `P2P_CLUSTER` | Mesh topology, ~100 m range, lower bandwidth, suited to small game payloads. `[S]` An academic paper reports that only the STAR and POINT_TO_POINT strategies use Wi-Fi Direct for data. `[S]` **Inference: cluster may run on slower links. Latency unknown.** `[U]` |
| Nearby `P2P_STAR` | Hub-and-spoke, higher bandwidth, range ~100 m. `[S]` Fits "one host phone". |
| Wi-Fi Aware | Direct links between Android 8.0+ devices, but device support varies. `[S]` for existence, `[U]` for support. |
| UWB ranging | Android 12+, but only on a short list of phones (Pixel 6 Pro and newer Pro/Fold/Tablet, Galaxy S21 and newer, a Motorola Edge, etc.). `[S]` Not a baseline. Optional bonus only. |
| Old anecdote | A 2017 forum post reported 300–1000 ms RTT on Wi-Fi Direct with UDP. `[S]` Old and anecdotal. It is a warning to measure, not a conclusion. |

**Decision `[I]`:** build a `Transport` interface and implement two backends first: (1) host-hotspot/LAN + UDP, (2) Nearby `P2P_STAR`. Run the benchmark (section 10.2) and pick the winner. Do not choose from theory.

### 5.3 Netcode adapted to AR (key design insight `[I]`)
Classic FPS lag compensation rewinds the server to what the shooter *saw* (Valve keeps up to ~1 s of position history and interpolates remote entities with roughly a 100 ms delay at ~20 updates/s). `[S]`

In AR the situation differs: the shooter looks at **real life with no network delay**, while peers' *digital poses* arrive late. So:
1. Every phone broadcasts its pose at 20–30 Hz with a synchronized timestamp.
2. Every phone keeps a short pose history (about 1 s) for each peer.
3. At trigger time `t_f` (the camera frame timestamp), evaluate the ray against each peer's pose **interpolated to `t_f`**. If the newest pose is older than `t_f`, extrapolate with a capped velocity (<= 150 ms).
4. Hold the final verdict up to ~50–100 ms so late packets can arrive, but show immediate optimistic feedback (muzzle flash, haptic) right away.

### 5.4 Clock sync `[I]`
- Use an NTP-style 4-timestamp ping-pong over the game channel every ~1 s, median-filtered, to estimate each peer's offset to the host clock.
- Use `SystemClock.elapsedRealtimeNanos()` as the local base.
- `[U]` Verify per device that ARCore/camera frame timestamps share that time base (check `CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE`). If not, estimate and apply a per-device offset.

### 5.5 Reliability and thermal
- Heavy camera + ML + networking will heat mid-range phones. Android provides a thermal API: status listener (API 29+) and `getThermalHeadroom` (API 30+), which must not be called more often than about once per 10 seconds and returns NaN if unsupported. `[S]`
- **Thermal governor `[I]`:** if headroom is high, lower detector rate (e.g., 10 Hz to 5 Hz), switch to a smaller input crop, drop depth veto frequency, and show a "cooling" indicator before the phone throttles on its own.
- Heartbeat + reconnect logic. Players with `TrackingState != TRACKING` are excluded as hit candidates and shown as "lost".
- Always log. A match that cannot be replayed cannot be tuned (section 10.4).

---

## 6. Research: R3 — Accuracy

### 6.1 Pose tracking quality (the foundation of the geometric hit test)
- A study of markerless AR on ARCore/ARKit found position errors above 10 cm even on the best phones in all but simple settings. `[S]`
- In the same study, mean drift after walking away from a virtual object and returning was about 4.8 cm on ARCore (3.4 cm on one Nokia phone) vs about 25 cm on ARKit. `[S]`
- In another VIO benchmark, accumulated rotational error is the dominant drift and grows over time. `[S]`

**Consequences `[I]`:** body capsules must be generous (radius ~0.35–0.5 m plus a distance-dependent tolerance). Rotation drift hurts long-range aim more than position drift. Re-calibrate the shared frame periodically.

### 6.2 Shared coordinate frame (offline)
- ARCore **Augmented Images** work fully on-device, no internet. One database holds up to 1,000 reference images, up to 20 are tracked at once, and the image needs to fill at least ~25% of the camera frame to be first detected. Providing the physical size improves detection. `[S]`
- **Correction to earlier advice:** ARCore's own guidance says to *avoid* QR codes, barcodes, logos, line art and repeating patterns as reference images (poor feature detection). Use a feature-rich printed poster/photo instead. `[S]`
- **Design `[I]`:** print one or more posters (A3, known size). Each player scans a poster at match start. The phone's world-to-shared-frame transform comes from the detected image pose. Re-scan any time to cancel drift. Place a second poster at the far side of the arena as a re-sync station.
- Cloud Anchors need internet and are not the baseline (local-first). `[I]`

### 6.3 Depth: what is in front of what
- ARCore Depth API: depth from motion (plus ToF if present). Range 0–65 m, **best accuracy 0.5–5 m, error grows quadratically with distance**, valid only after the user moves the phone, and raises `NotYetAvailableException` with poor light or too little motion. `[S]`
- It handles dynamic scenes with moving people better than static-scene methods. `[S]`
- Raw depth and a confidence image are available. `[S]`
- **ARCore Scene Semantics** has a "person" label, but it is outdoor-only, portrait-only and in the lowest-quality tier. **Rejected.** `[S]`
- Monocular depth networks (Depth Anything V2/3 small) exist as LiteRT files, but outputs are relative (not meters) and one Android conversion took ~1.8 s per image on a Pixel 8a. **Rejected for real time.** `[S]`

**Use `[I]`:** depth is a **veto**, not a hit generator. If valid, confident depth at the crosshair is clearly nearer than the target, the shot is blocked. If depth is invalid or low confidence, do not block on depth alone.

### 6.4 Person detection and segmentation models (open-source, mobile)

| Model | Facts | Fit |
|---|---|---|
| **YOLO26n** (Ultralytics, Jan 2026) | Exports to LiteRT (new TFLite name) as a single `.tflite`; INT8 options; NMS-free head; detection, segmentation, pose, OBB. `[S]` On a Dimensity 9500 phone: 31.4 ms CPU / 25.6 ms GPU / ~11 ms prototype NPU. `[S]` On Snapdragon 8 Elite Gen 5: roughly 10–14 ms GPU, ~52 ms CPU, per two Ultralytics pages. `[S]` NPU path needs Snapdragon 8 Gen 2 or newer. `[S]` | **Primary.** Simple, CNN, mobile-friendly. Flagship numbers only; mid-range unknown `[U]`. |
| YOLO26n-seg | 2.7M params, box mAP 39.6, mask mAP 33.9 at 640. `[S]` | **Optional** — crosshair-inside-mask is more precise than a box. |
| **MediaPipe Pose Landmarker** (Google, Android SDK) | Several poses per frame (`num_poses`), optional segmentation masks, lite/full/heavy models, live-stream mode drops frames when busy. `[S]` | **Fallback / simpler path**, and a way to get torso keypoints for hit zones. |
| D-FINE N | 42.7 COCO AP, 3.8M params, Apache-2.0. Naive FP16 export collapsed accuracy to ~0.5 AP until the export was fixed. `[S]` | Accuracy-upgrade track. Export risk on mobile GPU. |
| RF-DETR Nano | 48.0 COCO AP, 30.5M params, Apache-2.0; smaller Atto/Femto/Pico (30.5/37.8/41.6 AP) released Nov 2026. `[S]` | Accuracy-upgrade track. Transformer ops on mobile GPUs are unproven here `[U]`. |
| DEIMv2 Atto/Femto | 0.5M / 1.0M params, 23.8 / 31.0 AP. `[S]` | Too weak for people at range. |
| RT-DETR family | Ultralytics docs call it heavy for constrained or older mobile hardware. `[S]` | Rejected. |
| OSNet (deep-person-reid) | Re-ID net with only 2.2M parameters. `[S]` | Optional tie-breaker, not core. |

**Decision `[I]`:** start with YOLO26n person-only on LiteRT (GPU delegate, CPU fallback). Later, **fine-tune it on 200–500 images of the actual friends at real play distances and locations** — likely the cheapest large accuracy gain. Evaluate D-FINE N / RF-DETR Nano only if YOLO26n misses the section 1 targets.

### 6.5 Why outfit-photo re-ID is demoted `[I]`
Outfit matching answers "who is this person", not "is this person in front", and it breaks with similar clothes, jackets, and changing light. The shared-pose approach already gives identity. Keep outfit matching (HSV torso histogram first, OSNet later) only as a tie-breaker when two players overlap in the image.

---

## 7. The architecture

### 7.1 Options evaluated

| | Idea | Fixes bystander false-hits | Fixes hit-through-occluder | Reach |
|---|---|---|---|---|
| A | Shared poses; hit = ray vs body capsules, nearest first | Yes | Yes for players; no for non-players | ARCore phones |
| **B** | **A + person detector + depth as vetoes** | **Yes** | **Yes, including non-players** | **ARCore phones; depth on ~85%+** |
| C | Vision-only with outfit re-ID | Partly | No | Any camera phone, heavy |
| D | Players wear LED/colour beacons; camera finds beacon in crosshair | Yes | Yes (can't hit what you can't see) | Any camera phone; needs gear; sunlight is hard |
| E | UWB ranging | Partly | No | Few phones |

**Chosen: B.** D is an optional later add-on (7.9). C and E are not pursued.

### 7.2 Components
1. **ArSession layer** — ARCore session, camera configs (30/60 fps, high-res CPU image), depth enabled when supported, tracking state.
2. **SharedFrame** — Augmented Image calibration, transform to shared frame, re-sync.
3. **PoseBus** — 20–30 Hz pose packets, sequence numbers, history buffers, interpolation/extrapolation.
4. **Transport** — interface with UDP-LAN and Nearby-STAR backends, clock sync, heartbeat, reconnect.
5. **HitResolver** — geometric test + vision veto + depth veto + verdict policy.
6. **Detector** — LiteRT model runner (GPU, CPU fallback), crop pipeline, optional segmentation.
7. **GameState** — lobby, teams, health, scoring, cooldowns, events.
8. **UI/Feedback** — camera view, crosshair, lock-on ring, hit markers, haptics, sound, debug overlay.
9. **Telemetry** — per-shot logs, latency counters, thermal, replay export.

### 7.3 Data flow (per frame and per shot)
```
ARCore frame f (timestamp t_f)
   |-- camera pose -> shared frame -> PoseBus.broadcast (20-30 Hz)
   |-- CPU image (high-res) ---------> Detector (ROI around crosshair on trigger; low-rate full view for HUD)
   |-- depth image + confidence ------> depth sample at crosshair
Peers' pose packets -> history buffers (synced time)

On trigger at t_f:
   ray = camera ray at t_f
   candidates = capsules of peers interpolated to t_f, sorted by hit distance
   target = nearest candidate within angular tolerance      [geometric]
   if none -> MISS
   detector veto:  person at crosshair must match target's projected box
                   (a person at crosshair matching nobody = BYSTANDER -> MISS)
   depth veto:     valid depth at crosshair clearly nearer than target -> BLOCKED
   optimistic feedback now; final verdict after <= 50-100 ms window
   send HitClaim -> target phone + host; target runs a sanity check on its own history
```

### 7.4 Body model `[I]` (initial guesses, tune with logs)
- Phone pose is not body position. Estimated body centre = phone position shifted back along the horizontal forward direction (~0.4–0.6 m) and down (~0.3–0.5 m when held at eye level). Make these per-player calibratable ("stand still, friend aims at your chest, press calibrate").
- Capsule: radius ~0.35–0.5 m, height ~1.7 m. Add a tolerance angle that grows with distance and with a pose-uncertainty term (drift + offset).

### 7.5 Detector–capsule association `[I]`
1. Project each candidate capsule into the shooter's image to get an expected 2D box.
2. Match detections to expected boxes with a cost of (1 − IoU) plus a centre-distance term; gate with a threshold; use Hungarian assignment when more than one candidate.
3. Rules:
   - Detection at crosshair matches target: **confirm**.
   - Detection at crosshair matches nobody: **bystander, block**.
   - No detection at crosshair: policy switch. `strict` (default under ~15 m): block. `lenient` (long range, small figures): allow if geometry is confident.
4. Prefer a mask test when segmentation is enabled: crosshair pixel must be inside the matched person's mask.

### 7.6 Depth veto rule `[I]`
Block only when all hold: depth sample valid, confidence above threshold, sampled depth < target distance − margin(d), where margin grows with d (error grows quadratically). Otherwise no depth opinion.

### 7.7 Packets `[I]`
- **PosePacket** (~40–60 bytes): player id, seq, sender timestamp (ns), position xyz, rotation quat, tracking state, pose-confidence/drift flag.
- **ShotEvent**: shooter id, seq, t_f, origin, direction, weapon id.
- **HitClaim / HitAck**: shooter id, target id, t_f, evidence flags (geo, detector, depth), verdict.
- **ClockPing/Pong**: four timestamps.
- Trust model: friends only, so the shooter's phone is trusted for its own evidence; the host and victim do light sanity checks. Do not build anti-cheat.

### 7.8 Tech stack `[I]`
- **Kotlin, native Android.** ARCore Java/Kotlin SDK, Camera2/shared camera if needed, LiteRT for models, minimal rendering (camera background + lightweight overlay), Kotlin coroutines, no game engine.
- If the owner's existing app is Unity/Flutter and rewriting is not wanted, the *same architecture* applies using ARCore Extensions for AR Foundation; but then the CPU-image, depth, and thermal paths need extra care. Decide after inspecting the existing repo.
- Dependencies to start with: ARCore SDK, LiteRT, Nearby Connections (Play services), and a YOLO26n LiteRT asset. Nothing else until needed.

### 7.9 Optional layers (only after gates pass)
- **Beacon layer (D):** LED band or colour blink code on each player; blob detection near the crosshair. Gives identity and line-of-sight in one signal. Sunlight and viewing angle are risks. `[I]`
- **Segmentation (YOLO26n-seg)** for mask-based crosshair test.
- **Pose keypoints (MediaPipe)** for head/torso hit zones.
- **UWB** on supported phones for extra distance/direction cross-check. `[S]` support is limited.
- **Outfit tie-breaker** (HSV torso histogram, then OSNet).

### 7.10 Fallback tiers
| Tier | Device | Behaviour |
|---|---|---|
| T1 | ARCore + Depth | Full: geometric + detector + depth veto |
| T2 | ARCore, no depth | Geometric + detector veto; occluders judged by detector box overlap and projected scale |
| T3 | No ARCore | Not supported as a shooter. Can be spectator/scoreboard only |

---

## 8. Corrections to earlier advice (honesty log)
1. **QR code for shared frame** was suggested earlier. ARCore guidance says to avoid QR/barcodes as reference images. Use a feature-rich poster. (6.2)
2. **Nearby `P2P_CLUSTER`** was suggested earlier. It trades bandwidth for flexibility and may not use the faster Wi-Fi path. Benchmark STAR and hotspot+UDP first. (5.2)
3. **Latency numbers** earlier came from flagships. Mid-range figures are unknown. (6.4)

---

## 9. Build plan (milestones with gates)

Each gate must be measured, recorded in `docs/measurements.md`, and passed before moving on.

| ID | Milestone | Deliverables | Gate |
|---|---|---|---|
| M0 | Device matrix | Table of every friend's phone: model, Android version, ARCore support, Depth support, 60 fps camera config, thermal API availability, CPU-image sizes | All phones classified into tiers T1/T2/T3 |
| M1 | Skeleton | Kotlin app, permissions, ARCore session, camera view, debug overlay (fps, tracking state, depth OK, thermal) | Runs on all T1/T2 phones for 10 min without crash |
| M2 | Shared frame + ghosts | Poster calibration, PoseBus, ghost capsules of friends drawn in AR | Walk-away-and-return test: ghost within ~0.5 m of the real person at 10 m for 5 min. Record drift per phone model |
| M3 | Transport + clock sync | `Transport` interface, UDP-LAN and Nearby-STAR backends, ping-pong sync, benchmark tool | Choose transport by data: RTT p50/p95/p99, loss at 30 Hz with 4 phones, inside and outside |
| M4 | Geometric hits | Shot event, ray-vs-capsule, interpolation to `t_f`, hit/miss feedback, log every shot | Meets recall target at <= 10 m with no vision; measure false hits with a bystander |
| M5 | Detector veto | YOLO26n LiteRT runner, high-res CPU stream crop, association, bystander blocking | Bystander false-hit <= 1% in the scripted test set |
| M6 | Depth veto | Depth sample, confidence handling, occluder blocking | Hit-through-occluder <= 2%; depth never blocks a clean shot more than 2% of the time |
| M7 | Game layer | Lobby, teams, health, cooldown, scoring, sounds, haptics | A full 4-player match plays end to end |
| M8 | Hardening | Thermal governor, reconnect, replay tool, detector fine-tune on collected data | 10-minute match, no stall > 300 ms, p95 feedback <= 150 ms |
| M9 | Stretch | Segmentation, pose zones, outfit tie-breaker, beacons, UWB | Only if gates in R3 still fail |

---

## 10. Test and measurement plan

### 10.1 Scripted accuracy scenarios (repeat for 5 m, 10 m, 20 m; indoors and outdoors)
1. Clean shot at a player.
2. Bystander (not in game) stands in front of the player.
3. Bystander alone in the crosshair.
4. Player behind another player.
5. Player behind a bystander.
6. Two players overlapping in the image.
7. Backlight / dusk / dim room.
8. Fast sidestep by target. Fast pan by shooter.
9. All four phones firing at once.

Record per shot: ground truth (what should happen), verdict, evidence flags, distance, phone model.

### 10.2 Network benchmark
Per transport: RTT p50/p95/p99, jitter, loss at 20 and 30 Hz pose rate, 2 vs 4 phones, line of sight vs walls, hotspot host vs router. Run for at least 5 minutes each.

### 10.3 Pose and drift
Walk-away-and-return at 5, 10, 20 m with tape-measure ground truth. Record error after 1, 5, 10 minutes. Repeat per phone model. Include re-calibration recovery time.

### 10.4 Logging and replay `[I]`
Write one JSON line per shot and per second of telemetry (poses, detections, depth sample, timestamps, thermal). Build a small offline replayer that re-runs the HitResolver on logs, so thresholds can be tuned without re-shooting. (ARCore also has a recording/playback feature that may help. `[U]`)

### 10.5 Detector evaluation
Collect 200–500 labeled images of the friends at play distances and locations. Report person AP and recall at 5/10/20 m before and after fine-tuning. Compare GPU vs CPU latency per phone.

---

## 11. Risks and self-critique

1. **Closed reference.** Light Wars AR's source and netcode are not visible. Everything about its internals is inference from store text and version notes.
2. **Phone is not the body.** Phones are held in front and often low. The capsule offsets are guesses and may cause "unfair" misses. Biggest risk. Mitigation: per-player calibration and heavy logging.
3. **Drift.** ARCore drifts, differently per phone and over time. Rotation drift hurts long-range aim. Mitigation: re-sync posters, tolerance growth, tracking-state gating.
4. **Depth limits.** Needs motion, weak beyond ~5 m, imprecise on textureless or fast scenes. It must stay a veto with a "no opinion" fallback.
5. **Detector at range.** At 15–20 m a person is small in the frame. High-res crop and fine-tuning are needed. Mid-range phone latency is unmeasured.
6. **Heat and battery.** ARCore + depth + ML + radio will throttle phones. Governor needed; matches may need to stay short.
7. **Time bases.** Camera/ARCore timestamps may not share a clock base across devices. Needs per-device checks.
8. **Transport unknowns.** Nearby cluster vs star latency is unknown; the key paper was not readable to me. Benchmark before choosing.
9. **Coverage.** Non-ARCore phones cannot play. Accepted.
10. **Over-engineering.** Friends-only means no anti-cheat, no server authority beyond a sanity check, and no cloud. Keep it small.
11. **Hit-zone fairness.** A strict detector veto can reject honest hits at long range. The `strict`/`lenient` switch and distance thresholds must be tuned on real data.

### Open questions for the owner
- Is there an existing app/repo? Language and engine (Unity, native, other)? Where is the code?
- Exact friend phone models and how many players (target 2–6?).
- Indoor, outdoor, or both?
- Game rules: instant hitscan only, or projectiles/power-ups as in Light Wars (grenades, flash)?
- Is one friend's phone allowed to act as host / hotspot?

---

## 12. Decision log

| Date | Decision | Why |
|---|---|---|
| 2026-12-18 | Identity from shared poses, not appearance | Appearance cannot separate players from bystanders |
| 2026-12-18 | Vision and depth are vetoes, never hit generators | Both are noisy; vetoes only remove false hits |
| 2026-12-18 | Native Kotlin + ARCore + LiteRT, minSdk 29 | Reach ~94%, no engine overhead |
| 2026-12-18 | YOLO26n person detector first; fine-tune on own data | Best mobile fit; fine-tuning is cheapest accuracy gain |
| 2026-12-18 | Transport chosen by benchmark (UDP-LAN vs Nearby STAR) | No trustworthy latency numbers found |
| 2026-12-18 | Outfit re-ID demoted to optional tie-breaker | Does not solve occlusion; fragile |
| 2026-12-18 | Augmented Image poster (not QR) for shared frame | ARCore guidance against QR/barcodes |

---

## 13. Sources (read these when a claim needs checking)

**Product**
- Light Wars AR (App Store): https://apps.apple.com/us/app/light-wars-ar-laser-tag-party/id6508168951
- Flash Tag AR: https://apps.apple.com/us/app/id1343499972
- RealTag: https://apps.apple.com/us/app/realtag/id1493334505
- LegitLaser: https://apps.apple.com/us/app/id6756782953
- LightClash AR: https://apps.apple.com/us/app/lightclash-ar/id1593162980
- Wizard's Duel AR: https://github.com/kennethlng/WizardsDuelAR
- AR Collaborative: https://www.github.com/liggiorgio/ar-collaborative
- Zap Bam Pow: https://github.com/thisolivier/iOS-Secret-Master

**ARCore and Android**
- ARCore supported devices: https://developers.google.com/ar/devices.md.txt
- Depth API: https://developers.google.com/ar/develop/depth
- Frame reference (depth, timestamps): https://developers.google.com/ar/reference/java/com/google/ar/core/Frame
- Scene Semantics: https://developers.google.com/ar/develop/scene-semantics
- ARCore + machine learning (CPU image): https://developers.google.com/ar/develop/java/machine-learning
- Camera configs: https://developers.google.com/ar/develop/java/camera-configs
- Shared camera: https://developers.google.com/ar/reference/java/com/google/ar/core/SharedCamera
- Augmented Images: https://developers.google.com/ar/develop/augmented-images.md.txt
- ARCore ML Kit sample: https://github.com/googlesamples/arcore-ml-sample
- ARCore Depth Lab: https://github.com/googlesamples/arcore-depth-lab
- Android version distribution (Google data, 1 Oct 2026): https://composables.com/android-distribution-chart.md
- Thermal API (ADPF): https://developer.android.com/games/optimize/adpf/thermal
- UWB: https://developer.android.com/develop/connectivity/uwb
- Ranging module (Android 16): https://developer.android.com/develop/connectivity/ranging
- Connectivity overview (Wi-Fi Direct, Aware, RTT): https://developer.android.com/develop/connectivity.md.txt

**Networking**
- Nearby Connections overview: https://developers.google.com/nearby/connections/overview
- Nearby strategies: https://developers.google.com/nearby/connections/strategies
- Nearby strategies measurement paper (Jenschke et al., 2023): https://hal.sorbonne-universite.fr/hal-04225102
- Valve lag compensation: https://developer.valvesoftware.com/wiki/Lag_Compensation
- Valve Source multiplayer networking: https://developer.valvesoftware.com/wiki/Source_Multiplayer_Networking
- Gabriel Gambetta, lag compensation: https://gabrielgambetta.com/lag-compensation.html

**Models**
- YOLO26 paper: https://arxiv.org/abs/2509.25164
- YOLO26 vs others analysis: https://arxiv.org/pdf/2601.12882
- Ultralytics LiteRT export: https://docs.ultralytics.com/integrations/litert
- Ultralytics MediaTek/Android numbers: https://docs.ultralytics.com/integrations/mediatek
- Ultralytics Snapdragon guide: https://www.ultralytics.com/blog/deploy-yolo-android-snapdragon-npu
- RF-DETR paper: https://arxiv.org/abs/2511.09554
- RF-DETR benchmarks: https://rfdetr.roboflow.com/latest/learn/benchmarks/
- RF-DETR Atto/Femto/Pico: https://roboflow.com/blog/rf-detr-atto-detects-objects
- MediaPipe Pose Landmarker: https://developers.google.com/mediapipe/solutions/vision/pose_landmarker
- OSNet: https://arxiv.org/abs/1905.00953 and https://github.com/KaiyangZhou/deep-person-reid
- Depth Anything LiteRT: https://huggingface.co/litert-community/Depth-Anything-3-Small-LiteRT

**Tracking accuracy**
- Hologram stability / drift study: https://ar5iv.labs.arxiv.org/html/2109.14757
- VIO benchmark (ARKit/ARCore/T265/ZED): https://pmc.ncbi.nlm.nih.gov/articles/PMC9785098

---

## 14. Glossary
- **Capsule**: a cylinder with rounded ends used as a simple body hit volume.
- **Hitscan**: instant ray-based hit, no flying projectile.
- **Lag compensation**: evaluating a shot against the world as it was when the shooter saw it.
- **LiteRT**: Google's on-device ML runtime (new name for TensorFlow Lite).
- **VIO**: visual-inertial odometry, the camera+IMU tracking ARCore uses.
- **ROI**: region of interest, here a crop around the crosshair.
- **Veto**: a check that can only cancel a hit, never create one.

---

## 15. Implementation reality notes (2026-12-18, added after building/measuring)

These are corrections/additions discovered while implementing and testing; see `docs/measurements.md` for numbers.

1. **YOLO26n LiteRT export is FP32 NCHW.** Export with Ultralytics 8.4.246 + litert-torch 0.11.1 (`yolo export model=yolo26n.pt format=litert imgsz=640`) produces a 9.5 MB model with input `[1,3,640,640]` float32 (planar RGB, not NHWC) and output `[1,84,8400]` channels-first (no NMS-free head in this export). The app preprocesses CHW, runs the crosshair crop, and the parser supports both raw and NMS-free `[N,6]` heads.
2. **LiteRT 2.5.0 / Nearby 19.5.1 require Kotlin metadata 2.4.** Project uses Kotlin 2.4.21 (Gradle 8.14.3, AGP 8.13.2). LiteRT GPU on the emulator's software renderer took ~1.15 s vs ~80–100 ms CPU; the detector now times both at init and picks the faster backend (GPU preferred on ties), with CPU XNNPACK as guaranteed fallback.
3. **CPU image size API.** ARCore 1.58.0 exposes CPU image dimensions as `CameraConfig.getImageSize()` and GPU texture as `getTextureSize()`; the session picks the largest CPU config ≤ ~2.2 MP, then higher fps, then back-facing.
4. **Depth margin cap raised.** `margin(d) = 0.35 + 0.012·d²` with a 3 m cap would block >2 % of clean shots at 20 m under quadratic depth error growth. The cap is 6 m (margin at 20 m = 5.15 m); the cost is that at 20 m only a clearly nearer occluder blocks. Confirm with real Depth logs.
5. **Detector–capsule association needs a size-ratio gate.** A larger box always overlaps a smaller expected box at the crosshair, so a near bystander could be matched to a far player. Association now also requires detection/expected box height ratio within 1/1.8..1.8 and adds a log-ratio cost. Residual risk: a bystander at a similar distance to the target (ratio <1.8) can still share the target's expected box; depth (T1) is the backstop when the bystander is closer; masks/pose zones would be M9.
6. **UDP socket I/O must never run on Android's main thread.** Android throws `NetworkOnMainThreadException` on the first send/bind. `UdpTransport` now performs bind/receive/send/DNS on dedicated daemon threads with a bounded send queue. This was caught by the emulator Network Lab self-test, not by JVM tests.
7. **Geometric tolerance retuned once in simulation.** With angular slack 0.006 rad/m the simulated 20 m geometric recall was 74.6 % (gate 75 %); raised to 0.007 rad/m → 75.55 %. Real-phone recall still needs measurement.
8. **No physical ARCore phones were available** in the build environment. Emulator is T3 (`ArCoreApk` UNKNOWN_ERROR). M1/M2/M3-physical/M5-real-camera/M6-real-depth/M7-four-phone/M8-10-minute gates remain unverified; poster `.imgdb` is built on-device from bundled A3 JPGs (`AugmentedImageDatabase.addImage` with physical width 0.297 m) and needs real-poster validation.
9. **Verdict window.** AR shots wait the configured 80 ms `verdictWindowMs` after optimistic muzzle/haptic so late pose packets can be included before the final HitClaim/log. This sits inside the 150 ms trigger-to-final-feedback target on paper; measure per phone.

---

## 16. Product direction update (owner, 2026-12-18)

The owner asked for Real War to look and feel like the reference product, **Light Wars AR 8.0.1**, while keeping our advanced validation and local-only design. Light Wars was pulled from the owner's phone and inspected with REA/JADX/apktool/UnityPy plus live on-device screenshots; see `docs/LIGHT_WARS_REVERSE_ENGINEERING.md`.

Adopted from the reference (concepts/look only, original implementation/art): landscape UI; blue night-city backdrop with diagonal light beams; bold italic Rajdhani typography; bright green primary / royal blue secondary cut-corner buttons; HOME / ARMORY / RANKINGS / GUIDE tabs + gear; weapon hero showcase with PLAY; Choose Mode cards (SOLO / FREE FOR ALL / TEAMS + CREATE ROOM / JOIN ROOM); Armory with rarity cards and stat bars; local Standings; pre-deploy surroundings safety sheet; landscape HUD with circular pause/FIRE/AIM, vertical health, centre weapon view and ammo ticks; Light-Wars-style pause sheet and END THIS RUN confirm.

Retained differences (intentional): no store, currency, skins marketplace, battle pass, ads, analytics, Firebase, online accounts, cloud leaderboards, or UWB; all gameplay/hit identity still comes from shared poses + geometry with detector/depth as vetoes only; weapons are original (MK-17 PULSE, RAPTOR-50, HORNET-9) and feed real `GameRules`. Physical measurements from the owner's OnePlus CPH2585 confirm it is Tier T1 (ARCore + Depth via depth-from-motion; 1920×1080 CPU configs at 30 fps, no 60 fps config reported) — see `docs/measurements.md` and `docs/device-matrix.md`.
