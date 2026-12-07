# -*- coding: utf-8 -*-
"""画 Sextant 的启动图标：深墨蓝底 + 一枚指北针 + 三条列表线。

**不要用四角星**：横竖两臂等长相交在缩到 48px 后会被读成十字，
分发平台对十字/医疗/宗教符号是敏感的，容易限流。
所以主体改成竖菱形指针（上白下淡蓝、上尖略长），方向感更强，也绝无十字形态。

全部用 Pillow 现画，工程里不放设计稿。改配色或形状改这里，重跑一次即可。
"""
import math
import os

from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src", "res")

S = 512
TOP = (27, 42, 74)
BOT = (14, 21, 38)
NEEDLE_UP = (248, 251, 255)
NEEDLE_DN = (138, 168, 214)
LINE1 = (255, 255, 255)
LINE2 = (150, 176, 216)


def rounded_mask(size, radius):
    m = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    return m


def build():
    img = Image.new("RGB", (S, S), BOT)
    px = img.load()
    for y in range(S):
        k = (y / float(S - 1)) ** 0.9
        row = tuple(int(TOP[i] + (BOT[i] - TOP[i]) * k) for i in range(3))
        for x in range(S):
            px[x, y] = row

    cx = S * 0.5
    cy = S * 0.365
    r_up, r_dn, half = 128, 106, 46

    # 指针的光晕，偏上半
    glow = Image.new("L", (S, S), 0)
    gd = ImageDraw.Draw(glow)
    gd.ellipse([cx - 168, cy - 178, cx + 168, cy + 152], fill=62)
    glow = glow.filter(ImageFilter.GaussianBlur(60))
    halo = Image.new("RGB", (S, S), (146, 182, 238))
    img = Image.composite(halo, img, glow)

    d = ImageDraw.Draw(img)
    # 指北针：一个竖菱形，上尖长、下尖短，腰在中线
    d.polygon([(cx, cy - r_up), (cx - half, cy), (cx + half, cy)], fill=NEEDLE_UP)
    d.polygon([(cx - half, cy), (cx + half, cy), (cx, cy + r_dn)], fill=NEEDLE_DN)

    # 腰线一道暗缝，把两半分开（只到腰宽，不出头，不出十字）
    d.rectangle([cx - half, cy - 3, cx + half, cy + 3], fill=(18, 27, 47))

    # 三条列表线，长度递减
    for i, w in enumerate((148, 110, 72)):
        y = S * 0.700 + i * 42
        d.rounded_rectangle([cx - w, y, cx + w, y + 16],
                            radius=8, fill=LINE1 if i == 0 else LINE2)

    out = img.convert("RGBA")
    out.putalpha(rounded_mask(S, int(S * 0.22)))

    sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for name, sz in sizes.items():
        folder = os.path.join(RES, "mipmap-" + name)
        os.makedirs(folder, exist_ok=True)
        out.resize((sz, sz), Image.LANCZOS).save(os.path.join(folder, "ic_launcher.png"))
        print("  mipmap-%-8s %dx%d" % (name, sz, sz))

    out.resize((256, 256), Image.LANCZOS).save(os.path.join(ROOT, "icon-preview.png"))
    # 48px 下也存一张放大预览，方便看小尺寸会不会糊成一团
    small = out.resize((48, 48), Image.LANCZOS).resize((256, 256), Image.NEAREST)
    small.save(os.path.join(ROOT, "icon-48x.png"))
    print("预览：icon-preview.png / icon-48x.png")


if __name__ == "__main__":
    build()
