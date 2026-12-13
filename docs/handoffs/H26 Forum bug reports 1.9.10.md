---
title: "H26 Forum bug reports 1.9.10"
id: H26
status: done
priority: P1
area: watch + phone
tags: [handoff, bugs]
---
# H26 Forum bug reports (1.9.10)

## Goal
Fix the bugs testers reported in the [forum thread](https://community.openhab.org/t/announcing-wear-os-app-for-openhab-testers-needed/169918) (post #124, Xiaomi Watch 5, German locale) that the code confirms.

## Context
The code was verified against `fix/handoff-fixes` @ `90a4830`, and the bugs below also exist in 1.9.10.

| # | Report | Verdict |
|---|--------|---------|
| A | Crown on the rotary control: slow and medium turns do nothing, fast turns jump to "random" values | **Confirmed** (plus a locale bug in the command) |
| B | Complication shows `Ladung 0,8 %%` for the pattern `%.01f %%` | **Confirmed** (also affects tile range values) |
| C | Chosen icons don't show on the watch | **Confirmed** for Material icons with style suffixes |
| D | Phone icon search shows names but no icons after about 2 searches | **Root cause not confirmed**; contributing gaps are confirmed |
| E | "Sync to Watch" never enabled while "Watch config out of sync" is shown | **Confirmed** for setups without a Main Server password |
| F | Empty slot label shows "unknown"; request for items without a label | "unknown" **not reproduced**; "no label" **confirmed impossible** today |

## A. Rotary control: crown and command locale

**Evidence:** `watch/.../ui/control/RotaryControlViewModel.kt` → `onRotate(delta)` (~l.167–191):

- **Small rotations are lost.** Each event's `delta` is scaled with `(delta / 1800f) * range`, rounded to `step` and discarded if the snapped value didn't change. Nothing accumulates across events.
  - With the reporter's range 16–32, step 1, an event needs at least ~56 px to move one step.
  - Crown/bezel events are usually much smaller, so slow and medium turns are dropped. Fast turns produce large single deltas that jump several steps at once, which looks random.
- **German locale breaks the command.** `sendCommand` uses `String.format("%.1f", value)` with the default locale. In German (and many other locales) the command becomes `22,5`, which openHAB can't parse as a number. This affects any non-integer step.
- **No touch input on the arc.** There is no `pointerInput`, so the arc can't be dragged (feature gap).

**Required changes:**

1. **Accumulate the delta.** Keep a `pendingPixels: Float`. Add each event's delta and convert it to whole steps (`steps = (pendingPixels / pxPerStep).toInt()`), keeping the remainder.
2. **Use a fixed pixels-per-step value.** The current 1800 px per full range makes large ranges coarse and small ranges impossibly fine. Use a constant, e.g. 40 px ≈ one detent, so one crown "click" is one step.
   - Optionally scale it so the full range is at most ~2 rotations for very large ranges.
   - Rotary haptics: `View.performHapticFeedback(SEGMENT_FREQUENT_TICK)` per step, if available.
3. **Fix the command locale.** Format commands with `Locale.ROOT` (or `BigDecimal(value).stripTrailingZeros().toPlainString()`), so the decimal separator is always `.`.
   - Check the other places that build commands: `RollerShutterViewModel` and `ColorPickerViewModel` (integers today, so OK); fix any other `String.format` used for commands.
   - Display formatting may stay locale-aware.
4. **Optional:** a drag gesture along the arc that sets the value, using the same debounce.

**Tests:**
- Pure function `stepsFor(pendingPx, pxPerStep)` with remainder handling.
- Command formatting under `Locale.GERMANY` (`22.5`, not `22,5`).

## B. `%%` not unescaped in patterns

**Evidence:** `watch/.../complication/QuantityFormatter.kt` → `extractPatternUnit()` treats everything after the first specifier as the unit.

1. For `"%.01f %%"` the "unit" is the literal string `%%`.
2. With a state without a unit (plain `Number`, `"0.8"`), the `else -> value to targetUnit` branch returns `"0,8 %%"`.
3. The same `QuantityFormatter.format` runs for tile range values (`OpenHabTileService.formatRangeState`) and the complication picker preview (`ComplicationConfigActivity` ~l.295).

The phone's pattern preview uses `String.format`, which renders `%`. So phone and watch disagree.

**Required changes:**

1. In `QuantityFormatter`, unescape `%%` → `%` in the extracted unit. Treat a resulting unit of `%` like the `Dimensionless` percent unit (no conversion).
2. Make the output use the pattern's literal text around the number, not just "number + unit". Example: `"Ladung %.1f %%"` should give `"Ladung 0,8 %"`. At minimum, handle a prefix before the specifier.
3. Keep the decimal separator locale-aware for display (the reporter expects `0,8`).

**Tests:** add `QuantityFormatterTest` cases:
- `"0.8"` + `"%.01f %%"` → `"0,8 %"` (de) / `"0.8 %"` (en)
- `"80 %"` + `"%.0f %%"` → `"80 %"`
- prefix text + `%unit%`

## C. Material icons with style suffixes don't load on the watch

**Evidence:**

- **Phone picker** (`phone/.../ui/tiledesign/components/IconPickerDialog.kt`): "Material" search uses Iconify (`prefix=material-symbols`). Results include style variants like `heat-outline-sharp` and `mode-heat-rounded`, which the picker renders from Iconify. Picks are stored as `material:{name}`.
- **Watch** (`IconResolver` ~l.137) and **phone preview** (`WatchPreview.kt` ~l.651, `ComplicationEditorScreen.kt` ~l.374): they fetch `fonts.gstatic.com/.../materialsymbolsoutlined/{name with - → _}/default/48px.svg`. Google Fonts serves the style as a separate font family, not as a name suffix.
- **Probe (2026-12-12):**
  - `heat_pump`, `mode_heat`, `heat`: HTTP 200
  - `heat_outline_sharp`, `mode_heat_rounded`: HTTP **404**

So any Material icon with an `-outline`, `-rounded` or `-sharp` suffix (a large part of Iconify's material-symbols results) shows in the picker but never on the watch or in the phone preview.

**Required changes:** make the picker and every renderer use the same source.

- Resolve `material:{name}` through Iconify (`https://api.iconify.design/material-symbols/{name}.svg`) in `IconResolver`, `WatchPreview` and `ComplicationEditorScreen`. That is exactly what the picker showed.
- To keep existing configs looking the same, use this order: Iconify first, then gstatic as a fallback, or the other way round.
- Document the choice in [Icons: Icon Sources](../reference/Icons.md#icon-sources).
- Don't change the stored format (`material:` stays valid).

**Tests:** `IconResolverTest`: URL for `material:mode-heat-rounded` → the Iconify URL.

## D. Phone icon search: icons blank after a few searches

**Evidence:**
- `IconPickerDialog` loads up to 60 SVGs per result page. Each is a separate Coil request to `api.iconify.design/{prefix}/{name}.svg`.
- `AsyncImage` has no `error`/`placeholder`, so a failed load leaves the name with a blank box. That matches the report.
- The search query isn't URL-encoded (`"...search?query=$query"`). A query with a space or `&` breaks the request: it either throws (giving "no results") or sends a wrong query.
- Iconify search returns names valid for the prefix (checked live), so wrong names aren't the cause for MDI.
- The exact cause of the blank icons after ~2 searches (rate limiting, Coil cache, cancellation in the lazy grid) isn't visible in code; it needs a log.

**Required changes:**

1. Add an `error` placeholder (first letter or "?") and log Coil failures (`listener(onError = …)`) with the HTTP status. This both shows the cause and makes the state visible.
2. Load icons for a result page with Iconify's batch endpoint, so a page is one request instead of 60:
   - `GET https://api.iconify.design/{prefix}.json?icons=a,b,c`, which returns the SVG bodies
   - render them locally (Coil with `ByteArray` data, or `androidsvg`)
3. URL-encode the query (`URLEncoder.encode(query, "UTF-8")`).
4. Reproduce with the logging from step 1 and record the actual cause in the Resolution.

## E. Sync to Watch disabled without a Main Server password

**Evidence:** `phone/.../ui/setup/SetupViewModel.kt` → `canSendToWatch` (~l.780) requires:

- `connectionStatus == Success` (a Main Server test run in **this** session), or
- `hasStoredPassword` (a **non-blank** main password, ~l.65)

Users whose Main Server needs no Basic auth (a LAN or VPN URL without auth) never have a stored password. So **Sync to Watch** stays disabled on every app start until they press Test Connection again. The "Watch config out of sync" hint appears only for tile edits, which explains why the reporter saw it only there.

**Required changes:**

1. Base the condition on "Main Server URL configured and saved" (stored URL non-blank), not on the password.
2. Keep the other conditions: watch present, app installed, not sending, no version mismatch.
3. If the button is disabled, show the reason under it ("Connect a watch", "Update the watch app", "Configure the server"), so a disabled button isn't silent.

**Tests:** `SetupUiState` tests for `canSendToWatch` with URL + no password → `true`.

## F. Slot label

**Evidence:**

- The phone stores a cleared label as `null` (`TileConfigSheet` ~l.493, `label.ifBlank { null }`).
- The watch falls back to `item.label ?: item.name` (`TileItem.effectiveLabel`, `Item.displayLabel`).
- `"unknown"` appears only as the placeholder item name when a slot has no `item` (`OpenHabRepository` ~l.286), e.g. a navigation button. A normal item slot with an empty label shows the item's label, not "unknown". It may have been a nav slot or an item that failed to load; ask the reporter.
- Neither side can express "no label" today.

**Required changes:**

1. Add a slot field `hideLabel: Boolean = false`:
   - phone: a "Show label" switch in Appearance
   - watch: `IconCompositor` skips the label and uses the extra space for the icon
   - document it in [Configuration Schema: Slot config fields](../reference/Configuration%20Schema.md#slot-config-fields) and add it to the disk cache DTO (lesson from H07)
2. Don't use the `"unknown"` placeholder as a visible label. A nav slot without a label should fall back to the target page label (from `pageLabels`).

**Tests:**
- Disk cache round trip with `hideLabel`.
- The label resolution function (pure) for nav vs. item slots.

## Acceptance criteria
- [ ] A: slow crown turns move one step per detent; no jumps; commands contain `.` in a German locale
- [ ] B: `%.01f %%` renders `0,8 %` (de) on complications, the tile and the picker
- [x] C: a Material icon with a style suffix renders on the watch and in the phone preview
- [ ] D: failed icon loads show a placeholder and are logged; the query is URL-encoded; the root cause is recorded
- [x] E: Sync to Watch is enabled with a Main Server URL and no password
- [x] F: `hideLabel` works end to end; no visible "unknown"
- [ ] Build and unit tests pass

## Out of scope
- Multiple tiles (see [H27 Multiple tiles](H27%20Multiple%20tiles.md))
- Battery work ([H25 Reduce battery drain](H25%20Reduce%20battery%20drain.md))

## Docs to update
- [Watch App: RotaryControl (range / dimmer)](../features/Watch%20App.md#rotarycontrol-range--dimmer), [Complications: Value Formatting](../features/Complications.md#value-formatting), [Icons: Icon Resolution](../reference/Icons.md#icon-resolution), [Phone Companion: Icon Picker](../features/Phone%20Companion.md#icon-picker), [Phone Companion: Home](../features/Phone%20Companion.md#home), [Configuration Schema: Slot config fields](../reference/Configuration%20Schema.md#slot-config-fields)

## Resolution (bundle C, branch `fix/bundle-c`)
This handoff stays `open`: C, D, E belong to bundle P, and F is skipped.
| Item | State | Commit |
|------|-------|--------|
| A rotary crown and command locale | done | `bc1c9ee` |
| B `%%` in patterns | done | `b1648ca` |
| F slot label (`hideLabel`) | skipped | none |
- **A:** crown pixels accumulate (40 px per step) and commands use `Locale.ROOT`. Optional haptics and arc drag not done. Tests: accumulation, `stepsFor`, German-locale command (`RotaryControlViewModelTest`). Manual: check slow, medium and fast crown turns on the watch, and a decimal step item with the watch set to German.
- **B:** `%%` is unescaped and the literal prefix is kept. Tests: 5 new `QuantityFormatterTest` cases (de/en, `%` state unit, prefix). Manual: check a complication with the pattern `%.01f %%` on the watch.
- **F skipped:** it needs bundle T's icon disk cache on master, which isn't merged (master is at `32429de`). Do it after T merges.

## Resolution (bundle P: C, D, E on `fix/bundle-p`)

A, B and F belong to bundle C (not touched here), so the status stays `open` until that bundle lands. Per item: A, B, F open (bundle C); C, D, E as below.

| Item | Status | Commit | Summary |
|------|--------|--------|---------|
| C | done | `7dcd7b3` | Watch `IconResolver`, `WatchPreview` and `ComplicationEditorScreen` load `material:{name}` from Iconify (`material-symbols`), the picker's source. The watch falls back to gstatic for names Iconify doesn't know. Stored format unchanged. Tests: `IconResolverTest` (style variant URL, gstatic fallback) |
| D | done except root cause | `116f11a` | One Iconify batch request per result page (`IconifyIcons.fetchBatch`), SVGs rendered locally, per-icon URL as fallback; first-letter placeholder and a log line with the HTTP status on failure; query URL-encoded. Tests: `IconifyIconsTest`. **Root cause not recorded yet**: needs a phone log (tags `IconPicker`, `IconifyIcons`) after a few searches |
| E | done | `3ebfac6` | `canSendToWatch` needs a saved Main Server URL (`hasStoredServerUrl`) or a successful test, not a password. Home shows the reason under a disabled button. Tests: `CanSendToWatchTest` |

Manual checks still needed:

- C: pick a Material icon with `-rounded`/`-sharp`/`-outline`, sync, and check the tile on the watch and the phone preview.
- D: run 3+ searches in the picker; icons should render. If any stay as letters, send the `IconPicker`/`IconifyIcons` log lines so the cause can be recorded here.
- E: with a Main Server without a password, restart the phone app; Sync to Watch should be enabled without pressing Test Connection.

Tests run: `:watch:testDebugUnitTest :phone:testDebugUnitTest` green (531 tests, 0 failures); both apps assembleDebug/assembleRelease build.

## Status after integration

Merged with bundles T, C, S and P on `fix/integration-bundles`. Done: A, B (bundle C), C, D code, E (bundle P). Open: F (`hideLabel`, unblocked now that bundle T's icon disk cache is merged) and D's root cause (needs a phone log). See the [Handoff Index](Handoff%20Index.md#follow-ups).

## Resolution (follow-ups, branch `fix/followups`)

F is done in `d7436a2`; the handoff is `done` except D's root cause, which stays a pending device check.

- **F:** `hideLabel` (default false) on the slot config (`TileSlotConfig`, `TileItem`, `CachedTileItem` in the disk cache, phone `SlotConfig`/`TileSlotState`). The phone slot sheet has a "Show label" switch in Appearance (on = `hideLabel: false`) and the preview honours it. `IconCompositor.composite`/`fallback` take `hideLabel`; it skips the label, the icon gets the freed space, and the flag is part of the composite cache key and of `TileResourceVersion`. A navigation slot without an item or label shows the target page's label (page uid if the page has none) through the pure `resolveSlotLabel`; the `unknown` placeholder is never shown. Docs: [Configuration Schema: Slot config fields](../reference/Configuration%20Schema.md#slot-config-fields), [Icons](../reference/Icons.md), [Tile Pages](../reference/Tile%20Pages.md), [Phone Companion](../features/Phone%20Companion.md#slot-config-sheet).
- **Tests:** `TileConfigDiskCacheTest` (round trip, old file without the field), `TileWatchSetTest` (`resolveSlotLabel`: configured label, nav page label, page uid fallback, item label/name, item-less non-nav), `IconCompositorTest` (cache key includes `hideLabel`), `TileRenderingTest` (resource version), `TileEditorModelsTest` (DTO round trip). A pixel-level check of the compositor isn't possible: Robolectric's bitmap shadow returns identical bytes.
- **Manual checks pending:**
  - Phone: switch "Show label" off for a slot, save and sync; the preview shows the icon without a label.
  - Watch: that tile slot shows a larger icon and no label; a navigation slot without a label shows the target page's label, not "unknown".
  - D (root cause): run 3+ icon searches in the phone picker; if icons stay as letters, send the `IconPicker`/`IconifyIcons` log lines.
