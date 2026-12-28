// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
package id.vibetool.multimuse

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.net.ServerSocket
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.Executor
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/*
 * Koneksi bersama untuk semua akun: VLESS, VMess, Tunnel SSH, Proxy SOCKS5
 * dan Proxy HTTP (seperti Gemuse, dibuat sendiri).
 *
 * Program pendamping libmmgate.so (mm-gate, sama dengan versi Windows)
 * membuka proxy HTTP di 127.0.0.1. Semua WebView aplikasi diarahkan ke proxy
 * itu lewat ProxyController. Saat koneksi dipakai tidak ada jalur langsung:
 * bila koneksi putus, halaman Muse tidak dimuat.
 *
 * Profil berisi data rahasia (UUID, kata sandi, kunci SSH), jadi disimpan
 * terenkripsi dengan kunci Android Keystore, di luar file data akun dan
 * tidak ikut cadangan.
 */

val CONN_KINDS = listOf(
    "ssh" to "Tunnel SSH",
    "socks" to "Proxy SOCKS5",
    "http" to "Proxy HTTP",
    "vless" to "VLESS",
    "vmess" to "VMess",
)

fun connKindLabel(kind: String) = CONN_KINDS.firstOrNull { it.first == kind }?.second ?: kind

/** Tampilan profil tanpa data rahasia. */
data class ConnProfile(
    val id: String,
    val name: String,
    val kind: String,
    val host: String,
    val port: Int,
    val user: String,
    val hasPassword: Boolean,
    val hasKey: Boolean,
    val hostKey: String,
    val summary: String,
    val notes: List<String>,
)

data class HostKeyAlert(val profileId: String, val known: String, val got: String)

/** off | starting | connecting | online | offline | error */
data class GateStatus(
    val state: String = "off",
    val message: String = "",
    val ip: String = "",
    val ms: Long = 0,
    val alert: HostKeyAlert? = null,
)

private object ConnCrypto {
    private const val ALIAS = "multimuse_conn_v1"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return kg.generateKey()
    }

    fun seal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }

    fun open(sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12))
        return c.doFinal(sealed, 12, sealed.size - 12)
    }
}

object ConnGate {
    private lateinit var appCtx: Context
    private val main = Handler(Looper.getMainLooper())
    private val mainExec = Executor { main.post(it) }
    private val lock = Any()

    /** Profil lengkap (termasuk rahasia). Hanya disimpan di memori dan file terenkripsi. */
    private var raw: MutableList<JSONObject> = mutableListOf()

    var profiles by mutableStateOf<List<ConnProfile>>(emptyList())
        private set
    var activeId by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf(GateStatus())
        private set
    /** Pesan bila file profil tidak bisa dibuka. */
    var loadError by mutableStateOf<String?>(null)
        private set

    private var process: Process? = null
    private var stdin: OutputStream? = null
    private var run = 0
    private var port = 0
    private var reloadPending = false
    private var overrideOn = false

    /** Id profil terakhir yang disimpan (untuk memilihnya di layar). */
    @Volatile
    var lastSavedId: String? = null
        private set

    /** Dipanggil saat koneksi pertama tersambung setelah mulai: muat ulang halaman. */
    var onReload: (() -> Unit)? = null

    private val file get() = File(appCtx.filesDir, "connections.enc")

    val gatePath: File? get() = File(appCtx.applicationInfo.nativeLibraryDir, "libmmgate.so").takeIf { it.isFile }

    val proxySupported: Boolean by lazy {
        try {
            WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
        } catch (_: Throwable) {
            false
        }
    }

    private var inited = false

    fun init(ctx: Context) {
        if (inited) return
        inited = true
        appCtx = ctx.applicationContext
        load()
    }

    private fun load() {
        val f = file
        if (!f.isFile) return
        try {
            val j = JSONObject(String(ConnCrypto.open(f.readBytes())))
            val arr = j.optJSONArray("profiles") ?: JSONArray()
            raw = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.toMutableList()
            activeId = j.optString("activeId").ifEmpty { null }?.takeIf { id -> raw.any { it.optString("id") == id } }
        } catch (_: Exception) {
            raw = mutableListOf()
            activeId = null
            loadError = "Profil koneksi tidak bisa dibuka (kunci perangkat berubah). Tambahkan lagi profilnya."
        }
        publish()
    }

    private fun save() {
        val j = JSONObject().put("profiles", JSONArray(raw)).put("activeId", activeId ?: "")
        val tmp = File(appCtx.filesDir, "connections.tmp")
        tmp.writeBytes(ConnCrypto.seal(j.toString().toByteArray()))
        if (!tmp.renameTo(file)) {
            file.writeBytes(tmp.readBytes())
            tmp.delete()
        }
    }

