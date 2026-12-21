---
type: development
title: Version Sync
tags: [development]
migrated-from: docs/version-sync.md
---
# Version Sync & Update Enforcement

## Overview

The phone companion and watch app share one `versionName` (from `appVersionName` in `gradle.properties`). When the phone runs a newer **major.minor** than the watch, the phone pauses watch sync so it does not send incompatible data. Patch differences are allowed. The phone also keeps itself current with a Play Core IMMEDIATE in-app update.

Development builds (`.dev` suffix) are exempt from all version blocking.

## How It Works

```
┌──────────────────┐   DataItem /openhab/watch-settings   ┌──────────────────┐
│   Phone App      │ ◄─────────── appVersion ─────────────│   Watch App      │
│   (v1.10.0)      │                                      │   (v1.9.4)       │
│                  │ ───── PATH_VERSION_REQUEST ────────► │                  │
│                  │ ◄──── PATH_VERSION_RESPONSE ──────── │                  │
│                  │          "1.9.4"                     │                  │
│ VersionCompat:   │                                      │                  │
│ "1.10" ≠ "1.9"   │                                      │                  │
│ → block sync     │                                      │                  │
│ → show banner    │                                      │                  │
└──────────────────┘                                      └──────────────────┘
```

### Step-by-step flow

1. **Phone app resumes** → `MainActivity.checkForAppUpdate()` runs the Play Core IMMEDIATE flow if an update is available.
2. **Phone sees a watch node** (`PhoneDataLayerSender.watchConnectionState`, polled every 5 s) → `SetupViewModel.loadWatchVersionFromDataItem()`:
   - If `WatchVersionHolder` is still empty, it is **seeded** from `appVersion` in the `/openhab/watch-settings` DataItem.
   - A live `PATH_VERSION_REQUEST` is always sent.
3. **Watch** (`WearDataLayerListenerService.handleVersionRequest`) replies to the sender node with `BuildConfig.VERSION_NAME` on `PATH_VERSION_RESPONSE`.
4. **Phone** (`PhoneWearListenerService`) writes the reply into `WatchVersionHolder`. The live reply is authoritative; the DataItem value only seeds an empty holder and never overwrites a version confirmed live this session. `appVersion` changes arriving via `onDataChanged` also update the holder.
5. `SetupViewModel.observeWatchVersion()` combines the watch connection state with `WatchVersionHolder` and derives `watchVersionMismatch` from both (`computeWatchVersionMismatch`): a mismatch needs a connected watch with the app installed and a version that `VersionCompat.shouldBlockSync()` rejects. Because the connection is part of the input, a reconnect with an unchanged version re-evaluates the flag.
6. **If blocked:** `canSendToWatch` is false (Sync to Watch disabled), the Connection screen's **Save & Sync** saves but does not sync ("Watch app version is incompatible…"), and the home screen shows the warning banner.
7. **When the watch is updated**, the next live reply clears the mismatch. While the watch is disconnected the flag is false; it comes back on reconnect if the version is still incompatible.

