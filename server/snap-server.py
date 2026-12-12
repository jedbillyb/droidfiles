#!/usr/bin/env python3
"""ADB Centre helper: flips Snapchat's location appops on Jed's phone over adb.
Listens only on the VPN address. GET /snap?t=TOKEN[&set=hide|show] -> "hidden"/"visible"/"error"."""
import hmac, subprocess, urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

TOKEN = (Path(__file__).parent / "snap.token").read_text().strip()
PADB = ["/home/ubuntu/bin/padb", "-s", "10.0.2.5:5555", "shell"]
PKG = "com.snapchat.android"
OPS = ["FINE_LOCATION", "COARSE_LOCATION"]

def sh(cmd):
    return subprocess.run(PADB + [cmd], capture_output=True, text=True, timeout=20).stdout

def state():
    out = sh(f"dumpsys package {PKG} | grep -E 'ACCESS_(FINE|COARSE)_LOCATION: granted'; appops get {PKG} FINE_LOCATION")
    if "granted=" not in out:
        return "error"
    granted = "ACCESS_FINE_LOCATION: granted=true" in out or "ACCESS_COARSE_LOCATION: granted=true" in out
    return "visible" if granted else "hidden"

class H(BaseHTTPRequestHandler):
    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        q = urllib.parse.parse_qs(u.query)
        if u.path != "/snap" or not hmac.compare_digest(q.get("t", [""])[0], TOKEN):
            self.send_response(404); self.end_headers(); return
        try:
            s = q.get("set", [""])[0]
            if s in ("hide", "show"):
                if s == "hide":  # revoking also stops Snapchat so it drops any cached location
                    sh("; ".join(f"pm revoke {PKG} android.permission.ACCESS_{op}" for op in OPS))
                else:  # "while using the app", like a normal allow
                    sh("; ".join(f"pm grant {PKG} android.permission.ACCESS_{op}" for op in OPS))
            r = state()
        except Exception:
            r = "error"
        b = (r + "\n").encode()
        self.send_response(200); self.send_header("Content-Length", str(len(b))); self.end_headers()
        self.wfile.write(b)

    def log_message(self, *a):
        pass

ThreadingHTTPServer(("10.0.2.1", 8765), H).serve_forever()