    private fun publish() {
        profiles = raw.map { viewOf(it) }
    }

    private fun viewOf(m: JSONObject): ConnProfile {
        val kind = m.optString("kind")
        val parts = mutableListOf<String>()
        if (kind == "vless" || kind == "vmess") {
            parts += when (m.optString("network")) {
                "ws" -> "WebSocket"
                "grpc" -> "gRPC"
                "httpupgrade" -> "HTTPUpgrade"
                "xhttp" -> "XHTTP"
                else -> if (m.optString("headerType") == "http") "TCP + header HTTP" else "TCP"
            }
            parts += when (m.optString("security")) {
                "tls" -> "TLS"
                "reality" -> "REALITY"
                else -> "tanpa TLS"
            }
        } else if (m.optString("user").isNotEmpty()) {
            parts += "login ${m.optString("user")}"
        } else if (kind != "ssh") {
            parts += "tanpa login"
        }
        if (kind == "ssh") parts += if (m.optString("privateKey").isNotEmpty()) "kunci privat" else "kata sandi"
        val notes = m.optJSONArray("notes")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        return ConnProfile(
            id = m.optString("id"),
            name = m.optString("name"),
            kind = kind,
            host = m.optString("host"),
            port = m.optInt("port"),
            user = m.optString("user"),
            hasPassword = m.optString("password").isNotEmpty(),
            hasKey = m.optString("privateKey").isNotEmpty(),
            hostKey = m.optString("hostKey"),
            summary = connKindLabel(kind) + " · " + parts.joinToString(" · "),
            notes = notes,
        )
    }

    val active: ConnProfile? get() = profiles.firstOrNull { it.id == activeId }

    // ---------------------------------------------------------- profil

    /** Baca tautan vless:// / vmess:// dengan mm-gate (jalan di thread latar). */
    fun parseLink(link: String): Result<JSONObject> {
        val gate = gatePath ?: return Result.failure(Exception(MISSING))
        return try {
            val p = ProcessBuilder(gate.absolutePath, "parse").redirectErrorStream(false).start()
            p.outputStream.use { it.write(link.toByteArray()) }
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            val j = JSONObject(out.trim())
            if (j.optBoolean("ok")) {
                Result.success(j.getJSONObject("profile"))
            } else {
                Result.failure(Exception(j.optString("message", "Tautan tidak bisa dibaca.").take(300)))
            }
        } catch (e: Exception) {
            Result.failure(Exception("Komponen koneksi tidak menjawab."))
        }
    }

    /** Simpan profil dari tautan (thread latar). [link] kosong = hanya ganti nama. */
    fun addLink(link: String, name: String, replaceId: String?): String? {
        val p: JSONObject
        if (link.isBlank()) {
            val id = replaceId ?: return "Tempel tautannya dulu."
            if (name.isBlank()) return "Nama profil wajib diisi."
            p = synchronized(lock) { raw.firstOrNull { it.optString("id") == id }?.let { JSONObject(it.toString()) } } ?: return "Profil tidak ditemukan."
        } else {
            p = parseLink(link.trim()).getOrElse { return it.message }
        }
        if (name.isNotBlank()) p.put("name", name.trim().take(80))
        return store(p, replaceId)
    }

    fun saveManual(
        id: String?, kind: String, name: String, host: String, port: Int,
        user: String, password: String, privateKey: String, passphrase: String,
    ): String? {
        if (kind !in listOf("ssh", "socks", "http")) return "Jenis koneksi tidak dikenal."
        val h = host.trim().removePrefix("[").removeSuffix("]")
        if (h.isEmpty() || h.length > 253 || h.any { it.isWhitespace() || it in "/\\?#@" }) return "Alamat server tidak sah."
        if (port !in 1..65535) return "Port harus 1 sampai 65535."
        val u = user.trim()
        if (u.length > 255 || password.length > 1024 || privateKey.length > 16 * 1024 || passphrase.length > 1024) return "Isian terlalu panjang."
        val old = synchronized(lock) { raw.firstOrNull { it.optString("id") == id } }
        fun keep(field: String, v: String) = v.ifEmpty { old?.optString(field) ?: "" }
        val m = JSONObject()
            .put("kind", kind)
            .put("name", name.trim().take(80).ifEmpty { "${connKindLabel(kind)} $h" })
            .put("host", h)
            .put("port", port)
            .put("user", u)
        var pw = keep("password", password)
        if (kind == "ssh") {
            if (u.isEmpty()) return "Nama pengguna SSH wajib diisi."
            val key = keep("privateKey", privateKey.trim())
            val pp = keep("passphrase", passphrase)
            if (key.isNotEmpty()) {
                m.put("privateKey", key)
                if (pp.isNotEmpty()) m.put("passphrase", pp)
            }
            if (pw.isEmpty() && key.isEmpty()) return "Isi kata sandi SSH atau tempel kunci privat."
            if (old != null && old.optString("host") == h && old.optInt("port") == port) {
                old.optString("hostKey").takeIf { it.isNotEmpty() }?.let { m.put("hostKey", it) }
            }
        } else {
            if (u.isEmpty()) pw = ""
            if (u.isNotEmpty() && pw.isEmpty()) return "Isi kata sandi proxy, atau kosongkan nama pengguna."
        }
        if (pw.isNotEmpty()) m.put("password", pw)
        return store(m, id)
    }

