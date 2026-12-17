# pixel

My Pixel 10 Pro XL setup. The main piece is **ADB Centre** (`nz.jed.adbkeeper`), a small app that holds the tweaks normally needing adb or root. Everything else is listed below so the phone can be rebuilt from scratch.

## ADB Centre (app/)

| Section | Item | What it does |
|---|---|---|
| Network | Adblock DNS | Toggles Private DNS to AdGuard. Also a quick settings tile. |
| Network | ADB over network | Shows if adb on port 5555 is up. On boot the app turns on wireless debugging so the server can switch it back to 5555. |
| Home screen | Calendar and to-do widget | Two scrolling panels: events from the phone calendars you pick (3, 7 or 14 days ahead) and the shared noted to-do list. Tap the circle to tick one off (it disappears; untick from the full list), + to add, tap an event to open it in the calendar. Has its own settings screen with light, dark or system theme. Can go on the lock screen too. Works offline and sends changes later. |
| Home screen | Sharesies widget | Several Sharesies portfolios in one widget: total, today's change, all time return, a 30 day chart (after 3 days of readings), a split bar and the top 3 holdings as a small table (value, today, all time). Any portfolio can be hidden, and so can the balance. Reads them off the official Sharesies widgets, so there is no login. Dollar returns are estimated from Sharesies' percentage, and today's change counts from the day's first reading. Has its own settings screen. |
| (own app icon) | To do | The whole to-do list: add, tick and untick. |
| Sound | Extra quiet steps | At the lowest media volume the volume buttons keep going: 6 quieter steps of 4 dB each before the sound is off. Needs the code fill accessibility service for a clean step; without it, or with the screen off, each step has a short gap in the sound. |
| Privacy | Hide location from Snapchat | Asks the server to revoke or restore Snapchat's location permission. Also a quick settings tile. |
| Car | Spotify autoplay | Starts Spotify when the car's Bluetooth connects. |
| Wallet | Wallet check / Pair wallet Tile / Check now | When the phone leaves 2142-WiFi, scans Bluetooth for the wallet's Tile and sends a loud alert if it isn't with you. Pair by holding the wallet against the phone. Free, no Tile Premium. |
| Codes | Copy codes / Auto-fill codes | Reads one-time codes from notifications, copies them, and fills them in with an accessibility service. |

Plain Java, no Gradle. Looks like Pixel Settings and follows the system colours and dark mode.

Build (needs Docker):

```sh
app/build.sh        # -> app/adb-centre.apk
```

- `server/noted.token` must exist. It is the noted API token and is baked into the apk. Not committed.
- `server/snap.token` must exist. It is the shared secret with the Snap server and is baked into the apk. Not committed.
- `app/keystore.jks` is created on the first build and is not committed. Back it up: a new key means uninstalling the app before an update.
- `android-35.jar` (compile) and `android-33.jar` (resource linking, since Ubuntu's old aapt can't read the API 35 one) are downloaded on the first build.

## Phone setup

With adb connected:

```sh
./setup.sh -s 10.0.2.5:5555
```

It installs the app, grants WRITE_SECURE_SETTINGS plus the Bluetooth scan, location and notification permissions for the wallet check, enables the notification listener and the accessibility service, exempts the app from battery optimisation, hides the VPN status icon, sets AmneziaVPN as always-on, and runs `adb tcpip 5555`.

## Server (server/)

These run on the OCI server, which reaches the phone over the AmneziaWG tunnel. The phone is peer `jed-pixel` at 10.0.2.5 and the server is 10.0.2.1. adb runs in the `adb` Docker container.

- `adb-keeper-watch.py` with its `.service` and `.timer`: every 2 min, checks 10.0.2.5:5555. If it is down after a reboot, it finds the wireless debugging port, connects, runs `tcpip 5555`, and turns wireless debugging back off.
- `snap-server.py` with `adb-centre-snap.service`: a small HTTP API on 10.0.2.1:8765 that the app calls to change Snapchat's location permission over adb. It is token protected.

Install:

```sh
sudo cp server/*.service server/*.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now adb-centre-snap adb-keeper-watch.timer
sudo iptables -I INPUT 3 -s 10.0.2.5 -d 10.0.2.1 -i awg0 -p tcp --dport 8765 -j ACCEPT
```

## Manual extras (not in the app)

- **AmneziaVPN**: always-on VPN to the OCI server (awg0). The phone's tunnel config lives in the app, not here.
- **AdGuard DNS**: Private DNS hostname. The app's Adblock toggle switches it. On the VPN it stays automatic and AdGuard comes from the VPN DNS (set Amnezia DNS to 94.140.14.14 / 94.140.15.15), because strict Private DNS never validates over the tunnel.
- **ReVanced**: patched YouTube and YouTube Music with GmsCore (microG). The patching keystore is at `/mnt/shared/projects/revanced` on the laptop. Keep it, or the updates will not install over the old version.
- **Firefox + uBlock Origin**: main browser.
- **Old OTP Clip app**: disabled. ADB Centre's Codes section replaces it.
