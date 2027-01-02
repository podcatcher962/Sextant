# -*- coding: utf-8 -*-
"""Sextant APK 构建：免 Gradle 手工链。

javac -> d8(dex) -> aapt2(资源) -> 合并 dex -> zipalign -> apksigner

用法：
    python tools/build_apk.py 1.0.0 10000

中间产物全部落在 %TEMP% 下的纯英文目录：aapt2 在 Windows 上遇到中文路径
会报 failed to open directory（其实是编码问题），绕开最省事。
"""
import io
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SRC = os.path.join(ROOT, "src")

# 安卓构建资产（SDK / JDK / 签名）放在仓库外面，用环境变量指过来。
#   SEXTANT_ANDROID_BUILD  含 dl/jdk-*、sdk/、lanlan.keystore 的目录
#   SEXTANT_KS_PASS        签名口令（不进仓库）
AB = os.environ.get("SEXTANT_ANDROID_BUILD", "")
if not AB:
    sys.exit("先设 SEXTANT_ANDROID_BUILD（指向含 dl/ sdk/ *.keystore 的目录）")
JDK = os.path.join(AB, "dl", "jdk-17.0.13+11")
SDK = os.path.join(AB, "sdk")
BT = os.path.join(SDK, "build-tools", "34.0.0")
ANDROID_JAR = os.path.join(SDK, "platforms", "android-34", "android.jar")
KS = os.environ.get("SEXTANT_KS", os.path.join(AB, "lanlan.keystore"))
KS_PASS = os.environ.get("SEXTANT_KS_PASS", "")
if not KS_PASS:
    sys.exit("先设 SEXTANT_KS_PASS（签名口令）")
KS_ALIAS = os.environ.get("SEXTANT_KS_ALIAS", "lanlan")

JAVAC = os.path.join(JDK, "bin", "javac.exe")
JAVA = os.path.join(JDK, "bin", "java.exe")
AAPT2 = os.path.join(BT, "aapt2.exe")
ZIPALIGN = os.path.join(BT, "zipalign.exe")
APKSIGNER = os.path.join(BT, "apksigner.bat")
# 不用 build-tools 里的 d8.bat：它自带 R8 8.2.2-dev，处理 jsch 的匿名内部类
# （Channel$1，inner_name_index=0）会抛内部 NPE，整个 dex 编译失败。
# cmdline-tools 里的 r8.jar 版本更新，同一个 jar 直接过。
R8JAR = os.path.join(SDK, "cmdline-tools", "latest", "lib", "r8.jar")

PKG = "cn.lanlan.sextant"
FILEBASE = "Sextant"
MIN_SDK = "26"

# 第三方 jar：SFTP(jsch) / SMB(jcifs-ng) / RAR(junrar) / 日志门面(slf4j-api)
# WebDAV 与 FTP 是自写的，不占这里。jar 原样喂给 d8，一起并进 classes.dex。
# 读 libs/android/ 而不是 libs/：前者是 tools/prep_libs.py 剥掉多版本目录后的副本，
# d8 8.2 碰到 META-INF/versions 会内部 NPE。
LIBS = os.path.join(ROOT, "libs", "android")

VER = sys.argv[1] if len(sys.argv) > 1 else "1.0.0"
VC = sys.argv[2] if len(sys.argv) > 2 else "10000"

STAGE = os.path.join(tempfile.gettempdir(), "sextant_build")
OUT = os.path.join(ROOT, "out")

