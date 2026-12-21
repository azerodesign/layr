# Layr

Taskbar melayang (floating taskbar) super ringan buat HP Android.
Bubble kecil nempel di tepi layar — ketuk buat buka panel taskbar:
grid semua aplikasi + search + pin favorit. Ketuk aplikasi, aplikasi
kebuka sebagai **jendela melayang (freeform)** di atas aplikasi lain,
tanpa keluar ke home screen.

Dibuat oleh **AzeroStudio**. Package `com.azerostudio.layr`,
minSdk 26, APK di bawah 1 MB, Kotlin + Views bawaan Android,
nol dependency runtime, tanpa akun, tanpa iklan, tanpa analitik.

## Fitur

- **Bubble melayang** — snap ke tepi layar, seret buat pindah,
  tahan lama buat collapse jadi pill kecil.
- **Panel taskbar** — jam/tanggal, aplikasi favorit ter-pin,
  aplikasi terakhir dibuka, search, grid semua aplikasi.
  Ketuk aplikasi = buka; tahan lama = pin/unpin favorit.
- **Floating window (freeform)** — aplikasi dibuka sebagai jendela
  melayang dengan ukuran yang bisa diatur (Phone/Besar/Setengah/
  Kecil), bisa multi-floating beberapa aplikasi sekaligus.
- **Border + toolbox** — bingkai ungu mengikuti posisi dan ukuran
  jendela asli secara real-time, dengan toolbox di bawahnya:
  fullscreen, perkecil, perbesar, pindah posisi, buka panel,
  sembunyikan toolbox, tutup aplikasi.
- **Dashboard** — status taskbar, izin, dukungan floating,
  diagnostik launch terakhir, akses cepat.
- **Spek device** — model, sistem, chipset, RAM, storage, baterai,
  layar, uptime, grafik denyut (heartbeat) RAM/CPU live, dan daftar
  aplikasi paling aktif dari Usage Access.
- **Pengaturan lengkap** — umum (layout grid/list, posisi, search,
  collapse behavior, launch on boot), tampilan (5 tema warna,
  ukuran bubble, animasi), recent apps, mode freeform, lanjutan
  (diagnostik jujur), tentang.
- **Update dalam aplikasi** — cek versi terbaru dari GitHub
  Releases, download dan install langsung dari Layr
  (Pengaturan → Tentang → Cek update).

## Cara install

1. Download APK terbaru dari halaman
   [Releases](https://github.com/azerodesign/layr/releases).
2. Buka file APK-nya, izinkan "install dari sumber ini" kalau
   diminta Android.
3. Buka Layr, ketuk **Nyalakan taskbar melayang**, izinkan
   "Tampilkan di atas aplikasi lain" (overlay).
4. Buat border yang nempel persis ke jendela: aktifkan layanan
   **"Layr — border floating otomatis"** di Pengaturan Android →
   Aksesibilitas → Aplikasi terinstal. Bisa juga lewat Layr:
   Pengaturan → Mode freeform → Border otomatis (aksesibilitas).
5. Opsional tapi disarankan di HyperOS/MIUI: matikan penghemat
   baterai untuk Layr dan aktifkan autostart, biar taskbar tidak
   dibunuh sistem. Panduannya ada di dalam aplikasi.

Update berikutnya cukup dari dalam aplikasi:
Pengaturan → Tentang → **Cek update**.

## Izin yang dipakai dan kenapa

| Izin | Kenapa |
| --- | --- |
| Tampilkan di atas aplikasi lain (`SYSTEM_ALERT_WINDOW`) | Bubble, panel, border, dan toolbox adalah overlay. Tanpa ini taskbar tidak bisa melayang. |
| Aksesibilitas (opsional) | Membaca posisi + ukuran jendela aplikasi yang sedang melayang supaya border dan toolbox nempel persis, dan menutup jendela dari tombol ✕. **Hanya membaca nama package dan bounds jendela — tidak membaca isi layar, teks, atau ketikan.** Tanpa izin ini floating tetap jalan, hanya border otomatis yang mati. |
| Usage Access (opsional) | Daftar aplikasi paling aktif di halaman Spek device. Tanpa izin, halaman itu menampilkan penjelasan + tombol izinkan. |
| Notifikasi + foreground service | Taskbar jalan sebagai foreground service supaya tidak dibunuh sistem; notifikasinya dipakai buat buka panel. |
| Launch on boot (opsional) | Nyalakan taskbar otomatis setelah HP restart, kalau diaktifkan di pengaturan. |
| Internet + install packages | Hanya buat cek update dan install APK versi baru dari GitHub Releases. Tidak ada analitik, tidak ada pengiriman data lain. |
| Kill background processes | Tombol ✕ di toolbox menutup jendela aplikasi sekaligus mematikan proses latarnya. |

Catatan jujur soal batas Android: RAM/CPU per aplikasi lain tidak
bisa dibaca aplikasi pihak ketiga, jadi daftar aplikasi aktif
menampilkan porsi aktivitas foreground, bukan angka RAM karangan.
Kartu recents aplikasi yang ditutup juga tidak bisa dihapus
aplikasi pihak ketiga — itu snapshot sistem.

## Catatan freeform di HyperOS

Layr membuka aplikasi sebagai freeform window lewat
`ActivityOptions.setLaunchWindowingMode(FREEFORM)` + launch bounds.
Dua hal penting:

- **targetSdk sengaja 27.** Refleksi hidden API
  `setLaunchWindowingMode` diblokir enforcement Android kalau
  targetSdk ≥ 28. Layr juga memasang hidden-API exemption
  (setara `HiddenApiBypass`) sebelum refleksi. Jangan naikkan
  targetSdk sembarangan — floating-nya bisa mati diam-diam.
- Hasil akhir tetap keputusan sistem dan aplikasi target. HyperOS
  bisa mengecilkan jendela dari bounds yang diminta, dan aplikasi
  yang tidak deklarasi resizeable bisa tampil sempit/zoom di
  jendela kecil. Layr menampilkan diagnostik launch apa adanya di
  Pengaturan → Lanjutan, termasuk kalau sistem menolak floating.

Di HyperOS, freeform biasanya perlu diaktifkan juga dari sisi
sistem (Opsi pengembang → "Aktifkan jendela bentuk bebas" /
"Force activities to be resizable", nama bisa beda per versi).
Panduan + tombol lompat ke Opsi pengembang ada di dalam Layr:
Pengaturan → Mode freeform.

## Build dari source

Butuh Android SDK 34 dan JDK 17:

```bash
gradle assembleDebug
```

APK hasil build ada di `app/build/outputs/apk/debug/`.
`version.json` di root repo adalah info versi rilis terakhir
(cadangan buat pengecekan update).

## Lisensi

Belum ditentukan. Semua hak cipta AzeroStudio.
