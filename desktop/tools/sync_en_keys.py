#!/usr/bin/env python3
"""Keep src-tauri/locales/en.json in step with the UI strings the code uses, both ways.

usage: tools/sync_en_keys.py [--check]
  (no flag)  adds every key the code uses that en.json lacks, and drops every key nothing uses
  --check    changes nothing; exits 1 while a key is missing or unused (verify.sh runs this)

A key is the English text. The code names keys with:
  t("…") / t('…') / N_("…")              (src/, TypeScript; N_ marks a key that reaches t() later)
  tn("one", "other", n)                   (a counted string: keys "<other>.one" and "<other>.other",
                                           English from the call; other languages add .few, .many, …)
  Toast::ok("…") / Toast::error("…", "…") (Rust toasts: the webview translates title and detail)
  text.get("…") / text.fill("…", …)       (Rust's own text, core::locale::Text)
English values equal their keys, except a counted key's, which come from its tn() call.
Keeps "_meta" first and the rest sorted.
"""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
CATALOG = ROOT / "src-tauri" / "locales" / "en.json"

DOUBLE = r'"((?:[^"\\]|\\.)*)"'
SINGLE = r"'((?:[^'\\]|\\.)*)'"
TS_KEY = re.compile(rf"\b(?:t|N_)\(\s*(?:{DOUBLE}|{SINGLE})")
TS_COUNTED = re.compile(rf"\btn\(\s*{DOUBLE},\s*{DOUBLE}")
TESTS = re.compile(r"#\[cfg\(test\)\]\s*mod ")
RUST_KEY = re.compile(rf"\b(?:Toast::ok|Toast::error|text\.get|text\.fill)\(\s*{DOUBLE}(?:,\s*{DOUBLE})?")


def unquote(raw: str, quote: str) -> str:
    if quote == "'":
        raw = raw.replace("\\'", "'").replace('"', '\\"')
    return json.loads(f'"{raw}"')


def used_keys() -> dict[str, str]:
    """every key the code uses, with its English text"""
    keys: dict[str, str] = {}
    for path in (ROOT / "src").rglob("*.ts"):
        if path.name == "bindings.ts":
            continue
        text = path.read_text(encoding="utf-8")
        for double, single in TS_KEY.findall(text):
            key = unquote(double, '"') if double or not single else unquote(single, "'")
            keys[key] = key
        for one, other in TS_COUNTED.findall(text):
            one, other = unquote(one, '"'), unquote(other, '"')
            keys[f"{other}.one"] = one
            keys[f"{other}.other"] = other
    for path in (ROOT / "src-tauri" / "src").rglob("*.rs"):
        text = TESTS.split(path.read_text(encoding="utf-8"))[0]  # test fixtures are not UI text
        for found in RUST_KEY.findall(text):
            for raw in found:
                if raw:
                    key = unquote(raw, '"')
                    keys[key] = key
    return keys


def main() -> int:
    check = "--check" in sys.argv
    catalog = json.loads(CATALOG.read_text(encoding="utf-8"))
    meta = catalog.pop("_meta")
    used = used_keys()
    missing = sorted(k for k in used if k not in catalog)
    unused = sorted(k for k in catalog if k not in used)
    wrong = sorted(k for k in used if k in catalog and catalog[k] != used[k])
    for key in missing:
        print(f"missing: {key}")
    for key in unused:
        print(f"unused: {key}")
    for key in wrong:
        print(f"English differs from the code: {key}")
    if check:
        return 1 if missing or unused or wrong else 0
    if not (missing or unused or wrong):
        return 0
    for key in unused:
        del catalog[key]
    catalog.update({k: used[k] for k in [*missing, *wrong]})
    out = {"_meta": meta, **dict(sorted(catalog.items()))}
    CATALOG.write_text(json.dumps(out, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"added {len(missing)}, removed {len(unused)}, corrected {len(wrong)}")
    return 0


sys.exit(main())
