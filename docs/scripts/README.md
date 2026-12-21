# Shared vault scripts

> **In this vault:** there is no Jira, so `jira_tickets.py` and `jira_worklogs.py` were not copied and their
> sections below do not apply. The settings of this vault (page folders, the `handoff` status values,
> `ANCHOR_STYLES`) are in each script's configuration block; keep them when refreshing the scripts.
> Run from `docs/`: `python -I scripts/check_stamps.py --repo openhab-android-wear=..`.

Copy these into a new vault's `scripts/` folder (both starter kits use them).
Python 3.11+, standard library only, Windows and Linux, UTF-8 throughout. Run them
from the vault root as `python -I scripts/<name>.py`. `-I` (isolated mode) keeps the
current folder and user site-packages off the import path. Each script therefore
stands alone: `check_stamps.py` carries its own copy of the frontmatter parser in
`check_frontmatter.py`, and the two Jira scripts each carry the small Jira client.
If you change one copy, change the other.

Every script finds the vault as the parent of its own folder. `--vault PATH`
overrides this. Settings you may want to change sit in a marked **configuration**
block at the top of each script.

| Script | Lint kind / use | Practice page | Changes files? |
|---|---|---|---|
| `check_frontmatter.py` | Structural + Freshness | practice-page-lifecycle-fields.md, practice-lint-to-scripted-checks.md | no |
| `check_links.py` | Structural | practice-lint-catalogue.md, practice-lint-to-scripted-checks.md | no |
| `check_log.py` | Log / index hygiene | practice-log-and-index-hygiene.md | no |
| `check_stamps.py` | Freshness (developer vaults) | practice-commit-stamps.md, practice-depends-on-links.md | no |
| `check_citations.py` | Freshness (developer vaults) | practice-lint-to-scripted-checks.md, practice-commit-stamps.md | no |
| `backup_local_assets.py` | File tiers | practice-git-and-file-tiers.md | backup folder only |
| `jira_tickets.py` | Ticket hand-over | practice-ticket-handover.md, practice-jira-time-logging.md | register file; Jira with `--post` |
| `jira_worklogs.py` | Time logging | practice-jira-time-logging.md | draft file; Jira with `--post` |

Exit codes are the same everywhere: **0** clean / done, **1** findings or failures,
**2** usage error (bad arguments, missing file, missing credentials).

Run the `check_*` scripts before every commit, and say "checks clean" in the task report
(practice-lint-to-scripted-checks.md). Log each lint run as `lint | <kind>` with
finding counts (practice-lint-catalogue.md).

---

## check_frontmatter.py
**Purpose.** Parses every page under `wiki/`, and checks the frontmatter **syntax** of every
`.md` file under `sources/` and `templates/` (`SYNTAX_DIRS`; Obsidian flags invalid properties
anywhere in the vault). The parser handles the simple YAML subset vaults use:
`key: value`, quoted values, `- item` lists, `[a, b]`, `{ k: v }`, one level of
indented `sub: value`, and `>` / `|` block scalars. Reports:
- frontmatter that does not parse, including **unquoted values containing `: `**
  (Obsidian rejects the property), list items that YAML would read as a mapping, an
  **unquoted `{{placeholder}}`** (YAML reads it as a mapping; write `"{{placeholder}}"`) and a
  **quoted value followed by more text** (`title: "X" (y)`);
- missing frontmatter, and keys missing per page `type` (`REQUIRED_KEYS`);
- `status` outside the allowed set (`ALLOWED_STATUS`: practices
  `proposed|proven|retired`, gap and inconsistency pages the eight developer-kit statuses,
  other pages `draft|stable|deprecated`); deprecated pages
  that do not open with `Deprecated: replaced by [[...]]`;
- `stale_after` dates in the past;
- malformed `verified` (`by: human:<name>`, `at: YYYY-MM-DD`,
  `how: source-check|runtime|code@<commit>`) and pages **edited after `verified.at`**
  ("no longer verified"). The edit date comes from the file's last git commit, or
  today if it has uncommitted changes, or its mtime if git is not available.

