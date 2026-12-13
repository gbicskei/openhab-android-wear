---
title: "H24 Phone Watch Settings live refresh"
id: H24
status: done
priority: P2
area: phone / sync
tags: [handoff]
---
# H24 Phone Watch Settings live refresh

## Goal

The phone's Watch Settings screen always shows the watch's current settings, including watch-side edits made while the screen is open, and a phone change never writes back stale values over newer watch edits.

## Context

Since H13 (done, `1217b80`) the watch publishes its own settings changes to `/openhab/watch-settings` (see [Connection: Watch Settings DataItem](../concepts/Connection.md#watch-settings-dataitem)). The phone side still reads that DataItem only once, when the screen opens. Each phone setter then writes its in-memory snapshot (all 13 settings fields), so a value the user changed on the watch meanwhile is overwritten. Raised as follow-up F4 in R01 (first review, done).

A second, related problem: a DataItem URI host is the node that wrote it, so the phone's writes and the watch's writes are **two separate DataItems** with the same path (`wear://<phoneNode>/openhab/watch-settings` and `wear://<watchNode>/openhab/watch-settings`). Both sides read with a host-less URI and take `firstOrNull()`, so which of the two items is returned is not defined.

## Evidence

Checked on `fix/handoff-fixes` at `483cccd`.

- `phone/.../ui/watchsettings/WatchSettingsViewModel.kt` → `loadSettingsFromWatch()` (~l.218): one `watchSettingsClient.read()` in `init`; no DataItem listener. Setters (`updateAndSyncVoice` ~l.348, `updateAndSyncNotifications` ~l.381, `setTheme`, `setDebugMode`) write `_uiState.value.snapshot` via `syncToWatch()`.
- `phone/.../sync/WatchSettingsDataItemClient.kt` → `read()` (~l.37): `getDataItems(Uri.parse("wear://${DATA_PATH}"))` (no host = all nodes), `firstOrNull()`. `writeSettings()` (~l.59) re-reads to keep the watch status fields, then writes the phone's own item.
- `phone/.../sync/PhoneWearListenerService.kt` → `onDataChanged`: only forwards `appVersion` and `theme` to holders; settings fields are not propagated to an open screen.
- `watch/.../sync/WatchSettingsDataStore.kt` → `readFromDataItem()`: same host-less `getDataItems` + `firstOrNull()` on `initialize()`; own writes are recognised by `uri.host == localNodeId` (`classifyIncoming`).

## Required changes

1. Phone: observe settings DataItem changes while Watch Settings is open (a `DataClient.OnDataChangedListener` registered by the ViewModel, or a flow exposed by `WatchSettingsDataItemClient`) and update `_uiState.snapshot` (and `selectedTheme`) from items written by the watch node. Remove the listener in `onCleared()`.
2. Phone setters: build the payload from the latest known watch state plus the one changed field, so an edit never writes back unrelated stale fields.
3. Read the right item on both sides: decide (and document) which item is authoritative when both nodes' items exist, for example prefer the watch node's item on the phone (`wear://<watchNodeId>/openhab/watch-settings`) and the newest of the two on the watch; don't rely on `firstOrNull()` order.
4. Keep the echo rule from R01 must-fix 1: the watch ignores events from its own node and applies phone writes with changed settings.
5. **Read by node (R02 M1).**
   - The phone reads status and settings from `wear://<watchNodeId>/openhab/watch-settings`. Get the node from `PhoneDataLayerSender.getConnectedWatch()`; if it's unknown, fall back to the newest item by a `writtenAt` field.
   - The watch reads its own state from `wear://<localNodeId>/openhab/watch-settings` and treats the phone's item only as incoming changes.
6. **Make every phone write a change (R02 M1).**
   - Add `writtenAt: Long` (millis) to `WatchSettingsPayload`, set on every write by either side. It is excluded from `settingsEqual()` and from the backup metadata.
   - Repeating a value on the phone (A→B→A) then still fires `onDataChanged` on the watch.
7. **Optional cleanup:** once the watch has applied a phone write, the phone deletes its own item (`deleteDataItems(wear://<phoneNodeId>/…)`), so only the watch's item remains. If you do it, document the race handling.
8. **Reinstall case:** `b5c8e11` ("Keep synced settings when the watch app is reinstalled") restores from the DataItem when the watch stores are empty. Keep that behaviour: after a reinstall, the watch reads the phone's item, or its own item from before the reinstall if Play Services still has it.

## Acceptance criteria

- [ ] With Watch Settings open on the phone, a change on the watch (e.g. Read Aloud) appears on the phone without reopening the screen
- [ ] A phone change made afterwards keeps the watch's edit of a different field
- [ ] Phone and watch read the same authoritative settings after a restart of either app
- [ ] A→B→A works on a device: phone sets A, watch sets B, phone sets A again → the watch shows A
- [ ] A watch-side edit is visible on the phone after reopening Watch Settings, every time (not depending on `firstOrNull()` order)
- [ ] Reinstalling the watch app keeps the synced settings (regression check for `b5c8e11`)
- [ ] Build and unit tests pass

## Tests

- Unit-test the pure merge/selection logic (which item wins; one-field update over the latest watch state)
- Manual (device): phone Watch Settings open → change on the watch → phone updates; then change another field on the phone → watch keeps the first edit; restart both apps → same values

## Out of scope

- Server backup format and triggers
- Watch-side echo detection (done in R01 must-fix 1)

## Docs to update

- [Phone Companion: Watch Settings](../features/Phone%20Companion.md#watch-settings), [Watch App: What Syncs From the Phone](../features/Watch%20App.md#what-syncs-from-the-phone), [Voice Commands: Sync Behavior](../features/Voice%20Commands.md#sync-behavior), [Architecture: 5. Watch as Source of Truth for Settings](../concepts/Architecture.md#5-watch-as-source-of-truth-for-settings): remove the "doesn't refresh while open" notes
- [Connection: Watch Settings DataItem](../concepts/Connection.md#watch-settings-dataitem): document which item is authoritative
- [Feature Inventory: Known Issues](../concepts/Feature%20Inventory.md#known-issues): remove the Watch Settings refresh row

## Resolution

- Branch `fix/bundle-s`, commit `4aaa16f` (H24: live Watch Settings refresh, read by node, writtenAt on every write, incl. R02 M1).
- Phone: `WatchSettingsViewModel` collects `WatchSettingsDataItemClient.observeWatchChanges()` (DataClient listener, skips the phone's own writes, removed when the ViewModel is cleared) and replaces the snapshot/theme. Setters change one field on that latest snapshot.
- Read by node: phone reads the watch's item (`getConnectedWatch()` node; fallback newest `writtenAt`), also in `WatchStatusReader`; watch reads its own item (`localNodeId`), and the phone's item only if it has none (reinstall, `b5c8e11` behaviour kept). Logic: `WatchSettingsPayload.selectAuthoritative()`.
- `writtenAt` added to `WatchSettingsPayload`, set on every write by both sides, excluded from `settingsEqual()` and backup metadata, so A→B→A fires `onDataChanged`.
- Echo rule (`classifyIncoming`) unchanged.
- Skipped: optional item 7 (phone deleting its own item). Racing a delete against a concurrent phone write and the watch's reinstall restore source needs more care than the benefit justifies.
- Known limit: a phone edit made in the instant before the watch's republish of an older state arrives can be briefly shown reverted in the UI; the next watch publish carries the applied value.
- Tests: `SettingsItemSelectionTest` (selection, `writtenAt` exclusions, one-field update). `./gradlew --no-daemon :watch:assembleDebug :phone:assembleDebug :watch:assembleRelease :phone:assembleRelease :watch:testDebugUnitTest :phone:testDebugUnitTest` passed, 514 tests, 0 failures.
- Manual device checks pending: all acceptance criteria on a watch (live refresh, other-field edit preserved, restart of either app, A→B→A, reopen shows watch edit, reinstall keeps settings).
