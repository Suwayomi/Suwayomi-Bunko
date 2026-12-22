#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

frontend=true rust=true release=false
if [ "${1:-}" = "--only" ]; then
  case "${2:-}" in
    frontend) rust=false ;;
    rust) frontend=false ;;
    *) echo "usage: tools/verify.sh [--only frontend|rust] [--release [--glibc-max X.Y]]" >&2; exit 2 ;;
  esac
  shift 2
fi
if [ "${1:-}" = "--release" ]; then
  release=true
  shift
fi

step() { printf '\n== %s\n' "$*"; }

install() {
  step "frontend: install"
  local stamp=node_modules/.verify-lock-sha256 want
  want=$(sha256sum package-lock.json | cut -d' ' -f1)
  if [ -d node_modules ] && [ "$(cat "$stamp" 2>/dev/null)" = "$want" ]; then
    echo "node_modules matches package-lock.json"
  else
    npm ci
    echo "$want" > "$stamp"
  fi
}

if $frontend; then
  step "the dev preview is off (devtools/preview.sh off)"
  if [ -e src/dev-preview.ts ] || [ -e src/dev-preview.json ] || grep -n '// TEMP' src/main.ts; then
    echo "the dev preview is on: run devtools/preview.sh off" >&2
    exit 1
  fi
  install
  step "frontend: types and bundle"
  npm run build
  if grep -l "url(data:font" dist/assets/*.css; then echo "a font was inlined into the CSS bundle" >&2; exit 1; fi
  step "frontend: unit tests (tests/)"
  npm test
  step "frontend: CSS and DOM rules (tools/check_rules.py)"
  python3 tools/check_rules.py
  step "UI strings: en.json matches the code, both ways (tools/sync_en_keys.py)"
  python3 tools/sync_en_keys.py --check
  step "licenses list (tools/gen_licenses.py)"
  python3 tools/gen_licenses.py --check
  step "colour proofs (tools/proofs.py, needs sympy)"
  python3 tools/proofs.py
fi

if $rust; then
  step "backend: clippy"
  (cd src-tauri && cargo clippy --locked --all-targets -- -D warnings)
  step "backend: tests (includes the IPC bindings check)"
  (cd src-tauri && cargo test --locked --lib)
fi

if $release; then
  step "release binary"
  if $frontend; then
    npx tauri build --no-bundle --config '{"build":{"beforeBuildCommand":null}}' -- --locked
  else
    install
    npx tauri build --no-bundle -- --locked
  fi
  step "linked libraries and glibc floor"
  python3 tools/check_linux_binary.py src-tauri/target/release/bunko-desktop "$@"
fi
printf '\nall gates passed\n'
