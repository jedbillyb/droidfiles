#!/usr/bin/env python3
"""Keep Iris's adb link to the Pixel alive across phone reboots.
If 10.0.2.5:5555 isn't reachable, find the wireless-debugging TLS port
(turned on at boot by the ADB Keeper app), connect, switch adbd back to
tcpip 5555, then turn wireless debugging off again."""
import asyncio, subprocess, sys, time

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

def main():
    if ok5555():
        return
    # stale entry? try a fresh connect first
    adb("disconnect", f"{PHONE}:5555")
    adb("connect", f"{PHONE}:5555", t=10)
    if ok5555():
        log("reconnected 5555"); return
    if subprocess.run(["ping", "-c1", "-W2", PHONE], capture_output=True).returncode:
        log("phone not on VPN"); return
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
