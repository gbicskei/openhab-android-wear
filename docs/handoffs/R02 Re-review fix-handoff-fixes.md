---
title: "R02 Re-review fix/handoff-fixes"
id: R02
status: done
priority: P1
area: review
tags: [handoff, review]
branch: fix/handoff-fixes
reviewed: 2026-12-12 (12 commits, 1cf4894..483cccd)
---
# R02 Re-review: fix/handoff-fixes

Re-review of the 12 `R01:` commits made in response to R01 (first review, done).

**Verdict: approve with fixes.** All four R01 must-fix items are fixed at code level, and none of the new commits is a regression against `master`. Before 1.9.12 ships, fix the items in [Fix before release](#fix-before-release).

## Verification

- Clean worktree: assembleDebug + assembleRelease (both apps), watch + phone unit tests: **BUILD SUCCESSFUL, 503 tests, 0 failures** (was 487).
- `bash -n` passes on both deploy scripts.
- CHANGELOG vault mirror diff is empty; the legacy-doc revert is clean (`git diff master -- docs/complications.md docs/connection.md` is empty).
- Vault link check: OK.
- Not done: device tests, the CI run on GitHub.

## R01 items

| Item | Result |
|------|--------|
| Must-fix 1 (H13 echo detection) | **Partial.** Classification by source node (`uri.host == localNodeId`) is correct and unit-tested. End to end it still depends on the two-DataItem problem below |
| Must-fix 2 (H23 capability cache) | Fixed. Cache is reset at flow start, the listener only invalidates, and Guava was replaced by `concurrent-futures-ktx` 1.1.0 |
| Must-fix 3 (H22 crash) | Fixed. One minor regression: the timeout no longer covers the send (see M3) |
| Must-fix 4 (H15 CHANGELOG) | Fixed |
| F1 lock, F2 init gate, F6, F7, F8 | Fixed |
| F3 seeding | Fixed. Prefs win over the DataItem, which fits "watch is source of truth" |
| F5 theme debounce | **Partial.** The flush on close is dead code (see M2) |
| F9, F10, F13, F14, F15, F16, F17, F18, F20 | Fixed |
| F11 | Fixed |
| F12 | Guard fixed; the Connection screen gives misleading feedback (see M4) |
| F19 | **Partial.** Phone `ConnectionTester.fetchGoogleVoices` still leaves its response unclosed (see M5) |

## Fix before release

### M1. Two settings DataItems (major, already existed on master, tracked in H24)

A DataItem URI host is the node that wrote it. The phone and the watch therefore each own a separate `/openhab/watch-settings` item. All readers take a host-less URI and `firstOrNull()`, so which item they get is undefined:

- phone `WatchSettingsDataItemClient.read()`, which `writeSettings` also uses for read-modify-write
- phone `WatchStatusReader`
- watch `readFromDataItem()`

Effects:

- **Watch edits may not show on the phone.** H13 acceptance #1 depends on which item `firstOrNull` returns.
- **A→B→A still fails in practice.** The phone rewrites its own unchanged item, so no `onDataChanged` fires on the watch.
- **Re-asserts don't fix the phone's copy.** The watch's stale-status re-assert and its 3s re-write only rewrite the watch's own item.

Fix (in H24 (done)). Add this to H24's required changes:

1. **Read by node.** The phone reads `wear://<watchNodeId>/openhab/watch-settings` for status and settings. The watch reads `wear://<localNodeId>/…` for its own state and treats the phone's item only as incoming changes.
2. **Make every phone write a change.** Each phone write carries a `writeNonce` (or `writtenAt`) field, so repeating a value still fires `onDataChanged`.
3. **Optional:** the phone deletes its own item after the watch has applied it.
4. Verify A→B→A and "watch edit is visible on the phone" on a device.

Because this was already broken on master, it doesn't block merging the branch. H13 is only complete in practice once H24 lands.

### M2. ThemePicker flush never runs (major, small fix)

`watch/.../ui/tile/ThemePickerActivity.kt` → `onCleared()`. `viewModelScope` is cancelled before `onCleared()` runs, so `publishJob?.isActive` is always false. If the picker is closed within 300ms of the last crown step, the theme reaches ThemeStore but isn't published until the next process start.

Fix: keep a `pendingTheme: TileTheme?` that `save()` sets and the debounced job clears. In `onCleared()`, publish `pendingTheme` if it's set, using an application-scoped coroutine scope (injected) instead of an ad-hoc `CoroutineScope(Dispatchers.IO)`.

### M3. Assistant check can spin forever (minor)

`phone/.../ui/settings/AssistantSetupViewModel.kt` → `test()`. The 5s timeout now wraps only `response.await()`. If `addListener` or `sendMessage` stalls, `isTesting` stays true, and the job guard then ignores every later check. Fix: wrap listener registration, send and await in one `withTimeoutOrNull(5000)`. Also rethrow `CancellationException` in `register()`.

### M4. Connection screen shows "Synced" when the sync was blocked or failed (minor)

`phone/.../ui/setup/SetupScreen.kt` (~l.240–275). The screen never renders `SyncResult.Error`, and it shows "Synced" whenever `saveStatus == Success`. So with a version mismatch (F12), a failed force save (F11) or an ordinary send error, the user sees "✓ Synced" or nothing.

Fix:
- Show "Synced" only when `syncResult == Success`.
- Render `SyncResult.Error` as the home screen does (`HomeScreen.kt` ~l.470).
- Disable the button when `watchVersionMismatch`.

### M5. Unclosed responses in the phone `ConnectionTester` (minor)

`fetchGoogleVoices` (~l.221) is still unclosed and has no try/catch; the phone's `WatchSettingsViewModel` uses it. These are also unclosed: `testConnection`, `testConfigConnection`, `testGoogleTts`, `fetchOpenHabVersion`, `checkFcmReady`. Wrap each `execute()` in `.use { }`.

### M6. Startup race (minor; first bullet fixed by `b5c8e11`)

- `OpenHabWearApp.kt` (~l.80): the extra `writeTheme(themeStore.getTheme())` launch reads the theme before init and can overwrite a phone theme applied in between. `initialize()` already seeds the theme, so remove this block.
- `classifyIncoming`: when the local node ID is unknown (`localNode` failed), the watch's own echo is compared by content and can revert the watch to an older value. Return IGNORE (or retry) when the ID is null, and add a test.
- The listener calls `applySettingsFromPhone` (which publishes) before writing the preference stores. If the process dies in between, the phone change is lost at the next `initialize()`. Write the stores first, or do both under the lock.

## Nits (optional)

- `SettingsActivity.toggleDebugMode` doesn't call `writeDebugMode` (debug toggled on the watch isn't published). `setTtsSpeechRate` publishes the raw value instead of the coerced one.
- `WatchSettingsPayload` KDoc: "The phone NEVER writes status fields" and "Last writer wins" are wrong.
- `QuickActionActivity`:
  - `fetchAndOpenControl` doesn't get `tileOrder` (cold cache + complement Dimmer with options → ChoicePicker).
  - Two stacked KDoc blocks on `performTarget`.
