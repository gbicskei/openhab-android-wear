---
type: feature
title: Watch App
tags: [feature, watch]
source: watch/
depends_on:
  - "features/Complications.md"
  - "features/Notifications.md"
  - "reference/Tile Pages.md"
reviewed: 2026-12-21
---
# Watch App

The watch app's own screens, outside the tile, complications and notifications: launcher menu, item control screens, settings, theme picker, about, and debug setup. For the tile itself see [Features](../concepts/Features.md) and [Tile Pages](../reference/Tile%20Pages.md); for voice see [Voice Commands](Voice%20Commands.md).

All screens use Compose for Wear OS Material 3 (`WearOHTheme`) and most show the wearOH logo at the top.

## Launcher Menu

`ui/MainActivity.kt`, `ui/MainViewModel.kt`

Opening wearOH from the app list shows a scrollable list:

| Entry | Action |
|-------|--------|
| Logo header | wearOH logo with a 5dp status dot: green = server reachable, red = unreachable, gray = checking |
| **Setup on Phone** | Sends `/openhab/open-app` to the first connected node. Toasts "Opening on phone…", or "Phone not connected. Install companion app and enable Bluetooth." / "Could not reach phone" |
| **Reload Items** | `clearAndReload()`: clears the item cache, cold-loads the tile config, requests a tile update. Toast "Loaded N items" or "Error: …". Label shows "Loading..." and the button is disabled while running |
| **Settings** | Opens `SettingsActivity` |
| **About** | Opens `AboutActivity` |

Also on launch:

- The server check is a lightweight `ping()` (`GET /rest/items?fields=name&recursive=false`)
- `POST_NOTIFICATIONS` permission is requested if not granted
- `FcmRegistrationWorker.scheduleIfNeeded()` runs on every resume, so a rejected FCM token re-registers (see [Notifications](Notifications.md))
- The menu uses the selected theme's accent color

Credentials are never entered on the watch. They come from the phone (see [Connection](../concepts/Connection.md)).

## Item Control Screens

`ui/control/*`

Five full-screen activities control a single item. They share `ControlScreenComponents.kt`: gray wearOH logo (32dp), label (14sp, 1 line), large value (32sp bold), and an 8dp edge arc on a dark track. The highlight color comes from the selected theme (Amber `0xFFFFB950` until it loads). While loading they show "Loading..."; on failure "Error: …".

None of the control screens ask for confirmation or vibrate. Confirmation (`needsConfirmation`) and double-tap haptics happen before a screen opens, in the tile's `TileActionReceiver` / `QuickActionActivity` / `PageNavigationActivity` (see [Tile Pages](../reference/Tile%20Pages.md)).

### Routing

Tile tap (`routeTileTap` in `tile/TapRouting.kt`, mapped to a Clickable by `OpenHabTileService.buildItemClickable`), evaluated in order:

| Condition | Result |
|-----------|--------|
| Navigation button | Page change (LoadAction, or `PageNavigationActivity` with confirmation) |
| `Contact` item | No action |
| `doubleTapItem` or complement action configured | `QuickActionActivity` (350ms double-tap window) |
| No `action` and item is a range (`Dimmer`, Dimmer group, or `stateDescription` min+max and not read-only) | **RotaryControl** |
| `Color` | **ColorPicker** |
| `Rollershutter` | **RollerShutter** |
| Non-empty `commandDescription.commandOptions` and `action` is not `"toggle"` | **ChoicePicker** |
| Anything else | Toggle or fixed command via `TileActionReceiver` |

`QuickActionActivity` auto-detect (double-tap or primary action without `action`) checks `Color` → `Rollershutter` → commandOptions → range/`Dimmer` → toggle (`routeAutoControl`). The single tap of a complement slot resolves in tile order instead (range first), so it opens the same control as the slot would without a double tap. If a double-tap item cannot be fetched or has an unknown type, it opens RotaryControl. With a confirmation, the action is routed when ✓ is tapped.

Complication tap (`ComplicationTapActivity`): read-only complications open the detail screen. Otherwise `Color` → ColorPicker, `Rollershutter` → RollerShutter, commandOptions → ChoicePicker, range or `Dimmer` → RotaryControl, `Switch`/`Group` (or `Dimmer` without range) → **ToggleControl**, else the detail screen (see [Complications](Complications.md)).

After any command, control screens call `ComplicationRefresher.requestUpdate()`.

Control screens that subscribe to item SSE (RotaryControl, ToggleControl, RollerShutter) close the connection when the activity stops (side button, app switch) and when the watch enters ambient mode (Wear OS 6 keeps the activity resumed there). It reopens on start or when leaving ambient.

### RotaryControl (range / dimmer)

`RotaryControlActivity`, `RotaryControlViewModel`

![range control](../attachments/range_control.png)

