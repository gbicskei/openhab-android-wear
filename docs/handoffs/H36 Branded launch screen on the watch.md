---
type: handoff
title: "H36 Branded launch screen on the watch"
id: H36
status: in-progress
priority: P1
area: watch
tags: [handoff, play-policy]
---
# H36 Branded launch screen on the watch

## Goal
When the watch app starts from the launcher, it shows the app icon at 48 × 48 dp on a black background, as required by Google Play's Wear OS app quality guidelines ("branded launch"), so the Play warning "missing app icon on the launch screen" is resolved.

## Context
Google Play flagged the Wear app: at start it does not show a 48 × 48 dp app icon on a black background. The fix has to reach every Play track that carries a flagged version (closed, open, production); with the release flow ([CI](../development/CI.md)) that is the next release, promoted from internal.

Google's guide: [Wear OS splash screen](https://developer.android.com/training/wearables/apps/splash-screen). It uses the AndroidX SplashScreen library: a theme based on `Theme.SplashScreen`, `windowSplashScreenAnimatedIcon` pointing to a layer-list with the launcher icon at `48dp` (round icon) or `36dp` (non-round icon on an icon background), and `installSplashScreen()` in the starting activity before `super.onCreate()`.

## Evidence
- `watch/src/main/res/values/themes.xml` → `Theme.WearOH.Splash` (parent `@android:style/Theme.DeviceDefault`): sets the platform attributes `android:windowSplashScreenBackground` (`@color/background`, `#000000`), `android:windowSplashScreenAnimatedIcon` = `@drawable/ic_wearoh_logo`, `android:windowSplashScreenIconBackgroundColor` = `@color/background`.
- `watch/src/main/res/drawable/ic_wearoh_logo.xml`: a separate grey logo vector, 108 dp (viewport 32), not the launcher icon.
- Launcher icon: `@mipmap/ic_launcher` (`mipmap-anydpi-v26/ic_launcher.xml`, adaptive icon: background `@color/ic_launcher_background` `#FFFFFF`, foreground `@drawable/ic_launcher_foreground`).
- `watch/src/main/AndroidManifest.xml`: `.ui.MainActivity` is the only `MAIN`/`LAUNCHER` activity and uses `@style/Theme.WearOH.Splash`; the application theme is `@android:style/Theme.DeviceDefault`.
- `watch/src/main/java/org/openhab/habdroid/wear/ui/MainActivity.kt` → `onCreate` (~line 72): `super.onCreate(savedInstanceState)` first, no `installSplashScreen()`.
- No `core-splashscreen` in `gradle/libs.versions.toml`; `core-ktx` is `1.15.0`.

## Required changes
1. Add `androidx.core:core-splashscreen` (stable; `1.2.0` at the time of the review) to the version catalog and to `watch/build.gradle.kts`.
2. New `watch/src/main/res/drawable/splash_icon.xml`: a `layer-list` with one centred item `@mipmap/ic_launcher`, width and height `@dimen/splash_screen_icon_size`.
3. `watch/src/main/res/values/dimens.xml`: `splash_screen_icon_size` = `48dp` (the Wear launcher icon is round).
4. `Theme.WearOH.Splash`: parent `Theme.SplashScreen`; `windowSplashScreenBackground` = `@color/background` (black); `windowSplashScreenAnimatedIcon` = `@drawable/splash_icon`; `postSplashScreenTheme` = `@android:style/Theme.DeviceDefault` (the theme `MainActivity` effectively uses after start). Remove the old platform `android:windowSplashScreen*` items.
5. `MainActivity.onCreate`: call `installSplashScreen()` before `super.onCreate(savedInstanceState)`. No keep-on-screen condition (the main screen shows its own loading state).
6. Keep `ic_wearoh_logo` if it is still used elsewhere (About screen, UI); delete it only if nothing references it.

## Acceptance criteria
- [ ] Starting the app from the watch launcher shows the launcher icon, 48 dp, centred on black, then the main screen.
- [ ] After the launch screen, `MainActivity` looks as before (theme, background, no flash of a white or light window).
- [ ] Other entry points (tile, complications, voice assistant, control screens) behave as before.
- [ ] `./gradlew :watch:assembleDebug :phone:assembleDebug :watch:assembleRelease` and `./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest :shared:testDebugUnitTest` pass; `:watch:lintDebug` shows no errors.

## Tests
- No unit test (theme and resources only).
- Manual checks (owner, internal track build): cold start from the launcher (icon 48 dp on black), warm start, start after a reboot; the Play Console pre-launch report no longer lists the warning.

## Out of scope
- The phone app's launch screen (not flagged).
- `VoiceCommandActivity` (`ASSIST` entry) and the other exported activities started from the tile or complications: a launch screen there would delay the action. Revisit only if Google flags them.
- A new app icon design.

## Docs to update
- [Design System](../reference/Design%20System.md): launch screen (AndroidX SplashScreen, launcher icon 48 dp on black, `MainActivity` only).
- [Development](../development/Development.md): `core-splashscreen` in the tech stack versions table.

## Resolution
Branch `fix/h36-branded-launch`.
- `core-splashscreen` added to the version catalog and `watch/build.gradle.kts`.
- New `drawable/splash_icon.xml` (layer-list: `@mipmap/ic_launcher`, centred, `@dimen/splash_screen_icon_size`) and `values/dimens.xml` (`48dp`).
- `Theme.WearOH.Splash`: parent `Theme.SplashScreen`, background `@color/background` (black), icon `@drawable/splash_icon`, `postSplashScreenTheme` `@android:style/Theme.DeviceDefault`; the old platform `android:windowSplashScreen*` items removed.
- `MainActivity.onCreate`: `installSplashScreen()` before `super.onCreate()`.
- `ic_wearoh_logo` kept (used by `AppLogoHeader` and `SpeakDisplayActivity`).
- Review: library raised from `1.0.1` to the current stable `1.2.0` (lint `GradleDependency`); `:watch:lintDebug` report read, no errors.
- Tests: `:watch:assembleDebug :phone:assembleDebug :watch:assembleRelease`, unit tests of all modules and `:watch:lintDebug` pass.
- Manual checks pending (owner, internal-track build): cold start, warm start and start after a reboot show the icon at 48 dp on black; no light flash after the launch screen; tile, complications and voice assistant unchanged; the Play pre-launch report no longer shows the warning.
- Status moves to `done` when the fix is merged into `develop`.
