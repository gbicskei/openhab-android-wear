---
type: concept
title: Architecture
tags: [concept]
migrated-from: docs/architecture.md
depends_on:
  - "concepts/Connection.md"
  - "development/Development.md"
  - "development/Version Sync.md"
  - "features/Notifications.md"
reviewed: 2026-12-21
---
# Architecture

## Overview

wearOH is a **standalone watch app** that talks directly to an openHAB server: through the myopenhab.org cloud relay, a self-hosted reverse proxy, or a local/VPN address. The phone companion is only needed for setup and editing.

```
┌─────────────────┐   Wi-Fi / LTE   ┌──────────────────┐
│  Wear OS Watch  │◀───────────────▶│  openHAB Server  │
│  (Wear OS 5+)   │   REST + SSE    │ (cloud relay,    │
└─────────────────┘                 │  direct or VPN)  │
   ▲         ▲                      └──────────────────┘
   │         │ FCM data messages             │  ▲
   │         └──── (MobileAudio binding) ◀───┘  │ REST (tile/complication
   │                                            │ docs, backup, push check)
   │ Wear Data Layer                            │
   │  MessageClient /openhab/connection         │
   │  DataItem /openhab/watch-settings          │
   ▼                                            │
┌─────────────────┐                             │
│  Phone App      │─────────────────────────────┘
│  (companion)    │   via the Config Server
└─────────────────┘
```

