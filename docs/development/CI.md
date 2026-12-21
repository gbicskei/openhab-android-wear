---
type: development
title: CI
tags: [development, release]
source: .github/workflows/
depends_on:
  - "development/Distribution.md"
reviewed: 2026-12-21
---
# CI and release on GitHub Actions

## Workflows

| File | Trigger | What it does |
|---|---|---|
| `.github/workflows/ci.yml` | push to `master` or `develop`, pull requests | Builds phone and watch debug APKs, runs unit tests, runs lint (report-only), uploads APKs and reports as artifacts. |
| `.github/workflows/release.yml` | push to `develop` that changes the version codes in `gradle.properties`, or manual (`workflow_dispatch`) | Builds signed release AABs, attaches them as an artifact and uploads them to Google Play with `scripts/upload-to-play.sh`. A push uploads to `internal`. A manual run lets you pick the track, status and dry run. |

Lint is report-only because the watch manifest declares `WRITE_SECURE_SETTINGS` on purpose (granted via adb), which lint reports as an error. Remove `continue-on-error` in `ci.yml` after adding a lint baseline.

## Release workflow setup

1. In GitHub, open Settings > Environments and create two environments:
   - `release`: used for builds and for internal, closed and open uploads. Do not add required reviewers here: the automatic internal upload would wait for approval.
   - `production`: used automatically when `upload` is on and `track` is `production`. Add required reviewers, and optionally restrict it to the `master` branch.
2. Add these secrets as repository secrets (Settings > Secrets and variables > Actions), so both environments can read them. Alternatively, add them to each environment separately:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | `base64 -w0 openhab-wear-release.jks` |
| `KEYSTORE_PASSWORD` | `storePassword` from `keystore.properties` |
| `KEY_ALIAS` | `keyAlias` from `keystore.properties` |
| `KEY_PASSWORD` | `keyPassword` from `keystore.properties` |
| `PLAY_SERVICE_ACCOUNT_JSON` | full contents of `play-service-account.json` |

3. Bump the version codes and release notes in `gradle.properties` (`appVersionCodeWatch`, `appVersionCodePhone`), and merge the change into `develop` through a PR.
4. Manual runs: Actions > Release > Run workflow. `dry_run` defaults to on, which validates the Play edit without publishing. Turn it off to publish.

## Release flow

1. Bump the version codes in a PR to `develop`. After the merge, the Release workflow builds the AABs and uploads them to the internal tracks. A push that does not change a version code (for example a release-notes edit) does nothing.
2. Test the internal build. Then promote the release to closed testing (phone `alpha`, watch `wear:Alpha`) in Play Console, once for each form factor.
3. When closed testing looks good, merge `develop` into `master` and promote the same release to production in Play Console, again for phone and watch.

Promotion in Play Console reuses the version codes that were already uploaded, so the production build is the binary your testers ran. Nothing is rebuilt. If you need a fix after internal or closed testing, bump the codes on `develop` and start again.

## Tracks

| `track` input | Phone track | Watch track |
|---|---|---|
| `internal` | internal | wear:internal |
| `closed` | alpha | wear:Alpha |
| `open` | beta | wear:beta |
| `production` | production | wear:production |

Real (non dry-run) uploads to anything other than `internal` must run from `master`. `status` is `completed` (release goes out on the track) or `draft` (stays in Play Console until you roll it out by hand). For the first production release, a dry run followed by a `draft` upload is a safe sequence.

Play rejects version codes that were already uploaded, including codes from local uploads. Keep one source of truth for the codes: `gradle.properties`.
