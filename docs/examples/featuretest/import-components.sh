#!/usr/bin/env bash
# Import the wearOH feature-test tile pages and complications into an openHAB server.
#
# Usage:
#   OH_URL=http://openhab.local:8080 OH_TOKEN=<api token> ./import-components.sh [namespace]
#
# namespace defaults to wear:tile:featuretest (phone User Key "featuretest").
# Existing components with the same uid are replaced (PUT); new ones are created (POST).
# Needs curl and python3. The token needs admin rights (Settings → API Security).
set -euo pipefail

NS="${1:-wear:tile:featuretest}"
: "${OH_URL:?set OH_URL, e.g. http://openhab.local:8080}"
: "${OH_TOKEN:?set OH_TOKEN to an openHAB API token}"
DIR="$(cd "$(dirname "$0")" && pwd)"
BASE="${OH_URL%/}/rest/ui/components/${NS}"
AUTH="Authorization: Bearer ${OH_TOKEN}"

python3 - "$DIR/wear-tile-featuretest.json" <<'EOF' | while IFS=$'\t' read -r uid file; do
import json, sys, tempfile
for comp in json.load(open(sys.argv[1])):
    f = tempfile.NamedTemporaryFile("w", suffix=".json", delete=False)
    json.dump(comp, f)
    f.close()
    print(f"{comp['uid']}\t{f.name}")
EOF
    code=$(curl -s -o /dev/null -w '%{http_code}' -X PUT -H "$AUTH" -H 'Content-Type: application/json' \
        --data-binary @"$file" "$BASE/$uid")
    if [ "$code" = "404" ]; then
        code=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H "$AUTH" -H 'Content-Type: application/json' \
            --data-binary @"$file" "$BASE")
    fi
    rm -f "$file"
    echo "$uid: HTTP $code"
done
