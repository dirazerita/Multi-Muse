**Multi-Muse** — pengelola banyak akun Meta Muse (muse.ai) untuk Windows, ditulis dengan Rust (Tauri 2 + WebView2).

Dibuat Oleh **Harindra Darmawan** · By **Vibetool.Id**

### Baru di v0.2.0
- Kuota/pemakaian tiap akun langsung terlihat di daftar akun: bar paket dengan persen dan tanggal reset, plus token tambahan, tanpa membuka menu Muse.
- Ringkasan kuota akun aktif di bilah atas.
- Tombol ⟳ per akun dan "Segarkan kuota" untuk semua akun yang terbuka, serta pembaruan otomatis yang bisa diatur (mati, 5, 10, 15, 30 atau 60 menit).
- Status "Belum login" dan "Kuota belum terbaca" yang jelas, dan waktu terakhir diperbarui.

### Unduhan
- `Multi-Muse-*-Windows-x64.msi` — installer Windows (MSI).
- `Multi-Muse-*-Windows-x64-Portable.zip` — versi portable, cukup ekstrak lalu jalankan `Multi-Muse.exe`. Data disimpan di folder `MultiMuseData` di samping aplikasi.
- `SHA256SUMS.txt` — checksum untuk memeriksa file.

### Fitur
- Banyak akun Muse, masing-masing dengan sesi login terpisah (profil WebView2 sendiri).
- Login langsung di halaman resmi muse.ai.
- Kuota tiap akun terlihat langsung di panel kiri, dibaca secara lokal dari sesi akun itu sendiri.
- Ganti akun dengan satu klik atau Ctrl+1…9, cari akun, sematkan, ubah urutan, beri warna dan catatan.
- Tombol kembali, maju, muat ulang, beranda, salin tautan, buka di browser.
- Batas jumlah akun yang tetap terbuka di memori (hemat RAM).
- Keluar akun (hapus data login) atau hapus akun dari daftar.
- Semua data hanya disimpan di komputer ini.

### Catatan
- Build belum ditandatangani sertifikat kode, jadi Windows SmartScreen akan memberi peringatan: klik **More info → Run anyway**.
- Sengaja tidak disertakan: rotasi akun otomatis saat kuota habis, persetujuan alat otomatis, dan agen CLI, karena berisiko melanggar aturan integritas akun Meta.
