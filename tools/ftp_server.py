# -*- coding: utf-8 -*-
"""最小 FTP 服务器，只为了实测 Sextant 的 FtpStore。

支持 USER/PASS、TYPE、PASV、MLSD、LIST、RETR、STOR、MKD、RMD、DELE、
RNFR/RNTO、PWD、CWD、SIZE、QUIT。账号 lan / sextant，端口 2121。

不是通用实现：不做 PORT（主动模式）、不做 TLS、不做权限控制。
"""
import os
import socket
import sys
import threading
import time

ROOT = os.path.join(os.environ.get("TEMP", "/tmp"), "ftproot")
USER, PASS = "lan", "sextant"
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 2121
PASV_PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 2122
PASV_HOST = sys.argv[3] if len(sys.argv) > 3 else "127.0.0.1"


def fmt_mlsd(name, path):
    st = os.stat(path)
    kind = "dir" if os.path.isdir(path) else "file"
    mt = time.strftime("%Y%m%d%H%M%S", time.gmtime(st.st_mtime))
    size = 0 if kind == "dir" else st.st_size
    return "type=%s;size=%d;modify=%s; %s\r\n" % (kind, size, mt, name)


def fmt_list(name, path):
    st = os.stat(path)
    isdir = os.path.isdir(path)
    perm = "drwxr-xr-x" if isdir else "-rw-r--r--"
    mt = time.strftime("%b %d %H:%M", time.localtime(st.st_mtime))
    size = 0 if isdir else st.st_size
    return "%s 1 ftp ftp %12d %s %s\r\n" % (perm, size, mt, name)


