# Multi-Muse untuk Android

Dibuat Oleh **Harindra Darmawan** · By **Vibetool.Id**

Folder ini berisi semua yang dibutuhkan versi Android: kode sumber lengkap dan APK yang siap dipasang. Folder ini berdiri sendiri, jadi cukup folder `ANDROID` saja yang dibuka di Android Studio.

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
./gradlew assembleDebug        # Windows: gradlew.bat assembleDebug
# hasil: app/build/outputs/apk/debug/app-debug.apk
```

## Memasang APK

1. Salin file `.apk` dari folder `APK/` ke HP, lalu buka.
2. Izinkan "instal dari sumber tidak dikenal" bila diminta.
3. **Sekali ini saja** saat pindah dari versi 0.3.2 atau lebih lama: hapus dulu Multi-Muse lama dari HP, karena kunci tanda tangannya berbeda. Simpan cadangan akun dulu lewat **Pengaturan → Cadangan → Simpan**, lalu pakai **Pulihkan** setelah versi baru terpasang (login tiap akun perlu diulang).

Mulai v0.3.3 semua APK debug ditandatangani dengan `app/multi-muse-debug.keystore`, jadi versi berikutnya bisa dipasang langsung di atas versi lama. Kunci ini hanya untuk APK debug yang dipasang sendiri. Untuk Google Play, buat kunci rilis sendiri lewat **Build → Generate Signed App Bundle / APK** dan jangan simpan kunci rilis di repo.

## APK di folder APK/ diperbarui otomatis

Setiap kali kode di folder `ANDROID` berubah dan di-push, GitHub Actions membangun ulang APK dan menyimpannya di `ANDROID/APK/`. `INFO.txt` mencatat versi, commit dan SHA256 APK tersebut.

## Skrip kuota

`app/src/main/assets/quota-trigger.js` adalah salinan `shared/quota-trigger.js` yang juga dipakai versi Windows. Bila salah satunya diubah, salin ke yang lain; build di GitHub Actions gagal kalau keduanya berbeda.
