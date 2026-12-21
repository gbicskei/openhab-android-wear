#!/usr/bin/env python3
"""Check the frontmatter of every wiki page. Read-only.

Implements: wiki/practices/practice-page-lifecycle-fields.md (status, stale_after,
verified) and the "frontmatter parses" check of practice-lint-to-scripted-checks.md.

Reports:
  - frontmatter that does not parse (the simple YAML subset vaults use), on wiki pages
    and, syntax only, in SYNTAX_DIRS (sources, templates);
  - unquoted values containing ": " (Obsidian rejects the property);
  - pages missing required keys for their `type` (REQUIRED_KEYS below);
  - `status` values outside the allowed set for the page type;
  - `stale_after` dates in the past;
  - `verified` blocks that are malformed, or pages edited after `verified.at`
    ("no longer verified"); edit date = last git commit of the file, or today if
    the file has uncommitted changes, or the file mtime when git is unavailable;
  - deprecated pages that do not open with a "Deprecated: replaced by" line.

Usage:  python -I scripts/check_frontmatter.py [--vault PATH] [--today YYYY-MM-DD]
Exit:   0 clean, 1 findings, 2 usage error.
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
# Folders (relative to the vault root) whose .md files are wiki pages.
# openhab-android-wear: the existing docs folders ARE the wiki layer (they stay where they are,
# because the root README, the steering notes and the agents' rules link into them).
PAGE_DIRS = ["concepts", "development", "examples", "features", "handoffs", "project",
             "reference", "source-summaries"]

# Other folders whose .md files are checked for frontmatter *syntax* only (if they have
# frontmatter): Obsidian rejects invalid properties anywhere in the vault, e.g. an
# unquoted {{placeholder}} in a page template or a quoted title followed by more text.
SYNTAX_DIRS = ["sources", "templates"]

# Every page must have frontmatter with at least a `type`.
REQUIRE_FRONTMATTER = True

# Required keys per page `type`. "*" applies to every page.
REQUIRED_KEYS = {
    "*": ["type"],
    "practice": ["type", "audience", "status", "sources"],
    "lesson": ["type", "audience", "sources", "status"],
}

# Allowed `status` values per page type; "*" is the default for other types.
ALLOWED_STATUS = {
    "*": ["draft", "stable", "deprecated"],
    "practice": ["proposed", "proven", "retired"],
    # handoff pages (docs/handoffs/): the work packages for implementation agents
    "handoff": ["open", "in-progress", "done", "blocked", "wontfix"],
    "template": ["open", "in-progress", "done", "blocked", "wontfix"],
    # developer vaults: gap and inconsistency pages (starter-dev CLAUDE.md section 5)
    "gap": ["REPORTED", "CONFIRMED", "ACCEPTED", "NOT-A-GAP", "WONTFIX", "HANDED-OVER", "FIX-IN-REVIEW",
            "CLOSED"],
    "inconsistency": ["REPORTED", "CONFIRMED", "ACCEPTED", "NOT-A-GAP", "WONTFIX", "HANDED-OVER",
                      "FIX-IN-REVIEW", "CLOSED"],
}

# Allowed `verified.how` values; anything starting with "code@" is also allowed.
VERIFIED_HOW = ["source-check", "runtime"]
# --------------------------------------------------------------------------------

DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")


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
    lines | key: + indented 'sub: value' lines (one level) | key: > or | + indented
    text lines (block scalar). Raises FMError."""
    data: dict = {}
    cur_key = None
    cur_kind = None  # "list" | "map" | "block" | None
    for n, raw in enumerate(lines, start=2):
        if cur_kind == "block" and (not raw.strip() or raw[:1] in " 	"):
            data[cur_key] = (data[cur_key] + " " + raw.strip()).strip()
            continue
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
            if rest.strip() in (">", "|", ">-", "|-", ">+", "|+"):
                data[key], cur_key, cur_kind = "", key, "block"
                continue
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


# ---------------------------------------------------------------- edit dates
def git_available(root: Path) -> bool:
    try:
        r = subprocess.run(["git", "rev-parse", "--is-inside-work-tree"], cwd=root,
                           capture_output=True, text=True, encoding="utf-8")
        return r.returncode == 0 and r.stdout.strip() == "true"
    except OSError:
        return False


def git_dirty_files(root: Path) -> set[str]:
    r = subprocess.run(["git", "status", "--porcelain", "-z", "--", "."], cwd=root,
                       capture_output=True, text=True, encoding="utf-8")
    out = set()
    for entry in r.stdout.split("\0"):
        if len(entry) > 3:
            out.add(Path(root, entry[3:]).resolve().as_posix().lower())
    return out


def edit_date(path: Path, root: Path, use_git: bool, dirty: set[str]) -> tuple[dt.date, str]:
    if use_git:
        if path.resolve().as_posix().lower() in dirty:
            return dt.date.today(), "uncommitted changes"
        r = subprocess.run(["git", "log", "-1", "--format=%cs", "--", str(path)], cwd=root,
                           capture_output=True, text=True, encoding="utf-8")
        if r.returncode == 0 and r.stdout.strip():
            return dt.date.fromisoformat(r.stdout.strip()), "last commit"
    return dt.date.fromtimestamp(path.stat().st_mtime), "file mtime"


