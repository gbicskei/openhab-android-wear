#!/usr/bin/env python3
"""check_citations.py: do the `file:line` citations on wiki pages still point at the code?

Implements the "Freshness" lint for line citations
(wiki/practices/practice-lint-to-scripted-checks.md): a stamp says when a page was read, a
line number says where. Line numbers drift silently, even in files nobody touched since the
stamp, so `check_stamps.py` cannot see it.

Reads every page in PAGE_DIRS (skipping SKIP_PARTS and fenced code blocks) and finds
citations written in backticks:

    `orchestrator/api/x.py:123`            file and line
    `orchestrator/api/x.py:123-130`        file and line range
    `x.py:123`, `:157`                     a bare `:157` reuses the file just before it
    `src/app/y.ts#L42`                     GitHub-style anchor

and, on the same line after the first dash, the text the citation is about (text in
parentheses is commentary and is ignored; pages with a SKIP_STATUS status are not scanned):

    - `orchestrator/config.py:139` — "Decision D4: open a PR by default"
    - `router.py:515`, `:1139` — `require_approval_for` used only for display

Each citation is classified:
  ok          the file and line exist and, if a snippet was given, it is within WINDOW lines
  drifted     the snippet is in the file, but not near the cited line (shows the nearest line)
  missing     a full repo path is not found, or the line is beyond the end of the file
  unresolved  a short or pseudo file name that matches no file or several files (give the full
              path to have it checked); listed with --verbose, does not fail
  unverified  a snippet was given but is nowhere in the file (a paraphrase, or the code is
              gone): a person must look; listed with --verbose, does not fail
  unchecked   no snippet was given, so only the line's existence was checked
  external    the path starts with an EXTERNAL_PREFIXES entry (a local or foreign file): not checked

File names are resolved against the repository: an exact tracked path, else a unique
path-suffix match among `git ls-files` (a file that exists but is not tracked is `unresolved`); if several files match, the file cited earlier
on the same page with that name wins. A bare `:157` counts only right after another citation
(`:8443` and other ports are ignored).

Read-only. Exit code: 0 no drifted or missing citations, 1 otherwise, 2 usage error.

Usage: python -I scripts/check_citations.py [--repo NAME=PATH] [--window N] [--verbose]
"""

import argparse
import re
import subprocess
import sys
from pathlib import Path

# ---------------------------------------------------------------- configuration
# Folders (relative to the vault root) whose .md files are scanned.
# openhab-android-wear: the existing docs folders ARE the wiki layer (they stay where they are,
# because the root README, the steering notes and the agents' rules link into them).
PAGE_DIRS = ["concepts", "development", "examples", "features", "handoffs", "project",
             "reference", "source-summaries"]
# Path segments whose pages are not scanned (closed items cite code that has moved on).
SKIP_PARTS = {"closed", "archive"}
# Page file names not scanned (templates hold placeholder citations).
SKIP_NAMES = {"_template.md"}
# Pages whose frontmatter `status` is one of these are not scanned: they describe code as it
# was, so their citations are history (a fixed gap cites the code that used to be broken).
SKIP_STATUS = {"fixed", "wontfix", "closed", "not-a-gap", "deprecated"}
# A snippet counts as "at the cited line" when it is within this many lines of it.
WINDOW = 3
# Cited paths that start with one of these are outside the repository's stable files (a person's
# local, git-ignored files, a cloned other repository): counted as `external`, not checked.
EXTERNAL_PREFIXES: tuple[str, ...] = ()
# Snippets shorter than this are ignored (too common to prove anything).
MIN_SNIPPET = 4
# --------------------------------------------------------------------------------

FENCE_RE = re.compile(r"^\s*(```|~~~)")
# one citation token: `path:12`, `path:12-30`, `path#L12`, or a bare `:12`
TOKEN_RE = re.compile(
    r"`(?:(?P<file>[A-Za-z0-9_./@+\-]+\.[A-Za-z][A-Za-z0-9]*)(?::|#L)|:)"
    r"(?P<a>\d+)(?:[-\u2013](?:L)?(?P<b>\d+))?`"
)
DASH_RE = re.compile(r"\s(?:\u2014|\u2013|--|-)\s")
GAP_RE = re.compile(r"^[\s,;/]*(?:and|or)?[\s,;/]*$")
BACKTICK_RE = re.compile(r"`([^`]+)`")
QUOTE_RE = re.compile(r"\u201c([^\u201d]+)\u201d|\"([^\"]+)\"")


def norm(s: str) -> str:
    return re.sub(r"\s+", " ", s).strip()


