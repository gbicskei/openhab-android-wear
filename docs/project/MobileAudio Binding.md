---
type: project
title: MobileAudio Binding
tags: [project, openhab]
source: binding/README.md
depends_on:
  - "features/Notifications.md"
---
# MobileAudio Binding

openHAB binding that acts as an audio sink for wearOH. It sends TTS text, audio URLs, and notifications directly to the watch via FCM. Watch-side handling is described in [Notifications](../features/Notifications.md).

The binding source is not in this repository. This note follows `binding/README.md`, plus the endpoints the wearOH apps call (from watch/phone code).

**Recommended:** keep the Firebase service account out of the bundle by placing it under `userdata/` (see [Firebase Service Account](#firebase-service-account)). A JAR built with an embedded credential must NOT be committed to this repository; distribute those via Google Drive only.

## Compatibility

- openHAB 5.x (tested with 5.2.1+)
- Java 21

## Installation

Copy the JAR to your openHAB `addons/` directory:

```bash
cp org.openhab.binding.mobileaudio-5.3.0-SNAPSHOT.jar /opt/openhab/addons/
```

The binding loads automatically. No restart required.

## Firebase Service Account

The binding needs a Firebase service account JSON to authenticate FCM sends. Resolution order (first match wins):

1. **Configured path**: the binding-level `serviceAccountPath` setting (Settings → Add-on Settings → Mobile Audio Binding, or `conf/services/binding.mobileaudio.cfg`)
2. **Userdata (recommended)**: `<userdata>/mobileaudio/firebase-service-account.json`, which keeps the credential out of the bundle and out of git
3. **Embedded fallback**: a resource bundled in the JAR, used only if neither of the above is present

Place the JSON on the server and restrict it to the openHAB user:

```bash
mkdir -p /var/lib/openhab/mobileaudio
cp firebase-service-account.json /var/lib/openhab/mobileaudio/
chown openhab:openhab /var/lib/openhab/mobileaudio/firebase-service-account.json
chmod 600 /var/lib/openhab/mobileaudio/firebase-service-account.json
```

Adjust the userdata path and owner to your install. Changing `serviceAccountPath` re-initializes the sender without a restart; adding or replacing the userdata file takes effect on the next binding reload.

## Firebase Client Config

The watch has no bundled Firebase config. It initializes FCM from the client config the binding serves at `/mobileaudio/fcm-config` (see [Endpoints used by wearOH](#endpoints-used-by-wearoh)). The binding therefore needs the Android app's client values (`projectId`, `senderId`, `applicationId`, `apiKey`) for package `org.openhab.habdroid.wear`, from the same Firebase project as the service account. `binding/README.md` doesn't yet document how this config is supplied.

## Thing Configuration

Add via UI: Settings → Things → + → MobileAudio Binding → MobileAudio Device

The Thing ID becomes the audio sink ID (e.g. `mobileaudio:device:MyWatch`).

## Actions

Available as Thing Actions in rules:

| Action | Description |
|--------|-------------|
| `speak(text)` | Send text to the watch for TTS playback (tag `audio-tts`) |
| `notify(message, priority)` | Send a notification. Priority: `high`, `normal`, `low` |

The binding also registers as an openHAB audio sink, so `actions.Voice.say(text, voice, 'mobileaudio:device:MyWatch')` works with it (tag `audio-sink`). The watch reads the audio URL from `media-attachment-url`, falling back to `message`.

The watch accepts FCM data messages with `type=notification` or `type=hideNotification`; the fields it reads are listed in [Notifications: Payload fields](../features/Notifications.md#payload-fields).

## Endpoints used by wearOH

| Endpoint | Caller | Purpose |
|----------|--------|---------|
| `GET {server}/mobileaudio/fcm-config` | Watch `FcmConfigWorker`, phone `ConnectionTester.checkFcmReady` | Firebase client config + readiness. 200 = JSON `{projectId, senderId, applicationId, apiKey}` and the binding can send. 404 = no client config, 503 = cannot send yet. |
| `GET {server}/mobileaudio/register?regId={fcmToken}&deviceId={androidId}&deviceModel={model}[&deviceName={name}]` | Watch `FcmRegistrationWorker` | Register the watch's FCM token |

Both are called with the openHAB auth header (Basic, or Bearer API token). The phone checks readiness against the **local** server only. The watch calls whichever server `ServerSelector` resolves (local or cloud).

**Remote access:** the binding README states `/mobileaudio/register` is not proxied through myopenhab.org, so registration needs the local network. The watch code assumes the cloud forwards the path. If remote registration fails, register once from home (open the app or tile on the home network).

## Source

The binding source is in the `openhab-addons` repository on branch `feature/mobileaudio-binding-5.3`.
