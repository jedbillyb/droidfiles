#!/bin/sh
# One-time phone setup over adb. Run from any machine with adb connected to the Pixel.
# Usage: ./setup.sh [adb args, e.g. -s 10.0.2.5:5555]
set -e
A="adb $*"
P=nz.jed.adbkeeper
cd "$(dirname "$0")"
[ -f app/adb-centre.apk ] || app/build.sh
$A install -r app/adb-centre.apk

# App permissions only adb can give
$A shell pm grant $P android.permission.WRITE_SECURE_SETTINGS
for x in BLUETOOTH_SCAN ACCESS_FINE_LOCATION ACCESS_BACKGROUND_LOCATION POST_NOTIFICATIONS READ_CALENDAR; do $A shell pm grant $P android.permission.$x; done
$A shell cmd notification allow_listener $P/.Otp
cur=$($A shell settings get secure enabled_accessibility_services | tr -d '\r')
case "$cur" in *$P/.Paste*) ;; null|"") $A shell settings put secure enabled_accessibility_services $P/.Paste ;; *) $A shell settings put secure enabled_accessibility_services "$cur:$P/.Paste" ;; esac
$A shell settings put secure accessibility_enabled 1
$A shell dumpsys deviceidle whitelist +$P

# System tweaks
$A shell settings put secure icon_blacklist vpn            # hide VPN key icon (may need a reboot)
$A shell settings put secure always_on_vpn_app org.amnezia.vpn
$A shell settings put secure always_on_vpn_lockdown 0

# Keep adb reachable over the network (Iris re-enables this after reboots)
$A tcpip 5555
echo "Done."
