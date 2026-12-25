---
type: concept
title: Feature Inventory
tags: [concept, index]
source: watch/, phone/, shared/
depends_on:
  - "concepts/Connection.md"
  - "development/Version Sync.md"
  - "features/Complications.md"
  - "features/Notifications.md"
  - "features/Phone Companion.md"
  - "features/Voice Assistant Setup.md"
  - "features/Voice Commands.md"
  - "features/Watch App.md"
  - "project/MobileAudio Binding.md"
  - "reference/Configuration Schema.md"
  - "reference/Icons.md"
  - "reference/Tile Pages.md"
reviewed: 2026-12-21
---
# Feature Inventory

Every user-facing feature found in the code as of release 1.9.10, with the class that implements it. Descriptions live in the linked notes; [Features](Features.md) is the narrative overview.

## Tile

See [Tile Pages](../reference/Tile%20Pages.md), [Configuration Schema](../reference/Configuration%20Schema.md), [Icons](../reference/Icons.md).

| Feature | Class |
|---------|-------|
| Tile "wearOH Items" with 1–7 buttons per page | `OpenHabTileService` |
| Seven layout geometries computed from screen size (74dp / 64dp buttons) | `OpenHabTileService.computePositions` |
| Logo + live/offline dot, hidden on < 225dp screens with layout ≥ 5 | `OpenHabTileService.buildPageLayout` |
| Mic pill on main page when voice is enabled | `buildMicButton`, `VoicePreferenceStore` |
| Back pill on sub-pages | `buildBackButton` |
| Empty-state message | `buildEmptyState` |
| Multi-page navigation via `LoadAction` | `OpenHabTileService`, `TileItem.isPageNavigation` |
| Device-credential-gated page navigation | `PageNavigationActivity` |
| Current page persisted, reset to main on tile leave | `TilePreferenceStore`, `onTileLeaveEvent` |
| Nav button state: `stateItem` > own state > aggregate | `onTileResourcesRequest` |
| State display color / value / none | `ValueDisplay`, `IconState` |
| Invert state | `TileItem.invertValue` |
| Separate state item and action item | `TileItem.valueItem`, `commandItemName` |
| Toggle and fixed command, optional confirmation (✕ / ✓) | `TileActionReceiver` |
| Optimistic cache update after a command (Dimmer 100/0) | `TileActionReceiver` |
| Contact items are display-only | `routeTileTap` |
| Auto routing to rotary / color / shutter / choice screens (pure, table-tested) | `TapRouting.kt` (`routeTileTap`), `buildItemClickable` |
| Forced toggle bypasses rotary and choice picker | `TileItem.isForcedToggle` |
| Double tap (350ms) with secondary item, action, command, confirmation, haptic | `QuickActionActivity` |
| Double-tap item state on the button (color or value) | `doubleTapStateDisplay` |
| Complement action for Dimmer / Color / Rollershutter (auto: single tap opens the control, double tap toggles; persisted in the disk cache) | `TileItem.hasComplementAction`, `routeQuickActionPrimary` |
| Rollershutter toggle UP/DOWN at 50% | `QuickActionActivity.executeToggle` |
| Range state formatting with pattern and unit conversion | `formatRangeState`, `QuantityFormatter` |
| Group state derived from members | `Item.isActive` |
| Command/toggle taps never gated on liveness; retry with backoff; status dot blinks while sending, "Failed" toast | `routeTileTap`, `CommandRetryPolicy`, `TileActionReceiver` |
| Dimmed icons until states load | `ItemCache.statesLoaded` |
| Tile renders from cache first; states refresh in the background | `OpenHabTileService.refreshPageStatesInBackground` |
| Icon disk cache (raw + composited, ~2 MB LRU, cleared on reload) | `IconDiskCache` |
| SSE for the current page only, polling fallback | `TileStateEventSource` |
| Inline state refresh scoped to the current page | `OpenHabRepository.refreshStates` |
| Warm start from disk | `TileConfigDiskCache`, `ItemCache` |
| Explicit reload (phone Sync, watch Reload Items, `/openhab/reload`) | `OpenHabRepository.clearAndReload` |
| Icons from openHAB, Iconify, Material Symbols | `IconResolver` |
| Composited icon (ring, glow, tint, label unless `hideLabel`, state text), WebP, cached, "?" fallback with 5s retry | `IconCompositor` |
| Per-slot resource IDs, nav buttons included (same item or nav target in several slots) | `iconResourceId`, `onTileResourcesRequest` |
| Five themes, picker on tile long-press | `TileTheme`, `ThemePickerActivity` |
| Screen width reported to the phone preview | `WatchStatusWriter.writeScreenWidthDp` |
| Multi-user namespaces | `CredentialStore.tileNamespace`, `SyncConstants.tileNamespace` |

