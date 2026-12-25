---
type: reference
title: Configuration Schema
tags: [reference]
migrated-from: docs/configuration-schema.md
---
# Configuration Schema

Tile and complication configuration is stored server-side in openHAB's JsonDB as UI components under the `wear:tile` namespace (or a user-scoped namespace for multi-user setups).

## Storage

- **REST endpoint:** `GET /rest/ui/components/{namespace}`
- **Default namespace:** `wear:tile` (`SyncConstants.DEFAULT_TILE_NAMESPACE`)
- **User-scoped namespace:** `wear:tile:{userKey}` (e.g. `wear:tile:joe`, built by `SyncConstants.tileNamespace()`)
- **JsonDB location:** `{userdata}/jsondb/uicomponents_wear%3Atile.json` (default) or `uicomponents_wear_tile_{userKey}.json` (user-scoped)
- **Managed by:** Phone companion tile editor (`TileApiService`: POST to create, PUT `/{uid}` to update, DELETE `/{uid}` to remove)
- **Read by:** Watch app (read-only, `OpenHabApiService.getTileComponents`, on cold load only)

The phone editor writes through the "Config Server" (local REST access, Bearer token preferred over Basic Auth) in [connection settings](../concepts/Connection.md). The watch can read from any server, including the cloud relay. An empty response body for a namespace is treated as "no components".

## Multi-User Configuration

Multiple users can share the same openHAB instance with separate tile/complication layouts by setting a **User Key** in the phone companion app's connection settings.

### How it works

- Each user sets a unique key (e.g. `joe`, `anna`) on their phone
- The key determines the REST namespace: `wear:tile:joe`, `wear:tile:anna`
- Each user's tile pages and complications are stored independently on the server
- The key is synced to the paired watch, so the watch reads from the correct namespace
- If no key is set, the default shared namespace `wear:tile` is used

### User Key rules

- Optional — leave blank for single-user setups
- Allowed characters: `[a-z0-9_-]` (lowercase alphanumeric, underscore, hyphen)
- Set once per phone/watch pair in Connection settings
- Synced to the watch on "Sync to Watch"

### Example

| User | User Key | Namespace | JsonDB file |
|------|----------|-----------|-------------|
| Joe | `joe` | `wear:tile:joe` | `uicomponents_wear_tile_joe.json` |
| Anna | `anna` | `wear:tile:anna` | `uicomponents_wear_tile_anna.json` |
| (shared) | _(empty)_ | `wear:tile` | `uicomponents_wear%3Atile.json` |

## Document Types

| Component type | UID | Purpose |
|---------------|-----|---------|
| `wear:tile-page` | `main`, plus auto-generated sub-page uids | One tile page with layout + slots |
| `wear:complication-list` | `complications` | All complication configurations |

The watch ignores components whose `component` is not `wear:tile-page` when building the tile.

## Tile Page Schema

Each page is a document at `/rest/ui/components/{namespace}/{uid}`:

```json
{
  "uid": "main",
  "component": "wear:tile-page",
  "config": {
    "label": "Main",
    "layout": 4.0,
    "configVersion": 3.0,
    "theme": "",
    "pageOrder": "main,security,scenes"
  },
  "slots": {
    "default": [
      {
        "component": "wear:tile-slot",
        "config": {
          "position": 1.0,
          "item": "BDR_Light",
          "icon": "light",
          "label": "Bedroom",
          "stateDisplay": "color",
          "action": "toggle",
          "actionCommand": null,
          "actionItem": null,
          "stateItem": null,
          "invertState": false,
          "actionConfirmation": false,
          "aggregateState": false,
          "doubleTapItem": null,
          "doubleTapAction": null,
          "doubleTapCommand": null,
          "doubleTapConfirmation": false,
          "doubleTapStateDisplay": null,
          "complementAction": false,
          "hideLabel": false
        }
      }
    ]
  }
}
```

### Page uid

The `main` page is required by the editor (created if missing) and can't be deleted. Sub-page uids are generated from the label the user enters: lowercased, spaces → `_`, anything outside `[a-z0-9_]` removed. If the uid already exists, `_2`, `_3`, … is appended. Renaming a page changes only `label`; the uid (and therefore `page:{uid}` references) stays.

### Page config fields

