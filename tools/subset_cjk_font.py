"""Subset Noto Sans SC into the two TTFs the app ships (res/font/noto_sc_*.ttf).

This replaces the earlier "ask Google Fonts for chunks of <=780 chars" approach,
which needed five chained fallback families per weight because of the HTTP 414
URL limit. With fontTools available the subset can be built locally: one file per
weight, works on every API level, no fallback chain.

Source font: NotoSansSC[wght].ttf (variable, ~17 MB) from google/fonts. It is not
committed; point NOTO_SC_VF at it, or drop it into the toolchain temp dir.

    python tools/subset_cjk_font.py path/to/NotoSansSC-VF.ttf

The charset is GB2312 level-1 (3755 hanzi) plus ASCII, the currency signs the app
supports, and a small `MODERN_EXTRA` set of modern characters observed in real
books / UI that GB2312 level-1 lacks (e.g. 哔哩哔哩, 咖喱, 嗨, 嗲, 栀栀, 螺蛳粉,
馄饨, 馍, 鲲, 鳕, 啰, ー, 阈).  `--full` adds GB2312 level-2 as well (~+1 MB per
weight) if that trade-off is ever wanted.  Characters outside the bundled sets
fall back to the system font per glyph, the normal Android behaviour.
"""
import os
import sys

from fontTools import subset as fts
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

OUT_DIR = os.path.join(os.path.dirname(__file__), "..", "app",
                       "src", "main", "res", "font")
WEIGHTS = [(400, "noto_sc_regular.ttf"), (500, "noto_sc_medium.ttf")]
FULL = "--full" in sys.argv
EXTRA = "¥€£₩￥，。、；：？！“”‘’（）《》【】…—·～「」『』"
# 3.90: 30 glyphs outside GB2312 level-1 that are actually used by the bundled
# Japanese notes / Chinese merchant names / Changelog.  Adding them costs only
# ~10 KB per weight and keeps those runs in Noto Sans SC instead of mixing in
# the device's system CJK font.
MODERN_EXTRA = "ー呱哔啰喱嗨嗲怡杞枸栀榻橘淇睿笠茉莓蛳豚遛饨馄馍馨鮐鮨鲲鳕阈"


def gb2312_chars(full=False):
    """GB2312 hanzi. Level-1 (rows B0-D7, 3755 chars) covers ~99.7% of running
    text; --full adds level-2 (rare characters such as names and places)."""
    top = 0xF8 if full else 0xD8
    chars = []
    for hi in range(0xA1, top):
        for lo in range(0xA1, 0xFF):
            try:
                chars.append(bytes([hi, lo]).decode("gb2312"))
            except UnicodeDecodeError:
                pass
    return "".join(chars)


def charset(full=False):
    return "".join(chr(c) for c in range(0x20, 0x7F)) + gb2312_chars(full) + EXTRA + MODERN_EXTRA


def build(src, weight, out_name):
    font = TTFont(src)

    options = fts.Options()
    options.flavor = None
    options.unicodes = [ord(c) for c in charset(FULL)]
    options.hinting = False            # Android renders without TT hinting anyway
    options.desubroutinize = False
    options.notdef_outline = True
    options.recommended_glyphs = False
    # CJK needs no OpenType layout; dropping GSUB/GPOS/GDEF trims ~100 KB per weight.
    options.drop_tables += ["DSIG", "GSUB", "GPOS", "GDEF", "MATH", "BASE", "JSTF"]
    options.layout_features = []

    subsetter = fts.Subsetter(options=options)
    subsetter.populate(unicodes=options.unicodes)
    subsetter.subset(font)

    if "fvar" in font:
        font = instantiateVariableFont(font, {"wght": weight}, updateFontNames=True)
        for tag in ("fvar", "gvar", "STAT", "avar", "MVAR", "HVAR", "VVAR"):
            if tag in font:
                del font[tag]

    os.makedirs(OUT_DIR, exist_ok=True)
    path = os.path.join(OUT_DIR, out_name)
    font.save(path)
    return path, os.path.getsize(path), len(options.unicodes)


def main():
    if len(sys.argv) > 1:
        src = sys.argv[1]
    else:
        src = os.path.join(os.environ.get("TEMP", "/tmp"), "noto", "NotoSansSC-VF.ttf")
    if not os.path.exists(src):
        print("source font not found:", src)
        return 1

    print("charset: %d codepoints" % len(charset()))
    total = 0
    for weight, name in WEIGHTS:
        path, size, n = build(src, weight, name)
        total += size
        print("  wght %d -> %-20s %6.0f KB  (%d codepoints)"
              % (weight, name, size / 1024, n))
    print("total %.2f MB" % (total / 1024 / 1024))
    return 0


if __name__ == "__main__":
    sys.exit(main())
