**Multi-Muse** — pengelola banyak akun Meta Muse (muse.ai) dan situs AI lain untuk Windows (Rust), Android dan web.

Dibuat Oleh **Harindra Darmawan** · By **Vibetool.Id**

### Baru di v0.6.0 (Windows)
- **Tampilan baru, terang dan lebih rapi.** Tema terang ungu dengan menu ikon di kiri: Beranda, Akun, Bagi Layar, Kirim ke Banyak, Kartu Teks, Grup, Koneksi dan Pengaturan. Menu yang sedang dibuka tampil dengan warna gradasi biru ungu.
- **Halaman Beranda baru**: banner dengan tombol **Lanjutkan** ke akun terakhir dan **Tambah Akun**, ringkasan angka (jumlah akun, akun yang terbuka, grup, kartu teks, profil koneksi, total token tambahan), menu bergambar, tombol cepat, baris **Situs AI** (lihat akun per situs atau tambah akun situs itu dengan sekali klik) dan **Terakhir dipakai**.
- **Ganti akun tetap secepat sebelumnya.** Saat akun dibuka, menu kiri mengecil jadi ikon dan daftar akun tampil di sampingnya, jadi halaman akun tetap lebar. Akun terakhir sudah dimuat di latar saat aplikasi dibuka.
- Tombol **Cari (Ctrl+K)** dan **Tema** di bilah atas. Tema gelap tetap ada: klik **Tema** untuk berganti. Saat pertama memakai versi ini tampilan memakai tema terang.
- Semua fitur lama tetap ada: kuota dan token, catatan akun, grup, koneksi, layar bagi, kirim ke banyak akun, kartu teks, PIN, mode mini, cadangan dan pintasan keyboard.
- Gambar dan logo di Beranda dibuat sendiri. Aplikasi Android dan versi web tidak berubah di versi ini (nomor versinya ikut 0.6.0).

### Baru di v0.5.1
- **Catatan untuk setiap akun, langsung terlihat di daftar akun.** Tulis untuk apa akun itu dibuat, misalnya "Video bebas untuk klien A". Catatannya tampil di kartu akun, tepat di bawah nama akun, sampai dua baris.
- **Mudah ditambah dan diubah**: klik "+ Catatan" di kartu akun (Windows) atau ketuk "+ Catatan" (Android). Untuk mengubah, klik atau ketuk catatannya. Bisa juga lewat menu ⋯ / ⋮ akun → Tulis catatan.
- Catatan boleh sampai 500 karakter dan beberapa baris. Kolom Cari akun juga mencari isi catatan.
- Catatan yang sudah ada tetap tampil, dan catatan ikut tersimpan di file cadangan seperti sebelumnya. File cadangan lama tetap bisa dipulihkan.

### Baru di v0.5.0
- **Menu Koneksi di Windows dan Android, seperti di Gemuse.** Satu jalur koneksi dipakai semua akun, dengan lima mode: **VLESS**, **VMess**, **Tunnel SSH**, **Proxy SOCKS5** dan **Proxy HTTP**.
- **VLESS dan VMess**: tempel tautan `vless://` atau `vmess://` (format v2rayN, juga `vmess://uuid@host:port`). Transport yang didukung: TCP (juga dengan header HTTP), WebSocket, gRPC, HTTPUpgrade dan XHTTP, dengan TLS atau REALITY. Tautan yang pasti tidak jalan (HTTP/2, QUIC, mKCP, VMess alterId lama, format Shadowrocket/Quantumult) ditolak dengan alasannya.
- **Tunnel SSH**: kata sandi atau kunci privat (OpenSSH/PEM, dengan frasa sandi). Kunci server dicatat saat pertama tersambung; bila kunci itu berubah, sambungan dihentikan dan Multi-Muse bertanya dulu sebelum mempercayai kunci baru.
- **Proxy SOCKS5 dan HTTP**, dengan atau tanpa nama pengguna dan kata sandi.
- **Status koneksi selalu terlihat**: tersambung, menyambung atau terputus, IP keluar dan waktu respons, plus tombol Tes koneksi. Windows: tombol 🌐 dan baris koneksi di atas daftar akun. Android: baris Koneksi di Beranda, ubin Koneksi, dan Lainnya → Koneksi.
- **Koneksi wajib aktif**: selama koneksi dipakai, halaman Muse hanya dimuat lewat jalur itu. Bila jalurnya putus, halaman tidak dimuat langsung, dan Multi-Muse menyambung lagi sendiri.
- **Data koneksi aman**: tautan, kata sandi dan kunci disimpan terenkripsi (Windows: DPAPI untuk pengguna Windows ini; Android: kunci Android Keystore), tidak pernah ditampilkan lagi, tidak ditulis ke log, dan tidak ikut file cadangan maupun versi web.
- Mesin koneksinya memakai Xray-core (MPL-2.0) untuk VLESS, VMess, SOCKS5 dan HTTP. Rinciannya ada di THIRD_PARTY_NOTICES.md.
- Ukuran unduhan bertambah karena mesin koneksi ikut di dalamnya (Windows sekitar 10 MB, APK untuk tiga jenis prosesor HP).
- Android: ubin "Koneksi" lama yang memeriksa login semua akun sekarang bernama **Tes akun**.