- Shows logo, label and the current value in the theme color
- Edge arc shows `(value − min) / (max − min)`, starting at the bottom and filling clockwise
- **Bezel/crown**: scroll pixels accumulate across events; every 40 px moves the value by one `step` (the remainder carries over), clamped to min–max
- Min/max/step from `stateDescription`, defaults **0 / 100 / 1**
- Command sent **500ms** after the last rotation. Whole numbers are sent as integers, others with one decimal and always a `.` separator (locale independent)
- Opens instantly from the tile cache (label, icon, value), then refreshes from `GET /rest/items/{name}` and subscribes to SSE (`openhab/items/{name}/statechanged`) for live updates only while the activity is started and the watch is not in ambient mode (`ControlLiveGate`)
- Value format: `stateDescription.pattern` when present (`%unit%` resolved from the item type: °C, %, °, W, kWh, hPa, km/h, m), otherwise `%` for Dimmer/Rollershutter and `°C` for `Number:Temperature`

### ColorPicker (Color items)

`ColorPickerActivity`, `ColorPickerViewModel`

- 2×5 grid of preset chips: Red (0°), Orange (30°), Yellow (60°), Green (120°), Cyan (180°), Blue (240°), Purple (270°), Pink (320°) at 100% saturation, plus Warm (30°, 60%) and Cool (210°, 20%)
- Selected chip is larger (28dp vs 24dp) with a white ring
- Tap a chip: sets hue + saturation, keeps brightness
- **Bezel/crown**: brightness 0–100%, about 1% per 30 scroll px
- Edge arc shows brightness in the current hue, starting at the bottom
- Brightness shown as a percentage, with an **On/Off** label below. Tapping it toggles between 0% and 100% and sends immediately
- Chip and bezel changes are sent as `H,S,B` integers (e.g. `120,100,50`) **400ms** after the last change
- Initial state parsing: `H,S,B`; `ON` → 0,0,100; `OFF`/`NULL`/`UNDEF` → 0,0,0; a number → brightness; anything else → 0,100,100
- No live SSE updates

### RollerShutter

`RollerShutterActivity`, `RollerShutterViewModel`

