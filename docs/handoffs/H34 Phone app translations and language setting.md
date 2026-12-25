---
type: handoff
title: "H34 Phone app translations and language setting"
id: H34
status: in-progress
priority: P2
area: phone
tags: [handoff, i18n]
---
# H34 Phone app translations and language setting

## Goal
Every user-visible text of the phone companion comes from string resources, the app follows the phone's system language by default (English when missing), and the user can pick the language in the phone app. The choice is the **same setting as the watch's** ([H33](H33%20Watch%20app%20translations%20and%20language%20setting.md)).

## Context
Same owner decisions as H33 (40 languages, system default, English fallback, one shared setting, machine translations by [H35](H35%20Translation%20script%20and%2040%20languages.md), mind text length).

Mechanism (owner, 2026-12-25): no AppCompat. The phone app has a single activity, so a small wrapper applies the stored language; on Android 13+ it also calls `LocaleManager`, so the system "App languages" screen and the in-app choice stay in step.

**Order:** on `feat/translations` after H33, which adds `appLanguage` and `SupportedLanguages` in `shared/`. Use them; change `shared/` only if H33 left a gap, and say so in the Resolution.

## Evidence
- `phone/src/main/res/values/strings.xml`: 16 entries; no other `values-*` folder.
- About 194 literals passed straight to UI calls, up to ~370 in total. Largest: `ui/tiledesign/components/TileConfigSheet.kt` (38), `ui/setup/SetupScreen.kt` (33), `ui/complications/ComplicationConfigSheet.kt` (29), `ui/watchsettings/WatchSettingsScreen.kt` (21), `ui/tiledesign/TileDesignScreen.kt` (21), `ui/home/HomeScreen.kt` (17).
- One activity: `phone/.../MainActivity.kt` (`ComponentActivity`); application class `PhoneCompanionApp.kt`. No AppCompat dependency. minSdk 30.
- Theme as the model for a shared setting: `phone/.../sync/ThemeHolder.kt` (watch-side change → `PhoneCredentialStore.saveSelectedTheme`), `phone/.../sync/WatchSettingsDataItemClient.kt`, Watch Settings screen sections (`SettingsSection.THEME`, `WatchSettingsScreen.kt` ~lines 83–84, 224).

## Required changes
1. **Extract strings** from `phone/src/main` into `values/strings.xml`, with a short `<!-- where -->` comment per string. View models return resource ids or a small `UiText` type. `<plurals>` for counts, positional placeholders. Product names and the debug screens (`ui/debug`, `src/debug`) stay literal; non-translatable entries `translatable="false"`.
2. **Store and apply.** Persist `appLanguage` (empty = system) in `PhoneCredentialStore`. Apply it in `MainActivity.attachBaseContext` and for application-context strings (notifications, services) via a configuration context; on API 33+ also `LocaleManager.setApplicationLocales`, and read back a change made in the system "App languages" screen at start.
3. **Sync.** Write the choice into the settings DataItem as `appLanguage` (like the theme); a change from the watch updates the phone store and recreates the activity, like `ThemeHolder`.
4. **Picker.** A "Language" entry reachable from the home screen's settings area (e.g. a new section in Watch Settings titled "Language", subtitle "Phone and watch"): "System default" first, then the 40 languages by their own name from `SupportedLanguages`.
5. **Keep machine values English:** item names, commands, REST paths, JSON written to `wear:tile` components, log text.
6. **Length safety:** `maxLines` + ellipsis on chips, tabs, list rows and buttons in the tile designer and settings; no fixed-width text.
7. **Build config:** `generateLocaleConfig = true`, `res/resources.properties` with `unqualifiedResLocale=en-US`, `pseudoLocalesEnabled = true` for debug.

