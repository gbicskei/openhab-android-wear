#!/usr/bin/env bash
#
# Build the release AABs and APKs locally with the version codes currently in gradle.properties.
#
# This script only builds. It never bumps version codes, commits, tags or pushes: that is done
# by the Release workflow when a PR labelled `release` is merged into develop (see
# docs/development/CI.md), so a local run cannot collide with it.
#
# Use it for local testing or a manual upload with scripts/upload-to-play.sh.
# To bump the codes locally anyway, run ./scripts/bump-version.sh (it checks Play for the
# highest uploaded code) and commit the change in a PR.
#
# Usage:
#   ./scripts/build-release.sh
#

set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
GRADLE_PROPS="$PROJECT_DIR/gradle.properties"
WATCH_AAB="$PROJECT_DIR/watch/build/outputs/bundle/release/watch-release.aab"
PHONE_AAB="$PROJECT_DIR/phone/build/outputs/bundle/release/phone-release.aab"

if [ "$#" -gt 0 ]; then
    echo "Unknown argument: $1" >&2
    echo "This script takes no arguments. It builds with the current gradle.properties codes." >&2
    echo "(--no-bump was removed: the script no longer bumps, commits, tags or pushes.)" >&2
    exit 1
fi

cd "$PROJECT_DIR"

WATCH_CODE=$(grep -oP '^appVersionCodeWatch=\K\d+' "$GRADLE_PROPS")
PHONE_CODE=$(grep -oP '^appVersionCodePhone=\K\d+' "$GRADLE_PROPS")
VERSION_NAME=$(grep -oP '^appVersionName=\K.+' "$GRADLE_PROPS")

if [ -z "$WATCH_CODE" ] || [ -z "$PHONE_CODE" ]; then
    echo "ERROR: Could not read versionCode from gradle.properties" >&2
    exit 1
fi

echo "Building release: $VERSION_NAME (watch=$WATCH_CODE, phone=$PHONE_CODE)"
echo ""

./gradlew :watch:bundleRelease :phone:bundleRelease

FAILED=false
for aab in "$WATCH_AAB" "$PHONE_AAB"; do
    if [ ! -f "$aab" ]; then
        echo "ERROR: AAB not found at $aab" >&2
        FAILED=true
    fi
done
if [ "$FAILED" = true ]; then
    exit 1
fi

echo ""
echo "===== BUILD COMPLETE ====="
echo "Version:  $VERSION_NAME"
echo "  watch:  versionCode=$WATCH_CODE"
echo "  phone:  versionCode=$PHONE_CODE"
echo ""
echo "Outputs:"
echo "  Watch AAB: $WATCH_AAB"
echo "  Phone AAB: $PHONE_AAB"
echo ""
echo "Nothing was bumped, committed, tagged or pushed."
echo "Releases normally go through a PR labelled 'release' (see docs/development/CI.md)."
echo "For a manual upload: ./scripts/upload-to-play.sh --track=<track> (codes must be new on Play)."
