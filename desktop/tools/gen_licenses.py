#!/usr/bin/env python3
"""Write src/assets/licenses.json and src/assets/license-texts.json: every Rust crate, npm package,
font and icon set the app ships, with its license and the full license texts, for the offline Licenses screen.

Rust: the normal (not build or dev) dependency graph of the app crate, for the Linux and the
Windows target together (`cargo metadata --locked`, which also downloads every crate's sources).
npm: package-lock.json's packages that are not dev-only, with the project link from their
package.json when node_modules has it. Fonts: FONTS below, with the OFL texts kept next to them; the icon set: ICON_SETS.

Texts are the LICENSE / COPYING / NOTICE / COPYRIGHT / UNLICENSE files each package ships. A package
that ships none must be named in VENDORED, with the texts taken from its repository into
tools/license-texts/; otherwise this script fails, so a new dependency can't slip in without its
text. Texts are stored once (license-texts.json) and referenced by index from licenses.json.

The Licenses screen (src/pages/about/licenses/) reads both files. `--check` fails when either is
stale; tools/verify.sh runs that.
"""
import json
import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "src" / "assets" / "licenses.json"
TEXTS_OUT = ROOT / "src" / "assets" / "license-texts.json"
TARGETS = ["x86_64-unknown-linux-gnu", "x86_64-pc-windows-msvc"]
LICENSE_FILE = re.compile(r"^(licen[cs]e|copying|notice|copyright|unlicense)([-_.].*)?$", re.IGNORECASE)
NOT_A_TEXT = (".spdx",)
VENDOR_DIR = ROOT / "tools" / "license-texts"

VENDORED: dict[str, list[str]] = {
    "Inflector": ["inflector-LICENSE.md"],
    "alloc-stdlib": ["rust-alloc-no-stdlib-LICENSE"],
    "dlopen2": ["dlopen2-LICENSE"],
    "dlopen2_derive": ["dlopen2-LICENSE"],
    "graphql-introspection-query": ["graphql-client-LICENSE-APACHE", "graphql-client-LICENSE-MIT"],
    "graphql_client": ["graphql-client-LICENSE-APACHE", "graphql-client-LICENSE-MIT"],
    "graphql_client_codegen": ["graphql-client-LICENSE-APACHE", "graphql-client-LICENSE-MIT"],
    "graphql_query_derive": ["graphql-client-LICENSE-APACHE", "graphql-client-LICENSE-MIT"],
    "libappindicator-sys": ["libappindicator-rs-LICENSE-APACHE", "libappindicator-rs-LICENSE-MIT"],
    "selectors": ["MPL-2.0.txt"],
    "specta": ["specta-LICENSE"],
    "specta-macros": ["specta-LICENSE"],
    "specta-serde": ["specta-LICENSE"],
    "specta-typescript": ["specta-LICENSE"],
    "specta-util": ["specta-LICENSE"],
    "tauri-specta-macros": ["tauri-specta-LICENSE"],
    "webview2-com": ["webview2-rs-LICENSE"],
    "webview2-com-macros": ["webview2-rs-LICENSE"],
    "webview2-com-sys": ["webview2-rs-LICENSE"],
    "@tauri-apps/plugin-dialog": ["plugins-workspace-LICENSE_APACHE-2.0", "plugins-workspace-LICENSE_MIT"],
}

FONTS = [
    {
        "name": "Inter",
        "version": "4.001",
        "license": "OFL-1.1",
        "url": "https://github.com/rsms/inter",
        "files": ["src/assets/fonts/OFL-Inter.txt"],
    },
    {
        "name": "Noto Sans CJK JP (Bunko Mark)",
        "version": "2.004",
        "license": "OFL-1.1",
        "url": "https://github.com/notofonts/noto-cjk",
        "files": ["src/assets/fonts/OFL-NotoSansCJK.txt"],
    },
]

ICON_SETS = [
    {
        "name": "Material Icons",
        "version": "0.14.15",
        "license": "Apache-2.0",
        "url": "https://github.com/marella/material-design-icons",
        "files": ["tools/license-texts/material-design-icons-LICENSE"],
    },
]


def normalize(text: str) -> str:
    lines = [line.rstrip() for line in text.replace("\r\n", "\n").replace("\r", "\n").split("\n")]
    return "\n".join(lines).strip("\n") + "\n"


def read(path: pathlib.Path) -> str:
    return normalize(path.read_text(encoding="utf-8", errors="replace"))


