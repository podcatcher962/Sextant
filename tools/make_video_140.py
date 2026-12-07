# -*- coding: utf-8 -*-
"""Sextant 1.4.0 竖屏功能片（1080x1920 / 30fps / 约 77 秒）。

Pillow 逐帧 → ffmpeg 管道。浅色底，手机壳里的截图全部来自真机，
且与画面上的数字对得上（示例目录：375 MB / 7 组重复 / 173 MB）。
"""
import os
import sys

sys.path.insert(0, r'D:\Workbuddy\_tools\templates')

from PIL import Image, ImageChops, ImageDraw, ImageFilter

from video_kit import (FPS, H, W, VideoWriter, chip, clamp01, font,
                       gradient_bg, paste, smooth, text_img)

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SHOTS = os.path.join(ROOT, 'shots')
OUT = os.path.join(ROOT, 'video')

# ---------------------------------------------------------------- 配色
BG_TOP = (248, 250, 253)
BG_BOT = (227, 236, 248)
INK = (26, 32, 42)
SUB = (104, 114, 130)
ACCENT = (36, 108, 198)
ACCENT_D = (23, 74, 140)
AMBER = (196, 116, 28)
WHITE = (255, 255, 255)
CARD = (255, 255, 255)
MAXW = 918          # 左侧起点 90 + 918 = 1008，右边留 72


# ---------------------------------------------------------------- 底图
def make_bg():
    """淡渐变 + 静态细噪点。纯渐变在低码率下会把宏块边界显出来。"""
    base = gradient_bg(W, H, BG_TOP, BG_BOT).convert('RGB')
    n = Image.effect_noise((W, H), 4).convert('RGB')
    return ImageChops.add(base, n, scale=1, offset=-128)


BASE = make_bg().convert('RGBA')

# ---------------------------------------------------------------- 文字
_F = {}


def T(txt, size, bold=False, color=INK):
    key = (txt, size, bold, color)
    got = _F.get(key)
    if got is None:
        got = text_img(txt, font(size, bold), color)
        _F[key] = got
    return got


PUNCT = '，。、；：！？）】》」』…%'


def wrap(text, size, bold=False, maxw=MAXW):
    """按像素宽断行（中文没有空格，逐字累加）。

    收尾标点不许被挤到下一行单独成行：碰到 PUNCT 就跟着上一行走，
    最多超出 maxw 一个字的宽度（918 + 42 < 1080，仍在画面内）。
    """
    fnt = font(size, bold)
    out, cur = [], ''
    for ch in text:
        if cur and fnt.getlength(cur + ch) > maxw and ch not in PUNCT:
            out.append(cur)
            cur = ch
        else:
            cur += ch
    if cur:
        out.append(cur)
    return out


# ---------------------------------------------------------------- 入场
def elem(layer, img, xy, t, delay=0.0, dur=0.45, dy=26, op=1.0):
    k = smooth(clamp01((t - delay) / dur))
    if k <= 0.001:
        return
    paste(layer, img, (int(xy[0]), int(xy[1] + (1 - k) * dy)), op * k)


def center_x(img, x=0, w=W):
    return x + (w - img.width) // 2


def block(layer, text, x, y, t, delay=0.0, size=42, color=SUB, bold=False,
          lh=62, step=0.14, dy=18):
    for i, s in enumerate(wrap(text, size, bold)):
        elem(layer, T(s, size, bold, color), (x, y + i * lh), t, delay + i * step, 0.4, dy)


def multi(layer, rows, x, y, t, delay=0.0, size=42, color=SUB, lh=62, step=0.14):
    """多行 = 人工断好的几行，不再自动折。"""
    for i, s in enumerate(rows):
        if font(size).getlength(s) > 1000:
            raise SystemExit('这行太长会被裁掉：%s' % s)
        elem(layer, T(s, size, False, color), (x, y + i * lh), t, delay + i * step, 0.4, 18)


# ---------------------------------------------------------------- 手机壳
ASP = 1004.0 / 2061.0


