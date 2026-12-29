<p align="center">
  <img src="src-tauri/icons/128x128@2x.png" width="110" alt="Multi-Muse" />
</p>

<h1 align="center">Multi-Muse</h1>

<p align="center">
  Pengelola banyak akun <strong>Meta Muse (muse.ai)</strong> dan situs AI lain untuk <strong>Windows</strong> (Rust), <strong>Android</strong> (Kotlin + Jetpack Compose) dan <strong>web</strong> (hosting sendiri).<br />
  <strong>Dibuat Oleh Harindra Darmawan · By Vibetool.Id</strong>
</p>

<p align="center">
  <a href="https://github.com/dirazerita/Multi-Muse/releases/latest">⬇️ Unduh MSI, Portable, APK Android &amp; Web (Releases)</a>
</p>

---

## Apa ini?

Multi-Muse membantu memakai banyak akun Meta Muse (dan ChatGPT, Gemini, Claude, Grok, Perplexity, DeepSeek, Qwen dan lainnya) tanpa logout-login berulang. Di Windows dan Android, setiap akun memakai **sesi browser terpisah**, jadi cookie dan penyimpanan tiap akun tidak tercampur. Login dilakukan di **halaman resmi** situsnya, dan semua data **hanya disimpan di perangkat kamu**.

