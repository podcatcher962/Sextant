# -*- coding: utf-8 -*-
"""Sextant 1.6.1 完整功能介绍片（1080x1920 / 30fps / 约 86 秒）。

浅色底 + 手机壳 + 真机截图。画面里不出现任何网址与域名，
只写「开源」不含链接，避免平台判成站外引流。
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
BG_BOT = (226, 235, 248)
INK = (26, 32, 42)
SUB = (100, 111, 128)
ACCENT = (36, 108, 198)
ACCENT_D = (23, 74, 140)
AMBER = (188, 108, 26)
GREEN = (32, 122, 92)
WHITE = (255, 255, 255)
CARD = (255, 255, 255)
MAXW = 900


def make_bg():
    """淡渐变 + 静态细噪点：纯渐变在低码率下会把宏块边界显出来。"""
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


def elem(layer, img, xy, t, delay=0.0, dur=0.45, dy=26, op=1.0):
    k = smooth(clamp01((t - delay) / dur))
    if k <= 0.001:
        return
    paste(layer, img, (int(xy[0]), int(xy[1] + (1 - k) * dy)), op * k)


def center_x(img, x=0, w=W):
    return x + (w - img.width) // 2


def block(layer, text, x, y, t, delay=0.0, size=42, color=SUB, bold=False,
          lh=58, step=0.13, dy=18):
    for i, s in enumerate(wrap(text, size, bold)):
        elem(layer, T(s, size, bold, color), (x, y + i * lh), t, delay + i * step, 0.4, dy)


def multi(layer, rows, x, y, t, delay=0.0, size=42, color=SUB, lh=62, step=0.14):
    for i, s in enumerate(rows):
        if font(size).getlength(s) > 1000:
            raise SystemExit('这行太长会被裁掉：%s' % s)
        elem(layer, T(s, size, False, color), (x, y + i * lh), t, delay + i * step, 0.4, 18)


# ---------------------------------------------------------------- 手机壳
ASP = 1004.0 / 2061.0


def load_shot(name, cut=(100, 100)):
    """裁掉状态栏与底部导航栏，再补成手机比例。"""
    im = Image.open(os.path.join(SHOTS, name)).convert('RGB')
    sw, sh = im.size
    top, bot = cut
    im = im.crop((0, top, sw, sh - bot))
    sw, sh = im.size
    want = int(round(sw / ASP))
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
                        outline=(212, 223, 238, 255), width=2)
    return frame


def with_shadow(img, blur=34, alpha=52, dy=16):
    a = img.split()[3].point(lambda v: min(255, int(v * alpha / 255)))
    sh = Image.new('RGBA', (img.width + blur * 4, img.height + blur * 4), (0, 0, 0, 0))
    sh.paste(Image.new('RGBA', img.size, (26, 52, 96, 255)), (blur * 2, blur * 2), a)
    return sh.filter(ImageFilter.GaussianBlur(blur)), blur * 2, blur * 2 + dy


PH = {}
for _k, _f in {'tabs': 'v161-tabs.png',
               'multi': 'v161-multi.png',
               'text': 'v161-text.png',
               'zip': 'v161-zip.png'}.items():
    _shot = load_shot(_f)
    for _h in (940, 880, 820, 760):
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
    elem(layer, c, (90, 168), t, 0.05, 0.4, 14)


def title_of(layer, text, t):
    elem(layer, T(text, 82, True, INK), (90, 240), t, 0.1, 0.45, 26)


def caption(layer, text, t, y=1672, delay=1.15):
    for i, s in enumerate(wrap(text, 35)):
        elem(layer, T(s, 35, False, SUB), (90, y + i * 50), t, delay + i * 0.12, 0.45, 16)


def table_row(layer, k, v, y, t, delay, kw=300, vs=40):
    """左标签右说明的一行，标签用强调色，说明用正文色。"""
    a = T(k, vs, True, ACCENT_D)
    elem(layer, a, (90, y), t, delay, 0.4, 16)
    b = T(v, vs, False, INK)
    elem(layer, b, (90 + kw, y + 4), t, delay + 0.12, 0.42, 16)


# ---------------------------------------------------------------- 开场
def s_open(layer, t):
    tag = T('v1.6.1 · 完整功能介绍', 38, False, ACCENT)
    elem(layer, tag, (center_x(tag), 268), t, 0.15, 0.4, 16)

    title = T('Sextant', 168, True, INK)
    elem(layer, title, (center_x(title), 348), t, 0.25, 0.6, 38)

    sub = T('一个 836 KB 的安卓文件管理器', 46, False, SUB)
    elem(layer, sub, (center_x(sub), 572), t, 0.55, 0.45, 20)

    k = smooth(clamp01((t - 0.7) / 0.6))
    if k > 0:
        ln = Image.new('RGBA', (int(300 * k) + 1, 4), ACCENT + (255,))
        paste(layer, ln, (center_x(ln), 682), 1.0)

    imgs, width = [], 0
    for txt in ('无广告', '不上传', '界面全自绘'):
        c = chip(txt, font(37, True), ACCENT, (230, 239, 252), padx=26, pady=14)
        imgs.append(c)
        width += c.width + 16
    x = (W - (width - 16)) // 2
    for i, c in enumerate(imgs):
        elem(layer, c, (x, 726), t, 0.85 + i * 0.13, 0.4, 18)
        x += c.width + 16

    drop_phone(layer, 'tabs', 820, t, 848, 1.0, 0.85)

    foot = T('浏览、查找、查看、解压、传输，一次讲完', 33, False, SUB)
    elem(layer, foot, (center_x(foot), 1772), t, 1.5, 0.5, 14)


# ---------------------------------------------------------------- 01 浏览
def s_browse(layer, t):
    kicker(layer, '01', t)
    title_of(layer, '每天都会碰到的那几步', t)
    multi(layer, ['多标签：一页留在源目录，一页去目标目录，',
                  '搬文件不用一级级按返回。'], 90, 362, t, 0.3, 40, SUB, 58)
    drop_phone(layer, 'tabs', 880, t, 566, 0.5, 0.8)
    caption(layer, '排序按文件夹各记各的 · 退出回来还停在原来那一项', t, 1628, 1.05)


# ---------------------------------------------------------------- 02 找
FIND = [
    ('搜索', '当前文件夹，或者一整个存储，边打边出结果'),
    ('分类浏览', '图片 / 视频 / 音频 / 文档 / 下载，走媒体库不遍历目录'),
    ('重复文件', '先比大小、再比头 64 KB、最后整份 SHA-256'),
    ('校验和', 'SHA-256，一次最多 8 个，算完可以整段复制'),
]


def s_find(layer, t):
    kicker(layer, '02', t)
    title_of(layer, '东西多的时候，找得到', t)

    # 整盘实测：三个数字横排，比一张塞满目录名的截图干净
    nums = [('284 GB', '整盘'), ('63,978', '个文件'), ('107', '个文件夹')]
    for i, (n, lab) in enumerate(nums):
        a = T(n, 74, True, AMBER)
        elem(layer, a, (90 + i * 318, 380), t, 0.32 + i * 0.13, 0.45, 24)
        b = T(lab, 31, False, SUB)
        elem(layer, b, (90 + i * 318, 380 + a.height + 4), t, 0.44 + i * 0.13, 0.4, 16)

    y = 690
    for i, (k, v) in enumerate(FIND):
        card = Image.new('RGBA', (900, 186), (0, 0, 0, 0))
        d = ImageDraw.Draw(card)
        d.rounded_rectangle([0, 0, 899, 185], radius=22, fill=CARD + (255,),
                            outline=(222, 231, 244, 255), width=2)
        d.rounded_rectangle([0, 28, 7, 157], radius=4, fill=ACCENT + (255,))
        d.text((38, 28), k, font=font(42, True), fill=INK + (255,))
        d.text((38, 96), v, font=font(29), fill=SUB + (255,))
        elem(layer, card, (90, y), t, 0.5 + i * 0.42, 0.42, 26)
        y += 202

    caption(layer, '整盘扫完按占地方大小排，中途随时能停', t, 1652, 2.0)


# ---------------------------------------------------------------- 03 看与改
def s_edit(layer, t):
    kicker(layer, '03', t)
    title_of(layer, '看完还能改', t)
    multi(layer, ['文本直接改、直接存；',
                  '写回时用的还是读进来那套编码。'], 90, 362, t, 0.3, 40, SUB, 58)
    drop_phone(layer, 'text', 880, t, 566, 0.5, 0.8)
    caption(layer, 'UTF-8 和 GBK 都记着，中文不会变乱码', t, 1628, 1.05)


# ---------------------------------------------------------------- 04 压缩包
def s_arc(layer, t):
    kicker(layer, '04', t)
    title_of(layer, '压缩包不用先解压', t)
    multi(layer, ['ZIP、RAR、TAR、tar.gz 点开就能看里面有什么，',
                  '要的话再解到旁边。'], 90, 362, t, 0.3, 40, SUB, 58)
    drop_phone(layer, 'zip', 880, t, 566, 0.5, 0.8)
    caption(layer, '带密码的问一次密码 · 带 ../ 的条目会被挡掉', t, 1628, 1.05)


# ---------------------------------------------------------------- 05 动手
def s_move(layer, t):
    kicker(layer, '05', t)
    title_of(layer, '真要动文件的时候', t)
    multi(layer, ['复制、移动、整批重命名、算校验和；',
                  '删掉的先进回收站，七天之内还能捞回来。'], 90, 362, t, 0.3, 40, SUB, 58)
    drop_phone(layer, 'multi', 880, t, 566, 0.5, 0.8)
    caption(layer, '同名问一句「都留 / 覆盖 / 跳过」，整批带进度', t, 1628, 1.05)


# ---------------------------------------------------------------- 06 连起来
LINK = [
    ('网络存储', 'SMB / WebDAV / FTP / SFTP，四种都是一套手感'),
    ('发送到电脑', '多选之后直接局域网直传，不用先去相册挑一遍'),
    ('用夜车厢打开', '音频选中就能起播，不写进它的曲库'),
    ('用言札转写', '同一个文件，直接送去做文字'),
    ('入口不长在没装的地方', '对方没装或版本不够，这一条就不出现'),
]


def s_link(layer, t):
    kicker(layer, '06', t)
    title_of(layer, '和别的机器、别的软件', t)

    y = 380
    for i, (name, det) in enumerate(LINK):
        card = Image.new('RGBA', (900, 168), (0, 0, 0, 0))
        d = ImageDraw.Draw(card)
        d.rounded_rectangle([0, 0, 899, 167], radius=22, fill=CARD + (255,),
                            outline=(222, 231, 244, 255), width=2)
        d.rounded_rectangle([0, 26, 7, 141], radius=4, fill=ACCENT + (255,))
        d.text((38, 26), name, font=font(43, True), fill=INK + (255,))
        d.text((38, 94), det, font=font(30), fill=SUB + (255,))
        elem(layer, card, (90, y), t, 0.4 + i * 0.55, 0.42, 26)
        y += 196

    caption(layer, '账号和口令只存在本机，不上传', t, 1470, 3.2)


# ---------------------------------------------------------------- 07 对照
ROWS = [
    ('体积', '836 KB，差不多是同类的十分之一'),
    ('广告 / 统计', '都没有，也没有开屏'),
    ('网络盘', 'SMB、WebDAV、FTP、SFTP 全在手边'),
    ('压缩包', 'ZIP、RAR、TAR 都能看，加密的也能解'),
    ('中文', '界面原生双语，深色三档都做了'),
    ('自家软件', '能和本机上的几个工具直接对接'),
]


def s_compare(layer, t):
    kicker(layer, '07', t)
    title_of(layer, '它凭什么占你一个位置', t)
    y = 380
    for i, (k, v) in enumerate(ROWS):
        table_row(layer, k, v, y, t, 0.32 + i * 0.44, kw=238, vs=33)
        y += 128

    k = smooth(clamp01((t - 3.2) / 0.5))
    if k > 0:
        ln = Image.new('RGBA', (int(900 * k) + 1, 2), (208, 219, 235, 255))
        paste(layer, ln, (90, 1200), 1.0)

    l1 = T('不是功能最多的那个，', 34, False, SUB)
    elem(layer, l1, (90, 1252), t, 3.3, 0.45, 16)
    l2 = T('是不用挑设置、装上就能用的那个。', 34, False, INK)
    elem(layer, l2, (90, 1306), t, 3.45, 0.45, 16)

    width = 0
    chips = []
    for txt in ('无广告', '不上传', '中英双语'):
        c = chip(txt, font(33, True), ACCENT, (230, 239, 252), padx=24, pady=13)
        chips.append(c)
        width += c.width + 16
    x = (W - (width - 16)) // 2
    for i, c in enumerate(chips):
        elem(layer, c, (x, 1424), t, 3.7 + i * 0.12, 0.4, 16)
        x += c.width + 16


# ---------------------------------------------------------------- 收尾
def s_end(layer, t):
    big = T('836 KB', 188, True, INK)
    elem(layer, big, (center_x(big), 640), t, 0.15, 0.6, 34)

    k = smooth(clamp01((t - 0.5) / 0.5))
    if k > 0:
        ln = Image.new('RGBA', (int(big.width * k) + 1, 6), AMBER + (255,))
        paste(layer, ln, (center_x(ln), 870), 1.0)

    l1 = T('无广告 · 不上传 · 平时不联网', 46, False, INK)
    elem(layer, l1, (center_x(l1), 960), t, 0.75, 0.5, 20)
    l2 = T('只有你自己点「检查更新」时发一次请求', 33, False, SUB)
    elem(layer, l2, (center_x(l2), 1038), t, 0.95, 0.5, 18)
    l3 = T('界面全部现画，不依赖第三方界面库', 33, False, SUB)
    elem(layer, l3, (center_x(l3), 1092), t, 1.1, 0.5, 18)

    c = chip('接下来听你的反馈', font(38, True), WHITE, ACCENT_D, padx=34, pady=16)
    elem(layer, c, (center_x(c), 1210), t, 1.4, 0.5, 20)

    l4 = T('想加什么、哪里别扭，评论区说一声', 33, False, SUB)
    elem(layer, l4, (center_x(l4), 1370), t, 1.75, 0.5, 16)

    sign = T('Sextant · 1.6.1', 38, False, (150, 162, 178))
    elem(layer, sign, (center_x(sign), 1600), t, 2.0, 0.5, 12)


# ---------------------------------------------------------------- 渲染
SCENES = [
    (s_open, 5.6),
    (s_browse, 10.6),
    (s_find, 10.6),
    (s_edit, 10.2),
    (s_arc, 9.6),
    (s_move, 9.6),
    (s_link, 11.4),
    (s_compare, 11.6),
    (s_end, 8.4),
]


def main():
    os.makedirs(OUT, exist_ok=True)
    OV = 0.30
    starts, acc = [], 0.0
    for _, d in SCENES:
        starts.append(acc)
        acc += d - OV
    total_sec = acc + OV
    total = int(round(total_sec * FPS))

    path = os.path.join(OUT, 'Sextant-1.6.1-介绍.mp4')
    print('总帧数 %d（约 %.1f 秒）' % (total, total / float(FPS)))

    def scene_frame(idx, t):
        layer = Image.new('RGBA', (W, H), (0, 0, 0, 0))
        SCENES[idx][0](layer, t)
        sc = BASE.copy()
        sc.alpha_composite(layer)
        return sc

    with VideoWriter(path, total=total, crf=17, preset='medium') as vw:
        for i in range(total):
            T0 = i / float(FPS)
            out = BASE
            for idx, (fn, d) in enumerate(SCENES):
                s = starts[idx]
                if T0 < s - 0.001 or T0 >= s + d:
                    continue
                t = T0 - s
                sc = scene_frame(idx, t)
                if t < OV and idx > 0:
                    w = smooth(clamp01(t / OV))
                    out = Image.blend(out, sc, w)
                else:
                    out = sc
            vw.write(out.convert('RGB'))
    print('写出', path, os.path.getsize(path), 'bytes')


if __name__ == '__main__':
    main()
