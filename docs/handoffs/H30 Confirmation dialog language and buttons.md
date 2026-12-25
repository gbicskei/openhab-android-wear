---
type: handoff
title: "H30 Confirmation dialog language and buttons"
id: H30
status: in-progress
priority: P2
area: watch
tags: [handoff]
---
# H30 Confirmation dialog language and buttons

## Goal
One shared confirmation dialog on the watch, with icon-only ✕ / ✓ buttons and its texts in string resources, so it fits the screen and is translated with the rest of the app ([H33](H33%20Watch%20app%20translations%20and%20language%20setting.md), [H35](H35%20Translation%20script%20and%2040%20languages.md)).

## Context
A tester on the openHAB community forum reported that the confirmation question is always English (No/Yes) and its text too large; they suggested icons. The dialog appears when a slot has **Confirmation** on ([Configuration Schema](../reference/Configuration%20Schema.md): `actionConfirmation`, `doubleTapConfirmation`). The same dialog exists twice as copied code (tile tap and double tap).

First package on `feat/translations`; H33 builds on it.

## Evidence
- `watch/src/main/java/org/openhab/habdroid/wear/tile/TileActionReceiver.kt` → `onCreate`, `needsConfirmation` branch (~lines 70–112): `Column` with the label (`titleMedium`), literal `"Are you sure?"` (`bodyMedium`), two `Button`s with `Text("No")` / `Text("Yes")` plus `Icons.Default.Close` / `Icons.Default.Check` at 20 dp.
- `watch/src/main/java/org/openhab/habdroid/wear/tile/QuickActionActivity.kt` → `showConfirmation(label, onConfirm)` (~lines 330–365): the same layout and literals.
- Wear Compose Material 3 `1.5.0` (`gradle/libs.versions.toml`, `wear-compose`) provides `IconButton`, `FilledIconButton`, `FilledTonalIconButton`.

## Required changes
1. One shared composable, e.g. `ConfirmationContent(label, onCancel, onConfirm)` in `watch/src/main/java/org/openhab/habdroid/wear/ui/components/`, used by both activities. Keep each activity's behaviour: `TileActionReceiver` runs `executeCommand(itemName)` then `finish()`; `QuickActionActivity` calls `onConfirm()`; cancel calls `finish()`. Keep `QuickActionActivity`'s opaque background.
2. Icon-only round buttons: cancel `Icons.Default.Close` (tonal), confirm `Icons.Default.Check` (filled, primary). Each icon has a `contentDescription` (screen readers).
3. Strings in `watch/src/main/res/values/strings.xml` (English only; translations come from H35): question "Are you sure?", cancel "Cancel", confirm "Confirm". Use `stringResource(...)`.
4. Label: at most 3 lines, ellipsis, centred. Question: 1 line, ellipsis.

## Acceptance criteria
- [ ] Both confirmation paths show the same dialog from one composable.
- [ ] ✕ and ✓ icon buttons, no button text.
- [ ] ✕ closes without sending; ✓ sends exactly as before (no change to command logic or tile refresh).
- [ ] No dialog string literal left in `TileActionReceiver.kt` or `QuickActionActivity.kt`.
- [ ] `./gradlew :watch:assembleDebug :phone:assembleDebug` and `./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest` pass.

## Tests
- No unit test required (Compose UI only).
- Manual checks (owner): tile tap with Confirmation on, double tap with Double Tap Confirmation on; ✕ sends nothing, ✓ sends once; TalkBack reads "Cancel" / "Confirm".

## Out of scope
- Other watch strings (H33), translations (H35).
- The device-credential prompt for navigation buttons (`PageNavigationActivity`, system UI).

## Docs to update
- [Design System](../reference/Design%20System.md): "Confirmation dialogs" row (one composable, icon-only ✕ / ✓).
- [User Guide](../features/User%20Guide.md): "Yes/No" in the gate opener table and in "Confirm before toggling" → ✕ / ✓.
- [Configuration Schema](../reference/Configuration%20Schema.md): "Yes/No dialog" for `actionConfirmation` and `doubleTapConfirmation` → "confirmation dialog".

## Resolution
Branch `feat/translations`.
- New `ui/components/ConfirmationContent.kt`: label (max 3 lines), question (1 line), `FilledTonalIconButton` ✕ and `FilledIconButton` ✓ with content descriptions. Used by `TileActionReceiver` (sends, then `finish()`) and `QuickActionActivity.showConfirmation` (calls `onConfirm`, keeps the opaque background).
- Strings `confirm_question`, `confirm_cancel`, `confirm_confirm` in `watch/src/main/res/values/strings.xml`, each with a comment.
- Review fixes: an unused import removed from `QuickActionActivity`; doc wording.
- Tests: `:watch:assembleDebug :phone:assembleDebug :watch:testDebugUnitTest :phone:testDebugUnitTest` pass. No new unit test (Compose UI only).
- Manual checks pending (owner): tile tap with Confirmation on and double tap with Double Tap Confirmation on; ✕ sends nothing, ✓ sends once; TalkBack reads "Cancel" / "Confirm". Retake the `attachments/featuretest/ctl_confirm.png` screenshot in the User Guide (it still shows Yes/No).
- Status moves to `done` when `feat/translations` is merged into `develop`.
