---
type: reference
title: Tile Pages
tags: [reference]
migrated-from: docs/tile-pages.md
---
# Tile Pages Design

## Overview

The wearOH tile (`OpenHabTileService`, label "wearOH Items") shows one page at a time: the `main` page plus any number of named sub-pages reached via navigation buttons. Each page has its own layout (1–7 button slots). Pages are `wear:tile-page` documents on the server; see [Configuration Schema](Configuration%20Schema.md) for the format.

![main page](../attachments/main_page.png)

## Layout

### Main Page

```
┌──────────────────────────┐
│        [logo] ●          │  ← wearOH logo + connection dot
│                          │
│   [item]        [item]   │
│   [item] [item] [item]   │  ← 1–7 slots (layout-specific geometry)
│   [item]        [page→]  │
│                          │
│          [mic]           │  ← voice button (only if voice commands enabled)
└──────────────────────────┘
```

### Sub-Page

```
┌──────────────────────────┐
│        [logo] ●          │
│                          │
│   [gate]  [lock]  [door] │  ← 1–7 slots
│                          │
│          [ ← ]           │  ← back button (always present on sub-pages)
└──────────────────────────┘
```

![control page](../attachments/control_page.png)

### Fixed overlays

All elements are absolutely positioned overlays inside one full-screen `Box`; title and bottom button do not shift the item grid.

| Element | Details |
|---------|---------|
| Logo | `app_logo_gray.svg`, 36×36dp, centered at y=22dp. Page labels are not rendered on the watch. |
| Connection dot | 5dp, at the logo's lower-right. Green `#4CAF50` when live, red `#F44336` otherwise (see [Live vs. offline](#live-vs-offline)). |
| Title hiding | Logo and dot are hidden when screen width < 225dp and layout ≥ 5 (keeps tap targets large). |
| Mic button | Main page only, and only when voice commands are enabled. 48×28dp pill, `#333333`, 16px mic icon (`ic_mic.svg`). Launches `VoiceCommandActivity`. When hidden, main-page buttons shift 10dp down. |
| Back button | Every sub-page. Same pill with a white "←" (16sp). Returns to `main`. |
| Empty state | Main page with no slots shows the logo and "No items configured. Use the phone companion app to set up your tile." An empty sub-page renders only logo + back button. |

### Slot geometry

Positions are computed from the screen size (`deviceConfiguration.screenWidthDp/HeightDp`, fallback 226dp). The page `layout` value (clamped 1–7) drives the geometry, not the number of filled slots, so empty slots keep their place.

| Layout | Button | Arrangement (slot numbers) |
|--------|--------|----------------------------|
| 1 | 74dp | `1` at screen center |
| 2 | 74dp | `1` left, `2` right on the center line, 4dp gap |
| 3 | 74dp | `1` left and `3` right at `centerY + 0.42×btn`; `2` centered at `centerY − 0.42×btn` (center up, sides down) |
| 4 | 74dp | 2×2 grid, 4dp gap, grid shifted 4dp up: `1` TL, `2` TR, `3` BL, `4` BR |
| 5 | 64dp | `1` TL, `2` center, `3` TR, `4` BL, `5` BR (edge ratio 1.0) |
| 6 | 64dp | 7-layout minus center: `1` TL, `2` TR, `3` mid-left, `4` mid-right, `5` BL, `6` BR |
| 7 | 64dp | `1` TL, `2` TR, `3` mid-left, `4` center, `5` mid-right, `6` BL, `7` BR |

For layouts 6 and 7 the middle row uses edge ratio 0.6; top/bottom rows sit between middle columns at `±0.85×btn` vertically.

Positions are absolute from the physical left of the tile and do not mirror in right-to-left layouts.

| 1 | 2 | 3 | 4 |
|---|---|---|---|
| ![layout 1](../attachments/layout_1.png) | ![layout 2](../attachments/layout_2.png) | ![layout 3](../attachments/layout_3.png) | ![layout 4](../attachments/layout_4.png) |

| 5 | 6 | 7 |
|---|---|---|
| ![layout 5](../attachments/layout_5.png) | ![layout 6](../attachments/layout_6.png) | ![layout 7](../attachments/layout_7.png) |

Each button is a circular `Box` of the button size with an M3 Surface-Container background (`#2C2C2C`) and the composited icon image at button size − 4dp. See [Icons](Icons.md) for the image itself.

### Layout limits and hidden slots

- Slot `position` is clamped to 1–7 when parsed.
- Only slots with `position ≤ layout` are rendered. Lowering the layout keeps the slot definitions on the server; they are just hidden.
- The phone editor shows a persistent banner "N button(s) hidden by the current layout. Remove them if not needed." (`TilePageState.hiddenSlotCount`).

