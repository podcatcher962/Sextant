"""生成一个 ZipCrypto（传统加密）的 zip，用来测 Sextant 的解密路径。

Python 的 zipfile 只会读、不会写加密条目，所以这里按 PKWARE 那套手工拼：
本地头 + 中央目录 + EOCD，数据先 deflate 再加密。
"""
import os
import struct
import sys
import zlib


def table():
    t = []
    for i in range(256):
        c = i
        for _ in range(8):
            c = (0xEDB88320 ^ (c >> 1)) if (c & 1) else (c >> 1)
        t.append(c)
    return t


T = table()


class Keys(object):
    def __init__(self, pw):
        self.k = [0x12345678, 0x23456789, 0x34567890]
        for c in pw:
            self.update(c)

    def update(self, c):
        k = self.k
        k[0] = ((k[0] >> 8) ^ T[(k[0] ^ c) & 0xFF]) & 0xFFFFFFFF
        k[1] = ((k[1] + (k[0] & 0xFF)) * 134775813 + 1) & 0xFFFFFFFF
        k[2] = ((k[2] >> 8) ^ T[(k[2] ^ (k[1] >> 24)) & 0xFF]) & 0xFFFFFFFF

    def byte(self):
        t = (self.k[2] | 2) & 0xFFFF
        return ((t * (t ^ 1)) >> 8) & 0xFF

    def encrypt(self, data):
        out = bytearray()
        for c in data:
            out.append(c ^ self.byte())
            self.update(c)
        return bytes(out)


def dos_time(mtime):
    import time
    t = time.localtime(mtime)
    d = ((t.tm_year - 1980) << 9) | (t.tm_mon << 5) | t.tm_mday
    s = (t.tm_hour << 11) | (t.tm_min << 5) | (t.tm_sec // 2)
    return d, s


def build(out_path, password, files):
    pw = password.encode("utf-8")
    body = bytearray()
    central = bytearray()
    for path, arc in files:
        data = open(path, "rb").read()
        crc = zlib.crc32(data) & 0xFFFFFFFF
        co = zlib.compressobj(9, zlib.DEFLATED, -15)
        comp = co.compress(data) + co.flush()

        keys = Keys(pw)
        head = bytearray(os.urandom(11))
        head.append((crc >> 24) & 0xFF)
        enc = keys.encrypt(bytes(head)) + keys.encrypt(comp)

        name = arc.encode("utf-8")
        d, s = dos_time(os.path.getmtime(path))
        off = len(body)
        body += struct.pack("<IHHHHHIIIHH", 0x04034B50, 20, 1, 8, s, d,
                            crc, len(enc), len(data), len(name), 0)
        body += name + enc

        central += struct.pack("<IHHHHHHIIIHHHHHII", 0x02014B50, 20, 20, 1, 8,
                               s, d, crc, len(enc), len(data), len(name), 0, 0,
                               0, 0, 0, off)
        central += name

    cd_off = len(body)
    body += central
    body += struct.pack("<IHHHHIIH", 0x06054B50, 0, 0, len(files), len(files),
                        len(central), cd_off, 0)
    open(out_path, "wb").write(bytes(body))
    print("wrote %s  %d bytes  %d files  pass=%s"
          % (out_path, os.path.getsize(out_path), len(files), password))


if __name__ == "__main__":
    out = sys.argv[1]
    pw = sys.argv[2]
    fs = []
    for p in sys.argv[3:]:
        fs.append((p, os.path.basename(p)))
    build(out, pw, fs)
