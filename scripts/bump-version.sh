#!/usr/bin/env bash
#
# Bump appVersionCodeWatch / appVersionCodePhone in gradle.properties.
#
# The new codes are above the highest code seen in gradle.properties AND on Google Play
# (every bundle ever uploaded), so a local upload can never cause a "version code already
# used" failure. Same numbering as build-release.sh: watch = max+1, phone = max+2.
#
# Usage:
#   ./scripts/bump-version.sh              # bump in place
#   ./scripts/bump-version.sh --dry-run    # print the new codes only
#
# Environment:
#   PLAY_SERVICE_ACCOUNT_JSON   path to the service account key; when the file exists, Play is
#                               queried for the highest uploaded code (needs the Google API
#                               Python libraries, see PLAY_PYTHON)
#   PLAY_PYTHON                 python used for the Play query (default: python3)
#   GITHUB_OUTPUT               when set, watch/phone/version are appended to it
#
# Prints: watch=<code> phone=<code> version=<name>

set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
GRADLE_PROPS="$PROJECT_DIR/gradle.properties"
PACKAGE_NAME="org.openhab.habdroid.wear"
KEY_FILE="${PLAY_SERVICE_ACCOUNT_JSON:-}"
PYTHON="${PLAY_PYTHON:-python3}"

DRY_RUN=false
for arg in "$@"; do
    case "$arg" in
        --dry-run) DRY_RUN=true ;;
        *) echo "Unknown argument: $arg" >&2; exit 1 ;;
    esac
done

WATCH_CODE=$(grep -oP '^appVersionCodeWatch=\K\d+' "$GRADLE_PROPS")
PHONE_CODE=$(grep -oP '^appVersionCodePhone=\K\d+' "$GRADLE_PROPS")
VERSION_NAME=$(grep -oP '^appVersionName=\K.+' "$GRADLE_PROPS")

MAX_CODE=$((WATCH_CODE > PHONE_CODE ? WATCH_CODE : PHONE_CODE))

if [ -n "$KEY_FILE" ] && [ -f "$KEY_FILE" ]; then
    PLAY_MAX=$("$PYTHON" - "$KEY_FILE" "$PACKAGE_NAME" <<'PYEOF'
import sys
from google.oauth2.service_account import Credentials
from googleapiclient.discovery import build

credentials = Credentials.from_service_account_file(
    sys.argv[1], scopes=['https://www.googleapis.com/auth/androidpublisher'])
service = build('androidpublisher', 'v3', credentials=credentials, cache_discovery=False)
edits = service.edits()
package = sys.argv[2]
edit = edits.insert(packageName=package, body={}).execute()
try:
    bundles = edits.bundles().list(packageName=package, editId=edit['id']).execute()
    codes = [int(b['versionCode']) for b in bundles.get('bundles', [])]
    print(max(codes) if codes else 0)
finally:
    edits.delete(packageName=package, editId=edit['id']).execute()
PYEOF
    )
    echo "Highest version code on Play: $PLAY_MAX; in gradle.properties: $MAX_CODE" >&2
    if [ "$PLAY_MAX" -gt "$MAX_CODE" ]; then
        MAX_CODE=$PLAY_MAX
    fi
else
    echo "No Play key available; using gradle.properties only (max $MAX_CODE)" >&2
fi

NEW_WATCH=$((MAX_CODE + 1))
NEW_PHONE=$((MAX_CODE + 2))

if [ "$DRY_RUN" = false ]; then
    sed -i "s/^appVersionCodeWatch=.*/appVersionCodeWatch=$NEW_WATCH/" "$GRADLE_PROPS"
    sed -i "s/^appVersionCodePhone=.*/appVersionCodePhone=$NEW_PHONE/" "$GRADLE_PROPS"
fi

echo "watch=$NEW_WATCH phone=$NEW_PHONE version=$VERSION_NAME"
if [ -n "${GITHUB_OUTPUT:-}" ]; then
    {
        echo "watch=$NEW_WATCH"
        echo "phone=$NEW_PHONE"
        echo "version=$VERSION_NAME"
    } >> "$GITHUB_OUTPUT"
fi