def as_date(v) -> dt.date | None:
    if isinstance(v, str) and DATE_RE.match(v):
        try:
            return dt.date.fromisoformat(v)
        except ValueError:
            return None
    return None


# ---------------------------------------------------------------- main
def main() -> int:
    for s in (sys.stdout, sys.stderr):
        if hasattr(s, "reconfigure"):
            s.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--vault", default=str(Path(__file__).resolve().parent.parent),
                    help="vault root (default: parent of this script's folder)")
    ap.add_argument("--today", help="override today's date (YYYY-MM-DD), for testing")
    args = ap.parse_args()
    root = Path(args.vault).resolve()
    if not root.is_dir():
        print(f"error: vault folder not found: {root}", file=sys.stderr)
        return 2
    today = dt.date.fromisoformat(args.today) if args.today else dt.date.today()
    use_git = git_available(root)
    dirty = git_dirty_files(root) if use_git else set()

    findings: dict[str, list[str]] = {}

    def add(kind: str, msg: str):
        findings.setdefault(kind, []).append(msg)

    pages = []
    for d in PAGE_DIRS:
        pages += sorted(Path(root, d).rglob("*.md"))
    for p in pages:
        rel = p.relative_to(root).as_posix()
        try:
            text = p.read_text(encoding="utf-8")
        except UnicodeDecodeError:
            add("parse", f"{rel}: not valid UTF-8")
            continue
        try:
            fm_lines, body = split_page(text.lstrip("﻿"))
            if fm_lines is None:
                if REQUIRE_FRONTMATTER:
                    add("missing", f"{rel}: no frontmatter")
                continue
            fm = parse_frontmatter(fm_lines)
        except FMError as e:
            add("parse", f"{rel}: {e}")
            continue

        ptype = fm.get("type") if isinstance(fm.get("type"), str) else None
        req = REQUIRED_KEYS.get(ptype, REQUIRED_KEYS.get("*", [])) if ptype else REQUIRED_KEYS.get("*", [])
        missing = [k for k in req if k not in fm]
        if missing:
            add("missing", f"{rel}: type={ptype or '?'} missing {', '.join(missing)}")

        if "status" in fm:
            allowed = ALLOWED_STATUS.get(ptype, ALLOWED_STATUS["*"])
            if fm["status"] not in allowed:
                add("status", f"{rel}: status '{fm['status']}' not in {allowed}")
            if fm["status"] == "deprecated":
                first = next((l for l in body if l.strip() and not l.startswith("#")), "")
                if "deprecated: replaced by" not in first.lower():
                    add("status", f"{rel}: deprecated page should open with 'Deprecated: replaced by [[...]]'")

        if "stale_after" in fm:
            d = as_date(fm["stale_after"])
            if d is None:
                add("stale", f"{rel}: stale_after '{fm['stale_after']}' is not YYYY-MM-DD")
            elif d < today:
                add("stale", f"{rel}: past stale_after ({d}); review the page")

        if "verified" in fm:
            v = fm["verified"]
            if not isinstance(v, dict):
                add("verified", f"{rel}: verified must be a mapping {{ by, at, how }}")
                continue
            by, how, at = v.get("by"), v.get("how"), as_date(v.get("at"))
            problems = []
            if not (isinstance(by, str) and by.startswith("human:") and len(by) > 6):
                problems.append("by must be 'human:<name>'")
            if at is None:
                problems.append("at must be YYYY-MM-DD")
            if not (isinstance(how, str) and (how in VERIFIED_HOW or re.match(r"^code@\S+$", how))):
                problems.append(f"how must be one of {VERIFIED_HOW} or code@<commit>")
            if problems:
                add("verified", f"{rel}: malformed verified ({'; '.join(problems)})")
            if at is not None:
                ed, how_known = edit_date(p, root, use_git, dirty)
                if ed > at:
                    add("verified", f"{rel}: no longer verified (edited {ed} by {how_known}, verified.at {at})")

    page_set = set(pages)
    syntax_files = []
    for d in SYNTAX_DIRS:
        syntax_files += [p for p in sorted(Path(root, d).rglob("*.md")) if p not in page_set]
    for p in syntax_files:
        rel = p.relative_to(root).as_posix()
        try:
            fm_lines, _ = split_page(p.read_text(encoding="utf-8").lstrip("﻿"))
            if fm_lines is not None:
                parse_frontmatter(fm_lines)
        except UnicodeDecodeError:
            add("parse", f"{rel}: not valid UTF-8")
        except FMError as e:
            add("parse", f"{rel}: {e}")

    titles = {
        "parse": "Frontmatter does not parse",
        "missing": "Missing frontmatter or required keys",
        "status": "Status problems",
        "stale": "Past stale_after",
        "verified": "Verification problems / no longer verified",
    }
    total = sum(len(v) for v in findings.values())
    print(f"check_frontmatter: {len(pages)} pages + {len(syntax_files)} files syntax-checked, {total} findings"
          f" (edit dates from {'git' if use_git else 'file mtime'})")
    for k, title in titles.items():
        if findings.get(k):
            print(f"\n## {title} ({len(findings[k])})")
            for m in findings[k]:
                print(f"- {m}")
    return 1 if total else 0


if __name__ == "__main__":
    sys.exit(main())
