#!/usr/bin/env python3
"""ADB Centre helper: flips Snapchat's location appops on Jed's phone over adb.
Listens only on the VPN address. GET /snap?t=TOKEN[&set=hide|show] -> "hidden"/"visible"/"error"."""
import hmac, subprocess, urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

TOKEN = (Path(__file__).parent / "snap.token").read_text().strip()
PADB = ["/home/ubuntu/bin/padb", "-s", "10.0.2.5:5555", "shell"]
PKG = "com.snapchat.android"
PERMS = ["FINE_LOCATION", "COARSE_LOCATION"]
# Permissions stay granted (a revoke is what Snapchat notices and reports as "location off").
# Instead the location appops go to "ignore": the app still thinks it has access but gets no fixes.
OPS = ["FINE_LOCATION", "COARSE_LOCATION"]

def sh(cmd):
    return subprocess.run(PADB + [cmd], capture_output=True, text=True, timeout=20).stdout

def state():
    out = sh(f"appops get --uid {PKG} FINE_LOCATION")
    if "FINE_LOCATION" not in out:
        return "error"
    return "hidden" if "FINE_LOCATION: ignore" in out else "visible"

class H(BaseHTTPRequestHandler):
    def do_GET(self):
        u = urllib.parse.urlparse(self.path)
        q = urllib.parse.parse_qs(u.query)
        if u.path != "/snap" or not hmac.compare_digest(q.get("t", [""])[0], TOKEN):
            self.send_response(404); self.end_headers(); return
        try:
            s = q.get("set", [""])[0]
            if s in ("hide", "show"):
                # Uid mode is what counts for permission-backed ops; the package mode gets synced back.
                mode = "ignore" if s == "hide" else "allow"
                cmds = [f"pm grant {PKG} android.permission.ACCESS_{p}" for p in PERMS]
                cmds += [f"appops set --uid {PKG} {op} {mode}" for op in OPS]
                sh("; ".join(cmds))
            r = state()
        except Exception:
            r = "error"
        b = (r + "\n").encode()
        self.send_response(200); self.send_header("Content-Length", str(len(b))); self.end_headers()
        self.wfile.write(b)

    def log_message(self, *a):
        pass

ThreadingHTTPServer(("10.0.2.1", 8765), H).serve_forever()
