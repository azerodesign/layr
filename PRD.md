# PRD — Layr

> Taskbar melayang (floating taskbar) super ringan buat HP Android.
> Status: v1.0 kode selesai (taskbar MVP + recent tray + sembunyikan
> aplikasi + tema/ukuran + panduan anti-kill), APK belum ter-build/teruji di HP. Revisi 21 Desember 2026: arah produk digeser dari panel
> jam/catatan jadi **taskbar** (referensi: Taskbar by FarmerBB,
> `com.farmerbb.taskbar` — open source, gratis, tanpa iklan, tanpa izin
> Internet), tapi versi ramping khusus HP, bukan clone.
> Dokumen ini sumber kebenaran produk: fitur, batasan, dan urutan kerja.

## 1. Ringkasan

Layr adalah taskbar kecil yang melayang di atas aplikasi lain. Bubble
kecil nempel (snap) di tepi layar; ketuk → panel taskbar kebuka: grid
semua aplikasi + search, pin aplikasi favorit, recent apps tray buat
switch cepat. Ketuk aplikasi → aplikasi kebuka. Seret bubble → pindah
sisi/posisi.

Nilai jualnya bukan fitur segudang, tapi **ringan + phone-first**:
Kotlin + Views bawaan Android, nol dependency runtime, target APK di
bawah 1 MB, satu foreground service, tanpa polling/background loop,
**tanpa izin Internet sama sekali**. Taskbar referensi lahir buat
tablet/desktop dengan opsi segudang; Layr kebalikannya — dirancang
buat HP kentang dan HP yang storage/RAM-nya sesak, dan tahan
dibunuh battery saver OEM (HyperOS-proof sebisa mungkin).

## 2. Masalah

- Pindah aplikasi di HP itu lambat: keluar ke home, cari ikon, buka —
  berulang puluhan kali sehari. Recent apps bawaan juga sering
  dibersihkan OEM.
- Aplikasi taskbar/floating yang ada umumnya berat atau dirancang
  buat tablet/desktop: opsi numpuk, iklan, makan RAM/storage.
- HP kelas bawah / storage hampir penuh tidak sanggup menjalankan
  overlay berat tanpa lag atau dibunuh sistem.
- Freeform window (aplikasi lain jadi jendela melayang) tidak bisa
  dijamin: tergantung dukungan sistem/OEM dan deklarasi resizeable
  aplikasi target. Contoh nyata (tes owner 2026-12-21): WhatsApp
  biasa di freeform window tampil kecil karena manifest-nya tidak
  sepenuhnya resizeable, sedangkan WhatsApp Business aman dan bisa
  besar — bukti batasnya di aplikasi target, bukan taskbar. Layr
  tidak menjanjikan freeform sempurna; launch biasa jalur utama,
  freeform bonus. TAPI Layr wajib berusaha membetulkan kasus seperti
  WhatsApp biasa (lihat §5.3): ukuran window per aplikasi bisa
  diatur/diingat, launch bounds dipaksa lebih besar, dan kalau
  aplikasi tetap menolak, Layr jujur bilang batasnya di aplikasi
  itu — bukan diam saja membiarkan window kecil.

## 3. Pengguna

- Pemilik HP Android kelas bawah/menengah (RAM kecil, storage sesak)
  yang sering switch aplikasi: chat, game, belajar, kerja.
- Pengguna yang mau akses cepat ke aplikasi favorit dari mana saja
  tanpa keluar ke home screen.
- Bukan target: pengguna yang butuh desktop mode / display eksternal,
  floating browser/video player penuh, atau window manager umum.

## 4. Tujuan & metrik sukses

| Tujuan | Ukuran |
|---|---|
| APK sangat kecil | Release universal APK (minified, tanpa debug symbols) < 1 MB, diukur di CI tiap build; tanpa dependency runtime |
| Ringan saat jalan | 1 foreground service, 0 polling loop, bubble idle tidak menggambar ulang, daftar aplikasi di-cache (bukan scan tiap buka panel) |
| Cepat dipakai | Dari izin overlay granted sampai bubble muncul < 3 detik; panel kebuka < 300 ms dari ketuk |
| Switch cepat | Aplikasi favorit ter-pin bisa dibuka maksimal 2 ketuk dari aplikasi apa pun |
| Tidak mengganggu | Bubble snap tepi + bisa disembunyikan (collapse), panel tutup 1 ketuk, matikan total dari panel/layar utama |
| Privasi | Nol izin Internet, nol analitik/iklan/akun; daftar aplikasi tidak pernah keluar HP |
| Tahan dibunuh sistem | Foreground service + panduan battery optimization per OEM |