def load_shot(name, mode='top'):
    im = Image.open(os.path.join(SHOTS, name)).convert('RGB')
    sw, sh = im.size
    want = int(round(sw / ASP))
    if mode == 'fit':
        sc = want / float(sh)
        nw, nh = int(sw * sc), int(sh * sc)
        canvas = Image.new('RGB', (sw, want), (0, 0, 0))
        canvas.paste(im.resize((nw, nh), Image.LANCZOS), ((sw - nw) // 2, (want - nh) // 2))
        return canvas
    if sh >= want:
        return im.crop((0, 0, sw, want))
    canvas = Image.new('RGB', (sw, want), (255, 255, 255))
    canvas.paste(im, (0, 0))
    return canvas


def phone(shot, target_h, bez=12):
    tw = int(round(target_h * ASP))
    shot = shot.resize((tw, target_h), Image.LANCZOS)
    r = int(tw * 0.075)
    fw, fh = tw + bez * 2, target_h + bez * 2
    frame = Image.new('RGBA', (fw, fh), (0, 0, 0, 0))
    d = ImageDraw.Draw(frame)
    d.rounded_rectangle([0, 0, fw - 1, fh - 1], radius=r + bez, fill=(255, 255, 255, 255))
    mask = Image.new('L', (tw, target_h), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, tw - 1, target_h - 1], radius=r, fill=255)
    frame.paste(shot, (bez, bez), mask)
    d.rounded_rectangle([0, 0, fw - 1, fh - 1], radius=r + bez,
                        outline=(214, 224, 238, 255), width=2)
    return frame


def with_shadow(img, blur=34, alpha=52, dy=16):
    a = img.split()[3].point(lambda v: min(255, int(v * alpha / 255)))
    sh = Image.new('RGBA', (img.width + blur * 4, img.height + blur * 4), (0, 0, 0, 0))
    sh.paste(Image.new('RGBA', img.size, (26, 52, 96, 255)), (blur * 2, blur * 2), a)
    return sh.filter(ImageFilter.GaussianBlur(blur)), blur * 2, blur * 2 + dy


PH = {}
for _k, (_f, _m) in {'tabs': ('tabs.png', 'top'),
                     'analyze': ('analyze.png', 'top'),
                     'dup': ('dup.png', 'top'),
                     'viewer': ('viewer.png', 'fit')}.items():
    _shot = load_shot(_f, _m)
    for _h in (940, 900, 760):
        _ph = phone(_shot, _h)
        PH[(_k, _h)] = (_ph,) + with_shadow(_ph)


def drop_phone(layer, key, hgt, t, y, delay=0.55, dur=0.75, op=1.0):
    ph, sh, ox, oy = PH[(key, hgt)]
    k = smooth(clamp01((t - delay) / dur))
    if k <= 0.001:
        return
    x = (W - ph.width) // 2
    yy = int(y + (1 - k) * 140)
    paste(layer, sh, (x - ox, yy - oy), 0.9 * op * k)
    paste(layer, ph, (x, yy), op * k)


def kicker(layer, num, t):
    c = chip(num, font(40, True), WHITE, ACCENT)
    elem(layer, c, (90, 176), t, 0.05, 0.4, 14)


def title_of(layer, text, t):
    elem(layer, T(text, 84, True, INK), (90, 250), t, 0.1, 0.45, 26)


def hero(layer, big, side, t, y):
    """一行大数字 + 右侧说明，基线对齐。"""
    b = T(big, 92, True, AMBER)
    elem(layer, b, (90, y), t, 0.5, 0.5, 24)
    s = T(side, 34, False, SUB)
    elem(layer, s, (90 + b.width + 26, y + b.height - s.height - 10), t, 0.62, 0.45, 16)


def caption(layer, text, t, y=1662, delay=1.2):
    for i, s in enumerate(wrap(text, 38)):
        elem(layer, T(s, 38, False, INK), (90, y + i * 54), t, delay + i * 0.12, 0.45, 16)


# ---------------------------------------------------------------- 开场
def s_open(layer, t):
    tag = T('v1.4.0', 40, False, ACCENT)
    elem(layer, tag, (center_x(tag), 286), t, 0.15, 0.4, 16)

    title = T('Sextant', 168, True, INK)
    elem(layer, title, (center_x(title), 366), t, 0.25, 0.6, 38)

    sub = T('一个不到 1 MB 的安卓文件管理器', 46, False, SUB)
    elem(layer, sub, (center_x(sub), 588), t, 0.55, 0.45, 20)

    k = smooth(clamp01((t - 0.7) / 0.6))
    if k > 0:
        ln = Image.new('RGBA', (int(320 * k) + 1, 4), ACCENT + (255,))
        paste(layer, ln, (center_x(ln), 700), 1.0)

    imgs, width = [], 0
    for txt in ('无广告', '不上传', '界面全自绘'):
        c = chip(txt, font(38, True), ACCENT, (232, 240, 252), padx=26, pady=14)
        imgs.append(c)
        width += c.width + 16
    x = (W - (width - 16)) // 2
    for i, c in enumerate(imgs):
        elem(layer, c, (x, 744), t, 0.85 + i * 0.14, 0.4, 18)
        x += c.width + 16

    drop_phone(layer, 'tabs', 760, t, 880, 1.0, 0.85)

    foot = T('今天做完的六件事', 34, False, SUB)
    elem(layer, foot, (center_x(foot), 1760), t, 1.5, 0.5, 14)


# ---------------------------------------------------------------- 01 多标签
def s_tabs(layer, t):
    kicker(layer, '01', t)
    title_of(layer, '多标签页', t)
    multi(layer, ['左边一页留源目录，右边一页去目标目录，',
                  '搬文件不用一层层按返回。'], 90, 372, t, 0.3)
    drop_phone(layer, 'tabs', 940, t, 620, 0.55, 0.8)
    caption(layer, '开的页记在本地，下次打开还是那几页', t, 1660, 1.15)


# ---------------------------------------------------------------- 02 存储分析
def s_analyze(layer, t):
    kicker(layer, '02', t)
    title_of(layer, '存储分析', t)
    block(layer, '递归扫一遍，谁最占地方一眼看出。', 90, 372, t, 0.3)
    hero(layer, '50 秒', '整盘 284 GB · 6.4 万个文件', t, 512)
    drop_phone(layer, 'analyze', 900, t, 646, 0.8, 0.8)
    caption(layer, '点文件夹继续往下钻，随时可以停', t, 1660, 1.35)


# ---------------------------------------------------------------- 03 重复文件
def s_dup(layer, t):
    kicker(layer, '03', t)
    title_of(layer, '重复文件', t)
    multi(layer, ['先比大小，再看头 64 KB，最后整份 SHA-256。',
                  '三道全过才算重复。'], 90, 372, t, 0.3)
    hero(layer, '173 MB', '7 组重复 · 三道筛，不误报', t, 512)
    drop_phone(layer, 'dup', 900, t, 646, 0.8, 0.8)
    caption(layer, '一组只留第一份，其余进回收站', t, 1660, 1.35)


# ---------------------------------------------------------------- 04 看图
def s_view(layer, t):
    kicker(layer, '04', t)
    title_of(layer, '内置看图', t)
    multi(layer, ['双指缩放、双击放大，',
                  '左右滑翻同目录的下一张，不跳出应用。'], 90, 372, t, 0.3)
    drop_phone(layer, 'viewer', 940, t, 560, 0.5, 0.8)
    caption(layer, '4000×3000 不 OOM · 按 EXIF 转正 · 文本自动认编码', t, 1660, 1.1)


# ---------------------------------------------------------------- 05 其他
REST = [
    ('带密码的 ZIP / RAR', '问一次密码就解；ZIP 按中央目录自己解，不靠系统库'),
    ('校验和', 'SHA-256，跟设备自带的 sha256sum 逐位一致'),
    ('全局搜索', '范围胶囊切到「全部存储」，最多列 900 条'),
    ('回收站', '删除先入回收站，7 天内可以还原'),
    ('批量重命名', '{name} {n} {ext}，输入时实时预览前三条'),
    ('网络存储', 'SMB / WebDAV / FTP / SFTP，账号只存本机'),
    ('中英双语 + 深色三档', '顶栏一键切换，所有界面文字两套'),
]


def s_rest(layer, t):
    kicker(layer, '05', t)
    title_of(layer, '还有这些', t)

    y = 404
    for i, (name, det) in enumerate(REST):
        card = Image.new('RGBA', (900, 164), (0, 0, 0, 0))
        d = ImageDraw.Draw(card)
        d.rounded_rectangle([0, 0, 899, 163], radius=22, fill=CARD + (255,),
                            outline=(222, 231, 244, 255), width=2)
        d.rounded_rectangle([0, 26, 7, 137], radius=4, fill=ACCENT + (255,))
        d.text((38, 26), name, font=font(44, True), fill=INK + (255,))
        d.text((38, 92), det, font=font(31), fill=SUB + (255,))
        elem(layer, card, (90, y), t, 0.45 + i * 0.62, 0.42, 26)
        y += 180

    foot = T('以上全部，装进 805 KB', 34, False, SUB)
    elem(layer, foot, (center_x(foot), 1730), t, 4.85, 0.5, 14)


# ---------------------------------------------------------------- 收尾
def s_end(layer, t):
    big = T('805 KB', 190, True, INK)
    elem(layer, big, (center_x(big), 610), t, 0.15, 0.6, 34)

    k = smooth(clamp01((t - 0.5) / 0.5))
    if k > 0:
        ln = Image.new('RGBA', (int(big.width * k) + 1, 6), AMBER + (255,))
        paste(layer, ln, (center_x(big), 842), 1.0)

    l1 = T('无广告 · 不上传 · 平时不联网', 46, False, INK)
    elem(layer, l1, (center_x(l1), 932), t, 0.75, 0.5, 20)
    l2 = T('只有点「检查更新」时发一次 GET，不带标识', 34, False, SUB)
    elem(layer, l2, (center_x(l2), 1010), t, 0.95, 0.5, 18)
    l3 = T('界面全部现画，不依赖第三方 UI 库', 34, False, SUB)
    elem(layer, l3, (center_x(l3), 1064), t, 1.1, 0.5, 18)

    # 不写网址：平台会把画面里的域名当引流，直接限流
    url = chip('开源 · MIT 许可', font(38, True), WHITE, ACCENT_D,
               padx=34, pady=16)
    elem(layer, url, (center_x(url), 1190), t, 1.35, 0.5, 20)

    other = T('今天另一件：夜车厢 1.10.0 · 网络位置支持 SMB 共享', 34, False, SUB)
    elem(layer, other, (center_x(other), 1354), t, 1.7, 0.5, 16)


# ---------------------------------------------------------------- 渲染
SCENES = [
    (s_open, 5.2),
    (s_tabs, 11.0),
    (s_analyze, 11.5),
    (s_dup, 11.5),
    (s_view, 10.0),
    (s_rest, 13.6),
    (s_end, 8.5),
]


def main():
    os.makedirs(OUT, exist_ok=True)
    OV = 0.30                       # 交叠时长：后一段提前开始，直接溶进前一段
    starts, acc = [], 0.0
    for _, d in SCENES:
        starts.append(acc)
        acc += d - OV
    total_sec = acc + OV            # 最后一段不再扣
    total = int(round(total_sec * FPS))

    path = os.path.join(OUT, 'Sextant-1.4.0.mp4')
    print('总帧数 %d（约 %.1f 秒）' % (total, total / float(FPS)))

    def scene_frame(idx, t):
        layer = Image.new('RGBA', (W, H), (0, 0, 0, 0))
        SCENES[idx][0](layer, t)
        sc = BASE.copy()
        sc.alpha_composite(layer)
        return sc

    with VideoWriter(path, total=total, crf=17, preset='medium') as vw:
        for i in range(total):
            T = i / float(FPS)
            out = BASE
            for idx, (fn, d) in enumerate(SCENES):
                s = starts[idx]
                if T < s - 0.001 or T >= s + d:
                    continue
                t = T - s
                sc = scene_frame(idx, t)
                if t < OV and idx > 0:
                    # 前一段溶出，本段溶入
                    w = smooth(clamp01(t / OV))
                    out = Image.blend(out, sc, w)
                else:
                    out = sc
            vw.write(out.convert('RGB'))
    print('\n写出', path, os.path.getsize(path), 'bytes')


if __name__ == '__main__':
    main()
