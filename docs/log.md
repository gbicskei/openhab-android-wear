# Log: wearOH developer knowledge base

Append-only, newest at the bottom. Never rewrite an entry: a later entry corrects it.
History before 2026-12-21 is in `git log -- docs` and in [handoffs/Handoff Index.md](handoffs/Handoff%20Index.md); it is not backfilled here.

## Format
```
## [YYYY-MM-DD] <type> | <short title>
3 to 10 lines: what was done, against which commit, pages touched, Flags, decisions.
```
- **Types (fixed):** `ingest` (a source or a repository change read into the wiki), `query`
  (a question answered or a deliverable written), `lint` (one lint kind: `lint | structural`,
  `isolation`, `freshness`, `claim-rung`, `deliverable`, `hygiene`), `decision` (an owner
  ruling, including a change of operating model), `correction` (an owner correction of the
  wiki), `note` (loaded, not ingested), `verify` (a claim or a fix checked against code or a
  running system: claim, `<repo>@<commit>`, result), `maint` (setup, housekeeping, git),
  `write` (pages and work packages written outside an ingest). Add a type to
  `CLAUDE.md` before using it.
- **Dates** are read from the system when the entry is written, never estimated or continued
  from the previous entry.
- **Flags:** `Flag: <ambiguity>`; the settling entry says `Resolved flag of <date>: ...`.
- **Ingest entries** end with "Judgement calls", "figures read: yes / no / n.a." and
  "deferred triggers: none fired / <which>".
