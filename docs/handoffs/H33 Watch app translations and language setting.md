---
type: handoff
title: "H33 Watch app translations and language setting"
id: H33
status: in-progress
priority: P2
area: watch, shared
tags: [handoff, i18n]
---
# H33 Watch app translations and language setting

## Goal
Every user-visible text of the watch app comes from string resources, the app follows the watch's system language by default (English when a language is missing), and the user can pick a language in the watch Settings. The choice is **one setting shared with the phone app** ([H34](H34%20Phone%20app%20translations%20and%20language%20setting.md)), synced like the theme.

## Context
Owner decisions (2026-12-25):
- 40 languages, the left-to-right languages the openHAB Android app ships; no right-to-left languages yet. Translations are machine-made by [H35](H35%20Translation%20script%20and%2040%20languages.md) and shipped unreviewed. This package only prepares the English source and the mechanism.
- Default: the system language. Missing language or string: English (`values/`).
- One language setting for phone and watch, set from either side.
- Voice commands send `Accept-Language` from `Locale.getDefault().language`, as the openHAB app does; with a per-app language this follows the app language. No separate voice language setting.
- Text length matters: translations run 30–40 % longer than English on a small round screen.

Built on the same branch after [H30](H30%20Confirmation%20dialog%20language%20and%20buttons.md).

Languages and resource folders (Android qualifiers; the same set as the openHAB app, minus right-to-left and `es-rUS`): `af bg ca cs da de el es et fi fr hi hr hu in is it ja ko lb lt lv nb nl pl pt pt-rBR ro ru sk sl sr sv th tl tr uk vi zh-rTW zh-rCN`. `values-zh-rTW` is Traditional Chinese (a plain `values-zh` would be read as Simplified), `values-zh-rCN` Simplified, `values-pt` European Portuguese, `values-pt-rBR` Brazilian.

## Evidence
- `watch/src/main/res/values/strings.xml`: 22 entries; no other `values-*` folder.
- Literals in Kotlin: about 47 passed straight to UI calls and up to ~200 human-readable literals in total (tiles, complications, notifications, view-model status and error texts). Largest: `ui/SettingsActivity.kt`, `ui/voice/VoiceCommandActivity.kt`, `ui/MainActivity.kt`, `tile/OpenHabTileService.kt` (e.g. "No items configured…" ~line 629, ProtoLayout `setText`), `complication/*`, `notification/*`.
- The theme is the model for a shared setting: `shared/.../sync/WatchSettingsPayload.kt` → `theme: String = ""` (Appearance); `watch/.../sync/WatchSettingsDataStore.kt` → `mergeSettings`, `applySettingsFromPhone`, write-back with `writtenAt`; `watch/.../ui/SettingsActivity.kt` → Theme row (`onTheme`, ~line 187) and `ThemeSettingsScreen`.
- `watch/.../data/repository/OpenHabRepository.kt` (~lines 422, 447, 455, 590): `language = Locale.getDefault().language` for voice requests.
- Command and number formatting that must stay language-independent: the `Locale.ROOT` uses from H26 A (rotary commands); see [Watch App](../features/Watch%20App.md).
- minSdk 34: `android.app.LocaleManager` is available.
- The openHAB Android app turns on `androidResources { generateLocaleConfig true }` and `pseudoLocalesEnabled true` (debug).

## Required changes
1. **Shared list of languages.** Add `SupportedLanguages` in `shared/` (BCP-47 tags matching the folders above, e.g. `id` for `in`, `zh-TW` for `zh-rTW`, `zh-CN`, `pt-BR`) with a helper that returns each language's own name (`Locale.forLanguageTag(tag).getDisplayName(locale)`, capitalised). Both apps' pickers use it.
2. **Shared setting.** Add `appLanguage: String = ""` (empty = system language) to `WatchSettingsPayload` (Appearance, next to `theme`), with its DataMap key, merge and write-back exactly like `theme`. Unknown or unsupported tags are treated as empty.
3. **Apply on the watch.** When `appLanguage` changes (from the phone or the watch picker), call `LocaleManager.setApplicationLocales(LocaleList.forLanguageTags(tag))` (empty list for system). Request a tile and complication update afterwards so tile text follows.
4. **Picker.** New "Language" row in watch Settings (below Theme), secondary label the current choice. Screen: "System default" first, then the 40 languages by their own name. Selecting writes the setting (it syncs to the phone).
5. **Extract strings.** Move every user-visible literal in `watch/src/main` into `values/strings.xml` with a short `<!-- where -->` comment per string (button, title, tile text, notification). View models expose resource ids (or a small `UiText` type) instead of building text, so they need no `Context`. Use `<plurals>` for counts and positional placeholders (`%1$s`). Product names (openHAB, wearOH, myopenHAB) and debug-only screens stay literal; mark non-translatable entries `translatable="false"`.
6. **Keep machine values English.** openHAB commands, item states sent to the server, number formats for commands and log messages are not translated.
7. **Length safety.** Every text in fixed space gets `maxLines` with ellipsis (Compose) or `setMaxLines` + ellipsize (ProtoLayout). Keep English source strings short.
8. **Build config.** `androidResources { generateLocaleConfig = true }` and `res/resources.properties` with `unqualifiedResLocale=en-US`; `pseudoLocalesEnabled = true` for the debug build type.