## Navigation Model

- **Navigation buttons** are slots with `action: "page:{uid}"`. They occupy a regular slot.
- **Forward without confirmation**: `LoadAction` with clickable ID `nav_page_{uid}`. The tile re-renders in place; no Activity is launched.
- **Forward with confirmation** (`actionConfirmation: true`): launches `PageNavigationActivity`, which shows the system device-credential prompt (PIN/pattern/biometric via `KeyguardManager.createConfirmDeviceCredentialIntent`, title "Security", "Confirm to access {page}"). If the device has no screen lock, it navigates immediately. Cancel keeps the current page.
- **Back**: clickable ID `nav_back` (`LoadAction`) always returns to `main`, even if the sub-page was reached from another sub-page.
- **Targets**: the phone editor excludes the current page (and `complications`) from target lists, so self-navigation can't be configured. Navigating from one sub-page to another is possible; there is no deeper hierarchy, back always goes to main.
- **Current page** is persisted in `TilePreferenceStore` (`tile_current_page`, default `main`).
- **Reset to main**: on `onTileLeaveEvent`, and on any `onTileRequest` that has no clickable ID, arrives more than 5s after the previous request, and the tile is not visible.

### Navigation button state

Nav buttons are never INACTIVE once states are loaded; they are ACTIVE or NEUTRAL. Priority:

1. `stateItem` set → its state (respects `invertState`)
2. Own `item` state, if not `NULL`/`UNDEF` (respects `invertState`)
3. `aggregateState: true` → ACTIVE if any non-navigation slot on the target page is active
4. Otherwise NEUTRAL

The schema default for `aggregateState` is `false`, but the phone editor sets it to `true` when a nav button is created from the item picker's "Navigate" tab. Nav buttons never show state text.

### Naming convention

Nav slots don't need a backing item. If you want a state source, a `WT_` (Wear Tile) prefixed Group item works well, e.g. `WT_Security`, set as `stateItem`. A Group whose own state is `NULL`/`UNDEF` counts as active when any member is active (`Item.isActive`). As the slot's `item` instead, a `NULL`/`UNDEF` Group is skipped at priority 2 and falls through to aggregate.

## Live updates and refresh

### Live vs. offline

The status dot next to the logo shows two independent things:

| Dot | Meaning |
|-----|---------|
| Green | The tile's SSE stream is open (`TileStateEventSource.sseConnected`) |
| Red | No SSE stream: not started yet, paused because the platform blocked the network, ended by a live-window rule, failed, or polling instead |
| Blinking (either colour) | A request to the openHAB server is running (`ServerActivityTracker`): command, state refresh (batch stream and per-item), config load, icon from the server, SSE connect attempt. Shown for at least 1s so a fast request is visible. Where the renderer can't animate (schema < 1.200, or animations off) the dot is dimmed instead |