## Watch App and Control Screens

See [Watch App](../features/Watch%20App.md).

| Feature | Class |
|---------|-------|
| Launcher menu: Setup on Phone, Reload Items, Settings, About | `MainActivity`, `MainViewModel` |
| Server status dot via `ping()` | `AppLogoHeader`, `MainViewModel.checkServerConnection` |
| "Setup on Phone" opens the phone app (`/openhab/open-app`) | `MainActivity` |
| `POST_NOTIFICATIONS` request on launch | `MainActivity` |
| FCM token re-registration on resume | `FcmRegistrationWorker.scheduleIfNeeded` |
| Rotary control: bezel (40 px per step, accumulated), step snap, 500ms debounce, pattern/unit formatting, SSE | `RotaryControlActivity` / `ViewModel` |
| Color picker: 10 presets, bezel brightness, On/Off, 400ms debounce | `ColorPickerActivity` / `ViewModel` |
| Roller shutter: Up/Stop/Down, bezel position, 500ms debounce, live position while open | `RollerShutterActivity` / `ViewModel` |
| Choice picker: command options (state options fallback), closes after the send completes | `ChoicePickerActivity` / `ViewModel` |
| Toggle control (complications), SSE, closes after the send completes | `ToggleControlActivity` |
| Shared control styling in the theme color | `ControlScreenComponents` |
| Per-item SSE state stream | `OpenHabRepository.observeItemState` |
| Language setting (device language, English or 40 translations, shared with the phone via `appLanguage`) | `SupportedLanguages`, `AppLanguage`, `SettingsActivity` |
| Phone: Language picker on the Home screen (works without a watch), shared with the watch; phone strings in resources | `AppLanguage` (phone), `LanguageHolder`, `UiText`, `LanguageScreen`, `LanguageViewModel` |
| Settings: Voice, Notifications, Theme, Debug Mode status; changes written back to the settings DataItem | `SettingsActivity`, `WatchSettingsDataStore.updateSettings` |
| About: version, user key, config version | `AboutActivity` |
| ADB credential injection (debug builds only) | `DebugSetupActivity` (`watch/src/debug`) |
| Grid preview debug screen (debug builds only) | `GridPreviewActivity` (`watch/src/debug`) |
| Debug logging, published to the phone in debug mode | `AppLog`, `DebugLogWriter` |

## Voice

See [Voice Commands](../features/Voice%20Commands.md), [Voice Assistant Setup](../features/Voice%20Assistant%20Setup.md).

| Feature | Class |
|---------|-------|
| Voice command UI with level ring and partial results | `VoiceCommandActivity`, `VoiceCommandViewModel` |
| Interpreter call with error parsing | `OpenHabRepository.sendVoiceCommand`, `VoiceCommandException` |
| Read-aloud via built-in TTS (≤ 200 chars) | `TtsManager` |
| Read-aloud via Google Cloud TTS (≤ 300 chars) | `ServerTtsPlayer` |
| Auto-dismiss after speech or 2s | `VoiceCommandScreen` |
| System assistant integration (long-press Home) | `OpenHabVoiceInteractionService` / `Session` / `SessionService` |
| Assistant auto-registration on start, boot and update | `AssistantRegistrar`, `AssistantBootReceiver` |
| Assistant status/register messages | `WearDataLayerListenerService` |
| Remote TTS test from the phone | `PATH_TTS_TEST` handler |