def snippets_of(rest: str) -> list[str]:
    """Candidate code snippets in the text after the dash."""
    out: list[str] = []
    # a parenthetical is commentary, not the target: skip snippets that start inside one
    spans = [(m.start(), m.end()) for m in re.finditer(r"\([^)`\"]*\)", rest)]
    spans += [(m.start(), m.end()) for m in re.finditer(r"\([^)]*`[^)]*\)", rest)]

    def inside(pos: int) -> bool:
        return any(a < pos < b for a, b in spans)

    for m in BACKTICK_RE.finditer(rest):
        if not inside(m.start()):
            out.append(m.group(1))
    for m in QUOTE_RE.finditer(rest):
        if not inside(m.start()):
            out.append(m.group(1) or m.group(2))
    clean: list[str] = []
    for s in out:
        if TOKEN_RE.fullmatch(f"`{s}`"):
            continue  # another citation
        parts = re.split(r"\u2026|\.\.\.", s)
        s = max(parts, key=len)
        s = norm(s)
        if len(s) >= MIN_SNIPPET and s not in clean:
            clean.append(s)
    return clean


class Repo:
    def __init__(self, name: str, root: Path):
        self.name, self.root = name, root
        try:
            out = subprocess.run(
                ["git", "-C", str(root), "ls-files"], capture_output=True, text=True, check=True
            ).stdout
        except (OSError, subprocess.CalledProcessError) as e:
            raise SystemExit(f"check_citations: cannot run git ls-files in {root}: {e}")
        self.files = [f for f in out.split("\n") if f]
        self.fileset = set(self.files)
        self._lines: dict[str, list[str] | None] = {}

    def resolve(self, ref: str, history: dict[str, str]) -> tuple[str | None, str, str]:
        """Return (path, problem, kind). kind is '' (found), 'missing' or 'unresolved'."""
        ref = ref[2:] if ref.startswith("./") else ref
        if EXTERNAL_PREFIXES and ref.startswith(EXTERNAL_PREFIXES):
            return None, "", "external"
        if ref in self.fileset:
            return ref, "", ""
        if (self.root / ref).is_file():
            return None, "file is not tracked by git (a local file, not stable evidence)", "unresolved"
        if "..." in ref or "\u2026" in ref:
            return None, "pseudo path", "unresolved"
        cands = [f for f in self.files if f.endswith("/" + ref)]
        if len(cands) == 1:
            return cands[0], "", ""
        if len(cands) > 1:
            known = history.get(ref.rsplit("/", 1)[-1])
            if known in cands:
                return known, "", ""
            return None, f"ambiguous ({len(cands)} files end with {ref})", "unresolved"
        # a full repo path that is gone is a real finding; a bare name may live elsewhere
        return None, "file not found", ("missing" if "/" in ref else "unresolved")

    def lines(self, path: str) -> list[str] | None:
        if path not in self._lines:
            try:
                text = (self.root / path).read_text(encoding="utf-8", errors="replace")
                self._lines[path] = text.split("\n")
            except OSError:
                self._lines[path] = None
        return self._lines[path]


def scan_page(page: Path, rel: str, repo: Repo, window: int, res: dict) -> None:
    history: dict[str, str] = {}
    fence = False
    for n, line in enumerate(page.read_text(encoding="utf-8", errors="replace").split("\n"), 1):
        if FENCE_RE.match(line):
            fence = not fence
            continue
        if fence or "`" not in line:
            continue
        # accepted tokens: every file citation, and a bare `:57` only right after another one
        acc = []
        prev = None
        for t in TOKEN_RE.finditer(line):
            if t.group("file") or (prev is not None and GAP_RE.match(line[prev.end():t.start()])):
                acc.append(t)
                prev = t  # only a real citation can be continued by a bare `:57`
        if not acc:
            continue
        # group tokens that share one dash: "`a:1`, `:2` - text" is one group
        groups: list[list] = [[acc[0]]]
        for t in acc[1:]:
            if DASH_RE.search(line, groups[-1][-1].end(), t.start()):
                groups.append([t])
            else:
                groups[-1].append(t)
        cur: str | None = None
        cur_kind = ""
        cited = "?"
        for gi, group in enumerate(groups):
            nxt = groups[gi + 1][0].start() if gi + 1 < len(groups) else len(line)
            dm = DASH_RE.search(line, group[-1].end(), nxt)
            snips = snippets_of(line[dm.end():nxt]) if dm else []
            for t in group:
                if t.group("file"):
                    path, problem, kind = repo.resolve(t.group("file"), history)
                    cur, cur_kind, cited = path, kind, t.group("file")
                    if path:
                        history[path.rsplit("/", 1)[-1]] = path
                else:
                    path, kind = cur, cur_kind
                    problem = "" if cur else "no file before it"
                    if not cur and not kind:
                        kind = "unresolved"
                a = int(t.group("a"))
                b = int(t.group("b")) if t.group("b") else a
                label = f"{rel}:{n}: `{cited}:{a}" + (f"-{b}" if b != a else "") + "`"
                if kind == "external":
                    res["external"] += 1
                    continue
                if not path:
                    res["missing" if kind == "missing" else "unresolved"].append(
                        f"{label} -> {problem}")
                    continue
                lines = repo.lines(path)
                if lines is None or a > len(lines):
                    total = 0 if lines is None else len(lines)
                    res["missing"].append(f"{label} -> line beyond end of {path} ({total} lines)")
                    continue
                if not snips:
                    res["unchecked"].append(label)
                    continue
                lo, hi = max(0, a - 1 - window), min(len(lines), b + window)
                near = norm(" ".join(lines[lo:hi]))
                if any(s in near for s in snips):
                    res["ok"] += 1
                    continue
                hits: list[tuple[int, str]] = []
                for s in snips:
                    first = s.split(" ")[0]
                    for i, ln in enumerate(lines, 1):
                        if first in ln and s in norm(ln + " " + " ".join(lines[i:i + 4])):
                            hits.append((i, s))
                if hits:
                    best = min(hits, key=lambda h: abs(h[0] - a))
                    res["drifted"].append(
                        f"{label} -> `{best[1][:60]}` is at {path}:{best[0]} "
                        f"(off by {best[0] - a:+d})"
                    )
                else:
                    res["unverified"].append(f"{label} -> {snips[0][:60]!r} not found in {path}")


