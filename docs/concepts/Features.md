---
type: concept
title: Features
tags: [concept]
migrated-from: docs/features.md
depends_on:
  - "concepts/Connection.md"
  - "development/Version Sync.md"
  - "features/Complications.md"
  - "features/Notifications.md"
  - "features/Phone Companion.md"
  - "features/Watch App.md"
  - "project/MobileAudio Binding.md"
  - "reference/Configuration Schema.md"
  - "reference/Design System.md"
  - "reference/Icons.md"
  - "reference/Tile Pages.md"
reviewed: 2026-12-21
---
# Features

Overview of what wearOH does, with links to the detailed notes. A flat checklist of every feature with its implementing class is in [Feature Inventory](Feature%20Inventory.md). To see them all on a watch, install the [Feature Test Setup](../reference/Feature%20Test%20Setup.md).

| Area | Summary | Details |
|------|---------|---------|
| Tile | 1–7 buttons per page, multi-page, live state | [Tile Pages](../reference/Tile%20Pages.md), [Configuration Schema](../reference/Configuration%20Schema.md), [Icons](../reference/Icons.md) |
| Control screens | Rotary, color, roller shutter, choice, toggle | [Watch App: Item Control Screens](../features/Watch%20App.md#item-control-screens) |
| Voice | Speech → openHAB interpreter, optional read-aloud | [Voice Commands](../features/Voice%20Commands.md), [Voice Assistant Setup](../features/Voice%20Assistant%20Setup.md) |
| Complications | Item values on the watch face | [Complications](../features/Complications.md) |
| Notifications | FCM push from the MobileAudio binding, TTS, audio sink | [Notifications](../features/Notifications.md), [MobileAudio Binding](../project/MobileAudio%20Binding.md) |
| Watch app | Launcher menu, settings, theme picker, about | [Watch App](../features/Watch%20App.md) |
| Phone companion | Connection, tile designer, complication editor, watch settings, debug log | [Phone Companion](../features/Phone%20Companion.md) |
| Sync | Credentials, settings DataItem, version gating | [Connection](Connection.md), [Version Sync](../development/Version%20Sync.md) |

---

## 1. Wear OS Tile

The primary interface: a system tile ("wearOH Items", `OpenHabTileService`) reached by swiping from the watch face.

![main labeled](../attachments/main_labeled.png)

### What it shows

1–7 tappable buttons per page in a concentric layout. Each button is one composited image (`IconCompositor`):

- Icon from openHAB, Iconify or Material Symbols, set per slot in the phone tile designer (falls back to the item category)
- Label drawn inside the ring (longer than 8 chars → 7 + `…`); a slot can hide it (`hideLabel`, the "Show label" switch in the phone tile designer) and the icon then uses the freed space ([Configuration Schema](../reference/Configuration%20Schema.md))
- Optional state text below the icon, or active/inactive coloring (`stateDisplay`)
- Ring in the theme color; a radial glow only when active

Fixed overlays (don't move the buttons):

- Top: wearOH logo + connection dot (green = live, red = offline). Hidden on screens < 225dp with layouts ≥ 5.
- Bottom: mic pill on the main page (only when voice commands are enabled), back pill on every sub-page.
- Empty main page: "No items configured. Use the phone companion app to set up your tile."

Layout geometry (74dp buttons for layouts 1–4, 64dp for 5–7) is in [Tile Pages: Slot geometry](../reference/Tile%20Pages.md#slot-geometry).

| 1 | 2 | 3 | 4 |
|---|---|---|---|
| ![layout 1](../attachments/layout_1.png) | ![layout 2](../attachments/layout_2.png) | ![layout 3](../attachments/layout_3.png) | ![layout 4](../attachments/layout_4.png) |

| 5 | 6 | 7 |
|---|---|---|
| ![layout 5](../attachments/layout_5.png) | ![layout 6](../attachments/layout_6.png) | ![layout 7](../attachments/layout_7.png) |

### Interaction model

What a tap does depends on the slot config and item type. Full ordered routing: [Configuration Schema: Tap action routing (watch-side)](../reference/Configuration%20Schema.md#tap-action-routing-watch-side).

| Slot / item | Tap |
|-------------|-----|
| Navigation button (`action: "page:{uid}"`) | Switch page in place (`LoadAction`). With `actionConfirmation`: device-credential prompt (`PageNavigationActivity`) |
| `Contact` | Nothing (display only) |
| `doubleTapItem` set, or `complementAction` on Dimmer/Color/Rollershutter | `QuickActionActivity`: single vs. double tap within 350ms |
| Range item (Dimmer, or `stateDescription` min/max and not read-only), no `action` | Rotary control |
| `Color` | Color picker |
| `Rollershutter` | Roller shutter control |
| Has `commandDescription.commandOptions` and `action` is not `"toggle"` | Choice picker |
| `action: "command"` | Sends `actionCommand` to `actionItem` (or `item`) |
| Anything else | Toggle (`ON`/`OFF` from the cached display state) |

Notes:

- `action: "toggle"` / `"command"` do not override Color and Rollershutter routing; `"command"` does not override command options. `"toggle"` does bypass the rotary and choice picker.
- `stateDescription.readOnly` doesn't block taps; only `Contact` is display-only.
- `actionConfirmation` shows a confirmation dialog (✕ / ✓) before toggle/command and double-tap actions. Control screens open without confirmation.
- Slot taps never wait for liveness. The dot is information only (green/red: SSE stream open or not; blinking: talking to the server); fixed commands and toggles are sent as soon as a network is available (retried for up to 15s).

![confirmation](../attachments/confirmation.png)

#### Toggle and fixed command

`TileActionReceiver` sends the command, updates the cache optimistically (Dimmer `ON`/`OFF` stored as `100`/`0`), then refreshes all states after 500ms; SSE confirms the real state.

A fixed command (`action: "command"`) always sends the same `actionCommand`. Display state can come from a separate `stateItem` (e.g. a Contact sensor) with `invertState`, which gives gate-style buttons: tap sends a pulse, the ring shows the sensor.

#### Double tap

With `doubleTapItem` set:

- **Single tap** (no second tap within 350ms): primary action. In `QuickActionActivity` an auto action toggles Switch/Dimmer/Color/Rollershutter/Group items instead of opening a control screen.
- **Double tap**: secondary action on `doubleTapItem`, with a long-press haptic. Auto-detects the control screen (Color → color picker, Rollershutter → shutter, command options → choice picker, range/Dimmer → rotary, else toggle), or uses `doubleTapAction` `"toggle"` / `"command"` with `doubleTapCommand`. Optional `doubleTapConfirmation`.
- `doubleTapStateDisplay` shows the double-tap item's state as color or value on the same button.

Typical use: AC button. Single tap toggles power, double tap opens the setpoint rotary, the ring shows power and the text shows the setpoint.

`complementAction` gives Dimmer/Color/Rollershutter slots a double tap on the same item without a second item: with an auto primary action, single tap opens the control and double tap toggles. See [Configuration Schema: Complement action](../reference/Configuration%20Schema.md#complement-action).

### State display

| Mode | Value | Visual | Use case |
|------|-------|--------|----------|
| Color | `"color"` | Theme-colored ring + glow when active, dimmed ring when inactive, no text | On/off indicators |
| Value | `"value"` (default) | Neutral ring + formatted state text (`22.5°`, `50%`, raw text cut to 6 chars) | Current values |
| None | `"none"` | Neutral ring, no text | Command-only buttons (gates, scenes) |

Until fresh states arrive after the tile becomes visible, every icon renders dimmed (INACTIVE). Group items with a `NULL`/`UNDEF` state count as active when any member is active.

### Pages

![main page](../attachments/main_page.png)

- Navigation buttons occupy a regular slot. Forward is a `LoadAction` (no Activity), optionally credential-gated.
- Back always returns to `main`. Sub-page to sub-page links are possible; there's no deeper hierarchy.
- Nav button state: `stateItem` > own item state > aggregate (with `aggregateState: true`, which the editor enables for new nav buttons) > neutral.
- The current page is persisted and resets to `main` when you leave the tile.

Details: [Tile Pages: Navigation Model](../reference/Tile%20Pages.md#navigation-model).

### Live updates and caching

- SSE (`TileStateEventSource`) watches only the current page's items; changing page restarts SSE with the new filter. 30s event timeout, 1s reconnect, polling fallback every 15s after 3 quick failures.
- On tile enter, states are refreshed in the background for the current page only; the tile renders the cache first.
- Tile config and item definitions are cached in memory (`ItemCache`) and on disk (`TileConfigDiskCache`) for warm starts. Config is re-fetched only on an explicit reload: phone **Sync to Watch**, watch **Reload Items**, or a `/openhab/reload` message. The watch doesn't poll for config changes.
- A cold load fetches only the items the pages reference, max 3 requests at a time.
- Icon bytes: LRU 100 entries. Composited images: LRU 128 entries. A failed icon shows "?" and retries after 5s.

Details: [Tile Pages: Live updates and refresh](../reference/Tile%20Pages.md#live-updates-and-refresh), [Tile Pages: Caching](../reference/Tile%20Pages.md#caching).

### Themes

![theme picker](../attachments/theme_picker.png)

Five accent themes: Amber (default), Blue, Green, Purple, Red. They color the ring, glow, icon tint and state text on the tile, and the accent in all watch screens and the phone app.

Set from any of:

- Tile long-press → pencil → `ThemePickerActivity` (bezel/crown cycles; generic 7-button preview, not your items)
- Watch **Settings → Theme**
- Phone **Watch Settings → Theme**

The watch's `ThemeStore` is the source of truth, synced through the `/openhab/watch-settings` DataItem. The tile designer's theme selector is preview only. See [Design System: Theme Source of Truth](../reference/Design%20System.md#theme-source-of-truth).

### Configuration

The tile is configured in the phone's tile designer, which writes `wear:tile-page` UI components to `/rest/ui/components/{namespace}` (`wear:tile` or `wear:tile:{userKey}`). `wearTile` item metadata is not read for the tile; the designer can import it once. See [Configuration Schema](../reference/Configuration%20Schema.md).

---

## 2. Item Control Screens

Full-screen watch activities for single items, opened from the tile, a double tap, or a complication tap. Shared styling (logo, label, large value, edge arc in the theme color). Full specs: [Watch App: Item Control Screens](../features/Watch%20App.md#item-control-screens).

![range control](../attachments/range_control.png)

| Screen | Items | Controls |
|--------|-------|----------|
| RotaryControl | Dimmer, items with min/max | Bezel: one full rotation ≈ whole range, snapped to `step` (defaults 0/100/1); sent 500ms after the last turn; live SSE |
| ColorPicker | Color | 10 preset chips (8 hues + Warm, Cool), bezel brightness, On/Off tap; `H,S,B` sent after 400ms |
| RollerShutter | Rollershutter | Up / Stop / Down buttons, bezel position (full rotation = 100%), sent after 500ms; the position follows live updates while the screen is open |
| ChoicePicker | Items with command options (state options fallback) | Scrollable list, current option highlighted, tap sends and closes |
| ToggleControl | Switch / Group from a complication | Power toggle, live SSE, closes after the tap |

---

## 3. Voice Commands

![voice command](../attachments/voice_command.png)

Start from the tile mic button, or with the system assistant gesture once wearOH is registered as the watch assistant ([Voice Assistant Setup](../features/Voice%20Assistant%20Setup.md)).

1. In-app listening screen (`SpeechRecognizer`) with a level ring and live partial text
2. Text is posted to `POST /rest/voice/interpreters` with `Accept-Language` = the device language
3. The interpreter reply is shown and optionally read aloud: built-in TTS (≤ 200 chars) or Google Cloud TTS (≤ 300 chars, API key from the phone)
4. The screen closes automatically (after speech, or after 2s without read-aloud)

Voice settings can be changed on the phone (Watch Settings → Voice) and on the watch (Settings → Voice). Server-side you need a Human Language Interpreter and a default interpreter. See [Voice Commands](../features/Voice%20Commands.md).

---

## 4. Watch Face Complications

![complication](../attachments/complication.png)

One data source, **wearOH Item** (`OpenHabComplicationService`), answers SHORT_TEXT, LONG_TEXT, RANGED_VALUE and MONOCHROMATIC_IMAGE for any item.

- Items come from the phone's complication editor (`wear:complication-list`, 10 slots), with a legacy `wearTile` metadata fallback
- Each watch-face complication picks its own item when added
- Per-type titles, format patterns (with unit conversion like MainUI), ranged min/max and active/inactive icons
- Updates every 300s, plus right after a command or reload
- Tap opens the matching control screen, or a detail screen for read-only or unsupported items
- Errors show as short text (`Auth err`, `Not found`, `Timeout`, `No conn`)

See [Complications](../features/Complications.md).

---

## 5. Push Notifications

The [MobileAudio Binding](../project/MobileAudio%20Binding.md) sends FCM data messages straight to the watch; openHAB Cloud isn't in the path. The watch ships no Firebase config: `FcmConfigWorker` fetches the client config from `/mobileaudio/fcm-config`, initializes Firebase at runtime, then `FcmRegistrationWorker` registers the token at `/mobileaudio/register`.

| Tag | Behavior |
|-----|----------|
| `audio-tts` | Shows the notification and always speaks the text |
| `audio-sink` | Downloads (authenticated) and plays a server-rendered audio file; no visual notification |
| *(other)* | Standard notification; spoken if Read Aloud is on and priority ≥ Min Priority |

- Priority colors the accent (high red, normal orange, low blue) and drives read-aloud
- Optional chime before audio, temporary ringer unmute, foreground playback service, on-screen text during playback (`SpeakDisplayActivity`)
- `hideNotification` messages cancel by `reference-id` or `tag`
- Speakerless watches get visual notifications only
- Push is enabled only after the phone's readiness check against the local server succeeds

See [Notifications](../features/Notifications.md).

---

## 6. Watch App

Opening wearOH from the app list shows the launcher menu: status dot, **Setup on Phone**, **Reload Items**, **Settings**, **About**. Credentials are never entered on the watch.

- **Settings**: Voice, Notifications (only when push is ready), Theme, Debug Mode status (set on the phone)
- **About**: version (code), user key, loaded config version
- **Debug**: `DebugSetupActivity` (ADB credential injection), `GridPreviewActivity`

See [Watch App](../features/Watch%20App.md).

---

## 7. Phone Companion App

A configurator app for the watch; not needed for day-to-day use.

- **Connection**: Main Server (watch runtime, Basic Auth) + Config Server (local, Basic or API token) + optional Google TTS key. Tests on save with a "Save anyway" option; encrypted storage; pushes credentials to the watch. Optional "Allow watch to use this server" lets the watch race local vs. cloud.
- **Home**: watch status chip (Bluetooth / Cloud / Synced), version banner, **Sync to Watch**, "Watch config out of sync" hint.
- **Tile designer**: pages (add, rename, duplicate, delete, drag-reorder), layouts 1–7, live watch preview with SSE states and drag-swap, item/icon pickers, slot config sheet, hidden-slot warning, preview-only theme, auto-save with `configVersion` bump, import from metadata.
- **Complication editor**: 10 slots, per-type config with live pattern preview, read-only flag, import from metadata.
- **Watch Settings**: Voice, Notifications, Theme, Misc (debug mode, server backup/restore). Every change is written straight to the settings DataItem.
- **Debug Log**: merged phone + watch log, 24h persisted, filter, pause, export, clear. Visible when debug mode is on.

See [Phone Companion](../features/Phone%20Companion.md).

---

## 8. Sync Between Phone and Watch

| Channel | Path | Content |
|---------|------|---------|
| MessageClient | `/openhab/connection` | `ConnectionPayload`: credentials, local server, user key, device name, push readiness, TTS key, DNS seed, reload flag |
| DataItem | `/openhab/watch-settings` | `WatchSettingsPayload`: voice/notification/theme/debug settings (phone) + status: config version, screen width, app version, speaker (watch) |
| DataItem | `/openhab/debug_log` | Watch debug log entries (only while debug mode is on) |
| MessageClient | `/openhab/version-request` / `-response` | Live watch version for [Version Sync](../development/Version%20Sync.md) |
| MessageClient | `/openhab/tts-test`, `/openhab/reload`, `/openhab/open-app`, assistant status | One-shot commands |

The phone blocks **Sync to Watch** when phone and watch differ in major.minor version (`.dev` builds exempt). See [Connection](Connection.md) and [Version Sync](../development/Version%20Sync.md).

---

## Architecture Decisions

| Decision | Rationale |
|----------|-----------|
| Server is source of truth for tile/complication config | No sync conflicts; phone is the visual editor, watch only reads |
| Watch is source of truth for settings | Settings belong to the device that uses them; phone is a remote editor, server backup is optional |
| Concentric layout computed from screen size | Works on all round screen sizes |
| Absolute overlay positioning in ProtoLayout | ProtoLayout has no grid/relative positioning |
| Taps are never gated on liveness; the dot is information only | A cold tile must send a command as soon as the network allows (H28) |
| SSE for the current page only | Push updates while the tile is visible, minimal traffic |
| `LoadAction` for page navigation | Re-render without launching an Activity |
| Disk cache + explicit reload | Instant warm start; config changes arrive on Sync / Reload |
| Dedicated control activities per item type | Bezel, buttons or list as the item needs |
| UI components instead of item metadata | Richer slot config (actions, state items, double tap) |
| `configVersion` counter for sync detection | Simple integer compare |
| FCM via the MobileAudio binding, config fetched at runtime | Battery-friendly push, no openHAB Cloud dependency, no Firebase project baked into the app |
| DataItem for settings, MessageClient for secrets and one-shot commands | Settings readable offline on both sides; secrets don't persist in the Data Layer |
| Theme in the watch settings DataItem | One owner (watch), phone and tile designer just follow |

---

## Implementation Index

| Component | File | Role |
|-----------|------|------|
| `OpenHabTileService` | `tile/OpenHabTileService.kt` | Page resolution, layout, tap routing, icon resources |
| `TileActionReceiver` | `tile/TileActionReceiver.kt` | Toggle / fixed command, optional confirmation |
| `QuickActionActivity` | `tile/QuickActionActivity.kt` | Single/double-tap detection (350ms) and routing |
| `PageNavigationActivity` | `tile/PageNavigationActivity.kt` | Device-credential-gated page navigation |
| `TileStateEventSource` | `data/api/TileStateEventSource.kt` | Per-page SSE with polling fallback, live/offline state |
| `ItemCache` / `TileConfigDiskCache` | `data/repository/` | Memory and disk cache |
| `IconResolver` / `IconCompositor` | `data/icon/` | Icon fetch (openHAB / Iconify / Material) and compositing |
| `ThemePickerActivity` | `ui/tile/ThemePickerActivity.kt` | Tile theme picker |
| Control activities | `ui/control/` | Rotary, ColorPicker, RollerShutter, ChoicePicker, ToggleControl |
| `VoiceCommandActivity` | `ui/voice/` | Voice command UI, assistant entry |
| `OpenHabComplicationService` | `complication/` | Complication data source |
| `NotificationHandler` | `notification/` | FCM message routing, TTS, audio sink |
| `FcmConfigWorker` / `FcmRegistrationWorker` | `notification/` | Runtime Firebase config, token registration |
| `WearDataLayerListenerService` | `sync/` | Connection payload, settings DataItem, version/TTS/assistant messages |
| `SettingsActivity` | `ui/` | Watch settings |
| Phone `TileDesignViewModel` | `phone/ui/tiledesign/` | Tile designer |
| Phone `SetupViewModel` | `phone/ui/setup/` | Connection, Sync to Watch, version and config-sync checks |
