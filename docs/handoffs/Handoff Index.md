---
type: index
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
| [H31 Live shutter position](H31%20Live%20shutter%20position.md) | Shutter ring follows the reported position while open | P2 | in-progress | Forum feedback; `fix/h31-shutter-position`; implemented, device checks pending |
| [H32 Switch server after a network change](H32%20Switch%20server%20after%20a%20network%20change.md) | Re-race on network change, one failover retry in the interceptor | P2 | in-progress | Forum feedback; `fix/h32-server-switch`; implemented, device checks pending |
| [H36 Branded launch screen on the watch](H36%20Branded%20launch%20screen%20on%20the%20watch.md) | App icon 48 dp on black at start (Google Play Wear quality warning) | P1 | in-progress | `fix/h36-branded-launch`; implemented, device checks pending |
| [H30 Confirmation dialog language and buttons](H30%20Confirmation%20dialog%20language%20and%20buttons.md) | One dialog, icon-only ✕ / ✓, texts in resources | P2 | in-progress | Forum feedback; `feat/translations`, 1st; implemented, device checks pending |
| [H33 Watch app translations and language setting](H33%20Watch%20app%20translations%20and%20language%20setting.md) | Watch strings in resources, shared language setting, picker | P2 | in-progress | `feat/translations`, 2nd; implemented, device checks pending |
| [H34 Phone app translations and language setting](H34%20Phone%20app%20translations%20and%20language%20setting.md) | Phone strings in resources, language picker, sync | P2 | in-progress | `feat/translations`, 3rd; implemented, device checks pending |
| [H35 Translation script and 40 languages](H35%20Translation%20script%20and%2040%20languages.md) | Google Translate script, 40 languages, length check | P2 | in-progress | `feat/translations`, 4th; implemented, device checks pending |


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
| H18 | GitHub Actions CI: build + unit tests + informational lint (see [CI](../development/CI.md)) |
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
| H29 | Tile layout in right-to-left: elements positioned from the physical left (`HORIZONTAL_ALIGN_LEFT`, `positionedBox` in `TileLayout.kt`, unit-tested); the phone preview uses `absoluteOffset`. Released in 1.10.2 |

## Decisions (agreed 2026-12-12)

| Handoff | Decision |
|---------|----------|
| H09 | Match the editor: complement + Auto → single tap opens the control, double tap toggles |
| H11 | Notification read-aloud defaults to off; `serverTtsVoice` defaults to `en-US-Wavenet-D` everywhere |
| H13 | Watch-side settings changes are written back to `/openhab/watch-settings` |
| H16 | Delete the listed code; wire in the assistant status (H22) and app-installed detection (H23); drop the `open-tile-editor` deep link |

## Release

1.10.0 was released on 2026-12-13, followed by 1.10.1 and 1.10.2 (watch 153, phone 154), which is the version on `master`. The 1.10.0 checklist asked for the battery baseline (H25 step 1) and the gate-open timeline (H28 step 1) on the watch; whether they were run is not recorded here.

For every release, publish phone and watch together: a major or minor bump blocks sync between mismatched versions ([Version Sync](../development/Version%20Sync.md)).

Release mechanics: [CI](../development/CI.md) and [Distribution](../development/Distribution.md). A release pull request to `develop` carries new `releaseNotes` (and the `appVersionName` bump, if any); whoever opens it drafts the notes, and the owner reviews them before the merge. CI bumps the version codes.

## Rules for contributors

- **One branch per piece of work.** Code and docs for a change go on the same branch, which targets `develop` through a pull request. Never commit to `master`. Pull before you commit and stage only the files you changed.
- **Read first.** Read the files in the handoff's Evidence section before editing. If the code no longer matches the evidence, stop and report back instead of guessing.
- **Stay in scope.** Do only what the handoff asks; no drive-by refactors. Anything else you find goes into your final report.
- **Build and test before reporting done:**
  ```bash
  ./gradlew :watch:assembleDebug :phone:assembleDebug
  ./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest
  ```
  Add or extend unit tests where the handoff asks. Existing tests: [Development: Tests](../development/Development.md#tests). [CI](../development/CI.md) builds the debug apps and runs the unit tests on push and pull request, but not the release build, so build both apps (debug and release) locally as well.
- **Device testing.** Don't run deploy scripts or touch devices unless the owner asks. List the manual checks you couldn't run.
- **Secrets.** Never read or print `keystore.properties`, `local.properties`, `play-service-account.json` or `*.jks`.
- **Version.** Don't edit the version codes (CI bumps them). Edit `appVersionName` and `releaseNotes` in `gradle.properties` only in a release pull request.
- **Docs.** When you're done, update the pages listed under "Docs to update". In [Feature Inventory](../concepts/Feature%20Inventory.md), remove the fixed row from Known Issues / Inactive Code. Add a short "Resolution" section to the handoff (branch, summary, tests run, manual checks pending). The reviewer sets `status: done` after reading the merged code.
- **Review.** Before handing back, check the diff against the handoff's acceptance criteria. A reviewer then reads the committed code and docs against them and reports findings in the pull request.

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
