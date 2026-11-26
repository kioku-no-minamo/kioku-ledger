"""Verify the v1 -> v2 migration: every entry balanced, totals match the old file.

    python tools/verify_migration.py shots/v2.db shots/v1.json
"""
import json
import sqlite3
import sys
from collections import defaultdict

db_path, v1_path = sys.argv[1], sys.argv[2]

# ---- v1 totals (what the old app would have shown) ----
old = json.load(open(v1_path, encoding="utf-8"))
old_exp = old_inc = 0
old_by_month = defaultdict(lambda: [0, 0])
for r in old:
    if r.get("deleted"):
        continue
    minor = round(r.get("amount", 0.0) * 100)
    d = r.get("date", "")[:7]
    if r.get("income"):
        old_inc += minor
        old_by_month[d][1] += minor
    else:
        old_exp += minor
        old_by_month[d][0] += minor

# ---- v2 totals from postings ----
con = sqlite3.connect(db_path)
con.row_factory = sqlite3.Row
cur = con.cursor()

types = {row["id"]: row["type"] for row in cur.execute("SELECT id,type FROM accounts")}
DEBIT_POSITIVE = {t: t in ("EXPENSE", "ASSET") for t in set(types.values())}
entries = [dict(r) for r in cur.execute("SELECT id,date,reversal_of FROM entries")]
postings = defaultdict(list)
for p in cur.execute("SELECT entry_id,account_id,amount_minor FROM postings"):
    postings[p["entry_id"]].append((p["account_id"], p["amount_minor"]))

reversed_ids = {e["reversal_of"] for e in entries if e["reversal_of"] is not None}
live = [e for e in entries if e["reversal_of"] is None and e["id"] not in reversed_ids]

new_exp = new_inc = 0
new_by_month = defaultdict(lambda: [0, 0])
bad_balance = []
for e in live:
    legs = postings[e["id"]]
    # 按账户类型的正常方向带符号求和：借记为正的类型取 +，贷记为正的取 −
    if sum(v if DEBIT_POSITIVE.get(types.get(a), True) else -v for a, v in legs) != 0:
        bad_balance.append(e["id"])
    m = e["date"][:7]
    for acct, v in legs:
        t = types.get(acct)
        if t == "EXPENSE":
            new_exp += v
            new_by_month[m][0] += v
        elif t == "INCOME":
            new_inc += v
            new_by_month[m][1] += v

def yuan(m):
    return f"{m / 100:,.2f}"

print(f"entries        v1={len([r for r in old if not r.get('deleted')])}  v2={len(live)}")
print(f"expense        v1={yuan(old_exp)}  v2={yuan(new_exp)}  diff={yuan(new_exp - old_exp)}")
print(f"income         v1={yuan(old_inc)}  v2={yuan(new_inc)}  diff={yuan(new_inc - old_inc)}")
print(f"unbalanced     {bad_balance if bad_balance else 'none'}")
print("net assets     ", yuan(sum(
    v for e in live for acct, v in postings[e["id"]]
    if types.get(acct) == "ASSET") - sum(
    v for e in live for acct, v in postings[e["id"]]
    if types.get(acct) == "LIABILITY")))

print("\nper-month diff (expense / income):")
bad = 0
for m in sorted(set(old_by_month) | set(new_by_month)):
    de = new_by_month[m][0] - old_by_month[m][0]
    di = new_by_month[m][1] - old_by_month[m][1]
    if de or di:
        bad += 1
        print(f"  {m}  expense {yuan(de):>12}  income {yuan(di):>12}")
print("all months match" if bad == 0 else f"{bad} month(s) differ")
