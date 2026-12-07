# -*- coding: utf-8 -*-
"""把 libs/*.jar 预处理成 d8 能吃的形态。

d8 碰到 multi-release jar（jsch 有 META-INF/versions/10、11…）会出问题，
剥掉多版本目录、module-info、签名文件，重新打成普通 jar。

注意：真正让 jsch 编不过的是 build-tools 34.0.0 自带的 R8 8.2.2-dev 的 bug
（匿名内部类 inner_name_index=0 时内部 NPE）。换 cmdline-tools 的 r8.jar 后就好了，
这里只做常规清理。

输出 libs/android/*.jar，build_apk.py 只读这一层，原始 jar 留作凭证。
"""
import os
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
LIBS = os.path.join(ROOT, "libs")
OUT = os.path.join(LIBS, "android")

SKIP_DIRS = ("META-INF/versions/",)
SKIP_EXT = (".SF", ".RSA", ".DSA", ".EC")
SKIP_NAME = ("META-INF/MANIFEST.MF", "META-INF/INDEX.LIST")


def keep(name):
    if name.endswith("/"):
        return False
    for d in SKIP_DIRS:
        if name.startswith(d):
            return False
    if "module-info.class" in name:
        return False
    if name in SKIP_NAME:
        return False
    for e in SKIP_EXT:
        if name.upper().endswith(e):
            return False
    return True


def main():
    os.makedirs(OUT, exist_ok=True)
    for f in sorted(os.listdir(LIBS)):
        if not f.endswith(".jar"):
            continue
        src = os.path.join(LIBS, f)
        dst = os.path.join(OUT, f)
        kept = dropped = 0
        with zipfile.ZipFile(src) as zi, \
                zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zo:
            for it in zi.infolist():
                if not keep(it.filename):
                    dropped += 1
                    continue
                zo.writestr(it, zi.read(it.filename))
                kept += 1
        print("%-24s 保留 %3d 项，剥掉 %3d 项 -> %d B"
              % (f, kept, dropped, os.path.getsize(dst)))


if __name__ == "__main__":
    main()
