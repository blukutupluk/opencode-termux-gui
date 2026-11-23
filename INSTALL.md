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
aapt dump badging build/manual/OpenCodeTermuxGUI-v1.4.apk | head -2
```

Harus keluar:
```
package: name='com.blukutupluk.opencodegui.debug' versionCode='5' versionName='1.4'
```

Lalu buka installer:
```bash
termux-open /sdcard/Download/OpenCodeTermuxGUI-v1.4.apk
```

---

## 6. Troubleshooting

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
