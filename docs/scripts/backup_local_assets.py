#!/usr/bin/env python3
"""Back up the vault's irreplaceable git-ignored files (tier 3) to a folder outside
the repository.

Implements: wiki/practices/practice-git-and-file-tiers.md (three file tiers; the
backup script copies every ignored file except tier 2, with mirrored paths and a
BACKUP_MANIFEST.md, and never deletes).

  - lists every git-ignored file under the vault (`git ls-files -o -i --exclude-standard`);
  - drops the regenerable ones matching EXCLUDE (tier 2);
  - copies the rest to <dest>/<vault folder name>/<same relative path>;
  - skips files whose size and modification time are unchanged;
  - never deletes anything in the destination; files that are gone from the vault
    stay in the backup and are listed in the manifest;
  - writes <dest>/<vault folder name>/BACKUP_MANIFEST.md.

Usage:  python -I scripts/backup_local_assets.py [--dest PATH] [--dry-run] [--vault PATH]
        (or set VAULT_BACKUP_DIR instead of --dest)
Exit:   0 done, 1 some files failed to copy, 2 usage error.
"""
from __future__ import annotations

import argparse
import datetime as dt
import fnmatch
import os
import shutil
import subprocess
import sys
from pathlib import Path

# ---------------------------------------------------------------- configuration
# Tier 2: regenerable, never backed up. A pattern ending in "/" matches a folder
# name anywhere in the path; other patterns match the file name or the whole
# relative path (fnmatch, case-insensitive). Add new regenerable patterns here
# AND to the tier-2 list in CLAUDE.md.
EXCLUDE = [
    "tmp/", "_tmp/", "_render*/", "__pycache__/", ".venv/", "venv/", "node_modules/",
    ".pytest_cache/", "*.pyc", "*.log", "*.tmp", "~$*", ".DS_Store", "Thumbs.db",
    ".obsidian/workspace*.json",
]
ENV_VAR = "VAULT_BACKUP_DIR"
MTIME_TOLERANCE = 2.0  # seconds; FAT/exFAT external drives store 2-second times
# --------------------------------------------------------------------------------


def excluded(rel: str) -> bool:
    parts = rel.split("/")
    low = rel.lower()
    for pat in EXCLUDE:
        p = pat.lower()
        if p.endswith("/"):
            if any(fnmatch.fnmatch(d.lower(), p[:-1]) for d in parts[:-1]):
                return True
        elif fnmatch.fnmatch(parts[-1].lower(), p) or fnmatch.fnmatch(low, p):
            return True
    return False


def human(n: int) -> str:
    for unit in ("B", "KB", "MB", "GB"):
        if n < 1024 or unit == "GB":
            return f"{n:.0f} {unit}" if unit == "B" else f"{n:.1f} {unit}"
        n /= 1024
    return str(n)


def main() -> int:
    for s in (sys.stdout, sys.stderr):
        if hasattr(s, "reconfigure"):
            s.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--vault", default=str(Path(__file__).resolve().parent.parent),
                    help="vault root (default: parent of this script's folder)")
    ap.add_argument("--dest", help=f"backup folder outside the repo (default: ${ENV_VAR})")
    ap.add_argument("--dry-run", action="store_true", help="list what would be copied")
    args = ap.parse_args()
    root = Path(args.vault).resolve()
    dest_arg = args.dest or os.environ.get(ENV_VAR)
    if not dest_arg:
        print(f"error: give --dest or set {ENV_VAR}", file=sys.stderr)
        return 2
    r = subprocess.run(["git", "rev-parse", "--show-toplevel"], cwd=root,
                       capture_output=True, text=True, encoding="utf-8")
    if r.returncode != 0:
        print("error: the vault is not inside a git repository", file=sys.stderr)
        return 2
    top = Path(r.stdout.strip()).resolve()
    dest = Path(dest_arg).expanduser().resolve() / root.name
    if dest == top or top in dest.parents:
        print("error: the backup folder must be outside the repository", file=sys.stderr)
        return 2

    r = subprocess.run(["git", "ls-files", "--others", "--ignored", "--exclude-standard",
                        "-z", "--", "."], cwd=root, capture_output=True, text=True,
                       encoding="utf-8")
    if r.returncode != 0:
        print(f"error: git ls-files failed: {r.stderr.strip()}", file=sys.stderr)
        return 2
    ignored = sorted(x for x in r.stdout.split("\0") if x)
    wanted = [x for x in ignored if not excluded(x)]
    n_excl = len(ignored) - len(wanted)

    copied, unchanged, failed = [], [], []
    for rel in wanted:
        src = root / rel
        if not src.is_file():
            continue
        dst = dest / rel
        st = src.stat()
        if dst.exists():
            dt_ = dst.stat()
            if dt_.st_size == st.st_size and abs(dt_.st_mtime - st.st_mtime) <= MTIME_TOLERANCE:
                unchanged.append((rel, st.st_size, st.st_mtime))
                continue
        if args.dry_run:
            copied.append((rel, st.st_size, st.st_mtime))
            continue
        try:
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src, dst)
            copied.append((rel, st.st_size, st.st_mtime))
        except OSError as e:
            failed.append((rel, str(e)))

    in_vault = set(wanted)
    kept_only = []
    if dest.exists():
        for p in sorted(dest.rglob("*")):
            if p.is_file() and p.name != "BACKUP_MANIFEST.md":
                rel = p.relative_to(dest).as_posix()
                if rel not in in_vault:
                    kept_only.append(rel)

    verb = "would copy" if args.dry_run else "copied"
    print(f"backup_local_assets: {len(ignored)} ignored files, {n_excl} excluded as regenerable, "
          f"{len(copied)} {verb}, {len(unchanged)} unchanged, {len(failed)} failed, "
          f"{len(kept_only)} only in backup (kept)")
    for rel, size, _ in copied:
        print(f"  {verb}: {rel} ({human(size)})")
    for rel, err in failed:
        print(f"  FAILED: {rel}: {err}")
    if args.dry_run:
        return 1 if failed else 0

    now = dt.datetime.now().strftime("%Y-%m-%d %H:%M")
    rows = [(rel, size, mt, "copied") for rel, size, mt in copied] + \
           [(rel, size, mt, "unchanged") for rel, size, mt in unchanged]
    lines = [
        f"# Backup manifest: {root.name}",
        "",
        f"Last run: {now} (local time). Written by `scripts/backup_local_assets.py`.",
        "Tier-3 (irreplaceable, git-ignored) files of the vault, mirrored paths. "
        "This folder is never pruned: files deleted in the vault stay here.",
        "",
        f"Copied this run: {len(copied)}. Unchanged: {len(unchanged)}. Failed: {len(failed)}. "
        f"Excluded as regenerable: {n_excl}. Only in backup: {len(kept_only)}.",
        "",
        "## Files in the vault",
        "",
        "| path | size | modified | this run |",
        "|---|---|---|---|",
    ]
    for rel, size, mt, state in sorted(rows):
        when = dt.datetime.fromtimestamp(mt).strftime("%Y-%m-%d %H:%M")
        cell = rel.replace("|", r"\|")
        lines.append(f"| {cell} | {human(size)} | {when} | {state} |")
    if failed:
        lines += ["", "## Failed", ""] + [f"- {rel}: {err}" for rel, err in failed]
    if kept_only:
        lines += ["", "## Only in the backup (deleted or moved in the vault; kept)", ""] + \
                 [f"- {rel}" for rel in kept_only]
    dest.mkdir(parents=True, exist_ok=True)
    (dest / "BACKUP_MANIFEST.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"manifest written: {root.name}/BACKUP_MANIFEST.md in the backup folder")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
