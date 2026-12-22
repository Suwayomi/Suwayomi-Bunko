#!/usr/bin/env python3
"""Rebuild src/assets/fonts/bunko-mark-{400,700}.woff2: the 文 brand glyph alone.

Bunko's mark is one CJK character. On a system without a CJK font it was a missing-glyph
box, so these two faces (Noto Sans CJK JP Regular and Bold, SIL OFL 1.1) carry just that
glyph, about 1 KB each. Needs fontTools with brotli and the Noto CJK collections
(Arch: noto-fonts-cjk; Debian: fonts-noto-cjk).

usage: tools/make_mark_font.py [/usr/share/fonts/noto-cjk]
"""
import sys
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTCollection

MARK = "文"
JP = 0  # the JP face in each NotoSansCJK-*.ttc
FAMILY = "Bunko Mark"

source = Path(sys.argv[1] if len(sys.argv) > 1 else "/usr/share/fonts/noto-cjk")
out = Path(__file__).resolve().parent.parent / "src/assets/fonts"

for weight, style in ((400, "Regular"), (700, "Bold")):
    font = TTCollection(source / f"NotoSansCJK-{style}.ttc").fonts[JP]
    options = subset.Options()
    options.flavor = "woff2"
    options.layout_features = []
    options.name_IDs = [0, 1, 2, 3, 4, 5, 6, 13, 14]
    subsetter = subset.Subsetter(options)
    subsetter.populate(text=MARK)
    subsetter.subset(font)
    names = font["name"]
    for rec in names.names:
        if rec.nameID in (1, 16):
            rec.string = FAMILY
        elif rec.nameID == 4:
            rec.string = f"{FAMILY} {style}"
        elif rec.nameID == 6:
            rec.string = f"BunkoMark-{style}"
    dest = out / f"bunko-mark-{weight}.woff2"
    font.flavor = "woff2"
    font.save(dest)
    assert ord(MARK) in font.getBestCmap(), dest
    print(f"{dest.relative_to(out.parent.parent.parent)}: {dest.stat().st_size} bytes")