**Usage.** `python -I scripts/check_frontmatter.py [--today YYYY-MM-DD]`

**Exit.** 0 clean, 1 findings.

## check_links.py
**Purpose.** Checks that every link resolves:
- wikilinks `[[x]]`, `[[x|label]]`, `[[x\|label]]` (in tables), `[[x#heading]]`,
  `![[embed]]`, resolved by path from the vault root or by file name anywhere
  (case-insensitive, `.md` optional);
- relative markdown links `[t](path)` and `![i](path)`, resolved from the linking
  file and percent-decoded;
- `#heading` anchors (`CHECK_ANCHORS`): by default the anchor must be the heading's own text
  (percent-encoded in markdown links), which is what Obsidian accepts, and git-forge
  slugs (`#my-heading`) are reported as broken. `ANCHOR_STYLES = ("heading", "slug")` accepts both,
  for a vault that is read on GitHub or Bitbucket as much as in Obsidian (a repeated heading's
  slug gets `-1`, `-2`, as on GitHub).

Fenced code blocks and inline code are ignored. Frontmatter is scanned (Obsidian
treats links there as links). `sources/` and `templates/` are not scanned
(`SKIP_DIRS`), but links *into* them resolve. Orphans are pages under `wiki/` with no
inbound link (`ORPHAN_IGNORE` lists exceptions such as `overview`). They are listed
in their own section and **do not fail** the check.

**Usage.** `python -I scripts/check_links.py`

**Exit.** 0 no broken links or anchors (orphans allowed), 1 otherwise.

## check_log.py
**Purpose.** Every `log.md` entry heading must match `## [YYYY-MM-DD] <type> | <text>`
(padding allowed), with `<type>` in `LOG_TYPES` (`ingest, query, lint, decision,
correction, note, verify, maint, write`). The script reports:
- malformed headings (a `## ` heading containing a date that does not fit the format);
- invalid dates and future dates ("read the clock");
- dates earlier than the previous entry;
- heading-only entries, and empty text after `|`.

Example entries inside fenced code blocks are ignored.

**Usage.** `python -I scripts/check_log.py [--log log.md] [--today YYYY-MM-DD]`

**Exit.** 0 clean, 1 findings.

## check_stamps.py (developer vaults)
**Purpose.** For pages with `checked_against: "<repo>@<commit> (<date>)"` (a string or
a list) and/or `depends_on:` (`DEPENDENCY_KEYS`; add `sources` if the vault keeps
code paths there):
- **Code dependencies** are written `"<repo>:<path>"`. A bare path is also accepted
  when the page stamps only one repo. For each stamp, given `--repo <name>=<clone>`,
  the script runs `git diff --name-only <commit>..<ref> -- <paths>` and classifies
  the page:
  - `ok`: nothing changed; if the stamp is older than the ref, it may be re-stamped
    without re-reading;
  - `re-read`: a declared path changed (the files are listed), or the stamp is older
    than the ref and the page declares no paths;
  - `unknown-commit`: the commit is not in the clone, or not on the ref's history
    (for example a rebased topic branch);
  - `unchecked`: no `--repo` was given for that repo name (informational).
- **Wiki dependencies** are written `"[[page]]"` or as a vault path ending in `.md`.
  A page is a stale dependant when a page it depends on was modified after it (last
  git commit, or mtime if uncommitted), and after its optional `reviewed: YYYY-MM-DD`.
- Also reported: unresolvable dependencies, declared paths that exist neither at the
  stamp nor at the ref, and code paths for a repo the page has no stamp for.

The script is read-only, and only reads the repos (`git diff`, `cat-file`,
`merge-base`).

**Usage.** `python -I scripts/check_stamps.py --repo app=../app [--repo lib=../lib] [--ref main]`

**Exit.** 0 clean; 1 on any re-read, unknown-commit, stale dependant, unresolved
dependency or unparsable frontmatter; 2 on bad `--repo`/`--ref`.

