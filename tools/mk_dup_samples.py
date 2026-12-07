# -*- coding: utf-8 -*-
"""给截图用的重复文件样本：一对文件推到两个目录，让重复列表能填满一屏。

不做真音频/真视频，只保证大小与后缀，重复扫描走的是「大小 → 头 64 KB → 全份 sha256」，
所以内容只要是同一份字节就会被归到一组。
"""
import os
import random
import subprocess

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "_dups")

# (文件名, 字节数, 推到哪两个目录)
ITEMS = [
    ("产品海报.png", 246_000, ["相机备份", "照片备份"]),
    ("采访录音.mp3", 1_840_000, ["有声书", "旧备份"]),
    ("开箱视频.mp4", 3_670_000, ["视频", "旧备份"]),
    ("简历.pdf", 124_000, ["", "旧备份"]),
    ("购物清单.txt", 1_860, ["", "旧备份"]),
    ("报销单.csv", 5_400, ["", "旧备份"]),
]


def adb(*args):
    return subprocess.run(["adb"] + list(args), capture_output=True)


def main():
    os.makedirs(OUT, exist_ok=True)
    random.seed(20261207)
    base = "/sdcard/我的文件"
    for name, size, dirs in ITEMS:
        p = os.path.join(OUT, name)
        with open(p, "wb") as fp:
            if name.endswith(".png"):
                from PIL import Image
                img = Image.effect_noise((900, 620), 48).convert("RGB")
                img.save(p, "PNG")
                cur = os.path.getsize(p)
                # 噪声图压缩后偏小，补到目标大小附近，保证两份一致即可
                if cur < size:
                    with open(p, "ab") as g:
                        g.write(b"\x00" * (size - cur))
            elif name.endswith(".txt"):
                fp.write("购物清单\n\n牛奶 2 盒\n面包 1 袋\n鸡蛋 10 个\n洗衣液 1 瓶\n".encode("utf-8"))
            elif name.endswith(".csv"):
                rows = ["日期,项目,金额"]
                for i in range(120):
                    rows.append("2026-12-%02d,办公用品 %d,%d.00" % (i % 28 + 1, i, 12 + i))
                fp.write(("\r\n".join(rows) + "\r\n").encode("utf-8"))
            elif name.endswith(".pdf"):
                body = b"%PDF-1.4\n% sample\n"
                body += bytes(random.getrandbits(8) for _ in range(size - len(body) - 8))
                body += b"\n%%EOF\n"
                fp.write(body)
            else:
                fp.write(bytes(random.getrandbits(8) for _ in range(size)))
        real = os.path.getsize(p)
        for d in dirs:
            dst = (base + "/" + d + "/" + name) if d else (base + "/" + name)
            r = adb("push", p, dst)
            print("%-16s %9d -> %s  %s" % (name, real, dst,
                                           "ok" if r.returncode == 0 else r.stderr.decode("utf-8", "ignore")))
    print("done")


if __name__ == "__main__":
    main()
