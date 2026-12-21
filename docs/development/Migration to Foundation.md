---
type: development
title: Migration to Foundation
tags: [development, wip]
migrated-from: docs/migration-to-foundation.md
depends_on:
  - "development/Distribution.md"
reviewed: 2026-12-21
---
# Migration Plan — Wear OS App to openHAB Foundation

This is a plan for handing the project over to the openHAB Foundation. It is not a UI library migration (see [Not to be confused with](#not-to-be-confused-with)).

## Status (as of 1.10.2)

| Phase | Status | Evidence in repo |
|-------|--------|------------------|
| 1. Repo transfer | Not started | `origin` is `github.com/gbicskei/openhab-android-wear`; license is BSL 1.1 with change to EPL 2.0 on transfer |
| 2. CI/CD + Play Store | Partial | Play distribution works (phone + `wear:` tracks via `scripts/upload-to-play.sh`). GitHub Actions builds and tests on push and pull request, and a manual release workflow builds signed AABs and can upload them ([CI](CI.md)). Which Play developer account owns the listing is not visible in the repo. |
| 3. Package merge | Not started | applicationId is still `org.openhab.habdroid.wear` (watch and phone), signed with the project's own `openhab-wear-release.jks` |
| 4. Credential sync from openHAB app | Not started | The companion still owns connection setup (`phone/ui/setup`, `PhoneCredentialStore`) and pushes `ConnectionPayload` to the watch |
| 5. MainUI tile editor | Not started | Tile editing lives in the phone companion (`phone/ui/tiledesign`); nothing MainUI-side in this repo |
| 6. Companion sunset | Not started | Depends on phases 4 and 5 |

## Phase 1: Repo Transfer

Move code to a foundation-owned repo (openhab org on GitHub). A fresh repo also solves the legal/licensing side cleanly. Community ownership, contributions via standard PR flow.

## Phase 2: CI/CD + Play Store

Set up a build pipeline and Play Store listing under the foundation (internal or closed testing track). Wear OS apps cannot be sideloaded, so even early testers need a Play Store track. The existing `build-release.sh` / `upload-to-play.sh` flow ([Distribution](Distribution.md)) is a starting point for the pipeline.

## Phase 3: Package Merge

Change the wear app's applicationId to `org.openhab.habdroid` and sign with the official key. The wear APK can live in a separate repo; what matters is the same package name and signing key so Data Layer communication works between phone and watch. Users then get the wear app with the phone app install via the same Play Store listing.

## Phase 4: Credential Sync

Remove connection settings from the companion. The watch syncs credentials from the official openHAB phone app via Data Layer, so existing phone app users get zero-config setup. The companion keeps the tile editor.

## Phase 5: MainUI Tile Editor

Build tile configuration in MainUI. Full-size screen, works regardless of phone OS, consistent with how openHAB is configured. Keep the companion as fallback during development.

## Phase 6: Companion Sunset

Remove the companion app once the MainUI editor is stable. Less code to maintain, single source of truth for tile config.

## Not to be confused with

The watch UI already uses Wear Compose Material 3 (`androidx.wear.compose:compose-material3` 1.5.0 + `compose-foundation` + `compose-navigation`). There are no `androidx.wear.compose.material` (Material 2) imports left, and the version catalog has no Material 2 entry. Tiles are built with raw ProtoLayout builders (no ProtoLayout Material components). The phone uses regular Compose Material 3.
