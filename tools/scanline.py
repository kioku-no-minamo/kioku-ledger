"""Print colour runs along a scanline, so 1dp-level edges can be located exactly."""
import sys
from PIL import Image

path = sys.argv[1]
axis = sys.argv[2]            # "row" or "col"
pos = int(sys.argv[3])        # y for row, x for col
start = int(sys.argv[4])
end = int(sys.argv[5])

im = Image.open(path).convert("RGB")
px = im.load()

def runs(pixels):
    out = []
    prev = None
    run_start = None
    for i, c in enumerate(pixels):
        if c != prev:
            if prev is not None:
                out.append((run_start, i - 1, prev))
            prev = c
            run_start = i
    out.append((run_start, len(pixels) - 1, prev))
    return out

if axis == "row":
    seq = [px[x, pos] for x in range(start, end)]
else:
    seq = [px[pos, y] for y in range(start, end)]

for a, b, c in runs(seq):
    if b - a >= 1:            # skip single-pixel noise
        print(f"{a + start:5d}..{b + start:5d}  {b - a + 1:3d}px  #{c[0]:02X}{c[1]:02X}{c[2]:02X}")
