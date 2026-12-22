---
type: reference
title: Feature Test Files
tags: [reference, testing, examples]
source: docs/examples/featuretest/
---
# Feature Test Files

Full contents of the [Feature Test Setup](Feature%20Test%20Setup.md) files, so they can be read inside the vault. The files themselves are in [`docs/examples/featuretest/`](../examples/featuretest/); use those for installing and importing. This note is generated from them; regenerate it after changing a file.

## Items

`featuretest.items`: 37 `FT_*` items in group `gFeatureTest`. Copy to `$OPENHAB_CONF/items/`.

```java
// ═══════════════════════════════════════════════════════════════
// wearOH feature test items (user key: featuretest)
// Phantom items: no channel links. Commands update the state through
// autoupdate; sensor-like items are seeded once by FeatureTestSeed.js.
// Tile/complication config: UI components namespace wear:tile:featuretest
// ═══════════════════════════════════════════════════════════════

Group   gFeatureTest        "wearOH Feature Test"

// ─── Switches ───
Group:Switch:OR(ON,OFF) FT_AllLights "All Lights [%s]"  <light>   (gFeatureTest)
Switch  FT_Light1           "Light One"                 <light>     (gFeatureTest, FT_AllLights)
Switch  FT_Light2           "Light Two"                 <light>     (gFeatureTest, FT_AllLights)
Switch  FT_Lock             "Front Lock"                <lock>      (gFeatureTest)
Switch  FT_Siren            "Siren"                     <siren>     (gFeatureTest)
Switch  FT_ACPower          "AC Power"                  <climate>   (gFeatureTest)
// Switch with command options: tile action "toggle" must bypass the choice picker
Switch  FT_OptSwitch        "Option Switch"             <switch>    (gFeatureTest)  { commandDescription=""[options="ON=On,OFF=Off"] }
// Command-only gate pattern: command item + separate state sensor (invertState)
Switch  FT_Gate             "Gate Trigger"              <gate>      (gFeatureTest)
Contact FT_GateState        "Gate State [%s]"           <gate>      (gFeatureTest)

// ─── Dimmers ───
Dimmer  FT_Dimmer1          "Dimmer One [%d %%]"        <slider>    (gFeatureTest)
Dimmer  FT_Dimmer2          "Complement Auto [%d %%]"   <slider>    (gFeatureTest)
Dimmer  FT_Dimmer3          "Complement Toggle [%d %%]" <slider>    (gFeatureTest)
// Dimmer with command options: complement + Auto must still open Rotary (R01 F14)
Dimmer  FT_DimmerOpt        "Dimmer Options [%d %%]"    <slider>    (gFeatureTest)  { commandDescription=""[options="0=Off,50=Half,100=Full"] }
Group:Dimmer:AVG FT_GroupDimmer "Group Dimmer [%d %%]"  <slider>    (gFeatureTest)
Dimmer  FT_DimmerG1         "Group Member 1"            <slider>    (gFeatureTest, FT_GroupDimmer)
Dimmer  FT_DimmerG2         "Group Member 2"            <slider>    (gFeatureTest, FT_GroupDimmer)

// ─── Color / Rollershutter ───
Color   FT_Color1           "Color One"                 <colorlight> (gFeatureTest)
Color   FT_Color2           "Complement Color"          <colorlight> (gFeatureTest)
Rollershutter FT_Shutter1   "Blinds One [%d %%]"        <blinds>    (gFeatureTest)
Rollershutter FT_Shutter2   "Complement Blinds [%d %%]" <blinds>    (gFeatureTest)

// ─── Numbers ───
// Range with min/max/step (forum: Xiaomi crown on a 16–32 step 1 setpoint)
Number  FT_Setpoint         "Setpoint [%.0f]"           <heating>   (gFeatureTest)  { stateDescription=""[min=16, max=32, step=1] }
Number  FT_ACSetpoint       "AC Setpoint [%.0f °C]"     <heating>   (gFeatureTest)  { stateDescription=""[min=16, max=30, step=1] }
Number:Temperature FT_Temp  "Room Temp [%.1f °C]"       <temperature> (gFeatureTest) { unit="°C", stateDescription=""[min=15, max=30, step=0.5, pattern="%.1f °C"] }
// Read-only sensors (display / complications)
Number:Temperature FT_Outdoor "Outside [%.1f °C]"       <temperature> (gFeatureTest) { unit="°C" }
// UoM conversion: state stored in W, displayed in kW (forum: 3200 W must show 3.2 kW)
Number:Power FT_Power       "Solar Power [%.1f kW]"     <energy>    (gFeatureTest)  { unit="W", stateDescription=""[min=0, max=10000, readOnly=true] }
// Escaped percent in the pattern (forum: "%%" must render as "%")
Number:Dimensionless FT_Battery "Battery [%.1f %%]"     <battery>   (gFeatureTest)  { unit="%" }

// ─── Strings ───
String  FT_Scene            "Scene [%s]"                <cinema>    (gFeatureTest)  { commandDescription=""[options="Morning=Morning Light,Evening=Evening Mood,Night=Night Mode,Party=Party Mode"] }
String  FT_Trigger          "Trigger [%s]"              <text>      (gFeatureTest)

// ─── Contacts (display only on the tile) ───
Contact FT_Door             "Front Door [%s]"           <door>      (gFeatureTest)
Contact FT_Window           "Window [%s]"               <window>    (gFeatureTest)

// ─── Plain switches for the layout pages ───
Switch  FT_Sw1              "Sw 1"                      <switch>    (gFeatureTest)
Switch  FT_Sw2              "Sw 2"                      <switch>    (gFeatureTest)
Switch  FT_Sw3              "Sw 3"                      <switch>    (gFeatureTest)
Switch  FT_Sw4              "Sw 4"                      <switch>    (gFeatureTest)
Switch  FT_Sw5              "Sw 5"                      <switch>    (gFeatureTest)
Switch  FT_Sw6              "Sw 6"                      <switch>    (gFeatureTest)
Switch  FT_Sw7              "Sw 7"                      <switch>    (gFeatureTest)
```