## Complications

See [Complications](../features/Complications.md).

| Feature | Class |
|---------|-------|
| Data source "wearOH Item" (4 types, 300s updates) | `OpenHabComplicationService` |
| Item picker when adding a complication | `ComplicationConfigActivity` / `ViewModel` |
| Per-instance item mapping, removed on deactivation | `ComplicationPreferenceStore` |
| "Setup" prompt for unconfigured complications | `buildConfigPrompt` |
| Short error texts (Auth err, Not found, Timeout, No conn) | `buildErrorData` |
| Per-type titles/patterns, ranged min/max, active/inactive icons | `WearComplicationConfig` |
| Monochrome icon rendering by state | `resolveIconToBitmap` |
| Value formatting (transformedState, options, units, patterns) | `ComplicationValueFormatter` |
| Unit conversion (metric prefixes, °C/°F/K, `%unit%`) | `QuantityFormatter` |
| Tap routing to control screens, read-only → detail | `ComplicationTapActivity` |
| Fresh-value detail screen | `ComplicationDetailActivity` |
| Refresh after commands and phone reload | `ComplicationRefresher` |
| Complication document cached in memory and on disk (dropped on reload); items shared for 30s across complications | `OpenHabRepository.getComplicationConfigs` / `getItemForComplication`, `TtlCache` |
| Legacy `wearTile` metadata discovery | `OpenHabRepository.getComplicationItems` |

## Notifications

See [Notifications](../features/Notifications.md), [MobileAudio Binding](../project/MobileAudio%20Binding.md).

| Feature | Class |
|---------|-------|
| Runtime Firebase config from the binding | `FcmConfigWorker`, `FcmClientConfig` |
| FirebaseApp init and project switching | `FirebaseInitializer`, `OpenHabWearApp` |
| Token registration (forced / if needed) | `FcmRegistrationWorker` |
| Message receive, token refresh, hide notification | `FcmMessageListenerService` |
| Visual notifications with priority colors | `NotificationHandler.showNotification` |
| Read-aloud gated by setting and min priority | `NotificationHandler` |
| `audio-tts` always-speak path | `NotificationHandler.playTtsWithUnmute` |
| `audio-sink` authenticated download and playback | `AudioUrlPlayer` |
| Chime before audio (5s timeout), temporary ringer unmute | `NotificationHandler` |
| Foreground playback service | `AudioPlaybackService` |
| On-screen text during playback | `SpeakDisplayActivity` |
| Notification preferences | `NotificationPreferenceStore` |
| Speakerless detection | `FEATURE_AUDIO_OUTPUT`, `WatchSettingsDataStore.hasSpeaker` |
| Push readiness check (phone) | `ConnectionTester.checkFcmReady` |

## Phone Companion

See [Phone Companion](../features/Phone%20Companion.md), [Connection](Connection.md), [Version Sync](../development/Version%20Sync.md).

