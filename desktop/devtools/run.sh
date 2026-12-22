#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=devtools/lib.sh
source "$(dirname "$0")/lib.sh"
need_scratch
PROFILE=${BUNKO_PROFILE:-$S/iso}
mkdir -p "$S/rt" "$S/shots" "$PROFILE"/{data,config,cache,state}
chmod 700 "$S/rt"

alive() { [ -f "$S/$1.pid" ] && kill -0 "$(cat "$S/$1.pid")" 2>/dev/null; }

stop() {
  for p in app sway; do
    if alive "$p"; then kill -- "-$(cat "$S/$p.pid")" 2>/dev/null || true; fi
    rm -f "$S/$p.pid"
  done
}

sway_up() {
  alive sway && return
  rm -f "$S"/rt/wayland-* "$S"/rt/sway-ipc.*
  WLR_BACKENDS=headless WLR_RENDERER=pixman XDG_RUNTIME_DIR="$S/rt" \
    setsid sway -c "$REPO/devtools/sway.conf" >"$S/sway.log" 2>&1 < /dev/null &
  echo $! > "$S/sway.pid"
  for _ in $(seq 50); do
    [ -n "$(sway_socket)" ] && return
    sleep 0.1
  done
  echo "sway did not start; see $S/sway.log" >&2
  exit 1
}

case "${1:-start}" in
  stop) stop ;;
  sway) sway_up; echo "WAYLAND_DISPLAY=$(wayland_display) XDG_RUNTIME_DIR=$S/rt" ;;
  start)
    sway_up
    alive app && { echo "app already running (pid $(cat "$S/app.pid"))"; exit 0; }
    cd "$REPO"
    setsid dbus-run-session -- env -u SWAYSOCK -u DISPLAY \
      XDG_RUNTIME_DIR="$S/rt" WAYLAND_DISPLAY="$(wayland_display)" GDK_BACKEND=wayland \
      XDG_DATA_HOME="$PROFILE/data" XDG_CONFIG_HOME="$PROFILE/config" \
      XDG_CACHE_HOME="$PROFILE/cache" XDG_STATE_HOME="$PROFILE/state" \
      BROWSER="$REPO/devtools/browser.sh" BUNKO_SCRATCH="$S" \
      RUST_LOG="${RUST_LOG:-bunko_lib=debug,bunko_desktop=info}" \
      ${BUNKO_BIN:-npx tauri dev} >"$S/app.log" 2>&1 < /dev/null &
    echo $! > "$S/app.pid"
    echo "app starting (pid $!, log $S/app.log)"
    ;;
  *) echo "usage: run.sh [start|stop|sway]" >&2; exit 2 ;;
esac