def main() -> int:
    ap = argparse.ArgumentParser(description="Check file:line citations on wiki pages.")
    ap.add_argument("--vault", help="vault root (default: parent of scripts/)")
    ap.add_argument("--repo", action="append", default=[], metavar="NAME=PATH",
                    help="repository the citations point into (default: the vault's git root)")
    ap.add_argument("--window", type=int, default=WINDOW)
    ap.add_argument("--verbose", action="store_true", help="also list unverified and unchecked")
    args = ap.parse_args()
    root = Path(args.vault).resolve() if args.vault else Path(__file__).resolve().parent.parent
    if not root.is_dir():
        print(f"check_citations: no such folder: {root}", file=sys.stderr)
        return 2
    if args.repo:
        name, _, p = args.repo[0].partition("=")
        if not p:
            print("check_citations: --repo needs NAME=PATH", file=sys.stderr)
            return 2
        repo = Repo(name, Path(p).resolve())
    else:
        top = subprocess.run(["git", "-C", str(root), "rev-parse", "--show-toplevel"],
                             capture_output=True, text=True)
        if top.returncode != 0:
            print("check_citations: vault is not in a git repository; give --repo", file=sys.stderr)
            return 2
        repo = Repo(root.name, Path(top.stdout.strip()))
    res: dict = {"ok": 0, "external": 0, "drifted": [], "missing": [], "unresolved": [], "unverified": [],
                 "unchecked": []}
    pages = 0
    for d in PAGE_DIRS:
        for p in sorted(Path(root, d).rglob("*.md")):
            rel = p.relative_to(root).as_posix()
            if SKIP_PARTS & set(p.relative_to(root).parts) or p.name in SKIP_NAMES:
                continue
            sm = re.search(r"\A---\n(?:.*\n)*?status:\s*(\S+)", p.read_text(encoding="utf-8", errors="replace"))
            if sm and sm.group(1).strip("\"'").lower() in SKIP_STATUS:
                continue
            pages += 1
            scan_page(p, rel, repo, args.window, res)
    total = res["ok"] + res["external"] + sum(len(res[k]) for k in ("drifted", "missing", "unresolved", "unverified", "unchecked"))
    print(f"check_citations: {pages} pages, {total} citations, {res['ok']} ok, "
          f"{len(res['drifted'])} drifted, {len(res['missing'])} missing, "
          f"{len(res['unresolved'])} unresolved, {len(res['unverified'])} unverified, "
          f"{res['external']} external, "
          f"{len(res['unchecked'])} unchecked (no snippet)")
    for key, title in (("drifted", "Drifted: snippet found elsewhere"),
                       ("missing", "Missing: file or line not there")):
        if res[key]:
            print(f"\n## {title} ({len(res[key])})")
            for x in res[key]:
                print(f"- {x}")
    if args.verbose:
        for key, title in (("unresolved", "Unresolved: name matches no file or several"),
                           ("unverified", "Unverified: snippet not found, look by hand"),
                           ("unchecked", "Unchecked: no snippet, line exists")):
            if res[key]:
                print(f"\n## {title} ({len(res[key])})")
                for x in res[key]:
                    print(f"- {x}")
    return 1 if (res["drifted"] or res["missing"]) else 0


if __name__ == "__main__":
    sys.exit(main())
