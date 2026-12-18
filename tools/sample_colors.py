"""Sample rendered colors from a Minamo Ledger screenshot and dump the dominant palette."""
import sys
from collections import Counter
from PIL import Image

path = sys.argv[1]
im = Image.open(path).convert("RGB")
W, H = im.size

points = {
    "surface(bg)": (20, 400),
    "summary_card": (600, 700),
    "summary_card2": (300, 900),
    "row_bg": (600, 1330),
    "row_bg2": (400, 1720),
    "fab": (1082, 2326),
    "navbar_bg": (600, 2560),
    "nav_indicator": (232, 2400),
    "nav_indicator2": (240, 2380),
}

print(f"{path}  {W}x{H}")
for name, (x, y) in points.items():
    if 0 <= x < W and 0 <= y < H:
        r, g, b = im.getpixel((x, y))
        print(f"  {name:16s} ({x:4d},{y:4d})  #{r:02X}{g:02X}{b:02X}")

small = im.resize((W // 8, H // 8))
counts = Counter(small.getdata())
print("\n  top colors:")
for (r, g, b), n in counts.most_common(12):
    print(f"    #{r:02X}{g:02X}{b:02X}  {n * 64:7d} px")
