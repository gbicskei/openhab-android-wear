---
type: feature
title: Complications
tags: [feature]
migrated-from: docs/complications.md
depends_on:
  - "reference/Design System.md"
---
# Watch Face Complications

Display openHAB item values directly on your watch face (temperature, switch state, energy readings, door status) without opening the app. A 10-slot example covering every type, unit conversion, `%%` patterns and read-only slots is in the [Feature Test Setup](../reference/Feature%20Test%20Setup.md#complications).

![complication](../attachments/complication.png)

## How It Works

The watch registers one complication data source, `OpenHabComplicationService`, shown in the watch face picker as **wearOH Item** (`@string/complication_label`). When you add it to a watch face slot, `ComplicationConfigActivity` opens and lists the items configured in the phone companion's `wear:complication-list` document. The item you pick is stored per complication instance in `ComplicationPreferenceStore`.

Supported complication types (manifest `SUPPORTED_TYPES`):
- **SHORT_TEXT**: compact value with title (e.g. "22.5 °C" with title "Temp")
- **LONG_TEXT**: title and value (e.g. "Daikin Indoor" / "28.5 °C")
- **RANGED_VALUE**: arc/progress for numeric values (dimmers, temperatures)
- **MONOCHROMATIC_IMAGE**: icon, optionally switching on active/inactive state

The watch face decides which type it requests; the service answers any of the four types for any item.

## Configuring Items (Phone Companion)

Items are made available to the watch from the phone companion's **Complications** screen (`ComplicationEditorScreen` / `ComplicationViewModel`), which writes a `wear:complication-list` document to the server.

### Slot model

The editor uses a fixed **10-slot** model (`ComplicationListDto.MAX_SLOTS = 10`). The top bar shows "n/10 slots".

1. Tap **+**: the item picker opens for the first empty slot. The FAB is greyed out when all 10 slots are used.
2. Pick an item from the searchable list (matches name, label, or type). All server items are listed.
3. The slot is created and saved immediately with:
   - `label` = item label (or name), `icon` = item category
   - `supportedTypes` defaults by item type: `Number*`, `Dimmer`, `Color`, and `Group:<type>` get all four types; everything else gets SHORT_TEXT, LONG_TEXT, MONOCHROMATIC_IMAGE
4. The config sheet (`ComplicationConfigSheet`) opens for the new slot.

Tap a slot card to edit it. **Clear slot** asks for confirmation, removes the slot, and **renumbers** the remaining slots sequentially (1, 2, 3…).

### Config sheet

| Field | Notes |
|-------|-------|
| Label | Fallback for the title of every type |
| Icon | Shared icon (icon picker: openHAB, `iconify:`, `material:`) |
| Read-only | When on, tapping the complication shows the value instead of an edit control |
| SHORT_TEXT | `title` (max 7 chars), `text` pattern (max 7 chars) |
| LONG_TEXT | `title`, `text` pattern (no limit) |
| RANGED_VALUE | `title` (max 7), `text` pattern (max 7), `min`, `max`. Shown only for `Number*`, `Dimmer`, `Color`, `Group:<type>` |
| MONOCHROMATIC_IMAGE | `monochromaticImage`, `activeIcon`, `inactiveIcon`. Hidden for `String` items |

Pattern fields show a live preview using the item's current state (`String.format` on the numeric part) and an expandable reference card. `supportedTypes` is persisted but cannot be edited in the sheet, and the watch currently does not filter by it.

### Other editor actions

- **Import from metadata** (download icon): reads items with `wearTile` metadata where `value == "complication"` or `config.complication == "true"`, and assigns new ones to empty slots. Requires a local server config.
- **Reload** (refresh icon): re-fetches the document and item list.

### Persistence

The document is saved on every change: `PUT /rest/ui/components/{namespace}/complications`, falling back to `POST /rest/ui/components/{namespace}` if the document doesn't exist yet. `{namespace}` is the tile namespace (default `wear:tile`). The phone uses the local server config when set, otherwise the remote (cloud) credentials. The watch reads the document through its normal connection (`OpenHabApiService.getComplicationListRaw`).

### Server Document Structure

```json
{
  "uid": "complications",
  "component": "wear:complication-list",
  "slots": {
    "default": [
      {
        "component": "wear:complication-slot",
        "config": {
          "slotNumber": 1,
          "item": "Temp_Outside",
          "label": "Outside",
          "icon": "temperature",
          "readOnly": true,
          "supportedTypes": ["SHORT_TEXT", "LONG_TEXT", "RANGED_VALUE", "MONOCHROMATIC_IMAGE"],
          "shortText": { "title": "Out", "text": "%.0f°C" },
          "rangedValue": { "min": -20, "max": 50 }
        }
      }
    ]
  }
}
```

Only non-empty fields are written; `readOnly` is written only when true. Per-type blocks are omitted when unset. Parsed on the watch by `WearComplicationConfig.fromJson`.

### Legacy fallback

If the namespace has no `wear:complication-list` component, `OpenHabRepository.getComplicationItems()` falls back to items with `wearTile` metadata where `value = "complication"` or `config.complication = "true"`. Per-type config is unavailable in that case (defaults apply).

## Adding a Complication to Your Watch Face

1. Long-press the watch face → **Customize** / **Edit**
2. Tap a complication slot
3. Pick **wearOH Item**
4. `ComplicationConfigActivity` lists the configured items (label, icon, type and current value)
5. Pick an item. The selection is saved and an update is requested.

If the list is empty, the activity shows "No items configured for complications". Until an item is picked, the complication shows a **Setup** prompt whose tap opens the picker. Removing the complication from the watch face deletes its stored mapping (`onComplicationDeactivated`).

You can add several wearOH complications to the same face; each instance stores its own item.

## Displayed Data

Each update fetches the item (`GET /rest/items/{name}`) and the complication document, then builds the requested type:

| Type | Title | Value |
|------|-------|-------|
| SHORT_TEXT | `shortText.title` → `label` (7 chars) → item label (7 chars) | formatted with `shortText.text` |
| LONG_TEXT | `longText.title` → `label` → item label | formatted with `longText.text` |
| RANGED_VALUE | `rangedValue.title` → `label` (7) → item label (7) | numeric state, clamped to min/max |
| MONOCHROMATIC_IMAGE | — | icon: `activeIcon`/`inactiveIcon` by state → `monochromaticImage` → `icon` → item category |

RANGED_VALUE bounds: `min` = config → `stateDescription.minimum` → 0; `max` = config → `stateDescription.maximum` → 100 for Dimmer, otherwise `max(value × 2, 100)`. A non-numeric state falls back to SHORT_TEXT data.

Icons are resolved via `IconResolver` (SVG or PNG), rendered at 48 px and converted to white-on-transparent. A filled circle is used when resolution fails. "Active" means ON, OPEN, integer > 0, HSB brightness > 0, or (for NULL/UNDEF groups) any active member.

### Errors

If the item fetch fails, the complication shows a short error instead of disappearing: `Auth err` (401), `Not found` (404), `Timeout`, `No conn` (host/connect errors), or `Error`. SHORT_TEXT uses a ⚠ title.

## Value Formatting

`ComplicationValueFormatter.format(item, pattern)` (first match wins; output capped at 12 chars):

1. **transformedState**: transform-service output from the server
2. **Option label**: `stateDescription.options` → `commandDescription.commandOptions` → built-in ON→"On", OFF→"Off", OPEN→"Open", CLOSED→"Closed"
3. **Quantity formatting** (pattern set): `QuantityFormatter` applies the pattern with unit conversion, as MainUI does
4. **Plain pattern** (pattern set): `String.format` on the numeric state, else on the raw state
5. **Auto** (no pattern): NULL/UNDEF → "—"; numeric → integer or 1 decimal plus a type-derived unit (Temperature °C, Pressure hPa, Speed km/h, Length m, Power W, Energy kWh, Dimensionless %); otherwise the raw state

The pattern on the watch face is the per-type `text` from the complication document. An empty `text` means no pattern, so step 5 applies. The item's own `stateDescription.pattern` is used only in the detail screen.

### QuantityFormatter

Literal text before the specifier is kept (`Ladung %.1f %%` → `Ladung 0,8 %`) and `%%` is unescaped to `%` (no conversion). The number uses the device locale. The same formatter serves tile range values and the complication picker preview.

openHAB returns QuantityType states in the item's unit; the pattern may target another compatible unit. Supported conversions:

- SI metric prefixes on a shared base unit: `"3200 W"` + `"%.1f kW"` → `3.2 kW`
- Temperature °C / °F / K: `"18.4 °C"` + `"%.0f °F"` → `65 °F`
- `%unit%` keeps the item's own unit: `"11.406 kWh"` + `"%.0f %unit%"` → `11 kWh`

Incompatible units return null and the formatter falls through to plain pattern formatting.

## Tap Behavior

The tap action opens `ComplicationTapActivity`. It resolves the item (stored mapping first, then slot number), fetches it, looks up the config, and routes in this order:

| Condition | Opens |
|-----------|-------|
| Config `readOnly = true` | `ComplicationDetailActivity` |
| `Color` | `ColorPickerActivity` |
| `Rollershutter` | `RollerShutterActivity` |
| Has `commandDescription.commandOptions` | `ChoicePickerActivity` |
| `Dimmer`, or range item (min/max set, not read-only) | `RotaryControlActivity` |
| `Switch`, `Group` | `ToggleControlActivity` |
| Anything else | `ComplicationDetailActivity` |

The label passed to the control is `item.label` → config `label` (ignored if it equals the item type) → `item.name`. If the item can't be resolved or fetched, the activity just closes.

Control activities share `ControlScreenComponents` (32 dp logo, 14 sp label, 32 sp value in the theme color), observe the item via SSE while visible, and call `ComplicationRefresher.requestUpdate()` after sending a command. See [Design System](../reference/Design%20System.md) for theme colors.

### Detail screen

`ComplicationDetailActivity` fetches a fresh value on every open and shows the item label, the value in 36 sp primary color (formatted with the item's `stateDescription.pattern`), and a grey wearOH logo at the top. Errors are shown as text (e.g. "No item configured").

### Typical routing

| Item | Watch face value | Tap |
|------|------------------|-----|
| Number:Temperature (no min/max) | "28.5 °C" | Detail |
| Number with min/max | value | Rotary control |
| Dimmer | "75" or pattern result | Rotary control |
| Switch | "On" / "Off" | Toggle |
| Contact | "Open" / "Closed" | Detail |
| Color | raw HSB (unless pattern/transform) | Color picker |
| Rollershutter | "54" or pattern result | Roller shutter |
| Item with command options | option label | Choice picker |
| Any item, `readOnly` on | value | Detail |

## Update Frequency

- System-driven updates every **300 s** (`UPDATE_PERIOD_SECONDS`). The system may update less often (ambient, off-wrist).
- Immediate refresh (`requestUpdateAll`) after picking an item, after a command from a control activity (`ComplicationRefresher`), and when the phone sends a reload (or a connection sync with `triggerReload`).
- The `wear:complication-list` document is fetched once, then kept in memory and on disk (`complication_list_doc.json`). Only a reload drops it (`clearAndReload`, which phone Sync to Watch triggers).
- Item states for complications are cached for **30 s** (`OpenHabRepository.getItemForComplication`), so N complications on the same item send one request per refresh cycle. Failures aren't cached, and any command clears the cache so the refresh after it shows the new state.
- A refresh cycle therefore costs one item request per distinct item and no document request.
- There is no background worker; updates come only from the system schedule and the immediate refreshes above.

## Architecture

```
Watch face picker → "wearOH Item"
  → ComplicationConfigActivity (items from wear:complication-list)
  → pick → ComplicationPreferenceStore.setItemForSlot(complicationId, item)
  → OpenHabComplicationService.onComplicationRequest()
    → getItemForSlot() → null? → "Setup" prompt
    → repository.getItemForComplication() + getComplicationConfigs() (cached)
    → build ComplicationData (ComplicationValueFormatter)

Tap → ComplicationTapActivity → control activity / ComplicationDetailActivity
Command sent → ComplicationRefresher.requestUpdate() → requestUpdateAll()
```

### Key Components

| File | Purpose |
|------|---------|
| `OpenHabComplicationService.kt` | The registered data source ("wearOH Item"); builds all four types, setup prompt, error data |
| `ComplicationConfigActivity.kt` / `ComplicationConfigViewModel.kt` | Item picker shown when adding the complication |
| `ComplicationPreferenceStore.kt` | DataStore mapping complication instance ID → item name |
| `ComplicationTapActivity.kt` | Routes a tap to a control or the detail screen |
| `ComplicationDetailActivity.kt` | Fresh value screen |
| `ComplicationValueFormatter.kt` / `QuantityFormatter.kt` | Value formatting and unit conversion |
| `ComplicationRefresher.kt` | Requests updates after commands |
| `WearComplicationConfig.kt` | Parsed slot config (`readOnly`, per-type blocks) |

### Data sources

The watch declares a single data source, "wearOH Item" (`OpenHabComplicationService`), which covers every complication type. The phone's slot numbers only determine ordering and lookup in the document. (Earlier per-slot and per-type services were never declared in the manifest and were removed in 1.10.0.)