### Baru di v0.4.2
- **Menu Grup di Windows dan Android.** Buat grup, pilih akun-akunnya sekaligus, ganti nama grup, atau hapus grup (akunnya tetap ada). Satu akun masuk satu grup.
- **Klik nama grup untuk menampilkan hanya akun di grup itu.** Bilah grup sekarang selalu tampil di atas daftar akun, lengkap dengan jumlah akun tiap grup dan tombol ⚙ Grup (atau + Buat grup).
- Windows: tombol 🏷 Grup di bawah panel, dan "Grup akun" di palet perintah (Ctrl+K). Android: tombol ⚙ Grup di halaman Akun, ubin Grup di Beranda, dan Grup akun di Lainnya.
- Grup yang sudah ada dan file cadangan lama tetap terbaca seperti biasa.

### Baru di v0.4.1 (Android)
- **Tambah Akun selalu terjangkau**: saat daftar akun digulir ke bawah, tombol Tambah Akun muncul mengambang di kanan bawah.
- **Lompat ke akun terakhir dan kembali ke atas**: tombol "Akun terakhir" langsung menuju kartu paling bawah, dan "Ke atas" kembali ke judul. Daftar diberi ruang di bawah supaya kartu terakhir tidak tertutup tombol.
- Posisi gulir daftar akun tetap sama setelah membuka akun lalu kembali.

### Baru di v0.4.0 (Android)
- **Tampilan Android baru**: latar ungu muda, kartu putih membulat, tombol gradien dan navigasi bawah (Beranda, Akun, Kirim, Bandingkan, Lainnya). Bisa diganti ke mode gelap dan warna aksen lain lewat menu Tema.
- **Beranda**: ringkasan akun (total, terhubung, perlu login, Keep-Alive), Aksi Cepat, Alat, Kesehatan & Sesi, dan akun yang terakhir dipakai.
- **Kartu akun** menampilkan nomor, status sambungan, situs, grup, kapan terakhir dipakai, Keep-Alive, kuota dan sisa token, tombol mikrofon dan menu ⋮.
- **Suara**: dikte pesan dengan pengenal suara bawaan HP, lalu teksnya diisi ke kolom chat akun. Kamu sendiri yang menekan kirim.
- **Kirim ke banyak akun**: isi teks yang sama ke kolom chat sampai 6 akun. Pesan hanya dikirim otomatis bila kamu mencentang "Kirim otomatis".
- **Bandingkan**: peringkat akun Muse menurut sisa token, rata-rata pemakaian paket dan reset terdekat.
- **Keep-Alive** per akun (paling banyak 4): akun tetap terbuka dan kuotanya ikut diperbarui selama aplikasi berjalan.
- **Tes koneksi dan Kesehatan akun**: buka tiap akun Muse satu per satu di latar dan baca status login serta kuotanya.
- **Prompt tersimpan** bisa langsung disisipkan ke kolom chat, **Grup** bisa diganti nama atau dihapus, **Sesi terbuka** bisa ditutup, dan **Bunyi** pemberitahuan bisa dinyalakan.
- Kuncinya sama dengan v0.3.6, jadi bisa dipasang langsung di atas versi itu.

### Baru di v0.3.6
- **APK Android lebih mudah dipasang** di HP Xiaomi, Realme, OPPO, Vivo dan lainnya. APK sekarang build rilis (bukan build debug) dan ditandatangani dengan skema tanda tangan v2 dan v3 lalu diperiksa dengan apksigner, sehingga tidak ditolak pemeriksaan installer bawaan HP. Nama filenya kini `Multi-Muse-<versi>-Android.apk`. Kuncinya sama dengan v0.3.3 sampai v0.3.5, jadi bisa dipasang langsung di atas versi itu.
- Unduh APK langsung dengan browser HP dari halaman Releases. Jangan simpan halaman GitHub-nya, karena file yang tersimpan nanti berupa halaman web dan HP menolaknya dengan pesan "Penguraian gagal".

### Baru di v0.3.5
- **Kuota yang ditolak Muse dengan HTTP 409 kini pulih sendiri.** Penolakan ini muncul pada halaman akun yang sudah lama terbuka. Multi-Muse memuat ulang halaman akun itu di latar lalu membaca kuotanya lagi. Untuk akun yang sedang tampil di layar, halaman tidak dimuat ulang tanpa izin: tekan ⟳ di kartu akun itu. Berlaku di Windows dan Android.
- "Segarkan kuota" juga memuat ulang halaman yang ditolak dengan HTTP 409, selama akunnya tidak sedang tampil.

