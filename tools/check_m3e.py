#!/usr/bin/env python3
"""Static M3 Expressive guardrails for Kioku Ledger (v3.57+).

Runs fast, no Android SDK needed. Hard failures = retired APIs / patterns that
must not come back; warnings = cleanup opportunities tracked in docs/HANDOFF.

    python tools/check_m3e.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app" / "src" / "main" / "java" / "com" / "kiokunominamo" / "ledger"
DRAWABLE = ROOT / "app" / "src" / "main" / "res" / "drawable"

failures: list[str] = []
warnings: list[str] = []


def rel(p: Path) -> str:
    return str(p.relative_to(ROOT)).replace("\\", "/")


def strip_comments(text: str) -> str:
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return text


def line_of(text: str, pos: int) -> int:
    return text.count("\n", 0, pos) + 1


for path in sorted(SRC.glob("*.kt")):
    raw = path.read_text(encoding="utf-8")
    code = strip_comments(raw)
    name = path.name

    # 1) Retired cubic-bezier / duration motion API (3.57 switched to M3E springs).
    if name not in ("Motion.kt", "Spring.kt"):
        for m in re.finditer(r"\bMotion\.(emphasized\w*|standard\w*|SHORT\d|MEDIUM\d|LONG\d)\b", code):
            failures.append(f"{rel(path)}:{line_of(code, m.start())} uses retired `{m.group(0)}` (use M3ESpring / MotionSpec)")
        for bad in ("PathInterpolator", "OvershootInterpolator", "DecelerateInterpolator", "AccelerateInterpolator"):
            if bad in code:
                failures.append(f"{rel(path)} uses `{bad}`; motion must go through SpringCurve/MotionSpec")

    # 2) Raw numeric duration: must be a MotionSpec settle value or token.
    for m in re.finditer(r"setDuration\(\s*[0-9]", code):
        failures.append(f"{rel(path)}:{line_of(code, m.start())} raw numeric setDuration — use MotionSpec.*Ms / settle token")

    # 3) Baseline segmented button is replaced by the M3E connected button group.
    if name != "Components.kt" and "m3SegmentedButton(" in code:
        failures.append(f"{rel(path)} still calls deprecated m3SegmentedButton — use m3ConnectedButtonGroup")

    # 4) About brand mark must follow dynamic colour, not embed the static launcher bitmap.
    if name == "SettingsView.kt" and "R.mipmap.ic_launcher" in code:
        failures.append(f"{rel(path)} embeds R.mipmap.ic_launcher in the About card; use brand_kioku_mark + tint")

    # 5) Raw floating font sizes in txt(...) (warnings; agents may still be cleaning).
    for m in re.finditer(r"\btxt\(\s*[^,\n]+,\s*([0-9]+(?:\.[0-9]+)?)f", code):
        warnings.append(f"{rel(path)}:{line_of(code, m.start())} raw font size {m.group(1)}f in txt(); use TypeRole.*.size")

    # 6) Bare dp literals outside token files (warnings; comments already stripped).
    if name not in ("Tokens.kt", "Palette.kt", "Adaptive.kt", "Ui.kt"):
        for m in re.finditer(r"\bdp\(\s*([0-9]+(?:\.[0-9]+)?)f\s*\)", code):
            warnings.append(f"{rel(path)}:{line_of(code, m.start())} bare dp({m.group(1)}f) — prefer Space/Size token")

    # 7) Background fills should use colour roles, not raw hex literals (except transparent/mask).
    for m in re.finditer(r"(?:Color|setBackgroundColor|roundBg|rippleBg|txt)\([^\n]*0x[0-9A-Fa-f]{8}", code):
        snippet = m.group(0)
        if "00000000" not in snippet and "66000000" not in snippet:
            warnings.append(f"{rel(path)}:{line_of(code, m.start())} raw ARGB literal — use Colors role or withAlpha")

# 8) Icon generator must stay on Material Symbols Rounded with FILL support.
gen = (ROOT / "tools" / "fetch_material_icons.py").read_text(encoding="utf-8")
if "materialsymbolsrounded" not in gen:
    failures.append("tools/fetch_material_icons.py no longer targets Material Symbols Rounded")
if "materialsymbolsoutlined" in gen:
    failures.append("tools/fetch_material_icons.py still references old Outlined symbols")
if "fill1" not in gen:
    failures.append("tools/fetch_material_icons.py lost FILL=1 generation (selected icons need filled variants)")

# 9) Selected nav icons must have filled variants present.
for stem in ("ic_home_fill", "ic_stats_fill", "ic_reports_fill", "ic_settings_fill"):
    if not (DRAWABLE / f"{stem}.xml").exists():
        failures.append(f"missing selected-state icon res/drawable/{stem}.xml")

# 10) Brand assets must exist.
for stem in ("brand_kioku_mark", "ic_launcher_foreground", "ic_launcher_background", "ic_launcher_monochrome"):
    if not (DRAWABLE / f"{stem}.xml").exists():
        failures.append(f"missing brand asset res/drawable/{stem}.xml")

# 11) License / notices must be in place.
for relp in (
    "LICENSE", "THIRD_PARTY_NOTICES.md", "legal/Apache-2.0.txt",
    "legal/OFL-1.1.txt", "legal/CC-BY-SA-4.0.txt",
):
    if not (ROOT / relp).exists():
        failures.append(f"missing license file {relp}")

# 12) M3E doc must stay mandatory (shared design kernel submodule, v3.95+).
notes = ROOT / "shared" / "docs" / "M3E_NOTES.md"
if not notes.exists() or "强制" not in notes.read_text(encoding="utf-8"):
    failures.append("shared/docs/M3E_NOTES.md missing or no longer marked mandatory")


def line_of(text: str, pos: int) -> int:
    return text.count("\n", 0, pos) + 1


print("M3E guardrails")
print(f"  hard failures: {len(failures)}")
for f in failures:
    print(f"  FAIL  {f}")
if warnings:
    print(f"  warnings: {len(warnings)}")
    for w in warnings[:40]:
        print(f"  warn  {w}")
    if len(warnings) > 40:
        print(f"  … and {len(warnings) - 40} more warnings")
else:
    print("  warnings: 0")

if failures:
    print("\nM3E check failed. Retired APIs / missing brand-license assets must be fixed.")
    sys.exit(1)
print("\nM3E check passed (warnings are cleanup opportunities, not blockers).")
