#!/usr/bin/env python3
"""Generate compact per-character reading tables for dimension search.

Inputs (cached in tools/data/, not committed):
  - Kanjidic2 (EDRDG): https://www.edrdg.org/kanjidic/kanjidic2.xml.gz
  - pinyin-data kMandarin_8105 / kHanyuPinyin:
      https://github.com/mozillazg/pinyin-data (MIT)
  - jieba dict.txt (single-character frequency):
      https://github.com/fxsjy/jieba (MIT)

Outputs (committed, flat in app/src/main/assets/ — aapt2 on Windows turns
subdirectories in -A into backslash-separated zip entries that AssetManager
cannot open):
  dim_zh.tsv   Hanzi <TAB> commonness-rank <TAB> canonical pinyin readings (comma separated)
  dim_ja.tsv   Kanji <TAB> commonness-rank <TAB> canonical romaji readings (comma separated)

The runtime matcher (SearchCore.kt) mirrors the normalization rules here.
Only per-character readings are stored; Japanese word/name readings are not
included.  Re-run this script when updating the pinned sources.
"""
from __future__ import annotations

import gzip
import hashlib
import re
import sys
import unicodedata
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DATA = ROOT / "tools" / "data"
OUT = ROOT / "app" / "src" / "main" / "assets"

# --------------------------------------------------------------------------- kana


def _kana_tables():
    base = {
        "あ": "a", "い": "i", "う": "u", "え": "e", "お": "o",
        "か": "ka", "き": "ki", "く": "ku", "け": "ke", "こ": "ko",
        "さ": "sa", "し": "shi", "す": "su", "せ": "se", "そ": "so",
        "た": "ta", "ち": "chi", "つ": "tsu", "て": "te", "と": "to",
        "な": "na", "に": "ni", "ぬ": "nu", "ね": "ne", "の": "no",
        "は": "ha", "ひ": "hi", "ふ": "fu", "へ": "he", "ほ": "ho",
        "ま": "ma", "み": "mi", "む": "mu", "め": "me", "も": "mo",
        "や": "ya", "ゆ": "yu", "よ": "yo",
        "ら": "ra", "り": "ri", "る": "ru", "れ": "re", "ろ": "ro",
        "わ": "wa", "ゐ": "wi", "ゑ": "we", "を": "o", "ん": "n",
        "が": "ga", "ぎ": "gi", "ぐ": "gu", "げ": "ge", "ご": "go",
        "ざ": "za", "じ": "ji", "ず": "zu", "ぜ": "ze", "ぞ": "zo",
        "だ": "da", "ぢ": "di", "づ": "du", "で": "de", "ど": "do",
        "ば": "ba", "び": "bi", "ぶ": "bu", "べ": "be", "ぼ": "bo",
        "ぱ": "pa", "ぴ": "pi", "ぷ": "pu", "ぺ": "pe", "ぽ": "po",
        "ゔ": "vu", "ぁ": "a", "ぃ": "i", "ぅ": "u", "ぇ": "e", "ぉ": "o",
        "ゃ": "ya", "ゅ": "yu", "ょ": "yo", "ゎ": "wa",
    }
    digraph = {
        "きゃ": "kya", "きゅ": "kyu", "きょ": "kyo",
        "しゃ": "sha", "しゅ": "shu", "しょ": "sho",
        "ちゃ": "cha", "ちゅ": "chu", "ちょ": "cho",
        "にゃ": "nya", "にゅ": "nyu", "にょ": "nyo",
        "ひゃ": "hya", "ひゅ": "hyu", "ひょ": "hyo",
        "みゃ": "mya", "みゅ": "myu", "みょ": "myo",
        "りゃ": "rya", "りゅ": "ryu", "りょ": "ryo",
        "ぎゃ": "gya", "ぎゅ": "gyu", "ぎょ": "gyo",
        "じゃ": "ja", "じゅ": "ju", "じょ": "jo",
        "びゃ": "bya", "びゅ": "byu", "びょ": "byo",
        "ぴゃ": "pya", "ぴゅ": "pyu", "ぴょ": "pyo",
    }
    return base, digraph


KANA, KANA_DIGRAPH = _kana_tables()


def _to_hiragana(s: str) -> str:
    out = []
    for ch in s:
        o = ord(ch)
        if 0x30A1 <= o <= 0x30F6:
            out.append(chr(o - 0x60))
        elif ch == "ヴ":
            out.append("ゔ")
        else:
            out.append(ch)
    return "".join(out)


