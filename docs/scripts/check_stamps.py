#!/usr/bin/env python3
"""Check commit stamps and declared dependencies (developer vaults). Read-only.

Implements: wiki/practices/practice-commit-stamps.md (a stamp older than the
tracked commit is stale until re-read; an empty diff clears it) and
practice-depends-on-links.md (code-to-page and page-to-page dependencies).

Reads the frontmatter of every page in PAGE_DIRS:
  checked_against: "<repo>@<commit> (<date>)"        (a string or a list of them)
  depends_on:                                         (keys in DEPENDENCY_KEYS)
    - "backend:src/service/Foo.java"   code path, "<repo>:<path>"
    - "[[other-page]]"                 wiki page (also a vault path ending .md)
    - "src/service/Foo.java"           code path, if the page stamps one repo only
  reviewed: YYYY-MM-DD                (optional; "dependencies checked, nothing to change")

For every stamp, with --repo <name>=<path to a git clone>, the page is classified:
  ok              no declared path changed between the stamp and the tracked ref
                  (if the stamp is older than the ref, it can be re-stamped
                  without re-reading)
  re-read         a declared path changed since the stamp (files listed), or the
                  stamp is older than the ref and the page declares no code path
  unknown-commit  the commit is not in the clone, or is not on the history of the
                  tracked ref (e.g. a topic branch that was rebased)
  unchecked       no --repo given for that repo name (listed, does not fail)
For wiki dependencies: a page is a stale dependant when a page it depends on was
modified (last git commit, or mtime if uncommitted) after the page itself and after
its `reviewed` date.

Usage:  python -I scripts/check_stamps.py --repo app=../app [--repo lib=../lib]
                 [--ref HEAD] [--vault PATH]
Exit:   0 clean, 1 any re-read / unknown-commit / stale dependant / unresolved
        dependency, 2 usage error.
"""
from __future__ import annotations

import argparse
import datetime as dt
import os
import re
import subprocess
import sys
from pathlib import Path

# ---------------------------------------------------------------- configuration
# openhab-android-wear: the existing docs folders ARE the wiki layer (they stay where they are,
# because the root README, the steering notes and the agents' rules link into them).
PAGE_DIRS = ["concepts", "development", "examples", "features", "handoffs", "project",
             "reference", "source-summaries"]
STAMP_KEY = "checked_against"
# Frontmatter keys that list dependencies. A vault that records code paths in
# `sources:` (FieldCollector style) can add "sources" here.
DEPENDENCY_KEYS = ["depends_on"]
# --------------------------------------------------------------------------------

STAMP_RE = re.compile(r"([A-Za-z0-9_.-]+)@([0-9a-fA-F]{7,40})\b")
CODE_DEP_RE = re.compile(r"^([A-Za-z0-9_.-]{2,}):(?!//)(.+)$")
WIKI_DEP_RE = re.compile(r"\[\[([^\]|#\\]+)")

# ---- frontmatter parser: same subset as check_frontmatter.py (kept in sync by hand;
# python -I cannot import a sibling module)
class FMError(Exception):
    pass


# ---------------------------------------------------------------- tiny YAML subset
def _strip_comment(s: str) -> str:
    """Remove a trailing ' # comment' that is not inside quotes."""
    q = None
    for i, ch in enumerate(s):
        if q:
            if ch == q:
                q = None
        elif ch in "\"'":
            q = ch
        elif ch == "#" and (i == 0 or s[i - 1] in " \t"):
            return s[:i].rstrip()
    return s


def _split_top(s: str, sep: str = ",") -> list[str]:
    parts, buf, depth, q = [], "", 0, None
    for ch in s:
        if q:
            buf += ch
            if ch == q:
                q = None
            continue
        if ch in "\"'":
            q = ch
        elif ch in "[{":
            depth += 1
        elif ch in "]}":
            depth -= 1
        if ch == sep and depth == 0:
            parts.append(buf)
            buf = ""
        else:
            buf += ch
    if q or depth:
        raise FMError("unbalanced quotes or brackets")
    if buf.strip():
        parts.append(buf)
    return [p.strip() for p in parts]


