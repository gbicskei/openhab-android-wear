---
type: development
title: Distribution
tags: [development, release]
migrated-from: docs/distribution.md
depends_on:
  - "development/Version Sync.md"
---
# Distribution

## Overview

Wear OS apps cannot be sideloaded by regular users, so Google Play is the distribution channel. Watch and phone apps share the applicationId `org.openhab.habdroid.wear` and are published under one Play listing, each to its own form-factor track (phone tracks and `wear:` tracks).

| Method | Audience |
|--------|----------|
| ADB install | Developers with wireless debugging (see [Development: Deploy](Development.md#deploy)) |
| Play internal testing | Up to 100 testers by email |
| Play closed testing | Opt-in testers (watch track: `wear:alpha`) |
| Play open testing / production | Public |

Release flow (details in [CI](CI.md)):

1. Open a PR to `develop` that updates `releaseNotes` (and `appVersionName` if needed) in `gradle.properties`, and add the `release` label.
2. On merge, the Release workflow bumps the version codes, commits and tags the bump, builds the signed AABs and uploads them to the internal tracks.
3. Promote the release to closed testing (alpha) and later production in Play Console, for phone and watch. The same version codes are reused; nothing is rebuilt.

The local scripts remain for manual work: `build-release.sh` only builds, `bump-version.sh` bumps the codes, `upload-to-play.sh` uploads. There is no fastlane lane.

## Signing

### Create a release keystore (one-time)

```bash
./scripts/generate-keystore.sh
```

Creates `openhab-wear-release.jks` in the repo root (RSA 2048, validity 10000 days, alias `openhab-wear`). Passwords are prompted, or read from `KEYSTORE_PASSWORD` / `KEY_PASSWORD`. The script refuses to overwrite an existing keystore. Back the file up: losing it means you cannot publish updates.

### Configure signing

Both `watch/build.gradle.kts` and `phone/build.gradle.kts` read `keystore.properties` from the repo root if it exists. Start from the template:

```bash
cp keystore.properties.template keystore.properties
```

```properties
storeFile=../openhab-wear-release.jks
storePassword=
keyAlias=openhab-wear
keyPassword=
```

`keystore.properties`, `*.jks`, `*.keystore`, `*.apk`, `*.aab` and `play-service-account.json` are gitignored. When the file is present, both `release` and `debug` builds are signed with this key. Play App Signing is used, so this is the upload key.

### Output locations

- Watch AAB: `watch/build/outputs/bundle/release/watch-release.aab`
- Phone AAB: `phone/build/outputs/bundle/release/phone-release.aab`
- Release APKs (for ADB): `watch/build/outputs/apk/release/watch-release.apk`, `phone/build/outputs/apk/release/phone-release.apk`

## build-release.sh

```bash
./scripts/build-release.sh
```

Builds both release AABs with the version codes currently in `gradle.properties` and checks that they exist. It takes no arguments and never bumps, commits, tags or pushes: the Release workflow owns those steps, so a local run cannot collide with it.

## bump-version.sh

```bash
./scripts/bump-version.sh --dry-run   # print the new codes only
./scripts/bump-version.sh             # write them to gradle.properties
```

Sets watch = max+1 and phone = max+2, where max is the highest code in `gradle.properties` and, when a service account key is available (`PLAY_SERVICE_ACCOUNT_JSON`), the highest bundle code on Play. The Release workflow runs it; run it locally only when you do a fully manual release, and commit the result in a PR.

## upload-to-play.sh

Uploads both AABs to Google Play via the Android Publisher API v3 (Python: `google-api-python-client`, `google-auth`; installed with `pip3 --user` if missing). Both bundles go into a single edit, which is committed at the end or deleted on error.

```bash
./scripts/upload-to-play.sh                       # internal (default)
./scripts/upload-to-play.sh --track=closed        # closed testing
./scripts/upload-to-play.sh --track=production
./scripts/upload-to-play.sh --dry-run             # validate the edit, then discard it
./scripts/upload-to-play.sh --status=draft        # release status (default: completed)
./scripts/upload-to-play.sh --key=/path/key.json  # override service account key
```

| `--track` | Phone track | Watch track |
|-----------|-------------|-------------|
| `internal` | `internal` | `wear:internal` |
| `closed` / `alpha` | `alpha` | `wear:alpha` |
| `open` / `beta` | `beta` | `wear:beta` |
| `production` | `production` | `wear:production` |

Details:

- Service account key: `play-service-account.json` in the repo root, or `PLAY_SERVICE_ACCOUNT_JSON`, or `--key=`. The account needs Play Console permission to publish to testing tracks (and production, if used).
- Release name `v<appVersionName>`; release notes (en-US) come from `releaseNotes` in `gradle.properties`, truncated to 500 characters if longer.
- The script does not build; run `build-release.sh` first. A local upload uses up its version codes on Play, so bump them first (`bump-version.sh`) and do not upload codes the Release workflow will also use.

## Version Management

All versions live in `gradle.properties`:

```properties
appVersionName=1.9.10
appVersionCodePhone=132
appVersionCodeWatch=131
releaseNotes=...   # Play release notes, max 500 chars
```

- `appVersionName` is shared by both apps; version codes are separate and unique across both artifacts
- `bump-version.sh` (run by the Release workflow) owns the version-code bump; `appVersionName` and `releaseNotes` are edited by hand in the release PR
- Debug builds get a `.dev` suffix (e.g. `1.9.10.dev`)
- Version enforcement: the phone blocks sync to the watch when production versions differ, and offers a Play in-app update. See [Version Sync](Version%20Sync.md).

## Play Console Setup (one-time)

1. Create the app (`wearOH`, English (US), App, Free)
2. Advanced settings → Form factors: activate Wear OS (its own release tracks). The phone companion uses the regular phone tracks.
3. Complete app content declarations: app access, ads (none), content rating, target audience, data safety (network access, FCM token / device ID, server connection data)
4. Store listing: short and full description, 512×512 icon, 1024×500 feature graphic, phone screenshots and round Wear OS screenshots (`adb exec-out screencap -p > screenshot.png`)
5. Accept the Wear OS distribution review policy
6. Invite the Play service account (for `upload-to-play.sh`) under Users & permissions

Testers: create an email list under the testing track, share the opt-in link; testers then install from Play on the phone and watch.

### Store assets in the repo

- `fastlane/metadata/android/en-US/images/icon.png` and `featureGraphic.png` (only images; no `Fastfile`, `Appfile` or text metadata)
- `assets/featureGraphic.svg` / `.png`, app logo SVGs
- `docs/privacy.html` (privacy policy page)
- Screenshots in `docs/screenshots/`

| Requirement | Status in repo |
|-------------|----------------|
| Target API | 36 (Play minimum for Wear OS is 34) |
| `android.hardware.type.watch` required | Declared in watch manifest |
| `com.google.android.wearable.standalone` | Declared in watch manifest |
| Privacy policy | `docs/privacy.html` |
| Icon / feature graphic | `fastlane/metadata/android/en-US/images/` |

Play Console state (listing, review status, declarations) cannot be verified from the repo.
