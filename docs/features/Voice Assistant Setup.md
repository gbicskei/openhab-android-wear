---
type: feature
title: Voice Assistant Setup
tags: [feature, setup]
migrated-from: docs/voice-assistant-setup.md
---
# Voice Assistant Setup

wearOH can be the default voice assistant on the watch. Long-press the Home (power) button to start a voice command that is sent to the openHAB voice interpreter.

## How It Works

The app declares a `VoiceInteractionService` (`OpenHabVoiceInteractionService`, metadata in `res/xml/voice_interaction_service.xml`) with `supportsAssist` and `supportsLaunchVoiceAssistFromKeyguard` enabled.

When the assistant is triggered:

1. The system starts an `OpenHabVoiceInteractionSession`
2. `onShow()` launches `VoiceCommandActivity` (new task) and finishes the session
3. `VoiceCommandActivity` listens, sends the text to `POST /rest/voice/interpreters`, shows the response and optionally reads it aloud

`VoiceCommandActivity` also handles `android.intent.action.ASSIST` directly. See [Voice Commands](Voice%20Commands.md) for the full flow and settings.

## Setup (One-Time)

Registration needs `WRITE_SECURE_SETTINGS`, which only ADB can grant.

### Prerequisites

- wearOH installed on the watch
- ADB on your PC ([download](https://developer.android.com/tools/releases/platform-tools))
- Watch and PC on the same Wi-Fi network (for wireless ADB)

### Steps

1. **Enable Developer Options on the watch:**
   - Settings → About watch → tap "Software version" 5 times

2. **Enable Wireless Debugging:**
   - Settings → Developer options → Wireless debugging → enable
   - Tap "Wireless debugging" to see the IP:port
   - Tap "Pair new device" to get a pairing code

3. **Connect from your PC:**
   ```bash
   # Pair (first time only)
   adb pair <ip>:<pairing-port>
   # Enter the 6-digit code when prompted

   # Connect
   adb connect <ip>:<connection-port>
   ```

4. **Grant the permission:**
   ```bash
   adb shell pm grant org.openhab.habdroid.wear android.permission.WRITE_SECURE_SETTINGS
   ```

5. **Open wearOH on the watch** once (or reboot the watch) so it registers itself

6. Long-press the Home button to use voice commands

You can disable Wireless debugging afterwards. The permission persists across reboots and app updates.

## Registration

`AssistantRegistrar.ensureRegistered()` runs in `Application.onCreate()` and from `AssistantBootReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`). If the permission is granted and the current `voice_interaction_service` secure setting does not contain `org.openhab.habdroid.wear`, it writes:

| Secure setting | Value |
|----------------|-------|
| `voice_interaction_service` | `org.openhab.habdroid.wear/org.openhab.habdroid.wear.ui.voice.OpenHabVoiceInteractionService` |
| `assistant` | `org.openhab.habdroid.wear/org.openhab.habdroid.wear.ui.voice.VoiceCommandActivity` |

Because any process start runs this check, the registration is restored after reboots, updates, and reinstalls (once the permission is granted again).

Note: registration overwrites whatever assistant was selected before. To go back to another assistant, choose it again in the watch's system settings; wearOH re-registers itself on its next process start as long as it still holds the permission. Revoke it with `adb shell pm revoke org.openhab.habdroid.wear android.permission.WRITE_SECURE_SETTINGS` to stop this.

## Verification

The watch answers a status query over the Data Layer: `PATH_ASSISTANT_STATUS_REQUEST` → `PATH_ASSISTANT_STATUS_RESPONSE` with `"<hasPermission>|<isRegistered>"`. A `PATH_ASSISTANT_REGISTER` message makes the watch call `register()`.

The phone shows the result in **Watch Settings › Misc › Watch Voice Assistant** (`AssistantSetupSection`): the check runs when the section appears (5 s timeout, **Check watch status** re-runs it). It shows "configured", "Permission granted but not registered" with a **Register** button (sends `PATH_ASSISTANT_REGISTER`, then re-checks), or "Setup needed" with the adb grant command and a **Copy command** button. See [Phone Companion: Assistant Setup](Phone%20Companion.md#assistant-setup).

On the watch you can also verify by long-pressing the Home button, or with:

```bash
adb shell settings get secure voice_interaction_service
```

## Why ADB Is Required

Android restricts `WRITE_SECURE_SETTINGS` to system apps and the ADB shell user. Third-party apps cannot grant it to themselves. This affects all third-party assistant apps.

Samsung Wear OS also has a known issue where its "Default digital assistant" settings UI does not write the `voice_interaction_service` secure setting for third-party apps, so ADB is the only reliable method.
