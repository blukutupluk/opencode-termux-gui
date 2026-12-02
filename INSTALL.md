<div align="center">

# ⚡ Cara Install — OpenCode Termux GUI 🚀

Panduan lengkap memasang OpenCode Termux GUI di Termux dari nol.

[![Kembali ke README](https://img.shields.io/badge/←_README-opencode--termux--gui-7B61FF?style=for-the-badge)](README.md)

</div>

---

## 1. Prasyarat

```bash
pkg update -y
pkg install -y git aapt apksigner dx openjdk-17
```

**OpenCode CLI (pisah dari APK ini).** App ini **hanya client**, server di `127.0.0.1:49374`. OpenCode CLI harus **Termux/aarch64 + Android bionic**-compatible. Pakai pihak ketiga (tidak di repo ini), **jangan asumsi** `npm install -g opencode-ai`:

```bash
curl -fsSL https://raw.githubusercontent.com/bd-loser/opencode-bionic/main/repo-setup.sh | bash
opencode --version
```

Repo: https://github.com/bd-loser/opencode-bionic (`deb [arch=aarch64]`, native bionic, no proot/glibc; `pkg upgrade opencode`).

Siapkan juga platform Android 34 di `~/sdk/platforms/android-34/android.jar`.

---

## 2. Pasang dependency utama

```bash
opencode --version
curl -s http://127.0.0.1:49374/health
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:3000/health
```

Kalau belum jalan: `sys start`.

---

## 3. Clone repo

```bash
git clone https://github.com/blukutupluk/opencode-termux-gui.git
cd opencode-termux-gui
bash install.sh
```

Atau manual:

```bash
cp -r src res build-apk.sh ~/projects/opencode-gui/
cd ~/projects/opencode-gui && bash build-apk.sh
```

---

## 4. Konfigurasi

Nggak ada API key yang perlu diisi. Endpoint sudah hardcoded ke lokal:

| Endpoint | Fungsi |
|----------|--------|
| `http://127.0.0.1:3000/auto-pair` | Bikin token pair OpenCode |
| `http://127.0.0.1:49374` | GUI web OpenCode |

---

## 5. Verifikasi

```bash
aapt dump badging build/manual/OpenCodeTermuxGUI-v1.6.apk | head -2
```

Harus keluar:
```
package: name='com.blukutupluk.opencodegui.debug' versionCode='5' versionName='1.4'
```

Lalu buka installer:
```bash
termux-open /sdcard/Download/OpenCodeTermuxGUI-v1.6.apk
```

---

## 6. Biar nggak mati saat layar padam (PENTING)

Android Doze / battery optimizer suka mematikan proses Termux saat layar mati. Lakukan ini:

1. **Settings → Apps → Termux → Battery → Unrestricted** (matikan battery optimization).
2. **Settings → Apps → OpenCode Termux GUI → Battery → Unrestricted.**
3. Buka **Recent Apps**, lalu **kunci/pin Termux** (jangan di-swipe).
4. Di Termux, jalankan watchdog:
   ```bash
   sys keepalive start
   sys keepalive status     # harus [RUNNING]
   ```
   Watchdog cek 5 port tiap 20 detik dan otomatis `start-all-services` kalau ada yang mati.
5. Widget **OpenCodeGUI** sudah otomatis menyalakan wake lock + watchdog + semua service.

> v1.6 juga memegang `PARTIAL_WAKE_LOCK` sendiri dan menampilkan dialog pengecualian battery optimization saat pertama dibuka.

---

## 7. Troubleshooting

| Masalah | Solusi |
|---------|--------|
| `android.jar tidak ada` | Taruh di `~/sdk/platforms/android-34/android.jar` |
| `Exec format error` | Pakai `dx` Termux, bukan d8 SDK |
| `App not installed` | Uninstall versi lama dulu |
| Error card di app | Jalankan `sys start` |

---

<div align="center">
**🚀 Selesai — buka app, langsung jalan.**
</div>
