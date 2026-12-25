---
type: feature
title: Phone Companion
tags: [feature, phone]
source: phone/
depends_on:
  - "development/Version Sync.md"
  - "reference/Configuration Schema.md"
---
# Phone Companion App

The phone app (`phone/`, launcher label **wearOH**, home title "wearOH Configurator") is the setup and editing tool for the watch. It configures the server connection, edits tile and complication layouts on the openHAB server, and remotely edits watch settings. It is declared as a non-standalone Wear OS companion (`com.google.android.wearable.standalone = false`) and advertises the `openhab_phone_app` capability.

Built with Jetpack Compose + Material 3 and Hilt. Portrait only. The colour accent follows the selected watch theme (`OpenHabWearPhoneTheme`, dynamic colour disabled, light/dark from the system).

## Navigation

`ui/navigation/AppNavHost.kt`, start destination `home`:

| Route | Screen |
|-------|--------|
| `home` | `HomeScreen` |
| `connection` | `SetupScreen` |
| `tile_design` | `TileDesignScreen` |
| `complications` | `ComplicationEditorScreen` |
| `language` | `LanguageScreen` |
| `watch_settings` | `WatchSettingsScreen` |
| `debug_log` | `DebugLogScreen` |

Deep links from the watch (`PhoneWearListenerService`):
- `/openhab/open-app` → opens `MainActivity` (sent by the watch's **Setup on Phone** button).


## Home

`ui/home/HomeScreen.kt` (shares `SetupViewModel`). Re-loads saved credentials and re-runs the config sync check every time it resumes.

- Logo, "wearOH Configurator", `v{versionName} ({versionCode})` plus ` - {userKey}` when a user key is set.
- **Watch status chip** (node list polled every 5 s):
  - "Checking…" → "Watch not connected" → "{watch} · Bluetooth" (node `isNearby`) or "{watch} · Cloud" → "{watch} · Synced" after a successful sync.
  - "wearOH not installed on {watch}" when the connected watch doesn't advertise the `openhab_watch_app` capability (queried with `FILTER_ALL`, so an out-of-range watch isn't mistaken for one without the app; re-queried on every poll start and whenever the capability changes). The chip then offers **Open Play Store on watch** (toast reports the result), Sync to Watch is disabled and the out-of-sync hint is hidden. If the capability query fails, the app is assumed installed.
- **Watch outdated banner** when versions are incompatible (see [Version Sync](../development/Version%20Sync.md)).
- Cards:
  - **Connection** → Connection screen.
  - **Content Design** (expandable). Enabled only when the Config Server test succeeded or a Config Server password/token is stored. Contains **Tile**, **Complications**, "Watch config out of sync" hint and **Sync to Watch**.
  - **Language**. Always enabled, also before setup and without a watch. The subtitle shows the current choice. Opens `LanguageScreen`: "Device language" first, then English and the 40 translations by their own name. The choice is one setting for both apps. `LanguageViewModel` stores it at once with `PhoneCredentialStore.saveAppLanguage` and writes it to the DataItem as `appLanguage` in a process-wide scope, so closing the screen or the activity restart on Android 13+ cannot cancel the write (without a DataItem the next settings write carries it); a change on the watch switches the phone app. On Android 13+ it is kept in step with the system "App languages" screen; before that the phone app applies it itself (`MainActivity` recreates). Implementation: `util/AppLanguage`, `sync/LanguageHolder`.
  - **Watch Settings**. Enabled when a watch is connected.
  - **Debug Log**. Shown only when debug mode is on.

**Sync to Watch** sends the full `ConnectionPayload` with `triggerReload = true`, so the watch clears its cache, reloads tile config and refreshes complications. It shows "Credentials & tile config synced" or the error. It is disabled when no watch is found, wearOH isn't installed on the watch, the versions mismatch, a send is running, or no Main Server URL is saved and no test has succeeded (a password is not required). When disabled for a reason other than a running send, the reason is shown under the button: "Connect a watch", "Install wearOH on the watch", "Update the watch app" or "Configure the server".

## Connection (Setup & Connection Test)

