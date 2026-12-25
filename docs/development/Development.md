---
type: development
title: Development
tags: [development]
migrated-from: docs/development.md
---
# Development Guide

## Prerequisites

- JDK 17 (all modules compile with `sourceCompatibility`/`jvmTarget` 17)
- Android Studio with support for AGP 8.11.2 (Narwhal 2025.1 or newer)
- Android SDK Platform 36 (`compileSdk = 36` in all modules)
- Gradle 8.13 (via the included wrapper, `./gradlew`)
- A Wear OS device or emulator with API 34+ (Wear OS 5) and an Android phone with API 30+

No `google-services.json` is needed. The watch initializes Firebase at runtime from the config the MobileAudio binding supplies (`FirebaseInitializer`), and the phone has no Firebase dependency. See [Notifications](../features/Notifications.md) and [MobileAudio Binding](../project/MobileAudio%20Binding.md).

## Project Structure

Gradle root project `openhab-wear` with three modules (`settings.gradle.kts`):

| Module | Type | Namespace | applicationId | minSdk | targetSdk |
|--------|------|-----------|---------------|--------|-----------|
| `:watch` | Android app (Wear OS) | `org.openhab.habdroid.wear` | `org.openhab.habdroid.wear` | 34 | 36 |
| `:phone` | Android app (companion) | `org.openhab.habdroid.wear.phone` | `org.openhab.habdroid.wear` | 30 | 36 |
| `:shared` | Android library | `org.openhab.habdroid.wear.shared` | — | 30 | — |

