# Development checkpoints

These are records, not Git tags, except where a tag is named. Commits are on `claude/project-thread-uewuz0` (which contains PR #1's branch). Nothing here has been pushed or merged since `1408811`.

| CP | Scope | Status | Source commit | Date | Automated evidence | Build | Device | Next action |
|---|---|---|---|---|---|---|---|---|
| CP-00 | Original game foundation | COMPLETE (upstream) | `2e5306d` (fork main = upstream main) | 2026-12-19 | upstream tests | upstream CI | upstream commit `05e1515` reports phone-verified gun visuals and Drone Solo for that older code | none |
| CP-01 | Armory, pickups, player systems | IMPLEMENTED, AUTOMATED PASS | `6933ee0`..`6301a08` (`feature/pickups-ammo-fixes`) | 2026-12-18/19 | core GameEngine*, ColorHit, RoomCode tests | BUILD PASS | partial: an early APK was tried on your phone on Dec 19; colour hits never phone-tested | device test |
| CP-02 | Lobby and room management (merge with your friend's flow) | IMPLEMENTED, AUTOMATED PASS | `2c354bd`, `7934404` (PR #1) | 2026-12-20 | RoomNode, LanBeacon, ArModels tests | BUILD PASS | UNVERIFIED | two-phone test |
| CP-03 | Weapon state machine | AUTOMATED PASS | `116bef7` | 2026-12-20 | WeaponStateMachineTest 28/28 | BUILD PASS | UNVERIFIED | — |
| CP-04 | Combat audio overhaul | IMPLEMENTED, AUTOMATED PASS (assets, mapping) | `8cf468e` | 2026-12-20 | matrix `audio` column, registry tests | BUILD PASS | UNVERIFIED (not listened to) | listening test |
| CP-05 | Combat visual overhaul | IMPLEMENTED | `8cf468e` | 2026-12-20 | CombatFxPreviewTest renders, pool bound test | BUILD PASS | UNVERIFIED | on-screen review |
| CP-06 | Impact feedback | IMPLEMENTED, AUTOMATED PASS (selection logic) | `8cf468e` | 2026-12-20 | planner/deduper tests, impact registry test | BUILD PASS | UNVERIFIED | debug range per material |
| CP-07 | Integrated debug build | BUILD PASS | `1408811` (PR #2 head, pushed) | 2026-12-20 | 234/234 | debug + release | UNVERIFIED | — |
| CP-09 | Bug fixes and regression testing (stabilization) | IMPLEMENTED, AUTOMATED PASS | `658fe13`, `7bcc0bf`, `b1f36b6`, docs commit tagged **`cp-09-stabilization`** (local tag) | 2026-12-20 | 249/249, lint 0 errors | debug + release BUILD PASS | UNVERIFIED | push (needs your approval) |
| CP-08 | Physical-device validation | **BLOCKED** (no device reachable; access needs your approval) | — | — | — | — | — | connect phone |
| CP-10 | CI verification and merge readiness | PARTIAL: workflow updated locally, never run | — | — | — | — | — | push, see Actions |
| CP-11 | Stable alpha release | NOT STARTED | — | — | — | — | — | after CP-08 and CP-10 |

CP-09 comes before CP-08 here because the code fixes could be done without hardware and the device pass couldn't.

Modified files per checkpoint: `git show --stat <commit>`.
