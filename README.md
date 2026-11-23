<div align="center">

# 🚀 OpenCode Termux GUI

**🔥 WebView Android untuk OpenCode di Termux — auto-pair, tema, dan lampiran sekali tap 📱**

![Platform](https://img.shields.io/badge/Platform-Termux%20%7C%20Android-000000?style=for-the-badge&logo=android&logoColor=3DDC84)
![Bash](https://img.shields.io/badge/Bash-4EAA25?style=for-the-badge&logo=gnubash&logoColor=white)
![Java](https://img.shields.io/badge/Java-007396?style=for-the-badge&logo=openjdk&logoColor=white)
[![Cara Install](https://img.shields.io/badge/Cara_Install-INSTALL.md-2ea44f?style=for-the-badge&logo=gnubash&logoColor=white)](INSTALL.md)

</div>

Pembungkus Android (WebView) buat GUI web OpenCode yang jalan di Termux. Tanpa Gradle, tanpa Android Studio — cukup `aapt`, `javac`, `dx`, dan `apksigner` dari Termux. Buka app → langsung masuk (auto-pair), nggak usah scan QR atau tempel link.

> ⚠️ Server OpenCode tetap jalan di `127.0.0.1:49374`. App ini hanya client, bukan server.

---

## 📖 Apa itu OpenCode Termux GUI?

OpenCode punya GUI web, tapi di HP aksesnya ribet: harus bikin link pairing sekali pakai, expired 5 menit, dan WebView polos nolak `/api/*` kalau nggak ada token. App ini nyelesaiin itu semua dengan endpoint `/auto-pair` di Key Manager (port 3000) yang bikin token baru tiap kali app dibuka.

Cocok untuk kamu yang:
- Pakai Termux sebagai "server AI" dan mau aksesnya dari launcher HP
- Nggak mau repot pairing manual tiap buka app
- Mau tema ala AI populer (Vercel, Cursor, Dracula, Nord, dll.)
- Mau lampiran file ke chat tanpa tergantung file picker web yang nggak ada di WebView

---

## ✨ Fitur

| # | Modul | Kemampuan | Output default |
|---|-------|-----------|----------------|
| 1 | Auto-pair | Token pair baru sekali pakai via `/auto-pair` | Langsung masuk ke GUI |
| 2 | Tema | 12 tema bawaan OpenCode + pilihan terang/gelap | Tersimpan di preferensi |
| 3 | Lampiran | File picker native → disisipkan ke composer | `@nama` + blok kode |
| 4 | Splash | Loading + progress bar + error card | `sys start` saat server mati |
| 5 | Widget | Shortcut Termux:Widget satu tap | Wake lock + service + app |

### Fitur pendukung

- Dark system bar (nggak ada flash putih)
- Back button WebView (nggak langsung keluar app)
- Adaptive launcher icon + label "OpenCode Termux GUI"
- Build manual tanpa Gradle (SDK build-tools x86_64 nggak bisa di Termux)

---

## ⚙️ Cara Kerja

```
[ Tap app / widget ]
        │
        ▼
termux-wake-lock + start-all-services
        │
        ▼
WebView → http://127.0.0.1:3000/auto-pair
        │
        ├─ opencode pair (token sekali pakai, 5 menit)
        ▼
Redirect → 127.0.0.1:49374/?auth_token=...
        │
        ▼
Inject tema + jembatan lampiran → GUI OpenCode
```

---

## 📋 Prasyarat

| Kebutuhan | Keterangan |
|-----------|------------|
| Termux | Externally-applied storage sudah diizinkan |
| OpenCode service | Jalan di port 49374 (`sys start`) |
| Key Manager | Jalan di port 3000 (endpoint `/auto-pair`) |
| `aapt`, `apksigner`, `dx`, `openjdk-17` | `pkg install aapt apksigner dx openjdk-17` |
| Android SDK platform 34 | `~/sdk/platforms/android-34/android.jar` |

---

## ⚡ Cara Install

```bash
git clone https://github.com/blukutupluk/opencode-termux-gui.git
cd opencode-termux-gui
bash install.sh
```

Atau lihat **[INSTALL.md](INSTALL.md)**.

---

## 🎮 Cara Pakai

```bash
# Nyalain semua service dulu
sys start

# Build + pasang APK
bash build-apk.sh
termux-open build/manual/OpenCodeTermuxGUI-v1.6.apk
```

Di app:
- **Tombol kiri atas 📎** → pilih file → isi file masuk ke kolom chat
- **Tombol kanan atas 🎨** → pilih tema
- Habis reboot → pencet widget **OpenCodeGUI** dulu, baru buka app

---

## 📸 Screenshot

<div align="center">

| Tampilan GUI | Tema & Pengaturan |
|:---:|:---:|
| <img src="docs/screenshots/01-gui.jpg" width="260"> | <img src="docs/screenshots/05-settings.jpg" width="260"> |
| <img src="docs/screenshots/02-gui.jpg" width="260"> | <img src="docs/screenshots/03-gui.jpg" width="260"> |
| <img src="docs/screenshots/04-gui.jpg" width="260"> | |

</div>

---

## 📁 Struktur Proyek

```
opencode-termux-gui/
├── README.md
├── INSTALL.md
├── install.sh
├── build-apk.sh              ← pipeline aapt → javac → dx → apksigner
├── src/main/java/.../MainActivity.java
├── src/main/AndroidManifest.xml
├── res/
│   ├── layout/activity_main.xml
│   ├── values/{colors,strings,styles}.xml
│   └── drawable/ + mipmap-anydpi-v26/
└── .gitignore
```

---

## 🧰 Troubleshooting

| Masalah | Solusi |
|---------|--------|
| `App not installed` | Uninstall versi lama, tanda tangan beda |
| Kartu error `sys start` | Service mati — jalankan `sys start` di Termux |
| Tombol + nggak jalan | Pakai tombol 📎 — web OpenCode memang nggak punya file picker |
| `Exec format error` | Jangan pakai build-tools SDK (x86_64), pakai `dx` dari Termux |
| Theme nggak berubah | Cek `localStorage` origin `127.0.0.1:49374` |
| `ClientError: Transport: Failed to fetch` | Token pair lama mati saat service restart. v1.6 auto-heal (pair ulang saat app balik dari background + watchdog). Manual: force-stop lalu buka lagi. |
| Service mati saat layar HP padam | Matikan **Battery optimization** untuk Termux + app ini, kunci Termux di Recent Apps, lalu jalankan `sys keepalive start`. Detail di INSTALL.md. |

---

## 🔐 Keamanan

- Token pairing **nggak pernah disimpan** atau dicetak — dipakai sekali oleh WebView.
- Nggak ada API key, password, atau `service.json` yang ditanam di APK.
- Server tetap listen di `127.0.0.1` — nggak diekspos ke internet.
- `.gitignore` memblokir `local.properties`, `build/`, `*.log`, dan file sensitif.

---

<div align="center">

Dibuat dengan ☕ di Termux — oleh [@blukutupluk](https://github.com/blukutupluk)

**🚀 OpenCode Termux GUI** — *buka app, langsung jalan.*

</div>
