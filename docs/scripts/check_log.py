#!/usr/bin/env python3
"""Check log.md entry headings, types, dates and bodies. Read-only.

Implements: wiki/practices/practice-log-and-index-hygiene.md (fixed entry types,
no heading-only entries) and lesson-invented-timestamps (dates in order, none in
the future), as a scripted check per practice-lint-to-scripted-checks.md.

Every entry must look like   ## [YYYY-MM-DD] <type> | <text>
(spaces around the type and the bar may be padded). Reports:
  - malformed entry headings (a "## " heading containing a date that does not
    match the format);
  - types not in LOG_TYPES;
  - invalid dates, dates in the future, dates earlier than the entry before;
  - entries with no body line, or an empty text after the bar.
Fenced code blocks are ignored (example entries inside ``` are fine).

Usage:  python -I scripts/check_log.py [--vault PATH] [--log log.md] [--today YYYY-MM-DD]
Exit:   0 clean, 1 findings, 2 usage error.
"""
from __future__ import annotations

import argparse
import datetime as dt
import re
import sys
from pathlib import Path

# ---------------------------------------------------------------- configuration
LOG_TYPES = ["ingest", "query", "lint", "decision", "correction", "note", "verify",
             "maint", "write"]
# --------------------------------------------------------------------------------

ENTRY_RE = re.compile(r"^## \[(?P<date>[^\]]*)\]\s+(?P<type>[\w+/-]+)\s*\|\s*(?P<text>.*?)\s*$")
DATEISH_RE = re.compile(r"\d{4}-\d{2}-\d{2}")
FENCE_RE = re.compile(r"^\s*(```|~~~)")


def main() -> int:
    for s in (sys.stdout, sys.stderr):
        if hasattr(s, "reconfigure"):
            s.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--vault", default=str(Path(__file__).resolve().parent.parent),
                    help="vault root (default: parent of this script's folder)")
    ap.add_argument("--log", default="log.md", help="log file, relative to the vault root")
    ap.add_argument("--today", help="override today's date (YYYY-MM-DD), for testing")
    args = ap.parse_args()
    log = Path(args.vault).resolve() / args.log
    if not log.is_file():
        print(f"error: log file not found: {args.log}", file=sys.stderr)
        return 2
    today = dt.date.fromisoformat(args.today) if args.today else dt.date.today()

    findings: list[str] = []
    entries = 0
    prev_date: dt.date | None = None
    open_entry: tuple[int, str] | None = None  # (line, heading) awaiting a body line
    in_fence = False

    def close_entry():
        nonlocal open_entry
        if open_entry:
            findings.append(f"line {open_entry[0]}: empty entry (heading only): {open_entry[1]}")
        open_entry = None

    for n, line in enumerate(log.read_text(encoding="utf-8").lstrip("﻿").splitlines(), start=1):
        if FENCE_RE.match(line):
            in_fence = not in_fence
            if open_entry:
                open_entry = None  # a code block is body content
            continue
        if in_fence:
            continue
        if line.startswith("# ") or line.startswith("## "):
            close_entry()
            if not line.startswith("## "):
                continue
            m = ENTRY_RE.match(line)
            if not m:
                if line.startswith("## [") or DATEISH_RE.search(line):
                    findings.append(f"line {n}: malformed entry heading (want '## [YYYY-MM-DD] <type> | <text>'): {line}")
                continue
            entries += 1
            open_entry = (n, line)
            raw_date, etype, text = m.group("date"), m.group("type"), m.group("text")
            if etype not in LOG_TYPES:
                findings.append(f"line {n}: type '{etype}' not in vocabulary {LOG_TYPES}")
            if not text:
                findings.append(f"line {n}: no text after '|'")
            try:
                d = dt.date.fromisoformat(raw_date)
                if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", raw_date):
                    raise ValueError
            except ValueError:
                findings.append(f"line {n}: invalid date '{raw_date}'")
                continue
            if d > today:
                findings.append(f"line {n}: date {d} is in the future (today {today}); read the clock")
            if prev_date and d < prev_date:
                findings.append(f"line {n}: date {d} is earlier than the entry before ({prev_date}); log is append-only, newest at bottom")
            prev_date = max(d, prev_date) if prev_date else d
        elif open_entry and line.strip():
            open_entry = None
    close_entry()

    print(f"check_log: {entries} entries, {len(findings)} findings")
    for f in findings:
        print(f"- {f}")
    return 1 if findings else 0


if __name__ == "__main__":
    sys.exit(main())