## Acceptance criteria
- [ ] No user-visible string literal left in `phone/src/main` outside debug screens (exceptions listed in the Resolution).
- [ ] With the pseudo-locale `en-XA` every screen renders without clipped or overlapping controls.
- [ ] Choosing a language in the phone app switches it immediately and reaches the watch; a choice on the watch switches the phone app.
- [ ] On Android 13+, a change in the system "App languages" screen is reflected in the in-app picker.
- [ ] Tile JSON saved to the server is identical before and after (no translated values in server data).
- [ ] `./gradlew :watch:assembleDebug :phone:assembleDebug` and `./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest` pass.

## Tests
- Unit test for the stored-language round trip and the system-vs-explicit resolution.
- Manual checks (owner): pseudo-locale walk-through; picker on Android 12 and 13+; phone ↔ watch sync both directions.

## Out of scope
- Translations (H35). The watch app and `shared/` (H33). Right-to-left. Play Store listing and release notes. Debug screens.

## Docs to update
- [Phone Companion](../features/Phone%20Companion.md): Language entry.
- [User Guide](../features/User%20Guide.md): the "Language" section from H33 (phone side).
- [Feature Inventory](../concepts/Feature%20Inventory.md).

## Resolution
Done on `feat/translations`; status moves to `done` when merged into `develop`. `shared/` was not changed.
- Strings: about 330 entries and 3 plurals in `phone/src/main/res/values/strings.xml`, each with a "where" comment. View models return `UiText` (new `util/UiText`); connection and send errors are `LocalizedException`s that carry a `UiText`.
- Language: `util/AppLanguage` keeps the choice in a plain preferences file (needed in `attachBaseContext` before Hilt; not secret) and `PhoneCredentialStore.appLanguageState` exposes it. Android 13+: `LocaleManager` wins at start (system "App languages" screen); the change is written to the DataItem. Before 13: `attachBaseContext` wrapper in the activity and application, `recreate()` on change.
- Sync: `appLanguage` is part of every payload the phone writes; `LanguageHolder` applies a watch change (ignores the phone's own item).
- Picker: Watch Settings → Language. Build: `generateLocaleConfig`, `resources.properties`, pseudo-locales in debug. Test: `AppLanguageTest`.
Left as is:
- Debug screens, and the "Debug Log" card on Home.
- Config key names in the complication sheet (`SHORT_TEXT`, `title`, `text`, `min`, `max`, `monochromaticImage`, `activeIcon`) and the format-pattern examples (`%.0f°C`, `Temperature: %.1f °C`): they mirror the server config.
- Default page label "Main" and the backup item label (server data); HTTP error details in `ApiException`/`BackupApiException`; the spoken Google/system TTS test sentences (spoken in the voice's language).
- Restoring a backup without `appLanguage` keeps the current language.
Manual checks pending (owner): `en-XA` walk-through, picker on Android 12 and 13+, phone ↔ watch both directions. The Language entry is inside Watch Settings, which is enabled only while a watch is connected.

Review fixes:
- `AppLanguage.prefs()` used `context.applicationContext`, which is still null inside `Application.attachBaseContext`, where `wrap()` runs. On Android 11 and 12 that would have crashed the app at every start. It now uses the passed context.
- Count messages reworded so they read correctly in every language without plurals (`td_imported`, `td_slots_used`, `cmp_slots_count`, `cmp_all_configured`, `cmp_imported_skipped`; lint `PluralsCandidate`).
- Removed 2 unused strings (`home_debug_log`, `slot_double_tap_confirmation_help`); `...` replaced by `…`.
- The watch's voice test sentence is now `translatable="false"`, the same as the phone's: both are spoken by the chosen voice (default `en-US`).

Open (owner decision): the Language card is inside Watch Settings, which is only enabled while a watch is connected. Without a watch, the phone language can only be changed in the system "App languages" screen (Android 13+); on Android 11 and 12 not at all.

Manual checks pending (owner): pseudo-locale `en-XA` walk-through; picker on Android 12 and 13+ (start the app on Android 12 once to confirm the startup fix); a change in the system "App languages" screen; phone ↔ watch sync in both directions.

Status moves to `done` when `feat/translations` is merged into `develop`.
