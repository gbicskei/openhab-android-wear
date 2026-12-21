#!/usr/bin/env bash
#
# Validate the Play release notes in gradle.properties for a release.
#
# Fails when releaseNotes is empty, longer than 500 characters (Play limit), or identical to
# the notes in a reference revision (so the previous release's notes cannot be reused).
#
# Usage:
#   ./scripts/check-release-notes.sh <ref>    # compare with gradle.properties at <ref>
#   ./scripts/check-release-notes.sh          # compare with the newest tag, if any
#
# <ref> is a base branch for a PR check (e.g. origin/develop) or the last release tag.

set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$PROJECT_DIR"

REF="${1:-}"
if [ -z "$REF" ]; then
    REF=$(git describe --tags --abbrev=0 2>/dev/null || true)
fi

python3 - "$REF" <<'PYEOF'
import re
import subprocess
import sys

ref = sys.argv[1]


def notes(text):
    # gradle.properties supports backslash line continuations
    text = re.sub(r'\\\n\s*', '', text)
    for line in text.splitlines():
        if line.startswith('releaseNotes='):
            return line.split('=', 1)[1].strip()
    return ''


current = notes(open('gradle.properties').read())
errors = []
if not current:
    errors.append('releaseNotes is missing or empty in gradle.properties')
if len(current) > 500:
    errors.append(f'releaseNotes is {len(current)} characters; Google Play allows 500')

previous = None
if ref:
    result = subprocess.run(['git', 'show', f'{ref}:gradle.properties'],
                            capture_output=True, text=True)
    if result.returncode == 0:
        previous = notes(result.stdout)
    else:
        print(f'Note: no gradle.properties at {ref}; skipping the "changed" check')
else:
    print('Note: no reference revision or tag found; skipping the "changed" check')

if previous is not None and current and current == previous:
    errors.append(f'releaseNotes is unchanged since {ref}: update it for this release')

if errors:
    for e in errors:
        print(f'ERROR: {e}')
    sys.exit(1)
print(f'Release notes OK ({len(current)} characters)')
PYEOF
