#!/bin/sh
# Builds app/adb-centre.apk inside an ubuntu:22.04 container (aapt, dx, apksigner from apt).
# Needs ../server/snap.token (shared secret with the Snap server) and ../server/noted.token (to-do list). keystore.jks is made on first build.
set -e
cd "$(dirname "$0")"
if [ ! -f android-35.jar ]; then
    echo "Fetching android-35.jar..."
    t=$(mktemp -d)
    curl -fsSL -o "$t/p.zip" https://dl.google.com/android/repository/platform-35_r02.zip
    unzip -p "$t/p.zip" '*/android.jar' > android-35.jar
    rm -rf "$t"
fi
# aapt (Android 10) can't read the API 35 resource table, so it links against API 33 instead.
if [ ! -f android-33.jar ]; then
    echo "Fetching android-33.jar..."
    t=$(mktemp -d)
    curl -fsSL -o "$t/p.zip" https://dl.google.com/android/repository/platform-33_r02.zip
    unzip -p "$t/p.zip" '*/android.jar' > android-33.jar
    rm -rf "$t"
fi
[ -s ../server/noted.token ] || { echo "missing server/noted.token"; exit 1; }
[ -s ../server/snap.token ] || { echo "missing server/snap.token"; exit 1; }
docker run --rm -v "$PWD/..":/w -w /w/app ubuntu:22.04 sh -c '
set -e
apt-get update -qq >/dev/null
DEBIAN_FRONTEND=noninteractive apt-get install -y -qq aapt dalvik-exchange apksigner zipalign android-sdk-platform-23 openjdk-11-jdk-headless >/dev/null 2>&1
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out && mkdir -p out/classes out/gen
aapt package -f -M AndroidManifest.xml -S res -I android-33.jar -m -J out/gen -F out/unsigned.apk
printf "package nz.jed.adbkeeper;\nclass Secret { static final String TOKEN = \"%s\", NOTED = \"%s\"; }\n" "$(cat ../server/snap.token)" "$(cat ../server/noted.token)" > out/Secret.java
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath android-35.jar -d out/classes $(find src out/gen -name "*.java") out/Secret.java 2>&1 | grep -v warning; test -f out/classes/nz/jed/adbkeeper/Main.class
dalvik-exchange --dex --output=out/classes.dex out/classes
cd out && aapt add unsigned.apk classes.dex >/dev/null && cd ..
zipalign -f 4 out/unsigned.apk out/aligned.apk
[ -f keystore.jks ] || keytool -genkeypair -keystore keystore.jks -storepass adbkeeper -keypass adbkeeper -alias k -keyalg RSA -keysize 2048 -validity 20000 -dname CN=adbkeeper >/dev/null 2>&1
apksigner sign --ks keystore.jks --ks-pass pass:adbkeeper --out adb-centre.apk out/aligned.apk
rm -f adb-centre.apk.idsig
chown -R '"$(id -u):$(id -g)"' /w/app
'
ls -la adb-centre.apk
