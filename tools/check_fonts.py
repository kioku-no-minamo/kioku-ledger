#!/usr/bin/env python3
"""CJK 字体覆盖体检 (3.90).

检查五语 UI 文案里实际会显示的 CJK 字符是否被对应语言的主字体覆盖；并检查
品牌 Mincho 子集只包了「記憶の水面」5 个字、About 确实只在 span 上用这个子集。

    python tools/check_fonts.py        # 退出码 0 = 通过，1 = 有缺口

背景：
- 中文 / 英文 / 拉丁界面主 CJK 是 Noto Sans SC 子集（GB2312 level-1 + 30 个
  MODERN_EXTRA）；日语界面主 CJK 是 Noto Sans JP。
- 3.90 起 API 29+ fallback 链是 Roboto → 主 CJK → 另一套 CJK。主字体缺字
  （例如中文界面里的日文汉字）仍由打包字体接住；本脚本要求 UI 文案在主字体
  内就有字形（除 About 的 Mincho 品牌语），避免主/副字体字形风格混用。
- Changelog / 硬编码字符串里中英日混在一个文件里，按 SC ∪ JP 联合覆盖检查。
- GB2312 level-1 之外的字靠 `MODERN_EXTRA`（来自真实账本 / UI）补齐；以后新
  文案或新数据出现缺失字时，这个脚本会提醒把它补进子集，而不是悄悄掉回 ROM。
"""
import re
import sys
from pathlib import Path

from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app" / "src" / "main" / "java" / "com" / "kiokunominamo" / "ledger"
FONTS = ROOT / "app" / "src" / "main" / "res" / "font"

PAIR = re.compile(r'"([^"\\]+)"\s+to\s+"((?:[^"\\]|\\.)*)"')
LITERAL = re.compile(r'"((?:\\.|[^"\\])*)"')
CJK_MIN = 0x2E80


def unescape(raw: str) -> str:
    raw = raw.replace('\\"', '"').replace('\\n', '\n').replace('\\\\', '\\')
    raw = re.sub(r"\\u([0-9a-fA-F]{4})", lambda m: chr(int(m.group(1), 16)), raw)
    return raw


def pairs(text: str):
    return [(unescape(k), unescape(v)) for k, v in PAIR.findall(text)]


def literals(text: str):
    out = []
    for line in text.splitlines():
        s = line.strip()
        if s.startswith("//") or s.startswith("*") or s.startswith("/*"):
            continue
        out.extend(unescape(v) for v in LITERAL.findall(line))
    return out


def cmap(*names):
    out = set()
    for name in names:
        out.update(TTFont(FONTS / name).getBestCmap())
    return out


def cjk(s: str):
    # BOM / zero-width formatting characters are not rendered glyphs.
    return {c for c in s if ord(c) >= CJK_MIN and c not in "\ufeff\u200b\u200c\u200d"}


