"""Build the tiny Mincho subset used for the About credit "記憶の水面".

Source font: NotoSerifJP[wght].ttf (variable, ~13.6 MB) from google/fonts.
It is not committed; point the script at it, or drop it into the toolchain temp
dir (%TEMP%/noto/NotoSerifJP[wght].ttf on Windows, /tmp/noto on Linux):

    python tools/subset_minamo_mincho.py path/to/NotoSerifJP[wght].ttf

Only the five characters in AppInfo.BRAND_JP (記 / 憶 / の / 水 / 面) are
bundled.  The variable font is instantiated at weight 500 (Medium) and the
subset is renamed "Minamo Mincho" so the modified font does not reuse the
upstream family name.  Output: app/src/main/res/font/minamo_mincho.ttf (~4 KB).

Noto Serif JP is Copyright 2012 Google Inc. / (c) 2017-2024 Adobe, licensed
under the SIL Open Font License 1.1 (see licenses/OFL-1.1.txt and
THIRD_PARTY_NOTICES.md).
"""
import os
import re
import sys
from pathlib import Path

from fontTools import subset as fts
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

ROOT = Path(__file__).resolve().parent.parent
APP_INFO = ROOT / "app" / "src" / "main" / "java" / "com" / "kiokunominamo" / "ledger" / "AppInfo.kt"
OUT = ROOT / "app" / "src" / "main" / "res" / "font" / "minamo_mincho.ttf"


def brand_chars():
    text = APP_INFO.read_text(encoding="utf-8")
    m = re.search(r'const val BRAND_JP\s*=\s*"([^"]+)"', text)
    if not m:
        raise SystemExit("BRAND_JP not found in AppInfo.kt")
    return m.group(1)


def main():
    if len(sys.argv) > 1:
        src = sys.argv[1]
    else:
        src = os.path.join(os.environ.get("TEMP", "/tmp"), "noto", "NotoSerifJP[wght].ttf")
    if not os.path.exists(src):
        print("source font not found:", src)
        return 1

    chars = brand_chars()
    unicodes = [ord(c) for c in chars]
    font = TTFont(src)
    options = fts.Options()
    options.flavor = None
    options.unicodes = unicodes
    options.hinting = False
    options.desubroutinize = False
    options.notdef_outline = True
    options.recommended_glyphs = False
    options.drop_tables += ["DSIG", "GSUB", "GPOS", "GDEF", "MATH", "BASE", "JSTF"]
    options.layout_features = []

    subsetter = fts.Subsetter(options=options)
    subsetter.populate(unicodes=unicodes)
    subsetter.subset(font)

    font = instantiateVariableFont(font, {"wght": 500}, updateFontNames=True)
    for tag in ("fvar", "gvar", "STAT", "avar", "MVAR", "HVAR", "VVAR"):
        if tag in font:
            del font[tag]

    # Rename the modified subset (OFL: do not reuse the upstream name for a
    # modified font).  Keep the upstream copyright / trademark / license names.
    names = {
        1: "Minamo Mincho",
        2: "Medium",
        3: "MinamoMincho-Medium",
        4: "Minamo Mincho Medium",
        5: "Version 2.003 (Noto Serif JP Medium subset)",
        6: "MinamoMincho-Medium",
        16: "Minamo Mincho",
        17: "Medium",
    }
    for nid, value in names.items():
        font["name"].setName(value, nid, 3, 1, 0x409)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    font.save(OUT)
    check = TTFont(OUT)
    cmap = check.getBestCmap()
    print("charset:", chars, "(%d codepoints)" % len(unicodes))
    print("output:", OUT)
    print("size: %d bytes" % OUT.stat().st_size)
    print("cmap:", " ".join("%s(U+%04X)" % (chr(k), k) for k in sorted(cmap)))
    print("glyphs:", ", ".join(check.getGlyphOrder()))
    missing = [c for c in chars if ord(c) not in cmap]
    if missing:
        print("MISSING:", "".join(missing))
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
