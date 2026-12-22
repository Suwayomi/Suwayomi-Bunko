#!/usr/bin/env python3
"""Check a built Bunko desktop binary against what the Linux packages promise.

usage: check_linux_binary.py [binary | AppDir] [--glibc-max 2.35]

- every shared library the binary links (DT_NEEDED) must be listed in LIBS below, so a new
  native dependency cannot slip into a release unnoticed;
- every library listed as "declared" must be named in tauri.conf.json's deb and rpm depends
  (or be one Tauri adds itself), so the packages pull in what the binary loads;
- with --glibc-max, the newest glibc symbol version needed must not exceed it (the binary
  only runs on distributions with at least that glibc). Given an AppDir (an extracted
  AppImage, `Bunko.AppImage --appimage-extract`), every ELF file in it counts, since the
  bundled libraries load with the binary: one of them can need a newer glibc than it does;
- every library must resolve and every symbol bind (`ldd -r`), so on a target system the
  check also reports what is missing there.

Needs readelf and objdump (binutils) and ldd. Exits non-zero on any failure.
"""
import json
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CONF = ROOT / "src-tauri" / "tauri.conf.json"

LIBS = {
    "ld-linux-x86-64.so.2": "base",
    "libc.so.6": "base",
    "libm.so.6": "base",
    "libgcc_s.so.1": "base",
    "libwebkit2gtk-4.1.so.0": "tauri",
    "libgtk-3.so.0": "tauri",
    "libjavascriptcoregtk-4.1.so.0": "via libwebkit2gtk-4.1.so.0",
    "libsoup-3.0.so.0": "via libwebkit2gtk-4.1.so.0",
    "libgdk-3.so.0": "via libgtk-3.so.0",
    "libgdk_pixbuf-2.0.so.0": "via libgtk-3.so.0",
    "libcairo.so.2": "via libgtk-3.so.0",
    "libgio-2.0.so.0": "via libgtk-3.so.0",
    "libglib-2.0.so.0": "via libgtk-3.so.0",
    "libgobject-2.0.so.0": "via libgtk-3.so.0",
    "libdbus-1.so.3": "via libgtk-3.so.0",
    "libwayland-client.so.0": "via libgtk-3.so.0",
}


def run(*cmd: str) -> str:
    return subprocess.run(cmd, check=True, capture_output=True, text=True).stdout


def version(v: str) -> tuple[int, ...]:
    return tuple(int(x) for x in v.split("."))


def is_elf(path: Path) -> bool:
    try:
        with path.open("rb") as f:
            return f.read(4) == b"\x7fELF"
    except OSError:
        return False


def glibc_needed(path: Path) -> tuple[int, ...]:
    out = subprocess.run(["objdump", "-T", str(path)], capture_output=True, text=True).stdout
    return max((version(v) for v in re.findall(r"GLIBC_([0-9.]+)", out)), default=(0,))


def main() -> int:
    args = sys.argv[1:]
    glibc_max = None
    if "--glibc-max" in args:
        i = args.index("--glibc-max")
        glibc_max = args[i + 1]
        del args[i : i + 2]
    target = Path(args[0]) if args else ROOT / "src-tauri" / "target" / "release" / "bunko"
    appdir = target.is_dir()
    binary = target / "usr" / "bin" / "bunko-desktop" if appdir else target
    elves = sorted(p for p in target.rglob("*") if p.is_file() and not p.is_symlink() and is_elf(p)) if appdir else [binary]

    needed = re.findall(r"\(NEEDED\)\s+Shared library: \[([^\]]+)\]", run("readelf", "-d", str(binary)))
    linux = json.loads(CONF.read_text())["bundle"].get("linux", {})
    deb = set(linux.get("deb", {}).get("depends", []))
    rpm = set(linux.get("rpm", {}).get("depends", []))

    errors = [f"{lib}: linked but not in LIBS (new native dependency?)" for lib in needed if lib not in LIBS]
    for lib in needed:
        how = LIBS.get(lib)
        if isinstance(how, tuple):
            if how[0] not in deb:
                errors.append(f"{lib}: deb depends lacks '{how[0]}'")
            if how[1] not in rpm:
                errors.append(f"{lib}: rpm depends lacks '{how[1]}'")
        elif isinstance(how, str) and how.startswith("via ") and how[4:] not in needed:
            errors.append(f"{lib}: provided via {how[4:]}, which the binary no longer links")

    needs = {elf: glibc_needed(elf) for elf in elves}
    glibc = max(needs.values(), default=(0,))
    floor = ".".join(map(str, glibc))
    if glibc_max and glibc > version(glibc_max):
        over = [str(elf.relative_to(target) if appdir else elf) for elf, v in needs.items() if v > version(glibc_max)]
        errors.append(
            f"needs glibc {floor}, above the supported floor {glibc_max}: {', '.join(over)}"
            " (build on a base whose glibc is at most the floor)"
        )

    env = dict(os.environ)
    if appdir:
        env["LD_LIBRARY_PATH"] = ":".join(str(target / d) for d in ("usr/lib", "usr/lib/x86_64-linux-gnu"))
    linked = subprocess.run(["ldd", "-r", str(binary)], capture_output=True, text=True, env=env)
    unresolved = [l.strip() for l in (linked.stdout + linked.stderr).splitlines() if "not found" in l or "undefined symbol" in l]
    errors += [f"does not load here: {l}" for l in unresolved[:10]]
    if len(unresolved) > 10:
        errors.append(f"... and {len(unresolved) - 10} more unresolved")

    scope = f", {len(elves)} ELF files" if appdir else ""
    print(f"{target}: {len(needed)} libraries{scope}, glibc >= {floor}")
    for e in errors:
        print(f"  FAIL {e}")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