Phone and watch share the same applicationId so they live under one Play listing and can talk over the Wear Data Layer. Both apps also pull the root `assets/` folder into their APK assets. The full source tree is in [wearOH README](../project/wearOH%20README.md#project-structure).

All dependency versions live in `gradle/libs.versions.toml` (a few are inline in module build files: `okhttp-sse`, `androidsvg-aar`, `robolectric`, `wear-input`, `google-services` plugin). See [Tech Stack Versions](#tech-stack-versions).

## Build

```bash
# Debug APKs
./gradlew :watch:assembleDebug
./gradlew :phone:assembleDebug

# Release APKs (minified with R8, resources shrunk)
./gradlew :watch:assembleRelease :phone:assembleRelease

# Release AABs for Play (CI does this on release PRs; locally via scripts/build-release.sh, see `Distribution.md`)
./gradlew :watch:bundleRelease :phone:bundleRelease

# Lint
./gradlew lint
```

Build types (identical for watch and phone):

- `debug`: no minification, `versionNameSuffix = ".dev"` (e.g. `1.9.10.dev`). No applicationId suffix.
- `release`: `isMinifyEnabled` + `isShrinkResources`, `proguard-rules.pro`, full native debug symbols.
- If `keystore.properties` exists in the repo root, both debug and release are signed with the release key, so a debug build can be installed over a Play build without uninstalling.

Versions come from `gradle.properties` (`appVersionName`, `appVersionCodeWatch`, `appVersionCodePhone`). See [Distribution: Version Management](Distribution.md#version-management).

Debug APKs are large (roughly 77 MB per the deployment notes) because nothing is minified; release builds are much smaller.

## Tests

Unit tests only (JVM, `src/test`). There are no instrumented tests (`src/androidTest`) and `:shared` has no tests.

```bash
# All unit tests in all modules
./gradlew test

# Per module (debug variant)
./gradlew :watch:testDebugUnitTest
./gradlew :phone:testDebugUnitTest

# Single class
./gradlew :watch:testDebugUnitTest --tests "org.openhab.habdroid.wear.data.model.ValueDisplayTest"
```

Frameworks: JUnit 4.13.2, MockK 1.13.13, kotlinx-coroutines-test 1.9.0. The watch also uses Robolectric 4.14.1 (`watch/src/test/resources/robolectric.properties` pins `sdk=34`) with `unitTests.isIncludeAndroidResources = true`. Both apps set `unitTests.isReturnDefaultValues = true`.

Coverage areas:

| Module | Package | Tests |
|--------|---------|-------|
| watch | `complication` | `ComplicationValueFormatterTest`, `QuantityFormatterTest` |
| watch | `data.api` | `AuthInterceptorTest` |
| watch | `data.icon` | `IconCompositorTest`, `IconResolverTest` |
| watch | `data.model` | `ItemTest`, `ServerCredentialsTest`, `TileItemTest`, `ValueDisplayTest`, `WearComplicationConfigTest` |
| watch | `data.repository` | `ItemCacheTest`, `OpenHabRepositoryTest`, `SettingsDefaultsTest`, `TileConfigDiskCacheTest` |
| watch | `sync` | `SettingsEchoTest`, `WatchSettingsMergeTest` |
| watch | `tile` | `TapRoutingTest` (tile, quick-action and complication tap routing, resource IDs) |
| watch | `ui` | `MainViewModelTest` |
| watch | `ui.control` | `ChoicePickerViewModelTest`, `ColorPickerViewModelTest`, `RollerShutterViewModelTest`, `RotaryControlViewModelTest` |
| watch | `ui.voice` | `AssistantRegistrarTest`, `VoiceCommandViewModelTest` |
| watch | `util` | `LogRedactionTest` |
| phone | `data` | `ConnectionTesterConfigVersionTest` (MockWebServer) |
| phone | `sync` | `WatchAppInstalledTest` |
| phone | `ui.complications.model` | `ComplicationModelsTest` |
| phone | `ui.settings` | `AssistantStatusParseTest` |
| phone | `ui.setup` | `ConfigOutOfSyncTest`, `SendToWatchTest`, `WatchVersionMismatchTest` |
| phone | `ui.tiledesign.model` | `TileEditorModelsTest` |

For manual device checks use the [Feature Test Setup](../reference/Feature%20Test%20Setup.md): phantom `FT_*` items plus tile pages and complications that exercise every feature.

Not covered by tests: tile rendering (`OpenHabTileService`), the Data Layer clients themselves (only the pure decision logic is tested), notifications/FCM, Compose screens.

[CI](CI.md) builds both debug apps and runs the unit tests on every push to `master` or `develop` and every pull request. Before merging, still build both apps and run both `testDebugUnitTest` tasks locally.

## Deploy

### Helper scripts

| Script | What it does |
|--------|--------------|
| `scripts/deploy-watch.sh` | Builds `:watch:assembleDebug`, finds the watch in `adb devices -l` by model pattern (`SM_L705F`, `SM_R9x`, `SM_Lx`, `projectx2ul`), installs via `adb -t <transport_id>`, then launches `MainActivity`. Retries 20× every 3 s while no watch is connected. |
| `scripts/deploy-phone.sh` | Builds `:phone:assembleDebug`, finds the phone by model (`SM_S9x`, `SM_G9x`, `SM_Ax`, `pa1q`) or the first non-watch device, installs and launches `phone.ui.MainActivity`. Retries 5× every 2 s. |
| `scripts/watch-wifi-mode.sh [off\|auto\|on]` | Reads or sets `settings global wifi_automatic` (0/1/2) on the watch; `on`/`auto` also toggle Samsung's `cw_disable_wifimediator`. No argument shows the current value. |
| `scripts/deploy-emulator.sh` | Builds `:watch:assembleDebug`, installs on the first running emulator, injects credentials via `DebugSetupActivity` when the watch DataStore (`files/datastore/openhab_wear_prefs.preferences_pb`) has no `server_url` yet, and refreshes the tile. |

### Manual install

```bash
adb devices -l
adb -t <watch_transport_id> install -r watch/build/outputs/apk/debug/watch-debug.apk
adb -t <phone_transport_id> install -r phone/build/outputs/apk/debug/phone-debug.apk
```

Use `-t <transport_id>` for the watch: wireless-debugging mDNS serials contain spaces and parentheses.

### Inject credentials via ADB

```bash
adb -t <watch_transport_id> shell am start \
  -n org.openhab.habdroid.wear/.ui.setup.DebugSetupActivity \
  --es url "https://your-openhab-server.example.com" \
  --es user "your-username" \
  --es pass "your-password"
```

Writes the credentials to the watch `CredentialStore` and finishes. Useful when Bluetooth is off and Data Layer sync is unavailable. Debug builds only: the activity lives in the `debug` source set (`watch/src/debug/`), so release builds don't contain it. See [Connection](../concepts/Connection.md) for the normal credential flow.

### Launch activities via ADB

```bash
# Main menu
adb -t <watch_transport_id> shell am start -n org.openhab.habdroid.wear/.ui.MainActivity

# Voice command
adb -t <watch_transport_id> shell am start -n org.openhab.habdroid.wear/.ui.voice.VoiceCommandActivity

# Phone companion
adb -t <phone_transport_id> shell am start -n org.openhab.habdroid.wear/org.openhab.habdroid.wear.phone.ui.MainActivity
```

## Watch Debugging (Wireless ADB)

On the watch: Settings → Developer options → ADB debugging → Wireless debugging → Pair new device.

```bash
adb pair 192.168.1.x:PORT    # one-time pairing
adb connect 192.168.1.x:PORT
```

| Problem | Mitigation |
|---------|-----------|
| Screen off → connection drops | Keep watch on charger, tap screen during install |
| LTE active → prefers cellular | Disable LTE during debugging |
| Bluetooth → Wi-Fi instability | Disable BT during Wi-Fi debug (breaks Data Layer sync; use `DebugSetupActivity`) |
| Wi-Fi turns off when BT proxy is active | `./scripts/watch-wifi-mode.sh on` |
| Router AP isolation | Ensure devices are on the same subnet |

## Key Patterns

### Adding a new API endpoint

1. Add the method to `data/api/OpenHabApiService.kt` (Retrofit interface)
2. Add a repository method in `data/repository/OpenHabRepository.kt` returning `Result<T>`
3. Call it from the ViewModel

### Adding a new control screen

1. Create `ui/control/YourActivity.kt` (`@AndroidEntryPoint`, `ComponentActivity` + `setContent`), reuse `ControlScreenComponents.kt`
2. Create `ui/control/YourViewModel.kt` (`@HiltViewModel`, read `item_name` from `SavedStateHandle`)
3. Register it in `watch/src/main/AndroidManifest.xml`
4. Add the routing decision in `tile/TapRouting.kt` (`TapTarget`, `routeTileTap`, `routeAutoControl`, `routeComplicationTap`) with cases in `TapRoutingTest`, then map the new target in the thin callers: `OpenHabTileService.buildItemClickable()` (Clickable), `QuickActionActivity` and `ComplicationTapActivity` (Intent)

### Modifying the tile layout

Edit `OpenHabTileService.buildPageLayout()` (slot positions per layout) and `buildItemButton()`. Tiles use the ProtoLayout builders (`LayoutElementBuilders`, `ModifiersBuilders`, `DimensionBuilders`), not Compose. Use `sp()` for font sizes. See [Wear Tiles docs](https://developer.android.com/training/wearables/tiles).

## Debugging

### Logcat filter

```bash
adb -t <watch_transport_id> logcat -s TileNav TilePos TileActionReceiver TileStateSSE OpenHabRepo \
  VoiceCommandActivity WearDataLayerListener ComplicationService FcmRegistration FcmConfig NotificationHandler
```

Debug-level `AppLog` output is written in debug builds, or always when debug mode is enabled in Watch Settings; it is then visible in the phone's Debug Log screen.

### Test API connectivity

```bash
# Tile page config (same call the watch makes)
curl -s -u "user:pass" "https://your-server/rest/ui/components/wear:tile"

# Items with state
curl -s -u "user:pass" "https://your-server/rest/items?fields=name,label,type,state,category"

# Voice command
curl -s -u "user:pass" \
  -X POST "https://your-server/rest/voice/interpreters" \
  -H "Content-Type: text/plain" \
  -H "Accept-Language: en" \
  -d "turn off bedroom light"
```

### Force tile refresh

```bash
adb -t <watch_transport_id> shell am broadcast -a com.google.android.clockwork.home.action.FORCE_UPDATE_TILES
```

## Translations

The watch and phone apps ship 40 machine-translated languages (folders `values-xx` in each module). `scripts/translate-strings.py` makes them with the Google Cloud Translation API; the translation runs at development time, never in the app, and there is no CI job for it (no API key in CI).

Run it after the English `values/strings.xml` changed:

```bash
GOOGLE_TRANSLATE_API_KEY=<key> ./scripts/translate-strings.py              # both modules, all languages
GOOGLE_TRANSLATE_API_KEY=<key> ./scripts/translate-strings.py --module watch --lang de,fi
./scripts/translate-strings.py --check       # validate placeholders, write the length report, no API call
./scripts/translate-strings.py --self-test
```

- Only strings that are missing in `values-xx` or whose English text changed since the last run are sent. `<module>/translation-source.json` stores the English text of the last run. A second run makes no API call.
- Existing translations are kept, so hand fixes survive. To retranslate a string, delete it from the `values-xx` file. Keys removed from English are removed from all languages.
- Placeholders (`%1$s`), `\n`, tags and the names openHAB, myopenHAB, wearOH, Wear OS and Google are protected. The script exits non-zero if the placeholders of a translation differ from English.
- `build/reports/translations-length.md` lists translations longer than English by more than 30 % (watch) or 50 % (phone) and at least 8 characters. Shorten watch strings that are over 1.5× by hand in the `values-xx` file, then run `--check` again.
- Commit the generated `values-*/strings.xml` and `translation-source.json` per module.
- The JSON file sits in the module folder, not in `res/values/`: the Android resource merger rejects non-XML files there.

## Contributing

- **One branch per change.** Code and docs for a change go on the same branch, which targets `develop` through a pull request ([CI: release flow](CI.md#release-flow)). Never commit to `master`.
- **Read first.** Read the code a change touches before editing it; stay in scope and list anything else you find in the pull request.
- **Build and test before the pull request:**
  ```bash
  ./gradlew :watch:assembleDebug :phone:assembleDebug :watch:assembleRelease :phone:assembleRelease
  ./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest :shared:testDebugUnitTest
  ./gradlew :watch:lintDebug :phone:lintDebug
  ```
  Add or extend unit tests for the behaviour you change ([Tests](#tests)). CI builds the debug apps, runs the unit tests and lint, but not the release build.
- **Device testing.** List the manual checks a change needs in the pull request; they run on the internal-track build.
- **Secrets.** Never read, print or commit `keystore.properties`, `local.properties`, `play-service-account.json` or `*.jks`.
- **Versions.** Don't edit the version codes (CI bumps them). Change `appVersionName` and `releaseNotes` in `gradle.properties` only in a release pull request.
- **Docs.** A change updates the pages that describe the behaviour it changes (features, reference, concepts) and the [Feature Inventory](../concepts/Feature%20Inventory.md); new texts go into `strings.xml` and are translated with the [translation script](#translations).

## Tech Stack Versions

From `gradle/libs.versions.toml` and module build files (current release 1.11.0).

| Component | Version |
|-----------|---------|
| Android Gradle Plugin | 8.11.2 |
| Gradle wrapper | 8.13 |
| Kotlin (+ Compose compiler plugin, serialization plugin) | 2.1.0 |
| KSP | 2.1.0-1.0.29 |
| Compose BOM | 2025.05.01 (Compose UI 1.8.2, Material 3 1.3.2) |
| Wear Compose (material3, foundation, navigation) | 1.5.0 |
| Wear Tiles (tiles, renderer, tooling-preview) | 1.6.0 (ProtoLayout 1.4.0 transitively) |
| Wear complications data source | 1.2.1 |
| wear-phone-interactions / wear-input / wear-remote-interactions (phone) | 1.1.0 / 1.2.0 / 1.1.0 |
| kotlinx-coroutines-guava (watch, tile futures) / concurrent-futures-ktx (phone) | 1.9.0 / 1.1.0 |
| play-services-wearable | 18.2.0 |
| Play In-App Update (phone) | 2.1.0 |
| Hilt / androidx.hilt | 2.53.1 / 1.2.0 |
| Navigation Compose (phone) | 2.8.5 |
| Retrofit (+ kotlinx-serialization converter) | 2.11.0 |
| OkHttp (+ logging, sse) | 4.12.0 |
| kotlinx.serialization JSON | 1.7.3 |
| Coroutines | 1.9.0 |
| Firebase BOM (watch only, firebase-messaging-ktx) | 33.7.0 |
| AndroidX core-ktx / core-splashscreen / activity-compose / lifecycle | 1.15.0 / 1.2.0 / 1.9.3 / 2.8.7 |
| DataStore Preferences (watch) / WorkManager (watch) | 1.1.1 / 2.10.0 |
| security-crypto (phone) | 1.1.0-alpha06 |
| Coil (+ svg) / androidsvg-aar (watch) | 2.7.0 / 1.4 |
| Reorderable (phone) | 3.1.0 |
| google-services plugin | 4.4.2 (declared at root, not applied) |
