<div align="center">

# Layr

**Taskbar melayang untuk Android — buka aplikasi sebagai jendela floating, tanpa keluar dari aplikasi yang sedang kamu pakai.**

Bubble kecil nempel di tepi layar. Ketuk untuk membuka panel taskbar, ketuk aplikasi, dan aplikasi itu terbuka sebagai jendela melayang (freeform) di atas aplikasi lain — lengkap dengan border dan toolbox yang mengikuti jendelanya.

[![Release](https://img.shields.io/github/v/release/azerodesign/layr?label=release&color=723EC3)](https://github.com/azerodesign/layr/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white)](#cara-install)
[![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)](#build-dari-source)
[![License](https://img.shields.io/badge/license-belum%20ditentukan-lightgrey)](#lisensi)

Package `com.azerostudio.layr` · APK di bawah 1 MB · Kotlin + Android Views · nol dependency runtime · tanpa akun, tanpa iklan, tanpa analitik

Dibuat oleh **AzeroStudio**

</div>

---

## Screenshot

> Screenshot resmi menyusul. Untuk sementara, tampilan Layr bisa dilihat dari catatan rilis di halaman [Releases](https://github.com/azerodesign/layr/releases).

<!--
  Placeholder screenshot — tambahkan gambar ke docs/screenshots/ lalu aktifkan tabel ini:

  | Bubble & panel | Floating window + toolbox | Dashboard |
  | --- | --- | --- |
  | ![Panel](docs/screenshots/panel.png) | ![Floating](docs/screenshots/floating.png) | ![Dashboard](docs/screenshots/dashboard.png) |
-->

## Fitur utama

### Taskbar melayang
- **Bubble** — nempel (snap) ke tepi layar, seret untuk pindah posisi, tahan lama untuk menyembunyikannya. Bubble menghindar otomatis saat ada jendela floating di dekatnya.
- **Panel taskbar** — grid semua aplikasi dengan ikon polos, pencarian, aplikasi favorit ter-pin, dan aplikasi terakhir dibuka. Ketuk aplikasi untuk membuka, tahan lama untuk pin/unpin favorit.
- **Dashboard** — status taskbar, status izin, dukungan floating perangkat, dan akses cepat ke pengaturan.
- **Spek perangkat** — model, sistem, chipset, RAM, storage, baterai, layar, uptime, grafik denyut (heartbeat) RAM/CPU secara live, dan daftar aplikasi paling aktif (membutuhkan Usage Access).

### Floating window (freeform)
- Aplikasi dibuka sebagai **jendela melayang sungguhan** lewat freeform windowing Android, bukan sekadar membuka aplikasi fullscreen.
- **Multi-floating** — beberapa aplikasi bisa melayang bersamaan, tersusun cascade.
- Ukuran jendela bisa dipilih (Phone / Besar / Setengah / Kecil) dan ukuran terakhir per aplikasi diingat.
- **Multi border + toolbox persisten** — setiap aplikasi floating punya border dan toolbox-nya sendiri. Border mengikuti posisi dan ukuran jendela asli secara real-time; toolbox tidak hilang saat swipe control center, screenshot, atau gesture sistem. Tombol toolbox: fullscreen, pindah posisi, buka panel, sembunyikan toolbox, dan tutup aplikasi (✕) — masing-masing bekerja ke aplikasinya sendiri.
- **Kompensasi clamp HyperOS** — sebagian ROM (terutama HyperOS) mengecilkan jendela floating dari ukuran yang diminta, membuat aplikasi tampil sempit/ter-zoom. Layr mempelajari rasio pengecilan per aplikasi lalu mengirim bounds yang dikompensasi, supaya jendela mendarat di ukuran target.

### Screenshot & rekam layar *(v1.2.0)*
- **Screenshot** dari panel, dengan overlay Layr disembunyikan sesaat supaya hasil bersih. Hasil disimpan ke `Pictures/Layr`.
- **Rekam layar** dengan indikator rekaman melayang (titik merah, durasi, tombol stop) yang bisa digeser. Hasil MP4 disimpan ke `Movies/Layr`.
- Memakai MediaProjection API resmi Android; izin capture diminta lewat dialog sistem setiap sesi.

### Pengaturan & diagnostik
- **Pengaturan lengkap** bergaya Material Design: umum, tampilan (tema warna, ukuran bubble, animasi), aplikasi terakhir, mode freeform, screenshot & rekam, lanjutan, dan tentang. Setiap toggle punya perilaku nyata — tidak ada toggle dekoratif.
- **Diagnostik per fitur** — halaman lanjutan menampilkan kartu status (OK / PERHATIAN / GAGAL) untuk freeform, kompensasi clamp, border + toolbox, panel + bubble, aksesibilitas, updater, dan capture, lengkap dengan data kiriman vs aktual per aplikasi dan tombol **salin laporan diagnostik** untuk memudahkan laporan bug.
- **Update dalam aplikasi** — cek versi terbaru dari GitHub Releases, unduh, dan install langsung dari Layr (Pengaturan → Tentang → Cek update). Tidak perlu download APK manual untuk update berikutnya.

## Cara install

1. Unduh APK terbaru dari halaman [Releases](https://github.com/azerodesign/layr/releases).
2. Buka file APK-nya dan izinkan "install dari sumber ini" bila diminta Android.
3. Buka Layr, ketuk **Nyalakan taskbar melayang**, lalu izinkan **"Tampilkan di atas aplikasi lain"** (overlay).
4. Untuk border yang menempel persis ke jendela, aktifkan layanan **"Layr — border floating otomatis"** di Pengaturan Android → Aksesibilitas → Aplikasi terinstal. Bisa juga lewat Layr: Pengaturan → Mode freeform → Border otomatis (aksesibilitas).
5. Di HyperOS/MIUI, disarankan mematikan penghemat baterai untuk Layr (Pengaturan → Aplikasi → Layr → Hemat baterai → Tanpa batasan) dan mengaktifkan **Autostart**, supaya taskbar tidak dibunuh sistem. Panduan lengkapnya ada di dalam aplikasi.

> Di sebagian perangkat HyperOS, freeform juga perlu diaktifkan dari sisi sistem: Opsi pengembang → "Aktifkan jendela bentuk bebas" / "Force activities to be resizable" (nama bisa berbeda per versi). Layr menyediakan panduan dan tombol lompat ke Opsi pengembang di Pengaturan → Mode freeform.

Update berikutnya cukup dari dalam aplikasi: Pengaturan → Tentang → **Cek update**.

## Cara pakai singkat

| Aksi | Cara |
| --- | --- |
| Buka panel taskbar | Ketuk bubble |
| Pindahkan bubble | Seret bubble |
| Sembunyikan bubble | Tahan lama bubble |
| Buka aplikasi sebagai jendela floating | Ketuk aplikasi di panel |
| Pin/unpin favorit | Tahan lama aplikasi di panel |
| Pindah / ubah ukuran jendela | Seret jendela, atau gunakan handle bawaan sistem (HyperOS) |
| Fullscreen, sembunyikan toolbox, tutup aplikasi | Tombol di toolbox bawah border jendela |
| Screenshot / rekam layar | Tombol aksi cepat di panel *(v1.2.0)* |
| Cek update | Pengaturan → Tentang → Cek update |

## Privasi & izin

Layr tidak punya akun, iklan, analitik, atau pengiriman data. Izin yang dipakai:

| Izin | Kenapa |
| --- | --- |
| Tampilkan di atas aplikasi lain (`SYSTEM_ALERT_WINDOW`) | Bubble, panel, border, dan toolbox adalah overlay. Tanpa ini taskbar tidak bisa melayang. |
| Aksesibilitas (opsional) | Membaca posisi + ukuran jendela aplikasi yang sedang melayang supaya border dan toolbox menempel persis, dan menutup jendela dari tombol ✕. **Hanya membaca nama package dan bounds jendela — tidak membaca isi layar, teks, atau ketikan.** Tanpa izin ini floating tetap jalan, hanya border otomatis yang mati. |
| Usage Access (opsional) | Daftar aplikasi paling aktif di halaman Spek perangkat. |
| Notifikasi + foreground service | Taskbar berjalan sebagai foreground service supaya tidak dibunuh sistem. |
| MediaProjection *(v1.2.0)* | Screenshot dan rekam layar, hanya setelah kamu menyetujui dialog izin sistem. |
| Launch on boot (opsional) | Menyalakan taskbar otomatis setelah HP restart, bila diaktifkan. |
| Internet + install packages | Hanya untuk cek update dan menginstall APK versi baru dari GitHub Releases. |
| Kill background processes | Tombol ✕ toolbox menutup jendela aplikasi sekaligus mematikan proses latarnya. |

## Batas yang jujur

Layr dibangun di atas kemampuan yang memang disediakan Android untuk aplikasi pihak ketiga, jadi ada batas yang tidak bisa dilompati:

- **Freeform bergantung ROM dan aplikasi target.** Hasil akhir ukuran/posisi jendela adalah keputusan sistem. ROM bisa mengecilkan jendela dari bounds yang diminta (Layr mengompensasinya sejauh bisa), dan aplikasi yang tidak deklarasi resizeable bisa tampil sempit di jendela kecil. Bila sistem menolak floating, Layr menampilkannya apa adanya di diagnostik — tidak diam-diam gagal.
- **Satu border per aplikasi, bukan per jendela.** Dua jendela floating dari aplikasi yang sama berbagi satu border/toolbox.
- **Kartu recents tidak bisa dihapus pihak ketiga.** Tombol ✕ menutup jendela dan mematikan proses latar, tetapi kartu recents adalah snapshot sistem dan mungkin tetap terlihat.
- **RAM/CPU per aplikasi lain tidak bisa dibaca** aplikasi pihak ketiga; daftar aplikasi aktif menampilkan porsi aktivitas foreground, bukan angka RAM karangan.
- **Debug-signed, bukan Play Store.** APK rilis ditandatangani debug key yang sama antarversi sehingga update bisa install menimpa versi sebelumnya. Layr belum siap distribusi Play Store.
- **Desktop mode tidak didukung** untuk aplikasi pihak ketiga di HyperOS; Layr menyatakannya terus terang di pengaturan, bukan berpura-pura bisa.

## Build dari source

Butuh Android SDK 34 dan JDK 17.

```bash
# Jalur manual yang dipakai untuk rilis resmi repo ini:
./build-manual.sh
```

Script tersebut menjalankan pipeline manual (aapt2 → kotlinc → d8 → zipalign → apksigner) dan menghasilkan APK siap install. Struktur Gradle standar (`build.gradle`, `settings.gradle`, `app/`) juga disertakan untuk yang ingin membuka proyek di Android Studio.

Dua hal penting sebelum mengubah kode:

- **`targetSdk` sengaja 27 — jangan dinaikkan sembarangan.** Layr membuka freeform window lewat refleksi hidden API `ActivityOptions.setLaunchWindowingMode(FREEFORM)` + launch bounds, dengan hidden-API exemption yang dipasang sebelum refleksi. Enforcement Android memblokir refleksi ini pada `targetSdk ≥ 28`, jadi menaikkan targetSdk bisa mematikan floating secara diam-diam. `minSdk` adalah 26.
- **`version.json`** di root repo adalah info versi rilis terakhir (cadangan pengecekan update); naikkan bersama `versionCode`/`versionName` saat merilis.

## Struktur proyek

```
layr/
├── app/src/main/
│   ├── java/com/azerostudio/layr/
│   │   ├── MainActivity.kt              # Dashboard
│   │   ├── SettingsActivity.kt          # Pengaturan
│   │   ├── DeviceActivity.kt            # Spek perangkat
│   │   ├── OverlayService.kt            # Bubble, panel, border, toolbox, freeform launch
│   │   ├── LayrAccessibilityService.kt  # Bounds jendela untuk border otomatis
│   │   ├── Capture.kt                   # Screenshot & rekam layar (v1.2.0)
│   │   ├── Diag.kt                      # Diagnostik per fitur
│   │   ├── Updater.kt                   # Update dari GitHub Releases
│   │   ├── Icons.kt                     # Ikon vektor UI
│   │   └── BootReceiver.kt              # Launch on boot
│   └── res/                             # Resource Android
├── build-manual.sh                      # Pipeline build rilis
├── version.json                         # Info versi rilis terakhir
└── PRD.md                               # Dokumen kebutuhan produk
```

## Roadmap

- [x] Bubble taskbar + panel grid aplikasi
- [x] Floating window freeform + multi-floating
- [x] Border + toolbox mengikuti jendela asli (aksesibilitas)
- [x] Multi border persisten per aplikasi
- [x] Kompensasi clamp ukuran jendela HyperOS
- [x] Dashboard + spek perangkat live
- [x] Update dalam aplikasi via GitHub Releases
- [x] Diagnostik per fitur + salin laporan
- [ ] Screenshot & rekam layar *(v1.2.0)*
- [ ] Screenshot resmi untuk README ini
- [ ] Penyempurnaan UX pengaturan berkelanjutan

Roadmap bersifat arah pengembangan, bukan janji tanggal rilis.

## Lisensi

Belum ditentukan. Semua hak cipta © AzeroStudio.

---

<div align="center">

**Layr** — taskbar melayang ringan oleh **AzeroStudio**.
Laporan bug paling membantu bila disertai salinan laporan diagnostik dari Pengaturan → Lanjutan.

</div>