| Field | Type | Default | Used by watch | Description |
|-------|------|---------|---------------|-------------|
| `label` | String | `""` | No (stored in `pageLabels` only) | Page display name in the phone editor and default nav button label. |
| `layout` | Double | 6.0 | Yes | Number of button slots, clamped 1–7. Selects the layout geometry (see [Tile Pages: Slot geometry](Tile%20Pages.md#slot-geometry)). |
| `configVersion` | Double | 0.0 | Yes (main page only) | Integer counter. The phone increments the main page's value on every save of any page. |
| `theme` | String | `""` | No | Written by the phone, ignored by the watch. Theme lives in the watch's `ThemeStore`. |
| `pageOrder` | String | `""` | No | Comma-separated page uids, main page only. Phone editor carousel order. Not part of the watch model. |

### Slot config fields

| Field | Type | Default | Description |
|-------|------|---------|-------------|
| `position` | Double | 1.0 | Slot number, clamped 1–7. Only slots with `position ≤ layout` are rendered. |
| `item` | String? | null | Primary openHAB item. Null for navigation buttons. |
| `icon` | String? | null | Icon reference (see [Icons: Icon Resolution](Icons.md#icon-resolution)). Falls back to the item's `category`, then `"none"`. |
| `label` | String? | null | Label override. Falls back to item label, then item name. A navigation button without an item or label shows the target page's label (the page uid if the page has none), never the `unknown` placeholder. |
| `stateDisplay` | String? | null | `"value"`, `"color"`, or `"none"`. Null or unknown = `"value"`. Ignored on nav buttons. |
| `action` | String? | null | `"toggle"`, `"command"`, `"page:{uid}"`. Null or any other value = auto-detect from item type. |
| `actionCommand` | String? | null | Fixed command sent on tap when `action = "command"`. |
| `actionItem` | String? | null | Item that receives commands (and control activities) instead of `item`. |
| `stateItem` | String? | null | Item whose state is displayed (and drives icon state, nav state, toggle direction) instead of `item`. |
| `invertState` | Boolean | false | Flip the active/inactive interpretation of the display item. |
| `actionConfirmation` | Boolean | false | Regular slots: confirmation dialog before the tap action. Nav buttons: device-credential prompt before switching page. |
| `aggregateState` | Boolean | false | Nav buttons only: active if any non-nav slot on the target page is active. The editor enables it for new nav buttons. |
| `doubleTapItem` | String? | null | Enables double-tap detection; secondary action targets this item. |
| `doubleTapAction` | String? | null | `"toggle"`, `"command"`, or null (auto-detect). The editor never writes `"auto"`; the watch also maps `"auto"` to auto-detect. |
| `doubleTapCommand` | String? | null | Command for `doubleTapAction = "command"`. Without it the double tap toggles. |
| `doubleTapConfirmation` | Boolean | false | Confirmation dialog before the double-tap action. |
| `doubleTapStateDisplay` | String? | null | How the double-tap item's state shows on the button: `"value"`, `"color"`, `"none"`. Null = `"none"`. The editor only writes it when `doubleTapItem` is set, and doesn't offer the mode already used by `stateDisplay`. |
| `complementAction` | Boolean | false | Double-tap on the same item without a `doubleTapItem`. Only effective for Dimmer, Color, Rollershutter items and ignored when `doubleTapItem` is set (the editor clears it). See [Complement action](#complement-action). |
| `hideLabel` | Boolean | false | Draw no label on the button; the icon uses the freed space. The phone editor shows it as the "Show label" switch (on = `hideLabel: false`). Persisted in the watch disk cache. |

### State display

| Value | Icon state | State text |
|-------|------------|------------|
| `"color"` | ACTIVE if the display item is active (respecting `invertState`), else INACTIVE | none |
| `"value"` | NEUTRAL | Formatted state below the icon |
| `"none"` | NEUTRAL | none |

Active means `ON`, `OPEN`, integer > 0, HSB brightness > 0, or (Group with `NULL`/`UNDEF` state) any member active.

Combination with double-tap: if `stateDisplay` is not `color` and `doubleTapStateDisplay = "color"`, the ring color follows the double-tap item (`ON`, `OPEN`, or numeric > 0; no invert). If `stateDisplay` is not `value` and `doubleTapStateDisplay = "value"`, the text shows the double-tap item state.

State text formatting:

- `NULL`/`UNDEF` → `–`
- Auto range items (no `action`, Dimmer or min/max, not read-only): state description `pattern` via `QuantityFormatter` (unit conversion, as in MainUI) or `String.format`; without a pattern Dimmer/Rollershutter → `N%`, `Number:Temperature` → `N°`, whole numbers without decimals, else one decimal
- Everything else: raw state, cut to 6 chars + `…`

The new-slot defaults in the phone editor are `action: "toggle"` and `stateDisplay: "color"` for Switch/Dimmer/Color/Group items, `"value"` otherwise.

### Tap action routing (watch-side)

`routeTileTap` (`watch/.../tile/TapRouting.kt`, pure and unit-tested in `TapRoutingTest`) checks in this order; the first match wins. Tile liveness (the dot) is not an input: the red/green dot never disables a tap. `OpenHabTileService.buildItemClickable` only maps the result to a Clickable:

| # | Condition | Action |
|---|-----------|--------|
| 1 | `action = "page:{uid}"` | Switch page (`LoadAction`); with `actionConfirmation` → `PageNavigationActivity` (device credential) |
| 2 | Item type `Contact` | No action (display only) |
| 3 | `doubleTapItem` set, or valid `complementAction` | `QuickActionActivity` (see below) |
| 4 | `action` null and item is a range (Dimmer, Group:Dimmer, or `stateDescription` min+max and not `readOnly`) | `RotaryControlActivity` |
| 5 | Item type `Color` | `ColorPickerActivity` |
| 6 | Item type `Rollershutter` | `RollerShutterActivity` |
| 7 | `commandDescription.commandOptions` not empty and `action ≠ "toggle"` | `ChoicePickerActivity` |
| 8 | `actionConfirmation` | `TileActionReceiver` confirmation dialog, command baked at render time: `actionCommand` for `"command"`, else `OFF` if display item active, else `ON` |
| 9 | `action = "command"` with `actionCommand` | `TileActionReceiver` sends the fixed command |
| 10 | default | `TileActionReceiver` toggle: reads the cached display state at tap time (`ON` or numeric > 0 → `OFF`, else `ON`); fetches the item (3s timeout) when the state is stale or not cached, then falls back to the cached state |

Notes from the order above:

- `action: "toggle"` or `"command"` does not override Color and Rollershutter routing (rows 5–6), and `"command"` does not override command-option items (row 7). `"toggle"` does bypass rows 4 and 7.
- `actionConfirmation` only applies to rows 1, 3 and 8–10. Control activities open without confirmation.
- `stateDescription.readOnly` does not block taps; it only stops min/max items from being treated as range. Only `Contact` is display-only.
- All commands and control activities target `actionItem` if set, otherwise `item`.
- Slots whose item can't be fetched still render (placeholder item with the configured label/icon) and fall through to the toggle row.

### Double-tap action routing

`QuickActionActivity` (translucent, `singleTask`) waits `DOUBLE_TAP_WINDOW_MS = 350`. A second launch inside the window arrives as `onNewIntent` → double tap, with a long-press haptic.

Single tap (primary):

| Condition | Action |
|-----------|--------|
| Complement slot with `action` null | Open the control activity, resolved in tile order (range → Rotary, then Color, Rollershutter, command options) — the same control the slot opens without a double tap |
| `actionConfirmation` | Confirmation dialog (slot label), then: toggle / fixed command per `action`; for auto, toggle if the item is toggleable and not a range, otherwise open the control activity. The action is routed when ✓ is tapped |
| `action = "toggle"`, or `action` null and the item type is Switch, Dimmer, Color, Rollershutter or Group | Toggle |
| `action = "command"` with `actionCommand` | Send fixed command |
| `action` null, other types | Open control activity (auto-detect) |

Double tap (secondary, on `doubleTapItem` or the same item for complement):

| Condition | Action |
|-----------|--------|
| `doubleTapConfirmation` | Confirmation dialog (item name), then the action below |
| `doubleTapAction = "toggle"` | Toggle |
| `doubleTapAction = "command"` with `doubleTapCommand` | Send command |
| null / `"auto"` | Auto-detect: Color → ColorPicker, Rollershutter → RollerShutter, command options → ChoicePicker, range or Dimmer → Rotary, else toggle. Unknown items are fetched; fetch failure or unknown type → Rotary. |

Toggle in `QuickActionActivity`: Rollershutter → `UP` if position ≥ 50, else `DOWN`; others → `OFF` if `ON` or numeric > 0, else `ON`. The cache is updated optimistically and the tile refreshed.

### Complement action

With `complementAction: true` on a Dimmer, Color or Rollershutter slot and no `doubleTapItem`:

| Primary `action` | Single tap | Double tap |
|------------------|------------|------------|
| `"toggle"` | Toggle | Opens the control activity |
| null (auto) | Opens the control activity (Dimmer → Rotary, Color → ColorPicker, Rollershutter → RollerShutter) | Toggle |

This matches the editor's label for the auto case ("Double-tap toggles ON/OFF"). `complementAction` is persisted in the watch disk cache, so it survives a process restart.

### Double-tap example

AC power toggles on single tap; double tap opens the setpoint rotary control; the button shows the power state as color and the setpoint as text:

```json
{
  "component": "wear:tile-slot",
  "config": {
    "position": 1.0,
    "item": "GA_BDR_DaikinPower",
    "icon": "iconify:mdi:air-conditioner",
    "label": "BDR",
    "action": "toggle",
    "stateDisplay": "color",
    "doubleTapItem": "AC_BDR_Daikin_Setpoint",
    "doubleTapStateDisplay": "value"
  }
}
```

### Navigation button example

```json
{
  "component": "wear:tile-slot",
  "config": {
    "position": 6.0,
    "icon": "iconify:mdi:shield-home",
    "label": "Security",
    "action": "page:security",
    "aggregateState": true
  }
}
```

### Command button with sensor feedback

```json
{
  "component": "wear:tile-slot",
  "config": {
    "position": 1.0,
    "item": "FrontGate_Control",
    "icon": "iconify:mdi:gate",
    "label": "Gate",
    "stateItem": "FrontGate_State",
    "action": "command",
    "actionCommand": "ON",
    "invertState": true,
    "actionConfirmation": true,
    "stateDisplay": "color"
  }
}
```

A complete working set of pages (every action, double tap, complement, navigation, layout and state display) is in the [Feature Test Setup](Feature%20Test%20Setup.md).

## Complication List Schema

Single document at `/rest/ui/components/{namespace}/complications`:

```json
{
  "uid": "complications",
  "component": "wear:complication-list",
  "config": {},
  "slots": {
    "default": [
      {
        "component": "wear:complication-slot",
        "config": {
          "item": "DailyEnergy",
          "label": "Energy",
          "icon": "iconify:mdi:lightning-bolt",
          "shortText": {
            "title": "Energy",
            "text": "%.0f kW"
          },
          "longText": {
            "title": "Daily Energy",
            "text": "%.1f kWh today"
          },
          "rangedValue": {
            "title": "Energy",
            "text": "%.0f",
            "min": 0,
            "max": 50
          },
          "monochromaticImage": {
            "monochromaticImage": "iconify:mdi:lightning-bolt"
          }
        }
      }
    ]
  }
}
```

### Complication slot fields

| Field | Type | Description |
|-------|------|-------------|
| `item` | String | openHAB item name whose state is shown on the watch face. |
| `label` | String | Display label for the complication picker. |
| `icon` | String | Icon reference for the complication picker and MONOCHROMATIC_IMAGE type. |
| `shortText` | Object | Config for SHORT_TEXT complication type (max 7 chars for text + title). |
| `longText` | Object | Config for LONG_TEXT complication type. |
| `rangedValue` | Object | Config for RANGED_VALUE complication type (progress arc). |
| `monochromaticImage` | Object | Config for MONOCHROMATIC_IMAGE complication type (icon-only). |

See [Complications](../features/Complications.md) for complication behavior.

### Per-type config objects

**shortText / longText:**
| Field | Type | Description |
|-------|------|-------------|
| `title` | String | Static title label (e.g. "Energy") |
| `text` | String | Format pattern for the value. Uses Java String.format syntax (e.g. `"%.0f kW"`). |

**rangedValue:**
| Field | Type | Description |
|-------|------|-------------|
| `title` | String | Static title label |
| `text` | String | Format pattern for the value |
| `min` | Double? | Override minimum for the arc range. Falls back to item stateDescription.minimum. |
| `max` | Double? | Override maximum for the arc range. Falls back to item stateDescription.maximum. |

**monochromaticImage:**
| Field | Type | Description |
|-------|------|-------------|
| `monochromaticImage` | String | Default icon reference |
| `activeIcon` | String | Icon shown when item is active (optional) |
| `inactiveIcon` | String | Icon shown when item is inactive (optional) |

## Config Sync

The `configVersion` field of the `main` page is the sync signal:

1. Every phone editor save increments the main page's `configVersion` (saved separately when another page was edited).
2. After a cold load the watch writes it as `configTimestamp` (string) to the DataItem `/openhab/watch-settings`, together with `theme`.
3. The phone compares it with the server's version and shows "out of sync" on the home screen when they differ.

The watch does not poll for config changes. New config is picked up only on an explicit reload (phone "Sync to Watch", watch "Reload Items", or a `/openhab/reload` message), which clears the memory and disk cache. See [Tile Pages: Caching](Tile%20Pages.md#caching).

## Watch status DataItem (watch → phone)

```
Path: /openhab/watch-settings   (WatchSettingsPayload.DATA_PATH)
Status keys (subset):
  configTimestamp: "3"      configVersion of main page, as string
  theme: "AMBER"            TileTheme name
  screenWidthDp: 226        from the tile's deviceConfiguration, for the phone preview
```

The old `/openhab/status` DataItem is deleted by the watch on startup.

## Legacy: wearTile Metadata

- **Complications:** if no `wear:complication-list` document exists, items with `wearTile` metadata `value = "complication"` or `config.complication = "true"` appear in the complication picker.
- **Tile:** the watch does not read `wearTile` metadata for the tile. The phone editor can import it once ("Import from metadata"), mapping `position` (`page:slot`), `icon`, `label`, `valueDisplay` → `stateDisplay`, `action` (`command`/`page:*`, else toggle), `commandValue` → `actionCommand`, `commandItem` → `actionItem`, `valueItem` → `stateItem`, `invertValue` → `invertState`, `needsConfirmation` → `actionConfirmation`, `aggregateState`. Duplicate positions are moved to the next free slot; page layout = highest position (max 7).
