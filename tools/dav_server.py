# -*- coding: utf-8 -*-
"""最小 WebDAV 服务器，只为了实测 Sextant 的 DavStore。

支持 PROPFIND(Depth 1) / GET / PUT / MKCOL / DELETE / MOVE / OPTIONS。
根目录默认 %TEMP%/davroot，端口 8099，账号 lan / sextant。

不是通用实现，只覆盖 Sextant 会发的那些请求。
"""
import base64
import email.utils
import io
import os
import sys
import threading
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from xml.sax.saxutils import escape

ROOT = os.path.join(os.environ.get("TEMP", "/tmp"), "davroot")
USER, PASS = "lan", "sextant"
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8099


def fs_path(url_path):
    p = urllib.parse.unquote(url_path.split("?")[0])
    p = p.replace("\\", "/")
    while p.startswith("/"):
        p = p[1:]
    full = os.path.normpath(os.path.join(ROOT, p))
    if not full.startswith(os.path.normpath(ROOT)):
        return None
    return full


class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *a):
        sys.stderr.write("%s %s\n" % (self.command, fmt % a))

    # ---------------------------------------------------------- 认证
    def auth_ok(self):
        h = self.headers.get("Authorization", "")
        if not h.startswith("Basic "):
            return False
        try:
            raw = base64.b64decode(h[6:]).decode("utf-8")
        except Exception:
            return False
        return raw == "%s:%s" % (USER, PASS)

    def need_auth(self):
        self.send_response(401)
        self.send_header("WWW-Authenticate", 'Basic realm="dav"')
        self.send_header("Content-Length", "0")
        self.end_headers()

    def body(self):
        n = int(self.headers.get("Content-Length") or 0)
        return self.rfile.read(n) if n else b""

    def send(self, code, data=b"", ctype="text/plain; charset=utf-8"):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        if data:
            self.wfile.write(data)

    # ---------------------------------------------------------- 方法
    def do_OPTIONS(self):
        self.send_response(200)
        self.send_header("DAV", "1")
        self.send_header("Allow", "OPTIONS,GET,PUT,DELETE,PROPFIND,PROPPATCH,MKCOL,COPY,MOVE")
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_PROPFIND(self):
        if not self.auth_ok():
            return self.need_auth()
        p = fs_path(self.path)
        if p is None or not os.path.exists(p):
            return self.send(404, b"not found")
        self.body()
        depth = self.headers.get("Depth", "1")
        items = [p]
        if depth != "0" and os.path.isdir(p):
            try:
                items += [os.path.join(p, n) for n in sorted(os.listdir(p))]
            except Exception:
                pass

        base = urllib.parse.unquote(self.path.split("?")[0])
        if not base.endswith("/"):
            base += "/"

        out = ['<?xml version="1.0" encoding="utf-8"?>',
               '<D:multistatus xmlns:D="DAV:">']
        for f in items:
            name = os.path.basename(f)
            if f == p:
                href = base
            else:
                href = base + urllib.parse.quote(name)
            isdir = os.path.isdir(f)
            if isdir and not href.endswith("/"):
                href += "/"
            try:
                st = os.stat(f)
                mt = email.utils.formatdate(st.st_mtime, usegmt=True)
                size = 0 if isdir else st.st_size
            except Exception:
                mt, size = "", 0
            out.append("<D:response><D:href>%s</D:href><D:propstat><D:prop>"
                       "<D:displayname>%s</D:displayname>"
                       "<D:getcontentlength>%d</D:getcontentlength>"
                       "<D:getlastmodified>%s</D:getlastmodified>"
                       "<D:resourcetype>%s</D:resourcetype>"
                       "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>"
                       % (escape(href), escape(name), size, escape(mt),
                          "<D:collection/>" if isdir else ""))
        out.append("</D:multistatus>")
        data = "".join(out).encode("utf-8")
        self.send_response(207)
        self.send_header("Content-Type", 'application/xml; charset="utf-8"')
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if not self.auth_ok():
            return self.need_auth()
        p = fs_path(self.path)
        if p is None or not os.path.isfile(p):
            return self.send(404, b"not found")
        with open(p, "rb") as f:
            data = f.read()
        self.send(200, data, "application/octet-stream")

    def do_PUT(self):
        if not self.auth_ok():
            return self.need_auth()
        p = fs_path(self.path)
        if p is None:
            return self.send(400, b"bad path")
        data = self.body()
        os.makedirs(os.path.dirname(p), exist_ok=True)
        with open(p, "wb") as f:
            f.write(data)
        self.send(201 if not os.path.exists(p) else 200)

    def do_MKCOL(self):
        if not self.auth_ok():
            return self.need_auth()
        p = fs_path(self.path)
        if p is None:
            return self.send(400, b"bad path")
        self.body()
        if os.path.exists(p):
            return self.send(405, b"exists")
        os.makedirs(p, exist_ok=True)
        self.send(201)

    def do_DELETE(self):
        if not self.auth_ok():
            return self.need_auth()
        p = fs_path(self.path)
        if p is None or not os.path.exists(p):
            return self.send(404, b"not found")
        if os.path.isdir(p):
            import shutil
            shutil.rmtree(p, ignore_errors=True)
        else:
            os.remove(p)
        self.send(204)

    def do_MOVE(self):
        if not self.auth_ok():
            return self.need_auth()
        src = fs_path(self.path)
        dst_hdr = self.headers.get("Destination", "")
        if dst_hdr.startswith("http://") or dst_hdr.startswith("https://"):
            dst_hdr = "/" + dst_hdr.split("/", 3)[3] if dst_hdr.count("/") >= 3 else "/"
        dst = fs_path(dst_hdr)
        if src is None or dst is None or not os.path.exists(src):
            return self.send(404, b"not found")
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        if os.path.exists(dst):
            if os.path.isdir(dst):
                import shutil
                shutil.rmtree(dst, ignore_errors=True)
            else:
                os.remove(dst)
        os.rename(src, dst)
        self.send(201)


def seed():
    os.makedirs(ROOT, exist_ok=True)
    os.makedirs(os.path.join(ROOT, "照片"), exist_ok=True)
    os.makedirs(os.path.join(ROOT, "资料归档"), exist_ok=True)
    files = {
        "说明.txt": "这是 Sextant 的 WebDAV 测试目录。\n",
        "照片/海边.jpg": b"\xff\xd8\xff\xe0" + b"0" * 3000,
        "资料归档/项目方案.pdf": b"%PDF-1.4\n" + b"0" * 4200,
        "资料归档/读书笔记.md": "# 笔记\n".encode("utf-8"),
    }
    for rel, data in files.items():
        p = os.path.join(ROOT, rel.replace("/", os.sep))
        os.makedirs(os.path.dirname(p), exist_ok=True)
        if isinstance(data, str):
            data = data.encode("utf-8")
        with open(p, "wb") as f:
            f.write(data)
    print("根目录：", ROOT)


if __name__ == "__main__":
    seed()
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), H)
    print("WebDAV 起在 http://0.0.0.0:%d  账号 %s / %s" % (PORT, USER, PASS))
    srv.serve_forever()