def license_files(name: str, folder: pathlib.Path) -> list[tuple[str, str]]:
    if name in VENDORED:
        return [(file, read(VENDOR_DIR / file)) for file in VENDORED[name]]
    if not folder.is_dir():
        raise SystemExit(f"{name}: {folder} is missing (run cargo fetch / npm ci first)")
    found = sorted(
        f for f in folder.iterdir() if f.is_file() and LICENSE_FILE.match(f.name) and not f.name.lower().endswith(NOT_A_TEXT)
    )
    if not found:
        raise SystemExit(f"{name} ships no license file: add its texts to tools/license-texts/ and VENDORED")
    return [(f.name, read(f)) for f in found]


def link(url: str | None) -> str | None:
    if not url:
        return None
    url = url.strip().removeprefix("git+").removesuffix(".git")
    if url.startswith("git://"):
        url = "https://" + url[len("git://"):]
    if url.startswith("github:"):
        url = "https://github.com/" + url[len("github:"):]
    return url if url.startswith(("https://", "http://")) else None


def rust() -> dict[str, dict]:
    found: dict[str, dict] = {}
    for target in TARGETS:
        meta = json.loads(
            subprocess.check_output(
                ["cargo", "metadata", "--format-version", "1", "--locked", "--filter-platform", target],
                cwd=ROOT / "src-tauri",
            )
        )
        packages = {p["id"]: p for p in meta["packages"]}
        nodes = {n["id"]: n for n in meta["resolve"]["nodes"]}
        root = meta["resolve"]["root"]
        seen, stack = {root}, [root]
        while stack:
            for dep in nodes[stack.pop()]["deps"]:
                if any(kind["kind"] is None for kind in dep["dep_kinds"]) and dep["pkg"] not in seen:
                    seen.add(dep["pkg"])
                    stack.append(dep["pkg"])
        for pkg_id in seen - {root}:
            p = packages[pkg_id]
            found[f"{p['name']}@{p['version']}"] = {
                "name": p["name"],
                "version": p["version"],
                "license": p.get("license") or ("See " + p["license_file"] if p.get("license_file") else "Unknown"),
                "url": link(p.get("repository")) or link(p.get("homepage")) or f"https://crates.io/crates/{p['name']}",
                "kind": "rust",
                "files": license_files(p["name"], pathlib.Path(p["manifest_path"]).parent),
            }
    return found


def npm() -> dict[str, dict]:
    lock = json.loads((ROOT / "package-lock.json").read_text(encoding="utf-8"))
    found: dict[str, dict] = {}
    for path, p in lock["packages"].items():
        if not path or p.get("dev"):
            continue
        name = path.rsplit("node_modules/", 1)[-1]
        manifest = ROOT / path / "package.json"
        info = json.loads(manifest.read_text(encoding="utf-8")) if manifest.exists() else {}
        repo = info.get("repository")
        repo = repo.get("url") if isinstance(repo, dict) else repo
        found[f"{name}@{p['version']}"] = {
            "name": name,
            "version": p["version"],
            "license": p.get("license") or info.get("license") or "Unknown",
            "url": link(info.get("homepage")) or link(repo) or f"https://www.npmjs.com/package/{name}",
            "kind": "npm",
            "files": license_files(name, ROOT / path),
        }
    return found


def assets(entries: list[dict], kind: str) -> dict[str, dict]:
    return {
        f"{f['name']}@{f['version']}": {
            **{k: v for k, v in f.items() if k != "files"},
            "kind": kind,
            "files": [(pathlib.Path(file).name, read(ROOT / file)) for file in f["files"]],
        }
        for f in entries
    }


def main() -> int:
    libraries = sorted({**rust(), **npm(), **assets(FONTS, "font"), **assets(ICON_SETS, "icons")}.values(), key=lambda l: (l["name"].lower(), l["version"]))
    texts: list[str] = []
    index: dict[str, int] = {}
    for library in libraries:
        files = []
        for name, text in library["files"]:
            if text not in index:
                index[text] = len(texts)
                texts.append(text)
            files.append({"name": name, "text": index[text]})
        library["files"] = files
    outputs = {
        OUT: json.dumps(libraries, ensure_ascii=False, indent=1) + "\n",
        TEXTS_OUT: json.dumps(texts, ensure_ascii=False, indent=0) + "\n",
    }
    if "--check" in sys.argv:
        stale = [path for path, text in outputs.items() if not path.exists() or path.read_text(encoding="utf-8") != text]
        for path in stale:
            print(f"{path.relative_to(ROOT)} is stale: run python3 tools/gen_licenses.py", file=sys.stderr)
        return 1 if stale else 0
    for path, text in outputs.items():
        path.write_text(text, encoding="utf-8")
    print(f"{len(libraries)} libraries, {len(texts)} distinct license texts")
    return 0


if __name__ == "__main__":
    sys.exit(main())
