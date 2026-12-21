---
type: handoff
updated: "2026-12-21"
stale_after: "2027-01-20"
---

# Session handoff: where we are (2026-12-21)

This is the **session resume page** (not the work packages in [handoffs/](handoffs/Handoff%20Index.md)).
Read it when resuming, then [README.md](README.md) (the index). Rewrite it, never append, at the end of
every session. History belongs in [log.md](log.md).

## State
- The company vault rules (LLM Wiki Playbook, kit `starter-dev`) were applied to this existing docs
  folder, **operating model B**, on branch `docs/maint-2026-12-21-vault-setup` (from `master` at `a3a79f2`).
  Not committed, not pushed.
- Rules for every agent: [CLAUDE.md](CLAUDE.md). With Kiro, ask it to read `docs/CLAUDE.md`; the
  owner's local steering notes do not mention it yet.
- 30 pages (`development/CI.md` added by the owner): `type:` added, 41 page-to-page dependencies on 11 pages, 12 of them read and `reviewed`.
- **No page is stamped** (`checked_against`), so nothing tells which pages the code has moved past.
  See "Next", item 1.
- Checks clean: `check_frontmatter.py`, `check_links.py`, `check_log.py`, `check_stamps.py`, `check_citations.py`.

## Next
1. **First ingest: stamp the pages against the code.** For each page in `concepts/`, `features/`,
   `reference/`, `development/` and `project/`, read it against `master` (head `b06942b` today), fix what
   is wrong, then write `checked_against` and the code paths in `depends_on` (file-level,
   `openhab-android-wear:<path>`); record the commit in [manifest](source-summaries/manifest.md). Until then the
   stamp check can only see page-to-page dependencies. Read in parallel with read-only subagents, and spot-check
   what they report before it goes into a page.
2. **Review the diff on the branch**, then merge it to `master` yourself (nothing here pushes).
3. Quote the code after every `path:line` citation you add (none exist today), so `check_citations.py` bites.
4. Decide the open items below.

## Open items
- **Operating model B and its validation layers** were chosen by the agent from the repository's practice
  (CLAUDE.md section 9). Confirm, or choose A (the agent never writes product code).
- **Lane rules are out of date on one point.** The local, git-excluded `.worktrees/artifacts/RULES.md`
  says the docs vault is untracked and read-only. It is tracked (29 of 29 pages). The rule that a lane
  worker does not edit `docs/` still holds; the sentence just needs the new fact. Not edited (outside `docs/`).
- **Images were not looked at.** `attachments/` (43 files) and `screenshots/` (15) are published on a public
  repository; a person must check them for names, addresses, device IDs and tokens (CLAUDE.md header).
  Grep cannot read a picture. This is the first `lint | isolation` run.
- **`docs/` is published.** GitHub Pages serves `master:/docs` (https://gbicskei.github.io/openhab-android-wear/),
  so `CLAUDE.md`, `log.md` and `handoff.md` are public web pages too (they hold no secrets, only process).
- **Pre-reset references.** The repository was re-published on GitHub on 2026-12-21 with rewritten history and
  no tags. The Handoff Index and README hashes were remapped by commit subject (log, 2026-12-21). Hashes inside
  old commit messages (for example `d1a2f48`, `80df8fd`) and the old PR numbers (#4 to #7 in merge subjects)
  cannot be fixed; on GitHub, `#4` now links to whatever issue or PR gets that number in the new repository.
  The release tags `v<version>-<code>` that `build-release.sh` creates are gone; recreate them if wanted.
- **Root `CHANGELOG.md` and `README.md` are behind** (read-only for the vault; owner to edit): the changelog has
  no 1.10.0, 1.10.1 or 1.10.2 section (the RTL fix released in 1.10.2 sits under "Unreleased"); the root README
  says push comes from openHAB Cloud and theme lives in the tile page, while the vault mirror says MobileAudio
  binding and the watch-settings DataItem, and the root README lacks the phone SDK and current release.
- **Mirrors.** `project/Changelog.md` and `project/wearOH README.md` mirror the root `CHANGELOG.md` and
  `README.md`; no check compares them. Candidate: a scripted diff of the release headings.
- **CI is back but not committed.** `.github/workflows/ci.yml` and `release.yml` exist in the working tree,
  untracked, and [CI](development/CI.md) describes them. Until they are committed and pushed, the pages that now
  describe CI are ahead of GitHub. Added as layer 5 in CLAUDE.md section 9. The root README CI badge removed
  in `a3a79f2` was not restored (root file).
- **Agent entry points.** `.kiro/` and `.agents/` are git-ignored; a root `CLAUDE.md` was not added (the vault rule is
  to write only in `docs/`). An agent started at the repository root has to be told to read `docs/CLAUDE.md`.
- **Scripts** are copies from the playbook with this vault's settings (page folders, handoff statuses,
  `ANCHOR_STYLES`). Keep those settings when refreshing them.
