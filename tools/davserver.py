#!/usr/bin/env python3
# 本地联调用：起一个只支持 GET/PUT/MKCOL/PROPFIND + Basic 认证的小 WebDAV。
# 用法：python3 tools/davserver.py 8765   （默认账号 u / p，根目录 ~/davroot）
"""极简 WebDAV 测试服务：GET / PUT / MKCOL / PROPFIND，Basic 认证。"""
import base64, os, sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import unquote

ROOT = os.path.expanduser("~/davroot")
USER, PASS = "u", "p"

class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    def _auth(self):
        h = self.headers.get("Authorization", "")
        if not h.startswith("Basic "):
            return False
        try:
            u, p = base64.b64decode(h[6:]).decode().split(":", 1)
        except Exception:
            return False
        return u == USER and p == PASS

    def _need_auth(self):
        self.send_response(401)
        self.send_header("WWW-Authenticate", 'Basic realm="dav"')
        self.send_header("Content-Length", "0")
        self.end_headers()

    def _path(self):
        p = unquote(self.path.split("?")[0])
        return os.path.join(ROOT, p.lstrip("/").replace("/dav/", ""))

    def do_GET(self):
        if not self._auth(): return self._need_auth()
        fp = self._path()
        if not os.path.isfile(fp):
            self.send_response(404); self.send_header("Content-Length", "0"); self.end_headers(); return
        data = open(fp, "rb").read()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_PUT(self):
        if not self._auth(): return self._need_auth()
        n = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(n)
        fp = self._path()
        if not os.path.isdir(os.path.dirname(fp)):
            self.send_response(409); self.send_header("Content-Length", "0"); self.end_headers(); return
        open(fp, "wb").write(body)
        self.send_response(201); self.send_header("Content-Length", "0"); self.end_headers()

    def do_MKCOL(self):
        if not self._auth(): return self._need_auth()
        fp = self._path()
        try:
            os.makedirs(fp, exist_ok=True)
            self.send_response(201)
        except Exception:
            self.send_response(409)
        self.send_header("Content-Length", "0"); self.end_headers()

    def do_PROPFIND(self):
        if not self._auth(): return self._need_auth()
        self.send_response(207)
        self.send_header("Content-Type", 'application/xml; charset="utf-8"')
        self.send_header("Content-Length", "0")
        self.end_headers()

if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8080
    # 默认只听本机；真机联调时用 DAV_HOST=0.0.0.0 让局域网里的手机连进来
    host = os.environ.get("DAV_HOST", "127.0.0.1")
    ThreadingHTTPServer((host, port), H).serve_forever()
