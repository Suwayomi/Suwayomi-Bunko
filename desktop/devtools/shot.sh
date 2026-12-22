#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=devtools/lib.sh
source "$(dirname "$0")/lib.sh"
need_scratch
NAME=${1:?usage: shot.sh <name> [wait]}
sleep "${2:-0}"
SOCK=$(sway_socket)
[ -n "$SOCK" ] || { echo "no headless sway: start it with devtools/run.sh" >&2; exit 1; }
ID=$(SWAYSOCK=$SOCK swaymsg -t get_tree | python3 -I -c "import json, sys
def find(n):
    if n.get('app_id') == 'bunko-desktop':
        return n
    for c in n.get('nodes', []) + n.get('floating_nodes', []):
        r = find(c)
        if r:
            return r
n = find(json.load(sys.stdin))
print(n.get('foreign_toplevel_identifier', '') if n else '')")
[ -n "$ID" ] || { echo "no bunko-desktop window in the headless sway" >&2; exit 1; }
mkdir -p "$S/shots"
XDG_RUNTIME_DIR="$S/rt" WAYLAND_DISPLAY=$(wayland_display) grim -T "$ID" "$S/shots/$NAME.png"
echo "$S/shots/$NAME.png"