    private fun store(p: JSONObject, replaceId: String?): String? {
        val restart: Boolean
        synchronized(lock) {
            val id = replaceId?.takeIf { r -> raw.any { it.optString("id") == r } } ?: UUID.randomUUID().toString()
            p.put("id", id)
            val i = raw.indexOfFirst { it.optString("id") == id }
            if (i >= 0) {
                raw[i] = p
            } else {
                if (raw.size >= 50) return "Paling banyak 50 profil koneksi."
                raw.add(p)
            }
            try {
                save()
            } catch (e: Exception) {
                return "Gagal menyimpan profil: ${e.message}"
            }
            restart = activeId == id
            lastSavedId = id
        }
        main.post {
            publish()
            if (restart) startActive()
        }
        return null
    }

    fun delete(id: String) {
        synchronized(lock) {
            raw.removeAll { it.optString("id") == id }
            try {
                save()
            } catch (_: Exception) {
            }
        }
        publish()
        if (activeId == id) setActive(null)
    }

    // ---------------------------------------------------------- jalan

    /**
     * Pilih profil untuk semua akun (null = langsung). [onApplied] dipanggil
     * setelah WebView memakai pengaturan baru.
     */
    fun setActive(id: String?, onApplied: (() -> Unit)? = null): String? {
        if (id != null && !proxySupported) return "WebView di HP ini belum mendukung pengaturan proxy. Perbarui Android System WebView atau Chrome."
        if (id != null && raw.none { it.optString("id") == id }) return "Profil tidak ditemukan."
        activeId = id
        status = status.copy(alert = null)
        synchronized(lock) {
            try {
                save()
            } catch (_: Exception) {
            }
        }
        if (id == null) {
            stop()
            status = GateStatus()
            clearOverride(onApplied)
        } else {
            applyOverride { startActive(); onApplied?.invoke() }
        }
        return null
    }

    /** Pastikan WebView memakai proxy sebelum halaman akun dibuka. */
    fun prepare(onReady: () -> Unit) {
        if (activeId == null || !proxySupported) {
            onReady()
            return
        }
        applyOverride {
            if (process == null) startActive()
            onReady()
        }
    }

    private fun ensurePort() {
        if (port == 0) port = freePort()
    }

    private fun freePort(): Int = try {
        ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { it.localPort }
    } catch (_: Exception) {
        0
    }

    @SuppressLint("RequiresFeature")
    private fun applyOverride(done: () -> Unit) {
        ensurePort()
        if (overrideOn) {
            done()
            return
        }
        try {
            val cfg = ProxyConfig.Builder().addProxyRule("127.0.0.1:$port").build()
            ProxyController.getInstance().setProxyOverride(cfg, mainExec) {
                overrideOn = true
                done()
            }
        } catch (e: Exception) {
            status = GateStatus("error", "Proxy WebView tidak bisa dipasang: ${e.message}")
        }
    }

    @SuppressLint("RequiresFeature")
    private fun clearOverride(done: (() -> Unit)?) {
        if (!overrideOn) {
            done?.invoke()
            return
        }
        try {
            ProxyController.getInstance().clearProxyOverride(mainExec) {
                overrideOn = false
                done?.invoke()
            }
        } catch (_: Exception) {
            overrideOn = false
            done?.invoke()
        }
    }

    private fun stop() {
        run++
        try {
            stdin?.close()
        } catch (_: Exception) {
        }
        stdin = null
        val p = process
        process = null
        if (p != null) {
            Thread {
                for (i in 0 until 30) {
                    if (!p.isAlive) return@Thread
                    Thread.sleep(100)
                }
                p.destroy()
            }.start()
        }
    }

    private fun dnsServers(): List<String> {
        val out = mutableListOf<String>()
        try {
            val cm = appCtx.getSystemService(ConnectivityManager::class.java)
            cm?.getLinkProperties(cm.activeNetwork)?.dnsServers?.forEach { a -> a.hostAddress?.let { out += it.substringBefore('%') } }
        } catch (_: Exception) {
        }
        out += listOf("1.1.1.1", "8.8.8.8")
        return out.distinct()
    }