Non-goals (sengaja TIDAK dikerjakan):
- Clone Taskbar FarmerBB: desktop mode, display eksternal, opsi
  segudang khas tablet/desktop.
- Floating browser, video player, atau mini-app di dalam panel.
- Memaksa aplikasi lain jadi freeform window (tidak bisa dijamin;
  lihat §2). Freeform hanya bonus kalau sistem + aplikasi target
  mendukung, bukan janji produk.
- Akun/login, sinkronisasi cloud, analitik, iklan, izin Internet.
- Library UI (Compose/Material) — Views bawaan saja.
- Support Android di bawah API 26.

## 5. Fitur

### 5.1 Sudah ada (v0.1 scaffold)

- Layar utama: minta izin overlay (`SYSTEM_ALERT_WINDOW`), tombol
  nyalakan/matikan bubble.
- Bubble bulat melayang di atas aplikasi lain, bisa diseret bebas.
- Ketuk bubble → panel: jam + tanggal, catatan cepat, tombol
  tutup panel dan matikan Layr.
- Foreground service agar tidak gampang dibunuh sistem.
- Build APK otomatis via GitHub Actions (artifact `layr-debug-apk`).

Status jujur v0.1: kode + XML tervalidasi dan ter-review, tapi APK
**belum ter-build dan belum teruji di HP fisik**. Itu gerbang pertama
sebelum fitur taskbar apa pun (lihat §8). Panel jam/catatan v0.1
adalah fondasi overlay-nya; isinya diganti taskbar di v0.2.

Definition of done v0.1 (semua wajib lulus sebelum label "siap pakai"):
- [ ] Clean build di GitHub Actions sukses, ukuran APK tercatat < 1 MB.
- [ ] Terpasang di HP fisik low-end nyata (minimal 1 perangkat, catat
      model + versi Android; idealnya juga API 26).
- [ ] Izin overlay: minta → diberikan → bubble muncul; ditolak →
      penjelasan jelas, tidak crash.
- [ ] Bubble bisa diseret, ketuk buka/tutup panel, matikan dari panel
      dan layar utama.
- [ ] Notifikasi foreground service tampil selama bubble aktif
      (wajib Android, dijelaskan ke pengguna, bukan disembunyikan).
- [ ] Rotasi layar & restart aplikasi tidak bikin bubble dobel/hilang diam-diam.

### 5.2 Berikutnya (prioritas urut — arah taskbar)

1. **Taskbar MVP** — panel diganti taskbar: grid semua aplikasi
   (ikon + nama, dari PackageManager, di-cache dan di-refresh saat
   aplikasi terpasang/dihapus), search aplikasi, ketuk = buka
   aplikasi (launch biasa) + panel otomatis nutup.
2. **Pin favorit** — aplikasi ter-pin tampil di baris atas panel,
   maksimal 2 ketuk dari mana saja; pin/unpin dari panel, disimpan
   lokal.
3. **Bubble snap tepi + collapse** — bubble nempel rapi di tepi
   kiri/kanan, bisa disembunyikan jadi garis kecil, posisi diingat.
4. **Recent apps tray** — aplikasi yang baru dibuka lewat Layr
   tampil buat switch cepat (riwayat lokal Layr sendiri; bukan
   membaca recents sistem yang butuh izin khusus).
5. **Blocklist aplikasi** — sembunyikan aplikasi tertentu dari grid
   (aplikasi sistem/jarang dipakai), disimpan lokal.
6. **Anti-kill per OEM** — panduan battery optimization (Xiaomi/
   HyperOS, Samsung, Oppo/Vivo, dll.) di layar utama.
7. **Tema + ukuran bubble/panel bisa diatur** — sederhana, lokal.

Jam/tanggal + catatan cepat v0.1: dipertahankan hanya kalau tidak
mengganggu taskbar (mis. baris kecil di atas panel); kalau bikin
panel ramai, dibuang. Taskbar adalah produknya.

### 5.3 Ide nanti (belum dijanjikan)

- **Freeform launch (bonus)** — buka aplikasi sebagai freeform
  window kalau sistem mendukung (Android 7+; sebagian versi butuh
  adb sekali saat setup, seperti Taskbar referensi). Wajib disertai
  penjelasan jujur: ukuran/dukungan tergantung aplikasi target
  (contoh WhatsApp tampil kecil), launch biasa tetap default.
