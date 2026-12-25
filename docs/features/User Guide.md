---
type: feature
title: User Guide
tags: [guide, user]
depends_on:
  - "reference/Feature Test Setup.md"
---
# User Guide

How to set up wearOH from Google Play and build a tile and complications for your own openHAB items. The recipes follow the [feature-test config](../reference/Feature%20Test%20Setup.md): every recipe names the page and slot where you can try it, and the full slot JSON is in [Feature Test Files](../reference/Feature%20Test%20Files.md#tile-and-complication-config).

## What you need

- An openHAB server (5.x recommended), reachable at home and, if you want remote access, through [myopenHAB](https://myopenhab.org) or your own public URL.
- A Wear OS 5+ watch (Android 14) and an Android 11+ phone paired with it.
- An openHAB API token (Settings → API Security → create token). openHAB 5 turns Basic Auth for the REST API off by default, so the phone app uses the token to edit your tile.

Optional: a microphone-equipped watch and an openHAB Human Language Interpreter for [voice commands](#voice-commands), and the MobileAudio binding for [notifications](#notifications).

## Getting started

### 1. Install both apps

Install **wearOH** from Google Play on the phone and on the watch. Phone and watch versions must match; the phone shows a banner when the watch app needs an update. If the watch app is missing, the phone's home screen says "wearOH not installed on {watch}" and offers **Open Play Store on watch**.

### 2. Connect to your server

Open the phone app → **Connection**.

| Section | What to enter |
|---------|---------------|
| User Key | Leave empty, unless several people share one server ([recipe](#several-users-on-one-server)). |
| Watch Device Name | A name like `Joe's Watch`. Used by notifications and the settings backup. |
| Main Server | The address the watch uses everywhere. Pre-filled with `https://myopenhab.org`; enter your myopenHAB e-mail and password, or your own URL and credentials. |
| Config Server | Your local openHAB URL (e.g. `http://192.168.1.10:8080`) with **API Token**. The phone writes your tile config here. myopenHAB can't be used for this, because the cloud relay doesn't allow writes. |
| Allow watch to use this server | Turn on so the watch uses the local server at home. Faster, and works without NAT loopback. |
| Google Cloud TTS API Key | Optional, for Google voices ([Voice Commands](Voice%20Commands.md#google-cloud-tts-setup)). |

To switch automatically between home and away, set the cloud (or your public URL) as Main Server and your local address as Config Server with **Allow watch to use this server**. The watch then uses the local server at home and the Main Server elsewhere. With only a local Main Server there is nothing to switch to.

Tap **Test Connection** for each server, then **Save & Sync**. The credentials are stored encrypted on the phone and sent to the watch; you never type them on the watch.

### 3. Add the tile

On the watch, open the tiles list, press and hold a tile, tap **+** and pick **wearOH Items** (the exact steps depend on the watch). The tile starts with an empty **Main** page until you design one.

### 4. Design the tile

<p><img src="../attachments/featuretest/phone_home.png" width="220" alt="Phone home screen"> <img src="../attachments/featuretest/phone_designer.png" width="220" alt="Tile designer"></p>

Phone app → **Content Design** → **Tile**. Tap an empty button in the watch preview, pick an item, adjust the slot sheet. Every change is saved on the server at once; there is no Save button.

The watch doesn't watch for config changes. When you're done, tap **Sync to Watch** on the home screen (it says "Watch config out of sync" until you do), or **Reload Items** in the watch app.

### 5. Pick a theme

<p><img src="../attachments/featuretest/theme_picker.png" width="200" alt="Theme picker, Blue selected"></p>

Amber, Blue, Green, Purple or Red. Change it on the watch (press and hold the tile → pencil, then turn the crown), in the watch app's Settings → Theme, or on the phone in **Watch Settings** → Theme. The theme row in the tile designer only recolours the preview.

### Language

wearOH follows the system language of the watch and shows English where a language has no translation. To pick another one, open the watch app's Settings → Language and choose "Device language", English or one of 40 translations. A chosen language is shared with the phone app, so changing it on either device changes both. "Device language" is the exception: each device then follows its own language, so a German watch and a Hungarian phone show German and Hungarian. After an update the setting is "Device language", so wearOH switches to the system language if it is translated; choose English to keep English. On the phone, tap Language on the Home screen. It works at any time, also without a watch and before setup. On Android 13 and later the phone's system "App languages" screen works too.

The translations are machine-made and not reviewed. Languages: Afrikaans, Bulgarian, Catalan, Chinese (Simplified and Traditional), Croatian, Czech, Danish, Dutch, Estonian, Finnish, French, German, Greek, Hindi, Hungarian, Icelandic, Indonesian, Italian, Japanese, Korean, Latvian, Lithuanian, Luxembourgish, Norwegian Bokmål, Polish, Portuguese (Portugal and Brazil), Romanian, Russian, Serbian, Slovak, Slovenian, Spanish, Swedish, Tagalog, Thai, Turkish, Ukrainian and Vietnamese.

## Reading the tile

<p><img src="../attachments/featuretest/tile_main.png" width="240" alt="Main page of the feature-test tile"></p>

- **Layout:** each page has 1 to 7 buttons. On the main page a mic button sits at the bottom when voice commands are on; sub-pages show a back button there instead.
- **Ring and text:** each button shows its state in one of three ways, set by **State Display**:
  - **Color**: the ring and icon light up when the item is active (`ON`, `OPEN`, a number above 0).
  - **Value**: the state as text below the icon (formatted from the item's pattern, cut to 6 characters).
  - **None**: icon only.
- **Status dot** next to the logo: green = live connection to openHAB, red = not live, blinking = a request is running. A red dot doesn't block taps: a command is sent as soon as the watch has a network.
- **After a while away**, the tile shows the last known states dimmed, refreshes in the background, and you can tap right away.

## Tap behaviour in one table

With **Action** on **Auto**, the item type decides what a tap does:

| Item | Tap |
|------|-----|
| Switch, Group | Toggle |
| Dimmer, Group:Dimmer, Number with min/max | Rotary control (crown) |
| Color | Color picker |
| Rollershutter | Shutter control |
| Item with command options | Choice picker |
| Contact | Nothing (display only) |

**Toggle** forces a toggle (skips rotary and choice picker, but not the color or shutter screens). **Fixed Command** sends one command. **Navigate to Page** switches page. **Confirmation** adds a confirmation question (✕ / ✓) before the action. Full routing rules: [Configuration Schema](../reference/Configuration%20Schema.md#tap-action-routing-watch-side).

## Tile recipes

Each recipe lists the slot settings as the phone's slot sheet names them. *Try it* points at the feature-test page and slot.

### Light switch

Turn a light on and off with one tap; the ring shows whether it's on.

- Item: a `Switch`. Action **Toggle**, State Display **Color**.
- *Try it:* `main` slot 1 (`FT_Light1`).

### Brightness, color and blinds

Tap to open a full-screen control.

<p><img src="../attachments/featuretest/ctl_rotary.png" width="200" alt="Rotary control"> <img src="../attachments/featuretest/ctl_color.png" width="200" alt="Color picker"> <img src="../attachments/featuretest/ctl_shutter.png" width="200" alt="Shutter control"></p>

- **Dimmer** (`main` slot 2, `FT_Dimmer1`): Action **Auto**, State Display **Value** (shows `40%`). Opens the rotary control; turn the crown or bezel.
- **Color** (`main` slot 3, `FT_Color1`): Action **Auto**, State Display **Color**. Opens the color picker.
- **Rollershutter** (`main` slot 4, `FT_Shutter1`): Action **Auto**, State Display **Value**. Opens the shutter control.

### Thermostat setpoint

A number with limits becomes a crown control, one step per crown click.

<p><img src="../attachments/featuretest/tile_controls.png" width="200" alt="Controls page"> <img src="../attachments/featuretest/ctl_setpoint.png" width="200" alt="Setpoint rotary control"></p>

```java
Number FT_Setpoint "Setpoint [%.0f]" <heating> { stateDescription=""[min=16, max=32, step=1] }
Number:Temperature FT_Temp "Room Temp [%.1f °C]" <temperature> { unit="°C", stateDescription=""[min=15, max=30, step=0.5, pattern="%.1f °C"] }
```

- Action **Auto**, State Display **Value**. The item needs `min` and `max` and must not be read-only; `step` sets the crown step.
- Decimal steps (`0.5`) are sent correctly on watches set to a comma-decimal language such as German.
- *Try it:* `controls` slot 3 (`FT_Setpoint`) and slot 4 (`FT_Temp`).

### Choice picker (command options)

An item with command options opens a list to pick from; picking an entry sends its value as the command. Use it for scenes, modes or any fixed set of values.

<p><img src="../attachments/featuretest/ctl_choice.png" width="200" alt="Choice picker"></p>

```java
String FT_Scene "Scene [%s]" <cinema> { commandDescription=""[options="Morning=Morning Light,Evening=Evening Mood,Night=Night Mode,Party=Party Mode"] }
```

- Action **Auto**, State Display **Value**.
- wearOH reads the **item's** command options (metadata `commandDescription`), not a sitemap. A sitemap `Selection` with `mappings=[...]` is not visible to the watch: put the same values on the item instead. For example, a sitemap line `Selection item=WB_ChargeModeSet mappings=[1="Lock", 2="Power", 3="Solar Pure", 4="Solar Plus"]` becomes:

  ```java
  Number WB_ChargeModeSet { commandDescription=""[options="1=Lock,2=Power,3=Solar Pure,4=Solar Plus"] }
  ```

  In Main UI: open the item → **Add Metadata** → **Command Options**, and enter one `value=Label` per line. Tapping the tile button then lists Lock, Power, Solar Pure and Solar Plus and sends `1` to `4`.
- A number item that also has `min` and `max` in its state description opens the rotary control instead; remove `min` and `max` to get the picker.
- State options alone (`stateDescription` `options`) do not open the picker: the tile, the double tap and complications all look for command options.
- A `Switch` that has command options (e.g. `ON=On,OFF=Off`) would also open the picker. Set Action **Toggle** to toggle it directly.
- *Try it:* `controls` slot 1 (`FT_Scene`), slot 2 (`FT_OptSwitch`, toggle).

### Groups

Control a whole group from one button; the button follows the group's own state.

```java
Group:Switch:OR(ON,OFF) FT_AllLights "All Lights [%s]" <light>
Group:Dimmer:AVG FT_GroupDimmer "Group Dimmer [%d %%]" <slider>
```

- `Group:Switch:OR` with Action **Toggle**, State Display **Color**: lit when any light is on, a tap switches them all.
- `Group:Dimmer:AVG` with Action **Auto**, State Display **Value**: shows the average and opens the rotary control. It updates when a member changes.
- *Try it:* `controls` slot 6 (`FT_AllLights`), slot 5 (`FT_GroupDimmer`).

### Door and window sensors

A `Contact` is display only; taps do nothing.

- State Display **Value** shows `OPEN`/`CLOSED`; **Color** lights the ring while open.
- *Try it:* `controls` slot 7 (`FT_Door`), `layouts` slot 6 (`FT_Window`).

### Gate opener with feedback

The gate takes a pulse command, a separate sensor tells whether it's open, and you don't want to open it by accident.

<p><img src="../attachments/featuretest/tile_more.png" width="200" alt="More page"> <img src="../attachments/featuretest/ctl_confirm.png" width="200" alt="Confirmation dialog"></p>

| Setting | Value |
|---------|-------|
| Item | `FT_Gate` (the trigger) |
| Action | **Fixed Command**, command `ON` |
| Confirmation | on (✕ / ✓ before sending) |
| Advanced → State Item | `FT_GateState` (the contact) |
| Advanced → Invert State | on if your sensor reports the opposite of what the ring should show |
| State Display | **Color** |

<p><img src="../attachments/featuretest/phone_gate.png" width="220" alt="Gate slot: appearance and action"> <img src="../attachments/featuretest/phone_gate_advanced.png" width="220" alt="Gate slot: advanced"></p>

Use **Action Item** in the same way when the button should show one item but send commands to another.

- *Try it:* `more` slot 1.

### Confirm before toggling

For a lock, siren or anything you don't want to hit by accident: Action **Toggle**, **Confirmation** on. The watch asks for confirmation (✕ / ✓) first.

- *Try it:* `more` slot 2 (`FT_Lock`, also shows a `material:lock` icon), `secure` slot 1 (`FT_Siren`).

### Send a fixed command

Run a scene or trigger a rule with a fixed value: Action **Fixed Command**, command e.g. `run`. Works on any item type that accepts the command.

- *Try it:* `more` slot 3 (`FT_Trigger`, a `String`).

### Same item on two buttons

An item can sit on several buttons, each with its own label, icon and state display.

- *Try it:* `more` slot 4 is `FT_Light1` again, labelled "Light 2nd" with State Display **None**.

### Two items on one button

Toggle the AC with a tap; double tap opens its setpoint. The ring shows the power, the text shows the setpoint.

<p><img src="../attachments/featuretest/tile_doubletap.png" width="240" alt="Double tap page"></p>

| Setting | Value |
|---------|-------|
| Item | `FT_ACPower`, Action **Toggle**, State Display **Color** |
| Double Tap → Double Tap Item | `FT_ACSetpoint` |
| Double Tap → Action | **Auto** (a setpoint with min/max opens the rotary control) |
| Double Tap → State Display | **Value** |

<p><img src="../attachments/featuretest/phone_ac.png" width="220" alt="AC slot: appearance and action"> <img src="../attachments/featuretest/phone_ac_doubletap.png" width="220" alt="AC slot: double tap"></p>

The double tap must come within 350 ms. Buttons with a double tap react to a single tap only after that window.

- *Try it:* `doubletap` slot 1.

### Tap and double tap on one dimmer

**Complement Action** gives Dimmer, Color and Rollershutter buttons both actions without a second item:

| Action | Complement choice | Single tap | Double tap |
|--------|-------------------|------------|------------|
| Auto | "Double-tap toggles ON/OFF" | Opens the control | Toggles |
| Toggle | "Double-tap opens control" | Toggles | Opens the control |

A rollershutter "toggle" moves it `UP` from 50% or more, `DOWN` below.

- *Try it:* `doubletap` slot 2 (Auto), slot 3 (Toggle), slot 4 (dimmer with command options: still opens the rotary control), slot 5 (Color), slot 6 (Rollershutter).

### Double tap sends a command

A tap toggles a light, a double tap starts the party scene after a ✕ / ✓ confirmation.

- Item `FT_Light2`, Action **Toggle**.
- Double Tap Item `FT_Scene`, Action **Fixed Command** `Party`, Confirmation on, State Display **Value** (the button text shows the scene).
- *Try it:* `doubletap` slot 7.

### Pages and navigation

Group buttons by room or topic on sub-pages.

<p><img src="../attachments/featuretest/tile_layouts.png" width="240" alt="Layouts page with navigation buttons"></p>

1. In the designer tap **+** to add a page (label up to 14 characters).
2. On the main page, pick an empty button → **Navigate** tab → the new page.
3. **Aggregate State** ("Active if any target page item is on") lights the button when anything on the target page is active. Set State Display **None** or turn it off for a plain button.

Back always returns to the main page, and the tile returns to main when you leave it. You can link from one sub-page to another, and several buttons can point to the same page.

- *Try it:* `main` slots 5–7 (aggregate, plain, no state), `more` slots 5–6 (two buttons to `layouts`).

### PIN-protected page

<p><img src="../attachments/featuretest/tile_secure.png" width="200" alt="Secure page after unlocking"></p>

Put the alarm or door locks behind the watch's screen lock: on the navigation button turn **Confirmation** on. The watch asks for its PIN, pattern or biometric before switching page. A watch without a screen lock opens the page directly.

- *Try it:* `more` slot 7 → `secure`.

### Layouts, labels and icons

<p><img src="../attachments/featuretest/tile_l1.png" width="140" alt="Layout 1"> <img src="../attachments/featuretest/tile_l2.png" width="140" alt="Layout 2"> <img src="../attachments/featuretest/tile_l3.png" width="140" alt="Layout 3"> <img src="../attachments/featuretest/tile_l4.png" width="140" alt="Layout 4"> <img src="../attachments/featuretest/tile_l5.png" width="140" alt="Layout 5"></p>

- **Layout** (chips 1–7) sets how many buttons a page has. Lowering it keeps the extra buttons on the server but hides them; the designer shows "N button(s) hidden by the current layout".
- **Label** empty → the item's label is used. **Show label** off → no label, and the icon grows into the space.
- **Icon** from three sources: openHAB icons (`light`), MDI via Iconify (`iconify:mdi:lamp`), Material Symbols (`material:lightbulb`, also `-rounded` and `-sharp` styles). See [Icons](../reference/Icons.md).
- **Invert State** flips active/inactive, e.g. to light the ring while a switch is off.
- *Try it:* `layouts` → `l1` (one button, no label), `l2` (Iconify), `l3` (a 4th button hidden by layout 3), `l4` (Material icon, State Display None / Value, inverted), `l5`.

### An item that no longer exists

A renamed or deleted item still shows its button with the configured label and icon, so the layout doesn't break. Fix or remove it in the designer.

- *Try it:* `secure` slot 2 (`FT_Missing`).

## Complication recipes

Configure up to 10 items in the phone app → **Content Design** → **Complications**, then **Sync to Watch**. On the watch: press and hold the watch face → Customize/Edit → tap a complication slot → **wearOH Item** → pick the item. Each complication on the face keeps its own item.

<p><img src="../attachments/featuretest/phone_complications.png" width="220" alt="Complication editor"></p>

<p><img src="../attachments/featuretest/watchface_complications.png" width="340" alt="Door, Scene and Light complications on a watch face"></p>

The watch face decides which type it asks for. Set a pattern for each type you use:

| Type | Fields |
|------|--------|
| Short text | title and pattern, 7 characters each |
| Long text | title and pattern, no limit |
| Ranged value (arc) | title, pattern, min, max (numbers, dimmers, colors) |
| Icon | default icon, plus optional active and inactive icons |

Patterns use Java format syntax as in openHAB: `%.1f`, `%d`, `%s`. Write `%%` for a literal `%`.

### Outdoor temperature

- `FT_Outdoor` (`Number:Temperature`): short `%.0f°` → `-3°`, long `%.1f °C`, ranged −20…40.
- A plain sensor without min/max opens a detail screen on tap.
- *Try it:* complication 1.

### Units and percent

<p><img src="../attachments/featuretest/phone_battery.png" width="220" alt="Battery complication: short text"> <img src="../attachments/featuretest/phone_battery_patterns.png" width="220" alt="Battery complication: long text and ranged value"></p>

- **Unit conversion:** `FT_Power` stores `3200 W`; pattern `%.1f kW` shows `3.2 kW`, converted like MainUI. *Try it:* complication 2.
- **Percent:** `FT_Battery` with `%.1f %%` shows `0.8 %` (`0,8 %` on a German watch); long text `Ladung %.1f %%` adds a prefix. *Try it:* complication 3.
- **Dimmer:** `%d%%`, ranged 0…100. *Try it:* complication 5.

### Status icons

Show an icon that changes with the state, using the icon type:

| Item | Active icon | Inactive icon |
|------|-------------|---------------|
| `FT_Light1` (Switch) | `iconify:mdi:lightbulb-on` | `iconify:mdi:lightbulb-outline` |
| `FT_Door` (Contact) | `iconify:mdi:door-open` | `iconify:mdi:door-closed` |

*Try it:* complications 4 and 9.

### Control from the watch face

Tapping a complication opens the same controls as the tile: Switch → toggle screen, Dimmer → rotary, Color → color picker, Rollershutter → shutter control, command options → choice picker (the face shows the option label, e.g. `Evening Mood`). Turn **Read-only** on to show a detail screen instead, e.g. for a lock you only want to see.

- *Try it:* complications 4–8 (controls), 10 (`FT_Lock`, read-only), 2 (read-only power).

## Several users on one server

Each person sets their own **User Key** (e.g. `joe`, `anna`; lowercase letters, digits, `_`, `-`) in Connection, then **Save & Sync**. Each key gets its own tile pages and complications on the server (`wear:tile:joe`). Leave it empty to use the shared config. The feature test lives under the key `featuretest`. Details: [Configuration Schema](../reference/Configuration%20Schema.md#multi-user-configuration).

## Voice commands

Tap the mic on the tile's main page and speak, e.g. "turn on the kitchen light". The text goes to openHAB's default Human Language Interpreter (Settings → Voice), so items need clear labels or semantic tags. Read-aloud of the answer is off by default; turn it on in Watch Settings → Voice. To start wearOH with the watch's assistant gesture, see [Voice Assistant Setup](Voice%20Assistant%20Setup.md) (needs a one-time ADB command). Full details: [Voice Commands](Voice%20Commands.md).

## Notifications

With the MobileAudio binding the watch receives push notifications from openHAB rules and can speak text or play audio. The Notifications section in Watch Settings appears once the phone detects the binding. Setup and rule examples: [Notifications](Notifications.md).

## Try everything: the feature-test config

The [Feature Test Setup](../reference/Feature%20Test%20Setup.md) installs 37 phantom items (no devices needed), seeds their states, and imports 11 tile pages and 10 complications under the User Key `featuretest`. Set that key on the phone, sync, and every recipe above is on your watch. Clear the key and sync again to return to your own config.

## Troubleshooting

| Problem | What to check |
|---------|---------------|
| Tile changes don't appear on the watch | Tap **Sync to Watch** on the phone or **Reload Items** on the watch. The watch only reloads config on request. |
| "Local server not configured — required for tile designer" | Set a Config Server URL with an API token and test it. |
| "Write access denied" on Config Server test | Use an API token, or enable Basic Auth in openHAB Settings → API Security. |
| Status dot stays red | Normal a few seconds after you stop using the tile: Wear OS cuts the app's network to save battery. Taps still work. If it's red while you use the tile, check the server URL and that the watch has Wi-Fi, LTE or the phone connection. |
| Icons dimmed after opening the tile | The states are refreshing; the icons light up once they arrive. |
| An icon doesn't show | Check the name in the icon picker. MDI and Material icons need internet on the watch the first time; openHAB icons come from your server. |
| Button shows its label but nothing happens | Contacts are display only. Otherwise check that the item exists (see [missing item](#an-item-that-no-longer-exists)). |
| Complication shows `Auth err`, `Not found`, `Timeout` or `No conn` | Credentials wrong (sync again), item renamed, or server unreachable. |
| Complication says "No items configured for complications" | Add items in the phone's Complications editor, then sync. |
| Notifications section missing or disabled | The MobileAudio binding isn't set up yet. See [Notifications](Notifications.md#prerequisites). |
| Something else | Watch Settings → Misc → **Debug Mode**, reproduce, then share the phone's **Debug Log** (Export). Turn debug mode off afterwards, it costs battery. |