| Feature | Class |
|---------|-------|
| Home: watch status chip (Bluetooth / Cloud / Synced), version + user key | `HomeScreen`, `PhoneDataLayerSender.watchConnectionState` |
| "wearOH not installed" detection (capability `openhab_watch_app`, `FILTER_ALL`) with Open Play Store on watch | `PhoneDataLayerSender.isWatchAppInstalled`, `HomeScreen.openWatchPlayStore` |
| Watch outdated banner and sync gating | `WatchOutdatedBanner`, `VersionCompat` |
| Phone self-update (Play IMMEDIATE) | `MainActivity.checkForAppUpdate` |
| Content Design gated on Config Server readiness | `HomeScreen` |
| Sync to Watch (credentials + reload) | `SetupViewModel.sendToWatch` |
| Config out-of-sync detection | `SetupViewModel.checkConfigSync`, `ConnectionTester.fetchConfigVersion` |
| User key, watch device name | `PhoneCredentialStore` |
| Main Server, Config Server and Google TTS key tests | `ConnectionTester` |
| Save & Sync with "Save anyway" (saves first, then syncs; version-gated) | `SetupViewModel.sendToWatch` / `forceSave` |
| Encrypted credential storage | `PhoneCredentialStore` |
| "Allow watch to use this server" (local/cloud race on the watch) | `setWatchUseLocalServer`, `ServerSelector` |
| DNS pre-resolution sent to the watch | `PhoneDataLayerSender.resolveServerIps`, `CachingDns.seedCache` |
| Deep links from the watch | `PhoneWearListenerService` |
| Phone accent follows the watch theme | `ThemeHolder`, `OpenHabWearPhoneTheme` |
| Tile designer: pages (add, duplicate, rename, delete, reorder) | `PageCarousel`, `TileDesignViewModel` |
| Tile designer: layouts 1–7 | `LayoutSelector` |
| Tile designer: watch preview with live SSE states and drag-swap | `WatchPreview`, `TileDesignViewModel.startSse` |
| Tile designer: hidden-slot warning | `TilePageState.hiddenSlotCount` |
| Tile designer: item picker (item / navigate), icon picker (MDI, Material, openHAB) | `ItemPickerDialog`, `IconPickerDialog` |
| Tile designer: slot config sheet | `TileConfigSheet` |
| Tile designer: preview-only theme with hint | `ThemeSelector` |
| Tile designer: auto-save with `configVersion` bump | `TileDesignViewModel.savePage`, `TileApiService` |
| Tile designer: import from `wearTile` metadata | `importFromMetadata` |
| Complication editor (10 slots, per-type config, read-only, import) | `ComplicationEditorScreen`, `ComplicationViewModel`, `ComplicationConfigSheet` |
| Watch Settings: instant DataItem writes | `WatchSettingsViewModel`, `WatchSettingsDataItemClient` |
| Voice settings and remote TTS test | `WatchSettingsScreen` |
| Notification settings (when push is ready) | `WatchSettingsScreen` |
| Watch theme selection | `WatchSettingsViewModel.setTheme` |
| Debug mode toggle | `WatchSettingsViewModel.setDebugMode` |
| Server backup and restore of settings | `ServerBackupRepository` |
| Watch voice-assistant status, Register, adb command with copy (Misc) | `AssistantSetupSection`, `AssistantSetupViewModel` |
| Debug log (phone + watch, 24h, filter, pause, export, clear) | `DebugLogScreen`, `DebugLogReader`, `DebugLogPersistence` |
| Version handshake | `PATH_VERSION_*`, `WatchVersionHolder` |

## Inactive Code

None known. The unreachable code listed by the 1.9.10 audit was removed or wired in (assistant status, watch-app-installed detection) in 1.10.0.

## Known Issues

Open issues and limitations.

| Issue | Where |
|-------|-------|
| Phone icon picker: root cause of blank icons after a few searches not confirmed (placeholder, logging and batch fetch are in) (a phone log with `IconPicker`/`IconifyIcons` lines helps) | `IconPickerDialog`, `IconifyIcons` |
| Debug mode stays on until turned off; it publishes the debug log every 2s (an automatic switch-off is not decided yet) | `AppLog`, `DebugLogWriter` |
| Remote FCM registration through myopenHAB unverified (whether `/mobileaudio/*` is reachable through the cloud relay) | `FcmConfigWorker`, `FcmRegistrationWorker` |
| One wearOH tile only; several tiles (one per page) are requested but not built | `OpenHabTileService` |
| The phone keeps its settings DataItem after the watch applied it: the watch uses it as a restore source when it has none of its own | `WatchSettingsDataItemClient` |