# 用类描述符判，别用裸类名
CLASSES = ("cn/lanlan/sextant/MainActivity", "cn/lanlan/sextant/EntryAdapter",
           "cn/lanlan/sextant/Entry", "cn/lanlan/sextant/Ui",
           "cn/lanlan/sextant/FileOp", "cn/lanlan/sextant/FileBridge",
           "cn/lanlan/sextant/InfoActivity", "cn/lanlan/sextant/NetActivity",
           "cn/lanlan/sextant/NetBrowseActivity", "cn/lanlan/sextant/ArchiveActivity",
           "cn/lanlan/sextant/Remote", "cn/lanlan/sextant/Http",
           "cn/lanlan/sextant/DavStore", "cn/lanlan/sextant/FtpStore",
           "cn/lanlan/sextant/SftpStore", "cn/lanlan/sextant/SmbStore",
           "cn/lanlan/sextant/L", "cn/lanlan/sextant/Fav",
           "cn/lanlan/sextant/Trash", "cn/lanlan/sextant/TrashActivity",
           "cn/lanlan/sextant/Ops",
           # SMB 用的 MD4：jcifs 要 MD4，Android 没有，自己实现
           "cn/lanlan/sextant/Md4Digest", "cn/lanlan/sextant/MiniCrypto",
           # 1.4.0：标签页、存储分析、内置查看器、校验和、加密压缩包
           "cn/lanlan/sextant/Tabs", "cn/lanlan/sextant/Scanner",
           "cn/lanlan/sextant/AnalyzeActivity", "cn/lanlan/sextant/ViewerActivity",
           "cn/lanlan/sextant/Hash", "cn/lanlan/sextant/ZipCrypt",
           # 1.8.3：存储卷（内部存储 / SD 卡）
           "cn/lanlan/sextant/Volumes")


def dec(b):
    """javac 在中文 Windows 上用 GBK 输出，d8/aapt2 用 UTF-8，两种都试。"""
    for enc in ("utf-8", "gbk"):
        try:
            return b.decode(enc)
        except Exception:
            pass
    return b.decode("utf-8", "replace")


def sh(cmd, **kw):
    if cmd[0].lower().endswith(".bat"):
        cmd = ["cmd", "/c"] + cmd
    r = subprocess.run(cmd, capture_output=True, **kw)
    out = dec(r.stdout or b"")
    err = dec(r.stderr or b"")
    if r.returncode != 0:
        raise RuntimeError("命令失败：%s\n--- stdout ---\n%s\n--- stderr ---\n%s"
                           % (" ".join(cmd), out[-2500:], err[-2500:]))
    return out + err


def stage_sources():
    if os.path.isdir(STAGE):
        shutil.rmtree(STAGE, ignore_errors=True)
    src = os.path.join(STAGE, "src")
    os.makedirs(src)
    for f in sorted(os.listdir(SRC)):
        if f.endswith(".java") or f == "AndroidManifest.xml":
            shutil.copy2(os.path.join(SRC, f), os.path.join(src, f))
    shutil.copytree(os.path.join(SRC, "res"), os.path.join(src, "res"))
    # assets 可有可无：放 LICENSE，让人解包也能查到许可原文
    assets = os.path.join(SRC, "assets")
    if os.path.isdir(assets):
        shutil.copytree(assets, os.path.join(src, "assets"))
    return src