def main() -> int:
    l_text = (SRC / "L.kt").read_text(encoding="utf-8")
    i_eng = l_text.index("private val eng =")
    i_acc = l_text.index("private val engAccounts")
    zh_pairs = pairs(l_text[l_text.index("private val zh ="):i_eng])
    en_pairs = pairs(l_text[i_eng:i_acc])
    ja_pairs = pairs((SRC / "LJp.kt").read_text(encoding="utf-8"))
    es_pairs = pairs((SRC / "LEspanol.kt").read_text(encoding="utf-8"))
    la_pairs = pairs((SRC / "LLa.kt").read_text(encoding="utf-8"))

    app_info = (SRC / "AppInfo.kt").read_text(encoding="utf-8")
    m = re.search(r'const val BRAND_JP\s*=\s*"([^"]+)"', app_info)
    brand = unescape(m.group(1)) if m else ""
    if not brand:
        print("FAIL  AppInfo.BRAND_JP not found")
        return 1

    roboto = cmap("roboto_regular.ttf", "roboto_medium.ttf", "roboto_bold.ttf")
    sc = cmap("noto_sc_regular.ttf", "noto_sc_medium.ttf")
    jp = cmap("noto_jp_regular.otf", "noto_jp_medium.otf")
    mincho = cmap("kioku_mincho.ttf")
    chain_zh = roboto | sc | jp
    chain_ja = roboto | jp | sc

    problems = []

    def check_primary(label, table, font, skip_brand_key=True):
        miss = {}
        for key, value in table:
            if skip_brand_key and key == "about_credit":
                value = value.replace(brand, "")  # 这段由 Mincho 子集负责
            for c in cjk(value):
                if ord(c) not in font:
                    miss.setdefault(c, key)
        print(f"primary {label:12s} cjk={len(set().union(*[cjk(v) for _, v in table])):4d} missing={len(miss)}"
              + (f" -> {''.join(sorted(miss))}" if miss else ""))
        for c, key in list(miss.items())[:10]:
            problems.append(f"{label} 主字体缺 {c} (U+{ord(c):04X})，来自 key `{key}`")
        return miss

    check_primary("zh", zh_pairs, sc)
    check_primary("en", en_pairs, sc)
    check_primary("ja", ja_pairs, jp)
    check_primary("es", es_pairs, sc)
    check_primary("la", la_pairs, sc)

    # Changelog / 其它源码字符串：中英日混排，按打包 fallback 链(SC+JP)检查。
    changelog = literals((SRC / "Changelog.kt").read_text(encoding="utf-8"))
    others = []
    for path in sorted(SRC.glob("*.kt")):
        if path.name in ("L.kt", "LJp.kt", "LLa.kt", "LEspanol.kt", "Changelog.kt"):
            continue
        others.extend(literals(path.read_text(encoding="utf-8")))
    for label, vals in (("Changelog", changelog), ("hardcoded", others)):
        chars = set().union(*[cjk(v) for v in vals]) if vals else set()
        miss = sorted(c for c in chars if ord(c) not in (sc | jp))
        print(f"fallback {label:11s} cjk={len(chars):4d} missing={len(miss)}"
              + (f" -> {''.join(miss)}" if miss else ""))
        for c in miss[:10]:
            problems.append(f"{label} fallback 链缺 {c} (U+{ord(c):04X})")

    # 拉丁前缀 + BRAND_JP：确认品牌语在 Mincho 子集中，并且 About 真的用它。
    for key in ("about_credit",):
        for label, table in (("zh", zh_pairs), ("en", en_pairs), ("ja", ja_pairs)):
            value = next((v for k, v in table if k == key), "")
            if brand not in value:
                problems.append(f"{label}.{key} 不含品牌语 {brand!r}")
    settings = (SRC / "SettingsView.kt").read_text(encoding="utf-8")
    if "styledSubstring(" not in settings or "AppInfo.BRAND_JP" not in settings or "Font.mincho(ctx)" not in settings:
        problems.append("SettingsView 未通过 styledSubstring(AppInfo.BRAND_JP, Font.mincho(ctx)) 渲染品牌语")

    mincho_size = (FONTS / "kioku_mincho.ttf").stat().st_size
    extra_cmap = set(mincho) - {ord(c) for c in brand}
    print(f"Mincho     chars={len(mincho)} expected={len(brand)} size={mincho_size} bytes"
          + (f" extra_cmap={sorted(extra_cmap)}" if extra_cmap else ""))
    if mincho_size > 16 * 1024:
        problems.append(f"Mincho 子集过大 ({mincho_size} bytes)；应只含品牌 5 字")
    if extra_cmap:
        problems.append(f"Mincho cmap 含品牌语之外的字: {sorted(extra_cmap)}")
    for c in brand:
        if ord(c) not in mincho:
            problems.append(f"Mincho 子集缺 {c} (U+{ord(c):04X})")

    if problems:
        print("\nFONT CHECK FAILED:")
        for p in problems:
            print("  -", p)
        return 1
    print("\nCJK font coverage OK: primary tables complete, fallback covers Changelog/UI, Mincho covers brand only.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