- `PhoneDataLayerSender`: a listener invalidation that arrives during a running capability query is overwritten by that query's result (use a generation counter).
- `HomeScreen.kt` ~l.536 and catch blocks in `WatchSettingsDataStore`: they catch `CancellationException`; rethrow it.
- `deploy-emulator.sh`:
  - ~l.25: with no emulator, `set -e` + `pipefail` aborts before the "No emulator found" message. Add `|| true`.
  - `grep -q server_url` also matches `local_server_url`.
- `deploy-watch.sh` l.49: `tee | grep -q` can SIGPIPE under `pipefail`. Use `grep Success >/dev/null`.
- `ci.yml`: the comment "every master push is built" isn't strictly true (queued runs in a group are replaced).
- CHANGELOG 1.9.2: `### Changed` comes after `### Fixed`.
- `ToggleControlActivity`: `mutableIntStateOf`.

## Not code, but needed

- **Steering still loads the legacy docs.** *(Done in H21: the include paths now point at the vault.)* `.kiro/steering/project-context.md` l.60–65 includes `#[[file:docs/architecture.md]]`, `docs/features.md`, `docs/connection.md`, `docs/configuration-schema.md`, `docs/tile-pages.md` and `docs/development.md`. These are the stale flat files, injected into every agent session. Point them at the vault notes (`docs/concepts/Architecture.md`, `docs/concepts/Features.md`, `docs/concepts/Connection.md`, `docs/reference/Configuration Schema.md`, `docs/reference/Tile Pages.md`, `docs/development/Development.md`) now; don't wait for H21.
- **New known issue:** `GridPreviewActivity` ships in release builds (recorded in [Feature Inventory: Known Issues](../concepts/Feature%20Inventory.md#known-issues)). Moving it to `src/debug` like H02 is a two-line change; do it with M2–M6.

## Next steps for the implementation agent

1. M2–M6 and the steering include paths, on `fix/handoff-fixes`, as commits prefixed `R02:`. Optionally the nits and `GridPreviewActivity`.
2. Add M1's points 1–4 to H24 (handoff only, no code).
3. Build + tests as before; set R02 to `done` with an item → commit table.

## Resolution (bundle P, branch `fix/bundle-p`)

Status stays `open`: bundle P covers M2–M5 and `GridPreviewActivity` (all done below). M6 bullets 2–3 and the nits are outside bundle P and not done.

| Item | Status | Commit | Summary |
|------|--------|--------|---------|
| M2 | done | `6056857` | `ThemePickerViewModel` keeps `pendingTheme`; `onCleared()` publishes it via an injected application scope (`@Named("appScope")`). Tests: `ThemePickerViewModelTest` |
| M3 | done | `e16e429` | `AssistantSetupViewModel.test()`: listener registration, send and await share one 5s timeout; `register()` rethrows `CancellationException`. No unit test: needs the static `Wearable` client |
| M4 | done | `275640d` | Connection screen: "Synced" only for `SyncResult.Success`; `SyncResult.Error` rendered under the button; button disabled on `watchVersionMismatch`. UI only, no unit test; manual check on phone |
| M5 | done | `9693956` | `ConnectionTester`: every `execute()` in `testConnection`, `testConfigConnection`, `testGoogleTts`, `fetchOpenHabVersion`, `fetchGoogleVoices`, `checkFcmReady` wrapped in `.use { }`. Tests: `ConnectionTesterResponseTest`. `playTestVoice` is still unclosed (not in R02's list) |
| GridPreviewActivity | done | `5efeb8e` | Moved to `watch/src/debug` (source and manifest entry); Known Issues row removed |


Tests run: `:watch:testDebugUnitTest :phone:testDebugUnitTest` green (531 tests, 0 failures); both apps assembleDebug/assembleRelease build.

Manual checks still needed:
- M2: change the theme in the picker and leave at once; the watch should get the new theme.
- M3: with the watch unreachable, open the assistant check; it must stop after about 5s.
- M4: sync while blocked or failed; the Connection screen must show the error, not "Synced".
- GridPreviewActivity: not present in a release build of the watch app.

## Status after integration

M1 done in H24 (bundle S); M2–M5, `GridPreviewActivity` done (bundle P); steering include paths done in H21; M6 bullet 1 done in `b5c8e11`. Open: M6 bullets 2–3 and the nits. See the [Handoff Index](Handoff%20Index.md#follow-ups).

## Resolution (follow-ups, branch `fix/followups`)

| Item | Status | Commit | Summary |
|------|--------|--------|---------|
| M6 bullet 2 | done | `84d58e8` | `classifyIncoming` returns IGNORE when the local node id is null; `localNodeId()` doesn't cache a failure, so the next event asks again. Test: `SettingsEchoTest.unknownLocalNodeIgnoresEverything` |
| M6 bullet 3 | done | `84d58e8` | `onDataChanged` writes the preference stores before `applySettingsFromPhone` publishes |
| Nits (one-liners) | done | `fef68c0` | See below |

Nits done: `toggleDebugMode` publishes via `writeDebugMode`; `setTtsSpeechRate` publishes the coerced value; `WatchSettingsPayload` KDoc corrected ("phone never writes status fields" removed); `CancellationException` rethrown in the `WatchSettingsDataStore` catch blocks and in `HomeScreen.openWatchPlayStore`; the two stacked KDoc blocks on `QuickActionActivity.performTarget` merged; `ToggleControlActivity` uses `mutableIntStateOf`; `deploy-emulator.sh` (`|| true` on the emulator lookup, `grep -qw server_url`); `deploy-watch.sh` (`grep Success >/dev/null`); `ci.yml` comment; CHANGELOG 1.9.2 section order (mirror in `docs/project/Changelog.md` updated).

Nits skipped:

- `QuickActionActivity.fetchAndOpenControl` doesn't pass `tileOrder`: it changes which control opens on a cold cache and needs the routing reviewed, so it isn't a one-liner.
- `PhoneDataLayerSender` generation counter for the capability cache: a design change, not a one-liner.

M6 bullet 1 (the extra theme write at startup) was already done in `b5c8e11`.

Tests run: `:watch:testDebugUnitTest :phone:testDebugUnitTest` (see the bundle report for counts). Manual checks pending:

- Watch: change a setting on the phone, kill the watch app process right after; the change must survive the restart.
- Watch: debug mode toggled on the watch settings screen shows up on the phone's Watch Settings; speech rate shows the coerced value.
- `scripts/deploy-emulator.sh` with no emulator prints "No emulator found" instead of exiting silently.

- **Also fixed in review:** `ConnectionTester.playTestVoice` closes its response.
