# shellcheck shell=bash disable=SC2034
REPO=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
NONE='{}'
PREVIEW_TS="$REPO/src/dev-preview.ts"
PREVIEW_RUN="$REPO/src/dev-preview.json"
PREVIEW_LINE='import "./dev-preview"; // TEMP'

need_scratch() { S=${BUNKO_SCRATCH:?set BUNKO_SCRATCH to a scratch dir}; }
sway_socket() { ls "$S"/rt/sway-ipc.*.sock 2>/dev/null | head -1; }
wayland_display() { basename "$(ls "$S"/rt/wayland-[0-9] | head -1)"; }
