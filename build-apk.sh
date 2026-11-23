#!/data/data/com.termux/files/usr/bin/bash
# Build APK OpenCode Termux GUI tanpa Gradle (aapt + javac + d8 + apksigner).
# Semua tool dari Termux (aarch64) — SDK build-tools di ~/sdk itu x86_64, tidak bisa dipakai.
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_SDK_ROOT:-$HOME/sdk}"
AJAR="$SDK/platforms/android-34/android.jar"
D8_JAR="$SDK/build-tools/34.0.0/lib/d8.jar"
OUT="build/manual"
KS="$HOME/.android/debug.keystore"
VER_CODE="${VER_CODE:-12}"
VER_NAME="${VER_NAME:-2.1}"
APK_NAME="OpenCodeTermuxGUI-v${VER_NAME}.apk"

[ -f "$AJAR" ] || { echo "android.jar tidak ada: $AJAR"; exit 1; }
[ -f "$D8_JAR" ] || { echo "d8.jar tidak ada: $D8_JAR"; exit 1; }

echo "== 0/5 keystore =="
mkdir -p "$HOME/.android"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -v -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null
  echo "   dibuat: $KS"
else
  echo "   pakai: $KS"
fi

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== 1/5 generate R.java =="
aapt package -f -m -J "$OUT/gen" -M src/main/AndroidManifest.xml -S res -I "$AJAR" \
  --min-sdk-version 26 --target-sdk-version 34

echo "== 2/5 javac =="
find "$OUT/gen" src/main/java -name '*.java' > "$OUT/sources.txt"
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$AJAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "== 3/5 dx (dex) =="
# d8 bawaan SDK (x86_64 / r8 8.2.2) crash di class anonymous; dx dari repo Termux aman.
dx --dex --output "$OUT/dex/classes.dex" "$OUT/classes"

echo "== 4/5 package resources + dex =="
aapt package -f -M src/main/AndroidManifest.xml -S res -I "$AJAR" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VER_CODE" --version-name "$VER_NAME" \
  -F "$OUT/app-unsigned.apk"
( cd "$OUT/dex" && aapt add "../app-unsigned.apk" classes.dex >/dev/null )

echo "== 5/5 sign =="
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --out "$OUT/$APK_NAME" "$OUT/app-unsigned.apk"
apksigner verify --print-certs "$OUT/$APK_NAME" | head -4

ls -lh "$OUT/$APK_NAME"
echo "APK: $(pwd)/$OUT/$APK_NAME"