Modules: `:watch` (Wear OS app), `:phone` (companion), `:shared` (sync contracts and models). Both apps use applicationId `org.openhab.habdroid.wear`. Source tree: [wearOH README: Project Structure](../project/wearOH%20README.md#project-structure).

## Key Architecture Decisions

### 1. Standalone Watch App

**Decision:** The watch connects directly to the openHAB server over Wi-Fi/LTE.

**Rationale:**
- LTE watches can reach the server on their own
- Phone-proxied requests add latency and depend on Bluetooth range
- The openHAB REST API is light enough for direct use

**Trade-off:** Setup needs the phone (no typing credentials on the watch). After the credential sync the watch works on its own.

### 2. Flexible Server Connection

**Decision:** Any reachable openHAB server works; the watch needs a base URL and credentials.

Supported setups:
- `https://myopenhab.org`: cloud relay (email + password)
- `https://openhab.example.com`: self-hosted, reverse-proxied
- `http://192.168.1.x:8080`: local network (watch on the same Wi-Fi or VPN); cleartext HTTP is allowed

**Auth:**
- Main Server: HTTP Basic
- Config/local server: API token (Bearer) preferred, else Basic, else none

**Local vs. cloud:** when the phone's "Allow watch to use this server" is on, the watch races the local and cloud URLs (`ServerSelector`, `HEAD /rest/`, local gets a 500ms head start) and caches the winner until the next reset. `AuthInterceptor` rewrites the Retrofit placeholder base URL to the winner and adds its auth header. `CachingDns` keeps a persisted DNS fallback, seeded from the phone. See [Connection: Watch-Side Connection Handling](Connection.md#watch-side-connection-handling).

### 3. Server-Side Configuration (UI Components)

**Decision:** Tile pages (`wear:tile-page`) and the complication list (`wear:complication-list`) are stored as UI components at `/rest/ui/components/{namespace}`, written by the phone editors. The watch only reads them, and only on a cold load; changes arrive through an explicit reload (phone **Sync to Watch**, watch **Reload Items**, or `/openhab/reload`).

**Rationale:**
- Server is the single source of truth and survives watch resets
- Visual editor on the phone, no JSON knowledge needed
- Several watches (or users via user keys) can share one server
- The watch stays a read-only consumer

**Legacy:** `wearTile` item metadata is still read as a fallback for complication discovery when no `wear:complication-list` exists. See [Configuration Schema](../reference/Configuration%20Schema.md).

### 4. Credential Sync via the Data Layer

**Decision:** The phone sends credentials to the watch as a `ConnectionPayload` over MessageClient (`/openhab/connection`). Saving on the phone pushes automatically when a watch is connected; tests run first, and the user may **Save anyway**.

**Rationale:**
- No typing on a 1.5" screen
- MessageClient doesn't persist the secrets in the Data Layer
- After sync there's no ongoing phone dependency

**Development workaround:** the Data Layer needs the phone–watch link, which is often off during Wi-Fi debugging. `DebugSetupActivity` injects main credentials over ADB. It exists in debug builds only.

### 5. Watch as Source of Truth for Settings

**Decision:** The watch owns runtime settings (voice, notifications, theme, debug). The phone reads and writes one shared DataItem, `/openhab/watch-settings` (`WatchSettingsPayload`).

**Rationale:**
- Settings belong to the device that uses them
- The DataItem is persisted by Play Services on both sides, so the phone opens Watch Settings instantly, even offline
- Instant-apply UX, no Save button
- Optional server backup for recovery

**Implementation:**
- Phone writes the settings fields and preserves the watch's status fields (`WatchSettingsDataItemClient.writeSettings`)
- Watch `onDataChanged` ignores its own writes (DataItem URI host = local node id), applies phone writes with changed settings, and re-asserts stale status fields carried by a phone write
- Watch writes status fields: `configTimestamp`, `screenWidthDp`, `appVersion`, `appVersionCode`, `hasSpeaker`
- Watch-side settings edits (voice, notifications, theme, debug) are written back to the DataItem, so the phone sees them (the phone's Watch Settings screen updates live while open)
- Secrets stay in `ConnectionPayload`; the two payloads never overwrite each other's fields
- Optional backup: `wearConfig` metadata on `{DeviceName}_Config` on the Config Server, written 2s after a change (schema `"2"`, no periodic writes)

### 6. FCM Push Notifications

**Decision:** The MobileAudio binding on the openHAB server sends FCM data messages directly to the watch. openHAB Cloud isn't involved.

**Rationale:**
- Push is battery-friendly
- The watch uses whichever Firebase project the binding serves via `/mobileaudio/fcm-config`; switching projects needs no app rebuild
- The watch can act as an openHAB audio sink without the phone

**Implementation:**
- The phone checks readiness (`/mobileaudio/fcm-config` on the local server) and sends the result as `bindingInstalled`
- `FcmConfigWorker` fetches the Firebase client config and initializes Firebase (`FirebaseInitializer`); `FcmRegistrationWorker` then registers the token at `/mobileaudio/register` on the server chosen by `ServerSelector`
- `FcmMessageListenerService` → `NotificationHandler` routes by tag: `audio-tts`, `audio-sink`, or a standard notification
- `AudioUrlPlayer` downloads and plays audio-sink files; `AudioPlaybackService` keeps the process in the foreground during playback; `SpeakDisplayActivity` shows the text

See [Notifications](../features/Notifications.md).

### 7. Modern Tech Stack

**Decision:** Use current Android/Wear OS practice instead of matching the official openHAB Android app.

**Rationale:**
- A new project has no legacy constraints
- Compose for Wear OS is the recommended toolkit for app screens; tiles use ProtoLayout separately
- Hilt, Retrofit, DataStore and WorkManager are the current Android recommendations
- No code is shared with the official openHAB app; watch and companion share sync contracts and models through `:shared`

## Tech Stack

| Layer | Choice | Why |
|-------|--------|-----|
| Language / build | Kotlin 2.1.0, AGP 8.11.2, Gradle 8.13, KSP, Kotlin DSL + version catalog | Type-safe, centralized dependencies |
| Watch UI | Compose for Wear OS Material 3 1.5.0 (+ foundation, navigation) | Round-screen-aware, recommended |
| Phone UI | Jetpack Compose Material 3 (BOM 2025.05.01), Navigation Compose 2.8.5 | Standard phone stack |
| Tiles | Wear Tiles 1.6.0, raw ProtoLayout builders (no ProtoLayout Material) | System-rendered tile; layout built with `LayoutElementBuilders`, not Compose |
| Complications | watchface-complications-data-source-ktx 1.2.1 | Complication data source API |
| DI | Hilt 2.53.1 (both apps) | WorkManager / Compose integration |
| HTTP | Retrofit 2.11.0 (watch) + OkHttp 4.12.0 with okhttp-sse (both) | Type-safe API, interceptors for auth/URL rewriting, SSE |
| Serialization | kotlinx.serialization 1.7.3 | Kotlin-native, no reflection |
| Storage | DataStore Preferences 1.1.1 (watch), EncryptedSharedPreferences / security-crypto (phone) | Coroutine-native; encrypted secrets on the phone |
| Images | Tile icons: AndroidSVG 1.4 + `IconCompositor`; Compose screens: Coil 2.7.0 (+SVG) | Tile images are bitmaps, not Compose |
| Phone sync | Wear Data Layer (play-services-wearable 18.2.0): DataItem + MessageClient | Standard phone↔watch channel |
| Push | Firebase Cloud Messaging (watch only, BOM 33.7.0), initialized at runtime | No `google-services.json` |
| TTS | Android `TextToSpeech` + Google Cloud TTS REST (API key) | On-device default, optional neural voices |
| Audio | MediaPlayer | Plays downloaded audio-sink files and Google TTS MP3s |
| DNS | `CachingDns` | Persisted fallback when watch DNS fails |
| Background | WorkManager 2.10.0 | FCM config and registration |
| Updates | Play In-App Update 2.1.0 (phone) | Keeps the phone current |

Full version list: [Development: Tech Stack Versions](../development/Development.md#tech-stack-versions).

## Data Flow

### Tile rendering
```
onTileRequest
  → resolve page (nav_page_* / nav_back / reset to main)
  → OpenHabRepository.getAvailableTileItems()
      → ItemCache (memory → disk) or coldLoad():
          getTileComponents(namespace) + getItem() per referenced item (max 3 concurrent)
          → TileConfigDiskCache.save
  → if states not loaded: refreshStates(current page items)
  → render slots with position ≤ layout; set SSE watched items = current page
onTileResourcesRequest
  → IconResolver + IconCompositor for the current page only
```

### Tile action
```
Tap
  → navigation      → LoadAction (or PageNavigationActivity with confirmation)
  → double tap slot → QuickActionActivity (350ms window)
  → range / Color / Rollershutter / command options → control activity
  → otherwise       → TileActionReceiver
                         optional confirmation → toggle or fixed command
                         → optimistic cache update → 500ms → refreshStates() → tile update
```

### Complication tap
```
Watch face tap → ComplicationTapActivity
  → item from ComplicationPreferenceStore (per complication ID), fetch item + config
  → readOnly config        → ComplicationDetailActivity
  → Color                  → ColorPickerActivity
  → Rollershutter          → RollerShutterActivity
  → commandOptions         → ChoicePickerActivity
  → Dimmer / item with min/max → RotaryControlActivity
  → Switch / Group         → ToggleControlActivity
  → other                  → ComplicationDetailActivity
Command sent → ComplicationRefresher.requestUpdate()
(RotaryControl and ToggleControl subscribe to SSE; the others load once.)
```

### Theme sync
```
Phone: WatchSettingsViewModel.setTheme()
  → WatchSettingsDataItemClient.writeSettings()      [/openhab/watch-settings]
Watch: WearDataLayerListenerService.onDataChanged()
  → applySettingsFromPhone() → ThemeStore.setTheme() → tile update

Watch picker / Settings → Theme:
  → ThemeStore.setTheme() → WatchStatusWriter.writeTheme()   [DataItem]
Phone: PhoneWearListenerService.onDataChanged() → ThemeHolder → phone accent
```

### Voice command
```
Tile mic or assistant (VoiceInteractionSession) → VoiceCommandActivity
  → SpeechRecognizer (in-app UI, partial results)
  → OpenHabRepository.sendVoiceCommand(text)
      → POST /rest/voice/interpreters  (Accept-Language = device language)
  → show response → optional TTS (TtsManager ≤200 chars / ServerTtsPlayer ≤300 chars)
```

### Push notification
```
openHAB rule → MobileAudio binding → FCM data message
  → FcmMessageListenerService
    → type=hideNotification → cancel by reference-id or tag
    → type=notification → NotificationHandler.handleNotification()
        notifications disabled? → drop
        tag=audio-sink → AudioUrlPlayer (download + play), SpeakDisplayActivity
        tag=audio-tts  → show notification + always speak
        else           → show notification; speak if Read Aloud && priority ≥ Min Priority
```

### Settings sync
```
Phone writes:
  WatchSettingsDataItemClient.writeSettings(payload)
    → merge with existing status fields → putDataItem(urgent)
  Watch onDataChanged → own node? ignore : apply → preference stores → tile refresh
Watch writes status and watch-side settings:
  WatchSettingsDataStore (one lock, after initialize) / WatchStatusWriter → putDataItem
  Phone onDataChanged → WatchVersionHolder / ThemeHolder
```

Connection data still uses MessageClient (`/openhab/connection`) because it contains secrets.

### Version handshake
```
Phone sees a watch node
  → seed WatchVersionHolder from DataItem appVersion (if empty)
  → PATH_VERSION_REQUEST → watch replies BuildConfig.VERSION_NAME (authoritative)
  → VersionCompat.shouldBlockSync(): block only if major.minor differs, never for .dev
  → blocked: Sync to Watch disabled + warning banner
```

See [Version Sync](../development/Version%20Sync.md).

## Minimum Device Requirements

| Requirement | Value | Reason |
|-------------|-------|--------|
| Wear OS | 5+ (API 34) | watch `minSdk` |
| Phone companion | Android 11+ (API 30) | phone `minSdk` |
| Connectivity | Wi-Fi or LTE | Direct server connection |
| Microphone | Required for voice commands only | Speech input |
| Speaker | Optional | Read-aloud and audio notifications; audio settings are hidden without one |

## Security Considerations

- Watch: credentials in DataStore Preferences (`openhab_wear_prefs`, not encrypted, app-sandboxed, wiped on uninstall)
- Phone: `EncryptedSharedPreferences` (AES-256-SIV keys, AES-256-GCM values, Android Keystore master key)
- HTTPS recommended; both apps allow cleartext HTTP for LAN URLs and trust user CAs
- No secrets are stored on the openHAB server (config is layout only; the settings backup holds no credentials)
- Data Layer traffic is encrypted by Play Services; secrets go over MessageClient, not a persisted DataItem
- openHAB credentials are only attached to openHAB requests; Google TTS calls use a client without the auth interceptor
- Debug builds redact `Authorization` (watch also `Cookie`) and API keys in HTTP logs; `DebugSetupActivity` exists only in debug builds

See [Connection: Security](Connection.md#security) for details.
