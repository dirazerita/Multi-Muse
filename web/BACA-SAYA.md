# Multi-Muse Web

Dibuat Oleh **Harindra Darmawan** · By **Vibetool.Id**

Dasbor akun Muse dan situs AI lain yang bisa kamu pasang di hosting sendiri (misalnya Hostinger).

## Yang bisa dan tidak bisa dilakukan versi web

Bisa:
- Daftar akun dengan nama, catatan, grup, warna dan sematkan.
- Tautan cepat untuk membuka situs tiap akun di tab baru.
- Mencatat kuota secara manual (persen terpakai, waktu reset, token tambahan) dan melihat hitung mundur ke waktu reset.
- Mencatat sisa token tiap akun (misalnya `1B`, `250M` atau `1,5 miliar`), melihat totalnya, dan mengurutkan akun dari token terbanyak atau tersedikit.
- Kartu teks yang bisa disalin.
- Simpan dan pulihkan cadangan dengan format yang sama dengan Multi-Muse Windows dan Android.
- Sinkron opsional ke hosting sendiri dengan kata sandi, supaya data sama di beberapa perangkat.

Tidak bisa, karena batasan browser:
- **Tidak bisa membuka muse.ai di dalam halaman ini.** Muse dan situs AI lain melarang dirinya ditampilkan di dalam situs lain (iframe), jadi akun selalu dibuka di tab baru.
- **Tidak ada sesi login terpisah per akun.** Semua tab di satu browser memakai cookie yang sama. Untuk beberapa akun sekaligus di web, pakai profil browser yang berbeda atau jendela penyamaran. Untuk sesi terpisah dalam satu aplikasi, pakai versi Windows atau Android.
- **Kuota tidak terbaca otomatis.** Halaman lain tidak boleh membaca isi muse.ai milikmu, jadi kuota dicatat manual.
- Versi ini sengaja **tidak** menjadi perantara (proxy) login Muse, dan tidak menyimpan cookie atau kata sandi akun AI di server, karena itu berisiko membocorkan akun dan melanggar aturan layanan.

## Cara pasang di Hostinger (atau hosting PHP lain)

1. Ekstrak `Multi-Muse-<versi>-Web.zip`.
2. Buka **hPanel → File Manager**, masuk ke `public_html` (atau subfolder, misalnya `public_html/muse`).
3. Unggah semua isi folder `multi-muse-web` ke sana, termasuk file tersembunyi `.htaccess` dan folder `data`.
4. Buka alamat situsmu, misalnya `https://domainkamu.com/muse/`. Dasbor langsung bisa dipakai; data tersimpan di browser.

Pastikan situs memakai **HTTPS** (aktifkan SSL di hPanel).

### Sinkron antar perangkat (opsional)

1. Di File Manager, salin `config.sample.php` menjadi `config.php`.
2. Buka dasbor, klik **⚙ Pengaturan → Sinkron ke server sendiri**, lalu buat kata sandi (minimal 8 karakter).
3. Edit `config.php`, ubah `'allow_setup' => true` menjadi `'allow_setup' => false`, lalu simpan.
4. Di perangkat lain, buka dasbor yang sama lalu masuk dengan kata sandi itu.

Lakukan langkah 2 segera setelah membuat `config.php`, karena selama `allow_setup` masih `true` dan kata sandi belum dibuat, siapa pun yang membuka halaman bisa membuatnya lebih dulu.

Lebih aman lagi jika folder data diletakkan di luar `public_html`: ubah `data_dir` di `config.php`, misalnya `'/home/USERNAME/multi-muse-data'`.

Lupa kata sandi sinkron? Hapus `data/auth.json` lewat File Manager, ubah `allow_setup` menjadi `true`, lalu buat kata sandi baru. Data akun di `data/store.json` tetap ada.

## Keamanan

- Data sinkron disimpan sebagai file JSON di folder `data`, yang diblokir dari akses langsung lewat `.htaccess`.
- Kata sandi disimpan sebagai hash (`password_hash` PHP). Percobaan masuk dibatasi 10 kali per 15 menit per alamat IP.
- Jangan menulis kata sandi akun AI di kolom catatan.