## Acceptance criteria
- [ ] No user-visible string literal left in `watch/src/main` outside debug-only code (spot-check with `grep`, list exceptions in the Resolution).
- [ ] With the watch system language set to a pseudo-locale (`en-XA`), every screen, the tile and the complications show the stretched text without clipping overlapping elements.
- [ ] The Language picker lists "System default" and 40 languages; choosing one changes the app language without a reinstall, and the choice survives a restart.
- [ ] Choosing a language on the watch updates `appLanguage` in the settings DataItem; a value from the phone is applied on the watch.
- [ ] Commands sent to openHAB are unchanged in every language (e.g. a rotary setpoint `21.5` stays `21.5`).
- [ ] Unit tests: `mergeSettings` / payload round trip with `appLanguage`; `SupportedLanguages` tags parse and display names are non-empty.
- [ ] `./gradlew :watch:assembleDebug :phone:assembleDebug` and `./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest` pass.

## Tests
- Extend the existing settings merge tests (`WatchSettingsMergeTest`) and add a `SupportedLanguages` test in `shared/`.
- Manual checks (owner): pseudo-locale walk-through of every screen, tile and complication; German and Finnish (long) once H35 has generated them; picker change from the watch reaches the phone (after H34).

## Out of scope
- Translations themselves (H35). The phone app (H34). Right-to-left languages. Play Store listing and release notes (stay English). Debug screens.

## Docs to update
- [Watch App](../features/Watch%20App.md): Settings → Language.
- [Connection](../concepts/Connection.md): `appLanguage` in the settings DataItem.
- [User Guide](../features/User%20Guide.md): a short "Language" section (system default, picker, shared with the phone).
- [Feature Inventory](../concepts/Feature%20Inventory.md): language setting row.
## Resolution
Implemented on `feat/translations` (uncommitted). `SupportedLanguages` (shared), `appLanguage` in the settings payload and watch DataStore (merge, restore, write-back), `AppLanguage` (LocaleManager plus tile and complication refresh), Language row and picker, `UiText` for view-model texts, about 150 strings in `values/strings.xml`, `generateLocaleConfig`, `resources.properties`, debug pseudo-locales. Build and unit tests pass; the pseudo-locale walk-through and the on-device language switch are still manual checks for the owner.

Literals left in `watch/src/main` on purpose:
- Product names: "openHAB" (logo content description, audio notification title, speak display default title), "wearOH" (notification fallback title).
- Tile back arrow `←` and the "–" / "…" placeholders; `?` fallback glyph in `IconCompositor`.
- `PresetColor` names in `ColorPickerViewModel`: never shown.
- "Connection failed" fallback in `OpenHabComplicationService`: matched by text to pick the short error ("No conn"), so it stays English.
- `NotConfiguredException("Not set up")`: exception message for logs; the Main screen shows the translated `main_not_set_up`.
- Server-sent text (item labels, notification texts, voice interpreter answers and server error messages) is shown as received.
- Log messages, item states, commands, units and number formats for commands.

Review fixes:
- Traditional Chinese uses `values-zh-rTW`: Android treats a plain `values-zh` as Simplified, so a device set to Traditional Chinese would not pick it. Updated `SupportedLanguages` (comment), this page and H35.
- Removed 12 unused strings (lint `UnusedResources`: e.g. `voice_command`, `server_settings`, `manual_setup`) so they are not translated 40 times; added "where" comments to the remaining older strings; `...` replaced by `…` (lint `TypographyEllipsis`).
- Checked: number display (`String.format` without locale in tile, complication and rotary display) follows the app language on purpose; command formatting keeps `Locale.ROOT`.

Manual checks pending (owner): pseudo-locale `en-XA` walk-through of every screen, the tile and the complications; a language change from the picker reaching the running tile and complications; `Accept-Language` of a voice command after a change; text drawn into tile icon bitmaps (`IconCompositor`) has no length handling yet.

Status moves to `done` when `feat/translations` is merged into `develop`.