Why live beats the DataItem: the persisted `appVersion` can lag right after an update, or be re-published stale by a phone read-modify-write. The watch also defends against this: it rewrites its status 3 s after startup and re-asserts its status fields whenever an incoming DataItem has matching settings but different status values (see [Connection: Watch Settings DataItem](../concepts/Connection.md#watch-settings-dataitem)).

## Version Naming

| Build type | versionName | Example |
|-----------|-------------|---------|
| Release (Play Store) | `X.Y.Z` | `1.9.10` |
| Debug (local) | `X.Y.Z.dev` | `1.9.10.dev` |

Both modules read `appVersionName` from `gradle.properties`. Debug builds append `.dev` via `versionNameSuffix = ".dev"` in each module's `build.gradle.kts`.

### Version codes

Phone and watch have separate `versionCode` values (required by Play Store):

```properties
# gradle.properties
appVersionName=1.9.10
appVersionCodePhone=132
appVersionCodeWatch=131
```

`versionCode` is not used for compatibility checks. The watch publishes it as `appVersionCode` in the DataItem; the phone only shows it in the debug log export header.

## VersionCompat Logic

`shared/.../sync/VersionCompat.kt`:

```kotlin
object VersionCompat {
    private const val DEV_SUFFIX = ".dev"

    fun shouldBlockSync(phoneVersion: String, watchVersion: String): Boolean {
        if (isDevBuild(phoneVersion) || isDevBuild(watchVersion)) return false
        return majorMinor(phoneVersion) != majorMinor(watchVersion)
    }

    fun isDevBuild(versionName: String): Boolean = versionName.endsWith(DEV_SUFFIX)

    fun baseVersion(versionName: String): String = versionName.removeSuffix(DEV_SUFFIX)

    // "1.5.2" → "1.5"; versions with fewer than two segments are compared as-is
    private fun majorMinor(versionName: String): String { /* ... */ }
}
```

Rules:
- Either side `.dev` → never block.
- Otherwise block only if `major.minor` differs (`1.5.0` phone + `1.5.1` watch = OK; `1.6.0` + `1.5.9` = blocked).
- The check is symmetric: a watch newer than the phone (in major.minor) also blocks.

On the phone, both `observeWatchVersion()` and `loadWatchVersionFromDataItem()` return early when the phone itself is a `.dev` build, so no request is sent and the banner never appears.

## Play Core In-App Update (Phone)

`phone/.../ui/MainActivity.kt`:

- `AppUpdateManager` with `AppUpdateType.IMMEDIATE`, checked on every `onResume()`.
- Skipped for `.dev` builds.
- Also restarts the flow for `DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS`.
- If the user cancels, it re-prompts on the next resume. Failures (no Play Store) are ignored.

## Data Layer Paths

| Constant | Path | Type | Direction | Purpose |
|----------|------|------|-----------|---------|
| `PATH_VERSION_REQUEST` | `/openhab/version-request` | Message (empty) | Phone → Watch | Ask for the running version |
| `PATH_VERSION_RESPONSE` | `/openhab/version-response` | Message (UTF-8 versionName) | Watch → Phone | Live version reply |
| `WatchSettingsPayload.DATA_PATH` | `/openhab/watch-settings` | DataItem | Watch → Phone (status fields) | `appVersion`, `appVersionCode` seed value |

## Component Responsibilities

| Component | Module | Role |
|-----------|--------|------|
| `VersionCompat` | shared | Pure logic: dev detection, major.minor compare |
| `WatchSettingsDataStore.initialize()` | watch | Publishes `appVersion`/`appVersionCode` to the DataItem on startup (+ 3 s re-assert) |
| `WearDataLayerListenerService` | watch | Answers `PATH_VERSION_REQUEST`; re-asserts stale status fields |
| `PhoneDataLayerSender.requestWatchVersion()` | phone | Sends the request to the first connected node |
| `PhoneWearListenerService` | phone | Receives the reply and DataItem `appVersion`, updates the holder |
| `WatchVersionHolder` | phone | Process-wide `StateFlow<String?>` |
| `SetupViewModel` | phone | Seeds from DataItem, requests live version, computes `watchVersionMismatch` |
| `HomeScreen` / `WatchOutdatedBanner` | phone | Banner + disabled Sync to Watch |

## UI Behavior

When `watchVersionMismatch == true` the home screen shows an error-coloured banner below the watch status chip:

- Icon: Warning
- Title: "Watch app outdated — sync paused"
- Detail: "Phone: v{phone} · Watch: v{watch}" ("unknown" if no watch version)
- Help: "Update the watch app from Play Store"

**Sync to Watch** in the Content Design card is disabled. The Connection screen's **Save & Sync** still saves, but ends with the error "Watch app version is incompatible. Update both apps to the same version, then sync." instead of syncing.

### What the user should do

1. Update the watch app from Play Store.
2. Return to the phone companion. The next version reply clears the banner.

## Development Workflow

- Debug builds of either app produce `X.Y.Z.dev`, so mismatched debug builds never block.
- The in-app update check never runs for debug builds.
- To test blocking locally, temporarily set one module's `versionNameSuffix` to `""` and give the modules different major.minor versions.

## Releasing a New Version

1. Bump `appVersionName` in `gradle.properties`.
2. Bump `appVersionCodePhone` and `appVersionCodeWatch`.
3. Build release AABs for both modules and upload them in the same release.
4. A patch-only bump never blocks. For a major/minor bump, phones that update first will pause sync until the watch update arrives.
