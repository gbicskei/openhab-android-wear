#!/usr/bin/env python3
"""Check that every link in the vault resolves. Read-only.

Implements the "Structural" lint of wiki/practices/practice-lint-catalogue.md, as a
scripted check per practice-lint-to-scripted-checks.md.

Checks, in every scanned .md file (code blocks and inline code are ignored;
frontmatter is scanned, because Obsidian treats links there as links):
  - wikilinks [[x]], [[x|label]], [[x#heading]], ![[embed]] resolve to a file
    (Obsidian rules: by path from the vault root or by file name anywhere,
    case-insensitive, ".md" optional);
  - relative markdown links [text](path) and ![img](path) resolve, relative to
    the linking file (percent-decoded; external URLs are skipped);
  - heading anchors (#heading) exist in the target, if CHECK_ANCHORS is on, in the spellings
    ANCHOR_STYLES allows (the heading's own text, and/or the git-forge slug).
Then lists orphan pages: pages in ORPHAN_DIRS that no other scanned file links to.

Usage:  python -I scripts/check_links.py [--vault PATH]
Exit:   0 no broken links (orphans alone do not fail), 1 broken links or anchors,
        2 usage error.
"""
from __future__ import annotations

import argparse
import re
import sys
import urllib.parse
from pathlib import Path

# ---------------------------------------------------------------- configuration
# Top-level folders not scanned for links (targets inside them still resolve).
# sources/ is immutable raw material; templates/ is full of [[<placeholder>]].
SKIP_DIRS = {".git", ".obsidian", ".trash", "node_modules", "sources", "templates",
             "tmp", "_tmp", "__pycache__"}
# Folders whose pages must have at least one inbound link.
# openhab-android-wear: the existing docs folders ARE the wiki layer (they stay where they are,
# because the root README, the steering notes and the agents' rules link into them).
ORPHAN_DIRS = ["concepts", "development", "examples", "features", "handoffs", "project",
             "reference", "source-summaries"]
# Page names (without .md) never reported as orphans.
ORPHAN_IGNORE = {"index", "log", "handoff", "overview"}
# Check that #heading anchors exist in the target page.
CHECK_ANCHORS = True
# Which anchor spellings count as valid:
#   "heading": the heading's own text, percent-encoded (what Obsidian accepts; the default)
#   "slug":    the GitHub / Bitbucket style slug (lower case, punctuation dropped, spaces to "-")
# A vault that is read on a git forge more than in Obsidian may accept both: ("heading", "slug").
# The docs are read on GitHub as much as in Obsidian (docs/README.md), so both spellings count.
ANCHOR_STYLES = ("heading", "slug")
# --------------------------------------------------------------------------------

FENCE_RE = re.compile(r"^\s*(```|~~~)")
INLINE_CODE_RE = re.compile(r"(`+)(.+?)\1")
WIKILINK_RE = re.compile(r"!?\[\[([^\[\]]+?)\]\]")
MDLINK_RE = re.compile(r"!?\[(?:[^\[\]]|\[[^\[\]]*\])*\]\(\s*(<[^>]+>|[^)\s]+)(?:\s+\"[^\"]*\")?\s*\)")
HEADING_RE = re.compile(r"^#{1,6}\s+(.*?)\s*#*\s*$")
SCHEME_RE = re.compile(r"^[a-zA-Z][a-zA-Z0-9+.-]*:")


def strip_code(text: str) -> list[tuple[int, str]]:
    """Return (line number, line) with fenced blocks removed and inline code blanked."""
    out, in_fence, fence = [], False, ""
    for n, line in enumerate(text.splitlines(), start=1):
        m = FENCE_RE.match(line)
        if m:
            if not in_fence:
                in_fence, fence = True, m.group(1)
                continue
            if line.strip().startswith(fence):
                in_fence = False
                continue
        if in_fence:
            continue
        out.append((n, INLINE_CODE_RE.sub(lambda mm: " " * len(mm.group(0)), line)))
    return out


def norm_heading(h: str) -> str:
    h = re.sub(r"\[\[([^\]|]+\|)?([^\]]+)\]\]", r"\2", h)   # [[a|b]] -> b
    h = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", h)          # [a](b) -> a
    h = re.sub(r"[*_`]", "", h)
    return re.sub(r"\s+", " ", h).strip().lower()


def github_slug(h: str) -> str:
    """The anchor a git forge makes from a heading (GitHub rules; Bitbucket is close)."""
    h = re.sub(r"\[\[([^\]|]+\|)?([^\]]+)\]\]", r"\2", h)
    h = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", h)
    h = re.sub(r"[*`~]", "", h).strip().lower()
    h = re.sub(r"[^\w\- ]", "", h)          # \w keeps letters, digits, underscore (unicode too)
    return h.replace(" ", "-")


