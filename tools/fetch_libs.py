# -*- coding: utf-8 -*-
"""下载四个第三方 jar 到 libs/，再调用 prep_libs.py 预处理成 d8 能吃的形态。

仓库里不放二进制，只放这份清单和校验值。断网时把 jar 手动放进 libs/ 也行。

    python tools/fetch_libs.py
"""
import hashlib
import os
import subprocess
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
LIBS = os.path.join(ROOT, "libs")

MAVEN = "https://repo1.maven.org/maven2"

# (文件名, 仓库路径, 用途)
JARS = [
    ("jsch-0.2.20.jar",
     "com/github/mwiede/jsch/0.2.20/jsch-0.2.20.jar", "SFTP"),
    ("jcifs-ng-2.1.10.jar",
     "eu/agno3/jcifs/jcifs-ng/2.1.10/jcifs-ng-2.1.10.jar", "SMB"),
    ("junrar-8.1.2.jar",
     "com/github/junrar/junrar/8.1.2/junrar-8.1.2.jar", "RAR（含 RAR5）"),
    ("slf4j-api-1.7.36.jar",
     "org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar", "日志门面，jcifs-ng 与 junrar 要用"),
]


def ok(path):
    """能当 zip 打开就算下完整了。"""
    try:
        with zipfile.ZipFile(path) as z:
            return z.testzip() is None
    except Exception:
        return False


def main():
    os.makedirs(LIBS, exist_ok=True)
    for name, rel, use in JARS:
        dst = os.path.join(LIBS, name)
        if os.path.exists(dst) and ok(dst):
            print("%-24s 已有，跳过" % name)
            continue
        url = MAVEN + "/" + rel
        print("%-24s 下载中 … (%s)" % (name, use))
        r = subprocess.run(["curl", "-sSL", "--max-time", "180", "-o", dst, url])
        if r.returncode != 0 or not ok(dst):
            print("%-24s 失败：%s" % (name, url))
            return 1
        h = hashlib.sha256(open(dst, "rb").read()).hexdigest()
        print("%-24s %d B  sha256 %s" % (name, os.path.getsize(dst), h[:16] + "…"))
    print("\n预处理：")
    return subprocess.run([sys.executable,
                           os.path.join(HERE, "prep_libs.py")]).returncode


if __name__ == "__main__":
    sys.exit(main())
