# wearOH

[![CI](https://github.com/gbicskei/openhab-android-wear/actions/workflows/ci.yml/badge.svg)](https://github.com/gbicskei/openhab-android-wear/actions/workflows/ci.yml)

A standalone Wear OS companion app for [openHAB](https://www.openhab.org/) smart home, with a phone companion for easy configuration. Control your home directly from your wrist — toggle items, adjust colors, control shutters, and issue voice commands — all without needing your phone nearby.

## Key Features

### Watch App
- **Concentric Tile Layout** — 1-7 items arranged in a responsive honeycomb pattern
- **Double-Tap Actions** — configure a secondary action per button (e.g., tap to toggle, double-tap to open setpoint control)
- **Dedicated Control Screens** — Color picker (HSB + bezel brightness), roller shutter (UP/STOP/DOWN + bezel position), choice picker (commandOptions list), rotary control (range/dimmer)
- **Watch Face Complications** — Display item values on the watch face (4 types: SHORT_TEXT, LONG_TEXT, RANGED_VALUE, MONOCHROMATIC_IMAGE)
- **Themes** — 5 color themes (amber, blue, green, purple, red) with radial glow
- **Voice Commands** — Natural language commands processed by openHAB's interpreter, with optional TTS read-aloud (built-in or Google WaveNet)
- **Push Notifications** — FCM notifications from openHAB Cloud with audio-sink playback and TTS speak display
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
- **Theme Sync** — Theme stored in tile page definition, managed via tile editor
- **Config Sync Detection** — Warns when watch is out of sync with server config
- **Connection Setup** — Main server (cloud) + Config server (local) with encrypted storage, API token support; auto-syncs to watch on save
- **Debug Log** — View watch debug output in real time (24h retention, tail-f UX)

## Target Platform

- **Min SDK:** 34 (Wear OS 5)
- **Target SDK:** 36 (Android 16)
- **Tested on:** Samsung Galaxy Watch Ultra 2025

## Quick Start

### Watch (standalone)
1. Build and deploy: `./gradlew :watch:assembleRelease`
2. Install the phone companion and sync credentials (see [Connection](docs/concepts/Connection.md))
3. Swipe to your new tile

### Phone Companion (recommended)
1. Install the phone app: `./gradlew :phone:assembleDebug`
2. Set a **User Key** if multiple people share the same openHAB server (optional, e.g. `joe`)
3. Configure Main Server (e.g. myopenhab.org or your own URL) + Config Server (local openHAB URL)
   - Config Server supports Basic Auth or API Token (Bearer) authentication
4. Use Tile Design to visually configure your watch layout
5. Tap "Sync to Watch" to push credentials + trigger reload
6. Long-press tile on watch → pencil to change theme (or set via phone)

### Legacy: Manual item metadata
Items with `wearTile` metadata are supported as a fallback for complication discovery only. Tile configuration is done via the phone companion editor.

## Documentation

Full documentation lives in [`docs/`](docs/README.md). It is an Obsidian vault with standard Markdown links, so it reads the same on GitHub.

| Document | Description |
|----------|-------------|
| [Architecture](docs/concepts/Architecture.md) | System design, connectivity model, tech stack decisions |
| [Features](docs/concepts/Features.md) | Detailed feature descriptions and UX flows |
| [Connection](docs/concepts/Connection.md) | Server setup, credential sync, auth model, multi-user namespaces |
| [Configuration Schema](docs/reference/Configuration%20Schema.md) | Server-side config format: wear:tile namespace, JSON schema, sync |
| [Tile Pages](docs/reference/Tile%20Pages.md) | Multi-page tile navigation design (sub-pages, back button) |
| [Complications](docs/features/Complications.md) | Watch face complications setup and usage |
| [Voice Commands](docs/features/Voice%20Commands.md) | Voice command feature, TTS engines, settings sync, configuration |
| [Voice Assistant Setup](docs/features/Voice%20Assistant%20Setup.md) | Digital assistant registration, ADB permissions, phone-triggered setup |
| [Version Sync](docs/development/Version%20Sync.md) | Version enforcement, Play Core update, sync blocking between phone and watch |
| [Icons](docs/reference/Icons.md) | Custom icon system — design spec, theming, creating new icons |
| [Development](docs/development/Development.md) | Build, deploy, debug, project structure |
| [Distribution](docs/development/Distribution.md) | Signing, Play Store, testing tracks, version management |
| [Notifications](docs/features/Notifications.md) | FCM push notifications and audio sink |
| [MobileAudio Binding](docs/project/MobileAudio%20Binding.md) | openHAB binding that sends FCM/audio to the watch |
| [Design System](docs/reference/Design%20System.md) | Visual design rules for watch and phone |
| [Migration to Foundation](docs/development/Migration%20to%20Foundation.md) | Plan and status for handing the project to the openHAB Foundation |
| [Changelog](docs/project/Changelog.md) | Release history |

## Tech Stack

| Layer | Technology |
|-------|-----------|
| UI | Jetpack Compose for Wear OS (Material 3) |
| Tiles | Wear Tiles API + Material 3 |
| DI | Hilt |
| Networking | Retrofit + OkHttp + kotlinx.serialization |
| Storage | DataStore Preferences |
| Images | Coil (SVG support) |
| Build | Kotlin DSL, Gradle Version Catalog |

## Project Structure

```
openhab-android-wear/
├── shared/                          # Shared models + sync constants
│   └── src/main/java/org/openhab/habdroid/wear/shared/
│       ├── model/ServerCredentials.kt
│       └── sync/SyncConstants.kt, SyncConfigPayload.kt
├── phone/                           # Phone companion app
│   └── src/main/java/org/openhab/habdroid/wear/phone/
│       ├── PhoneCompanionApp.kt        # @HiltAndroidApp
│       ├── data/                        # CredentialStore, ConnectionTester, LocalServerConfig, DebugLogPersistence, ServerBackupRepository
│       ├── di/                          # Hilt DI module
│       ├── sync/                        # PhoneDataLayerSender, WatchStatusReader, ListenerService, DebugLogReader
│       └── ui/
│           ├── home/                    # Home screen (nav cards, sync, status)
│           ├── setup/                   # Connection settings
│           ├── tiledesign/              # Tile editor + components + data layer
│           ├── complications/           # Complication editor
│           ├── watchsettings/           # Remote watch settings editor (voice, notifications, debug)
│           ├── debug/                   # Debug log viewer
│           └── navigation/              # Nav routes + host
├── watch/                           # Wear OS watch app (standalone)
│   └── src/main/java/org/openhab/habdroid/wear/
│       ├── OpenHabWearApp.kt           # @HiltAndroidApp
│       ├── di/                          # Hilt DI
│       ├── data/
│       │   ├── api/                     # Retrofit API, Auth, SSE client, CachingDns
│       │   ├── icon/                    # Icon resolution + compositing
│       │   ├── model/                   # Item, TileItem, WearTileComponent, WearComplicationConfig
│       │   └── repository/             # Repository, ItemCache, TileConfigDiskCache, NotificationPreferenceStore
│       ├── notification/                # FCM listener, registration, NotificationHandler, SpeakDisplayActivity, AudioUrlPlayer
│       ├── tile/                        # Tile service + action handling
│       ├── complication/                # Watch face complication service
│       ├── sync/                        # Data Layer listener + WatchStatusWriter
│       └── ui/
│           ├── control/                 # RotaryControl, ColorPicker, RollerShutter, ChoicePicker
│           ├── tile/                    # Tile config + theme picker
│           ├── voice/                   # Voice command input
│           ├── components/              # Shared composables (AppLogoHeader)
│           └── SettingsActivity.kt      # Watch settings (voice, notifications, debug)
└── docs/                            # Documentation (Obsidian vault, see docs/README.md)
```

## License

Licensed under the [Business Source License 1.1](LICENSE).

- **Change License:** Eclipse Public License 2.0
- **Change Date:** Upon transfer to the openHAB Foundation, or 4 years from first public distribution (whichever is earlier)
- **Additional Use Grant:** Any purpose except distributing a competing smart home wearable application