- **Perbaikan window aplikasi bandel (kasus WhatsApp biasa)** —
  kebutuhan owner 2026-12-21: WhatsApp biasa tampil kecil di
  freeform sedangkan WhatsApp Business normal; Layr harus berusaha
  membetulkannya, bukan pasrah. Jalur yang dicoba berurutan:
  (1) launch bounds eksplisit besar via ActivityOptions saat
  membuka; (2) ukuran window per aplikasi disimpan dan dipaksa
  ulang tiap launch (jangan ikut ukuran kecil bawaan aplikasi);
  (3) preset ukuran (kecil/sedang/besar/full) per aplikasi yang
  bisa dipilih user; (4) kalau sistem/aplikasi tetap menolak
  resize (manifest tidak resizeable), tampilkan penjelasan jujur
  + tombol buka biasa. Batas jujur: Layr tidak bisa mengubah
  manifest aplikasi lain tanpa root, jadi hasil akhir tergantung
  seberapa jauh sistem mau memaksa — yang dijanjikan adalah
  usaha maksimal + transparansi, bukan sulap.
- Tombol back/home/recents via Accessibility Service (opsional,
  izin terpisah, hanya kalau benar-benar dibutuhkan — Taskbar
  referensi memakainya hanya untuk itu).
- Posisi bubble diingat per aplikasi.
- Sembunyikan bubble otomatis saat keyboard/fullscreen game.
- Panel kalkulator / timer / catatan cepat.

Ide masuk daftar ini dulu; naik ke §5.2 hanya kalau tetap ringan
(tidak menambah dependency, tidak menambah loop, tidak menambah
izin tanpa alasan tertulis).

## 6. Pengalaman pengguna (alur utama)

1. Buka Layr → layar utama menjelaskan izin overlay, tombol minta izin.
2. Izin diberikan → tombol "Nyalakan" aktif → bubble muncul nempel
   di tepi layar.
3. Di aplikasi lain: ketuk bubble → panel taskbar kebuka (favorit
   di atas, grid + search di bawah); ketuk aplikasi → aplikasi
   kebuka, panel nutup sendiri.
4. Seret bubble → pindah posisi/sisi, snap ke tepi terdekat.
   Collapse → bubble jadi garis kecil di tepi, ketuk buat muncul lagi.
5. Matikan total: dari panel atau layar utama → bubble hilang,
   service berhenti.
6. Izin overlay dicabut sistem → Layr kembali ke langkah 1 dengan
   penjelasan, bukan crash/diam.

Prinsip UX: satu bubble, satu panel, tidak ada menu berlapis.
Aplikasi favorit maksimal 2 ketuk. Teks bahasa Indonesia santai.

## 7. Teknis

- Bahasa/UI: Kotlin + Android Views bawaan. Nol dependency runtime.
  Rust tidak dipakai: overlay wajib lewat WindowManager + lifecycle
  Android yang rumahnya di Kotlin; Rust hanya masuk akal buat core
  logic berat via JNI, dan Layr tidak punya itu.
- Package: `com.azerostudio.layr` · minSdk 26 · targetSdk 34.
- Komponen: `MainActivity` (izin + on/off), `OverlayService`
  (foreground service, bubble + panel taskbar via WindowManager).
- Izin: `SYSTEM_ALERT_WINDOW` (overlay), foreground service,
  `QUERY_ALL_PACKAGES` hanya kalau terbukti perlu buat daftar
  aplikasi (di Android 11+ visibilitas paket dibatasi; alternatif
  `<queries>` di manifest lebih sempit dan lebih disukai).
  **Tidak ada izin Internet.** Tidak ada izin lain tanpa alasan
  tertulis di PRD ini. Accessibility Service hanya ide §5.3.
- Daftar aplikasi: PackageManager, ikon di-cache di memori dengan
  batas ukuran, refresh saat paket berubah (broadcast), bukan
  polling. Aplikasi yang tidak punya launcher entry tidak ditampilkan.
- Data: lokal saja (pin, blocklist, tema, posisi, riwayat launch
  Layr) — SharedPreferences/file lokal. Tidak ada jaringan, tidak
  ada akun, tidak ada analitik. Pengguna bisa menghapus semua data
  dari layar utama.
- Foreground service wajib notifikasi permanen selama bubble aktif;
  tipe service dan batasan start dari background mengikuti aturan
  Android targetSdk 34. Izin overlay ditolak/dicabut = fallback
  penjelasan (§6.6), bukan crash.
- Build: GitHub Actions (`.github/workflows/apk.yml`), artifact
  `layr-debug-apk`. Lokal: `gradle assembleDebug` (Android SDK 34, JDK 17).
