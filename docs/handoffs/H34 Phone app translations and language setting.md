---
type: handoff
title: "H34 Phone app translations and language setting"
id: H34
status: open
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
