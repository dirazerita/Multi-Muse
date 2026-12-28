# Multi-Muse untuk Android

Dibuat Oleh **Harindra Darmawan** · By **Vibetool.Id**

Folder ini berisi semua yang dibutuhkan versi Android: kode sumber lengkap dan APK yang siap dipasang. Cukup folder `ANDROID` saja yang dibuka di Android Studio.

**Komponen koneksi (menu Koneksi: VLESS, VMess, SSH, SOCKS5, HTTP).** Komponen ini ditulis dalam bahasa Go di folder `../gateway` (di samping folder `ANDROID`) dan dibangun otomatis saat build menjadi `libmmgate.so` untuk tiap jenis prosesor. Untuk itu pasang [Go](https://go.dev/dl/) 1.27 atau lebih baru, dan sebaiknya NDK lewat **SDK Manager → SDK Tools → NDK (Side by side)**. Tanpa Go, aplikasi tetap bisa dibangun dan dipakai, hanya menu Koneksi yang memberi tahu bahwa komponennya tidak ada. APK di folder `APK/` dan di Releases selalu sudah berisi komponen ini.

## Isi folder

```
ANDROID/
  APK/                          APK siap pasang + INFO.txt (versi, commit, SHA256)
  app/
    build.gradle.kts            pengaturan modul aplikasi (versi, SDK, tanda tangan)
    multi-muse-debug.keystore   kunci debug tetap milik proyek ini
    src/main/
      java/id/vibetool/multimuse/
        MainActivity.kt         layar utama dan aksi akun
        Ui.kt                   tampilan Jetpack Compose
        Model.kt                data akun, kuota, token, cadangan
        Quota.kt                pembaca kuota Muse
        WebPool.kt              WebView terpisah per akun
        Conn.kt                 profil koneksi (terenkripsi) dan menjalankan mm-gate
        ConnScreen.kt           layar Koneksi
      assets/quota-trigger.js   skrip pembaca kuota (sama dengan versi Windows)
      res/                      ikon, teks, tema
  gradle/                       versi library dan Gradle wrapper
  build.gradle.kts, settings.gradle.kts, gradle.properties, gradlew, gradlew.bat
```

## Membuka di Android Studio

1. Pakai Android Studio Ladybug (2024.2) atau yang lebih baru.
2. Pilih **File → Open**, lalu pilih folder `ANDROID` (bukan folder induknya).
3. Tunggu **Gradle Sync** selesai. Pertama kali bisa beberapa menit karena Gradle 8.11.1 dan library diunduh.
4. Sambungkan HP (USB debugging aktif) atau jalankan emulator, lalu tekan **Run ▶**.

Spesifikasi: Kotlin 2.0.21, Jetpack Compose, Android Gradle Plugin 8.7.3, JDK 17 atau lebih baru (JDK bawaan Android Studio sudah cukup), minSdk 26 (Android 8.0), targetSdk 35.

Dari terminal:

```bash
cd ANDROID
./gradlew assembleRelease      # Windows: gradlew.bat assembleRelease
# hasil: app/build/outputs/apk/release/app-release.apk
```

## Memasang APK

Cara paling mudah, langsung dari HP:

1. Buka browser HP (Chrome), lalu buka halaman Releases repo Multi-Muse dan pilih rilis terbaru.
2. Di bagian **Assets**, ketuk file `Multi-Muse-<versi>-Android.apk` (sekitar 9 MB). Jangan memakai "Simpan halaman" atau membagikan tautan halaman, karena yang tersimpan nanti halaman web, dan HP menolaknya dengan pesan "Penguraian gagal".
3. Buka file yang selesai diunduh, izinkan "instal dari sumber tidak dikenal" bila diminta, lalu **Instal**.

Bisa juga menyalin file `.apk` dari folder `APK/` ke HP lewat kabel USB. Hindari mengirim APK lewat WhatsApp, karena WhatsApp kadang mengubah atau memotong file.

Pindah dari versi 0.3.2 atau lebih lama: hapus dulu Multi-Muse lama dari HP sekali saja, karena kunci tanda tangannya berbeda. Simpan cadangan akun dulu lewat **Pengaturan → Cadangan → Simpan**, lalu pakai **Pulihkan** setelah versi baru terpasang (login tiap akun perlu diulang).

APK di folder `APK/` dan di Releases adalah build rilis yang ditandatangani dengan `app/multi-muse-debug.keystore` (skema tanda tangan v2 dan v3), sama dengan build debug dari Android Studio, jadi keduanya bisa saling memperbarui. Kunci ini hanya untuk dipasang sendiri. Untuk Google Play, buat kunci rilis sendiri lewat **Build → Generate Signed App Bundle / APK** dan jangan simpan kunci rilis di repo.

Iklan yang muncul di layar "Instal aplikasi" pada HP Realme, OPPO atau Xiaomi berasal dari installer bawaan HP. Multi-Muse sendiri tidak berisi iklan.

## APK di folder APK/ diperbarui otomatis

Setiap kali kode di folder `ANDROID` berubah dan di-push, GitHub Actions membangun ulang APK dan menyimpannya di `ANDROID/APK/`. `INFO.txt` mencatat versi, commit dan SHA256 APK tersebut.

## Skrip kuota

`app/src/main/assets/quota-trigger.js` adalah salinan `shared/quota-trigger.js` yang juga dipakai versi Windows. Bila salah satunya diubah, salin ke yang lain; build di GitHub Actions gagal kalau keduanya berbeda.
