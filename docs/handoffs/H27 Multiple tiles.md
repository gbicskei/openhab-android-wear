---
type: handoff
title: "H27 Multiple tiles"
id: H27
status: open
priority: P3
area: watch + phone
tags: [handoff, feature, needs-decision]
---
# H27 Multiple tiles

## Goal
Users can add more than one wearOH tile to the carousel, each showing a different page (for example one per room), so they swipe between tiles instead of navigating through a main page.

## Context
Feature request from the [forum thread](https://community.openhab.org/t/announcing-wear-os-app-for-openhab-testers-needed/169918), post #127.

Today the watch manifest declares a single tile service (`OpenHabTileService`, "wearOH Items"). It shows `main` plus sub-pages via navigation buttons ([Tile Pages](../reference/Tile%20Pages.md)). A tile service class appears once in the carousel, so more tiles need more declared services.

## Decision needed
- **A (recommended): a fixed number of extra tile services.** For example `PageTile1Service`…`PageTile4Service`, subclasses of a shared tile implementation, each pinned to a page chosen in the phone tile designer ("Show as separate tile").
  - Services whose page isn't assigned are disabled through `PackageManager.setComponentEnabledSetting`, so they don't clutter the tile picker. Note that changing component state can briefly restart the app process.
- **B: one service, a page chooser in tile config.** The tile's `PROVIDER_CONFIG_ACTION` (currently the theme picker) also lets the user pick the page for that tile instance. This only works if the platform lets one service be added several times, which Wear OS doesn't support for tiles, so B is unlikely to be possible. Verify before choosing it.

## Required changes (option A)
1. **Shared tile logic.** Refactor `OpenHabTileService` into an abstract base with `abstract val tileKey: String` (`main`, `t1`…`t4`). Per-tile state lives in `TilePreferenceStore` under that key:
   - current page
   - the tile's root page (for `main` the root is `main`; for `tN` it's the assigned page)
2. **Per-tile SSE and visibility.** `TileStateEventSource` becomes per-tile, or is keyed by tile, so two visible-in-history tiles don't fight over the watched set. Coordinate with H25 (battery drain, done: tile SSE only in the bounded live window); only the visible tile may hold SSE.
3. **Config schema.** Add `tileSlot: Int?` (1–4) to the page config, written by the phone designer. The watch maps assigned pages to the `tN` services. Document it in [Configuration Schema: Page config fields](../reference/Configuration%20Schema.md#page-config-fields).
4. **Phone designer.** On the page carousel, add "Show as separate tile" with slot assignment (max 4), and a hint that the user must then add the tile on the watch.
5. **Manifest.** Declare 4 extra tile services with distinct labels ("wearOH 1"…, or the page label via `TileService` metadata if supported) and a preview. Keep them disabled by default; enable them once a page is assigned.
6. **Back navigation.** On a separate tile, "back" returns to that tile's root page, not to `main`.

## Acceptance criteria
- [ ] Assigning a page to tile 1 in the designer makes "wearOH 1" available in the watch tile picker; it shows that page
- [ ] Unassigned extra tiles don't appear in the tile picker
- [ ] Two wearOH tiles in the carousel each keep their own page and state; only the visible one holds SSE
- [ ] Build and unit tests pass

## Out of scope
- Dynamic tile count beyond the declared services

## Docs to update
- [Tile Pages](../reference/Tile%20Pages.md), [Configuration Schema](../reference/Configuration%20Schema.md), [Phone Companion: Tile Designer](../features/Phone%20Companion.md#tile-designer), [Features: 1. Wear OS Tile](../concepts/Features.md#1-wear-os-tile)
