plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "id.vibetool.multimuse"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.vibetool.multimuse"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "0.3.6"
    }

    signingConfigs {
        // Kunci tetap milik proyek ini, supaya APK dari Android Studio dan
        // dari GitHub selalu bisa saling memperbarui di HP yang sama.
        // Hanya untuk dipasang sendiri, bukan untuk Google Play.
        // Tanda tangan v1 + v2 + v3 agar diterima installer bawaan HP
        // (Xiaomi, Realme, OPPO, Vivo, Samsung).
        getByName("debug") {
            storeFile = file("multi-muse-debug.keystore")
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        // APK yang dibagikan (folder APK/ dan Releases): bukan build debug,
        // jadi tidak ditolak pemeriksaan keamanan installer HP.
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.webkit)
    debugImplementation(libs.androidx.ui.tooling)
}