- Aturan ringan (tidak boleh dilanggar diam-diam):
  - Dependency runtime baru = harus dibenarkan di PRD + ukuran APK
    tetap < 1 MB.
  - Tidak ada polling/background loop; daftar aplikasi di-cache.
  - Tidak ada SDK analitik/iklan, tidak ada izin Internet.

## 8. Rencana rilis

| Versi | Isi | Gerbang selesai |
|---|---|---|
| v0.1 | Scaffold bubble + panel (sudah) | APK ter-build via Actions, terpasang & jalan di HP fisik |
| v0.2 | Taskbar MVP: grid + search + launch, pin favorit, snap tepi + collapse | Teruji di HP fisik, APK tetap < 1 MB, panel kebuka < 300 ms |
| v0.3 | Recent tray (riwayat Layr), blocklist, tema/ukuran | Teruji di HP fisik |
| v0.4 | Anti-kill per OEM, poles UX | Stabil dipakai harian di HP target |
| v1.0 | Rilis publik | Keputusan distribusi (§10) diambil, wording jujur soal freeform & anti-kill |

Urutan tidak bisa dilompati: v0.1 belum teruji di HP = belum ada
dasar buat nambah fitur.

## 9. Risiko & mitigasi

- **Dibunuh OEM** (battery saver agresif, HyperOS termasuk) →
  foreground service + panduan per OEM (§5.2.6). Ini best effort,
  BUKAN jaminan anti-kill: sebagian OEM tetap membunuh, pengguna
  mungkin harus mengecualikan Layr dari battery optimization manual.
  Wording di aplikasi tidak boleh menjanjikan sebaliknya.
- **Ekspektasi freeform** (pengguna berharap semua aplikasi jadi
  jendela melayang; aplikasi seperti WhatsApp tampil kecil) →
  launch biasa adalah default dan janji produk; freeform hanya
  bonus §5.3 dengan penjelasan batas aplikasi target. Jangan
  memasarkan Layr sebagai window manager.
- **Daftar aplikasi berat** (ratusan aplikasi + ikon) → cache ikon
  terbatas, grid di-recycle, scan hanya saat paket berubah.
  Ukuran APK dan RAM panel diukur di HP target, bukan emulator saja.
- **Visibilitas paket Android 11+** → pakai `<queries>` sesempit
  mungkin; `QUERY_ALL_PACKAGES` hanya dengan alasan tertulis dan
  sadar konsekuensi kebijakan Play Store.
- **Bubble mengganggu** (menutup tombol/keyboard, susah dipindah) →
  snap tepi, collapse, ukuran sentuh layak, content description
  buat aksesibilitas, sembunyikan/matikan cepat selalu 1-2 ketuk.
- **Izin overlay ditolak/dicabut** → alur §6.6, penjelasan jelas,
  tidak crash.
- **Kebijakan Play Store soal overlay** → rilis awal via APK langsung/
  GitHub; Play Store diputuskan belakangan, bukan penghalang v1.0.
- **Fitur creep bikin berat / jadi clone Taskbar** → non-goals §4 +
  aturan ringan §7; tiap fitur baru wajib lolos pertanyaan
  "tetap < 1 MB, tanpa loop, tanpa izin Internet?"

## 10. Keputusan terbuka

- Nama final: "Layr" dipakai scaffold; alternatif Ngambang/Floaty/
  AzeroFloat/Melayang. Rename gampang sebelum rilis publik.
- Ikon & identitas visual bubble (sekarang ungu polos).
- Jam/catatan v0.1 dipertahankan sebagai baris kecil atau dibuang
  saat taskbar masuk (§5.2).
- Freeform launch (§5.3): dikerjakan atau tidak, dan di versi berapa.
- Distribusi v1.0: GitHub release saja atau Play Store juga.
- Lisensi repo (kalau publik).

## 11. Referensi

- Taskbar by FarmerBB (`com.farmerbb.taskbar`, Play Store + open
  source) — referensi fitur taskbar: start menu grid/list, recent
  tray, collapse/hide, pin, blocklist, freeform Android 7+ tanpa
  root (Android 8–9 adb sekali), desktop mode Android 10+,
  accessibility opsional buat tombol navigasi, tanpa izin Internet.
  Layr mengambil arah taskbar-nya, bukan cakupan desktop-nya.
- `README.md` — ringkasan + cara build.
- `app/src/main/java/com/azerostudio/layr/` — MainActivity, OverlayService.
- `.github/workflows/apk.yml` — build APK otomatis.
