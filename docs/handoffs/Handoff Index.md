---
type: index
title: Handoff Index
tags: [handoff, index]
---
# Implementation Handoffs

Self-contained work packages for implementation agents. Each handoff came out of the 1.9.10 code audit (see [Feature Inventory: Known Issues](../concepts/Feature%20Inventory.md#known-issues) and [Feature Inventory: Inactive Code](../concepts/Feature%20Inventory.md#inactive-code)). Evidence was checked against the code on `master` at `8cb2d2e` (release 1.9.10). Line numbers are approximate; use the symbol names. Commit hashes on this page are those of the history published on GitHub (2026-12-21); the work was done in a repository whose hashes differ, so hashes inside older commit messages may not resolve.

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

Implemented and accepted in review. H01–H23 and R01 came through `fix/handoff-fixes` (merge `e6307ca`); H24, H25, H26, H28 and R02 items through the four bundles on `fix/integration-bundles`. Finished handoff files were removed.

| ID | Commit | Summary |
|----|--------|---------|
| H01 | `90f7a53` | Auth header only on placeholder (openHAB) requests; Google TTS on `plainClient` |
| H02 | `a815462` | `DebugSetupActivity` moved to the `debug` source set |
| H03 | `0e2d1ba` | Authorization/Cookie headers and `key=` redacted in debug HTTP logs; watch at HEADERS |
| H04 | `e9f77d2` | Version mismatch derived from connection + version (survives reconnect) |
| H05 | `3cd5a67` | Save & Sync awaits the save outcome; cancel sends nothing |
| H06 | `a4e22f2` | Config version check uses Config Server auth (Bearer first) |
| H07 | `4ce97bc` | `complementAction` persisted in the tile disk cache |
| H08 | `47865ca` | `settings_need_sync` removed and cleared |
| H09 | `d6c4bf4` | Complement + Auto: single tap opens control, double tap toggles |
| H10 | `b84d448` | Nav icon resource ID `icon_nav_{page}_{slot}` via one helper |
| H11 | `01fe43d` | Read-aloud default off; voice default `en-US-Wavenet-D` |
| H12 | `483333c` | ChoicePicker / ToggleControl close after the send completes |
| H14 | `c82695c` | Deploy scripts target `:watch` and the real package |
| H16 | `13dae69` | Unreachable code and Horologist removed |
| H18 | `184b118` | GitHub Actions CI: build + unit tests + informational lint (removed in `a3a79f2`, re-added with a release workflow: [CI](../development/CI.md)) |
| H19 | `ee6d123` | Tap routing extracted to `TapRouting.kt` with table-driven tests |
| H13 | `2a1cfa6`, `5fd6d1d`, `5b6cd39` | Watch-side settings write-back; own writes by source node; locked, init-gated mutations (end to end needs H24) |
| H15 | `03b8f2f`, `56a7454` | CHANGELOG 1.9.2–1.9.10, rendering fixed, vault mirror |
| H17 | — (untracked `.kiro/`) | Steering facts corrected (include paths still stale, R02) |
| H22 | `ce26fc1`, `c61185c` | Assistant status in phone Misc; request failures handled |
| H23 | `aa0b44a`, `6a0e218` | "wearOH not installed" detection; capability cache fixed |
| H21 | `3473c85` | Legacy flat docs removed; vault converted to standard relative Markdown links (GitHub-renderable); index renamed to `docs/README.md`; README and steering point at the vault |
| R01 | `5fd6d1d..2f36885` | First review: must-fix 1–4 and follow-ups F1–F20 done; F4 → H24 |
| H24 | bundle S (`fix/bundle-s`) | Phone Watch Settings live refresh; settings read by node; `writtenAt` on every write (includes R02 M1) |
| H25 (B1–B5, B7–B9) | bundles T and C | Bounded icon retry + negative cache, control-screen SSE only while visible, tile SSE lifecycle and live window, coalesced renders, complication document cache, blocked-network pause, no-credentials fast fail, FCM work policies |
| H28 | bundle T | Commands never gated on liveness (retry + status dot), cached render first, disk icon cache, `/rest/events/states` batch fetch, network-change retry, local-server hint |
| H26 (A–E) | bundles C and P | Rotary crown accumulation + `Locale.ROOT` commands, `%%` unescape, Material icons via Iconify, picker batch fetch + error placeholder, Sync to Watch without password |
| R02 (M1–M5) | bundles S and P | Settings DataItem per node, theme picker flush, assistant check timeout, real sync result on the Connection screen, closed responses; `GridPreviewActivity` debug-only |
| H26 F | `1b0ee98` | `hideLabel` slot field (phone switch, compositor, disk cache); nav slots without a label show the target page label |
| H25 B6a | `0f68d1c` | `ServerSelector` reset only at connection start and after network-change failures |
| Review fixes | `92d3223`, `bc90a3e` | Shared SSE client actually used (H25 B7 step 5); `playTestVoice` response closed |
| R02 M6 + nits | `e8955f1`, `84e7eca` | Unknown local node id ignores events; preference stores written before publishing; one-liner nits (two skipped, see R02) |
| T-1 | `23eb3be` | Status-dot redraws gated on `isLiveAllowed` and an interactive screen |
| T-2 | `b644237` | `serverActivityTracker.begin()` inside the try/finally in `runSseSession` |
| T-3 | `8d40d68` | States-stream backoff escalates 30s, 2 min, 10 min after consecutive transient failures |
| T-4 | `1b667fb` | `X-Accel-Buffering: no` on the states stream |
| T-5 | `5b5e7d5` | Group topics also for double-tap, action and nested-group items |
| T extras | bundle T | Implicit tile enter on watches without enter/leave events (`f140519`), batch-stream transient backoff (`2de0d49`), status dot SSE colour + blink (`5684548`), group topic subscription (`3a3a6db`) |
| H29 | `041a046` | Tile layout in right-to-left: elements positioned from the physical left (`HORIZONTAL_ALIGN_LEFT`, `positionedBox` in `TileLayout.kt`, unit-tested); the phone preview uses `absoluteOffset`. Released in 1.10.2 |

## Decisions (agreed 2026-12-12)

| Handoff | Decision |
|---------|----------|
| H09 | Match the editor: complement + Auto → single tap opens the control, double tap toggles |
| H11 | Notification read-aloud defaults to off; `serverTtsVoice` defaults to `en-US-Wavenet-D` everywhere |
| H13 | Watch-side settings changes are written back to `/openhab/watch-settings` |
| H16 | Delete the listed code; wire in the assistant status (H22) and app-installed detection (H23); drop the `open-tile-editor` deep link |

## Release

1.10.0 was released on 2026-12-13 (`43ce1c2`), followed by 1.10.1 (`e028e1b`) and 1.10.2 (`0f8b1f8`, watch 153, phone 154), which is the version on `master`. The 1.10.0 checklist asked for the battery baseline (H25 step 1) and the gate-open timeline (H28 step 1) on the watch; whether they were run is not recorded here.

For every release, publish phone and watch together: a major or minor bump blocks sync between mismatched versions ([Version Sync](../development/Version%20Sync.md)).

Release mechanics: [Distribution](../development/Distribution.md). The user bumps `appVersionName` and `releaseNotes`; agents don't.

## Rules for implementation agents

- **One branch per piece of work.** Never commit to `master`. Commit only when the user asks.
- **Read first.** Read the files in the handoff's Evidence section before editing. If the code no longer matches the evidence, stop and report back instead of guessing.
- **Stay in scope.** Do only what the handoff asks; no drive-by refactors. Anything else you find goes into your final report.
- **Build and test before reporting done:**
  ```bash
  ./gradlew :watch:assembleDebug :phone:assembleDebug
  ./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest
  ```
  Add or extend unit tests where the handoff asks. Existing tests: [Development: Tests](../development/Development.md#tests). [CI](../development/CI.md) builds the debug apps and runs the unit tests on push and pull request, but not the release build, so build both apps (debug and release) locally as well.
- **Device testing.** Don't run deploy scripts or touch devices unless the user asks. List the manual checks you couldn't run.
- **Secrets.** Never read or print `keystore.properties`, `local.properties`, `play-service-account.json` or `*.jks`.
- **Version.** Don't bump versions or edit `gradle.properties`.
- **Docs.** When you're done, update the vault notes listed under "Docs to update". In [Feature Inventory](../concepts/Feature%20Inventory.md), remove the fixed row from Known Issues / Inactive Code. Set the handoff's frontmatter `status: done` and add a short "Resolution" section (branch, summary, tests run, manual checks pending).
- **Review.** Before handing back, check the diff against the handoff's acceptance criteria. The user may run the `semantic_reviewer` agent on the branch with the handoff as context.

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
