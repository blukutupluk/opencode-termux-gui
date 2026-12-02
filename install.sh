#!/data/data/com.termux/files/usr/bin/bash
# install.sh — pasang dependency + build + pasang OpenCode Termux GUI
set -uo pipefail
export PATH="/data/data/com.termux/files/usr/bin:$PATH"
SRC="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"

echo "🚀 OpenCode Termux GUI — installer"
echo "────────────────────────────────────────"

# 1) Dependency
for cmd in aapt javac dx apksigner keytool; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "  ↓ pasang $cmd..."
    pkg install -y aapt apksigner dx openjdk-17 >/dev/null 2>&1
    break
  fi
done

echo "  ⚠ OpenCode CLI harus Termux/aarch64-bionic-compatible (PIHAK KETIGA: bd-loser/opencode-bionic); app ini hanya client, server :49374."

# 2) Folder SDK
mkdir -p "$HOME/sdk/platforms/android-34"
if [ ! -f "$HOME/sdk/platforms/android-34/android.jar" ]; then
  echo "  ⚠ android.jar belum ada di ~/sdk/platforms/android-34/"
fi

# 3) Build
cd "$SRC"
bash build-apk.sh

# 4) Salin ke Downloads
APK="$SRC/build/manual/OpenCodeTermuxGUI-v1.6.apk"
if [ -f "$APK" ]; then
  cp "$APK" /sdcard/Download/ 2>/dev/null && echo "  ✓ APK: /sdcard/Download/$(basename "$APK")"
else
  echo "  ✗ Build gagal"; exit 1
fi

# 5) Verifikasi
aapt dump badging "$APK" 2>/dev/null | head -1

# 6) Buka installer
termux-open /sdcard/Download/$(basename "$APK") 2>/dev/null || true

echo "✅ Selesai! Lihat README.md untuk cara pakai."
