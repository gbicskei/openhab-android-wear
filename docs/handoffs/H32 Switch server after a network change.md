---
type: handoff
title: "H32 Switch server after a network change"
id: H32
status: open
priority: P2
area: watch
tags: [handoff]
---
# H32 Switch server after a network change

## Goal
When the watch leaves the home network, its next openHAB request goes to the cloud server (myopenHAB or the user's public URL) instead of failing against the local address, and when it comes home it goes back to the local server, without restarting the app or opening the tile first.

## Context
A tester on the openHAB community forum reported that with a local server configured, the app does not switch to myopenhab.org when the local connection is lost, unlike the official openHAB app. Part of the answer is setup: switching needs the cloud as **Main Server** and the local address as **Config Server** with "Allow watch to use this server" ([Connection](../concepts/Connection.md#serverselector-happy-eyeballs)). This package fixes the part that is a defect.

How it works today: `ServerSelector` races the local and the cloud URL once and caches the winner for the process lifetime. The cache is reset only on a phone sync, by the FCM workers, and by `TileStateEventSource` when a tile live connection starts or fails with a network-type error. Commands and reads go through `AuthInterceptor`, which only uses the cached winner. So when the process survives a move from home Wi-Fi to LTE and the user acts from a control screen, a complication, the main screen or voice, without the tile's live connection running, every request goes to the unreachable local address and fails (after the connect timeout of the main client), with no switch.

## Evidence
- `watch/src/main/java/org/openhab/habdroid/wear/data/api/ServerSelector.kt` → `resolveUrl()` (cached `activeUrl`, race with `LOCAL_PREFERENCE_MS = 500`, `PROBE_TIMEOUT_MS = 5000`), `reset()`, `getActiveUrlOrDefault()`, `isLocalActive()`.
- `watch/src/main/java/org/openhab/habdroid/wear/data/api/AuthInterceptor.kt` → `intercept()`: `serverSelector.getActiveUrlOrDefault() ?: serverSelector.resolveUrl()`, rewrites the placeholder host, adds the auth header for the active server, `chain.proceed(...)`; no handling of a failed connect.
- Reset callers: `sync/WearDataLayerListenerService.kt` (~line 160, phone sync), `notification/FcmRegistrationWorker.kt` and `FcmConfigWorker.kt` (~line 69), `data/api/TileStateEventSource.kt` (~line 362, `shouldResetServerSelector(connectionStart, lastSessionFailure)`).
- `watch/src/main/java/org/openhab/habdroid/wear/data/api/ServerSelectorResetPolicy.kt` → `failureSuggestsNetworkChange(failure)`: `UnknownHostException`, `NoRouteToHostException`, `ConnectException`, `SocketTimeoutException` in the cause chain.
- Default-network tracking exists only inside `TileStateEventSource.registerNetworkCallback()` (`ConnectivityManager.registerDefaultNetworkCallback`, `NetworkChangeTracker.onAvailable` returns whether the default network changed), registered only while a tile connection runs.
- `watch/.../data/repository/OpenHabRepository.kt` → `sendCommand()` (~line 549): `apiService.sendCommand(...)` inside `runCatching`, no retry.
- Tests: `watch/src/test/.../data/api/AuthInterceptorTest.kt`, `ServerSelectorResetPolicyTest.kt`, `NetworkChangeTrackerTest.kt`.

## Required changes
1. **Re-race on a default-network change, process-wide.** Register one default network callback for the app process (e.g. a small singleton started from `OpenHabWearApp.onCreate`, reusing `NetworkChangeTracker`) and call `serverSelector.reset()` when the default network really changes (not on the first callback, not on blocked-status changes). `TileStateEventSource` keeps its own callback for its live connection.
2. **Fail over inside `AuthInterceptor`.** When `chain.proceed` throws for an openHAB request and the failure means the request never reached the server, reset the selector, resolve again, and if the new winner differs from the URL that failed, retry the request **once** against it with the matching auth header. If the winner is the same, rethrow.
   - Retry a request with a body (`POST` commands, `PUT`) only for failures before the request was sent: `UnknownHostException`, `NoRouteToHostException`, `ConnectException`, and a connect timeout. Do not retry after a read timeout or a server response: the command may have arrived.
   - `GET` may also be retried after a `SocketTimeoutException`.
   - Put the decision in a pure function next to `failureSuggestsNetworkChange` (e.g. `shouldFailOver(method, failure)`) so it is unit-tested.
3. **No retry loops.** One failover per request; the retried request is not retried again.
4. **Logging** (debug log): failover from which server type to which (local / cloud), never the URLs' credentials.

## Acceptance criteria
- [ ] With a local and a cloud server configured, switching the watch from home Wi-Fi to LTE (Wi-Fi off, phone away) and sending a command from a control screen or the main screen succeeds through the cloud, without opening the tile first.
- [ ] Back home, after the default network changes, the next request uses the local server again.
- [ ] A command is never sent twice: no retry after a read timeout or after any HTTP response.
- [ ] With only one server configured (no local URL, or local = cloud), behaviour is unchanged.
- [ ] Unit tests: `shouldFailOver` table (method × exception, including a read timeout and a connect timeout); `AuthInterceptor` retries once against the new winner and rethrows when the winner is unchanged; the network callback resets the selector only on a real default-network change.
- [ ] `./gradlew :watch:assembleDebug :phone:assembleDebug` and `./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest :shared:testDebugUnitTest` pass; `:watch:lintDebug` shows no errors.

## Tests
- Unit tests as listed (extend `AuthInterceptorTest`, `ServerSelectorResetPolicyTest`).
- Manual checks (owner, internal track, debug mode on for the log): leave home with the app process alive (open the app at home, close it, switch Wi-Fi off), then (a) command from a complication-opened control screen, (b) main screen reload, (c) voice command; come back home and repeat; check the debug log for the failover line and the new race winner.

## Out of scope
- The phone app's connection handling.
- Shorter client timeouts (a separate decision; the probe already caps a stalled connect at 5 s).
- The setup wording in the phone app; see Docs to update for the User Guide.

## Docs to update
- [Connection](../concepts/Connection.md): `ServerSelector` reset triggers (process-wide network change) and the interceptor failover.
- [User Guide](../features/User%20Guide.md): in "Connect to your server", say that switching between home and away needs the cloud (or a public URL) as Main Server and the local address as Config Server with "Allow watch to use this server"; with only a local Main Server there is nothing to switch to.