`ui/setup/SetupScreen.kt`. Sections: User Key + Watch Device Name, **Main Server** (URL, username, password, Test Connection), **Config Server** (URL, Basic Auth / API Token, Test Connection, "Allow watch to use this server"), **Other** (Google Cloud TTS API key + test), then **Save & Sync**. Each section header has a help toggle.

Save & Sync tests every filled-in connection, offers **Save anyway** when a test fails, stores everything encrypted and pushes the credentials to the watch. Full field reference, test requests and sync protocol: [Connection](../concepts/Connection.md).

## Tile Designer

`ui/tiledesign/TileDesignScreen.kt` + `TileDesignViewModel`. Edits `wear:tile-page` UI components in the user's namespace (`wear:tile` or `wear:tile:{userKey}`) on the **Config Server**. Requires Config Server credentials; otherwise shows "Local server not configured — required for tile designer" with **Retry**. Document format: [Configuration Schema](../reference/Configuration%20Schema.md); page model: [Tile Pages](../reference/Tile%20Pages.md).

### Loading

- `GET /rest/ui/components/{namespace}` (tile pages only) and `GET /rest/items?fields=name,label,type,state,category,tags,groupNames` for the pickers.
- If no `main` page exists, a default `main` (label "Main", layout 6) is created on the server.
- Pages are ordered by `pageOrder` on the main page (comma-separated uids), otherwise main first.
- Live states: initial states from `/rest/items`, then SSE on `/rest/events?topics=openhab/items/*/statechanged` (reconnects after 5 s). Read-only; the designer never sends commands.
- Top bar: **Import from metadata** (download icon), **Reload**, and a spinner while saving.

### Pages

- **Page carousel** (`PageCarousel`): current page label (up to 14 chars) with **Rename** and **Delete** icons (Delete hidden on `main`, with confirmation "All items on this page will be removed"). Below it a chip row; long-press a chip to drag-reorder. `main` always stays first. Swiping anywhere on the screen changes page.
- **Add page** (+ button): label up to 14 chars. The uid is derived from the label (lower-case, spaces → `_`, other characters removed, `_2`, `_3`… on collision). The page is inserted after the current one.
- **Duplicate** (copy button): "Save As..." dialog, default "{label} (copy)", copies all slots.
- Every page change also rewrites `pageOrder` on `main`.

### Layouts

`LayoutSelector`: chips 1–7, each with a pictogram of the real button positions. Changing the layout keeps every slot definition; slots beyond the new count stay in the config but are not shown.

### Watch Preview

`WatchPreview`: 280 dp round preview scaled from the watch's `screenWidthDp` (read from the settings DataItem, default 226 dp). It mirrors the tile: openHAB logo at the top, mic pill on `main`, back pill on sub-pages, ring/glow per icon state (active / neutral / inactive), state text (unit-formatted, max 6 chars, "–" for NULL/UNDEF).

- Tap an empty slot → item picker. Tap a filled slot → config sheet.
- Long-press and drag a button onto another to swap positions (haptics, other buttons wiggle).
- Below the preview: "{filled}/{layout} slots used".
- The preview uses the watch's left-based positions in every layout direction, so it doesn't mirror on right-to-left phones.
- **Overflow warning:** when configured buttons sit at positions above the current layout, a red banner shows "{n} button(s) hidden by the current layout. Remove them if not needed."

### Item Picker

`ItemPickerDialog` ("Assign to Slot"), two tabs:
- **Item**: search across name, label, tags and group names; type filter chips ("All" + first four types alphabetically); item count; each row shows label, name, type and current state. Picking an item creates a slot with the item's category as icon, state display Color for Switch/Dimmer/Color/Group (Value otherwise), action Toggle, then opens the config sheet.
- **Navigate**: all pages except the current one and `complications`. Creates a navigation slot labelled with the capitalised page uid and aggregate state on.

The same picker (Item tab only) is used for Action Item, State Item and Double Tap Item.

### Icon Picker

`IconPickerDialog` ("Choose Icon"), three sources:

| Source | Stored as | Fetched from |
|--------|-----------|--------------|
| MDI | `iconify:mdi:{name}` | Iconify (`api.iconify.design`) |
| Material | `material:{name}` | Iconify (`material-symbols`) in the picker, the preview and the watch |
| openHAB | `{name}` | Config Server `/icon/{name}?format=svg` (fixed built-in list) |

