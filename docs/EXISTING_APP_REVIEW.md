# Existing App Review — before any code changes

Date: 2026-12-18
Repo at inspection: `/Users/aryankinha/Downloads/AVR`

## What existed

- `LIGHTS_WAR_AR_SPEC.md` at the repository root (the spec was not under `docs/`, so a copy now lives at `docs/LIGHTS_WAR_AR_SPEC.md`).
- No Android project, no Gradle files, no source, no assets, no app, no hit logic. The repo is effectively empty.

## Stack

None yet. Target stack from spec section 7.8: native Kotlin Android, ARCore, LiteRT, Nearby Connections, minimal OpenGL/Compose UI, no game engine.

## How hits are decided today

No existing implementation. There is no hit logic to preserve.

## Differences from spec section 7

Every section 7 component is missing and must be built:

| Spec component | Status before build |
|---|---|
| 7.2.1 ArSession layer | Missing |
| 7.2.2 SharedFrame (Augmented Image poster) | Missing |
| 7.2.3 PoseBus | Missing |
| 7.2.4 Transport (UDP-LAN, Nearby STAR, clock sync) | Missing |
| 7.2.5 HitResolver (ray vs capsule + vetoes) | Missing |
| 7.2.6 Detector (LiteRT YOLO person, crop) | Missing |
| 7.2.7 GameState | Missing |
| 7.2.8 UI / Feedback | Missing |
| 7.2.9 Telemetry / replay | Missing |
| Minimal dependencies / no engine | Will follow |

## Plan consequence

Scaffold from scratch, keep all hit identity logic in pure Kotlin/JVM (`:core`) so it is unit-testable and replayable, and keep ARCore/Android-specific adapters thin in `:app`.
