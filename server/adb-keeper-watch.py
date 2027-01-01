#!/usr/bin/env python3
"""Keep Iris's adb link to the Pixel alive across phone reboots.
If 10.0.2.5:5555 isn't reachable, find the wireless-debugging TLS port
(turned on at boot by the ADB Keeper app), connect, switch adbd back to
tcpip 5555, then turn wireless debugging off again."""
import asyncio, json, os, subprocess, sys, time, urllib.request

PHONE = "10.0.2.5"
PADB = ["docker", "exec", "-i", "adb", "adb"]

def adb(*a, t=20):
    try:
        r = subprocess.run(PADB + list(a), capture_output=True, text=True, timeout=t)
        return (r.stdout + r.stderr).strip()
    except subprocess.TimeoutExpired:
        return "timeout"

def log(m): print(m, flush=True)

def ok5555():
    out = adb("-s", f"{PHONE}:5555", "shell", "echo ok", t=8)
    return out.endswith("ok")

async def scan(lo=30000, hi=50000, conc=800):
    found, sem = [], asyncio.Semaphore(conc)
    async def probe(p):
        async with sem:
            try:
                _, w = await asyncio.wait_for(asyncio.open_connection(PHONE, p), 1.5)
                w.close(); found.append(p)
            except Exception:
                pass
    await asyncio.gather(*(probe(p) for p in range(lo, hi)))
    return sorted(found)

STATE = os.path.expanduser("~/.cache/adb-keeper-scan.json")
RESCAN_AFTER = 6 * 3600  # same network: rescan at most every 6h

def phone_ip():
    """Public IP the phone's VPN traffic comes from (changes on wifi/data switch)."""
    try:
        out = subprocess.run(["sudo", "-n", "awg", "show", "awg0", "dump"],
                             capture_output=True, text=True, timeout=10).stdout
    except Exception:
        return None
    for line in out.splitlines()[1:]:
        f = line.split("\t")
        if len(f) > 3 and f[3].startswith(PHONE + "/"):
            return f[2].rsplit(":", 1)[0]
    return None

# Kogan Mobile runs on One NZ, whose mobile IPs reverse-resolve to *.vf.net.nz.
# Wireless debugging only works on wifi anyway, so never scan on mobile data.
MOBILE_RDNS = ("vf.net.nz", "onenz", "2degreesmobile", "mobile")

def on_mobile(ip):
    import socket
    try:
        name = socket.gethostbyaddr(ip)[0].lower()
    except Exception:
        name = ""
    log(f"phone network {ip} {name or 'no rdns'}")
    return any(m in name for m in MOBILE_RDNS)

def scan_allowed():
    """A full port scan costs ~3 MB of the phone's data. Never on mobile data;
    on wifi only when the phone just changed network or every RESCAN_AFTER."""
    ip = phone_ip()
    if ip and on_mobile(ip):
        return False
    try:
        st = json.load(open(STATE))
    except Exception:
        st = {}
    if ip and ip == st.get("ip") and time.time() - st.get("ts", 0) < RESCAN_AFTER:
        return False
    os.makedirs(os.path.dirname(STATE), exist_ok=True)
    json.dump({"ip": ip, "ts": time.time()}, open(STATE, "w"))
    return True

def notify(text):
    """Telegram ping, if TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID are set."""
    tok, chat = os.environ.get("TELEGRAM_BOT_TOKEN"), os.environ.get("TELEGRAM_CHAT_ID")
    if not (tok and chat):
        return
    try:
        req = urllib.request.Request(f"https://api.telegram.org/bot{tok}/sendMessage",
            json.dumps({"chat_id": chat, "text": text}).encode(),
            {"Content-Type": "application/json"})
        urllib.request.urlopen(req, timeout=10)
    except Exception as e:
        log(f"notify failed: {e}")

def dns_guard():
    """If the phone has internet but can't resolve names (private DNS broken),
    drop private DNS back to automatic so the phone stays online."""
    s = ["-s", f"{PHONE}:5555", "shell"]
    def ok(cmd):
        return adb(*s, cmd + " >/dev/null 2>&1 && echo Y || echo N", t=15).endswith("Y")
    # Android flags a network PrivateDnsBroken when strict DNS can't be reached.
    # (Don't rely on a ping by name alone: cached names still resolve.)
    if "PrivateDnsBroken" not in adb(*s, "dumpsys connectivity | grep -m1 PrivateDnsBroken", t=15):
        return
    if not ok("ping -c1 -W3 1.1.1.1"):
        log("phone has no internet at all, leaving DNS alone"); return
    mode = adb(*s, "settings get global private_dns_mode", t=8)
    if mode == "opportunistic":
        log("DNS lookups failing but private DNS already automatic"); return
    adb(*s, "settings put global private_dns_mode opportunistic", t=8)
    time.sleep(5)
    fixed = "PrivateDnsBroken" not in adb(*s, "dumpsys connectivity | grep -m1 PrivateDnsBroken", t=15)
    log(f"DNS broken in mode {mode}, set automatic, fixed={fixed}")
    notify(f"Phone DNS was broken (private DNS {mode}). Switched to automatic"
           + (", working again." if fixed else ", still failing, needs a look."))

def main():
    if ok5555():
        # the app turns wireless debugging on at boot/update; once 5555 is up it is
        # not needed, and leaving it on makes Android nag on every new wifi
        if adb("-s", f"{PHONE}:5555", "shell", "settings get global adb_wifi_enabled", t=8) == "1":
            adb("-s", f"{PHONE}:5555", "shell", "settings put global adb_wifi_enabled 0", t=8)
            time.sleep(5)
            adb("disconnect", f"{PHONE}:5555"); adb("connect", f"{PHONE}:5555", t=10)
            log("wireless debugging was on with 5555 up, turned it off")
        dns_guard()
        return
    # stale entry? try a fresh connect first
    adb("disconnect", f"{PHONE}:5555")
    adb("connect", f"{PHONE}:5555", t=10)
    if ok5555():
        log("reconnected 5555"); return
    if subprocess.run(["ping", "-c1", "-W2", PHONE], capture_output=True).returncode:
        log("phone not on VPN"); return
    if not scan_allowed():
        log("adb down, on mobile data or already scanned this network, skipping scan"); return
    ports = [p for p in asyncio.run(scan()) if p != 5555]
    if not ports:
        log("no wireless-debugging port open"); return
    for p in ports:
        tgt = f"{PHONE}:{p}"
        out = adb("connect", tgt, t=10)
        if "connected" not in out or "fail" in out.lower():
            continue
        log(f"tls connected {tgt}")
        adb("-s", tgt, "tcpip", "5555")
        time.sleep(4)
        adb("connect", f"{PHONE}:5555", t=10)
        if ok5555():
            adb("-s", f"{PHONE}:5555", "shell", "settings put global adb_wifi_enabled 0")
            adb("disconnect", tgt)
            time.sleep(5)  # adbd restarts when wifi debugging goes off
            adb("disconnect", f"{PHONE}:5555"); adb("connect", f"{PHONE}:5555", t=10)
            log("back on 5555, wireless debugging off" if ok5555() else "5555 flaky after toggle")
            return
    log("failed to restore 5555")

if __name__ == "__main__":
    main()