- Row of three 56dp icon buttons in the theme color: **Up**, **Stop**, **Down**
- Position shown as a percentage (0 = open, 100 = closed)
- Edge arc starts at the top and fills clockwise as the shutter closes
- **Up**/**Down** send `UP`/`DOWN` immediately. The ring and percentage keep the last reported position and follow the live updates (no jump to 0% / 100%)
- **Stop** sends `STOP`, then re-reads the position from the server after 500ms
- **Bezel/crown**: one full rotation (about 1800 scroll px) = 100%. Scrolling down closes. The integer position is sent **500ms** after the last rotation. Incoming positions are ignored while a crown change is pending and for 1 s after it is sent
- **Live position**: while the screen is started and not ambient (`ControlLiveGate`, as RotaryControl), it subscribes to `observeItemState`. Numeric states (unit suffix stripped, clamped to 0–100) set the position; `NULL`, `UNDEF` and non-numeric states are ignored

### ChoicePicker (command options)

`ChoicePickerActivity`, `ChoicePickerViewModel`

- Scrollable list (`TransformingLazyColumn`) with logo + label header
- Options from `commandDescription.commandOptions`, falling back to `stateDescription.options`. With neither: "Error: No options available"
- Each option is a card with its label; the raw command is shown underneath when it differs
- The option matching the current state is bold and in the theme color
- Tap sends the command; the screen closes once the send has completed. A second tap while sending is ignored. On failure the screen stays open with the error and the previous value

### ToggleControl (Switch, complication only)

`ToggleControlActivity` (not exported)

- Label, current value (server-formatted `transformedState`, falling back to On/Off/Open/Closed), and a 52dp power toggle button
- `ON` or `OPEN` counts as on; the value is highlighted in the theme color when on
- Tap sends `ON`/`OFF`; the screen closes once the send has completed. On failure it stays open with the error and restores the previous state, unless a newer state arrived via SSE meanwhile
- Live updates via SSE only while the activity is started and not ambient (`ControlLiveGate`)

## Settings

`ui/SettingsActivity.kt` (`WatchSettingsViewModel`), swipe-to-dismiss navigation.

### Main

| Entry | Notes |
|-------|-------|
| Voice | Opens the voice sub-screen |
| Notifications | Enabled only when the phone reported push readiness (`bindingInstalled`, set via the connection payload) |
| Theme | Opens the accent color list |
| Language | Opens the language list; the secondary line shows the current choice |
| Debug Mode | Read-only status: "On • Set on phone" / "Off • Set on phone" |

### Voice

| Option | Default | Notes |
|--------|---------|-------|
| Voice Commands | On | Shows/hides the tile mic button |
| Read Aloud | Off | Only shown when the watch has a speaker |
| Google TTS | Off | Enabled when Read Aloud is on, a TTS API key was received, and the server answers a ping |
| Voice | `en-US-Wavenet-D` | Shown when Google TTS is on. Opens a list of Google voices for the device language, sorted, scrolled to the current one |
| Speed | 1.0x | Slider 0.5–2.0x in 0.25 steps, shown only when Google TTS is off |
| Test Voice | — | Plays "This is a voice test." with the current engine. Enabled when Read Aloud is on |

Without a speaker the screen shows "Audio response unavailable — no speaker detected". Pitch can only be changed on the phone. See [Voice Commands](Voice%20Commands.md).

### Notifications

| Option | Default (watch store) | Notes |
|--------|-----------------------|-------|
| Enabled | On | |
| Read Aloud | Off | Needs a speaker; enabled when notifications are on |
| Alert Sound | On | Chime before speech; enabled when Read Aloud is on |
| Min Priority | normal | Tap cycles low → normal → high |

The watch store and the synced `WatchSettingsPayload` share the same defaults. See [Notifications](Notifications.md).

### Theme

"Accent Color" list: Amber (default), Blue, Green, Purple, Red, each with a color dot. Selecting one saves it, writes the theme to the settings DataItem so the phone sees it, and returns to the main settings screen.

### Language
"Device language" first, then English and the 40 translations by their own name (`SupportedLanguages` in `shared/`). With "Device language" phone and watch each follow their own system language; a chosen language applies to both. The default follows the watch's system language; a language without translation falls back to English. Selecting one calls `LocaleManager.setApplicationLocales` (the system keeps it across restarts), requests a tile and complication update, and writes `appLanguage` to the settings DataItem so the phone follows. A value that arrives from the phone is applied the same way (`util/AppLanguage.kt`). Voice requests send `Accept-Language` from `Locale.getDefault()`, so they follow the app language. Commands, item states and number formats sent to openHAB stay language-independent.

Text comes from `res/values/strings.xml`; view models hand out `UiText` (string resource id plus arguments, or server text shown as is) instead of building text. The debug build enables pseudo-locales (`en-XA`) to check long text.

### What Syncs From the Phone

The phone's **Watch Settings** screen writes `WatchSettingsPayload` to the DataItem `/openhab/watch-settings`. The watch applies the settings fields of every phone write; it recognises its own writes by the DataItem's source node and ignores them:

- Voice: `voiceCommandsEnabled`, `readAloudEnabled`, `useServerTts`, `serverTtsVoice`, `speechRate`, `pitch`
- Notifications: `notificationsEnabled`, `notificationReadAloudEnabled`, `chimeEnabled`, `chimeSound`, `minReadAloudPriority`
- `theme`, `appLanguage`, `debugMode`

The watch writes status fields back to the same DataItem: `configTimestamp`, `screenWidthDp`, `appVersion`, `appVersionCode`, `hasSpeaker`.

Sent separately in the connection payload (`PATH_CONNECTION`): credentials, local server, device name, `bindingInstalled`, and the Google TTS API key.

Watch-side changes (Settings › Voice / Notifications, theme, debug) are written back to the same DataItem, so the phone shows them. On startup the watch publishes the settings from its preference stores.  The phone's Watch Settings screen updates live while open.

## Theme Picker (Tile Long-Press)

`ui/tile/ThemePickerActivity.kt`, launched by the system pencil when editing the tile.

![theme picker](../attachments/theme_picker.png)

- Black screen with a preview of the tile layout in the current theme
- Each bezel/crown event moves to the next or previous theme (wraps around)
- Dot indicators at the top edge; the active dot is larger and colored
- Saved to DataStore on every change; the settings DataItem is written 300 ms after the last crown event (or when the picker closes); the tile refreshes when the picker closes

## About

`ui/AboutActivity.kt`

- Logo header with status dot
- `Version <versionName> (<versionCode>)`. Dev builds have a `.dev` suffix
- `User: <userKey>` when a user key is set
- `Config: v<configVersion>`, the tile config version from the last cold load (0 until one happens in this process)

## Setup and Debug Tools

### Phone setup

Setup is done on the phone. "Setup on Phone" in the launcher opens the companion app. See [Connection](../concepts/Connection.md).

### DebugSetupActivity

Injects credentials over ADB when the Data Layer is unavailable (for example with Bluetooth off during Wi-Fi debugging):

```bash
adb shell am start -n org.openhab.habdroid.wear/.ui.setup.DebugSetupActivity \
  --es url "https://myopenhab.org" \
  --es user "email@example.com" \
  --es pass "password"
```

It saves `serverUrl`/`username`/`password` and finishes. With no `url` it logs an error and saves nothing. The activity lives in the `debug` source set and exists only in debug builds.

### GridPreviewActivity

Debug view of the concentric reference grid (`debug` source set, debug builds only):

```bash
adb shell am start -n org.openhab.habdroid.wear/.ui.GridPreviewActivity
```

### Debug logging

`AppLog` always logs warnings and errors to `DebugLog`, except warnings tagged `TileStateSSE`. Debug/info entries are captured only when debug mode is on. With debug mode on, entries are published to the phone: warnings and errors right away, debug/info after a 2s debounce. Debug mode is set from the phone.
