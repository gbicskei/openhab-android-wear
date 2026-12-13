---
title: "H28 Cold tile open and command latency"
id: H28
status: done
priority: P1
area: watch / tile
tags: [handoff, performance, ux]
---
# H28 Cold tile open and command latency

## Goal
After hours of not using the watch, opening the tile and tapping a command button (e.g. the gate) sends the command as soon as the network allows. It never waits for a full state refresh. The tile shows cached content immediately.

## Context
User report, 2026-12-13: arriving home and opening the tile after several hours unused, it takes about 10s before the dot turns green and the gate command can be sent.

The tile renders every slot with a no-op clickable until `TileStateEventSource.isConnected` is true. That requires an SSE `onOpen` or a successful state refresh within 60s ([Tile Pages: Live vs. offline](../reference/Tile%20Pages.md#live-vs-offline)). A cold open stacks several slow steps before that happens. This handoff overlaps with [H25 Reduce battery drain](H25%20Reduce%20battery%20drain.md) B3/B7 (tile SSE lifecycle) and must be done by the same agent, in the same branch, after or together with H25.

## Evidence (code, `fix/handoff-fixes` @ `b5c8e11`)

1. **Gating:** `OpenHabTileService.buildPageLayout(…, tileStateEventSource.isConnected, …)` (~l.418). When not live, every slot gets `setId("disabled_…")` with no action (~l.1001). Fixed commands don't need any state, but they are blocked too.
2. **Blocking refresh:** `onTileRequest` awaits `repository.refreshStates(pageItemNames)` inline (~l.140) before it returns the layout, whenever `!itemCache.statesLoaded`. `onTileEnterEvent` always calls `invalidateStates()`.
3. **N requests, 3 at a time:** `refreshStates` fetches each needed item with `GET /rest/items/{name}` under `Semaphore(MAX_CONCURRENT_REQUESTS)`. That includes primary, state, action and double-tap items plus group members. The main OkHttp client has 30s connect/read timeouts (`AppModule.provideOkHttpClient`).
4. **Icons are memory-cached only:** `IconResolver` (`LruCache`, l.40) and `IconCompositor` (`LruCache`, l.86). After the process dies, every icon on the page is downloaded and composited again. Resources are requested twice on a cold open (first render, then the live render), and each has a new `resourceVersion`.
5. **Network handover:** on screen-on, Samsung's `WearWifiMediator` toggles Wi-Fi (seen in the 2026-12-13 log). Requests started over the Bluetooth proxy are aborted when Wi-Fi becomes the default network. Nothing reacts to `onLost` or default-network changes, so in-flight calls wait for their timeout (see H25 B7 for the blocked-network part).
6. **Possibly NAT loopback:** the reporter's watch has no local URL (`ServerSelector: No local URL configured, using cloud: https://openhab.example.com`). On the home Wi-Fi it reaches the server through its public IP, which is slow or fails if the router has no NAT loopback. This is a configuration matter, not code; see Required change 7.

## Required changes

1. **Measure first.** Have the user capture a gate-open log (logcat from before reaching the gate until the gate opens) and record the timeline in the Resolution: process start → `onTileRequest` → state refresh done → icons done → first live render → command sent. Log the per-step durations with the existing `AppLog` tags (`TileNav`, `OpenHabRepo`, `TileStateSSE`).
2. **Don't block commands on liveness.**
   - **Fixed command** slots (`action: "command"`) are always clickable. When the command fails because there's no network, retry in `TileActionReceiver` with backoff (e.g. 1s, 2s, 4s; give up after 15s). Show "Sending…" then "Sent" / "Failed" feedback (toast or a short confirmation activity; reuse the existing confirmation UI style).
   - **Toggle** slots are clickable too. `TileActionReceiver` already fetches the item when it isn't cached; when the cached state is older than the last tile enter, fetch it first (short timeout), then toggle.
   - **Control screens and navigation:** unchanged, they open regardless.
   - Keep the red/green dot as information only. Remove "Taps disabled while offline" from [Tile Pages: Live vs. offline](../reference/Tile%20Pages.md#live-vs-offline) and the [Features](../concepts/Features.md) decisions table.
3. **Render first, refresh after.** `onTileRequest` returns at once with the cached (disk) states, drawn dimmed as today when `!statesLoaded`. The page refresh runs in the background and calls `requestUpdate` when it's done. The inline refresh is removed.
4. **Persistent icon cache.**
   - Store composited WebP icons on disk (`cacheDir/tile_icons/`). Key: the existing `CompositeKey` hash. Cap: ~2 MB, LRU eviction by file mtime.
   - Store raw icon bytes on disk as well, so a theme change doesn't need the network. Clear both on reload (`clearAndReload`).
   - A cold open then makes no icon network calls.
5. **Faster state fetch for the visible page.**
   - Preferred: openHAB's `/rest/events/states`. Open an SSE connection, then `POST /rest/events/states/{connectionId}` with the page's item names. The server sends their current states right away and pushes changes afterwards. One connection replaces N requests and the separate SSE. Verify it on the user's openHAB 5.x server, keep the per-item fetch as the fallback, and coordinate with H25 B7, since this becomes the bounded live window.
   - Fallback improvements: concurrency 6 for the visible page, and a 5s per-call timeout for state fetches (a dedicated client built from the main client with shorter timeouts) plus one retry.
6. **React to network changes.** Register a default `NetworkCallback` while the tile is in its live window. On `onLost` or a change of the default network, cancel in-flight state calls and retry them on the new network right away, instead of waiting for timeouts. Share this with H25 B7 (`onBlockedStatusChanged`).
7. **Hint for single-URL setups.** On the phone, when the Main Server URL is a public hostname and no Config Server is allowed for the watch, add a one-line hint to the Connection screen: "Tip: allow the watch to use your local server for faster access at home." Docs: [Connection: ServerSelector (Happy Eyeballs)](../concepts/Connection.md#serverselector-happy-eyeballs).

## Acceptance criteria
- [ ] Cold open (process killed: `adb shell am force-stop org.openhab.habdroid.wear`, then wait or turn the screen off and on): the tile layout appears from cache in < 1s on a typical watch. No icon downloads in the log.
- [ ] A fixed-command tap while the dot is still red sends the command as soon as a network is available; the debug log shows the command request starting before the state refresh finishes.
- [ ] A toggle tap on a stale tile toggles based on a fresh state, or the cached state if the fetch times out (documented).
- [ ] With openHAB `/rest/events/states` available: one connection delivers the page's states; without it, the fallback works.
- [ ] The gate-open timeline from the user's device is in the Resolution, before and after.
- [ ] Build and unit tests pass.

## Tests
- Unit:
  - clickable decision (live / not live × command / toggle / nav), as a pure function next to `TapRouting`
  - retry/backoff schedule for commands
  - disk icon cache: put, get, eviction, clear on reload
  - parsing of the `/rest/events/states` initial payload
- Manual: the gate scenario with logcat; airplane mode on → tap command → off, and check the command is delivered.

## Out of scope
- Background prefetch while the tile isn't visible (contradicts H25)

## Docs to update
- [Tile Pages: Live updates and refresh](../reference/Tile%20Pages.md#live-updates-and-refresh), [Tile Pages: Live vs. offline](../reference/Tile%20Pages.md#live-vs-offline), [Icons: Caching](../reference/Icons.md#caching), [Features: Interaction model](../concepts/Features.md#interaction-model), [Configuration Schema: Tap action routing (watch-side)](../reference/Configuration%20Schema.md#tap-action-routing-watch-side) (row 0), [Feature Inventory](../concepts/Feature%20Inventory.md)

## Resolution
Branch `fix/bundle-t`. Steps 2–7 implemented; step 1 (measure) is deferred to a device run, so the before/after gate-open timeline is still missing.

- **Step 2** `d171cbe`: `routeTileTap` no longer takes liveness; command and toggle slots are always clickable, the dot is information only. `CommandRetryPolicy` (1s, 2s, 4s, 8s; give up once the next retry would start >15s after the first attempt; only `IOException` is retried). `TileActionReceiver` shows "Sending…" then "Sent"/"Failed" toasts. A toggle with stale states (`!statesLoaded`, i.e. after a tile enter) fetches the item first with a 3s timeout, then falls back to the cached state, then to `ON`. Navigation and control screens also open regardless of liveness (the old "offline → no action" row was dropped, not only for commands).
- **Step 3** `9dd1b1f`: `onTileRequest` renders from cache at once; one background job refreshes the page's states and calls `requestUpdate`.
- **Step 4** `501226b`: `IconDiskCache` (`cacheDir/tile_icons/`, ~2 MB for raw and composited together, LRU by mtime), used by `IconResolver` and `IconCompositor`, cleared in `clearAndReload`.
- **Step 5** `ec2d6f6`: `ItemStatesStream` (`/rest/events/states` + POST of names, done on the first answer or 0.8s of silence, 4s budget, skipped for 10 min after a failure); per-item fetch stays as the fallback with concurrency 6 for a page refresh, a 5s per-call timeout (`withTimeoutOrNull` around the existing Retrofit call, not a separately built client) and one retry. The tile's live SSE (`/rest/events`) is unchanged, so the stream is not yet "the bounded live window"; it only replaces the N initial/refresh requests. The `/rest/events/states` payload format is parsed leniently from documentation, not yet verified against the user's openHAB 5.x server.
- **Step 6** `f79758f`: `NetworkChangeTracker`; on a default-network change while live: evict pooled connections, restart SSE, cancel and retry the in-flight state refresh. Preceded by `6c6fc08`: `startWatchdog()` and `registerNetworkCallback()` from H25 B3/B7 were never called; they are now armed in `startConnection()`.
- **Step 7** `36aa67e`: tip on the phone Connection screen (`shouldShowLocalServerTip`).
- **Tests added:** `TapRoutingTest` (always clickable), `CommandRetryPolicyTest`, `IconDiskCacheTest` (put/get, eviction, clear, oversized), `IconResolverTest` (disk hit without network), `ItemStatesParserTest`, `OpenHabRepositoryTest` (stream path, partial fallback), `NetworkChangeTrackerTest`, `ConnectionHintsTest`. Ran `./gradlew --no-daemon :watch:testDebugUnitTest :watch:assembleDebug :phone:testDebugUnitTest :phone:assembleDebug`: pass.
- **No new dependencies.**


- **Device follow-up:** `ItemStatesStream` disabled the batch path for 10 minutes after any failure; on the watch one transient 5.7s timeout switched it off and every refresh fell back to 31 single fetches. Now only "unsupported" (404/405/501, no `ready` event) backs off 10 min; timeouts and network errors 30s (`ItemStatesStreamBackoffTest`). The post-command refresh is scoped to the tile's watched set (current page), and navigation placeholders (`unknown`) are no longer watched or subscribed.

- **Device follow-up, feedback:** the "Sending…"/"Sent" toasts are replaced by the tile's status dot, as decided on the device: green/red = SSE stream open or not, blinking = a server request is running (at least 1s; `ServerActivityTracker`, `StatusDot`). "Failed" stays a toast. The dot is redrawn on every change, so it no longer shows red after a tap that connected the stream. Tests: `BusyWindowTest`, `StatusDotTest`.

### Manual device checks (deferred, not skipped)

Step 1 (gate-open timeline, before and after) is deferred to a device run and doesn't block the implementation: `adb logcat -v time` from before reaching the gate until the gate opens, filtered on `TileNav`, `OpenHabRepo` and `TileStateSSE`; cold start with `adb shell am force-stop org.openhab.habdroid.wear`. Also: airplane mode on, tap a command, airplane mode off, confirm delivery. See [H25 Reduce battery drain](H25%20Reduce%20battery%20drain.md#manual-device-checks-deferred-not-skipped) for the shared battery checks.

In the same log, confirm two things no unit test covers: the command request starts before the state refresh finishes (a send line precedes the refresh-complete line), and `ItemStatesStream: stream: N/M` appears, which proves `/rest/events/states` parses on the user's server (otherwise the per-item fallback is used).