## check_citations.py (developer vaults)
**Purpose.** Checks that the `file:line` citations on wiki pages still point at the code. A
stamp says when a page was read; a line number says where, and it drifts silently, even in
files nobody touched since the stamp. Finds citations in backticks (`path:12`, `path:12-30`,
`path#L12`, and a bare `:57` right after another citation; ports such as `:8443` are ignored)
and, after the first dash on the same line, the text the citation is about (a backticked or
quoted snippet; text in parentheses is ignored). Each citation is classified:
- `ok`: file and line exist and the snippet is within `WINDOW` lines (default 3) of the line;
- `drifted`: the snippet is in the file, but elsewhere (the nearest line is reported);
- `missing`: a full repo path is gone, or the line is past the end of the file;
- `unresolved`: a short or pseudo name that matches no file or several, or a file that exists
  but is not tracked by git (a local file is not stable evidence); `--verbose` lists them;
- `unverified`: a snippet was given but is nowhere in the file (a paraphrase, or the code is
  gone); a person must look; `--verbose` lists them;
- `unchecked`: no snippet, so only the line's existence was checked;
- `external`: the path starts with an `EXTERNAL_PREFIXES` entry (a person's local files, a cloned
  other repository); counted, not checked.
A citation and the text after its dash form a group: `` `a:1`, `:2` — text `` shares one snippet,
and `` `a:1` — x, `b:2` — y `` checks each against its own.
Pages whose `status` is in `SKIP_STATUS` (fixed, wontfix, closed, not-a-gap, deprecated) and
folders in `SKIP_PARTS` are not scanned: they describe code as it was. Files are found with
`git ls-files` of the repository (`--repo NAME=PATH`, default the vault's git root); a short
name is resolved by unique path suffix, or by the file cited earlier on the same page.

Limit: a citation without a snippet is only checked for existence. Write the quoted code after
the dash so that the check has something to compare.

**Usage.** `python -I scripts/check_citations.py [--repo NAME=PATH] [--window N] [--verbose]`

**Exit.** 0 no drifted or missing citations, 1 otherwise, 2 usage error.

## backup_local_assets.py
**Purpose.** Backs up tier 3 (irreplaceable, git-ignored files). It lists every
git-ignored file under the vault, drops the regenerable ones (`EXCLUDE`: `tmp/`,
`_tmp/`, `_render*/`, `__pycache__/`, `*.log`, …), and copies the rest to
`<dest>/<vault folder name>/<same path>`.

- Files with an unchanged size and mtime (±2 s) are skipped.
- It **never deletes**. Files that are gone from the vault stay in the backup and are
  listed in `BACKUP_MANIFEST.md`.
- It refuses a destination inside the repository.

When you find a new regenerable pattern, add it to `EXCLUDE` and to the tier-2 list
in CLAUDE.md.

**Usage.** `python -I scripts/backup_local_assets.py --dest <folder outside the repo> [--dry-run]`
(or set `VAULT_BACKUP_DIR`).

**Exit.** 0 done, 1 some copies failed, 2 no destination / not a git repo /
destination inside the repo.

## jira_tickets.py
**Purpose.** Raises reviewed findings as Jira issues from a batch file:

```
## Bug/High | ai-finding, import | Import rejects files with a byte-order mark
Source: wiki/gaps/gap-import-bom.md
### Symptom
Free text; blank lines separate paragraphs.
```

- **The default is a dry run.** Without `--offline` the dry run also searches Jira
  for an existing issue with the same summary (`POST /rest/api/3/search/jql`, exact
  compare after a text search). `--offline` makes no network call at all.
- Before anything is sent, the batch is validated: header format, duplicate summaries
  in the batch, summary length, labels with spaces, empty bodies. Placeholder text such
  as `(to be written)`, `TODO` or `<placeholder>` is flagged, and `--post` refuses it
  unless `--allow-placeholders` is given.
- `--post` (needs `--register`) works through each ticket in turn:
  1. it skips any ticket that already exists (and its sub-tasks);
  2. it creates the issue (`POST /rest/api/3/issue`, ADF description, footer
     "Raised by: AI-assisted analysis (Claude), please verify");
  3. it creates the activity sub-tasks `<Activity>: <summary>`, unassigned
     (`DEFAULT_ACTIVITIES`: Bug: Investigation, Code, Test; Story/Task: Code, Test;
     plus `--vault-activity Specification|Analysis`; type `SUBTASK_ISSUE_TYPE`,
     default `Sub-task`);
  4. it reads every created issue back and compares the summary character by
     character;
  5. it appends `key | summary | source page | date` rows to the register.
- Payloads are sent as ASCII-escaped JSON, so the server cannot mis-guess the
  charset.

Before raising, re-check the source pages' stamps with `check_stamps.py`
(practice-ticket-handover.md, item 4). The owner approves the batch before `--post`.

**Usage.**
`python -I scripts/jira_tickets.py batches/<file>.md --project PROJ --offline` (review), then
`python -I scripts/jira_tickets.py batches/<file>.md --project PROJ --post --register wiki/ticket-register.md`.

**Exit.** 0 ok; 1 batch errors, placeholders on `--post`, API errors or read-back
mismatches; 2 usage or missing credentials.

## jira_worklogs.py
**Purpose.** Drafts the person's worklogs from `log.md`, and posts only the rows they
have approved.
- `draft --date YYYY-MM-DD` writes `worklogs/draft-<date>.md` with one row per
  (log entry of that date, Jira key mentioned) and the columns
  `sub-task key | activity | date | hours | comment | approved`.
  - **Hours stay empty** unless the person gives them with `--hours PROJ-123=1.5`.
    Given hours go on the first row of that key only.
  - The comment is the entry heading text, cut to 120 characters.
  - `approved` is `no`.
  - `activity` is filled from `--register` when the key's summary there reads
    `<Activity>: …`.
  - Keys are matched by `KEY_REGEX`. `KEY_IGNORE` drops look-alikes such as
    `UTF-8`, and `PROJECT_KEYS` can limit the projects.
  - An existing draft is not overwritten without `--force`.
  - No network.
- `post --file <draft>` takes only rows with `approved` = `yes` and a numeric
  `hours`. Rows with no hours, a future date or a bad key are refused.
  - **The default is a dry run.**
  - Without `--offline` it checks that each key is a sub-task
    (`GET /rest/api/3/issue/{key}`, `issuetype.subtask`) and refuses other issues:
    "book on an activity sub-task".
  - `--post` sends `POST /rest/api/3/issue/{key}/worklog` with `timeSpentSeconds`.
    `started` is `<date>T09:00:00.000+0000`; an optional `start` column (HH:MM)
    overrides the time (`DEFAULT_START_TIME`, `UTC_OFFSET`).
  - The comment is sent in ADF.
  - Each worklog is read back, and its row is marked `posted <worklog id>`. The file
    is saved after every row, and rows already marked are skipped on a re-run.

**Usage.** `python -I scripts/jira_worklogs.py draft --date 2026-12-05 --hours PROJ-123=1.5`, then
`python -I scripts/jira_worklogs.py post --file worklogs/draft-2026-12-05.md [--offline | --post]`.

**Exit.** 0 ok; 1 refused rows, API errors or read-back mismatches; 2 usage or
missing credentials.

## Jira credentials (both Jira scripts)
- Credentials are read **only** from the environment variables `JIRA_BASE_URL`
  (must be `https://`), `JIRA_EMAIL` and `JIRA_TOKEN`. Authentication is Jira Cloud
  basic auth with an API token.
- No file is ever read for credentials, and the token is never printed.
- If any variable is missing, the script stops with a clear error (exit 2).
- Network calls happen only with `--post`, or for the dedupe and sub-task checks in a
  dry run. `--offline` turns those off.
- Keep the token in your own environment, never in the vault.

## Not tested against a live Jira
The Jira **write paths** (`--post`) and the dedupe and sub-task lookups have **not
been run against a live Jira**. They were exercised only against a fake `jira()`
function (see TESTING.md). Before the first real use:
1. run a dry run without `--offline` (this only reads Jira);
2. post **one** ticket or worklog to a sandbox project;
3. check the issue type names (`Sub-task` may be `Subtask` in your project), the
   priority names, whether unassigned issues are allowed (`SUBTASK_ASSIGNEE_NULL`),
   and the `started` time zone.