    /** Jalankan (ulang) mm-gate untuk profil aktif. */
    fun startActive() {
        stop()
        val id = activeId ?: return
        val profile = synchronized(lock) { raw.firstOrNull { it.optString("id") == id }?.let { JSONObject(it.toString()) } } ?: return
        val gate = gatePath
        if (gate == null) {
            status = GateStatus("error", MISSING)
            return
        }
        ensurePort()
        val myRun = ++run
        reloadPending = true
        status = GateStatus("starting")
        val dns = dnsServers()
        val p = try {
            ProcessBuilder(gate.absolutePath, "run").start()
        } catch (e: Exception) {
            status = GateStatus("error", "Komponen koneksi tidak bisa dijalankan: ${e.message}")
            return
        }
        process = p
        stdin = p.outputStream
        val input = JSONObject().put("port", port).put("profile", profile).put("dns", JSONArray(dns))
        Thread {
            try {
                p.outputStream.write((input.toString() + "\n").toByteArray())
                p.outputStream.flush()
            } catch (_: Exception) {
            }
        }.start()
        Thread {
            try {
                p.inputStream.bufferedReader().forEachLine { line -> main.post { onEvent(myRun, line) } }
            } catch (_: Exception) {
            }
            main.post { onExit(myRun) }
        }.start()
        Thread {
            // Buang log mm-gate (bisa berisi alamat server); hanya baca agar pipa tidak penuh.
            try {
                p.errorStream.bufferedReader().forEachLine { }
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun clean(s: String, max: Int) = s.filter { !it.isISOControl() }.take(max)

    private fun onEvent(myRun: Int, line: String) {
        if (myRun != run) return
        val j = try {
            JSONObject(line)
        } catch (_: Exception) {
            return
        }
        when (j.optString("ev")) {
            "ready" -> status = status.copy(state = "connecting")
            "status" -> {
                val st = j.optString("state")
                var s = status.copy(message = clean(j.optString("message"), 300))
                if (st == "online") {
                    val ip = j.optString("ip")
                    if (ip.isNotEmpty()) s = s.copy(ip = clean(ip, 64), ms = j.optLong("ms"))
                    if (reloadPending) {
                        reloadPending = false
                        onReload?.invoke()
                    }
                }
                if (st in listOf("online", "offline", "connecting")) s = s.copy(state = st)
                status = s
            }
            "check" -> {
                status = if (j.optBoolean("ok")) {
                    if (status.state != "online" && reloadPending) {
                        reloadPending = false
                        onReload?.invoke()
                    }
                    status.copy(state = "online", ip = clean(j.optString("ip"), 64), ms = j.optLong("ms"), message = "")
                } else {
                    status.copy(state = if (status.state == "online") "offline" else status.state, message = clean(j.optString("message"), 300))
                }
            }
            "hostkey" -> {
                val fp = clean(j.optString("fingerprint"), 120)
                val id = activeId ?: return
                if (j.optString("state") == "new") {
                    synchronized(lock) {
                        raw.firstOrNull { it.optString("id") == id }?.put("hostKey", fp)
                        try {
                            save()
                        } catch (_: Exception) {
                        }
                    }
                    publish()
                } else {
                    status = status.copy(alert = HostKeyAlert(id, clean(j.optString("known"), 120), fp))
                }
            }
            "fatal" -> status = status.copy(state = "error", message = clean(j.optString("message"), 300))
        }
    }

    private fun onExit(myRun: Int) {
        if (myRun != run) return
        process = null
        stdin = null
        if (status.state != "error") status = status.copy(state = "error", message = status.message.ifEmpty { "Komponen koneksi berhenti." })
    }

    private fun send(cmd: JSONObject): Boolean {
        val out = stdin ?: return false
        Thread {
            try {
                synchronized(out) {
                    out.write((cmd.toString() + "\n").toByteArray())
                    out.flush()
                }
            } catch (_: Exception) {
            }
        }.start()
        return true
    }

    fun check() {
        if (activeId == null) return
        if (!send(JSONObject().put("cmd", "check"))) startActive()
    }

    fun trustHostKey() {
        val a = status.alert ?: return
        synchronized(lock) {
            raw.firstOrNull { it.optString("id") == a.profileId }?.put("hostKey", a.got)
            try {
                save()
            } catch (_: Exception) {
            }
        }
        publish()
        status = status.copy(alert = null)
        send(JSONObject().put("cmd", "trust").put("fingerprint", a.got))
    }

    const val MISSING = "Komponen koneksi tidak ada di APK ini. Pasang APK dari GitHub (build dari Android Studio tanpa Go tidak membawanya)."
}
