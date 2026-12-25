---
type: project
title: wearOH README
tags: [project]
source: README.md
---
# wearOH

A standalone Wear OS companion app for [openHAB](https://www.openhab.org/) smart home, with a phone companion for easy configuration. Control your home directly from your wrist — toggle items, adjust colors, control shutters, and issue voice commands — all without needing your phone nearby.

## Key Features

### Watch App
- **Concentric Tile Layout** — 1-7 items arranged in a responsive honeycomb pattern
- **Double-Tap Actions** — configure a secondary action per button (e.g., tap to toggle, double-tap to open setpoint control)
- **Dedicated Control Screens** — Color picker (HSB + bezel brightness), roller shutter (UP/STOP/DOWN + bezel position), [choice picker](../features/User%20Guide.md#choice-picker-command-options) (the item's command options), rotary control (range/dimmer)
- **Watch Face Complications** — Display item values on the watch face (4 types: SHORT_TEXT, LONG_TEXT, RANGED_VALUE, MONOCHROMATIC_IMAGE)
- **Themes** — 5 color themes (amber, blue, green, purple, red) with radial glow
- **Voice Commands** — Natural language commands processed by openHAB's interpreter, with optional TTS read-aloud (built-in or Google WaveNet)
- **Push Notifications** — FCM notifications sent directly by the [MobileAudio Binding](MobileAudio%20Binding.md) (not via openHAB Cloud), with audio-sink playback and TTS speak display
- **Watch Settings** — Voice, Notifications, and Debug settings owned by watch, phone as remote editor
- **Standalone Operation** — Connects directly to any openHAB server over WiFi/LTE (cloud relay, local, or VPN)
- **Real-time Updates** — SSE with automatic reconnection + polling fallback
- **Multi-page Navigation** — Sub-pages for organizing items (Security, Climate, etc.)
- **Smart Caching** — configVersion-gated disk cache, parallel item fetch (only referenced items, never bulk), warm start from disk
- **stateDisplay Modes** — Color (active/inactive), Value (text), None (icon only)

### Phone Companion App
- **Tile Design Editor** — Visual editor with layout selector, watch preview, icon picker (MDI/Material/openHAB), page duplication, position swap, live state updates via SSE
- **Complication Editor** — Per-type configuration with pattern validation and metadata import
- **Voice Settings** — Configure TTS engine, volume, speech rate, WaveNet voice; sync to watch
- **Watch Settings** — Remote editor for watch-owned settings (voice, notifications, debug) with instant-apply UX
- **Multi-User Support** — User key namespaces separate configs per person on the same server
- **Theme Sync** — Watch theme is set in Watch Settings and synced through the watch-settings DataItem; the tile editor's theme selector only changes the preview
- **Config Sync Detection** — Warns when watch is out of sync with server config
- **Connection Setup** — Main server (cloud) + Config server (local) with encrypted storage, API token support; auto-syncs to watch on save
- **Debug Log** — View watch debug output in real time (24h retention, tail-f UX)

## Target Platform

| | Watch | Phone | Shared lib |
|---|---|---|---|
| Min SDK | 34 (Wear OS 5) | 30 (Android 11) | 30 |
| Target SDK | 36 (Android 16) | 36 | — |
| Compile SDK | 36 | 36 | 36 |

- **Current release:** 1.10.2 (watch versionCode 153, phone 154)
- **Tested on:** Samsung Galaxy Watch Ultra 2025 (Wear OS 6), Samsung Galaxy phone
- Users install both apps from Google Play (same applicationId `org.openhab.habdroid.wear`, separate phone and Wear OS tracks). See [Distribution](../development/Distribution.md).

## Quick Start

Installing from Google Play: see the [User Guide](../features/User%20Guide.md#getting-started).

For development builds see [Development](../development/Development.md). Short version:

### Watch (standalone)
1. Build and install: `./scripts/deploy-watch.sh` (or `./gradlew :watch:assembleDebug` + `adb install`)
2. Install the phone companion and sync credentials (see [Connection](../concepts/Connection.md))
3. Swipe to your new tile

### Phone Companion (recommended)
1. Build and install: `./scripts/deploy-phone.sh` (or `./gradlew :phone:assembleDebug` + `adb install`)
2. Set a **User Key** if multiple people share the same openHAB server (optional, e.g. `joe`)
3. Configure Main Server (e.g. myopenhab.org or your own URL) + Config Server (local openHAB URL)
   - Config Server supports Basic Auth or API Token (Bearer) authentication
4. Use Tile Design to visually configure your watch layout
5. Tap "Sync to Watch" to push credentials + trigger reload
6. Change the theme on the watch (long-press tile → pencil) or in Watch Settings on the phone

### Legacy: Manual item metadata
Items with `wearTile` metadata are supported as a fallback for complication discovery only. Tile configuration is done via the phone companion editor.

## Documentation

| Document | Description |
|----------|-------------|
| [User Guide](../features/User%20Guide.md) | Setup from Google Play, tile and complication recipes, troubleshooting |
| [Architecture](../concepts/Architecture.md) | System design, connectivity model, tech stack decisions |
| [Features](../concepts/Features.md) | Detailed feature descriptions and UX flows |
| [Connection](../concepts/Connection.md) | Server setup, credential sync, auth model, multi-user namespaces |
| [Configuration Schema](../reference/Configuration%20Schema.md) | Server-side config format: wear:tile namespace, JSON schema, sync |
| [Tile Pages](../reference/Tile%20Pages.md) | Multi-page tile navigation design (sub-pages, back button) |
| [Complications](../features/Complications.md) | Watch face complications setup and usage |
| [Voice Commands](../features/Voice%20Commands.md) | Voice command feature, TTS engines, settings sync, configuration |
| [Voice Assistant Setup](../features/Voice%20Assistant%20Setup.md) | Digital assistant registration, ADB permissions, phone-triggered setup |
| [Version Sync](../development/Version%20Sync.md) | Version enforcement, Play Core update, sync blocking between phone and watch |
| [Icons](../reference/Icons.md) | Custom icon system — design spec, theming, creating new icons |
| [Development](../development/Development.md) | Build, deploy, debug, project structure |
| [Distribution](../development/Distribution.md) | Signing, Play Store, testing tracks, version management |
| [Notifications](../features/Notifications.md) | FCM push notifications and audio sink |
| [MobileAudio Binding](MobileAudio%20Binding.md) | openHAB binding that sends FCM/audio to the watch |
| [Design System](../reference/Design%20System.md) | Visual design rules for watch and phone |
| [Migration to Foundation](../development/Migration%20to%20Foundation.md) | Plan and status for handing the project to the openHAB Foundation |
| [Changelog](Changelog.md) | Release history |

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Language / build | Kotlin 2.1.0, AGP 8.11.2, Gradle 8.13, Kotlin DSL + version catalog, KSP, JDK 17 |
| Watch UI | Compose for Wear OS Material 3 1.5.0 (+ foundation, navigation) |
| Phone UI | Jetpack Compose Material 3 (Compose BOM 2025.05.01), Navigation Compose |
| Tiles | Wear Tiles 1.6.0 with ProtoLayout builders (not Compose) |
| Complications | watchface-complications-data-source-ktx 1.2.1 |
| DI | Hilt 2.53.1 (both apps) |
| Networking | Retrofit 2.11.0 (watch) + OkHttp 4.12.0 with SSE (both) + kotlinx.serialization 1.7.3 |
| Phone ↔ watch | Wear Data Layer (play-services-wearable 18.2.0): DataItem + MessageClient |
| Push | Firebase Cloud Messaging (watch only, BOM 33.7.0, initialized at runtime; no google-services.json) |
| Storage | DataStore Preferences (watch), EncryptedSharedPreferences via security-crypto (phone) |
| Background | WorkManager 2.10.0 + Hilt Work (watch) |
| Images | Coil 2.7.0 with SVG; AndroidSVG 1.4 (watch) |
| Updates | Play In-App Update 2.1.0 (phone) |
| Tests | JUnit 4, MockK, coroutines-test, Robolectric (watch) |

Full version list: [Development: Tech Stack Versions](../development/Development.md#tech-stack-versions).

## Project Structure

```
openhab-android-wear/
├── build.gradle.kts, settings.gradle.kts   # root project "openhab-wear": :watch, :phone, :shared
├── gradle.properties                # appVersionName, version codes, Play releaseNotes
├── gradle/libs.versions.toml        # version catalog
├── assets/                          # app logos, feature graphic (also packaged into both apps' assets)
├── binding/README.md                # MobileAudio binding notes (source lives in openhab-addons)
├── fastlane/metadata/android/en-US/images/   # Play icon + feature graphic
├── scripts/                         # build-release, upload-to-play, deploy-watch/phone, watch-wifi-mode, generate-keystore
├── keystore.properties.template     # signing config template
├── shared/                          # Android library: models + sync contracts
│   └── src/main/java/org/openhab/habdroid/wear/shared/
│       ├── debug/                       # DebugLog, LogRedaction (HTTP log masking)
│       ├── model/ServerCredentials.kt
│       └── sync/                        # SyncConstants, ConnectionPayload, WatchSettingsPayload, VersionCompat
├── phone/                           # Phone companion app
│   └── src/main/java/org/openhab/habdroid/wear/phone/
│       ├── PhoneCompanionApp.kt        # @HiltAndroidApp
│       ├── data/                        # PhoneCredentialStore, ConnectionTester, LocalServerConfig, DebugLogPersistence, ServerBackupRepository
│       ├── di/                          # PhoneModule (Hilt)
│       ├── sync/                        # PhoneDataLayerSender, PhoneWearListenerService, WatchSettingsDataItemClient,
│       │                                #   WatchStatusReader, WatchVersionHolder, ThemeHolder, DebugLogReader
│       ├── util/AppLog.kt
│       └── ui/
│           ├── MainActivity.kt
│           ├── home/                    # Home screen (nav cards, sync, status)
│           ├── setup/                   # Connection settings
│           ├── tiledesign/              # Tile editor: components/, data/ (TileApiService), model/
│           ├── complications/           # Complication editor (+ model/)
│           ├── watchsettings/           # Remote watch settings editor
│           ├── settings/                # Assistant setup section (shown in Watch Settings › Misc)
│           ├── debug/                   # Debug log viewer
│           ├── theme/                   # Compose theme
│           └── navigation/              # Nav routes + host
├── watch/                           # Wear OS watch app (standalone)
│   └── src/main/java/org/openhab/habdroid/wear/
│       ├── OpenHabWearApp.kt           # @HiltAndroidApp
│       ├── di/AppModule.kt              # Hilt DI
│       ├── data/
│       │   ├── api/                     # OpenHabApiService (Retrofit), AuthInterceptor, ServerSelector, TileStateEventSource (SSE), CachingDns
│       │   ├── icon/                    # IconResolver, IconCompositor, IconState
│       │   ├── model/                   # Item, TileItem, WearTileComponent, WearComplicationConfig
│       │   └── repository/              # OpenHabRepository, ItemCache, TileConfigDiskCache, CredentialStore,
│       │                                #   preference stores (tile, theme, voice, notification), FcmClientConfig
│       ├── notification/                # FCM listener, FcmConfigWorker, FcmRegistrationWorker, FirebaseInitializer,
│       │                                #   NotificationHandler, AudioPlaybackService, SpeakDisplayActivity
│       ├── tile/                        # OpenHabTileService, TapRouting, TileActionReceiver, QuickActionActivity, PageNavigationActivity
│       ├── complication/                # OpenHabComplicationService ("wearOH Item"), config, tap/detail activities, formatters
│       ├── sync/                        # WearDataLayerListenerService, WatchSettingsDataStore, WatchStatusWriter, DebugLogWriter
│       ├── util/                        # AppLog, TtsManager, ServerTtsPlayer, AudioUrlPlayer
│       └── ui/
│           ├── MainActivity, SettingsActivity, AboutActivity, GridPreviewActivity
│           ├── control/                 # RotaryControl, ColorPicker, RollerShutter, ChoicePicker, ToggleControl
│           ├── tile/                    # Theme picker (tile long-press)
│           ├── voice/                   # VoiceCommandActivity + VoiceInteractionService (digital assistant)
│           ├── (debug source set)       # ui/setup/DebugSetupActivity (ADB credential injection, debug builds only)
│           ├── theme/                   # Compose theme
│           └── components/              # Shared composables (AppLogoHeader)
└── docs/                            # Documentation (this Obsidian vault)
```

Unit tests live in `watch/src/test` and `phone/src/test`; see [Development: Tests](../development/Development.md#tests).

## License

Licensed under the [Business Source License 1.1](../../LICENSE).

- **Change License:** Eclipse Public License 2.0
- **Change Date:** Upon transfer to the openHAB Foundation, or 4 years from first public distribution (whichever is earlier)
- **Additional Use Grant:** Any purpose except distributing a competing smart home wearable application