Multi-Muse adalah implementasi tersendiri yang terinspirasi dari [muse-switcher](https://github.com/lucaisgrowing/muse-switcher) (lisensi MIT) dan ide-ide [MuseDesk](https://github.com/Uki1206/muse-desk). Tidak ada kode MuseDesk yang disalin.

| Versi | Folder | Isi |
| --- | --- | --- |
| Windows | `src-tauri/`, `ui/` | Aplikasi Rust (Tauri 2 + WebView2), MSI dan portable |
| Android | `ANDROID/` | Proyek Android Studio (Kotlin + Jetpack Compose) dan APK siap pasang di `ANDROID/APK/` |
| Web | `web/` | Dasbor statis + sinkron PHP opsional untuk hosting sendiri |
| Bersama | `shared/` | Skrip pembaca kuota Muse (salinannya ada di `ANDROID/app/src/main/assets/`) |

## Fitur versi Windows

- **Tampilan baru (v0.6)**: tema terang ungu dengan menu ikon di kiri (Beranda, Akun, Bagi Layar, Kirim ke Banyak, Kartu Teks, Grup, Koneksi, Pengaturan) dan halaman **Beranda** berisi ringkasan akun, token, menu bergambar, tombol cepat, situs AI dan akun yang terakhir dipakai. Tema gelap tetap tersedia lewat tombol **Tema**.
- **Banyak akun, sesi terpisah**: tiap akun punya folder profil WebView2 sendiri.
- **Situs AI lain**: saat menambah akun, pilih Muse, ChatGPT, Gemini, Claude, Grok, Perplexity, Copilot, DeepSeek, Qwen, Kimi, Manus, Genspark, Poe, Meta AI, atau alamat https lain.
- **Kuota Muse terlihat langsung** di bawah nama akun (persen paket, waktu reset, token tambahan) dan di bilah atas, diperbarui berkala atau lewat **⟳**.
- **Jumlah token per akun** ("1 miliar token tersisa") dengan warna hijau/kuning/merah dibanding akun lain, total token semua akun, dan pilihan urutan **Token terbanyak** / **Token tersedikit**.
- **Layar bagi**: dua akun berdampingan, lebar bisa diseret, kiri/kanan bisa ditukar (**Ctrl+\\**).
- **Grup akun**: menu Grup untuk membuat grup, memilih akun-akunnya sekaligus, mengganti nama atau menghapus grup. Klik nama grup di bilah grup untuk menampilkan hanya akun di grup itu, dan tidurkan satu grup sekaligus untuk menghemat memori.
- **Koneksi (seperti Gemuse)**: satu jalur koneksi untuk semua akun lewat **VLESS**, **VMess**, **Tunnel SSH**, **Proxy SOCKS5** atau **Proxy HTTP**. Tempel tautan `vless://` / `vmess://` (TCP, header HTTP, WebSocket, gRPC, HTTPUpgrade, XHTTP, dengan TLS atau REALITY), atau isi alamat, port dan login. Status, IP keluar dan tombol Tes koneksi tampil di menu Koneksi dan di atas daftar akun. Selama koneksi dipakai, halaman Muse hanya dimuat lewat jalur itu; bila putus, tidak dimuat langsung. Kunci server SSH dicatat dan Multi-Muse berhenti bila kuncinya berubah. Profil disimpan terenkripsi (Windows DPAPI) dan tidak ikut cadangan.
- **Catatan per akun**: tulis untuk apa akun itu dibuat. Catatan tampil di kartu akun (dua baris), bisa diubah dengan sekali klik ("+ Catatan"), ikut dicari dan ikut cadangan.
- **Tidurkan otomatis** akun yang tidak dipakai setelah 15/30/60/120 menit (login tetap tersimpan).
- **Kartu teks**: simpan teks yang sering dipakai dan sisipkan ke kolom chat akun aktif.
- **Kirim teks ke beberapa akun**: isi teks yang sama ke kolom chat beberapa akun sekaligus. Bawaannya hanya mengisi; kirim otomatis harus dicentang sendiri.
- **Kunci PIN** (**Ctrl+L**): menyembunyikan semua akun sampai PIN dimasukkan.
- **Mode mini** (**Ctrl+M**): jendela kecil yang selalu di atas.
- **Palet perintah** (**Ctrl+K**), **Ctrl+Tab** untuk akun berikutnya, **Ctrl+1 … Ctrl+9**, **Ctrl+Shift+B** untuk kirim teks.
- **Semua akun bernomor** dan jumlah akun tampil di atas daftar. Nomor akun tetap sama saat dicari, difilter atau diurutkan.
- **Cadangan**: simpan dan pulihkan daftar akun, grup, catatan dan kartu (tanpa data login), bisa dibuka juga di versi Android dan web.
- **Tema terang/gelap**, navigasi (kembali, maju, muat ulang, halaman awal, salin tautan, buka di browser), hemat RAM, mode portable.
- **Privasi**: tidak ada server, telemetri, atau sinkronisasi. Halaman situs tidak punya akses ke perintah aplikasi.

Pintasan keyboard berlaku saat fokus ada di panel Multi-Muse (bukan di dalam halaman situs).

## Fitur versi Android

- Proyek Gradle standar di folder `ANDROID/`: buka folder itu lewat **Android Studio → File → Open**, tunggu sinkron Gradle, lalu **Run**. Komponen koneksi (folder `gateway/`, bahasa Go) ikut dibangun bila [Go](https://go.dev) terpasang; tanpa Go, aplikasi tetap jadi tetapi menu Koneksi tidak bisa dipakai. Panduan lengkap ada di `ANDROID/BACA-SAYA.md`.
- **Koneksi** yang sama dengan versi Windows (VLESS, VMess, Tunnel SSH, Proxy SOCKS5, Proxy HTTP) untuk semua akun, di Beranda dan Lainnya → Koneksi. Profil disimpan terenkripsi dengan kunci Android Keystore.
- APK terbaru yang siap dipasang ada di `ANDROID/APK/`, diperbarui otomatis setiap kode Android berubah.
- Banyak akun dengan **profil WebView terpisah** per akun (fitur Multi-Profile dari AndroidX WebKit). Bila WebView perangkat belum mendukungnya, aplikasi memberi tahu dan semua akun memakai satu sesi; perbarui "Android System WebView" di Play Store untuk mengaktifkannya.
- Kuota Muse dibaca dengan skrip yang sama dengan versi Windows dan tampil di daftar akun serta bilah atas, termasuk jumlah token per akun, total token dan urutan menurut token.
- Tampilan bernavigasi bawah: **Beranda** (ringkasan, aksi cepat, alat), **Akun** (kartu akun dengan status, kuota dan token), **Kirim** (isi teks ke banyak akun), **Bandingkan** (peringkat token) dan **Lainnya** (pengaturan). Mode terang/gelap dan empat warna aksen.
- Dikte suara ke kolom chat, prompt tersimpan yang bisa disisipkan, Keep-Alive per akun, tes koneksi semua akun Muse, sesi terbuka, grup, bunyi pemberitahuan.
- Situs AI lain, grup, warna, catatan, sematkan, hapus data login per akun, unggah file di halaman, cadangan dengan format yang sama.
- Gambar layar terbaru ada di `ANDROID/screenshots/` (dibuat otomatis di emulator GitHub Actions dengan data contoh).
- APK juga dilampirkan di Releases. Android akan meminta izin "instal dari sumber tidak dikenal".

## Versi web

Dasbor untuk hosting sendiri: daftar akun, catatan, grup, kuota yang dicatat manual dengan hitung mundur reset, tautan cepat, kartu teks, cadangan, dan sinkron PHP opsional. Situs AI dibuka di tab baru karena tidak bisa ditampilkan di dalam halaman lain, dan versi web tidak bisa memisahkan sesi login. Panduan pasang ada di [`web/BACA-SAYA.md`](web/BACA-SAYA.md).

### Yang sengaja tidak disertakan

- **Rotasi akun otomatis saat kuota habis** dan **percakapan otomatis antar-akun**: aturan integritas akun Meta menyasar akun yang dijalankan otomatis untuk mengakali batas layanan.
- **Persetujuan alat/agen otomatis** dan **agen CLI**.
- **Mengganti identitas browser** agar login Google lolos di aplikasi: itu mengakali pemeriksaan keamanan Google. Pakai cara login lain yang ditawarkan situs.
- **Proxy per akun** (koneksi selalu satu untuk semua akun), **impor cookie dari browser**, **proxy sesi Muse di server** (seperti muse2api), sinkron cloud pihak ketiga (WebDAV), relay ke ponsel, dan pembaruan otomatis.

## Unduh dan pasang

Buka halaman [Releases](https://github.com/dirazerita/Multi-Muse/releases/latest), lalu pilih:

| File | Untuk |
| --- | --- |
| `Multi-Muse-<versi>-Windows-x64.msi` | Installer Windows biasa. Data disimpan di `%LOCALAPPDATA%\MultiMuse`. |
| `Multi-Muse-<versi>-Windows-x64-Portable.zip` | Tanpa instal. Ekstrak, jalankan `Multi-Muse.exe`. Data disimpan di `MultiMuseData` di samping exe. |
| `Multi-Muse-<versi>-Android.apk` | APK Android siap pasang. Android 8.0 ke atas. |
| `Multi-Muse-<versi>-Web.zip` | Versi web untuk diunggah ke hosting. Lihat `BACA-SAYA.md` di dalamnya. |
| `SHA256SUMS.txt` | Checksum file. |

Kebutuhan: Windows 10/11 64-bit dengan Microsoft Edge WebView2 Runtime (sudah ada di hampir semua Windows 10/11; installer MSI akan memasangnya bila belum ada).

> **Peringatan SmartScreen**: build ini belum ditandatangani sertifikat kode, jadi Windows bisa menampilkan "Windows protected your PC". Klik **More info → Run anyway**.

## Cara pakai

1. Klik **Tambah Akun**, isi nama (misalnya "Kerja") dan catatan bila perlu.
2. Halaman muse.ai terbuka di kanan. Login seperti biasa.
3. Tambah akun lain dengan cara yang sama. Ganti akun lewat panel akun atau Ctrl+angka. Aplikasi dibuka di **Beranda**; klik **Lanjutkan** untuk akun terakhir (halamannya sudah dimuat di latar), atau **Akun** di menu kiri untuk daftar akun.
4. Menu **⋯** di tiap akun: segarkan kuota, ubah, sematkan, pindah urutan, tutup tampilan, keluar akun, hapus.
5. Kuota tiap akun muncul di bawah namanya setelah akun dibuka dan login. Klik **⟳** di samping persen untuk membaca ulang; untuk akun yang tertutup, tombol itu memuat akun di latar tanpa memindahkan tampilan. **⟳ Segarkan kuota** di atas daftar membaca ulang semua akun yang sedang terbuka. Interval otomatis diatur di **⚙ Pengaturan**.

> Cara membaca kuota mengikuti pendekatan muse-switcher (memanggil data langganan yang sama dengan panel Usage di muse.ai). Bila Muse mengubah situsnya, kuota bisa tampil "belum terbaca" sampai aplikasi diperbarui; fitur lain tetap jalan. Multi-Muse tidak pernah berpindah akun secara otomatis berdasarkan kuota.

## Build dari source

Butuh Windows 10/11, [Rust stable](https://rustup.rs), Node.js 18+ (untuk Tauri CLI) dan [Go](https://go.dev) 1.27+ (untuk komponen koneksi `mm-gate.exe`).

```powershell
cd gateway
go test ./...
go build -trimpath -ldflags "-s -w" -o ../src-tauri/binaries/mm-gate-x86_64-pc-windows-msvc.exe .
cd ../src-tauri
cargo test
cd ..
npx --yes @tauri-apps/cli@2 build --bundles msi
```

Hasil:

- `src-tauri/target/release/Multi-Muse.exe` (aplikasi; taruh file `portable.flag` di sampingnya untuk mode portable)
- `src-tauri/target/release/bundle/msi/*.msi`

Android: buka folder `ANDROID/` di Android Studio (versi terbaru, JDK 17 bawaan Android Studio), atau dari terminal:

```bash
cd ANDROID
./gradlew assembleRelease
# hasil: ANDROID/app/build/outputs/apk/release/app-release.apk
```

GitHub Actions (`.github/workflows/build-windows.yml`) membangun MSI, zip portable, APK Android dan zip web di setiap push, menyimpan APK terbaru ke `ANDROID/APK/`, dan melampirkan semuanya ke Release saat rilis dengan tag `v*` diterbitkan. Skrip `shared/quota-trigger.js` dan salinannya di `ANDROID/app/src/main/assets/` harus sama; build Android memeriksanya.

## Struktur

```
src-tauri/        aplikasi Rust (Tauri 2)
  src/lib.rs      jendela, perintah IPC
  src/manager.rs  akun, webview per akun, tata letak
  src/store.rs    penyimpanan JSON lokal
  src/quota.rs    pembacaan kuota Muse
  src/inject.rs   mengisi teks ke kolom chat
  src/conn.rs     profil koneksi (terenkripsi) dan menjalankan mm-gate
gateway/          mm-gate (Go): VLESS/VMess/SOCKS5/HTTP lewat Xray-core, tunnel SSH
ui/               panel pengelola (HTML/CSS/JS tanpa build step)
shared/           skrip kuota bersama (Windows; salinannya dipakai Android)
ANDROID/          proyek Android Studio (Kotlin + Jetpack Compose)
  APK/            APK siap pasang dan INFO.txt
  app/            modul aplikasi (kode di src/main/java/id/vibetool/multimuse)
web/              dasbor web + api.php sinkron opsional
packaging/        catatan rilis dan berkas portable
```

## Lisensi

MIT © 2026 Harindra Darmawan (Vibetool.Id). Lihat [LICENSE](LICENSE) dan [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) untuk lisensi muse-switcher.

"Muse" dan "Meta" adalah merek milik Meta Platforms, Inc. Multi-Muse tidak berafiliasi dengan Meta.
