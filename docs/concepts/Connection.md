---
type: concept
title: Connection
tags: [concept, setup]
migrated-from: docs/connection.md
depends_on:
  - "development/Version Sync.md"
  - "features/Notifications.md"
  - "features/Phone Companion.md"
  - "reference/Tile Pages.md"
reviewed: 2026-12-21
---
# Connection Configuration

## Overview

wearOH works with two server connections, both configured in the phone companion ([Phone Companion](../features/Phone%20Companion.md) → Connection):

1. **Main Server** (synced to watch) — the openHAB instance the watch uses at runtime for item state, commands, SSE and tile config. Typically `https://myopenhab.org` (cloud relay) or any directly reachable URL.
2. **Config Server** (phone, optionally shared with watch) — a directly reachable openHAB instance (usually the local one) that the phone uses for all REST reads/writes: tile designer, complication editor, settings backup, push-readiness check and config-version check.

By default the watch only knows the Main Server. When **"Allow watch to use this server"** is on, the phone also sends the Config Server URL and credentials, and the watch races both servers ("Happy Eyeballs", see below).

## Connection Flow

```
┌──────────────────────────────────────────────────────────────┐
│  Phone Companion (PhoneCredentialStore, encrypted)            │
│                                                               │
│  Main Server ──────────────┐   Config Server ─────────────┐   │
│  (url, user, pass)         │   (url, user, pass, token)   │   │
│                            │                              │   │
│                            │   Tile/Complication editor,  │   │
│                            │   backup, fcm-config check   │   │
│                            ▼                              │   │
│   ConnectionPayload ◄── "Allow watch to use this server"  │   │
│   (MessageClient          ON  → local* fields filled      │   │
│    /openhab/connection)   OFF → local* fields empty       │   │
└────────────┬─────────────────────────────────────────────────┘
             ▼
┌──────────────────────────────────────────────────────────────┐
│  Watch                                                        │
│  CredentialStore (DataStore "openhab_wear_prefs")             │
│    server_url, username, password, user_key                   │
│    local_server_url, local_username, local_password,          │
│    local_api_token, device_name, binding_installed, debug_mode│
│                                                               │
│  ServerSelector  → races local vs cloud, caches winner        │
│  AuthInterceptor → rewrites placeholder URL + adds auth       │
│  CachingDns      → system DNS with persisted fallback         │
└──────────────────────────────────────────────────────────────┘
```

## Phone Connection Screen

Implemented by `ui/setup/SetupScreen.kt` + `SetupViewModel`. Sections from top to bottom:

### Identity

