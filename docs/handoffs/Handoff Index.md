---
title: Handoff Index
tags: [handoff, index]
---
# Implementation Handoffs

Self-contained work packages for implementation agents. Each handoff came out of the 1.9.10 code audit (see [Feature Inventory: Known Issues](../concepts/Feature%20Inventory.md#known-issues) and [Feature Inventory: Inactive Code](../concepts/Feature%20Inventory.md#inactive-code)). Evidence was checked against the code on `master` at `d1a2f48` (release 1.9.10). Line numbers are approximate; use the symbol names.

## Open

| ID | Title | Priority | Status | Notes |
|----|-------|----------|--------|-------|
| [R02 Re-review fix-handoff-fixes](R02%20Re-review%20fix-handoff-fixes.md) | Remaining fixes from the re-review | P1 | open | M2–M5, steering include paths, `GridPreviewActivity`; M6 partly done by `b5c8e11`; M1 moved to H24 |
| [H25 Reduce battery drain](H25%20Reduce%20battery%20drain.md) | Battery drain (forum #125, #126) and tile SSE in a blocked background process | P1 | partial | B1, B3, B4, B7–B9 done by bundle T (see Accepted); B2, B5, B6 open (bundle C) |
| [H26 Forum bug reports 1.9.10](H26%20Forum%20bug%20reports%201.9.10.md) | Rotary crown + command locale, `%%`, Material icons, icon search, Sync to Watch without password, label | P1 | open | Forum #124 |
| [H24 Phone Watch Settings live refresh](H24%20Phone%20Watch%20Settings%20live%20refresh.md) | Settings sync: live refresh, read by node, write nonce | P1 | open | Includes R02 M1; H13 complete end to end only after this |
| [H20 Verify remote push registration](H20%20Verify%20remote%20push%20registration.md) | Is `/mobileaudio/*` reachable via the cloud? | P2 | open | Waiting for the user's curl output |
| [H27 Multiple tiles](H27%20Multiple%20tiles.md) | Several wearOH tiles, one per page | P3 | open | Needs decision (A recommended) |

## Bundles

Several handoffs touch the same files. Run them as these bundles, one branch each, based on `master` (`fix/handoff-fixes` was merged in #4, `c55291a`):

| Bundle | Handoffs | Main files | Run in parallel with |
|--------|----------|------------|----------------------|
| T Tile runtime | H25 (B1, B3, B4, B7–B9) → H28 | `OpenHabTileService`, `TileStateEventSource`, `IconResolver`/`IconCompositor`, `OpenHabRepository`, `TileActionReceiver`, FCM workers | S, P |
| C Controls & complications | H25 (B2, B5, B6) → H26 A, B, F | `ui/control/*`, `complication/*`, `QuantityFormatter`, `CachingDns`, `TileItem` (`hideLabel`) | S, P; H26 F touches `IconCompositor` → after T's icon-cache change |
| S Settings sync | H24 | `WatchSettingsDataStore`, `WearDataLayerListenerService`, phone `WatchSettingsDataItemClient`/`ViewModel`, `WatchSettingsPayload` | T, C, P |
| P Phone fixes | R02 (M2–M5, steering, GridPreview) → H26 C, D, E | `ThemePickerActivity`, `AssistantSetupViewModel`, `SetupScreen`/`SetupViewModel`, `ConnectionTester`, `IconPickerDialog`, `WatchPreview` | T, C, S; H26 C also touches watch `IconResolver` → rebase on T |
| later | H20 (after the curl result), H27 (after the decision) | | |

## Accepted

Implemented on `fix/handoff-fixes` and accepted in the R01 review (or done after it and re-reviewed in [R02 Re-review fix-handoff-fixes](R02%20Re-review%20fix-handoff-fixes.md)). The handoff files and R01 were removed.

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
| H25 (B1, B3, B4, B7, B8, B9) | `fd3ae43`, `982baf8`, `f39c711`, `5df1800`, `6a69134`, `a7064dd`, `6c6fc08` | Tile runtime battery fixes (branch `fix/bundle-t`); B7 and batterystats device checks pending |
| H28 | `d171cbe`, `9dd1b1f`, `501226b`, `ec2d6f6`, `f79758f`, `36aa67e` | Cold tile open and command latency (branch `fix/bundle-t`, steps 2–7; step 1 timeline and device checks pending on the watch) |

## Decisions (agreed 2026-12-12)

| Handoff | Decision |
|---------|----------|
| H09 | Match the editor: complement + Auto → single tap opens the control, double tap toggles |
| H11 | Notification read-aloud defaults to off; `serverTtsVoice` defaults to `en-US-Wavenet-D` everywhere |
| H13 | Watch-side settings changes are written back to `/openhab/watch-settings` |
| H16 | Delete the listed code; wire in the assistant status (H22) and app-installed detection (H23); drop the `open-tile-editor` deep link |

## Release

`fix/handoff-fixes` is merged into `master` (#4, `c55291a`, version 1.10.0). Before cutting the Play release, fix R02 M2 and M4 and reword the two over-claiming release-note sentences (see R02). Release mechanics: [Distribution](../development/Distribution.md). The user bumps `appVersionName` and `releaseNotes`; agents don't.

## Rules for implementation agents

- **One branch per piece of work.** Never commit to `master`. Commit only when the user asks.
- **Read first.** Read the files in the handoff's Evidence section before editing. If the code no longer matches the evidence, stop and report back instead of guessing.
- **Stay in scope.** Do only what the handoff asks; no drive-by refactors. Anything else you find goes into your final report.
- **Build and test before reporting done:**
  ```bash
  ./gradlew :watch:assembleDebug :phone:assembleDebug
  ./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest
  ```
  Add or extend unit tests where the handoff asks. Existing tests: [Development: Tests](../development/Development.md#tests). Once H18 lands, CI must be green too.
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