### Baru di v0.3.4
- **Pesan "gagal diperbarui" di kuota sekarang dijelaskan**: tampil utuh di kartu akun beserta penyebabnya (misalnya koneksi ke Muse terputus atau server Muse sedang bermasalah) dan kapan data terakhir terbaca. Arahkan kursor untuk melihat pesan aslinya.
- **Pembacaan kuota lebih tahan gangguan**: bila Muse baru diperbarui, Multi-Muse langsung mencari ulang cara membaca kuota dalam percobaan yang sama. Gangguan sesaat tidak langsung ditandai merah, dan kuota dicoba lagi setelah 20 detik, lalu makin jarang bila masih gagal. Berlaku di Windows dan Android.

### Baru di v0.3.3
- **Folder `ANDROID`** berisi seluruh kode sumber Android dan APK siap pasang di `ANDROID/APK/`. Folder ini bisa langsung dibuka di Android Studio (File → Open) tanpa file dari luar folder.
- APK Android sekarang ditandatangani dengan kunci debug tetap milik proyek, jadi versi berikutnya bisa dipasang langsung di atas versi lama. **Sekali ini saja**, hapus dulu Multi-Muse versi lama dari HP sebelum memasang v0.3.3 (data login di HP ikut terhapus; simpan cadangan akun dulu lewat Pengaturan → Cadangan → Simpan).

### Baru di v0.3.2
- **Semua akun bernomor**, bukan hanya 1 sampai 9. Nomornya tetap sama saat daftar dicari, difilter grup atau diurutkan menurut token, jadi akun mudah dikenali. Ctrl+1 sampai Ctrl+9 membuka akun nomor 1 sampai 9.
- **Jumlah akun** tampil di samping "Akun & kuota", misalnya "15 akun", atau "7 dari 15 akun" saat daftar difilter. Berlaku juga di Android dan web.

### Baru di v0.3.1
- **Jumlah token tiap akun** tampil jelas di daftar akun, misalnya "1 miliar token tersisa". Warnanya membandingkan akun dengan akun lain: hijau untuk yang banyak, kuning untuk yang sedang, merah untuk yang sedikit atau habis. Arahkan kursor untuk melihat angka persisnya.
- **Total token semua akun** di atas daftar, beserta jumlah akun yang tokennya habis.
- **Urutkan akun menurut token**: pilih "Token terbanyak" atau "Token tersedikit" di atas daftar. Berlaku di Windows, Android dan web (di web, sisa token dicatat sendiri).
- Bilah atas ikut menampilkan sisa token akun yang sedang dibuka.

### Baru di v0.3.0
- **Versi Android** (Kotlin + Jetpack Compose): sesi terpisah per akun, kuota Muse, grup, kartu teks, cadangan. Kode sumbernya di folder `ANDROID/` dan bisa dibuka di Android Studio.
- **Versi web** untuk hosting sendiri: dasbor akun, kuota yang dicatat manual dengan hitung mundur reset, tautan cepat, kartu teks, cadangan, dan sinkron PHP opsional.
- **Windows**: akun untuk situs AI lain (ChatGPT, Gemini, Claude, Grok, Perplexity, DeepSeek, Qwen dan lainnya), layar bagi dua akun, grup akun, tidurkan akun otomatis, kunci PIN, kartu teks, kirim teks ke beberapa akun (kirim otomatis harus dicentang sendiri), mode mini selalu di atas, palet perintah Ctrl+K, cadangan/pulihkan, tema terang.

### Unduhan
- `Multi-Muse-*-Windows-x64.msi` — installer Windows (MSI).
- `Multi-Muse-*-Windows-x64-Portable.zip` — versi portable Windows, cukup ekstrak lalu jalankan `Multi-Muse.exe`.
- `Multi-Muse-*-Android.apk` — aplikasi Android (Android 8.0 ke atas). Izinkan "instal dari sumber tidak dikenal" saat memasang.
- `Multi-Muse-*-Web.zip` — versi web untuk diunggah ke hosting. Panduan ada di `BACA-SAYA.md` di dalamnya.
- `SHA256SUMS.txt` — checksum untuk memeriksa file.

### Catatan
- Build Windows belum ditandatangani sertifikat kode, jadi SmartScreen akan memberi peringatan: klik **More info → Run anyway**.
- APK ditandatangani dengan kunci proyek untuk dipasang sendiri, bukan untuk Play Store. Iklan yang muncul di layar pemasangan pada HP Realme, OPPO atau Xiaomi berasal dari installer bawaan HP, bukan dari Multi-Muse.
- Login Google sering ditolak di dalam aplikasi seperti ini karena aturan keamanan Google; pakai cara login lain yang ditawarkan situsnya.
- Sengaja tidak disertakan: rotasi akun otomatis saat kuota habis, percakapan otomatis antar-akun, persetujuan alat otomatis, proxy per akun, impor cookie, dan proxy sesi Muse di server.
