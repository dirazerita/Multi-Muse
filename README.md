<p align="center">
  <img src="src-tauri/icons/128x128@2x.png" width="110" alt="Multi-Muse" />
</p>

<h1 align="center">Multi-Muse</h1>

<p align="center">
  Pengelola banyak akun <strong>Meta Muse (muse.ai)</strong> untuk Windows, ditulis dengan <strong>Rust</strong>.<br />
  <strong>Dibuat Oleh Harindra Darmawan · By Vibetool.Id</strong>
</p>

<p align="center">
  <a href="https://github.com/dirazerita/Multi-Muse/releases/latest">⬇️ Unduh MSI &amp; Portable (Releases)</a>
</p>

---

## Apa ini?

Multi-Muse adalah aplikasi desktop Windows yang ringan untuk memakai banyak akun Meta Muse dalam satu jendela. Setiap akun memakai **profil WebView2 yang terpisah**, jadi cookie, localStorage dan IndexedDB tiap akun tidak tercampur. Login dilakukan langsung di **halaman resmi muse.ai**, dan semua data **hanya disimpan di komputer kamu**.

Aplikasi ini adalah implementasi Rust tersendiri yang terinspirasi dari proyek open source [muse-switcher](https://github.com/lucaisgrowing/muse-switcher) (lisensi MIT).

## Fitur

- **Banyak akun, sesi terpisah**: tiap akun punya folder profil WebView2 sendiri.
- **Login resmi**: halaman muse.ai asli terbuka di dalam aplikasi; pop-up login Meta/Facebook/Instagram/Google/Apple tetap jalan di sesi akun yang sama.
- **Kuota terlihat langsung**: di bawah nama tiap akun ada bar pemakaian paket (persen dan tanggal reset) serta token tambahan, jadi kuota kelihatan tanpa membuka menu Muse. Akun yang aktif juga ditampilkan di bilah atas. Kuota dibaca dari halaman muse.ai milik akun itu sendiri, di komputer ini, lalu diperbarui berkala (bawaan tiap 10 menit, bisa diatur) atau lewat tombol **⟳**. Akun yang tertutup menampilkan angka terakhir beserta kapan terakhir dibaca.
- **Ganti akun cepat**: klik di panel kiri, atau **Ctrl+1 … Ctrl+9**.
- **Rapi**: nama, catatan, warna, sematkan di atas, ubah urutan, pencarian (**Ctrl+F**).
- **Navigasi**: kembali, maju, muat ulang, beranda Muse, salin tautan, buka di browser.
- **Hemat RAM**: atur berapa akun yang tetap terbuka di memori (1–8, bawaan 3); akun yang lama tidak dipakai ditutup otomatis tanpa logout.
- **Keluar akun** (hapus data login akun itu saja) dan **hapus akun**.
- **Panel bisa diciutkan** (**Ctrl+B**), tambah akun (**Ctrl+N**).
- **Mode portable**: semua data ikut di folder aplikasi.
- **Privasi**: tidak ada server, telemetri, atau sinkronisasi. Halaman muse.ai tidak punya akses ke perintah aplikasi.

Pintasan keyboard berlaku saat fokus ada di panel Multi-Muse (bukan di dalam halaman muse.ai).

### Yang sengaja tidak disertakan

Beberapa fitur di muse-switcher tidak dibuat di sini karena berisiko terhadap akun:

- **Rotasi akun otomatis saat kuota habis**: aturan integritas akun Meta menyasar akun yang dijalankan otomatis dan dipakai untuk mengakali batas layanan, jadi ini fitur yang paling mungkin membuat akun diblokir.
- **Persetujuan alat otomatis** dan **agen CLI**.
- Proxy dan zona waktu per akun, impor cookie, relay ke ponsel, dan sinkronisasi cloud.

## Unduh dan pasang

Buka halaman [Releases](https://github.com/dirazerita/Multi-Muse/releases/latest), lalu pilih:

| File | Untuk |
| --- | --- |
| `Multi-Muse-<versi>-Windows-x64.msi` | Installer Windows biasa. Data disimpan di `%LOCALAPPDATA%\MultiMuse`. |
| `Multi-Muse-<versi>-Windows-x64-Portable.zip` | Tanpa instal. Ekstrak, jalankan `Multi-Muse.exe`. Data disimpan di `MultiMuseData` di samping exe. |
| `SHA256SUMS.txt` | Checksum file. |

Kebutuhan: Windows 10/11 64-bit dengan Microsoft Edge WebView2 Runtime (sudah ada di hampir semua Windows 10/11; installer MSI akan memasangnya bila belum ada).

> **Peringatan SmartScreen**: build ini belum ditandatangani sertifikat kode, jadi Windows bisa menampilkan "Windows protected your PC". Klik **More info → Run anyway**.

## Cara pakai

1. Klik **Tambah Akun**, isi nama (misalnya "Kerja") dan catatan bila perlu.
2. Halaman muse.ai terbuka di kanan. Login seperti biasa.
3. Tambah akun lain dengan cara yang sama. Ganti akun lewat panel kiri atau Ctrl+angka.
4. Menu **⋯** di tiap akun: segarkan kuota, ubah, sematkan, pindah urutan, tutup tampilan, keluar akun, hapus.
5. Kuota tiap akun muncul di bawah namanya setelah akun dibuka dan login. Klik **⟳** di samping persen untuk membaca ulang; untuk akun yang tertutup, tombol itu memuat akun di latar tanpa memindahkan tampilan. **⟳ Segarkan kuota** di atas daftar membaca ulang semua akun yang sedang terbuka. Interval otomatis diatur di **⚙ Pengaturan**.

> Cara membaca kuota mengikuti pendekatan muse-switcher (memanggil data langganan yang sama dengan panel Usage di muse.ai). Bila Muse mengubah situsnya, kuota bisa tampil "belum terbaca" sampai aplikasi diperbarui; fitur lain tetap jalan. Multi-Muse tidak pernah berpindah akun secara otomatis berdasarkan kuota.

## Build dari source

Butuh Windows 10/11, [Rust stable](https://rustup.rs) dan Node.js 18+ (untuk Tauri CLI).

```powershell
cd src-tauri
cargo test
cd ..
npx --yes @tauri-apps/cli@2 build --bundles msi
```

Hasil:

- `src-tauri/target/release/Multi-Muse.exe` (aplikasi; taruh file `portable.flag` di sampingnya untuk mode portable)
- `src-tauri/target/release/bundle/msi/*.msi`

GitHub Actions (`.github/workflows/build-windows.yml`) membangun MSI dan zip portable di setiap push, dan menerbitkannya ke Releases saat tag `v*` di-push.

## Struktur

```
src-tauri/        aplikasi Rust (Tauri 2)
  src/lib.rs      jendela, perintah IPC
  src/manager.rs  akun, webview per akun, tata letak
  src/store.rs    penyimpanan JSON lokal
ui/               panel pengelola (HTML/CSS/JS tanpa build step)
packaging/        catatan rilis dan berkas portable
```

## Lisensi

MIT © 2026 Harindra Darmawan (Vibetool.Id). Lihat [LICENSE](LICENSE) dan [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) untuk lisensi muse-switcher.

"Muse" dan "Meta" adalah merek milik Meta Platforms, Inc. Multi-Muse tidak berafiliasi dengan Meta.
