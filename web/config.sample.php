<?php
// Multi-Muse Web: pengaturan sinkron.
// Salin file ini menjadi config.php di folder yang sama.
return [
    // true hanya saat pertama kali, untuk membuat kata sandi sinkron dari halaman
    // Pengaturan. Setelah kata sandi dibuat, ubah menjadi false.
    'allow_setup' => true,

    // Folder penyimpanan data. Lebih aman jika di luar public_html, contoh:
    // 'data_dir' => '/home/USERNAME/multi-muse-data',
    'data_dir' => __DIR__ . '/data',
];
