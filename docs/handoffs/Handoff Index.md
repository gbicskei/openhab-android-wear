---
title: Handoff Index
tags: [handoff, index]
---
# Implementation Handoffs

Self-contained work packages for implementation agents. Each handoff came out of the 1.9.10 code audit (see [Feature Inventory: Known Issues](../concepts/Feature%20Inventory.md#known-issues) and [Feature Inventory: Inactive Code](../concepts/Feature%20Inventory.md#inactive-code)). Evidence was checked against the code on `master` at `d1a2f48` (release 1.9.10). Line numbers are approximate; use the symbol names.

## Open

| ID | Title | Priority | Status | Notes |
|----|-------|----------|--------|-------|
| [H25 Reduce battery drain](H25%20Reduce%20battery%20drain.md) | Battery drain (forum #125, #126) and tile SSE in a blocked background process | P1 | partial | B1–B5, B7–B9 done; B6 left: `ServerSelector` reset on reconnect, debug-mode auto-off after 24 h (approval needed). Battery baseline still to measure |
| [H26 Forum bug reports 1.9.10](H26%20Forum%20bug%20reports%201.9.10.md) | Rotary crown + command locale, `%%`, Material icons, icon search, Sync to Watch without password, label | P1 | partial | A–E done; F (`hideLabel`) open, now unblocked; D root cause needs a phone log |
| [R02 Re-review fix-handoff-fixes](R02%20Re-review%20fix-handoff-fixes.md) | Remaining fixes from the re-review | P2 | partial | M1–M5, steering and `GridPreviewActivity` done; M6 bullets 2–3 (unknown node id fallback, listener write order) and nits open |
| [H20 Verify remote push registration](H20%20Verify%20remote%20push%20registration.md) | Is `/mobileaudio/*` reachable via the cloud? | P2 | open | Waiting for the user's curl output |
| [H27 Multiple tiles](H27%20Multiple%20tiles.md) | Several wearOH tiles, one per page | P3 | open | Needs decision (A recommended) |

## Follow-ups

Bundles T, C, S and P were merged together on `fix/integration-bundles`. Open follow-ups, best done in one branch from `master`:

| Item | From | What |
|------|------|------|
| H26 F | bundle C | `hideLabel` slot field (now possible: bundle T's icon disk cache is merged) |
| H25 B6 | bundle C | `ServerSelector` reset only after network-change failures; debug-mode auto-off after 24 h (approval needed) |
| R02 M6 | re-review | `classifyIncoming` returns IGNORE when the local node id is unknown; write the preference stores before publishing a phone change |
| T-1 | review of `2aba6cd` | Gate status-dot redraws on `isLiveAllowed` and an interactive screen instead of `tileVisible` |
| T-2 | review of `2aba6cd` | Move `serverActivityTracker.begin()` inside the `try` in `runSseSession` |
| T-3 | review of `e4ae764` | Escalate the `/rest/events/states` backoff after repeated timeouts (30s → 2 min → 10 min) |
| T-4 | review of `e4ae764` | Send `X-Accel-Buffering: no` on `ItemStatesStream` (likely cause of the 5.7s timeouts behind nginx; unverified) |
| T-5 | review of `5c332ee` | Group-topic subscription also for double-tap, action and nested-group items |
| H24 item 7 | bundle S | Optional: the phone deletes its own settings DataItem after the watch applied it |

## Accepted

Implemented and accepted in review. H01–H23 and R01 came through `fix/handoff-fixes` (#4); H24, H25, H26, H28 and R02 items through the four bundles on `fix/integration-bundles`. Finished handoff files were removed.

| ID | Commit | Summary |
|----|--------|---------|
| H01 | `f8a3958` | Auth header only on placeholder (openHAB) requests; Google TTS on `plainClient` |
| H02 | `9dbe322` | `DebugSetupActivity` moved to the `debug` source set |
| H03 | `2428edd` | Authorization/Cookie headers and `key=` redacted in debug HTTP logs; watch at HEADERS |
| H04 | `09f5502` | Version mismatch derived from connection + version (survives reconnect) |
| H05 | `be7e790` | Save & Sync awaits the save outcome; cancel sends nothing |
| H06 | `aa96bc6` | Config version check uses Config Server auth (Bearer first) |
| H07 | `38f32f6` | `complementAction` persisted in the tile disk cache |
| H08 | `863ea65` | `settings_need_sync` removed and cleared |
| H09 | `f06bd43` | Complement + Auto: single tap opens control, double tap toggles |
| H10 | `9b665a3` | Nav icon resource ID `icon_nav_{page}_{slot}` via one helper |
| H11 | `a79324e` | Read-aloud default off; voice default `en-US-Wavenet-D` |
| H12 | `9644ab1` | ChoicePicker / ToggleControl close after the send completes |
| H14 | `cf904c2` | Deploy scripts target `:watch` and the real package |
| H16 | `073b282` | Unreachable code and Horologist removed |
| H18 | `9a27a39` | GitHub Actions CI: build + unit tests + informational lint |
| H19 | `fad0b45` | Tap routing extracted to `TapRouting.kt` with table-driven tests |
| H13 | `1217b80`, `1cf4894`, `d9b315e` | Watch-side settings write-back; own writes by source node; locked, init-gated mutations (end to end needs H24) |
| H15 | `aca85e8`, `825de7c` | CHANGELOG 1.9.2–1.9.10, rendering fixed, vault mirror |
| H17 | — (untracked `.kiro/`) | Steering facts corrected (include paths still stale, R02) |
| H22 | `a6700a7`, `adc4074` | Assistant status in phone Misc; request failures handled |
| H23 | `2817747`, `97ee9e0` | "wearOH not installed" detection; capability cache fixed |
| H21 | `38f7bdb` | Legacy flat docs removed; vault converted to standard relative Markdown links (GitHub-renderable); index renamed to `docs/README.md`; README and steering point at the vault |
| R01 | `1cf4894..483cccd` | First review: must-fix 1–4 and follow-ups F1–F20 done; F4 → H24 |
| H24 | bundle S (`fix/bundle-s`) | Phone Watch Settings live refresh; settings read by node; `writtenAt` on every write (includes R02 M1) |
| H25 (B1–B5, B7–B9) | bundles T and C | Bounded icon retry + negative cache, control-screen SSE only while visible, tile SSE lifecycle and live window, coalesced renders, complication document cache, blocked-network pause, no-credentials fast fail, FCM work policies |
| H28 | bundle T | Commands never gated on liveness (retry + status dot), cached render first, disk icon cache, `/rest/events/states` batch fetch, network-change retry, local-server hint |
| H26 (A–E) | bundles C and P | Rotary crown accumulation + `Locale.ROOT` commands, `%%` unescape, Material icons via Iconify, picker batch fetch + error placeholder, Sync to Watch without password |
| R02 (M1–M5) | bundles S and P | Settings DataItem per node, theme picker flush, assistant check timeout, real sync result on the Connection screen, closed responses; `GridPreviewActivity` debug-only |
| T extras | bundle T | Implicit tile enter on watches without enter/leave events (`284fcf1`), batch-stream transient backoff (`e4ae764`), status dot SSE colour + blink (`2aba6cd`), group topic subscription (`5c332ee`) |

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
  Add or extend unit tests where the handoff asks. Existing tests: [Development: Tests](../development/Development.md#tests). GitHub Actions doesn't run for this repo, so build both apps (debug and release) locally.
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