| Field | Description |
|-------|-------------|
| User Key | Optional namespace for multi-user setups. Input is lower-cased and filtered to `[a-z0-9_-]`. Empty = shared `wear:tile`, otherwise `wear:tile:{userKey}` (`SyncConstants.tileNamespace()`). Shown next to the version on the home screen. |
| Watch Device Name | Friendly name (e.g. "Joe's Watch"). Sent to the watch as `deviceName` (used by the MobileAudio binding to identify the device) and used to name the settings backup item (see [Settings Backup](#settings-backup)). |

### Main Server

| Field | Description |
|-------|-------------|
| Server URL | Pre-filled with `https://myopenhab.org` until a value is saved. |
| Username / Password | Basic Auth only. The main server has no API-token option. |
| Test Connection | `GET {url}/rest/items?fields=name&limit=1` with Basic Auth if both fields are set. 401 → "Invalid username or password", 404 → server/REST not found. |

### Config Server

| Field | Description |
|-------|-------------|
| Server URL | Placeholder `https://openhab.example.com`. |
| Authentication | Segmented button: **Basic Auth** or **API Token**. The selection only switches which fields are shown. |
| Username / Password | Basic Auth credentials. |
| API Token | Masked field; generated in openHAB Settings › API Security. |
| Test Connection | `GET {url}/rest/ui/components/{namespace}`, then `POST` a throw-away component `_connection_test_{millis}` (`component: wear:test`) and `DELETE` it. A failed write shows "Write access denied — enable Basic Auth in Settings > API Security". |
| Allow watch to use this server | Shown only when a Config Server URL is entered. Persisted immediately (`watch_use_local_server`, default off). Controls whether the local fields of `ConnectionPayload` are filled. |

**Auth resolution** (`LocalServerConfig.resolveAuthHeader()`, also used by `TileApiService`, `ServerBackupRepository`, `ConnectionTester`): API token → `Bearer {token}`; else username + password → Basic; else no header. The token is saved regardless of the segmented-button selection, so a stored token always wins.

Why both modes exist: openHAB 5+ disables Basic Auth for the REST API by default (`allowBasicAuth`), so an API token is the usual choice; Basic Auth works when it is enabled. myopenhab.org cannot be used as Config Server for writes (the help text in the app states the cloud relay does not support REST write operations).

**Single-URL hint.** When the Main Server URL is a public hostname (not `localhost`, a private/link-local IP, a single-label name or `.local`/`.lan`/`.home`) and "Allow watch to use this server" is off or there is no Config Server, a one-line tip appears under the toggle: "Tip: allow the watch to use your local server for faster access at home." (`shouldShowLocalServerTip`, `ConnectionHints.kt`). Without a local URL the watch reaches the server through its public address at home, which is slow or fails without NAT loopback.

The tile designer requires a Config Server **with credentials** (Basic or token); otherwise it shows "Local server not configured — required for tile designer". There is no read-only fallback to the Main Server. The home screen's "Content Design" card is disabled until the Config Server test succeeded or a Config Server password/token is stored.

### Other

| Field | Description |
|-------|-------------|
| Google Cloud TTS API Key (optional) | Masked. Test sends a minimal `text:synthesize` request (400 → invalid key, 403 → key not authorized for TTS). Sent to the watch as `googleTtsApiKey`. |

### Save & Sync

The single **Save & Sync** button (`SetupViewModel.sendToWatch()`):

1. If there are unsaved changes, it first saves and waits for the outcome: it tests Main Server, Config Server and TTS key (each only if filled in). Any failure opens a "Connection issues" dialog listing the errors with **Save anyway** / **Cancel**. **Cancel** sends nothing; **Save anyway** saves, then continues the sync. A failed store write ends the sync with an error.
2. Only after the store write it sends one `ConnectionPayload` with `triggerReload = true`, built from the stored values. On success the watch chip shows "Synced" and the out-of-sync check re-runs after 10 s.
3. Like **Sync to Watch** on Home, the sync is blocked while the watch app version is incompatible ([Version Sync](../development/Version%20Sync.md)).

A plain save (without sync) still pushes a `ConnectionPayload` (`triggerReload = false`) when a watch node is connected.

Stored passwords/keys are never shown; the field displays dots and is only replaced when edited in the current session. Leaving the screen with unsaved changes prompts "Discard changes?".

`sendConnection()` fails fast with "No network connection" (phone has no internet-capable network) or "No watch connected" (no connected node).

## Credential Sync (Phone → Watch)

Connection data goes over **MessageClient** to `/openhab/connection` (`SyncConstants.PATH_CONNECTION`) as JSON `ConnectionPayload`. It contains secrets and is deliberately not a DataItem. Settings use a separate DataItem (see [Watch Settings DataItem](#watch-settings-dataitem)).

### ConnectionPayload

```json
{
  "serverUrl": "https://myopenhab.org",
  "username": "user@example.com",
  "password": "<secret>",
  "userKey": "joe",
  "localServerUrl": "http://192.168.1.100:8080",
  "localUsername": "admin",
  "localPassword": "<secret>",
  "localApiToken": "<secret>",
  "resolvedIps": ["1.2.3.4"],
  "deviceName": "Joe's Watch",
  "bindingInstalled": true,
  "googleTtsApiKey": "<secret>",
  "triggerReload": false
}
```

| Field | Source on phone | Use on watch |
|-------|-----------------|--------------|
| `serverUrl`, `username`, `password`, `userKey` | Setup UI state (password from store unless edited) | `CredentialStore.saveCredentials()` |
| `localServerUrl`, `localUsername`, `localPassword`, `localApiToken` | Stored Config Server, **only if** "Allow watch to use this server" is on; otherwise empty strings | `saveLocalServerUrl()` (empty = cloud-only) |
| `resolvedIps` | Filled by `PhoneDataLayerSender` by resolving the **Main Server** host (IPv4 literal hosts are passed through) | `CachingDns.seedCache()` |
| `deviceName` | Stored device name | `saveDeviceName()` |
| `bindingInstalled` | Last result of the push-readiness check (see [Push Readiness (MobileAudio Binding)](#push-readiness-mobileaudio-binding)) | `saveBindingInstalled()` |
| `googleTtsApiKey` | Stored or edited key | Saved to `VoicePreferenceStore` only if non-blank |
| `triggerReload` | `true` from Save & Sync / Sync to Watch, `false` from auto-sync on save | Clears cache and reloads |

### Watch processing (`WearDataLayerListenerService.handleConnectionMessage`)

1. Save credentials, device name, binding flag and local server config.
2. `ServerSelector.reset()` — next request re-races.
3. Seed DNS cache for the Main Server host with `resolvedIps`.
4. Save the Google TTS key (if non-blank).
5. Schedule `FcmConfigWorker` (it skips when `bindingInstalled` is false; on success it chains `FcmRegistrationWorker`).
6. Stop `TileStateEventSource` so SSE reconnects with the new server.
7. If `triggerReload`: `repository.clearAndReload()` and request an update of all complications.
8. Request a tile update.

### Requirements

- Phone and watch paired; Data Layer reachable (Bluetooth or cloud).
- Both apps signed with the same key.
- Capabilities: watch advertises `openhab_watch_app`, phone advertises `openhab_phone_app` (`res/values/wear.xml`).

## Watch Settings DataItem

All non-secret settings plus watch status live in one DataItem at `/openhab/watch-settings` (`WatchSettingsPayload.DATA_PATH`), persisted by Play Services on both sides and readable offline.

**Two items, one authoritative.** A DataItem URI host is the writing node, so the phone (`wear://<phoneNode>/openhab/watch-settings`) and the watch (`wear://<watchNode>/…`) each own a separate item. The **watch's item is authoritative**: the phone reads it (node from `PhoneDataLayerSender.getConnectedWatch()`; if unknown, the newest item by `writtenAt`), and the watch reads its own item as its state. The phone's item is only incoming changes for the watch, and a restore source when the watch has no item of its own (reinstall). The choice is `WatchSettingsPayload.selectAuthoritative()`. Every write by either side sets `writtenAt` (millis), which is not a setting (excluded from `settingsEqual()` and the server backup); it makes a repeated value (A→B→A) a real DataItem change so `onDataChanged` fires. The phone's item is not deleted after the watch applies it (the optional cleanup was not done).

| Group | Fields | Writer |
|-------|--------|--------|
| Voice | `voiceCommandsEnabled` (true), `readAloudEnabled` (false), `useServerTts` (false), `serverTtsVoice` ("en-US-Wavenet-D"), `speechRate` (1.0), `pitch` (1.0) | phone and watch |
| Notifications | `notificationsEnabled` (true), `notificationReadAloudEnabled` (false), `chimeEnabled` (true), `chimeSound` ("default"), `minReadAloudPriority` ("normal") | phone and watch |
| Appearance / debug | `theme` (""), `appLanguage` ("" = system language, otherwise a BCP-47 tag from `SupportedLanguages`; unknown tags read as ""), `debugMode` (false) | phone and watch |
| Status | `configTimestamp` (holds the loaded `configVersion`), `screenWidthDp`, `appVersion`, `appVersionCode`, `hasSpeaker` | watch only |

- **Phone writes** (`WatchSettingsDataItemClient.writeSettings()`): reads the watch's item, copies the watch-owned status fields into the new payload, writes with `setUrgent()`.
- **Watch writes** (write-back): changes made on the watch (Settings › Voice / Notifications, theme picker, debug mode) update `WatchSettingsDataStore` and publish the full item, so the phone sees them. All mutations run under one lock, in order, and only after `initialize()`. The theme picker publishes 300 ms after the crown stops.
- **Watch applies** (`onDataChanged`): an event whose URI host is the watch's own node id is its own write and is ignored; while the local node id is unknown every event is ignored (the id is asked again on the next event), so the watch's own echo can't revert it. A phone write with different settings is applied to the voice/notification preference stores, `ThemeStore`, `AppLog.debugMode` and `CredentialStore.debugMode` first, then published through `WatchSettingsDataStore` (a process death in between doesn't lose the phone's change), and the tile is refreshed. A phone write with the same settings but stale status fields (stale read-modify-write) makes the watch re-publish its state.
- **Watch startup** (`WatchSettingsDataStore.initialize()`): reads the existing item, takes the settings fields from the watch preference stores (what the watch actually uses), refreshes `appVersion`/`appVersionCode`/`hasSpeaker` (`FEATURE_AUDIO_OUTPUT`), writes it, writes again after 3 s to override a racing phone write, then deletes the legacy `/openhab/status` item.
- **Phone Watch Settings screen**: `WatchSettingsViewModel` collects `WatchSettingsDataItemClient.observeWatchChanges()` (a `DataClient.OnDataChangedListener` that skips the phone's own writes and is removed when the ViewModel is cleared) and replaces its snapshot, so a phone edit is built on the latest watch state.
- **Phone listener** (`PhoneWearListenerService`, DATA_CHANGED filter `/openhab/watch-settings`): forwards `appVersion` to `WatchVersionHolder` and `theme` to `ThemeHolder`, which stores it (upper-cased) as the phone's selected theme. The phone UI accent follows this theme.

## Config Sync Detection

`SetupViewModel.checkConfigSync()` runs on home-screen resume:

1. Reads `configTimestamp` from the DataItem. Missing → "out of sync".
2. Fetches `configVersion` from `GET {server}/rest/ui/components/{namespace}/main` (`ConnectionTester.fetchConfigVersion`). With a Config Server it uses only the Config Server's own auth (Bearer token > Basic > none); otherwise the Main Server with its Basic credentials. Credentials are never mixed between the two servers.
3. Out of sync if the versions differ. If the server version can't be read, or the check fails, the hint is cleared (unknown is not "out of sync").

When out of sync, "Watch config out of sync" appears above **Sync to Watch** in the Content Design card. The tile designer bumps the main page's `configVersion` on every save (see [Tile Pages](../reference/Tile%20Pages.md)).

## Watch-Side Connection Handling

### ServerSelector (Happy Eyeballs)

`data/api/ServerSelector.kt`, singleton, result cached for the process lifetime until `reset()`.

- No local URL stored → cloud URL, no race.
- Local URL equals cloud URL → cloud URL, no race.
- Otherwise both are probed in parallel with `HEAD {base}/rest/` using the `probeClient` (5 s connect/read/write timeouts, `CachingDns`) and the matching auth header. Each probe is capped at `PROBE_TIMEOUT_MS = 5000`.
- Local gets a `LOCAL_PREFERENCE_MS = 500` head start: if it succeeds within 500 ms it wins. After that, the first **successful** probe wins.
- A probe is successful for HTTP 100–499 (401 counts as reachable); 5xx and exceptions count as unreachable.
- Neither reachable → cloud URL (the real request fails with a meaningful error).
- `reset()` is called on phone connection sync, by `TileStateEventSource` at the start of a live connection and after a failure that suggests the network changed (unknown host, no route, connect refused or timed out; `shouldResetServerSelector`), not after event timeouts or long sessions, and by `FcmConfigWorker` / `FcmRegistrationWorker`.
- `DefaultNetworkMonitor` (singleton, started from `OpenHabWearApp.onCreate`) holds one process-wide default network callback and calls `reset()` when the default network really changes (`NetworkChangeTracker`; not the first callback, not blocked-status changes). So the next request re-races even when no tile live connection runs.
- `AuthInterceptor` fails over once: if `chain.proceed` throws a failure where the request never reached the server (`shouldFailOver(method, failure)`: unknown host, no route, connect refused, connect timeout; also any socket timeout for GET/HEAD), it resets the selector, re-races, and retries once against the new winner with that server's auth header. If the winner is unchanged it rethrows. Requests with a body are not retried after a read timeout or any response, so a command is never sent twice. The failover is logged in debug mode as `Failover: local -> cloud`.

`resolveAuthHeader()`: local active → Bearer token > Basic(local user/pass) > none; cloud active → Basic(cloud user/pass) > none.

### AuthInterceptor

On the main `OkHttpClient` (`CachingDns`, 30 s timeouts; header logging in debug builds, see [In transit](#in-transit)):

1. A request not addressed to the Retrofit placeholder host (`https://placeholder.openhab.org/`) passes through unchanged and without credentials. Only openHAB requests are rewritten and authenticated.
2. If no credentials are stored, the request passes through unchanged.
3. Gets the cached winner or triggers `resolveUrl()`.
4. Replaces `https://placeholder.openhab.org/` (Retrofit base URL) with the active server.
5. Adds `Authorization` for the active server (same priority as `resolveAuthHeader()`).

### Connection paths

| Path | Server selection | Auth |
|------|------------------|------|
| Retrofit API (items, commands, tile config, complications) | `AuthInterceptor` | `AuthInterceptor` |
| `TileStateEventSource` (tile SSE) | `reset()` + `resolveUrl()` at connection start and after network-change failures (other reconnects reuse the last URL) | `resolveAuthHeader()` |
| `OpenHabRepository.observeItemState` (single-item SSE) | cached winner or `resolveUrl()` | `resolveAuthHeader()` |
| `FcmConfigWorker`, `FcmRegistrationWorker` | `reset()` + `resolveUrl()` | `resolveAuthHeader()` |
| `AudioUrlPlayer` | `resolveUrl()` | `resolveAuthHeader()`, `plainClient` |
| `IconResolver` openHAB icons | main client (`AuthInterceptor`) | `AuthInterceptor` |
| `IconResolver` Iconify/Material icons | `plainClient` (no interceptor) | none |
| `ServerTtsPlayer` and the watch voice list (Google TTS) | `plainClient` (no interceptor) | API key only, no openHAB credentials |

### CachingDns

`data/api/CachingDns.kt`, used by all three watch OkHttp clients.

- Tries `Dns.SYSTEM`; on success updates the in-memory map and the `dns_cache` SharedPreferences.
- On `UnknownHostException` returns the cached addresses; without a cache entry it rethrows.
- `seedCache(host, ips)` (from `resolvedIps`) only writes when the host has no entry yet, so it never overrides fresher data.

### Watch-side setup paths

- **Phone sync** is the only user-facing path. The watch launcher's **Setup on Phone** button sends `/openhab/open-app` to the phone, which opens `MainActivity`.
- **ADB injection** for development, debug builds only (`ui/setup/DebugSetupActivity` lives in the `debug` source set with its own manifest):

  ```bash
  adb -s <watch-serial> shell am start \
    -n org.openhab.habdroid.wear/.ui.setup.DebugSetupActivity \
    --es url "https://myopenhab.org" --es user "user@example.com" --es pass "<password>"
  ```

  Writes main credentials only (no local server, no `ServerSelector.reset()`). Release builds don't contain the activity.

## Push Readiness (MobileAudio Binding)

When the phone's Watch Settings screen opens, `WatchSettingsViewModel.checkBindingInstalled()` calls `GET {configServer}/mobileaudio/fcm-config` with Config Server auth (`ConnectionTester.checkFcmReady`). Any 2xx = ready; anything else (including the binding's 503 "not ready" and 404 "no client config") or no Config Server = not ready. The result is stored as `binding_installed` and reaches the watch with the **next** `ConnectionPayload`.

Effects:
- Phone: the Notifications section shows an explanation instead of controls; overview subtitle "Not available".
- Watch: `FcmConfigWorker` and `FcmRegistrationWorker` skip when `bindingInstalled` is false.

When enabled, `FcmConfigWorker` fetches `{server}/mobileaudio/fcm-config` via `ServerSelector` (200 → store Firebase client config and chain registration; 404/503 → clear config; 401/403 → fail; 5xx/network → retry). Registration uses `/mobileaudio/register`. See [Notifications](../features/Notifications.md).

## Settings Backup

Optional server backup of the settings DataItem, toggled in Watch Settings › Misc › **Server Backup** (`backup_enabled`, default off). Implemented by `ServerBackupRepository` against the **Config Server**.

- Item name: `{sanitized deviceName}_Config`, where sanitize strips every non-alphanumeric character (matches the binding's `sanitizeId`). Example: `Joe's Watch` → `JoesWatch_Config`.
- `PUT /rest/items/{item}` creates/updates a `String` item labelled `Wear OS Config ({deviceName})`, tag `WearOSConfig`.
- `PUT /rest/items/{item}/metadata/wearConfig` with `value = "2"` (`SCHEMA_VERSION`) and `config` = the 13 settings fields as strings (`toMetadataConfig()`; status fields excluded).
- Writes are debounced 2 s (`BACKUP_DEBOUNCE_MS`) and triggered by any change of the settings payload (including theme), plus once when backup is enabled. Opening the screen does not write.
- Skipped with a visible reason when no Config Server ("Config server not configured") or no device name ("Set a watch device name to enable backup").
- **Restore from Backup** reads `GET /rest/items/{item}?metadata=wearConfig`, parses it with `fromMetadataConfig()` and writes it to the watch DataItem. Errors: "Config server not configured", "Device name not configured", "No backup found for '{deviceName}'".

## Security

### Phone storage
- `EncryptedSharedPreferences` file `openhab_credentials_encrypted`: AES-256-SIV keys, AES-256-GCM values, master key in Android Keystore.
- Holds main and config credentials, API token, Google TTS key, user key, device name, theme, toggles.
- If the prefs cannot be decrypted (keystore mismatch after reinstall), the file is cleared and recreated.
- The manifest sets `android:allowBackup="true"`.

### Watch storage
- DataStore Preferences `openhab_wear_prefs` (not encrypted), app-sandboxed, wiped on uninstall/factory reset.
- Holds cloud and local credentials, API token, FCM client config and last registered token.

### In transit
- Data Layer traffic is encrypted by Play Services.
- Both apps' network security configs allow cleartext HTTP and trust user-installed CAs, so `http://` LAN URLs work; use HTTPS for anything outside the LAN.
- Debug builds log HTTP headers on both apps (`HttpLoggingInterceptor.Level.HEADERS`, no bodies). `Authorization` is redacted on both; the watch also redacts `Cookie` and `Set-Cookie`. A `key=` query parameter (Google TTS API key) is masked (`LogRedaction.redactApiKey`). Release builds don't log HTTP traffic.
