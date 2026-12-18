# Cross-platform + Rust — suggestion (researched 2026-12-19)

Question: Real War is Kotlin + Compose on Android only. What does cross-platform take, and can it
be built in Rust? Full evidence: `docs/CROSS_PLATFORM_RESEARCH.md` · `docs/RUST_MOBILE_RESEARCH.md`.

## Short answer

1. **Cross-platform = Android + iOS phones** (desktop only for the `:replay`/telemetry tools; web
   is out of scope for AR). The realistic plan is **Kotlin Multiplatform core + Compose
   Multiplatform for non-AR screens + native AR layer per OS + the existing UDP room protocol**.
2. **Rust is not the right way to make this app cross-platform in Dec 2026.** It is technically
   viable for a *shared core* behind UniFFI, but it means rewriting the 4,803-LOC / 119-test
   Kotlin core and adding a second toolchain while ARCore/ARKit/camera/ML/3D stay native anyway.
3. **Don't rewrite. Do this order:** KMP core → extract platform seams → share Compose screens →
   iOS shell with ARKit + LiteRT-Swift + native 3D stage → cross-platform UDP rooms → tune/verify
   on hardware. Rust can be revisited later for a non-mobile/server engine or if the team goes
   Rust-first.

## Why (facts fetched 2026-12-19)

- **Our shareable logic is already almost portable Kotlin.** `:core` is 21 files / 4,803 LOC,
  119 tests; 17/21 files have no JVM-only calls (2 only use `Locale.format`); only the 4 `net/`
  files use `java.net`/`java.nio`/threads. KMP (`jvm()` + `iosArm64`/`iosSimulatorArm64`) keeps
  the code and tests; Compose Multiplatform **1.13.0** (2026-12-01; iOS stable since 1.8.0,
  2025-05-06) can share the 2D Compose screens; Kotlin is 2.5.0 (2026-12-02), repo on 2.4.21.