## Seed script

`FeatureTestSeed.js`: One-shot JS Scripting rule that posts the initial states. Copy to `$OPENHAB_CONF/automation/js/`, delete after it ran.

```javascript
// One-shot seed of initial states for the wearOH feature test items (featuretest.items).
// Runs once when the file is loaded; delete the file afterwards.
const { items, log } = require('openhab');
const logger = log('FeatureTestSeed');

const seed = {
  FT_Light1: 'ON', FT_Light2: 'OFF', FT_Lock: 'ON', FT_Siren: 'OFF', FT_ACPower: 'ON', FT_OptSwitch: 'OFF',
  FT_Gate: 'OFF', FT_GateState: 'CLOSED',
  FT_Dimmer1: '40', FT_Dimmer2: '60', FT_Dimmer3: '0', FT_DimmerOpt: '50', FT_DimmerG1: '20', FT_DimmerG2: '80',
  FT_Color1: '120,100,60', FT_Color2: '240,80,0',
  FT_Shutter1: '30', FT_Shutter2: '70',
  FT_Setpoint: '22', FT_ACSetpoint: '24', FT_Temp: '21.5 °C', FT_Outdoor: '-3.4 °C',
  FT_Power: '3200 W', FT_Battery: '0.8 %',
  FT_Scene: 'Evening', FT_Trigger: 'idle',
  FT_Door: 'CLOSED', FT_Window: 'OPEN',
  FT_Sw1: 'ON', FT_Sw2: 'OFF', FT_Sw3: 'ON', FT_Sw4: 'OFF', FT_Sw5: 'ON', FT_Sw6: 'OFF', FT_Sw7: 'ON'
};

for (const [name, state] of Object.entries(seed)) {
  try {
    items.getItem(name).postUpdate(state);
  } catch (e) {
    logger.warn('Seed failed for {}: {}', name, e);
  }
}
logger.info('Seeded {} featuretest items', Object.keys(seed).length);
```

