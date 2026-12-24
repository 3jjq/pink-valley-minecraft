"""Compares <map>-<nn>-gzdoom.png with <map>-<nn>-port.png and writes one sheet per map: original, port, difference.

usage: python -I compare.py <folder>
"""
import glob, os, sys
import numpy as np
from PIL import Image

folder = sys.argv[1]
sheets = {}
for a in sorted(glob.glob(os.path.join(folder, "*-gzdoom.png"))):
    b = a.replace("-gzdoom", "-port")
    if not os.path.exists(b):
        continue
    x, y = (np.asarray(Image.open(p).convert("RGB")).astype(int) for p in (a, b))
    name = os.path.basename(a)[:-11]
    if x.shape != y.shape:
        print(name, "sizes differ", x.shape, y.shape)
        continue
    d = np.abs(x - y).max(2)
    print(f"{name}: {100 * (d > 8).mean():6.2f}% of the pixels differ by more than 8, {100 * (d > 40).mean():6.2f}% by more than 40, mean light {x.mean():.1f} / {y.mean():.1f}")
    sheets.setdefault(name[:-3], []).append(np.concatenate([x, y, np.repeat(np.minimum(d * 3, 255)[:, :, None], 3, 2)], 1))
for n, s in sheets.items():
    for i in range(0, len(s), 5):
        Image.fromarray(np.concatenate(s[i:i + 5]).astype("uint8")).save(os.path.join(folder, f"sheet-{n}-{i // 5}.png"))