- **Generated batches** record the count and the review effort ("12 scenarios generated, 0
  reviewed").
- Last five entries: `grep "^## \[" log.md | tail -5`

---

## [2026-12-21] decision | company vault rules applied to this vault; operating model B
Owner request: apply all the rules of the LLM Wiki Playbook (kit `starter-dev`, version 2026-12-17)
to this vault, as was done for the SDLC Orchestrator docs. Two decisions were **not** given by the
owner and were taken by the agent from what the repository already does; both are open items in
[handoff.md](handoff.md) for the owner to confirm or overrule:
1. **Operating model B.** The project already builds in implementation lanes (one commit per `Hnn`
   work package, a report, a review step and a gate file; rules in the local `.worktrees/artifacts/RULES.md`).
   Model A (the agent never writes product code) would contradict that.
2. **Public repository rules.** The remote is public GitHub, so the kit's "all content is internal" is
   replaced by "public repository, public pages" (CLAUDE.md header and section 8).

## [2026-12-21] maint | vault rules applied from starter-dev 2026-12-17
Branch `docs/maint-2026-12-21-vault-setup` from `master` at `a3a79f2`. The existing pages (29, all
tracked) were kept in place; the kit's layers were added around them. Nothing outside `docs/` was written.
Added: `CLAUDE.md` (model B only; agent-neutral), `log.md`, `handoff.md`, `source-summaries/manifest.md`,
`scripts/` (`check_frontmatter`, `check_links`, `check_log`, `check_stamps`, `check_citations`,
`backup_local_assets`, configured for this layout), `templates/`, `sources/`, `evidence/`, `.gitignore`, a "Vault"
section in `README.md`.
Changed on existing pages (mechanical): `type:` on 29 pages (by folder; the handoff index is `index`,
the handoff template `template`); `depends_on` with 41 page-to-page entries on 11 pages (a page links
to another and shares at least three code identifiers; a summary depends on a detail page, never the
reverse); one `[[...]]` inside a shell code block in `development/Development.md` rewritten as plain text.
Deviations from the kit (each is a deviation, not a silent edit):
1. Layout: the existing folders are the wiki layer, `README.md` is the index, the Handoff Index is the
   register. Reason: the root README, the owner's steering notes and the lane rules link into them.
2. No Jira: the Jira scripts (`jira_tickets.py`, `jira_worklogs.py`), the ticket-batch template, `tickets/`,
   `handover/`, `worklogs/` and the ticket register were not added; CLAUDE.md section 7 replaces the Jira rules.
3. Handoff status values are `open | in-progress | done | blocked | wontfix` (the project's own), not the kit's six.
4. Link anchors: both the heading text and the GitHub slug are accepted (new `ANCHOR_STYLES` setting
   in `check_links.py`), because the pages deliberately use GitHub slugs (README).
5. `.gitignore`: the kit's tier-3 patterns (`screenshots/`, `*.png` under `evidence/`, recordings) were
   **not** copied, because `attachments/` and `screenshots/` are versioned documentation here.
6. Confidentiality: public-repository rule instead of "internal only".
Stamps: none written. `docs/README.md` names `e6e0222` as the commit the content was checked against, but
that commit is not in this repository, so it was not transcribed; the first ingest stamps the pages.
Carried-over rules: the whole kit `CLAUDE.md`, the trial rules included, except the Jira ones.
Flag: the agents' local lane rules say the docs vault is "untracked and read-only"; it is tracked (29 of 29
pages). Flag: images were not looked at (see handoff). Flag: whether GitHub Pages publishes `docs/` is unknown.
Judgement calls: kept `README.md` as the index; named the curator "the owner"; did not move or rename any page.
figures read: n.a. · deferred triggers: none fired.

## [2026-12-21] write | Handoff Index: H29 added
`H29` (tile layout in right-to-left, commit `041a046`, merged by `8238c5d`, released as 1.10.2) was in the
git history and the local task file but not in the Index. Read the commit (`TileLayout.kt` `positionedBox`,
`HORIZONTAL_ALIGN_LEFT`, `WatchPreview.kt` `absoluteOffset`, `TileLayoutTest.kt`); added the row to
Accepted. I read the diff, not the running tile on a device ("read, not observed").

## [2026-12-21] verify | 12 page dependencies read; one page updated
`check_stamps.py` listed pairs where a detail page was committed after the summary page that depends on
it: 12 pairs, 5 summary pages (`concepts/Architecture`, `Connection`, `Feature Inventory`, `Features`,
`features/Watch App`). I read each detail page's changes since the summary page's last commit (the
RTL tile layout, live-update gating, `reset()` timing, `hideLabel`, the removed CI) and searched the
summary for the restated facts. No contradiction. One omission, fixed: `concepts/Features.md` described the
tile label with no way to hide it; a slot can hide it (`hideLabel`, "Show label" switch). Checked in the code:
`IconCompositor.composite(... hideLabel ...)` and the phone `TileConfigSheet.kt`. `reviewed: 2026-12-21`
on the 5 pages. Not read: the other 29 dependencies (the detail page was not committed after the summary page).
Flag: `concepts/Feature Inventory.md` does not list the RTL behaviour (a fix, not a feature); not added.

## [2026-12-21] lint | isolation (text layer only)
First isolation run for this public vault. Scanned every `.md` and the `.html` page under `docs/` for IPv4
addresses, e-mail addresses, token-like strings (32+ characters) and private host names or URLs.
Result: 0 real findings. Private-range IPs (`192.168.1.x`), `user@example.com` / `email@example.com`, and
`openhab.local` are documentation examples; one 34-character string in `features/Notifications.md` is the
id of a public Google Drive folder inside the binding download link (meant to be public). No secret file
is tracked (`keystore.properties`, `*.jks`, `play-service-account.json` and `local.properties` are git-ignored).
Not done: **images**. `attachments/` (43 files) and `screenshots/` (15) were not looked at; no grep can read
a picture (names, device IDs, server addresses on a screenshot). Open item in [handoff.md](handoff.md).

## [2026-12-21] lint | structural, freshness
`check_frontmatter.py` 29 pages + 8 files, 0 findings; `check_links.py` 34 files, 292 links, 0 broken,
0 broken anchors (GitHub slugs accepted), 0 orphans; `check_log.py` 0 findings; `check_stamps.py` 29 pages,
0 with stamps, 11 with page dependencies, 0 findings; `check_citations.py` 0 citations (the pages quote no
`path:line`). Tested by planting a handoff page with status `finished`: reported, then removed.
The stamp and citation checks are idle for code until the first ingest (handoff, Next 1).

## [2026-12-21] maint | the owner renamed the privacy page while this branch was checked out
At 18:19 the owner committed `b06942b` ("Rename privacy policy page to privacy.html") in this checkout
while it was on `docs/maint-2026-12-21-vault-setup`, then reset `master` to it (reflog `master@{18:19:18}`).
Effect: the branch holds that one commit and my work is still uncommitted on top; `master` has none of my
work. The uncommitted text edits to `README.md` line 14 and `development/Distribution.md` (the new file name)
are the owner's, not mine; they are in the same working tree and will go into whatever commit takes this branch.
My own references to the old name were updated (CLAUDE.md twice, handoff, manifest head).
`check_stamps.py` flagged `development/Migration to Foundation.md` (it depends on `Distribution.md`, which was
edited after it); read: the Migration page does not mention the privacy page, so nothing to change;
`reviewed: 2026-12-21` set. Flag: do not work on another branch in this checkout while the docs branch is
checked out, or its commits land here; the lane worktrees under `.worktrees/` exist for that.

## [2026-12-21] lint | hygiene: references after the GitHub re-publish; CI re-added
The GitHub repository was re-created today (16:45 UTC, public, Pages from `master:/docs`) with rewritten history and no tags.
Every hash cited in the vault was checked with `git cat-file`: 48 did not resolve (Handoff Index 45, README/manifest/handoff `e6e0222`).
Remapped by commit subject, each new hash read back against its row (`H01` → `90f7a53` ... `T extras` → `f140519`, `2de0d49`,
`5684548`, `3a3a6db`; `d1a2f48` → `8cb2d2e` release 1.9.10; `e6e0222` → `e028e1b`, last 1.10.1 release commit). PR "(#4)" replaced by merge `e6307ca`.
Owner's new `development/CI.md`: frontmatter added, linked from README, Development, Distribution, Migration, Handoff Index;
step 3 corrected (`build-release.sh` also pushes, lines 118–119). Workflows read against `scripts/upload-to-play.sh` (`--track`,
`--dry-run`, `PLAY_SERVICE_ACCOUNT_JSON`, `PLAY_UPLOAD_VENV`) and the signing config: consistent. "No CI" removed from four pages and CLAUDE.md (layer 5 added).
Stale versions fixed: Handoff Index release section (1.10.0 "unreleased"), wearOH README mirror and Development tech stack (1.9.10 → 1.10.2), Migration status heading.
Flag: `.github/` is untracked, so the CI pages are ahead of GitHub until it is committed. Flag: root `CHANGELOG.md` has no 1.10.x sections and root `README.md` differs from its vault mirror (handoff, open items); not edited (root files).
Judgement calls: version examples in Version Sync and Distribution (1.9.10) left as examples. figures read: n.a. · deferred triggers: none fired.

## [2026-12-21] maint | vault setup committed on its own branch, CI on another
The owner committed the CI workflows, `development/CI.md` and the CI sentences of `Development.md` and `Distribution.md`
on `chore/github-actions-ci` (`71d8b87`). On the owner's instruction the vault setup is committed on
`docs/maint-2026-12-21-vault-setup` (base `b06942b`) without that commit. Consequence on this branch alone:
`check_links.py` reports 7 links to `development/CI.md` as broken, and `Development.md` and `Distribution.md`
still say "There is no CI". Both resolve when the two branches are merged (the hunks do not overlap).
Flag: `71d8b87` maps the watch closed track to `wear:Alpha` and adds a separate production environment; `CI.md`
and `Distribution.md` were not re-read against that yet.
