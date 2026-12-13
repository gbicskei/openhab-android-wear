---
title: Home
tags: [index]
---
# wearOH Documentation

Obsidian vault for the openHAB Wear OS app. Content is checked against `fix/handoff-fixes` (1.10.0, unreleased; last release 1.9.10); each note records its `source` in frontmatter.

## Concepts
- [[Features]] — Feature overview and UX flows.
- [[Feature Inventory]] — Every feature with its implementing class, inactive code, known issues.
- [[Architecture]] — System design, connectivity model, tech stack, data flows.
- [[Connection]] — Server setup, credential sync, auth model, settings DataItem, backup.

## Features
- [[Watch App]] — Launcher menu, item control screens, settings, theme picker, about.
- [[Phone Companion]] — Every phone screen: connection, tile designer, complication editor, watch settings, debug log.
- [[Complications]] — Watch face complications.
- [[Notifications]] — Push notifications, TTS and audio sink.
- [[Voice Commands]] — Voice commands, TTS engines, settings sync.
- [[Voice Assistant Setup]] — Digital assistant registration and ADB permissions.

## Reference
- [[Configuration Schema]] — Server-side `wear:tile` documents, tap routing, sync.
- [[Tile Pages]] — Tile layout geometry, page navigation, live updates, caching.
- [[Design System]] — Visual design system and themes.
- [[Icons]] — Icon resolution, compositing and theming.

## Development
- [[Development]] — Build, test, deploy, debug, tech stack versions.
- [[Distribution]] — Signing, release scripts, Play tracks.
- [[Version Sync]] — Version enforcement between phone and watch.
- [[Migration to Foundation]] — Plan and status for the openHAB Foundation handover.

## Handoffs
- [[Handoff Index]] — Work packages for implementation agents (security fixes, bugs, cleanup).

## Project
- [[wearOH README]] — Project overview, quick start and repository layout.
- [[Changelog]] — Release history (mirrors `CHANGELOG.md`).
- [[MobileAudio Binding]] — openHAB MobileAudio binding build and configuration.
