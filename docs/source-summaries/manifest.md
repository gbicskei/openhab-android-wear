---
type: manifest
status: draft
---

# Source manifest

Repositories this vault reads, and the commit each was last ingested at. A re-ingest reads
only the diff since that commit, bumps the stamps it touched, then updates this table.
Live systems are listed too: each check is a dated snapshot in `evidence/` or `sources/`.

## Repositories
| Name (used as `<repo>` in stamps) | Location | Tracked branch | Last ingested commit | Date |
|---|---|---|---|---|
| openhab-android-wear | this repository (vault in `docs/`) | master | none yet | not ingested |

No page is stamped yet. [docs/README.md](../README.md) said the content was "checked against `master`
at `e6e0222` (1.10.1)". That hash is from the history before the repository was re-published on
GitHub (2026-12-21); its counterpart in the published history is the last 1.10.1 release commit,
`e028e1b`, and the README now names that. It is a page-level claim, not a stamp. The first ingest reads the pages against
`master` and writes `checked_against` and the code paths in `depends_on` for each page; until then
`check_stamps.py` can only check page-to-page dependencies. Head when these vault rules
were applied: `a3a79f2`; `master` then moved to `b06942b` (the privacy page renamed, no code change).

## Live systems (read-only access)
| System | Access | Last snapshot |
|---|---|---|
| the owner's openHAB server and Wear OS devices | look-only; no `adb`, no deploy or release scripts (CLAUDE.md section 8) | none in `evidence/` yet |

## Other sources
| Key | What | Where | Retrieved |
|---|---|---|---|
| FORUM | the announcement thread on the openHAB community forum (feature requests, test reports; rung 4: reported) | linked from `handoffs/H27 Multiple tiles.md` | not ingested |