def kana_to_romaji(text: str) -> str:
    """Hepburn-ish kana -> lowercase ASCII romaji (long vowels kept as vowel runs)."""
    s = _to_hiragana(text)
    out = []
    sokuon = False
    i = 0
    while i < len(s):
        ch = s[i]
        if ch == "っ":
            sokuon = True
            i += 1
            continue
        if ch == "ー":
            # long vowel mark: repeat the previous vowel
            vowel = next((c for c in reversed("".join(out)) if c in "aeiou"), "a")
            syl = vowel
            i += 1
        elif i + 1 < len(s) and (ch + s[i + 1]) in KANA_DIGRAPH:
            syl = KANA_DIGRAPH[ch + s[i + 1]]
            i += 2
        else:
            syl = KANA.get(ch, "")
            i += 1
        if not syl:
            continue
        if sokuon:
            if syl.startswith("ch"):
                out.append("t" + syl)
            else:
                out.append(syl[0] + syl)
            sokuon = False
        else:
            out.append(syl)
    return "".join(out)


# ------------------------------------------------------------------- canonical forms

_LONG = re.compile(r"(aa|ii|uu|ee|oo|ou)")


def norm_ja(s: str) -> str:
    """Canonical Japanese romaji: lowercase, no macrons, unvoiced, long vowels
    collapsed (sokuon stays for the runtime edit distance). Mirrors SearchCore.normalizeJa."""
    s = unicodedata.normalize("NFD", s.lower())
    s = "".join(c for c in s if not unicodedata.combining(c))
    s = re.sub(r"[^a-z]", "", s)
    # Hepburn -> a compact, kunrei-ish canonical spelling.
    for a, b in (
        ("sha", "sya"), ("shu", "syu"), ("sho", "syo"), ("shi", "si"), ("she", "se"),
        ("cha", "tya"), ("chu", "tyu"), ("cho", "tyo"), ("chi", "ti"), ("che", "te"),
        ("tsu", "tu"), ("tsa", "ta"), ("tsi", "ti"), ("tse", "te"), ("tso", "to"),
        ("fu", "hu"), ("ja", "zya"), ("ju", "zyu"), ("jo", "zyo"), ("ji", "zi"),
        ("gya", "kya"), ("gyu", "kyu"), ("gyo", "kyo"),
        ("bya", "hya"), ("byu", "hyu"), ("byo", "hyo"),
        ("pya", "hya"), ("pyu", "hyu"), ("pyo", "hyo"),
    ):
        s = s.replace(a, b)
    for a, b in (
        ("ga", "ka"), ("gi", "ki"), ("gu", "ku"), ("ge", "ke"), ("go", "ko"),
        ("za", "sa"), ("zi", "si"), ("zu", "su"), ("ze", "se"), ("zo", "so"),
        ("da", "ta"), ("di", "ti"), ("du", "tu"), ("de", "te"), ("do", "to"),
        ("ba", "ha"), ("bi", "hi"), ("bu", "hu"), ("be", "he"), ("bo", "ho"),
        ("pa", "ha"), ("pi", "hi"), ("pu", "hu"), ("pe", "he"), ("po", "ho"),
    ):
        s = s.replace(a, b)
    prev = None
    while prev != s:
        prev = s
        s = _LONG.sub(lambda m: m.group(1)[0], s)
    return s


def norm_pinyin(s: str) -> str:
    """Canonical Hanyu Pinyin: lowercase, tones stripped, ü/v folded to u."""
    s = unicodedata.normalize("NFD", s.lower())
    s = "".join(c for c in s if not unicodedata.combining(c))
    s = s.replace("ü", "u").replace("v", "u").replace("u:", "u")
    s = re.sub(r"[1-5]", "", s)
    s = re.sub(r"[^a-z]", "", s)
    return s


def pinyin_initial(syllable: str) -> str:
    if syllable.startswith(("zh", "ch", "sh")):
        return syllable[:2]
    return syllable[:1] if syllable else ""


# ----------------------------------------------------------------------- source loading


def _read(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="replace")


def load_pinyin():
    base = {}
    for line in _read(DATA / "kMandarin_8105.txt").splitlines():
        m = re.match(r"U\+([0-9A-Fa-f]+):\s*(.*?)\s*#", line)
        if m:
            base[chr(int(m.group(1), 16))] = [x.strip() for x in m.group(2).split(",") if x.strip()]
    extra = {}
    for line in _read(DATA / "kHanyuPinyin.txt").splitlines():
        m = re.match(r"U\+([0-9A-Fa-f]+):\s*(.*?)\s*#", line)
        if m:
            ch = chr(int(m.group(1), 16))
            extra[ch] = [x.strip() for x in m.group(2).split(",") if x.strip()]
    # Chinese frequency ranking from jieba's single-character entries.
    freq = {}
    for line in _read(DATA / "jieba-dict.txt").splitlines():
        p = line.split()
        if len(p) >= 2 and len(p[0]) == 1:
            try:
                freq[p[0]] = max(freq.get(p[0], 0), int(p[1]))
            except ValueError:
                pass
    return base, extra, freq


