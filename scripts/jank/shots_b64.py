#!/usr/bin/env python3
"""Prints small JPEG copies of the visual-pass screenshots as base64 into the log (for when artifacts can't be
downloaded). Decode with: python3 scripts/jank/shots_b64.py --decode run.log outdir"""
import base64
import glob
import io
import os
import re
import sys


def encode(shots):
    from PIL import Image
    names = sorted(glob.glob(os.path.join(shots, "v*.png"))) + [os.path.join(shots, n) for n in ("today_idle.png", "game_page_scroll.png", "texture_today_idle.png")]
    for p in names:
        if not os.path.exists(p):
            continue
        im = Image.open(p).convert("RGB")
        im = im.resize((270, int(im.height * 270 / im.width)))
        b = io.BytesIO(); im.save(b, "JPEG", quality=62)
        data = base64.b64encode(b.getvalue()).decode()
        print("IMG-BEGIN %s" % os.path.basename(p)[:-4])
        for i in range(0, len(data), 160):
            print("IMG " + data[i:i + 160])
        print("IMG-END")


def decode(log, out):
    os.makedirs(out, exist_ok=True)
    name = None; buf = []
    for ln in open(log, errors="replace"):
        m = re.search(r"IMG-BEGIN (\S+)", ln)
        if m:
            name = m.group(1); buf = []; continue
        if "IMG-END" in ln and name:
            open(os.path.join(out, name + ".jpg"), "wb").write(base64.b64decode("".join(buf))); name = None; continue
        m = re.search(r"IMG ([A-Za-z0-9+/=]+)\s*$", ln)
        if m and name:
            buf.append(m.group(1))


if __name__ == "__main__":
    if sys.argv[1] == "--decode":
        decode(sys.argv[2], sys.argv[3])
    else:
        encode(sys.argv[1])
