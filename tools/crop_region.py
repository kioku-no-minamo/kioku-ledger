"""Crop + upscale a region of a screenshot so small rendering artifacts are visible."""
import sys
from PIL import Image

path, x0, y0, x1, y1, scale, out = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), int(sys.argv[5]), float(sys.argv[6]), sys.argv[7]
im = Image.open(path).convert("RGB")
crop = im.crop((x0, y0, x1, y1))
crop = crop.resize((int(crop.width * scale), int(crop.height * scale)), Image.NEAREST)
crop.save(out)
print(f"{out}  {crop.width}x{crop.height}")