def load_kanjidic():
    with gzip.open(DATA / "kanjidic2.xml.gz", "rt", encoding="utf-8") as f:
        root = ET.fromstring(f.read())
    chars = []
    for ch in root.findall("character"):
        lit = ch.findtext("literal") or ""
        if not lit:
            continue
        misc = ch.find("misc")
        grade = int(misc.findtext("grade")) if misc is not None and misc.findtext("grade") else None
        freqv = int(misc.findtext("freq")) if misc is not None and misc.findtext("freq") else None
        jlpt = int(misc.findtext("jlpt")) if misc is not None and misc.findtext("jlpt") else None
        if not ((grade is not None and grade <= 10) or freqv is not None or jlpt is not None):
            continue
        readings = []
        rm = ch.find("reading_meaning")
        if rm is not None:
            for grp in rm.findall("rmgroup"):
                for r in grp.findall("reading"):
                    if r.attrib.get("r_type") in ("ja_on", "ja_kun") and r.text:
                        readings.append(r.text)
            # nanori (name readings) are intentionally omitted: per-kanji nanori
            # lists are long and very ambiguous; keeping the table compact matters.
        chars.append((lit, grade, freqv, jlpt, readings))
    return chars


# ----------------------------------------------------------------------------- build


def build_zh():
    base, extra, freq = load_pinyin()
    ranked = sorted(base.keys(), key=lambda ch: (-freq.get(ch, 0), ord(ch)))
    rank = {ch: i + 1 for i, ch in enumerate(ranked)}
    rows = []
    n_readings = 0
    for ch in sorted(base.keys()):
        # Kotlin side indexes per UTF-16 Char; skip extension-B (surrogate pair) entries.
        if len(ch) != 1 or ord(ch) > 0xFFFF:
            continue
        readings = []
        for r in base[ch] + extra.get(ch, []):
            nr = norm_pinyin(r)
            if nr and nr not in readings:
                readings.append(nr)
        if not readings:
            continue
        n_readings += len(readings)
        rows.append((ch, rank[ch], ",".join(readings)))
    lines = ["# dim_zh.tsv: generated by tools/build_reading_tables.py",
             "# source: pinyin-data kMandarin_8105 + kHanyuPinyin; rank: jieba single-char freq",
             "# columns: hanzi<TAB>common-rank<TAB>pinyin readings (tone-stripped, comma separated)"]
    lines += [f"{ch}\t{rk}\t{rs}" for ch, rk, rs in rows]
    text = "\n".join(lines) + "\n"
    return text, len(rows), n_readings


def build_ja():
    chars = load_kanjidic()
    rows = []
    n_readings = 0
    for lit, grade, freqv, jlpt, reads in chars:
        if len(lit) != 1 or ord(lit) > 0xFFFF:
            continue
        out = []
        for r in reads:
            stem, _, tail = r.partition(".")
            katas = [stem, stem + tail] if tail else [r]
            for k in katas:
                nr = norm_ja(kana_to_romaji(k))
                if nr and nr not in out:
                    out.append(nr)
        if not out:
            continue
        # Kanjidic freq is a newspaper frequency rank (1 = most common);
        # characters without one sort after frequency-ranked ones.
        if freqv is not None:
            rk = freqv
        else:
            rk = 10000 + (grade or 10) * 500 + (jlpt or 5) * 50 + ord(lit) % 47
        n_readings += len(out)
        rows.append((lit, rk, ",".join(out)))
    rows.sort(key=lambda x: (x[1], x[0]))
    lines = ["# dim_ja.tsv: generated by tools/build_reading_tables.py",
             "# source: Kanjidic2 (EDRDG) on/kun readings, kana->romaji at build time",
             "# columns: kanji<TAB>common-rank<TAB>canonical romaji readings (comma separated)"]
    lines += [f"{ch}\t{rk}\t{rs}" for ch, rk, rs in rows]
    text = "\n".join(lines) + "\n"
    return text, len(rows), n_readings


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    zh, zh_chars, zh_r = build_zh()
    ja, ja_chars, ja_r = build_ja()
    (OUT / "dim_zh.tsv").write_text(zh, encoding="utf-8", newline="\n")
    (OUT / "dim_ja.tsv").write_text(ja, encoding="utf-8", newline="\n")
    print(f"zh: {zh_chars} chars / {zh_r} readings / {len(zh.encode())} bytes")
    print(f"ja: {ja_chars} chars / {ja_r} readings / {len(ja.encode())} bytes")
    print("total raw:", len(zh.encode()) + len(ja.encode()))
    # quick sanity examples
    for q in ["gakkou", "gakko", "toukyou", "tokyo", "hashi", "kyou", "taberu", "shoku", "tabehoudai", "hanbaagaa"]:
        print(" ja-query", q, "->", norm_ja(q))
    for q in ["maanshan", "mashan", "mass", "qingdao", "yunshang", "cishan", "gongxiangdanche"]:
        print(" zh-query", q, "->", norm_pinyin(q))


if __name__ == "__main__":
    main()
