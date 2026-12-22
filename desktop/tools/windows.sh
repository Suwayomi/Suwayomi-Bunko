#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

TARGET=x86_64-pc-windows-msvc
NSIS_VERSION=3.11
NSIS_SHA256=c7d27f780ddb6cffb4730138cd1591e841f4b7edb155856901cdf5f214394fa1
CACHE="${XDG_CACHE_HOME:-$HOME/.cache}/bunko-desktop-windows"
export PATH="$HOME/.cargo/bin:$PATH"

step() { printf '\n== %s\n' "$*"; }
need() { command -v "$1" >/dev/null || { echo "missing: $1 ($2)" >&2; exit 1; }; }

need cargo-xwin "cargo install --locked cargo-xwin"
need lld-link "the lld package"
grep -qx "$TARGET" <<<"$(rustup target list --installed)" || rustup target add "$TARGET"

nsis_setup() {
  need makensis "AUR package nsis"
  local root="$CACHE/nsis-$NSIS_VERSION"
  if [ ! -d "$root/Stubs" ]; then
    mkdir -p "$CACHE/dl"
    curl -fsSL -o "$CACHE/dl/nsis.zip" \
      "https://github.com/tauri-apps/binary-releases/releases/download/nsis-$NSIS_VERSION/nsis-$NSIS_VERSION.zip"
    echo "$NSIS_SHA256  $CACHE/dl/nsis.zip" | sha256sum -c -
    rm -rf "$CACHE/dl/x" && mkdir "$CACHE/dl/x"
    bsdtar -xf "$CACHE/dl/nsis.zip" -C "$CACHE/dl/x"
    mv "$CACHE/dl/x/nsis-$NSIS_VERSION" "$root"
  fi
  cp -n "$(dirname "$(command -v makensis)")"/../share/nsis/Stubs/*-amd64-unicode "$root/Stubs/" 2>/dev/null || true
  mkdir -p "$CACHE/bin"
  cat > "$CACHE/bin/makensis" <<EOF
#!/bin/sh
NSISDIR="$root" exec $(command -v makensis) "-XTarget x86-unicode" "\$@"
EOF
  chmod +x "$CACHE/bin/makensis"
  export PATH="$CACHE/bin:$PATH"
}

what="${1:-all}"
if [ "$what" = all ] || [ "$what" = check ]; then
  step "windows: clippy"
  (cd src-tauri && cargo xwin clippy --locked --target "$TARGET" --all-targets -- -D warnings)
fi
if [ "$what" = all ] || [ "$what" = test ]; then
  need wine "the wine package"
  step "windows: tests under Wine"
  (cd src-tauri && WINEDEBUG=-all cargo xwin test --locked --target "$TARGET" --lib)
fi
if [ "$what" = all ] || [ "$what" = build ]; then
  nsis_setup
  step "windows: release build and NSIS installer"
  npx tauri build --runner cargo-xwin --target "$TARGET" --bundles nsis -- --locked
  ls -l src-tauri/target/"$TARGET"/release/bundle/nsis/*.exe
fi
printf '\nwindows gates passed\n'