## Tile and complication config

`wear-tile-featuretest.json`: 12 UI components for namespace `wear:tile:featuretest` (11 `wear:tile-page` + `wear:complication-list`). Import with the script below.

```json
[
  {
    "uid": "main",
    "component": "wear:tile-page",
    "config": {
      "label": "Main",
      "layout": 7.0,
      "configVersion": 1.0,
      "theme": "",
      "pageOrder": "main,controls,doubletap,more,secure,layouts,l1,l2,l3,l4,l5"
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Light1",
            "label": "Light",
            "icon": "light",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Dimmer1",
            "label": "Dimmer",
            "icon": "slider",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 3.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Color1",
            "label": "Color",
            "icon": "colorlight",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 4.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Shutter1",
            "label": "Blinds",
            "icon": "blinds",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 5.0,
            "actionConfirmation": false,
            "aggregateState": true,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:controls",
            "label": "Controls",
            "icon": "iconify:mdi:tune",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 6.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:doubletap",
            "label": "Dbl tap",
            "icon": "iconify:mdi:gesture-double-tap",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 7.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:more",
            "label": "More",
            "icon": "iconify:mdi:dots-horizontal",
            "stateDisplay": "none"
          }
        }
      ]
    }
  },
  {
    "uid": "controls",
    "component": "wear:tile-page",
    "config": {
      "label": "Controls",
      "layout": 7.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Scene",
            "label": "Scene",
            "icon": "iconify:mdi:palette",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_OptSwitch",
            "label": "Opt toggle",
            "icon": "switch",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 3.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Setpoint",
            "label": "Setpoint",
            "icon": "heating",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 4.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Temp",
            "label": "Temp",
            "icon": "temperature",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 5.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_GroupDimmer",
            "label": "Grp dim",
            "icon": "slider",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 6.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_AllLights",
            "label": "All lights",
            "icon": "light",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 7.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Door",
            "label": "Door",
            "icon": "door",
            "stateDisplay": "value"
          }
        }
      ]
    }
  },
  {
    "uid": "doubletap",
    "component": "wear:tile-page",
    "config": {
      "label": "Double tap",
      "layout": 7.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_ACPower",
            "label": "AC",
            "icon": "iconify:mdi:air-conditioner",
            "action": "toggle",
            "stateDisplay": "color",
            "doubleTapItem": "FT_ACSetpoint",
            "doubleTapStateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": true,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Dimmer2",
            "label": "Comp auto",
            "icon": "slider",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 3.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": true,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Dimmer3",
            "label": "Comp tgl",
            "icon": "slider",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 4.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": true,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_DimmerOpt",
            "label": "Comp opt",
            "icon": "slider",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 5.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": true,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Color2",
            "label": "Comp col",
            "icon": "colorlight",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 6.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": true,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Shutter2",
            "label": "Comp shut",
            "icon": "blinds",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 7.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": true,
            "invertState": false,
            "item": "FT_Light2",
            "label": "DT cmd",
            "icon": "light",
            "action": "toggle",
            "stateDisplay": "color",
            "doubleTapItem": "FT_Scene",
            "doubleTapAction": "command",
            "doubleTapCommand": "Party",
            "doubleTapStateDisplay": "value"
          }
        }
      ]
    }
  },
  {
    "uid": "more",
    "component": "wear:tile-page",
    "config": {
      "label": "More",
      "layout": 7.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": true,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": true,
            "item": "FT_Gate",
            "label": "Gate",
            "icon": "iconify:mdi:gate",
            "action": "command",
            "actionCommand": "ON",
            "stateItem": "FT_GateState",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": true,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Lock",
            "label": "Lock",
            "icon": "material:lock",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 3.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Trigger",
            "label": "Run",
            "icon": "iconify:mdi:play",
            "action": "command",
            "actionCommand": "run",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 4.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Light1",
            "label": "Light 2nd",
            "icon": "iconify:mdi:lightbulb-outline",
            "action": "toggle",
            "stateDisplay": "none"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 5.0,
            "actionConfirmation": false,
            "aggregateState": true,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:layouts",
            "label": "Layouts",
            "icon": "iconify:mdi:view-grid",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 6.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:layouts",
            "label": "Same tgt",
            "icon": "material:apps",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 7.0,
            "actionConfirmation": true,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:secure",
            "label": "Secure",
            "icon": "iconify:mdi:shield-lock",
            "stateDisplay": "color"
          }
        }
      ]
    }
  },
  {
    "uid": "secure",
    "component": "wear:tile-page",
    "config": {
      "label": "Secure",
      "layout": 2.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": true,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Siren",
            "label": "Siren",
            "icon": "siren",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Missing",
            "label": "Missing",
            "icon": "iconify:mdi:help-circle",
            "action": "toggle",
            "stateDisplay": "color"
          }
        }
      ]
    }
  },
  {
    "uid": "layouts",
    "component": "wear:tile-page",
    "config": {
      "label": "Layouts",
      "layout": 6.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:l1",
            "label": "L1",
            "icon": "iconify:mdi:numeric-1-box",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:l2",
            "label": "L2",
            "icon": "iconify:mdi:numeric-2-box",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 3.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:l3",
            "label": "L3",
            "icon": "iconify:mdi:numeric-3-box",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 4.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:l4",
            "label": "L4",
            "icon": "iconify:mdi:numeric-4-box",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 5.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "action": "page:l5",
            "label": "L5",
            "icon": "iconify:mdi:numeric-5-box",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 6.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Window",
            "label": "Window",
            "icon": "window",
            "stateDisplay": "value"
          }
        }
      ]
    }
  },
  {
    "uid": "l1",
    "component": "wear:tile-page",
    "config": {
      "label": "Layout 1",
      "layout": 1.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw1",
            "action": "toggle",
            "stateDisplay": "color"
          }
        }
      ]
    }
  },
  {
    "uid": "l2",
    "component": "wear:tile-page",
    "config": {
      "label": "Layout 2",
      "layout": 2.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw1",
            "label": "",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw2",
            "label": "Iconify",
            "icon": "iconify:mdi:lamp",
            "action": "toggle",
            "stateDisplay": "color"
          }
        }
      ]
    }
  },
  {
    "uid": "l3",
    "component": "wear:tile-page",
    "config": {
      "label": "Layout 3",
      "layout": 3.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw1",
            "label": "S1",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw2",
            "label": "S2",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 3.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw3",
            "label": "S3",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 4.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw4",
            "label": "Hidden",
            "action": "toggle",
            "stateDisplay": "color"
          }
        }
      ]
    }
  },
  {
    "uid": "l4",
    "component": "wear:tile-page",
    "config": {
      "label": "Layout 4",
      "layout": 4.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw1",
            "label": "Material",
            "icon": "material:lightbulb",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw2",
            "label": "None",
            "action": "toggle",
            "stateDisplay": "none"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 3.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw3",
            "label": "Value",
            "action": "toggle",
            "stateDisplay": "value"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 4.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": true,
            "item": "FT_Sw4",
            "label": "Inverted",
            "action": "toggle",
            "stateDisplay": "color"
          }
        }
      ]
    }
  },
  {
    "uid": "l5",
    "component": "wear:tile-page",
    "config": {
      "label": "Layout 5",
      "layout": 5.0,
      "configVersion": 0.0
    },
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 1.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw1",
            "label": "S1",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 2.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw2",
            "label": "S2",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 3.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw3",
            "label": "S3",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 4.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw4",
            "label": "S4",
            "action": "toggle",
            "stateDisplay": "color"
          }
        },
        {
          "component": "wear:tile-slot",
          "config": {
            "position": 5.0,
            "actionConfirmation": false,
            "aggregateState": false,
            "complementAction": false,
            "doubleTapConfirmation": false,
            "invertState": false,
            "item": "FT_Sw5",
            "label": "S5",
            "action": "toggle",
            "stateDisplay": "color"
          }
        }
      ]
    }
  },
  {
    "uid": "complications",
    "component": "wear:complication-list",
    "config": {},
    "tags": [],
    "props": {
      "parameters": [],
      "parameterGroups": []
    },
    "slots": {
      "default": [
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 1.0,
            "item": "FT_Outdoor",
            "label": "Outside",
            "icon": "iconify:mdi:thermometer",
            "shortText": {
              "title": "Out",
              "text": "%.0f°"
            },
            "longText": {
              "title": "Outside",
              "text": "%.1f °C"
            },
            "rangedValue": {
              "title": "Out",
              "text": "%.0f",
              "min": -20.0,
              "max": 40.0
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:thermometer"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "RANGED_VALUE",
              "MONOCHROMATIC_IMAGE"
            ]
          }
        },
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 2.0,
            "item": "FT_Power",
            "label": "Solar",
            "icon": "iconify:mdi:solar-power",
            "shortText": {
              "title": "Sol",
              "text": "%.1fkW"
            },
            "longText": {
              "title": "Solar",
              "text": "%.1f kW"
            },
            "rangedValue": {
              "title": "Sol",
              "text": "%.1f kW",
              "min": 0.0,
              "max": 10000.0
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:solar-power"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "RANGED_VALUE",
              "MONOCHROMATIC_IMAGE"
            ],
            "readOnly": true
          }
        },
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 3.0,
            "item": "FT_Battery",
            "label": "Battery",
            "icon": "iconify:mdi:battery",
            "shortText": {
              "title": "Bat",
              "text": "%.1f %%"
            },
            "longText": {
              "title": "Battery",
              "text": "Ladung %.1f %%"
            },
            "rangedValue": {
              "title": "Bat",
              "text": "%.0f",
              "min": 0.0,
              "max": 100.0
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:battery"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "RANGED_VALUE",
              "MONOCHROMATIC_IMAGE"
            ]
          }
        },
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 4.0,
            "item": "FT_Light1",
            "label": "Light",
            "icon": "iconify:mdi:lightbulb",
            "shortText": {
              "title": "Light",
              "text": ""
            },
            "longText": {
              "title": "Light One",
              "text": ""
            },
            "rangedValue": {
              "title": "",
              "text": ""
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:lightbulb",
              "activeIcon": "iconify:mdi:lightbulb-on",
              "inactiveIcon": "iconify:mdi:lightbulb-outline"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "MONOCHROMATIC_IMAGE"
            ]
          }
        },
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 5.0,
            "item": "FT_Dimmer1",
            "label": "Dimmer",
            "icon": "iconify:mdi:brightness-6",
            "shortText": {
              "title": "Dim",
              "text": "%d%%"
            },
            "longText": {
              "title": "Dimmer",
              "text": "%d %%"
            },
            "rangedValue": {
              "title": "Dim",
              "text": "%d",
              "min": 0.0,
              "max": 100.0
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:brightness-6"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "RANGED_VALUE",
              "MONOCHROMATIC_IMAGE"
            ]
          }
        },
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 6.0,
            "item": "FT_Color1",
            "label": "Color",
            "icon": "iconify:mdi:palette",
            "shortText": {
              "title": "Col",
              "text": ""
            },
            "longText": {
              "title": "Color",
              "text": ""
            },
            "rangedValue": {
              "title": "",
              "text": ""
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:palette"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "MONOCHROMATIC_IMAGE"
            ]
          }
        },
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 7.0,
            "item": "FT_Shutter1",
            "label": "Blinds",
            "icon": "iconify:mdi:blinds",
            "shortText": {
              "title": "Blind",
              "text": "%d%%"
            },
            "longText": {
              "title": "Blinds",
              "text": "%d %%"
            },
            "rangedValue": {
              "title": "Bl",
              "text": "%d",
              "min": 0.0,
              "max": 100.0
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:blinds"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "RANGED_VALUE",
              "MONOCHROMATIC_IMAGE"
            ]
          }
        },
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 8.0,
            "item": "FT_Scene",
            "label": "Scene",
            "icon": "iconify:mdi:palette-swatch",
            "shortText": {
              "title": "Scene",
              "text": ""
            },
            "longText": {
              "title": "Scene",
              "text": ""
            },
            "rangedValue": {
              "title": "",
              "text": ""
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:palette-swatch"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "MONOCHROMATIC_IMAGE"
            ]
          }
        },
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 9.0,
            "item": "FT_Door",
            "label": "Door",
            "icon": "iconify:mdi:door",
            "shortText": {
              "title": "Door",
              "text": ""
            },
            "longText": {
              "title": "Front Door",
              "text": ""
            },
            "rangedValue": {
              "title": "",
              "text": ""
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:door",
              "activeIcon": "iconify:mdi:door-open",
              "inactiveIcon": "iconify:mdi:door-closed"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "MONOCHROMATIC_IMAGE"
            ]
          }
        },
        {
          "component": "wear:complication-slot",
          "config": {
            "slotNumber": 10.0,
            "item": "FT_Lock",
            "label": "Lock RO",
            "icon": "iconify:mdi:lock",
            "shortText": {
              "title": "Lock",
              "text": ""
            },
            "longText": {
              "title": "Front Lock",
              "text": ""
            },
            "rangedValue": {
              "title": "",
              "text": ""
            },
            "monochromaticImage": {
              "monochromaticImage": "iconify:mdi:lock",
              "activeIcon": "iconify:mdi:lock",
              "inactiveIcon": "iconify:mdi:lock-open"
            },
            "supportedTypes": [
              "SHORT_TEXT",
              "LONG_TEXT",
              "MONOCHROMATIC_IMAGE"
            ],
            "readOnly": true
          }
        }
      ]
    }
  }
]
```