class Vault:
    def __init__(self, root: Path):
        self.root = root
        self.files: list[Path] = []
        for p in root.rglob("*"):
            rel = p.relative_to(root)
            if rel.parts and rel.parts[0] == ".git":
                continue
            if p.is_file():
                self.files.append(p)
        self.by_rel = {p.relative_to(root).as_posix().lower(): p for p in self.files}
        self.by_name: dict[str, list[Path]] = {}
        for p in self.files:
            self.by_name.setdefault(p.name.lower(), []).append(p)
        self._headings: dict[Path, set[str]] = {}

    def resolve_wiki(self, target: str) -> Path | None:
        t = target.strip().replace("\\", "/").lstrip("/")
        cands = [t] if Path(t).suffix and not t.lower().endswith(".md") and Path(t).suffix.lower() in {
            ".png", ".jpg", ".jpeg", ".gif", ".svg", ".pdf", ".webp", ".mp4", ".mp3",
            ".wav", ".docx", ".xlsx", ".pptx", ".csv", ".txt", ".json", ".canvas"} else [t, t + ".md"]
        for c in cands:
            if c.lower() in self.by_rel:
                return self.by_rel[c.lower()]
        for c in cands:
            hits = self.by_name.get(Path(c).name.lower())
            if hits:
                if "/" in c:  # partial path: must end with it
                    hits = [h for h in hits if h.relative_to(self.root).as_posix().lower().endswith(c.lower())]
                if hits:
                    return sorted(hits, key=lambda h: len(h.parts))[0]
        return None

    def headings(self, p: Path) -> set[str]:
        """Valid anchors of a page, in the spellings ANCHOR_STYLES allows."""
        if p not in self._headings:
            hs = set()
            seen: dict[str, int] = {}
            if p.suffix.lower() == ".md":
                for _, line in strip_code(p.read_text(encoding="utf-8", errors="replace")):
                    m = HEADING_RE.match(line)
                    if not m:
                        continue
                    if "heading" in ANCHOR_STYLES:
                        hs.add(norm_heading(m.group(1)))
                    if "slug" in ANCHOR_STYLES:
                        s = github_slug(m.group(1))
                        n = seen.get(s, 0)
                        seen[s] = n + 1
                        hs.add(s if n == 0 else f"{s}-{n}")   # a repeated heading gets -1, -2 ...
            self._headings[p] = hs
        return self._headings[p]

    def anchor_ok(self, p: Path, anchor: str) -> bool:
        a = norm_heading(anchor)
        hs = self.headings(p)
        return a in hs or ("slug" in ANCHOR_STYLES and github_slug(anchor) in hs)


def scanned(vault: Vault) -> list[Path]:
    out = []
    for p in vault.files:
        rel = p.relative_to(vault.root)
        if p.suffix.lower() != ".md" or (rel.parts and rel.parts[0] in SKIP_DIRS):
            continue
        out.append(p)
    return sorted(out)


def main() -> int:
    for s in (sys.stdout, sys.stderr):
        if hasattr(s, "reconfigure"):
            s.reconfigure(encoding="utf-8", errors="replace")
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--vault", default=str(Path(__file__).resolve().parent.parent),
                    help="vault root (default: parent of this script's folder)")
    args = ap.parse_args()
    root = Path(args.vault).resolve()
    if not root.is_dir():
        print(f"error: vault folder not found: {root}", file=sys.stderr)
        return 2
    vault = Vault(root)
    files = scanned(vault)
    broken, anchors = [], []
    inbound: dict[Path, set[Path]] = {}
    nlinks = 0

    for f in files:
        rel = f.relative_to(root).as_posix()
        text = f.read_text(encoding="utf-8", errors="replace")
        for n, line in strip_code(text):
            for m in WIKILINK_RE.finditer(line):
                inner = m.group(1)
                target = re.split(r"\\?\|", inner, maxsplit=1)[0]  # \| inside tables
                page, _, anchor = target.partition("#")
                nlinks += 1
                if not page.strip():
                    tp = f
                else:
                    tp = vault.resolve_wiki(page)
                    if tp is None:
                        broken.append(f"{rel}:{n}: [[{inner}]] -> no file '{page.strip()}'")
                        continue
                if tp != f:
                    inbound.setdefault(tp, set()).add(f)
                if CHECK_ANCHORS and anchor and not anchor.startswith("^"):
                    a = anchor.split("#")[-1]
                    if not vault.anchor_ok(tp, a):
                        anchors.append(f"{rel}:{n}: [[{inner}]] -> no heading '{a}' in {tp.relative_to(root).as_posix()}")
            for m in MDLINK_RE.finditer(line):
                url = m.group(1).strip("<>")
                if SCHEME_RE.match(url) or url.startswith("//"):
                    continue
                nlinks += 1
                path_part, _, anchor = url.partition("#")
                path_part = urllib.parse.unquote(path_part)
                if path_part:
                    tp = (f.parent / path_part).resolve() if not path_part.startswith("/") \
                        else (root / path_part.lstrip("/")).resolve()
                    if not tp.exists():
                        broken.append(f"{rel}:{n}: ({url}) -> no file")
                        continue
                    if tp.is_dir():
                        continue
                else:
                    tp = f
                if tp != f:
                    inbound.setdefault(tp, set()).add(f)
                if CHECK_ANCHORS and anchor and tp.suffix.lower() == ".md":
                    a = urllib.parse.unquote(anchor)
                    if not vault.anchor_ok(tp, a):
                        anchors.append(f"{rel}:{n}: ({url}) -> no heading '{a}' (valid spellings: {', '.join(ANCHOR_STYLES)}; "
                                       f"'heading' is the heading text, percent-encoded)")

    orphans = []
    for d in ORPHAN_DIRS:
        for p in sorted(Path(root, d).rglob("*.md")):
            if p.stem.lower() in ORPHAN_IGNORE:
                continue
            if not inbound.get(p):
                orphans.append(p.relative_to(root).as_posix())

    print(f"check_links: {len(files)} files scanned, {nlinks} links, {len(broken)} broken, "
          f"{len(anchors)} broken anchors, {len(orphans)} orphans")
    if broken:
        print(f"\n## Broken links ({len(broken)})")
        print("\n".join(f"- {b}" for b in broken))
    if anchors:
        print(f"\n## Broken anchors ({len(anchors)})")
        print("\n".join(f"- {b}" for b in anchors))
    if orphans:
        print(f"\n## Orphan pages, no inbound link ({len(orphans)}; informational, does not fail)")
        print("\n".join(f"- {o}" for o in orphans))
    return 1 if (broken or anchors) else 0


if __name__ == "__main__":
    sys.exit(main())
