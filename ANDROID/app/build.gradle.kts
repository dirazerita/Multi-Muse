import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// ---------------------------------------------------------------------------
// mm-gate: komponen koneksi (VLESS, VMess, SSH, SOCKS5, HTTP), dibangun dari
// folder ../../gateway (Go) menjadi libmmgate.so untuk tiap ABI. Butuh Go
// (https://go.dev). Tanpa Go, APK tetap jadi tetapi menu Koneksi
// memberi tahu bahwa komponennya tidak ada.
// ---------------------------------------------------------------------------
val gatewayDir: File = rootProject.projectDir.parentFile.resolve("gateway")
val mmGateOut = layout.buildDirectory.dir("generated/mmgate/jniLibs")

fun findExe(name: String): String? {
    val exts = if (System.getProperty("os.name").lowercase().contains("win")) listOf(".exe", "") else listOf("")
    val dirs = (System.getenv("PATH") ?: "").split(File.pathSeparator) +
        listOfNotNull(System.getenv("GOROOT")?.let { "$it/bin" }, "/usr/local/go/bin", "C:/Program Files/Go/bin")
    for (d in dirs) for (e in exts) {
        val f = File(d, name + e)
        if (f.isFile && f.canExecute()) return f.absolutePath
    }
    return null
}

fun findNdk(): File? {
    listOf("ANDROID_NDK_HOME", "ANDROID_NDK_LATEST_HOME", "ANDROID_NDK_ROOT").forEach { k ->
        System.getenv(k)?.let { File(it) }?.takeIf { it.isDirectory }?.let { return it }
    }
    val lp = rootProject.file("local.properties")
    val sdk = if (lp.isFile) Properties().apply { lp.inputStream().use { load(it) } }.getProperty("sdk.dir") else System.getenv("ANDROID_HOME")
    return sdk?.let { File(it, "ndk") }?.listFiles()?.filter { it.isDirectory }?.maxByOrNull { it.name }
}

val buildMmGate by tasks.registering {
    description = "Bangun mm-gate (Go) untuk semua ABI."
    inputs.dir(gatewayDir).withPropertyName("gateway")
    outputs.dir(mmGateOut)
    doLast {
        val out = mmGateOut.get().asFile
        val go = findExe("go")
        if (go == null) {
            logger.warn("Go tidak ditemukan: APK dibangun tanpa komponen koneksi (menu Koneksi tidak bisa dipakai).")
            return@doLast
        }
        val ndk = findNdk()
        val host = when {
            System.getProperty("os.name").lowercase().contains("win") -> "windows-x86_64"
            System.getProperty("os.name").lowercase().contains("mac") -> "darwin-x86_64"
            else -> "linux-x86_64"
        }
        val clangDir = ndk?.resolve("toolchains/llvm/prebuilt/$host/bin")?.takeIf { it.isDirectory }
        // ABI -> (GOARCH, target clang)
        val abis = listOf(
            Triple("arm64-v8a", "arm64", "aarch64-linux-android26-clang"),
            Triple("armeabi-v7a", "arm", "armv7a-linux-androideabi26-clang"),
            Triple("x86_64", "amd64", "x86_64-linux-android26-clang"),
        )
        for ((abi, arch, clang) in abis) {
            val dst = File(out, "$abi/libmmgate.so")
            dst.parentFile.mkdirs()
            val env = HashMap(System.getenv())
            env["GOARCH"] = arch
            if (arch == "arm") env["GOARM"] = "7"
            val cc = clangDir?.listFiles()?.firstOrNull { it.name == clang || it.name == "$clang.cmd" }
            var ldflags = "-s -w -buildid="
            if (cc != null) {
                // Biner Android asli (bionic), dibangun dengan NDK.
                env["GOOS"] = "android"
                env["CGO_ENABLED"] = "1"
                env["CC"] = cc.absolutePath
                ldflags += " -checklinkname=0"
            } else if (arch == "arm64") {
                env["GOOS"] = "android"
                env["CGO_ENABLED"] = "0"
                ldflags += " -checklinkname=0"
            } else {
                // Tanpa NDK: biner Linux statis (tetap jalan di Android).
                env["GOOS"] = "linux"
                env["CGO_ENABLED"] = "0"
            }
            val pb = ProcessBuilder(go, "build", "-trimpath", "-ldflags", ldflags, "-o", dst.absolutePath, ".")
                .directory(gatewayDir).redirectErrorStream(true)
            pb.environment().clear()
            pb.environment().putAll(env)
            val proc = pb.start()
            val log = proc.inputStream.bufferedReader().readText()
            if (proc.waitFor() != 0) throw GradleException("Gagal membangun mm-gate untuk $abi:\n$log")
            logger.lifecycle("mm-gate $abi: ${dst.length() / 1024 / 1024} MB (${env["GOOS"]}, cgo=${env["CGO_ENABLED"]})")
        }
    }
}

android {
    namespace = "id.vibetool.multimuse"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.vibetool.multimuse"
        minSdk = 26
        targetSdk = 35
        versionCode = 15
        versionName = "0.6.0"
    }

    signingConfigs {
        // Kunci tetap milik proyek ini, supaya APK dari Android Studio dan
        // dari GitHub selalu bisa saling memperbarui di HP yang sama.
        // Hanya untuk dipasang sendiri, bukan untuk Google Play.
        // Skema tanda tangan v2 + v3 (v1 dilewati AGP karena minSdk 26).
        getByName("debug") {
            storeFile = file("multi-muse-debug.keystore")
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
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
    sourceSets["main"].jniLibs.srcDir(mmGateOut)
    packaging {
        // mm-gate dijalankan sebagai program, jadi harus dibongkar ke folder lib.
        jniLibs.useLegacyPackaging = true
    }
}

tasks.named("preBuild") { dependsOn(buildMmGate) }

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