def parse_scalar(raw: str, *, in_flow: bool = False):
    s = raw.strip()
    if s == "":
        return None
    if s[0] in "\"'":
        if len(s) < 2 or s[-1] != s[0]:
            raise FMError(f"unterminated quote: {s}")
        return s[1:-1]
    if s.startswith("["):
        if not s.endswith("]"):
            raise FMError(f"unterminated list: {s}")
        return [parse_scalar(p, in_flow=True) for p in _split_top(s[1:-1])]
    if s.startswith("{"):
        if not s.endswith("}"):
            raise FMError(f"unterminated mapping: {s}")
        out = {}
        for p in _split_top(s[1:-1]):
            if ":" not in p:
                raise FMError(f"mapping entry without ':': {p}")
            k, v = p.split(":", 1)
            out[k.strip()] = parse_scalar(v, in_flow=True)
        return out
    if ": " in s and not in_flow:
        raise FMError(f"unquoted value contains ': ' (quote it): {s}")
    if s.endswith(":") and not in_flow:
        raise FMError(f"value ends with ':' (quote it): {s}")
    return s


def parse_frontmatter(lines: list[str]) -> dict:
    """Parse the subset: key: value | key: [..] | key: {..} | key: + '- item'
    lines | key: + indented 'sub: value' lines (one level). Raises FMError."""
    data: dict = {}
    cur_key = None
    cur_kind = None  # "list" | "map" | None
    for n, raw in enumerate(lines, start=2):
        if not raw.strip() or raw.lstrip().startswith("#"):
            continue
        if "\t" in raw[: len(raw) - len(raw.lstrip())]:
            raise FMError(f"line {n}: tab indentation")
        line = _strip_comment(raw.rstrip())
        indent = len(line) - len(line.lstrip())
        body = line.strip()
        if indent == 0:
            m = re.match(r"^([A-Za-z0-9_][\w.-]*)\s*:(.*)$", body)
            if not m:
                raise FMError(f"line {n}: not 'key: value': {body}")
            key, rest = m.group(1), m.group(2)
            if rest and not rest.startswith(" "):
                raise FMError(f"line {n}: missing space after ':' in {body}")
            if key in data:
                raise FMError(f"line {n}: duplicate key '{key}'")
            try:
                data[key] = parse_scalar(rest)
            except FMError as e:
                raise FMError(f"line {n}: {e}") from None
            cur_key, cur_kind = key, None
            continue
        if cur_key is None or data[cur_key] not in (None, [], {}) and cur_kind is None:
            raise FMError(f"line {n}: unexpected indentation: {body}")
        if body.startswith("- ") or body == "-":
            if cur_kind == "map":
                raise FMError(f"line {n}: list item inside a mapping")
            cur_kind = "list"
            if data[cur_key] is None:
                data[cur_key] = []
            try:
                data[cur_key].append(parse_scalar(body[1:]))
            except FMError as e:
                raise FMError(f"line {n}: list item would not parse as text ({e})") from None
            continue
        m = re.match(r"^([A-Za-z0-9_][\w.-]*)\s*:(.*)$", body)
        if m:
            if cur_kind == "list":
                raise FMError(f"line {n}: mapping entry inside a list")
            cur_kind = "map"
            if data[cur_key] is None:
                data[cur_key] = {}
            try:
                data[cur_key][m.group(1)] = parse_scalar(m.group(2))
            except FMError as e:
                raise FMError(f"line {n}: {e}") from None
            continue
        raise FMError(f"line {n}: cannot parse: {body}")
    return data


def split_page(text: str):
    """Return (frontmatter_lines or None, body_lines)."""
    lines = text.splitlines()
    if not lines or lines[0].strip() != "---":
        return None, lines
    for i in range(1, len(lines)):
        if lines[i].strip() == "---":
            return lines[1:i], lines[i + 1:]
    raise FMError("frontmatter opened with '---' but never closed")


def git(args: list[str], cwd: Path) -> subprocess.CompletedProcess:
    return subprocess.run(["git", *args], cwd=cwd, capture_output=True, text=True,
                          encoding="utf-8", errors="replace")


def as_list(v) -> list:
    if v is None:
        return []
    return v if isinstance(v, list) else [v]


