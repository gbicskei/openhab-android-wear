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
| `.github/workflows/ci.yml` | push to `master` or `develop`, pull requests | Builds phone and watch debug APKs, runs unit tests, runs lint (blocking), uploads APKs and reports as artifacts. |
| `.github/workflows/release-pr-check.yml` | PRs to `develop` labelled `release` | Fails when `releaseNotes` in `gradle.properties` is empty, over 500 characters, or unchanged from the base branch (`scripts/check-release-notes.sh`). |
| `.github/workflows/release.yml` | push to `develop` from a merged PR labelled `release`, or manual (`workflow_dispatch`) | On a merge: re-checks the notes, bumps the version codes, commits and tags the bump, builds signed AABs and uploads them to the internal tracks. A manual run builds the current codes without bumping and uploads or dry-runs to the track you pick. |

Dependency downloads: both workflows raise Gradle's repository retries to 6 with a 2 s initial back-off (`~/.gradle/gradle.properties`), and the CI unit-test step retries once after 60 s only if its log contains `status code 429` (Maven Central rate limit). Other failures fail at once.

Lint is blocking: a lint error fails the CI run. The watch manifest declares `WRITE_SECURE_SETTINGS` on purpose (granted via adb) and suppresses lint's `ProtectedPermissions` error for it with `tools:ignore`. Lint warnings do not fail the run. Run `./gradlew :phone:lintDebug :watch:lintDebug` locally before pushing.

## Release flow

Branches: feature, fix, chore and docs branches target `develop`. `master` is updated from `develop` only through a PR (merge commit, no squash). Merged branches are deleted locally and on `origin` by hand (the repository does not delete them automatically), except a branch still checked out in the main checkout.

1. Open a release PR to `develop`. It contains new `releaseNotes` in `gradle.properties` (max 500 characters, en-US, drafted from the history since the last tag; short bullet points, one per line, written as `- item\n- item` on one line: `scripts/upload-to-play.sh` turns `\n` into a line break) and an `appVersionName` bump if needed, and updates `CHANGELOG.md` and its mirror [Changelog](../project/Changelog.md) to match. Add the `release` label. The PR check fails until the notes changed. The owner reviews the notes before the merge.
2. Merge the PR. The release workflow then:
   1. runs `scripts/check-release-notes.sh` against the newest tag;
   2. runs `scripts/bump-version.sh`: new codes are above both `gradle.properties` and the highest bundle on Play (watch = max+1, phone = max+2);
   3. commits `release: <version> (watch=…, phone=…)` and tags `v<version>-<watch code>` on `develop`, then pushes both;
   4. builds the signed AABs from that commit and uploads them to the internal tracks (phone `internal`, watch `wear:internal`).
3. Test the internal build. Promote it to closed testing in Play Console (phone `alpha`, watch `wear:alpha`), once for each form factor.
4. Open a PR from `develop` to `master` (merge commit). Promote the same release to production in Play Console, for phone and watch.

Promotion in Play Console reuses the version codes that were already uploaded, so the production build is the binary your testers ran and nothing is rebuilt. For a fix after testing, bump again with a new release PR on `develop`.

PRs without the `release` label and direct pushes to `develop` never bump or upload.

Uploads commit the Play edit with `changesNotSentForReview=true`: the release lands on the track, but nothing is sent for review automatically. Send it for review (or publish it) by hand in Play Console → Publishing overview when needed.

If the upload fails after the bump was pushed (the codes are already committed), run Actions > Release > Run workflow on `develop` with `upload` on, `track` internal and `dry_run` off. Manual runs never bump.

## Tracks

| `track` input | Phone track | Watch track |
|---|---|---|
| `internal` | internal | wear:internal |
| `closed` | alpha | wear:alpha |
| `open` | beta | wear:beta |
| `production` | production | wear:production |

A real (non dry-run) manual upload to anything other than `internal` must run from `master`. `status` is `completed` (release goes out on the track) or `draft` (stays in Play Console until you roll it out by hand).

Play rejects version codes that were already uploaded, including codes from local uploads. `bump-version.sh` asks Play for the highest uploaded code, so a local upload does not break the next release.

## GitHub setup

Already configured on `gbicskei/openhab-android-wear` (see below to redo it):

- Labels: `release`.
- Environments: `release` (no reviewers, so the internal upload runs unattended) and `production` (required reviewer, deployments limited to `master`).
- Secrets, stored in both environments so only jobs that run in them can read them: `KEYSTORE_BASE64` (`base64 -w0 openhab-wear-release.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (from `keystore.properties`) and `PLAY_SERVICE_ACCOUNT_JSON` (contents of `play-service-account.json`).
- Allowed actions: only GitHub-owned actions are allowed in this repo, so the workflows use `actions/*` only.
- Default branch: `develop`.
- Branch protection:
  - `master`: changes only through a PR (0 required approvals), also for admins. Force pushes and deletion are blocked. No required status checks.
  - `develop`: force pushes and deletion are blocked. Direct pushes are still allowed, because the Release workflow pushes the version bump commit and tag with the built-in `GITHUB_TOKEN`, which cannot bypass a required-PR rule. Requiring PRs on `develop` would need a GitHub App or PAT for that push.
- Local scripts: `build-release.sh` only builds. It no longer bumps, commits, tags or pushes, so it cannot collide with the Release workflow.

Workflows triggered by the built-in `GITHUB_TOKEN` do not start further workflows, so the bump commit and tag pushed by the release workflow do not retrigger it or CI.
