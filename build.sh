#!/bin/bash
# Builds cts-enabler.apk (an Xposed/LSPosed/Vector module). Needs JDK + Android SDK.
set -euo pipefail
cd "$(dirname "$0")"
BT=~/Android/Sdk/build-tools/37.0.0
AJ=~/Android/Sdk/platforms/android-36/android.jar
rm -rf build && mkdir -p build/stubs build/classes build/dex
javac -nowarn -source 11 -target 11 -cp "$AJ" -d build/stubs $(find stubs -name '*.java')
javac -nowarn -source 11 -target 11 -cp "$AJ:build/stubs" -d build/classes $(find src -name '*.java')
$BT/d8 --release --min-api 30 --lib "$AJ" --classpath build/stubs --output build/dex $(find build/classes -name '*.class')
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -I "$AJ" --manifest AndroidManifest.xml -A assets -o build/unsigned.apk build/res.zip
(cd build/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias key -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=cts-enabler" >/dev/null 2>&1
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --out cts-enabler.apk build/aligned.apk
echo "built $(pwd)/cts-enabler.apk"

# Package as a Magisk module: hook APK as a system app + boot script.
rm -rf build/magisk && cp -r magisk build/magisk
mkdir -p build/magisk/system/app/CtsEnabler
cp cts-enabler.apk build/magisk/system/app/CtsEnabler/CtsEnabler.apk
VER=$(grep '^version=' magisk/module.prop | cut -d= -f2)
rm -f cts-enabler-magisk-*.zip
(cd build/magisk && zip -qr9 "../../cts-enabler-magisk-v$VER.zip" .)
echo "built $(pwd)/cts-enabler-magisk-v$VER.zip"

# Magisk updateJson (served from main; points at the matching GitHub release asset)
VC=$(grep '^versionCode=' magisk/module.prop | cut -d= -f2)
REPO=https://github.com/draumaz/cts-enabler
cat > update.json <<JSON
{
  "version": "v$VER",
  "versionCode": $VC,
  "zipUrl": "$REPO/releases/download/v$VER/cts-enabler-magisk-v$VER.zip",
  "changelog": "https://raw.githubusercontent.com/draumaz/cts-enabler/main/CHANGELOG.md"
}
JSON
echo "wrote $(pwd)/update.json"