Every change of either redraws the tile (coalesced to one update per 300ms), but only while live updates are allowed (tile entered and no [live window](#live-updates-and-refresh) rule has ended the session) and the screen is interactive (`shouldRedrawStatusDot`). The tile-visible flag alone isn't enough: it stays set after the screen turns off. The dot never gates taps: command and toggle slots are always clickable, so a tap on a cold tile is sent as soon as a network is available (see [Tap behavior](#tap-behavior)).

On the tested Galaxy Watch the platform blocks the app's network about 10s after the last tap (the process becomes *cached*), so the SSE stream and the green dot usually last only that long after an interaction; the tile keeps showing the last fetched states.

Until fresh states are loaded after a tile enter (`ItemCache.statesLoaded`), every item icon renders INACTIVE (dimmed).

### Render cycle

1. `onTileEnterEvent` or a batched `onRecentInteractionEventsAsync` ENTER (the platform sends one, the other or both; both feed the same handler) → marks tile visible, invalidates states, requests an update, starts SSE, and schedules FCM token re-registration.
2. `onTileRequest` → resolves the page, loads items from cache (memory → disk → network cold load). Returns at once with the cached states (dimmed while `statesLoaded` is false). If states are stale, a background refresh scoped to the current page's items starts and calls `requestUpdate` when it's done; the render never waits for it.
3. `onTileResourcesRequest` → composites icons for the current page only. If any icon fails and the tile is visible, a self-update is scheduled with backoff (5s, 30s, 120s, then stop until the next enter, page change or reload; see [Icons: Rendering Pipeline](Icons.md#rendering-pipeline)).
4. SSE state change → cache update → `requestUpdate`.
5. `onTileLeaveEvent` or batched LEAVE → stops SSE, resets page to main.

Safety stops (`LiveWindowPolicy`, checked every 5s while SSE/polling runs), so a missed leave can't keep the radio busy: screen off (`PowerManager.isInteractive`), no tile request or interaction for 60s, or a hard maximum of 10 minutes per session. After a stop, background tile requests don't restart SSE; the next tile enter does.

The tile timeline sets freshness interval 0 (no periodic refresh); SSE and enter events drive updates. SSE-triggered `requestUpdate` calls are coalesced to at most one per 2s (`UpdateCoalescer`, with a trailing run so the last change is shown). The resource version is a hash of what the icons depend on: per-slot icon ref, icon state, label, state text (and the item state for openHAB classic icons), theme, whether states are loaded, and the icon retry counter (`TileResourceVersion`). When nothing changed, the renderer skips the resources request.

### SSE scoping per page

`TileStateEventSource` subscribes to `/rest/events?topics=openhab/items/{name}/statechanged,...` for the watched set only (wildcard `openhab/items/*/statechanged` if the set is empty). The watched set is built from the **current page's** slots: display item (`stateItem` or `item`), `actionItem`, `doubleTapItem`, and Group members of the item and of the state item. Changing pages changes the set, which restarts the SSE connection with the new filter.

| Parameter | Value |
|-----------|-------|
| Event timeout (no ALIVE/event) | 30s → reconnect + background refresh |
| Reconnect delay | 1s |
| Quick failure | connection dies within 10s |
| Polling fallback | after 3 consecutive quick failures; first poll immediately, then after 15s, 30s, 60s (stays at 60s); polls only the watched set (current page); returns to SSE after one successful poll |
| Live window | tile must be visible and inside the safety limits above. `tileVisible` defaults to false; the enter event sets it, and so does an *implicit enter*: a request from the platform or a tap while the screen is on and no session runs (some devices, e.g. a Galaxy Watch on Wear OS 5, never deliver enter/leave events to the tile). A tap after the 60s idle stop therefore re-arms the session. Requests the tile makes itself (SSE updates, icon retry) neither start a session nor extend the 60s idle limit |
| Blocked network | `ConnectivityManager` default-network callback: on `onBlockedStatusChanged(blocked = true)` or `onLost`, SSE/polling pauses (debug log "network blocked — paused") and resumes when the network is available again |
| Network handover | While live, a change of the default network (`NetworkChangeTracker`: a different network, or the same one after `onLost`) drops pooled connections, restarts the live SSE and makes the tile cancel its in-flight state refresh and retry it at once on the new network, instead of waiting for the timeouts |
| HTTP client | one SSE `OkHttpClient` is built once and reused; the auth header is added per request |
| Batch states | `/rest/events/states` for the current page; on failure the per-item fetch is used. It's skipped for 10 min only when the server doesn't support it (404/405/501, or no `ready` event); after a timeout or network error the skip escalates with consecutive failures: 30s, then 2 min, then 10 min (`ItemStatesStream.backoffFor`), and a success resets it. The request sends `X-Accel-Buffering: no` and `Cache-Control: no-cache` so nginx doesn't buffer the stream |
| Watched set | real item names of the current page (display, command, double-tap items, group members); navigation-button placeholders are left out. After a tap, only these items are refreshed |
| Group state | A group's own state change arrives on `openhab/items/{group}/{member}/statechanged` (`GroupItemStateChangedEvent`), so the SSE filter also subscribes `openhab/items/{group}/*/statechanged` for groups and applies the payload to the group. That covers displayed items, state items, group members that are groups themselves, and groups used as `doubleTapItem` or `actionItem` (`groupItemNames`; a double-tap or action item whose type isn't cached after a warm start is treated as a possible group, which is harmless for plain items). Control screens subscribe the same way |
| SSE connect timeout | 10s, `CachingDns` |

### Fetching states (`refreshStates`)
`OpenHabRepository.refreshStates` fetches the visible page's states in two steps:

1. **One connection** (`ItemStatesStream`): `GET /rest/events/states` (SSE), read the `ready` event (data = connection id), then `POST /rest/events/states/{connectionId}` with the item names (page items plus group members) as a JSON array. The server sends their current states right away; the read ends when all names arrived or nothing new comes for 0.8s, with a 4s budget in total. If the stream fails because the server doesn't have it, it is skipped for 10 minutes; after repeated timeouts or network errors the skip grows from 30s to 2 min to 10 min.
2. **Per-item fallback** for names the stream didn't answer (or when it is unavailable): `GET /rest/items/{name}` with concurrency 6 for a page refresh (3 for a refresh of all items), a 5s timeout per call and one retry.

The tile's own live SSE (`/rest/events` with topic filter, above) is unchanged; the stream above is a short-lived request/response for the initial and reconnect states only. Verify the stream on your openHAB 5.x server with a debug log: `ItemStatesStream: stream: N/M states in …ms`.

After a long-lived SSE drop or timeout, up to 4 watched items are re-fetched individually. Polling fetches the watched set; post-command refreshes fetch states for all cached tile items. Control screens have their own SSE (`OpenHabRepository.observeItemState`); `TileStateEventSource` is the tile's only, and has no ref counting.

## Tap behavior

See [Configuration Schema: Tap action routing (watch-side)](Configuration%20Schema.md#tap-action-routing-watch-side) for the full routing table. Summary:

- Navigation → page switch (optionally credential-gated)
- Contact → display only
- Slot with double-tap → `QuickActionActivity` (350ms window)
- Range, Color, Rollershutter, command-option items → dedicated control activities
- Everything else → `TileActionReceiver` (toggle or fixed command, optional Yes/No confirmation)

![confirmation](../attachments/confirmation.png)

While `TileActionReceiver` sends, the status dot blinks; only a failure shows a toast ("Failed"). A command that fails with a connectivity error (`IOException`) is retried after 1s, 2s, 4s, 8s and abandoned once the next retry would start more than 15s after the first attempt (`CommandRetryPolicy`); HTTP errors aren't retried. A toggle on a stale tile (states invalidated by the last enter) fetches the item first with a 3s timeout and falls back to the cached state, then to `ON`.

After a command from `TileActionReceiver`, the cache is updated optimistically (Dimmer `ON`/`OFF` stored as `100`/`0`), then after 500ms all states are refreshed and the tile is updated.

## Caching

| Layer | Class | Behavior |
|-------|-------|----------|
| Memory | `ItemCache` | Tile items + last states. `statesLoaded` flag drives the dimmed render and the background refresh. Extra maps hold `doubleTapItem` states and full `Item` objects. |
| Disk | `TileConfigDiskCache` | `tile_config_cache.json` + `tile_config_version.txt` in `filesDir`. Loaded on process restart (warm start) before any network call. States from disk are treated as stale. |
| Page labels | `OpenHabRepository.pageLabels` | uid → label, set on cold load. Used as the label of navigation buttons that have no item and no label (`resolveSlotLabel`). |

Config is only re-fetched on an explicit reload, which clears memory and disk cache and runs a cold load:

- Phone home screen "Sync to Watch" (connection payload with `triggerReload`)
- Watch launcher "Reload Items"
- `PATH_RELOAD` message (`/openhab/reload`)

A cold load fetches the namespace's components, then each referenced item (`item`, `stateItem`, `actionItem`, `doubleTapItem`) individually, max 3 concurrent requests.

## Theme

The accent color comes from `ThemeStore.cachedTheme` (watch-local). See [Design System: Theme Presets (shared between watch and phone)](Design%20System.md#theme-presets-shared-between-watch-and-phone).

Long-press the tile → pencil opens `ThemePickerActivity` (registered as the tile's `PROVIDER_CONFIG_ACTION`). It draws a generic 7-button preview in the selected color with dot indicators at the top. Rotating the bezel/crown cycles themes and saves each step locally; the settings DataItem is written once the selection settles (300 ms) or the picker closes; swipe back to exit.

![theme picker](../attachments/theme_picker.png)

## Example

```
Main page (layout: 6):
  1: Kitchen_Light   toggle, stateDisplay=color, "Kitchen"
  2: Living_Light    toggle, stateDisplay=color, "Living Room"
  3: AC_Power        toggle, color, doubleTapItem=AC_Setpoint, doubleTapStateDisplay=value
  4: Heating_Power   toggle, stateDisplay=color, "Heating"
  5: AC_Setpoint     auto (rotary), stateDisplay=value, "Temp"
  6: (nav)           page:security, aggregateState, iconify:mdi:shield-home, "Security"

Security page (layout: 3):
  1: FrontGate_Control  command ON + confirm, stateItem=FrontGate_State, invertState, "Gate"
  2: SmartLock          toggle + confirm, material:lock, "Lock"
  3: Garage_Control     command ON + confirm, stateItem=Garage_State, invertState, "Garage"
  [back button]
```

## Constraints

- 1–7 slots per page; slots beyond `layout` are hidden.
- Only the current page's icons are loaded (max 7 images + mic + logo).
- Image resource IDs are keyed by page and slot (`icon_{page}_{slot}`, nav buttons `icon_nav_{page}_{slot}`, one helper `iconResourceId` for registration and layout), so several slots can reference the same item or the same navigation target with different labels and icons.
- Mic button only on main; back button on every sub-page.

## Debug tools
`GridPreviewActivity` is a 3×3 grid visualizer for layout work (`adb shell am start -n org.openhab.habdroid.wear/.ui.GridPreviewActivity`). It lives in the `debug` source set and exists only in debug builds.