- **iOS AR is ARKit, not ARCore.** Google's ARCore iOS SDK (1.58.0, SPM-only) covers Geospatial /
  Cloud Anchors / Augmented Faces / semantics — not the world-tracking, poster-image or Depth
  APIs this game uses. ARKit gives world tracking, `ARCamera.intrinsics` and image anchors
  (**max 4 tracked images** vs ARCore's 20 — our 2 posters are fine), but `sceneDepth` /
  `smoothedSceneDepth` are **LiDAR-only**: depth veto works only on LiDAR iPhones/iPads; other
  iPhones run AR + YOLO veto with depth veto disabled (tiered device check).
- **Detector carries over.** LiteRT 2.5.0 (2026-12-17) ships an iOS Swift `CompiledModel` API
  (CPU XNNPACK / Metal GPU, iOS 15+, same `.tflite`) — the same YOLO26n model can be reused; only
  benchmark/thermals unverified. ARKit also has person-segmentation masks / body tracking if
  wanted for the veto.
- **3D differs.** Filament supports iOS only through C++ (Metal); the Java/Kotlin bindings we use
  are Android-only. iOS needs either an ObjC++ Filament wrapper or a native SceneKit/RealityKit
  stage (faster to ship, different look/tooling).
- **Networking:** keep the shared UDP host/join room protocol as the cross-platform link (manual
  IP or QR first; iOS needs Local Network permission and multicast entitlement only for
  broadcast). Nearby Connections now has iOS Swift support but Wi-Fi LAN only (not device-tested);
  Android NSD / iOS Bonjour or MultipeerConnectivity are later discovery conveniences, not v1.
- **Flutter / React Native were checked and rejected for this app:** no single maintained
  cross-platform plugin covers ARCore+ARKit depth/image tracking; `:core` would be rewritten or
  bridged; ViroReact is active but scene-graph/cloud-platform oriented and does not reuse Kotlin.

## Rust facts (why it's a side option, not the main move)

- Rust stable **1.100.1** (2026-11-27), Edition 2024; `aarch64-linux-android` and
  `aarch64-apple-ios`/sim are **Tier 2** (std builds, no host tools); current Android NDK is r30.
  Packaging works: `cargo-ndk` 4.1.2 (2025-08-09) → `jniLibs` → Gradle; iOS = staticlib +
  Xcode framework/SwiftPM. `cargo-apk2` 1.6.0 (2026-12-11) exists; `xbuild` is stale (0.2.0,
  2022) and `cargo-mobile2` 0.23.0 is Tauri-only (no outside support).
- **Rust UI frameworks are not ready for a camera/AR-heavy app:** Slint 1.19.1 (Android/iOS
  docs, needs NDK r30+/Xcode, licensing terms), egui 0.38.1 (Android only, explicitly
  API-churn/non-native), Dioxus 0.7.10 (mobile is WebView-first, WGPU experimental), Bevy 0.20.1
  (pre-1.0, mobile examples), GPUI 0.3.0 (no Android, iOS experimental). As areweguiyet.com puts
  it, there is no mature consensus Rust UI.
- **No production ARCore/ARKit bindings in Rust** (official ARCore paths: Kotlin/Java, NDK C,
  Unity, Unreal, Web, iOS-SDK — no Rust); the `ndk` crate (0.9.0, 2024) has no camera module.
  Rust ML exists (`litert` 0.2.1 lagging its README and iOS "deferred", `tflitec`, `tract`,
  `ort` still RC, `candle`) but none removes the native AR shell.
- **FFI is workable but adds cost:** UniFFI 0.33.0 (2026-11-25) generates Kotlin + Swift from one
  interface (JNI Kotlin backend still experimental; JNA default), or hand-JNI + swift-bridge.
  Google's Rust wins are platform/system components (adb, DNS, Nearby Presence in Play Services),
  not Compose-style apps. Rust pays off for a shared deterministic core across Android/iOS/desktop
  or server/embedded — only if Rust owns the rules end-to-end (no parallel Kotlin/Rust core).

## Migration phases (relative risk; no invented hour estimates)

- **P0 — KMP core (low–medium):** convert `:core` to KMP (`jvm()` + iOS targets); move 17 pure
  files to `commonMain`, replace two `Locale` calls; port `net/` via `expect/actual` or Ktor
  `ktor-network`; move tests to `commonTest`; keep all 119 green on JVM + iOS simulator. Android
  ships unchanged.
- **P1 — Platform seams (low):** interfaces `PlatformAr` (session, tracking, pose, intrinsics,
  timestamp, camera frame, poster anchors), `PlatformDepth`, `PlatformDetector`, `PlatformStage`,
  `PlatformMotion`, `PlatformDiscovery`, `PlatformStore`; existing Android code implements them.
- **P2 — Shared Compose UI (low–medium):** lift theme, components, Home/Armory/Rankings/Choose/
  Settings/Manual/Network Lab/Device Check into CMP `commonMain`; fix the 3D hero via
  `PlatformStage` fallback; budget the toolchain bump (CMP 1.13 needs minSdk 24 / compileSdk
  37.1; repo is minSdk 29 / compileSdk 36).
- **P3 — iOS shell + AR MVP (high risk):** SwiftUI app hosting CMP screens; ARKit world tracking,
  `ARReferenceImage` (2 posters), pose/intrinsics adapters; LiteRT-Swift YOLO26n; UDP host/join
  manual IP/QR; depth veto only on LiDAR; native 3D stage (RealityKit/SceneKit first, Filament
  C++ optional).
- **P4 — Cross-platform rooms + discovery (medium):** prove Android↔iOS UDP rooms on real
  Wi-Fi/hotspot (loss/latency at 20–30 Hz, clock sync, iOS Local Network prompt, foreground-only
  hosting); add QR share; then NSD/Bonjour, optionally Nearby Swift (Wi-Fi LAN).
- **P5 — Parity + release (medium–high):** iOS device probe/tiers (LiDAR vs not), detector/thermal
  benchmarks, CI on macOS runner, TestFlight/Play; `:replay` stays the only desktop target.

## Open items to measure before committing (unverified)

- ARKit LiDAR depth accuracy/range for `DepthVeto`; real LiDAR share among target iPhones.
- LiteRT-Swift YOLO26n latency/FPS/thermals alongside ARKit + rendering.
- Android↔iOS UDP rooms over Wi-Fi/hotspot; iOS Local Network behaviour; Nearby Swift interop.
- CMP 1.13/Kotlin 2.5 compatibility; CMP overlay performance around a Metal AR view.
- Filament C++ vs RealityKit/SceneKit visual parity; ARKit pose-axis/timestamp calibration vs
  `SharedFrameEstimator` and `ClockSync`.