class Session(threading.Thread):
    def __init__(self, conn, addr):
        threading.Thread.__init__(self, daemon=True)
        self.c = conn
        self.addr = addr
        self.cwd = "/"
        self.pasv = None
        self.ren = None
        self.buf = b""

    def send(self, s):
        self.c.sendall((s + "\r\n").encode("utf-8"))

    def readline(self):
        while b"\r\n" not in self.buf:
            d = self.c.recv(4096)
            if not d:
                return None
            self.buf += d
        line, self.buf = self.buf.split(b"\r\n", 1)
        return line.decode("utf-8", "replace")

    def fs(self, arg):
        p = arg if arg.startswith("/") else (self.cwd.rstrip("/") + "/" + arg)
        p = os.path.normpath(p).replace("\\", "/")
        if not p.startswith("/"):
            p = "/" + p
        full = os.path.normpath(os.path.join(ROOT, p.lstrip("/")))
        if not full.startswith(os.path.normpath(ROOT)):
            return None
        return full

    def data_conn(self):
        if self.pasv is None:
            return None
        self.pasv.settimeout(15)
        d, _ = self.pasv.accept()
        self.pasv.close()
        self.pasv = None
        return d

    def run(self):
        self.send("220 Sextant test FTP")
        while True:
            line = self.readline()
            if line is None:
                break
            sp = line.split(" ", 1)
            cmd = sp[0].upper()
            arg = sp[1] if len(sp) > 1 else ""
            try:
                if cmd == "USER":
                    self.send("331 need password")
                elif cmd == "PASS":
                    self.send("230 logged in" if arg == PASS else "530 wrong password")
                elif cmd == "OPTS":
                    self.send("200 ok")
                elif cmd == "TYPE":
                    self.send("200 type set")
                elif cmd == "PWD":
                    self.send('257 "%s"' % self.cwd)
                elif cmd == "CWD":
                    p = self.fs(arg)
                    if p and os.path.isdir(p):
                        self.cwd = arg if arg.startswith("/") else self.cwd.rstrip("/") + "/" + arg
                        self.send("250 ok")
                    else:
                        self.send("550 no such dir")
                elif cmd == "PASV":
                    # 固定端口 + 固定回报地址：走 adb reverse 时动态端口没法映射，
                    # 而且服务器看到的对端是 127.0.0.1，回真实网段地址反而连不通。
                    if self.pasv is not None:
                        try:
                            self.pasv.close()
                        except Exception:
                            pass
                        self.pasv = None
                    self.pasv = socket.socket()
                    self.pasv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
                    self.pasv.bind(("0.0.0.0", PASV_PORT))
                    self.pasv.listen(4)
                    h = PASV_HOST.split(".")
                    self.send("227 Entering Passive Mode (%s,%s,%s,%s,%d,%d)"
                              % (h[0], h[1], h[2], h[3],
                                 PASV_PORT // 256, PASV_PORT % 256))
                elif cmd in ("MLSD", "LIST"):
                    p = self.fs(arg) if arg else self.fs(self.cwd)
                    if not p or not os.path.isdir(p):
                        self.send("550 no such dir")
                        continue
                    self.send("150 here it comes")
                    d = self.data_conn()
                    if d is None:
                        self.send("425 no data conn")
                        continue
                    for n in sorted(os.listdir(p)):
                        fp = os.path.join(p, n)
                        try:
                            line_out = fmt_mlsd(n, fp) if cmd == "MLSD" else fmt_list(n, fp)
                        except Exception:
                            continue
                        d.sendall(line_out.encode("utf-8"))
                    d.close()
                    self.send("226 done")
                elif cmd == "RETR":
                    p = self.fs(arg)
                    if not p or not os.path.isfile(p):
                        self.send("550 no such file")
                        continue
                    self.send("150 opening")
                    d = self.data_conn()
                    if d is None:
                        self.send("425 no data conn")
                        continue
                    with open(p, "rb") as f:
                        while True:
                            chunk = f.read(65536)
                            if not chunk:
                                break
                            d.sendall(chunk)
                    d.close()
                    self.send("226 transfer ok")
                elif cmd == "STOR":
                    p = self.fs(arg)
                    if not p:
                        self.send("550 bad path")
                        continue
                    self.send("150 ready")
                    d = self.data_conn()
                    if d is None:
                        self.send("425 no data conn")
                        continue
                    os.makedirs(os.path.dirname(p), exist_ok=True)
                    with open(p, "wb") as f:
                        while True:
                            chunk = d.recv(65536)
                            if not chunk:
                                break
                            f.write(chunk)
                    d.close()
                    self.send("226 stored")
                elif cmd == "SIZE":
                    p = self.fs(arg)
                    self.send("213 %d" % os.path.getsize(p) if p and os.path.exists(p)
                              else "550 no such file")
                elif cmd == "MKD":
                    p = self.fs(arg)
                    if not p:
                        self.send("550 bad path")
                        continue
                    os.makedirs(p, exist_ok=True)
                    self.send('257 "%s" created' % arg)
                elif cmd == "RMD":
                    p = self.fs(arg)
                    if p and os.path.isdir(p):
                        os.rmdir(p)
                        self.send("250 removed")
                    else:
                        self.send("550 no such dir")
                elif cmd == "DELE":
                    p = self.fs(arg)
                    if p and os.path.isfile(p):
                        os.remove(p)
                        self.send("250 deleted")
                    else:
                        self.send("550 no such file")
                elif cmd == "RNFR":
                    self.ren = self.fs(arg)
                    self.send("350 send RNTO" if self.ren else "550 no such file")
                elif cmd == "RNTO":
                    p = self.fs(arg)
                    if self.ren and p:
                        os.rename(self.ren, p)
                        self.send("250 renamed")
                    else:
                        self.send("550 rename failed")
                    self.ren = None
                elif cmd == "QUIT":
                    self.send("221 bye")
                    break
                else:
                    self.send("502 not implemented")
            except Exception as e:
                try:
                    self.send("451 %s" % e)
                except Exception:
                    break
        try:
            self.c.close()
        except Exception:
            pass


def seed():
    os.makedirs(ROOT, exist_ok=True)
    os.makedirs(os.path.join(ROOT, "音乐"), exist_ok=True)
    os.makedirs(os.path.join(ROOT, "备份"), exist_ok=True)
    with open(os.path.join(ROOT, "readme.txt"), "wb") as f:
        f.write("FTP 测试目录\n".encode("utf-8"))
    with open(os.path.join(ROOT, "音乐", "片头.m4a"), "wb") as f:
        f.write(b"0" * 9000)
    with open(os.path.join(ROOT, "备份", "资料.zip"), "wb") as f:
        f.write(b"PK" + b"0" * 5000)


if __name__ == "__main__":
    seed()
    srv = socket.socket()
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("0.0.0.0", PORT))
    srv.listen(8)
    print("FTP 起在 %d，账号 %s / %s，根 %s" % (PORT, USER, PASS, ROOT))
    while True:
        conn, addr = srv.accept()
        Session(conn, addr).start()
