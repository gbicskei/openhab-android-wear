---
type: handoff
title: "H31 Live shutter position"
id: H31
status: in-progress
priority: P2
area: watch
tags: [handoff]
---
# H31 Live shutter position

## Goal
While the shutter control screen is open, its ring and percentage follow the item's real position as openHAB reports it, so a slow shutter or garage door shows its travel instead of a fixed value.

## Context
A tester on the openHAB community forum uses the shutter control for a garage door: the commands work, but the position (%) in the ring does not update. Today the screen reads the position once when it opens; UP and DOWN set the ring to 0 % or 100 % at once, whatever the door does; only STOP reads the position again.

The toggle and rotary screens already get live updates: the activity passes [ControlLiveGate](../features/Watch%20App.md) state to the view model, which subscribes to `repository.observeItemState(itemName)` only while the screen is started and not ambient (H25 B2). The shutter screen should do the same.

## Evidence
- `watch/src/main/java/org/openhab/habdroid/wear/ui/control/RollerShutterViewModel.kt`:
  - `loadCurrentState()`: one `repository.getItem(itemName)`; no subscription.
  - `sendUp()` / `sendDown()` (~lines 85–110): set `position = 0f` / `100f` before sending, then `isMoving = false` after the send.
  - `sendStop()`: sends, waits 500 ms, `refreshPosition()` (one more `getItem`).
  - `onRotatePosition(delta)`: local position change, command debounced 500 ms via `sendJob`.
- `watch/src/main/java/org/openhab/habdroid/wear/ui/control/RotaryControlViewModel.kt` → `setLiveUpdates(active)` (~line 215): starts or cancels `sseJob` collecting `repository.observeItemState(itemName)`; `onCleared()` cancels it.
- `watch/src/main/java/org/openhab/habdroid/wear/ui/control/RotaryControlActivity.kt` (~line 55): `liveGate = ControlLiveGate(this)` and `liveGate.active.collect { viewModel.setLiveUpdates(it) }`.
- `watch/src/main/java/org/openhab/habdroid/wear/ui/control/ControlLiveGate.kt`; tests `ControlLiveGateTest.kt`, `RollerShutterViewModelTest.kt`.
- `watch/.../data/repository/OpenHabRepository.kt` → `observeItemState(itemName): Flow<String>` (~line 662): raw state strings (`"42"`, `"UNDEF"`, `"NULL"`, `"42 %"` possible).

## Required changes
1. **Live updates.** `RollerShutterViewModel.setLiveUpdates(active)` like the rotary one: while active, collect `observeItemState(itemName)`; parse the number (strip a unit suffix), clamp to 0–100 and set `position`. Ignore `NULL`, `UNDEF` and anything not numeric. Cancel in `onCleared()`.
2. **Wire the gate** in `RollerShutterActivity` exactly like `RotaryControlActivity` (`ControlLiveGate`, collect `active`).
3. **No fake jumps.** UP and DOWN no longer set the position to 0 / 100; the ring keeps the last reported position and moves as updates arrive. Keep a short "moving" state for the button feedback if the screen uses `isMoving`.
4. **Do not fight the crown.** While a crown change is pending (`sendJob` active) and for about 1 s after its command is sent, ignore incoming positions, so the ring does not jump back to the old value while the user turns.
5. **Keep STOP's refresh** as a fallback for items whose position is not pushed (it reads the position once after STOP).

## Acceptance criteria
- [ ] With the shutter screen open, a position change made elsewhere (Main UI, a rule, the moving shutter) moves the ring and the percentage within a second or two.
- [ ] UP / DOWN no longer jump the ring to 0 % / 100 %; the ring follows the reported position.
- [ ] Turning the crown is not interrupted by incoming updates; after the user stops, the ring follows the server again.
- [ ] No live connection while the screen is stopped or ambient (same gate as the rotary screen).
- [ ] `NULL` / `UNDEF` / non-numeric states leave the ring unchanged.
- [ ] Unit tests extended in `RollerShutterViewModelTest`: live update moves the position, `UNDEF` is ignored, UP/DOWN do not change the position, an update during a pending crown change is ignored, `setLiveUpdates(false)` stops collecting.
- [ ] `./gradlew :watch:assembleDebug :phone:assembleDebug` and `./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest :shared:testDebugUnitTest` pass; `:watch:lintDebug` shows no errors.

## Tests
- Unit tests as listed (fake repository flow, as in `RotaryControlViewModelTest`).
- Manual checks (owner): a real shutter or garage door moving from UP / DOWN; a position change from Main UI while the screen is open; crown turning while the shutter moves; screen off / ambient and back.

## Out of scope
- The tile button's shutter state (already live through the tile's own updates).
- Showing a direction or an animation for movement.
- Items without position feedback (e.g. UP/DOWN only): they keep working as before.

## Docs to update
- [Watch App](../features/Watch%20App.md): RollerShutter section (live position while the screen is open, no jump on UP/DOWN).

## Resolution
Branch `fix/h31-shutter-position`.
- `RollerShutterViewModel.setLiveUpdates(active)`: collects `observeItemState` while active; the number before the first space, clamped to 0–100, sets `position`; non-numeric states (`NULL`, `UNDEF`, `NaN`) are ignored. Cancelled in `onCleared()`.
- `RollerShutterActivity`: `ControlLiveGate` wired as in `RotaryControlActivity`.
- UP / DOWN only set `isMoving`; no jump to 0 % / 100 %.
- Crown: the debounce job stays active 1 s (`CROWN_QUIET_MS`) after the command; live updates are ignored while it runs.
- STOP still re-reads the position after 500 ms.
- Tests: 5 new cases in `RollerShutterViewModelTest` (16 in total, all pass); builds, unit tests of all modules and `:watch:lintDebug` (no errors) pass.
- Review fixes: an unused test import; Watch App (SSE screens list), Feature Inventory and Features mention the live position.
- Manual checks pending (owner): a real shutter or garage door moving from UP / DOWN; a position change from Main UI while the screen is open; crown turning while it moves; screen off / ambient and back.
- Status moves to `done` when the fix is merged into `develop`.