Search needs 2+ characters, is debounced 400 ms (the query is URL-encoded) and returns up to 60 Iconify results. See [Icons](../reference/Icons.md).

MDI and Material result pages load in one Iconify batch request (`/{prefix}.json?icons=a,b,c`); the SVGs are built from the returned bodies and rendered locally. Icons the batch doesn't return (aliases with rotate/flip, or a failed batch) fall back to the per-icon URL. A failed load shows the first letter instead of a blank box and is logged with the HTTP status (tag `IconPicker`, batch/search failures under `IconifyIcons`).

### Slot Config Sheet

`TileConfigSheet` (bottom sheet "Slot {n}"):

- **Position**: chips 1..layout; tapping another number swaps with that slot.
- **Appearance**: Label, "Show label" switch (off sets `hideLabel`, the button shows only the icon), Icon (opens icon picker), State Display Color / Value / None (not for navigation).
- **Action**: Type = Auto (detect from item) / Toggle (only for Switch, Dimmer, Color, Rollershutter, Group) / Fixed Command / Navigate to Page. Command field for Fixed Command; Target Page for navigation (excludes current page and `complications`). **Confirmation** ("Ask before executing"). **Aggregate State** for navigation ("Active if any target page item is on").
- **Advanced** (non-navigation): Action Item, State Item ("Same as primary" when empty), Invert State.
- **Double Tap** (non-navigation):
  - **Complement Action** for Dimmer/Color/Rollershutter when no double-tap item is set: "Double-tap opens control" (Toggle) or "Double-tap toggles ON/OFF".
  - **Double Tap Item**, then its action (Auto / Toggle / Fixed Command), command, confirmation and state display (None plus whichever of Color/Value the primary does not use).
- **Remove** / **Save**.

### Theme Selector

