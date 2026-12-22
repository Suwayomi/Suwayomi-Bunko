#!/usr/bin/env python3
"""Hold the frontend to the rules a pattern can check; tools/verify.sh runs this.

CSS (src/**/*.css, comments ignored):
  - no color-mix() or brightness(): colours are tokens from core/theme.rs
  - z-index is var(--layer-*), or 1 / -1 for order inside one component
  - hidden elements are hidden by theme.css's one `[hidden]` rule: no other rule styles `[hidden]`,
    and there is no `.hidden` class
  - no `[style*=...]` selector: a state the CSS reads is a class
TS (src/**/*.ts, comments ignored):
  - no innerHTML, outerHTML or insertAdjacentHTML: the DOM is built with el()
  - no "hidden" class toggled: the `hidden` attribute hides
  - no color-mix() or brightness() in an inline style
  - no console.*: a failure shows in the UI, and Rust's interactors log it to the log file
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "src"
HIDDEN_HOME = SRC / "styles" / "theme.css"

BLOCK_COMMENT = re.compile(r"/\*.*?\*/", re.S)
LINE_COMMENT = re.compile(r"(?<![:\"'`\\])//.*")
COLOUR_MATHS = re.compile(r"\b(color-mix|brightness)\(")
Z_INDEX = re.compile(r"z-index\s*:\s*([^;}]+)")
Z_ALLOWED = re.compile(r"^(var\(--layer-[a-z-]+\)|-?1)$")
RULE = re.compile(r"([^{}]+)\{([^{}]*)\}")
HIDDEN_CLASS = re.compile(r"\.hidden\b")
ENDS_HIDDEN = re.compile(r"\[hidden\]\s*$")
STYLE_ATTR = re.compile(r"\[style\s*[*^$~|]?=")
RAW_HTML = re.compile(r"\.(innerHTML|outerHTML)\s*[+]?=|\binsertAdjacentHTML\s*\(")
HIDDEN_TOGGLE = re.compile(r"classList\.(add|remove|toggle)\(\s*[\"']hidden[\"']")
CONSOLE = re.compile(r"\bconsole\.\w+\s*\(")


def blank(match: re.Match) -> str:
    return re.sub(r"[^\n]", " ", match.group(0))


def line_of(text: str, at: int) -> int:
    return text.count("\n", 0, at) + 1


def check_css(path: pathlib.Path, problems: list[str]) -> None:
    text = BLOCK_COMMENT.sub(blank, path.read_text(encoding="utf-8"))
    where = lambda at: f"{path.relative_to(ROOT)}:{line_of(text, at)}"
    for m in COLOUR_MATHS.finditer(text):
        problems.append(f"{where(m.start())}: {m.group(1)}() makes a colour; add a token in core/theme.rs")
    for m in Z_INDEX.finditer(text):
        value = m.group(1).strip()
        if not Z_ALLOWED.match(value):
            problems.append(f"{where(m.start())}: z-index {value}; use var(--layer-*) (or 1 / -1 inside one component)")
    for m in RULE.finditer(text):
        at = m.start(1) + len(m.group(1)) - len(m.group(1).lstrip())
        for selector in m.group(1).split(","):
            selector = selector.strip()
            if not selector or selector.startswith("@"):
                continue
            if HIDDEN_CLASS.search(selector):
                problems.append(f"{where(at)}: `{selector}`: hide with the hidden attribute, not a class")
            if ENDS_HIDDEN.search(selector) and not (path == HIDDEN_HOME and selector == "[hidden]"):
                problems.append(f"{where(at)}: `{selector}`: theme.css's one [hidden] rule hides everything")
            if STYLE_ATTR.search(selector):
                problems.append(f"{where(at)}: `{selector}`: match a class, not the style attribute")


def check_ts(path: pathlib.Path, problems: list[str]) -> None:
    text = LINE_COMMENT.sub(blank, BLOCK_COMMENT.sub(blank, path.read_text(encoding="utf-8")))
    where = lambda at: f"{path.relative_to(ROOT)}:{line_of(text, at)}"
    for m in RAW_HTML.finditer(text):
        problems.append(f"{where(m.start())}: raw HTML; build the DOM with el()")
    for m in HIDDEN_TOGGLE.finditer(text):
        problems.append(f"{where(m.start())}: a `hidden` class; set the hidden attribute")
    for m in COLOUR_MATHS.finditer(text):
        problems.append(f"{where(m.start())}: {m.group(1)}() makes a colour; add a token in core/theme.rs")
    if path.name != "dev-preview.ts":
        for m in CONSOLE.finditer(text):
            problems.append(f"{where(m.start())}: console output; show the failure in the UI (Rust logs it)")


def main() -> int:
    problems: list[str] = []
    for path in sorted(SRC.rglob("*.css")):
        check_css(path, problems)
    for path in sorted(SRC.rglob("*.ts")):
        check_ts(path, problems)
    if not re.search(r"^\[hidden\]\s*\{\s*display:\s*none\s*!important", HIDDEN_HOME.read_text(encoding="utf-8"), re.M):
        problems.append(f"{HIDDEN_HOME.relative_to(ROOT)}: the `[hidden] {{ display: none !important }}` rule is missing")
    for line in problems:
        print(line, file=sys.stderr)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