## Import script

`import-components.sh`: Imports the JSON through the REST API (PUT, POST for new uids).

```bash
#!/usr/bin/env bash
# Import the wearOH feature-test tile pages and complications into an openHAB server.
#
# Usage:
#   OH_URL=http://openhab.local:8080 OH_TOKEN=<api token> ./import-components.sh [namespace]
#
# namespace defaults to wear:tile:featuretest (phone User Key "featuretest").
# Existing components with the same uid are replaced (PUT); new ones are created (POST).
# Needs curl and python3. The token needs admin rights (Settings → API Security).
set -euo pipefail

NS="${1:-wear:tile:featuretest}"
: "${OH_URL:?set OH_URL, e.g. http://openhab.local:8080}"
: "${OH_TOKEN:?set OH_TOKEN to an openHAB API token}"
DIR="$(cd "$(dirname "$0")" && pwd)"
BASE="${OH_URL%/}/rest/ui/components/${NS}"
AUTH="Authorization: Bearer ${OH_TOKEN}"

python3 - "$DIR/wear-tile-featuretest.json" <<'EOF' | while IFS=$'\t' read -r uid file; do
import json, sys, tempfile
for comp in json.load(open(sys.argv[1])):
    f = tempfile.NamedTemporaryFile("w", suffix=".json", delete=False)
    json.dump(comp, f)
    f.close()
    print(f"{comp['uid']}\t{f.name}")
EOF
    code=$(curl -s -o /dev/null -w '%{http_code}' -X PUT -H "$AUTH" -H 'Content-Type: application/json' \
        --data-binary @"$file" "$BASE/$uid")
    if [ "$code" = "404" ]; then
        code=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H "$AUTH" -H 'Content-Type: application/json' \
            --data-binary @"$file" "$BASE")
    fi
    rm -f "$file"
    echo "$uid: HTTP $code"
done
```
