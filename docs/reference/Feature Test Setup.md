---
title: Feature Test Setup
tags: [reference, testing, examples]
source: docs/examples/featuretest/
---
# Feature Test Setup

A ready-made openHAB configuration that exercises every tile and complication feature. Use it as:

- a **capability demo**: one tile with 11 pages and a 10-slot complication list, covering all item types, layouts, actions and edge cases;
- **copy-paste examples** for your own items and slot configs;
- the **manual test bed**: device checks in the handoffs refer to these items (`FT_Setpoint`, `FT_GroupDimmer`, …).

Some rows describe behaviour from fix branches that aren't on `master` yet; they're marked *(after bundle T)* or *(after H26 A/B, bundle C)*. Until those are merged, the same items show the old behaviour, which is what they were built to catch.

Everything uses *phantom* items (no channel links): commands update the state through openHAB's autoupdate, and the sensor-like items are seeded once by a script. No bindings or devices are needed.

## Files

| File | What it is | Read in the vault |
|------|------------|-------------------|
| `featuretest.items` | 37 `FT_*` items in group `gFeatureTest` (38 with the group) | [Items](Feature%20Test%20Files.md#items) |
| `FeatureTestSeed.js` | One-shot JS Scripting rule that posts initial states (see [Seeded states](#seeded-states)) | [Seed script](Feature%20Test%20Files.md#seed-script) |
| `wear-tile-featuretest.json` | 12 UI components for namespace `wear:tile:featuretest`: 11 `wear:tile-page` documents + the `wear:complication-list` | [Tile and complication config](Feature%20Test%20Files.md#tile-and-complication-config) |
| `import-components.sh` | Imports the JSON through the REST API (PUT, or POST for new uids) | [Import script](Feature%20Test%20Files.md#import-script) |

The files are in [`docs/examples/featuretest/`](../examples/featuretest/) in this repo; install and import from there. [Feature Test Files](Feature%20Test%20Files.md) shows their full contents inside the vault.

## Install

1. **Items:** copy `featuretest.items` to `$OPENHAB_CONF/items/`.
2. **Initial states:** with the JS Scripting add-on installed, copy `FeatureTestSeed.js` to `$OPENHAB_CONF/automation/js/`. It runs once when loaded; delete it afterwards, or it re-seeds on every restart.
3. **Tile and complication config:**
   ```bash
   OH_URL=http://openhab.local:8080 OH_TOKEN=<api token> docs/examples/featuretest/import-components.sh
   ```
   This writes to `wear:tile:featuretest`. Pass another namespace as the first argument to import elsewhere, e.g. `wear:tile` to replace the shared default config. The token needs admin rights.
4. **Phone:** in the companion's Connection screen set **User Key** to `featuretest`, then **Sync to Watch**. The watch now loads the `featuretest` namespace (see [Configuration Schema: Multi-User Configuration](Configuration%20Schema.md#multi-user-configuration)).
5. Open the tile designer on the phone to see and edit the same pages.

To go back to your own config, clear the User Key (or set your own) and sync again.

## Tile pages

```
main ─┬─ controls        item types and control screens
      ├─ doubletap       double tap and complement actions
      └─ more ─┬─ secure     credential-gated page, missing item
               └─ layouts ─┬─ l1 … l5   one page per layout 1–5
```

Layouts 6 and 7 are shown by `layouts` (6 buttons) and `main`, `controls`, `doubletap`, `more` (7 buttons).

### main (layout 7)

| Slot | Item | Config | Demonstrates |
|------|------|--------|--------------|
| 1 | `FT_Light1` | toggle, color | Plain switch toggle |
| 2 | `FT_Dimmer1` | auto, value | Dimmer → rotary control |
| 3 | `FT_Color1` | auto, color | Color → color picker |
| 4 | `FT_Shutter1` | auto, value | Rollershutter → shutter control |
| 5 | → `controls` | nav, `aggregateState` | Nav button lit when any item on the target page is active |
| 6 | → `doubletap` | nav | Plain navigation |
| 7 | → `more` | nav, `none` | Nav button without state |

### controls (layout 7)

| Slot | Item | Config | Demonstrates |
|------|------|--------|--------------|
| 1 | `FT_Scene` | auto, value | String with command options → choice picker |
| 2 | `FT_OptSwitch` | toggle, color | Switch with command options: explicit `toggle` bypasses the choice picker |
| 3 | `FT_Setpoint` | auto, value | Number with min 16 / max 32 / step 1 → rotary, one crown detent per step *(after H26 A, bundle C)* |
| 4 | `FT_Temp` | auto, value | `Number:Temperature` with step 0.5 and pattern → rotary, decimal command |
| 5 | `FT_GroupDimmer` | auto, value | `Group:Dimmer:AVG` → rotary; the button follows the group's own state *(after bundle T)* |
| 6 | `FT_AllLights` | toggle, color | `Group:Switch:OR` toggle |
| 7 | `FT_Door` | value | Contact: display only, no tap action |

### doubletap (layout 7)

| Slot | Item | Config | Demonstrates |
|------|------|--------|--------------|
| 1 | `FT_ACPower` | toggle, color; double tap `FT_ACSetpoint`, value | Single tap toggles power, double tap opens the setpoint; ring = power, text = setpoint |
| 2 | `FT_Dimmer2` | complement, auto | Complement + Auto: tap opens rotary, double tap toggles |
| 3 | `FT_Dimmer3` | complement, toggle | Complement + Toggle: tap toggles, double tap opens rotary |
| 4 | `FT_DimmerOpt` | complement, auto | Dimmer **with** command options: tap still opens rotary (tile order) |
| 5 | `FT_Color2` | complement, auto, color | Complement on a Color item |
| 6 | `FT_Shutter2` | complement, auto | Complement on a Rollershutter |
| 7 | `FT_Light2` | toggle; double tap `FT_Scene` command `Party`, confirmation | Double tap sends a fixed command to another item, after Yes/No |

### more (layout 7)

| Slot | Item | Config | Demonstrates |
|------|------|--------|--------------|
| 1 | `FT_Gate` | command `ON`, confirmation; state `FT_GateState`, inverted | Gate pattern: pulse command, ring shows the separate sensor |
| 2 | `FT_Lock` | toggle, confirmation, Material icon | Yes/No before toggling; `material:` icon |
| 3 | `FT_Trigger` | command `run`, value | Fixed command on a String item |
| 4 | `FT_Light1` | toggle, `none` | Same item as main slot 1 with its own label and icon (per-slot resources) |
| 5 | → `layouts` | nav, `aggregateState` | Aggregate nav |
| 6 | → `layouts` | nav, Material icon | Second nav button to the same target (own icon/label) |
| 7 | → `secure` | nav, confirmation | Page behind the device-credential prompt |

### secure (layout 2)

| Slot | Item | Config | Demonstrates |
|------|------|--------|--------------|
| 1 | `FT_Siren` | toggle, confirmation | Yes/No on a protected page |
| 2 | `FT_Missing` | toggle | Item that doesn't exist on the server (404): slot still renders with its label and icon; cold load logs one warning |

### layouts and l1 … l5

`layouts` (layout 6) links to `l1`…`l5`; its slot 6 is `FT_Window` (Contact, value). The layout pages use `FT_Sw1`…`FT_Sw5`:

| Page | Demonstrates |
|------|--------------|
| `l1` | Layout 1, button without label (item label used) |
| `l2` | Layout 2, Iconify icon |
| `l3` | Layout 3 with **4** configured slots: slot 4 "Hidden" stays hidden (phone shows the hidden-slot banner) |
| `l4` | Layout 4: Material icon, state display `none`, `value`, and `invertState` |
| `l5` | Layout 5 |

## Complications

The `complications` document fills all 10 slots:

| Slot | Item | Shows |
|------|------|-------|
| 1 | `FT_Outdoor` | Temperature with per-type patterns (`%.0f°`, `%.1f °C`), ranged −20…40 |
| 2 | `FT_Power` | Unit conversion: state `3200 W`, pattern `%.1f kW` → `3.2 kW`; read-only (tap shows detail) |
| 3 | `FT_Battery` | Escaped percent: `%.1f %%` → `0,8 %` / `0.8 %`; long text with prefix `Ladung %.1f %%` *(after H26 B, bundle C)* |
| 4 | `FT_Light1` | Switch with active/inactive icons (`lightbulb-on` / `lightbulb-outline`) |
| 5 | `FT_Dimmer1` | Dimmer with `%d%%`, ranged 0…100 |
| 6 | `FT_Color1` | Color item (raw HSB unless a pattern is set) |
| 7 | `FT_Shutter1` | Rollershutter position |
| 8 | `FT_Scene` | Command-option label (`Evening Mood`) |
| 9 | `FT_Door` | Contact with open/closed icons |
| 10 | `FT_Lock` | Read-only switch: tap opens the detail screen instead of toggling |

## Seeded states

`FeatureTestSeed.js` posts these once (commands then change them through autoupdate):

| Items | Initial state |
|-------|---------------|
| `FT_Light1`, `FT_Lock`, `FT_ACPower` | `ON` |
| `FT_Light2`, `FT_Siren`, `FT_OptSwitch`, `FT_Gate` | `OFF` |
| `FT_GateState`, `FT_Door` | `CLOSED` |
| `FT_Window` | `OPEN` |
| `FT_Dimmer1` / `2` / `3` / `Opt` | `40` / `60` / `0` / `50` |
| `FT_DimmerG1` / `G2` | `20` / `80` (group average 50) |
| `FT_Color1` / `FT_Color2` | `120,100,60` / `240,80,0` |
| `FT_Shutter1` / `FT_Shutter2` | `30` / `70` |
| `FT_Setpoint` / `FT_ACSetpoint` | `22` / `24` |
| `FT_Temp` / `FT_Outdoor` | `21.5 °C` / `-3.4 °C` |
| `FT_Power` / `FT_Battery` | `3200 W` / `0.8 %` |
| `FT_Scene` / `FT_Trigger` | `Evening` / `idle` |
| `FT_Sw1`…`FT_Sw7` | alternating `ON`, `OFF`, starting with `ON` |

## Example snippets

Item definitions worth copying (full file: [Items](Feature%20Test%20Files.md#items)):

```java
// Range for the rotary control: min/max/step from the state description
Number FT_Setpoint "Setpoint [%.0f]" <heating> { stateDescription=""[min=16, max=32, step=1] }

// UoM: stored in W, shown in kW (tile and complications convert like MainUI)
Number:Power FT_Power "Solar Power [%.1f kW]" <energy> { unit="W", stateDescription=""[min=0, max=10000, readOnly=true] }

// Command options → choice picker on the watch
String FT_Scene "Scene [%s]" <cinema> { commandDescription=""[options="Morning=Morning Light,Evening=Evening Mood,Night=Night Mode,Party=Party Mode"] }

// Group whose own state the tile shows (AVG of members)
Group:Dimmer:AVG FT_GroupDimmer "Group Dimmer [%d %%]" <slider>
```

Slot configs for these patterns are in [Configuration Schema](Configuration%20Schema.md) (gate, double tap, nav examples) and, for every slot above, in the [tile and complication config](Feature%20Test%20Files.md#tile-and-complication-config).
