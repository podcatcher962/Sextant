# -*- coding: utf-8 -*-
"""一次性截齐介绍片要用的界面（浅色）。

中文路径不能直接经 adb 命令行传（会按本地代码页转坏），
这里把路径写成八进制转义，让手机端的 sh 自己 printf 出来。
"""
import os
import subprocess
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SHOTS = os.path.join(ROOT, 'shots')


def octs(s):
    return ''.join('\\%03o' % b for b in s.encode('utf-8'))


def P(path):
    """远端 shell 展开成真 UTF-8 路径"""
    return '"$(printf "%s")"' % octs(path)


def shot(name, args, wait=5.0):
    subprocess.run(['adb', 'shell', 'am force-stop cn.lanlan.sextant'],
                   capture_output=True)
    p = subprocess.run(['adb', 'shell',
                        'am start -n cn.lanlan.sextant/.MainActivity ' + args],
                       capture_output=True)
    err = p.stderr.decode('utf-8', 'replace').strip()
    if 'Error' in err or 'Exception' in err:
        print('  启动报错', err[:160])
    time.sleep(wait)
    subprocess.run(['adb', 'shell', 'screencap -p /sdcard/_shot.png'],
                   capture_output=True)
    subprocess.run(['adb', 'pull', '/sdcard/_shot.png',
                    os.path.join(SHOTS, name)], capture_output=True)
    print('%-22s %8d B' % (name, os.path.getsize(os.path.join(SHOTS, name))))


DIR = '/sdcard/smp'
NOTE = DIR + '/雾川笔记.txt'
ZIP = DIR + '/旅行照片.zip'
TAR = DIR + '/雾川资料.tar.gz'
JPG = DIR + '/湖边.jpg'

tasks = [
    ('v161-list.png', '--es dir %s' % DIR, 7),
    ('v161-multi.png', '--es dir %s --ei select 3 --ez selmenu true' % DIR, 9),
    ('v161-text.png', '--es page text --es path %s' % P(NOTE), 6),
    ('v161-cat.png', '--es cat doc', 7),
    ('v161-zip.png', '--es page zip --es path %s' % P(ZIP), 6),
    ('v161-tar.png', '--es page zip --es path %s' % P(TAR), 6),
    ('v161-search.png', '--es dir %s --es search mp4' % DIR, 6),
    ('v161-analyze.png', '--es page analyze --es path %s' % DIR, 9),
    ('v161-view.png', '--es page view --es path %s' % P(JPG), 6),
    ('v161-hist.png', '--ez hist true', 7),
    ('v161-about.png', '--es page about --ez atend true', 6),
]

only = sys.argv[1:] if len(sys.argv) > 1 else None
for name, args, wait in tasks:
    if only and name not in only:
        continue
    shot(name, args, wait)
