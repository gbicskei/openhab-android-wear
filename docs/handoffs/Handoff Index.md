---
title: Handoff Index
tags: [handoff, index]
---
# Implementation Handoffs

Self-contained work packages. Each handoff came out of the 1.9.10 code audit (see [Feature Inventory: Known Issues](../concepts/Feature%20Inventory.md#known-issues) and [Feature Inventory: Inactive Code](../concepts/Feature%20Inventory.md#inactive-code)). Evidence was checked against the code of release 1.9.10. Line numbers are approximate; use the symbol names.

## Open

| ID | Title | Priority | Status | Notes |
|----|-------|----------|--------|-------|
| [H20 Verify remote push registration](H20%20Verify%20remote%20push%20registration.md) | Is `/mobileaudio/*` reachable via the cloud? | P2 | open | Waiting for the user's curl output |
| [H27 Multiple tiles](H27%20Multiple%20tiles.md) | Several wearOH tiles, one per page | P3 | open | Needs decision (A recommended) |

## Follow-ups

Done on `fix/followups` (see Accepted). H25, H26 and R02 are closed and their files removed. Still open:

| Item | From | What |
|------|------|------|
| H25 B6b | bundle C | Debug-mode auto-off after 24 h: deferred, needs the user's approval |
| H24 item 7 | bundle S | Optional: the phone deletes its own settings DataItem after the watch applied it. Skipped: the watch uses the phone's item as a restore source when it has none of its own, so deleting it needs a design decision |

## Accepted

Implemented and accepted in review. H01–H23 and R01 came through `fix/handoff-fixes`; H24, H25, H26, H28 and R02 items through the four bundles on `fix/integration-bundles`. Finished handoff files were removed.

| ID | Summary |
|----|---------|
| H01 | Auth header only on placeholder (openHAB) requests; Google TTS on `plainClient` |
| H02 | `DebugSetupActivity` moved to the `debug` source set |
| H03 | Authorization/Cookie headers and `key=` redacted in debug HTTP logs; watch at HEADERS |
| H04 | Version mismatch derived from connection + version (survives reconnect) |
| H05 | Save & Sync awaits the save outcome; cancel sends nothing |
| H06 | Config version check uses Config Server auth (Bearer first) |
| H07 | `complementAction` persisted in the tile disk cache |
| H08 | `settings_need_sync` removed and cleared |
| H09 | Complement + Auto: single tap opens control, double tap toggles |
| H10 | Nav icon resource ID `icon_nav_{page}_{slot}` via one helper |
| H11 | Read-aloud default off; voice default `en-US-Wavenet-D` |
| H12 | ChoicePicker / ToggleControl close after the send completes |
| H14 | Deploy scripts target `:watch` and the real package |
| H16 | Unreachable code and Horologist removed |
| H18 | GitHub Actions CI: build + unit tests + informational lint |
| H19 | Tap routing extracted to `TapRouting.kt` with table-driven tests |
| H13 | Watch-side settings write-back; own writes by source node; locked, init-gated mutations (end to end needs H24) |
| H15 | CHANGELOG 1.9.2–1.9.10, rendering fixed, vault mirror |
| H17 | Local developer notes corrected |
| H22 | Assistant status in phone Misc; request failures handled |
| H23 | "wearOH not installed" detection; capability cache fixed |
| H21 | Legacy flat docs removed; vault converted to standard relative Markdown links (GitHub-renderable); index renamed to `docs/README.md`; README and steering point at the vault |
| R01 | First review: must-fix 1–4 and follow-ups F1–F20 done; F4 → H24 |
| H24 | Phone Watch Settings live refresh; settings read by node; `writtenAt` on every write (includes R02 M1) |
| H25 (B1–B5, B7–B9) | Bounded icon retry + negative cache, control-screen SSE only while visible, tile SSE lifecycle and live window, coalesced renders, complication document cache, blocked-network pause, no-credentials fast fail, FCM work policies |
| H28 | Commands never gated on liveness (retry + status dot), cached render first, disk icon cache, `/rest/events/states` batch fetch, network-change retry, local-server hint |
| H26 (A–E) | Rotary crown accumulation + `Locale.ROOT` commands, `%%` unescape, Material icons via Iconify, picker batch fetch + error placeholder, Sync to Watch without password |
| R02 (M1–M5) | Settings DataItem per node, theme picker flush, assistant check timeout, real sync result on the Connection screen, closed responses; `GridPreviewActivity` debug-only |
| H26 F | `hideLabel` slot field (phone switch, compositor, disk cache); nav slots without a label show the target page label |
| H25 B6a | `ServerSelector` reset only at connection start and after network-change failures |
| Review fixes | Shared SSE client actually used (H25 B7 step 5); `playTestVoice` response closed |
| R02 M6 + nits | Unknown local node id ignores events; preference stores written before publishing; one-liner nits (two skipped, see R02) |
| T-1 | Status-dot redraws gated on `isLiveAllowed` and an interactive screen |
| T-2 | `serverActivityTracker.begin()` inside the try/finally in `runSseSession` |
| T-3 | States-stream backoff escalates 30s, 2 min, 10 min after consecutive transient failures |
| T-4 | `X-Accel-Buffering: no` on the states stream |
| T-5 | Group topics also for double-tap, action and nested-group items |
| T extras | Implicit tile enter on watches without enter/leave events, batch-stream transient backoff, status dot SSE colour + blink, group topic subscription |

## Decisions (agreed 2026-12-12)

| Handoff | Decision |
|---------|----------|
| H09 | Match the editor: complement + Auto → single tap opens the control, double tap toggles |
| H11 | Notification read-aloud defaults to off; `serverTtsVoice` defaults to `en-US-Wavenet-D` everywhere |
| H13 | Watch-side settings changes are written back to `/openhab/watch-settings` |
| H16 | Delete the listed code; wire in the assistant status (H22) and app-installed detection (H23); drop the `open-tile-editor` deep link |

## Release

`master` has version 1.10.0 (unreleased). Before cutting the Play release:

- Run the battery baseline (H25 step 1) and the gate-open timeline (H28 step 1) on the watch.
- Reword the release-note sentences about settings sync and double tap in `gradle.properties` to match what shipped.
- Publish phone and watch in the same release (major/minor bump blocks sync between 1.9 and 1.10).

Release mechanics: [Distribution](../development/Distribution.md). The owner bumps `appVersionName` and `releaseNotes`.

## Rules for contributors

- **One branch per piece of work.** Never commit to `master`. Commit only when the owner asks.
- **Read first.** Read the files in the handoff's Evidence section before editing. If the code no longer matches the evidence, stop and report back instead of guessing.
- **Stay in scope.** Do only what the handoff asks; no drive-by refactors. Anything else you find goes into your final report.
- **Build and test before reporting done:**
  ```bash
  ./gradlew :watch:assembleDebug :phone:assembleDebug
  ./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest
  ```
  Add or extend unit tests where the handoff asks. Existing tests: [Development: Tests](../development/Development.md#tests). GitHub Actions doesn't run for this repo, so build both apps (debug and release) locally.
- **Device testing.** Don't run deploy scripts or touch devices unless the owner asks. List the manual checks you couldn't run.
- **Secrets.** Never read or print `keystore.properties`, `local.properties`, `play-service-account.json` or `*.jks`.
- **Version.** Don't bump versions or edit `gradle.properties`.
- **Docs.** When you're done, update the pages listed under "Docs to update". In [Feature Inventory](../concepts/Feature%20Inventory.md), remove the fixed row from Known Issues / Inactive Code. Set the handoff's frontmatter `status: done` and add a short "Resolution" section (branch, summary, tests run, manual checks pending).
- **Review.** Before handing back, check the diff against the handoff's acceptance criteria.

## Handoff format

Each handoff has frontmatter `id`, `status` (`open` / `in-progress` / `blocked` / `done`), `priority`, `area`, and `decision` where one was made. The sections are:

- Goal
- Context
- Evidence
- Required changes
- Acceptance criteria
- Tests
- Out of scope
- Docs to update

Copy [_Handoff Template](_Handoff%20Template.md) for new ones.
