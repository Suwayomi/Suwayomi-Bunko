#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=devtools/lib.sh
source "$(dirname "$0")/lib.sh"
[ -f "$PREVIEW_TS" ] || { echo "no src/dev-preview.ts: run devtools/preview.sh on" >&2; exit 1; }
python3 -I - "$PREVIEW_RUN" "${1:?usage: steps.sh <route> [params] [steps] [theme]}" "${2:-$NONE}" "${3:-[]}" "${4:-}" <<'PY'
import json, sys
path, route, params, steps, theme = sys.argv[1:6]
run = {"route": route, "params": json.loads(params), "theme": theme, "steps": json.loads(steps)}
open(path, "w").write(json.dumps(run, ensure_ascii=False) + "\n")
PY
