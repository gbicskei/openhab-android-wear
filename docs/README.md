---
type: index
title: wearOH Documentation
tags: [index]
---
# wearOH Documentation

Documentation for the openHAB Wear OS app. Content is checked against `master` at `e028e1b` (1.10.1); per-page stamps are not written yet (see [handoff](handoff.md)).

This folder is an Obsidian vault, but it uses **standard relative Markdown links** (`[Note](../folder/Note.md#heading)`, headings as GitHub anchor slugs), so it reads the same on GitHub and in any Markdown viewer. Images live in `attachments/`. Frontmatter `source:` names the code a note describes; `migrated-from:` names the pre-vault doc it replaced.

To keep it that way in Obsidian: Settings → Files and links → turn off **Use `[[Wikilinks]]`** and set **New link format** to **Relative path to file**.

Layout: `concepts/` (overview and design), `features/`, `reference/` (formats and specs), `development/` (build, release, process), `project/` (README, changelog, binding), `handoffs/` (open implementation work). Kept as is: `privacy.html`, `screenshots/` and `icons/` (icon demo and theme CSS).

## Concepts
- [Features](concepts/Features.md) — Feature overview and UX flows.
- [Feature Inventory](concepts/Feature%20Inventory.md) — Every feature with its implementing class, inactive code, known issues.
- [Architecture](concepts/Architecture.md) — System design, connectivity model, tech stack, data flows.
- [Connection](concepts/Connection.md) — Server setup, credential sync, auth model, settings DataItem, backup.

## Features
- [User Guide](features/User%20Guide.md) — Setup from Google Play, tile and complication recipes, troubleshooting. Start here.
- [Watch App](features/Watch%20App.md) — Launcher menu, item control screens, settings, theme picker, about.
- [Phone Companion](features/Phone%20Companion.md) — Every phone screen: connection, tile designer, complication editor, watch settings, debug log.
- [Complications](features/Complications.md) — Watch face complications.
- [Notifications](features/Notifications.md) — Push notifications, TTS and audio sink.
- [Voice Commands](features/Voice%20Commands.md) — Voice commands, TTS engines, settings sync.
- [Voice Assistant Setup](features/Voice%20Assistant%20Setup.md) — Digital assistant registration and ADB permissions.

## Reference
- [Configuration Schema](reference/Configuration%20Schema.md) — Server-side `wear:tile` documents, tap routing, sync.
- [Tile Pages](reference/Tile%20Pages.md) — Tile layout geometry, page navigation, live updates, caching.
- [Design System](reference/Design%20System.md) — Visual design system and themes.
- [Icons](reference/Icons.md) — Icon resolution, compositing and theming.
- [Feature Test Setup](reference/Feature%20Test%20Setup.md) — Demo/test openHAB config (items, tile pages, complications) covering every feature; copy-paste examples.
- [Feature Test Files](reference/Feature%20Test%20Files.md) — Full contents of the feature-test items, seed script, tile config and import script.

## Development
- [Development](development/Development.md) — Build, test, deploy, debug, tech stack versions.
- [Distribution](development/Distribution.md) — Signing, release scripts, Play tracks.
- [CI](development/CI.md) — GitHub Actions build and test workflow, manual release workflow and its secrets.
- [Version Sync](development/Version%20Sync.md) — Version enforcement between phone and watch.
- [Migration to Foundation](development/Migration%20to%20Foundation.md) — Plan and status for the openHAB Foundation handover.

## Handoffs
- [Handoff Index](handoffs/Handoff%20Index.md) — Work packages for implementation agents (security fixes, bugs, cleanup).

## Project
- [wearOH README](project/wearOH%20README.md) — Project overview, quick start and repository layout.
- [Changelog](project/Changelog.md) — Release history (mirrors `CHANGELOG.md`).
- [MobileAudio Binding](project/MobileAudio%20Binding.md) — openHAB MobileAudio binding build and configuration.

## Vault
How this documentation is maintained (company LLM Wiki rules, operating model B).
- [CLAUDE.md](CLAUDE.md) — the rules for every agent and contributor; read first when changing docs.
- [handoff](handoff.md) — session resume page: where we are, what is next, open items (not the work packages above).
- [log](log.md) — append-only history of ingests, checks and decisions since 2026-12-21.
- [Source manifest](source-summaries/manifest.md) — repositories read and the commit the pages are stamped against.
- `scripts/` — read-only checks (`check_frontmatter.py`, `check_links.py`, `check_log.py`, `check_stamps.py`, `check_citations.py`), run from `docs/` before every commit; see [scripts/README.md](scripts/README.md).