def main() -> int:
    for s in (sys.stdout, sys.stderr):
        if hasattr(s, "reconfigure"):
            s.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--vault", default=str(Path(__file__).resolve().parent.parent),
                    help="vault root (default: parent of this script's folder)")
    ap.add_argument("--repo", action="append", default=[], metavar="NAME=PATH",
                    help="a code repository clone; repeat for several")
    ap.add_argument("--ref", default="HEAD", help="tracked ref in each repo (default HEAD)")
    args = ap.parse_args()
    root = Path(args.vault).resolve()
    if not root.is_dir():
        print(f"error: vault folder not found: {root}", file=sys.stderr)
        return 2
    repos: dict[str, Path] = {}
    for r in args.repo:
        name, sep, path = r.partition("=")
        if not sep or not name or not path:
            print(f"error: --repo wants NAME=PATH, got '{r}'", file=sys.stderr)
            return 2
        p = Path(path).expanduser().resolve()
        if not p.is_dir() or git(["rev-parse", "--git-dir"], p).returncode != 0:
            print(f"error: --repo {name}: not a git repository: {path}", file=sys.stderr)
            return 2
        repos[name] = p
    heads = {}
    for name, p in repos.items():
        r = git(["rev-parse", "--verify", f"{args.ref}^{{commit}}"], p)
        if r.returncode != 0:
            print(f"error: --repo {name}: ref '{args.ref}' not found", file=sys.stderr)
            return 2
        heads[name] = r.stdout.strip()

    vault_git = git(["rev-parse", "--is-inside-work-tree"], root).returncode == 0
    dirty = set()
    if vault_git:
        # `git status --porcelain` prints paths relative to the repository top level, not to
        # the vault folder: resolve them from there (a vault in `docs/` is the common case).
        top = Path(git(["rev-parse", "--show-toplevel"], root).stdout.strip())
        entries = git(["status", "--porcelain", "-z", "--", "."], root).stdout.split("\0")
        skip_next = False
        for e in entries:
            if skip_next:  # the old name of a rename or copy
                skip_next = False
                continue
            if len(e) > 3:
                dirty.add(Path(top, e[3:]).resolve())
                skip_next = e[0] in "RC" or e[1] in "RC"

    def mtime(p: Path) -> float:
        p = p.resolve()
        if vault_git and p not in dirty:
            r = git(["log", "-1", "--format=%ct", "--", str(p)], root)
            if r.stdout.strip():
                return float(r.stdout.strip())
        return p.stat().st_mtime

    all_md = [p for p in root.rglob("*.md") if ".git" not in p.relative_to(root).parts]
    by_rel = {p.relative_to(root).as_posix().lower(): p for p in all_md}
    by_name: dict[str, list[Path]] = {}
    for p in all_md:
        by_name.setdefault(p.stem.lower(), []).append(p)

    def resolve_page(t: str) -> Path | None:
        t = t.strip().replace("\\", "/").lstrip("/")
        key = t.lower() if t.lower().endswith(".md") else t.lower() + ".md"
        if key in by_rel:
            return by_rel[key]
        hits = by_name.get(Path(key).stem, [])
        hits = [h for h in hits if h.relative_to(root).as_posix().lower().endswith(key)]
        return sorted(hits, key=lambda h: len(h.parts))[0] if hits else None

    results: dict[str, list[str]] = {k: [] for k in
                                     ("re-read", "unknown-commit", "stale-dependant",
                                      "unresolved", "parse", "unchecked", "ok")}
    pages = []
    for d in PAGE_DIRS:
        pages += sorted(Path(root, d).rglob("*.md"))
    n_stamped = n_dep = 0
    for page in pages:
        rel = page.relative_to(root).as_posix()
        try:
            fm_lines, _ = split_page(page.read_text(encoding="utf-8").lstrip("﻿"))
            fm = parse_frontmatter(fm_lines) if fm_lines is not None else {}
        except (FMError, UnicodeDecodeError) as e:
            results["parse"].append(f"{rel}: {e}")
            continue
        stamps = []
        for s in as_list(fm.get(STAMP_KEY)):
            found = STAMP_RE.findall(str(s))
            if not found:
                results["unresolved"].append(f"{rel}: {STAMP_KEY} '{s}' is not <repo>@<commit>")
            stamps += found
        deps = []
        for k in DEPENDENCY_KEYS:
            deps += [str(x) for x in as_list(fm.get(k)) if x is not None]
        if not stamps and not deps:
            continue
        n_stamped += bool(stamps)
        n_dep += bool(deps)
        stamp_repos = {r for r, _ in stamps}

        code: dict[str, list[str]] = {}
        wiki: list[Path] = []
        for dep in deps:
            m = WIKI_DEP_RE.search(dep)
            if m:
                tp = resolve_page(m.group(1))
                if tp is None:
                    results["unresolved"].append(f"{rel}: dependency {dep} -> no such page")
                else:
                    wiki.append(tp)
                continue
            m = CODE_DEP_RE.match(dep)
            if m:
                code.setdefault(m.group(1), []).append(m.group(2).strip().lstrip("/"))
                continue
            if dep.lower().endswith(".md") and resolve_page(dep):
                wiki.append(resolve_page(dep))
                continue
            if len(stamp_repos) == 1:
                code.setdefault(next(iter(stamp_repos)), []).append(dep.strip().lstrip("/"))
                continue
            results["unresolved"].append(
                f"{rel}: dependency '{dep}': write it as <repo>:<path> or [[page]]")

        for repo in code:
            if repo not in stamp_repos:
                results["unresolved"].append(
                    f"{rel}: code paths for '{repo}' but no {STAMP_KEY} stamp for that repo")

        for repo, commit in stamps:
            label = f"{rel} [{repo}@{commit}]"
            if repo not in repos:
                results["unchecked"].append(f"{label}: no --repo {repo}=<path> given")
                continue
            rp, head = repos[repo], heads[repo]
            if git(["cat-file", "-e", f"{commit}^{{commit}}"], rp).returncode != 0:
                results["unknown-commit"].append(f"{label}: commit not found in the clone")
                continue
            full = git(["rev-parse", f"{commit}^{{commit}}"], rp).stdout.strip()
            if git(["merge-base", "--is-ancestor", full, head], rp).returncode != 0:
                results["unknown-commit"].append(
                    f"{label}: not on the history of {args.ref} (rebased away or on another branch); re-read and re-stamp")
                continue
            paths = code.get(repo, [])
            missing = [p for p in paths
                       if git(["cat-file", "-e", f"{head}:{p}"], rp).returncode != 0
                       and git(["cat-file", "-e", f"{full}:{p}"], rp).returncode != 0]
            for p in missing:
                results["unresolved"].append(f"{label}: path '{p}' exists neither at the stamp nor at {args.ref}")
            if not paths:
                if full == head:
                    results["ok"].append(f"{label}: stamp is {args.ref}")
                else:
                    results["re-read"].append(
                        f"{label}: stamp older than {args.ref} and no code paths declared to narrow it")
                continue
            r = git(["diff", "--name-only", f"{full}..{head}", "--", *paths], rp)
            changed = [l for l in r.stdout.splitlines() if l.strip()]
            if changed:
                shown = ", ".join(changed[:10]) + (f" (+{len(changed) - 10} more)" if len(changed) > 10 else "")
                results["re-read"].append(f"{label}: changed since stamp: {shown}")
            elif full == head:
                results["ok"].append(f"{label}: stamp is {args.ref}")
            else:
                results["ok"].append(f"{label}: declared paths unchanged; may re-stamp to {head[:10]} without re-reading")

        if wiki:
            mine = mtime(page)
            rv = fm.get("reviewed")
            if isinstance(rv, str) and re.fullmatch(r"\d{4}-\d{2}-\d{2}", rv):
                end_of_day = dt.datetime.combine(dt.date.fromisoformat(rv), dt.time(23, 59, 59))
                mine = max(mine, end_of_day.timestamp())
            for tp in wiki:
                if tp.resolve() == page.resolve():
                    continue
                if mtime(tp) > mine:
                    results["stale-dependant"].append(
                        f"{rel}: depends on {tp.relative_to(root).as_posix()}, which changed later; update it or set reviewed: <date>")

    titles = [("re-read", "Re-read: code changed since the stamp"),
              ("unknown-commit", "Unknown commit: stamp cannot be resolved on the tracked history"),
              ("stale-dependant", "Stale dependants: a page they depend on changed later"),
              ("unresolved", "Unresolved stamps or dependencies"),
              ("parse", "Frontmatter does not parse (run check_frontmatter.py)"),
              ("unchecked", "Unchecked (informational)"),
              ("ok", "OK")]
    failing = sum(len(results[k]) for k in ("re-read", "unknown-commit", "stale-dependant", "unresolved", "parse"))
    print(f"check_stamps: {len(pages)} pages, {n_stamped} with stamps, {n_dep} with dependencies, "
          f"{failing} findings")
    for k, t in titles:
        if results[k]:
            print(f"\n## {t} ({len(results[k])})")
            print("\n".join(f"- {x}" for x in results[k]))
    return 1 if failing else 0


if __name__ == "__main__":
    sys.exit(main())