def main():
    os.environ["JAVA_HOME"] = JDK
    os.environ["ANDROID_HOME"] = SDK

    for p in (JAVAC, JAVA, AAPT2, ZIPALIGN, APKSIGNER, R8JAR, ANDROID_JAR, KS):
        if not os.path.exists(p):
            raise SystemExit("缺文件：" + p)

    src = stage_sources()
    work = os.path.join(STAGE, "work")
    os.makedirs(work)

    # 1. manifest 占位符
    man = io.open(os.path.join(src, "AndroidManifest.xml"), encoding="utf-8").read()
    for k, v in (("{PKG}", PKG), ("{VER}", VER), ("{VC}", VC)):
        if k not in man:
            raise SystemExit("manifest 里找不到占位符 " + k)
        man = man.replace(k, v)
    man_path = os.path.join(work, "AndroidManifest.xml")
    io.open(man_path, "w", encoding="utf-8", newline="").write(man)

    # 2. javac
    srcs = sorted(os.path.join(src, f) for f in os.listdir(src) if f.endswith(".java"))
    jars = sorted(os.path.join(LIBS, f) for f in os.listdir(LIBS)
                  if f.endswith(".jar")) if os.path.isdir(LIBS) else []
    cls_dir = os.path.join(work, "classes")
    os.makedirs(cls_dir, exist_ok=True)
    cp = os.pathsep.join([ANDROID_JAR] + jars)
    sh([JAVAC, "-encoding", "UTF-8", "-source", "8", "-target", "8",
        "-Xlint:-options", "-classpath", cp, "-d", cls_dir] + srcs)
    classes = sorted(os.path.join(dp, f)
                     for dp, dn, fn in os.walk(cls_dir) for f in fn
                     if f.endswith(".class"))
    if not classes:
        raise SystemExit("javac 没产出任何 .class")

    # 3. dex：走参数文件，避免 Windows 命令行长度上限
    dex_dir = os.path.join(work, "dex")
    os.makedirs(dex_dir, exist_ok=True)
    argfile = os.path.join(work, "d8args.txt")
    io.open(argfile, "w", encoding="utf-8", newline="").write(
        "".join("%s\n" % c for c in classes + jars))
    sh([JAVA, "-Xmx1g", "-cp", R8JAR, "com.android.tools.r8.D8",
        "--release", "--min-api", MIN_SDK, "--lib", ANDROID_JAR,
        "--output", dex_dir, "@" + argfile])

    # 4. 资源
    res_zip = os.path.join(work, "res.zip")
    sh([AAPT2, "compile", "--dir", os.path.join(src, "res"), "-o", res_zip])

    # 5. link
    base = os.path.join(work, "base.apk")
    link = [AAPT2, "link", "-o", base, "--manifest", man_path,
            "-I", ANDROID_JAR, "--min-sdk-version", MIN_SDK,
            "--target-sdk-version", "34", res_zip]
    assets = os.path.join(src, "assets")
    if os.path.isdir(assets):
        link += ["-A", assets]
    sh(link)

    # 6. 塞 dex（三个库进来后可能不止一个 dex，全都要塞）
    dexs = sorted(f for f in os.listdir(dex_dir) if f.endswith(".dex"))
    if not dexs:
        raise SystemExit("d8 没有产出 dex")
    with zipfile.ZipFile(base, "a", zipfile.ZIP_DEFLATED) as z:
        for n in dexs:
            z.write(os.path.join(dex_dir, n), n)
    if len(dexs) > 1:
        print("  注意：产出了 %d 个 dex（%s）" % (len(dexs), ", ".join(dexs)))

    # 7. 对齐 + 签名
    aligned = os.path.join(work, "aligned.apk")
    sh([ZIPALIGN, "-f", "4", base, aligned])
    signed = os.path.join(work, "%s-v%s.apk" % (FILEBASE, VER))
    sh([APKSIGNER, "sign", "--ks", KS, "--ks-key-alias", KS_ALIAS,
        "--ks-pass", "pass:" + KS_PASS, "--key-pass", "pass:" + KS_PASS,
        "--out", signed, aligned])

    # 8. 自检
    v = sh([APKSIGNER, "verify", "--print-certs", signed])
    badging = sh([AAPT2, "dump", "badging", signed])
    size = os.path.getsize(signed)

    with zipfile.ZipFile(signed) as z:
        blob = z.read("classes.dex")
    got = {n: (n.encode() in blob) for n in CLASSES}

    os.makedirs(OUT, exist_ok=True)
    final = os.path.join(OUT, os.path.basename(signed))
    if os.path.exists(final):
        os.remove(final)
    shutil.copy2(signed, final)

    print("=" * 58)
    print("产物：%s" % final)
    print("体积：{:,} B ({:.1f} KB)".format(size, size / 1024.0))
    for line in badging.splitlines():
        if line.startswith(("package:", "sdkVersion", "targetSdkVersion",
                            "uses-permission", "application-label")):
            print("  " + line.strip())
    print("签名：" + ("OK" if "Signer #1" in v else "FAIL"))
    for n in CLASSES:
        print("  类 %-14s %s" % (n.split("/")[-1], "在" if got[n] else "【缺失】"))
    if not all(got.values()):
        raise SystemExit("有类没进 dex，包不能用")
    return final


if __name__ == "__main__":
    main()