"Tile Theme Preview" row at the bottom: Amber, Blue, Green, Purple, Red. It only recolours the preview and is not saved. The first change per editor session shows a warning snackbar: "Preview only. Change the theme in Watch Settings." The real theme is set in [Watch Settings](#watch-settings).

### Saving to the Server

There is no Save button; every edit is written immediately:

- `PUT /rest/ui/components/{namespace}/{uid}`; on 404 it falls back to `POST /rest/ui/components/{namespace}`. New pages use POST, deleted pages DELETE.
- Every save increments `configVersion` on the `main` page. The home screen compares it with the watch's loaded version and shows "Watch config out of sync" until **Sync to Watch** is used (see [Connection: Config Sync Detection](../concepts/Connection.md#config-sync-detection)).
- Errors appear as snackbars ("Save failed: …", "Failed to create page: …").

### Import from Metadata

Migration helper: reads items with `wearTile` metadata (`/rest/items?metadata=wearTile&…`), maps `position` (`slot` or `page:slot`), `action` (`command`, `page:{uid}`), `icon`, `label`, `valueDisplay`, `commandValue`, `commandItem`, `valueItem`, `invertValue`, `needsConfirmation`, `aggregateState` into pages (POST, or PUT if it exists), then reloads.

## Complication Editor

`ui/complications/ComplicationEditorScreen.kt`. Edits the `wear:complication-list` document (uid `complications`) in the same namespace on the Config Server. Fixed 10 slots, each mapped to its own complication data source on the watch. Supports add/edit, remove with renumbering, type support grid per slot, and import from item metadata. Details: [Complications](Complications.md).

## Watch Settings

`ui/watchsettings/WatchSettingsScreen.kt` + `WatchSettingsViewModel`. Remote editor for the settings DataItem `/openhab/watch-settings`. Values load instantly from the watch's locally cached DataItem when the screen opens, and watch-side edits made while it is open appear at once (a DataClient listener in the ViewModel; a phone edit changes one field on top of the latest watch state). If there is no DataItem and no watch, it shows "Watch not connected" with **Retry**. A green/red dot next to the title shows connectivity, and the screen closes with a "Watch disconnected" toast if the watch drops. There is no Save button: every change is written to the DataItem at once and applied by the watch.

Overview cards: **Voice**, **Notifications**, **Theme**, **Misc**.

- **Voice** (brief): Voice Commands; Read Aloud; Google TTS (needs Read Aloud, a stored API key and a Config Server) with a voice dropdown for the phone's language; Speech Rate and Pitch sliders 0.5–2.0× (system TTS); **Test Voice** plays on the watch (`/openhab/tts-test`). Audio options are hidden when the watch reports no speaker. See [Voice Commands](Voice%20Commands.md).
- **Notifications** (brief): shown only when the Config Server reports push ready (`/mobileaudio/fcm-config`). Enabled, Read Aloud, Alert Sound, Read Priority (Low / Normal / High). Otherwise an explanation about the Mobile Audio binding is shown. See [Notifications](Notifications.md).
- **Theme**: Amber, Blue, Green, Purple, Red. Applies to the watch tile and to the phone's accent colour.
- **Misc**: **Debug Mode** (also enables phone-side debug capture and the Debug Log card), **Server Backup**, **Restore from Backup**, and the **Watch Voice Assistant** section ([Assistant Setup](#assistant-setup)).

### Server Backup / Restore

With **Server Backup** on, every settings change is written (debounced 2 s) as `wearConfig` metadata on the `{DeviceName}_Config` item on the Config Server. **Restore from Backup** reads it back and pushes it to the watch. It needs a Config Server and a Watch Device Name. Backup/restore results are tracked in the ViewModel but not shown on screen. Format and item naming: [Connection: Settings Backup](../concepts/Connection.md#settings-backup).

## Assistant Setup

`ui/settings/AssistantSetupSection.kt` ("Watch Voice Assistant"), shown at the end of Watch Settings › **Misc**. The status check runs automatically when the section appears; **Check watch status** re-runs it (a check already in progress isn't restarted). It queries the watch over `/openhab/assistant-status-request` (5 s timeout); the watch replies `hasPermission|isRegistered`. The section shows:

- configured ("Assistant configured correctly")
- "Permission granted but not registered" with a **Register** button: sends `/openhab/assistant-register`, then re-checks (disabled while a registration is in flight)
- "Setup needed": the one-time adb grant command (`adb shell pm grant org.openhab.habdroid.wear android.permission.WRITE_SECURE_SETTINGS`) with **Copy command**, plus a link to the setup instructions

A failed request (watch drops mid-check) shows "Test failed: …" instead of crashing. See [Voice Assistant Setup](Voice%20Assistant%20Setup.md).

## Debug Log

`ui/debug/DebugLogScreen.kt` + `DebugLogViewModel`. Reached from the home card when debug mode is on.

- **Sources**: phone `AppLog` (warnings/errors always; debug/info only in debug mode) and watch entries from the DataItem `/openhab/debug_log`. The watch publishes warnings and errors immediately and debug/info debounced (2 s), only while debug mode is on. Uncaught watch exceptions are logged as `CRASH`. `DebugLogReader` listens from app start (`PhoneCompanionApp` injects it eagerly) and merges entries, de-duplicated by timestamp + tag + message.
- **Battery hint**: a line above the filter field reminds that watch debug mode costs battery (it captures every log line and publishes it every 2 s), so testers switch it off after reporting.
- **Retention**: in-memory ring buffer of 15 minutes / 5000 entries (`DebugLog`). The phone persists 24 hours to `files/debug_log.json` (`DebugLogPersistence`).
- **UI**: filter by tag or message, entries tinted by level with watch/phone icon, tap to expand stack traces, 50 entries per page (more load when scrolling to the top), auto-scroll while at the bottom.
- **Actions**: Pause/Resume, **Export** (share sheet with a header: phone/watch versions, watch screen width, theme and config version, server URLs, auth type, "watch uses config server", user key, device name, binding status, Google TTS configured/not; no passwords or tokens), **Clear** (also deletes the watch DataItem).

## Related

- [Connection](../concepts/Connection.md) — credentials, server selection, sync protocol, backup format.
- [Configuration Schema](../reference/Configuration%20Schema.md) — `wear:tile-page` / `wear:complication-list` documents.
- [Tile Pages](../reference/Tile%20Pages.md) — multi-page navigation model.
- [Version Sync](../development/Version%20Sync.md) — phone/watch version gating.
