#!/usr/bin/env python3
"""i18n key 体检：zh / eng / ja 三张文案表必须齐平，且代码里用到的 key 都得在表里。

    python tools/check_i18n.py        # 退出码 0 = 齐平，1 = 有缺口

为什么要这个：3.8/3.9 加导入预览与统计口径时，只往 zh / ja 加了文案，eng 漏了 11 个 key，
英文界面直接把 `stats_period_month`、`import_preview` 这种 key 显示出来了。
纯字符串表没有编译期保护，只能靠这个脚本兜。
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app" / "src" / "main" / "java" / "dev" / "m" / "coinbook"

KEY_PAT = r'"([A-Za-z0-9_]+)"\s+to\s+'
USE_PAT = r'L\.t\(\s*"([A-Za-z0-9_]+)"'


def main() -> int:
    l_kt = (SRC / "L.kt").read_text(encoding="utf-8")
    jp_kt = (SRC / "LJp.kt").read_text(encoding="utf-8")

    i_eng = l_kt.index("private val eng =")
    i_acc = l_kt.index("private val engAccounts")
    zh = set(re.findall(KEY_PAT, l_kt[:i_eng]))
    en = set(re.findall(KEY_PAT, l_kt[i_eng:i_acc]))
    ja = set(re.findall(KEY_PAT, jp_kt))

    used = {}
    for f in sorted(SRC.glob("*.kt")):
        for k in re.findall(USE_PAT, f.read_text(encoding="utf-8")):
            used.setdefault(k, set()).add(f.name)
        # 4.0：L.cat("food") 这类拼接也当使用（cat_ 前缀 + 值）
        for k in re.findall(r'L\.cat\(\s*"([A-Za-z0-9_]+)"', f.read_text(encoding="utf-8")):
            used.setdefault("cat_" + k, set()).add(f.name)

    print(f"keys: zh={len(zh)} en={len(en)} ja={len(ja)} used={len(used)}")
    ok = True

    for name, table in (("zh", zh), ("en", en), ("ja", ja)):
        miss = sorted(k for k in used if k not in table)
        if miss:
            ok = False
            print(f"\nUSED BUT MISSING in {name} ({len(miss)}):")
            for k in miss:
                print(f"  {k}  <- {', '.join(sorted(used[k]))}")

    for left, right, lname, rname in (
        (zh, en, "zh", "en"),
        (zh, ja, "zh", "ja"),
    ):
        diff = sorted(left - right)
        if diff:
            ok = False
            print(f"\nIN {lname} BUT NOT IN {rname} ({len(diff)}):")
            for k in diff:
                print(f"  {k}")

    if ok:
        print("\nAll three tables are level, and every key used in code exists.")
        return 0
    return 1


if __name__ == "__main__":
    sys.exit(main())
