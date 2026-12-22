#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=devtools/lib.sh
source "$(dirname "$0")/lib.sh"
case "${1:-}" in
  on)
    cp "$REPO/devtools/dev-preview.ts" "$PREVIEW_TS"
    [ -f "$PREVIEW_RUN" ] || cp "$REPO/devtools/dev-preview.json" "$PREVIEW_RUN"
    grep -qxF "$PREVIEW_LINE" "$REPO/src/main.ts" || printf '%s\n' "$PREVIEW_LINE" >> "$REPO/src/main.ts"
    ;;
  off)
    rm -f "$PREVIEW_TS" "$PREVIEW_RUN"
    python3 -I - "$REPO/src/main.ts" "$PREVIEW_LINE" <<'PY'
import sys
path, line = sys.argv[1:3]
text = open(path).read().splitlines(keepends=True)
open(path, "w").write("".join(l for l in text if l.rstrip("\n") != line))
PY
    ;;
  *) echo "usage: preview.sh on|off" >&2; exit 2 ;;
esac
