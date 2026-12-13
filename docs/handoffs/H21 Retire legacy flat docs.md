---
title: "H21 Retire legacy flat docs"
id: H21
status: open
priority: P2
area: docs
tags: [handoff, docs]
---
# H21 Retire legacy flat docs

## Goal
The vault is the only copy of the docs: it's committed to git, renders on GitHub, and the old flat files are gone.

## Context
`docs/` has two copies. The git-tracked flat files (`docs/features.md`, `docs/connection.md`, …) are stale. The untracked Obsidian folders (`concepts/`, `features/`, `reference/`, `development/`, `project/`, `handoffs/`, `attachments/`, `Home.md`) were updated against the 1.9.10 code.

The vault uses wikilinks (`[[Note]]`, `[[Note#Heading]]`, `![[image.png]]`). GitHub does **not** render wikilinks, so on github.com the README's doc links would show broken text.

## Evidence
- `README.md` (~l.43, 62–73) links `docs/connection.md`, `docs/architecture.md`, `docs/features.md`, `docs/configuration-schema.md`, `docs/tile-pages.md`, `docs/complications.md`, `docs/voice-commands.md`, `docs/voice-assistant-setup.md`, `docs/version-sync.md`, `docs/development.md`, `docs/distribution.md`
- `.kiro/steering/project-context.md` (~l.60–65) lists the flat paths
- `.gitignore` (~l.27) ignores `docs/migration-to-foundation.md`; it also ignores `.obsidian/` (keep that)
- Keep: `docs/privacy-policy.html` (likely linked from the Play listing; check with the user before moving it), `docs/icons/` (demo + CSS), `docs/screenshots/` (may be used by the Play listing or README)

## Required changes
1. **Convert links to standard Markdown** so they work in both Obsidian and GitHub:
   - Write a small script (Python, run once, not committed) that rewrites:
     - `[[Note]]` → `[Note](../Folder/Note.md)`, with relative paths and spaces encoded as `%20`
     - `[[Note#Heading]]` → GitHub anchor slug (lowercase, spaces → `-`, punctuation removed)
     - `[[Note|Alias]]` → `[Alias](…)`
     - `![[img.png]]` → `![img](../attachments/img.png)`
   - Skip fenced code blocks.
   - Set Obsidian to markdown links: `.obsidian/app.json` → `"useMarkdownLinks": true`, `"newLinkFormat": "relative"`. That file is local and gitignored, so just tell the user.
   - Validate afterwards. Every relative link must point to an existing file. Every anchor must match a heading slug in the target (same check as the earlier link validator, adapted to Markdown links).
2. **Delete the flat `.md` files** in `docs/` root: `architecture`, `complications`, `configuration-schema`, `connection`, `design-system`, `development`, `distribution`, `features`, `migration-to-foundation`, `notifications`, `tile-pages`, `version-sync`, `voice-assistant-setup`, `voice-commands`. Keep `docs/icons/ICONS.md` unless the user agrees it's covered by `reference/Icons.md`.
3. **Update references:**
   - `README.md` doc table → vault paths (`docs/concepts/Architecture.md`, …), plus a link to `docs/Home.md`
   - `.kiro/steering/project-context.md` paths
   - Remove the now-pointless `docs/migration-to-foundation.md` line from `.gitignore` (the vault note isn't WIP-secret; confirm with the user)
4. Update `docs/project/wearOH README.md` so its doc table matches the new README.
5. Stage only the docs, README, steering and `.gitignore` changes. Commit only when the user asks.

## Acceptance criteria
- [ ] No `[[` or `![[` left in the vault outside code blocks
- [ ] Link validator: 0 broken links/anchors/images
- [ ] Notes open in Obsidian with working links (user check) and render on GitHub (check on the pushed branch)
- [ ] No flat duplicates left; `privacy-policy.html`, `screenshots/`, `icons/` untouched

## Tests
- Link validator script output in the report

## Out of scope
- Content changes to the notes

## Docs to update
- [[Home]]: describe the layout and that links are standard Markdown
