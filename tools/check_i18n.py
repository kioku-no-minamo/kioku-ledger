#!/usr/bin/env python3
"""i18n key 体检：zh / eng / ja / es / la 五张文案表必须齐平，且代码里用到的 key 都得在表里。

    python tools/check_i18n.py        # 退出码 0 = 齐平，1 = 有缺口

为什么要这个：3.8/3.9 加导入预览与统计口径时，只往 zh / ja 加了文案，eng 漏了 11 个 key，
英文界面直接把 `stats_period_month`、`import_preview` 这种 key 显示出来了。
纯字符串表没有编译期保护，只能靠这个脚本兜。
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app" / "src" / "main" / "java" / "com" / "kiokunominamo" / "ledger"

KEY_PAT = r'"([A-Za-z0-9_]+)"\s+to\s+'
USE_PAT = r'L\.t\(\s*"([A-Za-z0-9_]+)"'


def main() -> int:
    l_kt = (SRC / "L.kt").read_text(encoding="utf-8")
    jp_kt = (SRC / "LJp.kt").read_text(encoding="utf-8")
    la_kt = (SRC / "LLa.kt").read_text(encoding="utf-8")
    es_kt = (SRC / "LEspanol.kt").read_text(encoding="utf-8")

    i_eng = l_kt.index("private val eng =")
    i_acc = l_kt.index("private val engAccounts")
    zh = set(re.findall(KEY_PAT, l_kt[:i_eng]))
    en = set(re.findall(KEY_PAT, l_kt[i_eng:i_acc]))
    ja = set(re.findall(KEY_PAT, jp_kt))
    la = set(re.findall(KEY_PAT, la_kt))
    es = set(re.findall(KEY_PAT, es_kt))

    used = {}
    # 动态拼接的 key（如 "week_" + n）只记前缀：下面检查该前缀下至少有一个条目
    prefixes = {}
    for f in sorted(SRC.glob("*.kt")):
        for k in re.findall(USE_PAT, f.read_text(encoding="utf-8")):
            if k.endswith("_"):
                prefixes.setdefault(k, set()).add(f.name)
            else:
                used.setdefault(k, set()).add(f.name)
        # 4.0：L.cat("food") 这类拼接也当使用（cat_ 前缀 + 值）
        for k in re.findall(r'L\.cat\(\s*"([A-Za-z0-9_]+)"', f.read_text(encoding="utf-8")):
            used.setdefault("cat_" + k, set()).add(f.name)

    print(f"keys: zh={len(zh)} en={len(en)} ja={len(ja)} es={len(es)} la={len(la)} used={len(used)}")
    ok = True

    for name, table in (("zh", zh), ("en", en), ("ja", ja), ("es", es), ("la", la)):
        miss = sorted(k for k in used if k not in table)
        miss += sorted(p + "*" for p in prefixes if not any(k.startswith(p) for k in table))
        if miss:
            ok = False
            print(f"\nUSED BUT MISSING in {name} ({len(miss)}):")
            for k in miss:
                print(f"  {k}  <- {', '.join(sorted(used[k]))}")

    for left, right, lname, rname in (
        (zh, en, "zh", "en"),
        (zh, ja, "zh", "ja"),
        (zh, es, "zh", "es"),
        (zh, la, "zh", "la"),
    ):
        diff = sorted(left - right)
        if diff:
            ok = False
            print(f"\nIN {lname} BUT NOT IN {rname} ({len(diff)}):")
            for k in diff:
                print(f"  {k}")

    # 占位符必须一致：Latin 少写一个 %2$s 不会报错，多写一个会让 String.format 抛异常
    def holders(text):
        return {
            k: set(re.findall(r"%(\d+)\\\$", v))
            for k, v in re.findall(r'"([A-Za-z0-9_]+)"\s+to\s+"((?:[^"\\]|\\.)*)"', text)
        }

    h_zh = holders(l_kt[:i_eng])
    for name, text, tables in (
        ("en", l_kt[i_eng:i_acc], en), ("ja", jp_kt, ja),
        ("es", es_kt, es), ("la", la_kt, la),
    ):
        h = holders(text)
        bad = []
        for k in sorted(zh):
            if k not in h:
                continue
            if h_zh.get(k, set()) != h[k]:
                bad.append((k, sorted(h_zh.get(k, set())), sorted(h[k])))
        if bad:
            ok = False
            print(f"\nPLACEHOLDER MISMATCH in {name} (zh -> {name}):")
            for k, a, b in bad:
                print(f"  {k}: {a} -> {b}")

    if ok:
        print("\nAll five tables are level, every key used in code exists, placeholders match.")
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
