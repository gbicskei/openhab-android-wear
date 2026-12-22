---
type: feature
title: Notifications
tags: [feature]
migrated-from: docs/notifications.md
---
# Push Notifications & Audio Playback

wearOH receives push notifications from openHAB via FCM (Firebase Cloud Messaging). The watch registers its FCM token directly with the [MobileAudio Binding](../project/MobileAudio%20Binding.md) on the openHAB server, and the binding sends FCM data messages straight to the watch. openHAB Cloud is not in the push delivery path.

The app ships **no `google-services.json`** and the watch build has no google-services plugin. The Firebase client config is fetched at runtime from the binding (`/mobileaudio/fcm-config`), so the watch always uses the same Firebase project the binding sends with.

## Prerequisites

1. **MobileAudio binding** installed on the openHAB server (see [Installation](#installation))
2. Binding fully set up: Firebase service account **and** Firebase client config, so `GET /mobileaudio/fcm-config` returns 200
3. A `mobileaudio:device` Thing (e.g. `mobileaudio:device:MyWatch`)
4. Phone companion with a **local server** configured, so the readiness check can run (see [Readiness](#readiness))

## Installation

### MobileAudio Binding

The binding JAR is distributed via Google Drive (not in the git repository; builds with an embedded credential must not be committed).

1. Download `org.openhab.binding.mobileaudio-5.3.0-SNAPSHOT.jar` from [Google Drive](https://drive.google.com/drive/u/0/folders/11qmovO3jsNv3oerq3b0_6vnLVZkSaf2j)
2. Copy it to your openHAB server's `addons/` folder:
   ```bash
   scp org.openhab.binding.mobileaudio-5.3.0-SNAPSHOT.jar user@server:/opt/openhab/addons/
   ```
3. The binding loads automatically, no restart needed
4. Add a Thing of type `mobileaudio:device` (Settings → Things → + → MobileAudio Binding)
5. Open **Watch Settings** in the phone companion, then sync to the watch. The watch acquires the FCM config and registers its token.

## How It Works

### Readiness

Both apps use `GET {server}/mobileaudio/fcm-config` as the single readiness signal: the binding returns 200 only when the client config is present and it can send.

- **Phone**: `WatchSettingsViewModel.checkBindingInstalled()` runs when Watch Settings opens. It calls `ConnectionTester.checkFcmReady()` against the **local** server (Bearer API token, or Basic auth). Without a local config the result is `false`. The result is stored as `bindingInstalled` and sent to the watch in the next `ConnectionPayload`.
- **Watch**: `bindingInstalled` gates the FCM workers and enables the Notifications entry in watch settings.

When not ready, the phone shows "Push notifications are not available…" and the Notifications category reads "Not available".

### FCM config acquisition

`FcmConfigWorker` is scheduled when a connection payload arrives from the phone (`WearDataLayerListenerService`), and by `FcmRegistrationWorker` when no config is stored yet. Unique work `fcm_config`, REPLACE, requires network.

1. Skip if `bindingInstalled` is false (FCM stays dormant)
2. `GET {server}/mobileaudio/fcm-config` using the server and auth resolved by `ServerSelector`
3. Response handling:

| Response | Action |
|----------|--------|
| 200 | Parse `projectId`, `senderId`, `applicationId`, `apiKey` (all required); save via `CredentialStore.saveFcmClientConfig`; initialize Firebase; chain `FcmRegistrationWorker` (forced) |
| 404 / 503 | Not ready: clear stored config, leave Firebase uninitialized (success, not an error) |
| 401 / 403, other 4xx, bad JSON | Failure, no retry |
| 5xx / network error | Retry with backoff |

If the config's `applicationId` differs from the running Firebase app, the current token is deleted first so a token for the new project is issued.

`FirebaseInitializer.ensureInitialized()` creates the **default** `FirebaseApp` (required for the manifest-declared messaging service). It's a no-op if the same `applicationId` is already initialized, and deletes and recreates the app if the project changed. `OpenHabWearApp.onCreate()` re-initializes Firebase from the stored config on every cold start so messages are received.

### Token registration

`FcmRegistrationWorker` calls:

```
GET {server}/mobileaudio/register?regId={token}&deviceId={ANDROID_ID}&deviceModel={Build.MODEL}[&deviceName={name}]
```

- Server and auth come from `ServerSelector` (local or cloud, whichever is active). Sent with a plain OkHttp client (no URL-rewriting interceptor), following redirects.
- `deviceName` is added only when set (synced from the phone).
- Skips if the binding isn't ready or credentials are missing. If no FCM config is stored, it schedules `FcmConfigWorker` and stops.
- Triggers:
  - **Forced** (`schedule`): after config acquisition and on `onNewToken`
  - **If needed** (`scheduleIfNeeded`): `MainActivity.onResume` and tile enter. Skips the request when the token equals `lastRegisteredFcmToken`.
- Result: 2xx saves the token as last registered; 401/403 and other 4xx fail; 5xx and network errors retry.

The watch code assumes myopenhab.org forwards `/mobileaudio/*` to the local instance. The binding README states the endpoint is not proxied. If registration fails while away from home, register once on the home network.

### Message flow

```
openHAB rule → MobileAudio binding → FCM data message
  → FcmMessageListenerService.onMessageReceived()
    type = "notification"     → NotificationHandler.handleNotification()
    type = "hideNotification" → NotificationHandler.hideNotification()
```

### Payload fields

| Field | Use |
|-------|-----|
| `type` | `notification` or `hideNotification` (others are logged and ignored) |
| `title` | Notification title (blank → "wearOH"); prefixed to spoken text |
| `message` | Body text; spoken text; audio URL fallback for `audio-sink` |
| `tag` | `audio-tts`, `audio-sink`, or anything else (see below); notification ID fallback |
| `priority` | `high` / `normal` / `low` (missing or unknown = normal) |
| `reference-id` | Notification ID: same ID replaces/dismisses the earlier one |
| `timestamp` | Notification time (defaults to the FCM sent time) |
| `media-attachment-url` | Audio URL for `audio-sink` |
| `icon`, `actions` | Received but not used |

The notification ID is `hashCode()` of `reference-id`, else `tag`, else `message`. `hideNotification` cancels by `reference-id` or `tag`.

## Notification Types

If the **Enabled** master switch is off, all messages are ignored.

| Tag | Visual notification | Audio |
|-----|--------------------|-------|
| `audio-tts` | Yes | Always speaks the text (ignores Read Aloud and priority) |
| `audio-sink` | No | Downloads and plays the audio URL |
| *(any other)* | Yes | Speaks only if Read Aloud is on and priority ≥ Min Priority |

On watches without a speaker, all audio is skipped and only the visual notification is shown.

## Priority & Styling

All notifications are posted to the channel `openhab_cloud_notifications` ("openHAB Notifications", `IMPORTANCE_HIGH`, vibration enabled), with `BigTextStyle` and auto-cancel.

| Priority | Accent color | `setPriority` | Read aloud (default threshold `normal`) |
|----------|--------------|---------------|------------------------------------------|
| `high` | Red `#F44336` | HIGH | Yes |
| `normal` | Orange `#FF9800` | DEFAULT | Yes |
| `low` | Blue `#2196F3` | LOW | No |

Every priority uses the same high-importance, vibrating channel. The app doesn't change vibration per priority; priority mainly affects the accent color and read-aloud.

## Audio Playback

Both audio paths (`playTtsWithUnmute`, `playAudioWithUnmute`) do the following:

1. Start `AudioPlaybackService`, a foreground service (`mediaPlayback` type, silent low-importance channel `audio_playback`, notification ID 9100). This keeps the process alive and avoids Samsung AudioHardening muting background media.
2. Launch `SpeakDisplayActivity`
3. If the ringer mode isn't NORMAL, set it to NORMAL temporarily
4. Play the chime if **Alert Sound** is on (system notification sound; `chimeSound` `alarm` / `none` are supported but have no UI). The chime times out after 5 s so playback proceeds on a cold audio stack.
5. Play the content, then restore the ringer mode, dismiss the display, and stop the service

### TTS (`audio-tts` and read-aloud)

Spoken text is `"{title}. {message}"`, or just the message when the title is blank, `openHAB`, or `MobileAudio`.

- **Google TTS on** (`serverTtsEnabled`) with an API key: `ServerTtsPlayer` calls the Google Cloud Text-to-Speech API directly from the watch (MP3, selected voice, language derived from the voice name). Max **300** chars.
- Otherwise: local `TtsManager.speak()` with the configured rate and pitch. Max **200** chars.

Text over the limit is not spoken, and there is no fallback between engines. The API key is synced from the phone in `ConnectionPayload.googleTtsApiKey`. See [Voice Commands](Voice%20Commands.md) for voice settings.

### Audio sink (`audio-sink`)

The URL is `media-attachment-url`, else `message`. `AudioUrlPlayer` downloads the whole file with the `ServerSelector` auth header (plain OkHttp client), writes it to `cache/audio_sink.audio`, and plays it with `MediaPlayer` (`USAGE_MEDIA`, `CONTENT_TYPE_SPEECH`). The auth header is sent to whatever host the URL points to.

### Speak display

`SpeakDisplayActivity` (singleTop) keeps the screen on, turns it on, and shows over the lock screen. It displays a 32 dp wearOH logo, the title (1 line, hidden when blank, `openHAB`, or `MobileAudio`) and the message (max 4 lines). For `audio-sink` the title is "openHAB" and the message shown is the audio URL. It closes when the handler sends the dismiss intent.

## Settings

Stored in `NotificationPreferenceStore` on the watch and synced with the phone via the `WatchSettingsPayload` DataItem (both directions; watch-side changes are written back). The watch store and the payload share the defaults below.

| Setting | Key | Default | Effect |
|---------|-----|---------|--------|
| Enabled | `notifications_enabled` | true | Master switch for all FCM messages |
| Read Aloud | `notification_read_aloud_enabled` | false | Speak regular notifications |
| Alert Sound | `notification_chime_enabled` | true | Chime before any audio playback |
| Min Priority | `notification_min_read_aloud_priority` | `normal` | Read-aloud threshold (`low` / `normal` / `high`) |
| Chime sound | `notification_chime_sound` | `default` | `default`, `alarm`, `none` (no UI) |

- **Watch**: Settings → Notifications (the entry is disabled unless `bindingInstalled`). Shows Enabled; with a speaker also Read Aloud, Alert Sound, and "Min Priority" (tap to cycle). Alert Sound and Min Priority are enabled only while Read Aloud is on.
- **Phone**: Watch Settings → Notifications. Shows the same switches plus a "Read Priority" dropdown, or the not-available message.

`POST_NOTIFICATIONS` is requested at runtime by `MainActivity`.

## Speaker Detection (Speakerless Watches)

The app checks `PackageManager.FEATURE_AUDIO_OUTPUT`. Without it:

| Component | Behavior |
|-----------|----------|
| `NotificationHandler` | Skips TTS, audio-sink, chime, and ringer unmuting. Visual notifications still show. |
| `ServerTtsPlayer.speakFromServer()` / `AudioUrlPlayer.play()` / `TtsManager.speak()` | Return `false` immediately |
| Watch & phone notification settings | Only "Enabled" is shown, with a no-speaker note |

`hasSpeaker` is a watch-owned status field in `WatchSettingsPayload`, written by `WatchSettingsDataStore` on init and read by the phone.

## openHAB Rule Examples

JS Scripting (ECMAScript 2024+) with the Rule Builder. The rules have no triggers; run them from Settings → Rules → Run Now or via REST.

### Local TTS (watch speaks text)

The binding sends the text with `tag=audio-tts`. The watch speaks it with its configured engine.

```javascript
const { rules, actions } = require('openhab');

rules.JSRule({
  name: 'Test Watch Speak (local TTS)',
  description: 'Sends text to watch for local TTS playback',
  tags: ['Test'],
  triggers: [],
  execute: () => {
    const watch = actions.thingActions('mobileaudio', 'mobileaudio:device:MyWatch');
    watch.speak('This is a local TTS test from the watch');
  }
});
```

### Server TTS (openHAB renders audio, watch plays it)

The server synthesizes audio with a configured TTS service, hosts the file, and sends the URL with `tag=audio-sink`. The watch downloads it with authentication and plays it.

```javascript
rules.JSRule({
  name: 'Test Watch Say (server TTS)',
  description: 'Server generates audio, watch downloads and plays',
  tags: ['Test'],
  triggers: [],
  execute: () => {
    actions.Voice.say(
      'This is a server TTS test sent to the watch',
      'googletts:enUSWavenetA',
      'mobileaudio:device:MyWatch'
    );
  }
});
```

### High-Priority Notification

Red accent; read aloud with the default threshold.

```javascript
rules.JSRule({
  name: 'Test Watch Notify High',
  description: 'Send high-priority notification to watch',
  tags: ['Test'],
  triggers: [],
  execute: () => {
    const watch = actions.thingActions('mobileaudio', 'mobileaudio:device:MyWatch');
    watch.notify('Alert: front door opened', 'high');
  }
});
```

### Low-Priority Notification

Blue accent; not read aloud unless Min Priority is `low`.

```javascript
rules.JSRule({
  name: 'Test Watch Notify Low',
  description: 'Send low-priority notification to watch (no read aloud)',
  tags: ['Test'],
  triggers: [],
  execute: () => {
    const watch = actions.thingActions('mobileaudio', 'mobileaudio:device:MyWatch');
    watch.notify('Temperature is 22 degrees', 'low');
  }
});
```

## Running Test Rules

- **openHAB UI**: Settings → Rules → rule → "Run Now"
- **Karaf console**:
  ```bash
  ssh -p 8101 openhab@<server> \
    'openhab:script "getActions(\"mobileaudio\", \"mobileaudio:device:MyWatch\").speak(\"Hello from Karaf\")"'
  ```
- **REST API**:
  ```bash
  curl -u 'user:pass' -X POST 'http://<server>:8080/rest/rules/<rule-uid>/runnow' \
    -H 'Content-Type: application/json' -d '{}'
  ```

## Troubleshooting

### Notifications "Not available"

The phone readiness check failed. Make sure a local server is configured in the phone app, the binding is installed, and `GET /mobileaudio/fcm-config` returns 200 (service account and client config both set). Then reopen Watch Settings and sync to the watch.

### No notification appears

Check `adb shell dumpsys notification` for `importance=NONE`. See known-issues #23 (reinstall fixes it). Also check that **Enabled** is on.

### Message received but nothing spoken

- Regular notification: Read Aloud off, or priority below Min Priority
- Text too long: over 200 chars (local TTS) or 300 chars (Google TTS)
- Watch has no speaker

### Audio doesn't play (audio-sink)

The watch downloads the URL with the `ServerSelector` auth header. Unauthenticated requests behind a reverse proxy with fail2ban can trigger bans, so make sure credentials are synced.

### TTS silent on first trigger

Cold start: the audio system needs time to initialize. The foreground service keeps the process alive, and the 5 s chime timeout lets TTS proceed.

### Registration fails remotely

See the note in [Token registration](#token-registration). Open the app on the home network to trigger `scheduleIfNeeded`.

## Using Your Own Firebase Project (Optional)

The watch always uses the Firebase project whose client config the binding serves from `/mobileaudio/fcm-config`. No watch rebuild is needed to switch projects: on the next config fetch the watch detects the new `applicationId`, deletes its old token, reinitializes, and re-registers.

### 1. Create a Firebase Project

1. Go to the [Firebase Console](https://console.firebase.google.com/) → **Add project**
2. Enable **Firebase Cloud Messaging API** in [Google Cloud Console → APIs & Services](https://console.cloud.google.com/apis/library)

### 2. Create a Service Account Key

1. Firebase Console → **Project Settings** → **Service accounts** → **Generate new private key**
2. [Google Cloud Console → IAM](https://console.cloud.google.com/iam-admin/iam): edit the `firebase-adminsdk-…` account → **Add Another Role** → **Firebase Cloud Messaging Admin** → Save

### 3. Configure the Binding Service Account

See [MobileAudio Binding: Firebase Service Account](../project/MobileAudio%20Binding.md#firebase-service-account) for the resolution order (configured path → `<userdata>/mobileaudio/firebase-service-account.json` → embedded) and file permissions.

### 4. Register the Wear OS App in Firebase

1. Firebase Console → **Project Settings** → **General** → **Add app** → **Android**
2. Package name: `org.openhab.habdroid.wear`
3. Provide the app's client values (`projectId`, `senderId`/project number, `applicationId`/mobilesdk app ID, `apiKey`) to the binding so `fcm-config` serves them. How the binding takes this config is binding-specific and not documented in `binding/README.md`.

### 5. IAM Propagation

The Firebase Cloud Messaging Admin role can take up to 7 minutes to propagate. HTTP 403 with `cloudmessaging.messages.create` permission denied means wait and retry.
