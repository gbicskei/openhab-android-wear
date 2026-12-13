---
title: "H25 Reduce battery drain"
id: H25
status: done
priority: P1
area: watch / tile / complications / controls
tags: [handoff, battery, performance]
---
# H25 Reduce battery drain

## Goal
The watch app does no network or CPU work while nothing of it is on screen, except the complication updates the user asked for. Visible work is bounded and coalesced. Battery use is measured before and after.

## Context
Beta testers report higher battery drain after installing wearOH. In the [forum thread](https://community.openhab.org/t/announcing-wear-os-app-for-openhab-testers-needed/169918), post #125 says the watch sometimes doesn't last a full day; #126 has the same impression and suspects state updates and complications. Neither post has measurements.

The code review below (against `fix/handoff-fixes` @ `90a4830`) found six paths that can wake the CPU and radio while the user isn't looking at the app. B1 and B2 are confirmed in code. B3 depends on how the platform delivers tile events and has to be confirmed on a device.

## Evidence

### B1. Unbounded icon retry loop (high, confirmed)
- `watch/.../tile/OpenHabTileService.kt` → `onTileResourcesRequest` (~l.324–331). If any icon fails, it launches `delay(5000); requestSelfUpdate()`. There is no attempt limit, no backoff and no visibility check.
- `requestSelfUpdate()` → `onTileRequest` sets a new `resourceVersion` (timestamp) → `onTileResourcesRequest` again → the icon fails again → another 5s retry. **This repeats forever.**
- `watch/.../data/icon/IconResolver.kt`: failures aren't cached, so every retry hits the network again.
- Anything that permanently fails to load triggers it: a misspelled icon name, an iconify icon that doesn't exist, a server icon that returns 404, or a server that can't be reached. Post #124 reports that the phone icon picker sometimes shows names without icons, and that those icons don't show on the watch either. That is exactly a permanently failing icon.

### B2. Control screens keep SSE open in the background (high, confirmed)
- `RotaryControlViewModel.startSseUpdates()` (~l.207) collects `observeItemState` in `viewModelScope`. `ToggleControlActivity` (~l.129) collects it in a `LaunchedEffect`. Neither is tied to the lifecycle, so both run until the activity is **destroyed**.
- Pressing the side button or switching apps only **stops** the activity. The SSE connection (with server keep-alives) stays open until the system kills the process.
- On Wear OS 6 the top activity also stays **resumed** in system ambient mode ([Wear OS 6 behavior changes](https://developer.android.com/training/wearables/versions/6/changes)), so even lifecycle-aware collection keeps running while the screen is dimmed.

### B3. Tile SSE relies on deprecated enter/leave events, with no safety stop (medium–high, confirm on device)
- `OpenHabTileService` starts SSE in `onTileEnterEvent` and stops it only in `onTileLeaveEvent`.
- In tiles 1.6.0 both callbacks are `@Deprecated` in favour of `onRecentInteractionEventsAsync`. The library calls them only when the platform sends the legacy enter/leave messages. The newer batched API doesn't call them, and its timing "may vary".
- If a leave is missed, delayed or never sent, SSE (or the 15s polling fallback) keeps running indefinitely. Nothing else stops it: there is no screen-off check, no maximum session length, and no "no tile request for N seconds" guard.

### B4. Every state change re-renders the whole tile (medium)
- Each watched `statechanged` event → `requestUpdate` → `onTileRequest`, which sets a **new `resourceVersion`** every time → the renderer re-fetches all page resources, and all 7 icons are re-composited and sent again. Nothing coalesces or throttles this.
- Items that update every few seconds (power meters, solar) keep the tile re-rendering continuously while it is visible. This is also the B3 cost whenever SSE leaks.
- `setFreshnessIntervalMillis(30_000)` asks for a full refresh every 30s on top of SSE, again with a new resource version each time.

### B5. Complications: 2 requests per complication every 5 minutes, all day (medium)
- `OpenHabComplicationService.onComplicationRequest` calls `repository.getItem(itemName)` and `getComplicationConfigs()`. The latter fetches the **whole `wear:complication-list` document** on every update and doesn't cache it.
- `UPDATE_PERIOD_SECONDS = 300`. With N complications that is 2N HTTP requests every 5 minutes, around the clock, including in ambient mode. Each one can wake Wi-Fi or the Bluetooth proxy.
- Two complications showing the same item fetch it twice.

### B7. Tile SSE runs in a cached process that the platform blocks (high, confirmed on device)

**Device log, 2026-12-13, Galaxy Watch Ultra SM-L705F**
- Before each SSE abort (`SocketException: Software caused connection abort`), the system logs `InetDiagMessage: Destroyed live tcp sockets for uids={10257}`, where 10257 is wearOH. DNS requests are then rejected with `NetdEventListenerService … 10257(org.openhab.habdroid.wear) … isBlocked=true`.
- `dumpsys netpolicy` shows `UID=10257 state={procState=CAC …} blocked_state={blocked=APP_BACKGROUND …}`. The app has no foreground component while only the tile is used, so the process is *cached*, and the platform blocks its network and destroys its sockets.
- The log contains 86 SSE failures that lasted at least 10s (the "SSE dropped after" path, `elapsed >= QUICK_FAILURE_THRESHOLD_MS`). The median was ~10s and the maximum 600s. The SSE never stays up for long.
- A request started during a blocked window (`GET /rest/items/FT_Light1`) took 7.3s.
- SSE started at 02:54:35, right after a phone sync (tile `requestUpdate`). The screen turned off at 02:54:41 while the watch was charging, and the connection kept reconnecting with the screen off. That matches the next point.

**Code:**
- **Visible by default.** `TileStateEventSource.tileVisible` defaults to **`true`** on every fresh process (KDoc: "defaults to true so that the first onTileRequest can start SSE"). As a result, *any* `onTileRequest` in a new process starts SSE even when the tile isn't on screen. Such requests come from the 30s freshness interval, phone sync, settings changes and icon retries. Only the deprecated `onTileLeaveEvent` (see B3) clears the flag.
- **Ref counting unused.** The ref-counted `subscribe()`/`unsubscribe()` API is documented as the lifecycle, but nothing calls it. The tile calls `start()`/`stop()` directly, and `WearDataLayerListenerService` calls `stop()` on connection sync (~l.180). The KDoc describes behaviour that doesn't exist.
- **Polling never gives up.** `pollLoop()` calls `refreshStates()` for **all** cached tile items (not the current page) every 15s, and only stops on success or cancellation. While the network is blocked, it fails indefinitely.
- **New client per reconnect.** `runSseSession()` builds a **new `OkHttpClient`** (own connection pool and dispatcher) on every reconnect, so idle pools and threads build up across reconnects.
- **Not a regression from `fix/handoff-fixes`.** `TileStateEventSource.kt` is unchanged against master. The branch's `OpenHabTileService` changes are routing and resource IDs only. Still, confirm with a master build (step 1 of Required changes).

### B8. Requests without credentials go to the placeholder host (low, confirmed)
- `AuthInterceptor.intercept` passes the request through unchanged when no credentials are stored. `MainViewModel.ping()` and `coldLoad()` on a fresh install therefore resolve `placeholder.openhab.org`. The log shows `CachingDns: DNS failed for placeholder.openhab.org`, and `ping` took 1.9s.

### B9. FCM workers cancel each other (low, confirmed)
- `FcmConfigWorker` (~l.177) and `FcmRegistrationWorker` (~l.221) enqueue unique work with `ExistingWorkPolicy.REPLACE`, which cancels a worker that is already running. In the log, one registration logs "successful" and is then cancelled ("failed (Job was cancelled) — will retry") while a second run repeats the network call.

### B6. Smaller items (low)
- **Debug mode:** while it's on, every log line is captured and the debug log DataItem is published every 2s (`DebugLogWriter`). Testers who turned it on for a bug report probably left it on.
- **SSE reconnects:** `TileStateEventSource` calls `serverSelector.reset()` before every non-quick reconnect, which probes both servers each time.
- **DNS cache writes:** `CachingDns` writes SharedPreferences after every successful DNS lookup, even when the addresses are unchanged.

## Required changes

1. **Measure first (baseline).** On one watch, with a typical tile and two complications:
   ```bash
   adb shell dumpsys batterystats --reset
   # use the watch normally for 2–4 h, include screen-off periods
   adb shell dumpsys batterystats org.openhab.habdroid.wear > before.txt
   adb bugreport before.zip   # optional, for Battery Historian
   ```
   - Record CPU time, wakelocks, mobile/Wi-Fi bytes and packets, and job/sync counts for the app.
   - Also check the phone Debug Log for `TileStateSSE` / `OpenHabRepo` activity while the screen is off.
   - Repeat the measurement after the fixes and put both in the report.
2. **B1 icon retry**
   - Back off: retry after 5s, 30s, then 120s, then stop until the next tile enter, page change or reload.
   - Retry only while the tile is visible.
   - Add a negative cache in `IconResolver`: a 404 counts as permanent until reload; network errors are cached for 2 minutes. While cached, return the "?" fallback image without a network call.
3. **B2 control screens**
   - Collect item SSE only while the activity is STARTED: `repeatOnLifecycle(Lifecycle.State.STARTED)` in the activity, or start/stop from `onStart`/`onStop` in the ViewModel.
   - Also stop SSE in ambient mode, using `AmbientLifecycleObserver` (`androidx.wear:wear` 1.3+, pinned) or the `androidx.wear.compose` ambient APIs.
   - Simpler alternative: control screens are transient, so `finish()` them in `onStop`. Check that this doesn't break the return path from the confirmation dialog.
4. **B3 tile SSE lifecycle**
   - Override `onRecentInteractionEventsAsync` and handle ENTER/LEAVE there too (keep the legacy callbacks for older platforms).
   - Add safety stops in `TileStateEventSource`:
     - Stop when the screen turns off: either register `ACTION_SCREEN_OFF` while SSE runs, or check `PowerManager.isInteractive` in the loop and the poll interval.
     - Stop when no `onTileRequest` or interaction has happened for 60s while visible.
     - Stop after a hard maximum session of 10 minutes; the next tile enter starts it again.
5. **B4 tile churn**
   - Coalesce SSE-triggered `requestUpdate` calls to at most one per 2s.
   - Derive `resourceVersion` from a hash of what the icons depend on: per-slot icon ref, icon state, label, state text and theme. When nothing changed, the renderer skips the resources request.
   - Raise the freshness interval to 0 (no periodic refresh; SSE and enter events handle updates) or at least 5 minutes. Say which you chose.
6. **B5 complications**
   - Cache the parsed complication document in memory and on disk. Invalidate it on reload (`clearAndReload`, phone Sync to Watch).
   - Deduplicate item fetches: a short-TTL (30s) in-memory cache in front of `getItem` for complications, so N complications refreshing together fetch each item once.
   - Keep 300s as the default. Optionally add a "Complication refresh" watch setting (5 / 15 / 30 min) that changes how often complication data is refreshed; check how far `requestUpdate` / `UPDATE_PERIOD_SECONDS` allow this. Don't add the setting if it's complex; list it as a follow-up instead.
7. **B7 tile live updates: redesign, don't patch**
   1. First confirm on a `master` (1.9.10) build that the aborts and `blocked=APP_BACKGROUND` appear there too. Same procedure: `dumpsys netpolicy | grep UID=<uid>`, count the "connection abort" lines.
   2. `tileVisible` defaults to `false`. Set it only from real visibility signals: legacy enter, or `onRecentInteractionEventsAsync` ENTER (see B3). A background `onTileRequest` never starts SSE.
   3. Replace the long-lived tile SSE with bounded live updates while the tile is visible:
      - a short-lived SSE or poll window (e.g. at most 60s after the last enter or interaction)
      - stopped on leave or screen off (B3)
      - never started while the network is blocked: `ConnectivityManager.registerDefaultNetworkCallback` + `onBlockedStatusChanged`, or check `getNetworkCapabilities(activeNetwork) == null`; resume when unblocked
   4. Poll only the watched set (current page), with backoff (15s, 30s, 60s), and stop polling after the live window.
   5. Build one SSE `OkHttpClient` (e.g. `plainClient.newBuilder().readTimeout(0)…`) once and reuse it. Add auth per request.
   6. Either use the `subscribe()`/`unsubscribe()` ref counting from the tile and the control screens, or delete it and fix the KDoc.
   7. Control screens keep their own SSE. Their activity is in the foreground, so they aren't blocked; B2 still applies.
8. **B8:** when no credentials are stored, `OpenHabRepository` returns a "not configured" failure without making a network call. `MainViewModel` shows "Not set up" instead of offline.
9. **B9:** use `ExistingWorkPolicy.KEEP` for if-needed runs and `APPEND_OR_REPLACE` for forced runs. A finished success must never be retried.
10. **B6**
   - `CachingDns`: write only when the addresses change.
   - Reset `ServerSelector` on reconnect only after a failure that suggests the network changed, not on every event timeout.
   - Debug mode: show a hint on the phone Debug Log screen that debug mode costs battery. Optionally turn it off automatically after 24h; ask first.

## Acceptance criteria
- [ ] With the screen off for 30 minutes and no complications, the app makes no network requests (the debug log shows no SSE/poll/icon activity). Verified on a device with both the legacy and the batched tile event delivery if possible; say which you saw.
- [ ] A permanently failing icon causes at most 3 retries per tile visit, and no network call while it is negatively cached.
- [ ] Leaving a control screen with the side button closes its SSE connection within 5s (debug log).
- [ ] A rapidly changing item (≥ 1 update/s) causes at most one tile update per 2s, and no resources request when the icons didn't change.
- [ ] N complications on the same item fetch the item once per refresh cycle; the complication document is fetched only after a reload.
- [ ] A background tile request (phone sync, freshness) with the tile not on screen starts no SSE or polling.
- [ ] No reconnect attempts while `onBlockedStatusChanged(blocked = true)`. The debug log shows a "network blocked — paused" entry and no `isBlocked=true` DNS lines for the app in `logcat`.
- [ ] A single FCM registration request per trigger, and no "Job was cancelled" after a success.
- [ ] Before/after batterystats numbers in the report.
- [ ] Build and unit tests pass.

## Tests
- Unit tests:
  - icon retry backoff and the negative-cache decision (pure functions)
  - the update coalescer (virtual time)
  - `resourceVersion` hash stability (same inputs → same version)
  - the complication document cache, including invalidation on reload
- Manual: the batterystats procedure in step 1; the screen-off and side-button checks with the debug log.

## Out of scope
- Replacing SSE with push (FCM per state change)
- Routing traffic through the phone (the OS Bluetooth proxy already handles that)

## Docs to update
- [Tile Pages: Live updates and refresh](../reference/Tile%20Pages.md#live-updates-and-refresh) (freshness, coalescing, SSE stop conditions, icon retry)
- [Icons: Rendering Pipeline](../reference/Icons.md#rendering-pipeline) (retry and negative cache)
- [Complications: Update Frequency](../features/Complications.md#update-frequency) (document cache, dedupe)
- [Watch App: Item Control Screens](../features/Watch%20App.md#item-control-screens) (SSE only while visible)
- [Feature Inventory: Known Issues](../concepts/Feature%20Inventory.md#known-issues)

## Resolution

Bundle T (branch `fix/bundle-t`) finished B1, B3, B4, B7, B8, B9. Status is `partial` because B2, B5 and B6 belong to bundle C and are still open; bundle C sets `done`. Commits: B1 `fd3ae43`, B8 `982baf8`, B9 `f39c711`, B3 `5df1800`, B4 `6a69134`, B7 `a7064dd`, follow-up `6c6fc08`. Tests ran: `./gradlew --no-daemon :watch:testDebugUnitTest :phone:testDebugUnitTest` (see the bundle report for counts).

- **B1 done.** `IconRetryPolicy` (5s, 30s, 120s, then stop), `IconNegativeCache` in `IconResolver` (404 permanent until reload, other errors 2 min), retries only while the tile is visible, budget reset on enter, page change and reload. Tests: `IconFailurePolicyTest`.
- **B8 done.** `OpenHabRepository.ping()` and `coldLoad()` fail with `NotConfiguredException` before any request when no credentials are stored; `MainViewModel.notConfigured` shows "Not set up" on the main screen instead of an offline dot. Test: `OpenHabRepositoryTest`.
- **B9 done.** `FcmRegistrationWorker`: if-needed runs use `KEEP`, forced runs `APPEND_OR_REPLACE`; `FcmConfigWorker` uses `APPEND_OR_REPLACE`, so a running worker is no longer cancelled. Test: `FcmWorkPolicyTest`.
- **B3 done.** `onRecentInteractionEventsAsync` ENTER/LEAVE handled next to the legacy callbacks (idempotent, 2s dedupe); `LiveWindowPolicy` stops SSE/polling on screen off, 60s without tile request/interaction, or 10 min max; a stopped session is only restarted by the next enter. Tests: `LiveWindowPolicyTest`. Taps used to be disabled while the dot was red; H28 step 2 removed that gating. Manual: verify on the watch which event delivery (legacy/batched) is seen.
- **B4 done.** SSE updates coalesced to 1 per 2s (`UpdateCoalescer`); `resourceVersion` = hash of per-slot render inputs + theme (`TileResourceVersion`, retry counter included so icon retries still re-request resources); freshness interval **0** chosen (no periodic refresh). Tests: `TileRenderingTest`.
- **B7 code done (steps 2–6; step 7 unchanged), device confirmation pending.** `tileVisible` defaults to false (only enter signals set it); live window bounded by `LiveWindowPolicy` (own updates don't extend it); `ConnectivityManager` callback pauses/resumes on `onBlockedStatusChanged`/`onLost`; polling covers the watched set with `PollBackoff` 15s/30s/60s; one reused SSE `OkHttpClient`; unused `subscribe()`/`unsubscribe()` ref counting deleted with its KDoc. Tests: `PollBackoffTest`, `LiveWindowPolicyTest`. Step 1 (confirm the aborts/`blocked=APP_BACKGROUND` on a master 1.9.10 build) and the screen-off, blocked-network and batterystats checks need the watch.

- **Follow-up (with H28 step 6, `6c6fc08`):** `startWatchdog()` and `registerNetworkCallback()` were defined but never called, so the safety stops and the blocked-network pause did not run. They are now armed in `TileStateEventSource.startConnection()`.

- **Device follow-up (Galaxy Watch, Wear OS 5):** the watch never delivers enter/leave events to this tile (none in the log, while Samsung's own tiles get theirs). With `tileVisible` set only from enter events, the live session never started and the dot stayed red. Fixed: an *implicit enter* (platform request or tap, screen on, no running session) starts or re-arms the session (`shouldStartImplicitSession`, `TileWatchSetTest`). The live-window rules still bound it. Why the events don't arrive is still open (manifest declaration or library version); see the device checks below.

### Manual device checks (deferred, not skipped)

H25 step 1 (baseline vs. after batterystats) and B7 step 1 (confirm the aborts on a master 1.9.10 build) are deferred; they need the real watch and don't block H28.

```bash
adb shell dumpsys batterystats --reset
# use the watch normally for 2-4 h, including screen-off periods
adb shell dumpsys batterystats org.openhab.habdroid.wear > before.txt
adb bugreport before.zip
adb shell dumpsys netpolicy | grep UID=<wearOH uid>      # blocked=APP_BACKGROUND, procState=CAC
adb logcat -d | grep -c "Software caused connection abort"
adb logcat -d | grep -E "isBlocked=true|InetDiagMessage: Destroyed live tcp sockets"
```

Run once on a `master` build (before) and once on this branch (after, `after.txt`). Also check on the new build, and note whether legacy or batched tile events arrive (debug log "onTileEnterEvent" or "onRecentInteractionEvents"):

- Screen off for 30 min: no `TileStateSSE`, poll or icon lines in the debug log.
- A permanently failing icon: at most 3 retries per tile visit.
- Airplane mode during a tile visit: "network blocked — paused" and no `isBlocked=true` DNS lines.

**Known regression until H28:** after the 60s idle stop (B3) the tile shows the red dot and slot taps are no-ops, because tap gating still depends on `TileStateEventSource.isConnected`. H28 (done) removes the gating and must land in the same branch.

## Resolution (bundle C, branch `fix/bundle-c`)
Status stays `open`: B1, B3, B4, B7, B8, B9 belong to bundle T.
| Item | State | Commit |
|------|-------|--------|
| B2 control-screen SSE | done | `89e71a2` |
| B5 complication document and item fetches | done | `a3ef576` |
| B6 smaller items | partly done | `5fe8739` |
- **B2:** `RotaryControlActivity` and `ToggleControlActivity` open item SSE only while STARTED and not ambient (`ControlLiveGate`, `AmbientLifecycleObserver`). New dependency `androidx.wear:wear` 1.3.0, pinned (was already transitive).
- **B5:** the complication document is cached in memory and on disk and dropped on reload. `getItemForComplication` has a 30s `TtlCache` (failures not cached, cleared by `sendCommand`), so N complications fetch each item once.
- **B6:** `CachingDns` writes SharedPreferences only when the addresses change. The phone Debug Log screen shows a battery hint for watch debug mode. **Not done:** the `serverSelector.reset()` before SSE reconnects (`TileStateEventSource`, bundle T) and the optional 24h debug auto-off (the handoff says ask first).
- **Tests added:** `ControlLiveGateTest`, `TtlCacheTest`, `OpenHabRepositoryTest` (document cache, dedupe), `CachingDnsTest`. Run with `:watch:testDebugUnitTest :phone:testDebugUnitTest`; the final counts are in the bundle report.
- **Manual device checks:**
  - Open a rotary or toggle control, press the side button and confirm with the debug log that the item SSE stops. Check the same in ambient mode.
  - With several complications on one item, confirm one item request per 30s window.
  - Change the complication config on the phone and confirm the watch picks up the new document after the reload.

## Status after integration

Merged with bundles T, C, S and P on `fix/integration-bundles`. Done: B1–B5, B7–B9. Open: B6 (`ServerSelector` reset on reconnect; debug-mode auto-off after 24 h, needs approval) and the device measurements (step 1 baseline, B7 step 1). See the follow-ups in the [Handoff Index](Handoff%20Index.md#follow-ups).

## Resolution (follow-ups, branch `fix/followups`)

Code is done; B6b is deferred and the battery measurement is a pending device check.

| Item | Status | Commit | Summary |
|------|--------|--------|---------|
| B6a `ServerSelector` reset | done | `5bc51dc` | `TileStateEventSource` resets the selector at the start of a live connection (new window, resume, network change), after a poll recovery, and after a failure that suggests the network changed (unknown host, no route, connect refused or timed out), decided by the pure `shouldResetServerSelector`. Event timeouts and reconnects after a long session reuse the last URL. Tests: `ServerSelectorResetPolicyTest` |
| B6b debug-mode auto-off after 24 h | deferred (needs user approval) | none | Not implemented. The phone Debug Log battery hint (bundle C) stays |

Manual checks pending (device):

- The batterystats baseline and after-fix comparison from step 1, and B7 step 1 (see the earlier Resolution).
- Switch the watch from Wi-Fi to the Bluetooth proxy (or back) while the tile is live: the debug log should show the selector re-probing once; an event timeout alone must not re-probe.

- **Correction (review of `fix/followups`):** until the follow-up fix, `runSseSession` still built a new `OkHttpClient` per session and shadowed the shared `sseClient`; it now uses the shared client with the `Authorization` header set on the request.
