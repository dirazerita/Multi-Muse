// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
package id.vibetool.multimuse

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.webkit.ProfileStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    lateinit var app: AppController
        private set

    private var pendingFiles: ValueCallback<Array<Uri>>? = null

    private val fileChooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val cb = pendingFiles
        pendingFiles = null
        cb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data))
    }

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) app.exportBackup(uri)
    }

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) app.importBackup(uri)
    }

    /** Dikte suara lewat layanan pengenal suara bawaan HP (tanpa izin mikrofon di aplikasi ini). */
    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = if (res.resultCode == Activity.RESULT_OK) {
            res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        } else {
            null
        }
        app.onVoiceResult(text)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        app = AppController(this)
        intent?.getStringExtra("tab")?.let { app.openTab(Tab.fromKey(it)) }
        setContent {
            MultiMuseTheme(app.data.settings) {
                MainScreen(
                    app = app,
                    onExport = { exportLauncher.launch("multi-muse-cadangan-${System.currentTimeMillis()}.json") },
                    onImport = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                )
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    delay(3000)
                    app.quotaTick()
                }
            }
        }
    }

    fun launchVoice(): Boolean {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan pesan untuk kolom chat")
        return try {
            voiceLauncher.launch(i)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun openFileChooser(cb: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
        pendingFiles?.onReceiveValue(null)
        pendingFiles = cb
        return try {
            fileChooser.launch(params.createIntent())
            true
        } catch (_: Exception) {
            pendingFiles = null
            false
        }
    }

    override fun onPause() {
        super.onPause()
        app.pool.flushAll()
    }

    override fun onDestroy() {
        app.pool.destroyAll()
        super.onDestroy()
    }
}

/** Tab di navigasi bawah. */
enum class Tab(val key: String, val label: String) {
    Home("home", "Beranda"),
    Accounts("accounts", "Akun"),
    Broadcast("broadcast", "Kirim"),
    Compare("compare", "Bandingkan"),
    More("more", "Lainnya");

    companion object {
        fun fromKey(k: String) = entries.firstOrNull { it.key == k } ?: Home
    }
}

/** Status kirim teks ke beberapa akun. */
data class BroadcastState(
    val running: Boolean = false,
    val send: Boolean = false,
    /** id akun -> keterangan hasil, urut sesuai pilihan. */
    val results: List<Pair<String, String>> = emptyList(),
)

/** Status tes koneksi semua akun Muse. */
data class CheckState(
    val running: Boolean = false,
    val currentId: String? = null,
    val done: Int = 0,
    val total: Int = 0,
    val finishedMs: Long = 0,
)

/** Semua status aplikasi. Hidup selama Activity hidup (rotasi tidak membuat ulang Activity). */
class AppController(private val activity: MainActivity) {
    private val store = Store(activity)
    var data by mutableStateOf(store.load())
        private set
    var activeId by mutableStateOf<String?>(null)
        private set
    var refreshing by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Tab yang tampil, dan apakah halaman akun sedang dibuka penuh. */
    var tab by mutableStateOf(Tab.Home)
        private set
    var browsing by mutableStateOf(false)
        private set

    var broadcast by mutableStateOf(BroadcastState())
        private set
    var check by mutableStateOf(CheckState())
        private set

    /** Naik setiap ada perubahan di WebView (dibuka, dimuat, ditutup). */
    var tick by mutableIntStateOf(0)
        private set

    private val nextQuotaAt = HashMap<String, Long>()

    /** Jumlah kegagalan baca kuota berturut-turut per akun, untuk jeda coba ulang. */
    private val quotaErrors = mutableMapOf<String, Int>()

    /** Terakhir kali halaman akun dimuat ulang karena kuota ditolak (HTTP 409). */
    private val quotaReloadedAt = mutableMapOf<String, Long>()

    /** Akun yang sedang dikirimi teks (tidak boleh ditutup otomatis). */
    private var busyIds: Set<String> = emptySet()

    /** Akun tujuan dikte suara yang sedang berjalan. */
    private var voiceTarget: String? = null

    /** Muse menjawab HTTP 409 untuk halaman yang sudah lama terbuka; muat ulang memperbaikinya. */
    private fun quotaStale(q: Quota?) = q != null && q.status == "error" && q.message.contains("HTTP 409")

    private fun reloadForQuota(id: String): Boolean {
        val wv = pool.get(id) ?: return false
        wv.reload()
        quotaReloadedAt[id] = now()
        nextQuotaAt[id] = Long.MAX_VALUE - 1
        return true
    }

    val pool = WebPool(
        activity,
        onPageChanged = { tick++ },
        onFileChooser = { cb, params -> activity.openFileChooser(cb, params) },
        protectedIds = { keepAliveIds() + busyIds },
    )

    /** Layar Koneksi (VLESS, VMess, SSH, SOCKS5, HTTP) sedang tampil. */
    var connOpen by mutableStateOf(false)

    init {
        ConnGate.init(activity)
        ConnGate.onReload = { reloadAll() }
        // Koneksi aktif dipasang dulu, supaya halaman akun pertama tidak
        // pernah tersambung langsung.
        ConnGate.prepare {
            val last = data.settings.lastActiveId
            if (data.settings.openLast && last != null && data.accounts.any { it.id == last }) switchTo(last)
            openKeepAlive()
        }
    }

    /** Muat ulang semua halaman akun yang terbuka (setelah koneksi berganti). */
    fun reloadAll() {
        pool.openIds().forEach { pool.get(it)?.reload() }
        tick++
    }

    private fun now() = System.currentTimeMillis()

    fun account(id: String?) = data.accounts.firstOrNull { it.id == id }
    val active get() = account(activeId)

    fun keepAliveIds(): Set<String> = data.accounts.filter { it.keepAlive }.map { it.id }.toSet()

    private fun commit(d: StoreData) {
        data = d
        try {
            store.save(d)
        } catch (e: Exception) {
            toast("Gagal menyimpan: ${e.message}")
        }
    }

    fun toast(msg: String) = Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()

    /** Bunyi pendek bila pengguna menyalakan "Bunyi". */
    private fun beep(twice: Boolean = false) {
        if (!data.settings.sound) return
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
            tg.startTone(if (twice) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_BEEP, 220)
            activity.lifecycleScope.launch {
                delay(600)
                tg.release()
            }
        } catch (_: Exception) {
        }
    }

    // ---------------------------------------------------------- navigasi

    fun openTab(t: Tab) {
        tab = t
        browsing = false
        connOpen = false
    }

    /** Buka halaman akun secara penuh. */
    fun open(id: String) {
        switchTo(id)
        if (activeId == id) browsing = true
    }

    fun closeBrowser() {
        browsing = false
    }

    // ------------------------------------------------------------- akun

    fun addAccount(label: String, note: String, color: String, url: String, group: String): String? {
        val l = clampText(label, 60)
        if (l.isEmpty()) return "Nama akun wajib diisi."
        val site = normalizeSiteUrl(url) ?: return "Alamat situs harus https:// dan lengkap."
        val acc = Account(
            label = l,
            note = clampNote(note),
            color = if (isValidColor(color)) color else COLORS[0],
            url = site,
            group = clampText(group, 30),
        )
        commit(data.copy(accounts = data.accounts + acc))
        open(acc.id)
        return null
    }

    fun updateAccount(id: String, label: String, note: String, color: String, pinned: Boolean, url: String, group: String): String? {
        val old = account(id) ?: return "Akun tidak ditemukan."
        val l = clampText(label, 60)
        if (l.isEmpty()) return "Nama akun wajib diisi."
        val site = normalizeSiteUrl(url) ?: return "Alamat situs harus https:// dan lengkap."
        val siteChanged = site != old.url
        val acc = old.copy(
            label = l,
            note = clampNote(note),
            color = if (isValidColor(color)) color else old.color,
            pinned = pinned,
            url = site,
            group = clampText(group, 30),
            quota = if (siteChanged) null else old.quota,
        )
        commit(data.copy(accounts = data.accounts.map { if (it.id == id) acc else it }))
        if (siteChanged) {
            pool.get(id)?.loadUrl(site)
            if (isMuse(site)) nextQuotaAt[id] = Long.MAX_VALUE - 1 else nextQuotaAt.remove(id)
        }
        return null
    }

    /** Ubah catatan satu akun saja (kosong = hapus catatan). */
    fun setNote(id: String, note: String) {
        if (account(id) == null) return
        commit(data.copy(accounts = data.accounts.map { if (it.id == id) it.copy(note = clampNote(note)) else it }))
    }

    fun deleteAccount(id: String) {
        pool.deleteProfile(id)
        nextQuotaAt.remove(id)
        if (activeId == id) {
            activeId = null
            browsing = false
        }
        val s = if (data.settings.lastActiveId == id) data.settings.copy(lastActiveId = null) else data.settings
        commit(data.copy(accounts = data.accounts.filter { it.id != id }, settings = s))
        tick++
    }

    /** Hapus cookie dan penyimpanan situs untuk akun ini (keluar dari akun). */
    fun clearSession(id: String) {
        val acc = account(id) ?: return
        if (!pool.profilesSupported) {
            toast("Perangkat ini memakai satu sesi bersama, jadi data login tidak bisa dihapus per akun.")
            return
        }
        pool.close(id)
        try {
            val profile = ProfileStore.getInstance().getOrCreateProfile(pool.profileName(id))
            profile.cookieManager.removeAllCookies(null)
            profile.webStorage.deleteAllData()
        } catch (_: Exception) {
            toast("Data login tidak bisa dihapus di perangkat ini.")
            return
        }
        commit(data.copy(accounts = data.accounts.map { if (it.id == id) it.copy(quota = null) else it }))
        if (activeId == id) switchTo(acc.id) else tick++
        toast("Data login ${acc.label} dihapus. Silakan login lagi.")
    }

    fun switchTo(id: String) {
        val acc = account(id) ?: return
        val wasOpen = pool.isOpen(id)
        pool.obtain(acc, data.settings.maxWarm, keep = id)
        if (!wasOpen && isMuse(acc.url)) nextQuotaAt[id] = Long.MAX_VALUE - 1
        activeId = id
        val accounts = data.accounts.map { if (it.id == id) it.copy(lastUsedMs = now()) else it }
        commit(data.copy(accounts = accounts, settings = data.settings.copy(lastActiveId = id)))
        tick++
    }

    /** Tutup akun dari memori. */
    fun closeAccount(id: String) {
        pool.close(id)
        if (activeId == id) {
            activeId = null
            browsing = false
        }
        tick++
    }

    /** Tutup semua akun yang terbuka kecuali yang sedang tampil dan yang Keep-Alive. */
    fun closeOthers() {
        val keep = keepAliveIds() + listOfNotNull(activeId)
        pool.openIds().filter { it !in keep }.forEach { pool.close(it) }
        tick++
    }

    fun setKeepAlive(id: String, on: Boolean) {
        val acc = account(id) ?: return
        if (on && !acc.keepAlive && keepAliveIds().size >= MAX_KEEP_ALIVE) {
            toast("Keep-Alive paling banyak $MAX_KEEP_ALIVE akun supaya memori HP tidak habis.")
            return
        }
        commit(data.copy(accounts = data.accounts.map { if (it.id == id) it.copy(keepAlive = on) else it }))
        if (on && !pool.isOpen(id)) {
            pool.obtain(acc, data.settings.maxWarm, keep = activeId)
            if (isMuse(acc.url)) nextQuotaAt[id] = Long.MAX_VALUE - 1
        }
        if (!on) pool.evict(data.settings.maxWarm, activeId)
        tick++
    }

    /** Buka akun Keep-Alive di latar saat aplikasi dibuka. */
    private fun openKeepAlive() {
        data.accounts.filter { it.keepAlive }.take(MAX_KEEP_ALIVE).forEach { acc ->
            if (!pool.isOpen(acc.id)) {
                pool.obtain(acc, data.settings.maxWarm, keep = activeId)
                if (isMuse(acc.url)) nextQuotaAt[acc.id] = Long.MAX_VALUE - 1
            }
        }
    }

    /** Ganti nama grup untuk semua akunnya. Nama kosong = keluarkan dari grup. */
    fun renameGroup(old: String, new: String) {
        val n = clampText(new, 30)
        commit(data.copy(accounts = data.accounts.map { if (it.group == old) it.copy(group = n) else it }))
    }

    /**
     * Atur anggota grup: akun di [ids] masuk grup [group], anggota lama yang
     * tidak dipilih dikeluarkan dari grup itu. Mengembalikan pesan galat atau null.
     */
    fun setGroupMembers(group: String, ids: Set<String>): String? {
        val g = clampText(group, 30)
        if (g.isEmpty()) return "Nama grup wajib diisi."
        if (ids.isEmpty()) return "Pilih minimal satu akun untuk grup ini."
        commit(
            data.copy(
                accounts = data.accounts.map {
                    when {
                        it.id in ids -> it.copy(group = g)
                        it.group == g -> it.copy(group = "")
                        else -> it
                    }
                },
            ),
        )
        return null
    }

    fun groupNames(): List<String> = data.accounts.map { it.group }.filter { it.isNotEmpty() }.distinct().sorted()

    /** Tempelkan WebView akun aktif ke wadah tampilan. */
    fun attach(container: FrameLayout) {
        val wv = activeId?.let { pool.get(it) }
        val current = if (container.childCount > 0) container.getChildAt(0) else null
        if (current === wv) return
        container.removeAllViews()
        if (wv != null) {
            (wv.parent as? ViewGroup)?.removeView(wv)
            container.addView(wv)
        }
    }

    fun goHome() {
        val acc = active ?: return
        pool.get(acc.id)?.loadUrl(acc.url)
    }

    fun reload() {
        activeId?.let { pool.get(it)?.reload() }
    }

    fun currentUrl(): String? = activeId?.let { pool.get(it)?.url }

    // ------------------------------------------------------------- kuota

    fun refreshQuota(id: String?) {
        val ids = if (id != null) listOf(id) else pool.openIds().toList()
        var any = false
        for (x in ids) {
            val acc = account(x) ?: continue
            if (!isMuse(acc.url)) continue
            if (pool.isOpen(x) && quotaStale(acc.quota) && (id != null || x != activeId) && reloadForQuota(x)) {
                // Ditekan sendiri: halaman usang dimuat ulang, kuota dibaca setelah selesai dimuat.
                any = true
                continue
            }
            if (!pool.isOpen(x)) pool.obtain(acc, data.settings.maxWarm, keep = activeId)
            nextQuotaAt[x] = if (pool.isLoading(x)) Long.MAX_VALUE - 1 else 0
            any = true
        }
        if (!any) toast(if (id == null) "Buka akun Muse dulu untuk membaca kuotanya." else "Kuota hanya tersedia untuk akun Muse.")
        tick++
    }

    fun quotaTick() {
        val t = now()
        for (id in pool.openIds()) {
            val acc = account(id) ?: continue
            if (!isMuse(acc.url) || refreshing.contains(id)) continue
            val next = nextQuotaAt.getOrPut(id) { Long.MAX_VALUE - 1 }
            if (next == Long.MAX_VALUE - 1 && !pool.isLoading(id)) {
                // Halaman sudah dimuat tapi belum dijadwalkan.
                nextQuotaAt[id] = t + 6000
                continue
            }
            if (t >= next) runQuota(id)
        }
    }

    private fun runQuota(id: String) {
        val wv = pool.get(id) ?: return
        refreshing = refreshing + id
        activity.lifecycleScope.launch {
            val outcome = try {
                QuotaReader.read(activity, wv) { pool.get(id) === wv }
            } catch (e: Exception) {
                ReadOutcome.Error(e.message ?: "Gagal membaca kuota")
            }
            refreshing = refreshing - id
            if (pool.get(id) !== wv) return@launch
            applyOutcome(id, outcome)
        }
    }

    private fun applyOutcome(id: String, outcome: ReadOutcome) {
        val t = now()
        val interval = data.settings.quotaMinutes
        val acc = account(id) ?: return
        when (outcome) {
            is ReadOutcome.Ok -> {
                quotaErrors.remove(id)
                val wasDepleted = acc.quota?.depleted == true
                setQuota(id, outcome.quota)
                nextQuotaAt[id] = if (interval <= 0) Long.MAX_VALUE else t + interval * 60_000L
                if (outcome.quota.depleted && !wasDepleted) beep(twice = true)
            }
            ReadOutcome.Login -> {
                quotaErrors.remove(id)
                setQuota(id, (acc.quota ?: Quota()).copy(status = "login", message = "", checkedMs = t))
                nextQuotaAt[id] = t + 60_000
            }
            ReadOutcome.NotReady, ReadOutcome.Pending -> nextQuotaAt[id] = t + 4_000
            is ReadOutcome.Error -> {
                val timeout = outcome.message.startsWith("Waktu habis")
                val errors = (quotaErrors[id] ?: 0) + 1
                quotaErrors[id] = errors
                val old = acc.quota ?: Quota()
                val reload = outcome.message.contains("HTTP 409") && id != activeId &&
                    t - (quotaReloadedAt[id] ?: 0L) > 600_000L && reloadForQuota(id)
                // Kegagalan pertama setelah data terbaca baik tidak ditandai merah:
                // biasanya gangguan sesaat dan dicoba lagi 20 detik kemudian.
                setQuota(
                    id,
                    if (reload || (errors < 2 && old.status == "ok" && old.hasData())) old.copy(checkedMs = t)
                    else old.copy(status = "error", message = outcome.message, checkedMs = t),
                )
                if (!reload) nextQuotaAt[id] = t + when {
                    timeout -> 15_000L
                    errors <= 1 -> 20_000L
                    errors == 2 -> 60_000L
                    errors == 3 -> 120_000L
                    else -> 300_000L
                }
            }
        }
    }

    private fun setQuota(id: String, q: Quota) {
        commit(data.copy(accounts = data.accounts.map { if (it.id == id) it.copy(quota = q) else it }))
    }

    /**
     * Tes koneksi: buka tiap akun Muse satu per satu di latar, tunggu
     * halamannya siap, lalu baca status login dan kuotanya.
     */
    fun runCheck() {
        if (check.running) return
        val ids = sortedAccounts(data.accounts).filter { isMuse(it.url) }.map { it.id }
        if (ids.isEmpty()) {
            toast("Belum ada akun Muse untuk dites.")
            return
        }
        check = CheckState(running = true, total = ids.size)
        activity.lifecycleScope.launch {
            for ((i, id) in ids.withIndex()) {
                if (!check.running) break
                val acc = account(id) ?: continue
                check = check.copy(currentId = id, done = i)
                busyIds = setOf(id)
                if (!pool.isOpen(id)) pool.obtain(acc, data.settings.maxWarm, keep = activeId)
                val wv = pool.get(id) ?: continue
                // Tunggu halaman selesai dimuat (maks. 30 detik).
                var waited = 0
                while (pool.isLoading(id) && waited < 30) {
                    delay(1000)
                    waited++
                }
                delay(1500)
                while (refreshing.contains(id)) delay(500)
                refreshing = refreshing + id
                val outcome = try {
                    QuotaReader.read(activity, wv) { pool.get(id) === wv }
                } catch (e: Exception) {
                    ReadOutcome.Error(e.message ?: "Gagal membaca kuota")
                }
                refreshing = refreshing - id
                applyOutcome(id, if (outcome == ReadOutcome.NotReady) ReadOutcome.Error("Waktu habis saat membaca kuota") else outcome)
                busyIds = emptySet()
                pool.evict(data.settings.maxWarm, activeId)
                tick++
            }
            busyIds = emptySet()
            check = check.copy(running = false, currentId = null, done = check.total, finishedMs = now())
            beep()
        }
    }

    fun stopCheck() {
        check = check.copy(running = false)
    }

    // --------------------------------------------------- isi teks dan suara

    /** Isi teks ke kolom chat akun [id] (dibuka penuh), misalnya dari kartu prompt. */
    fun insertInto(id: String, text: String) {
        val acc = account(id) ?: return
        open(acc.id)
        val wv = pool.get(id) ?: return
        activity.lifecycleScope.launch {
            val r = TextInserter.insert(
                activity, wv, text, send = false,
                ready = { !pool.isLoading(id) },
                alive = { pool.get(id) === wv },
            )
            when (r) {
                is InsertResult.Failed -> toast("Teks belum terisi: ${r.reason}")
                else -> toast("Teks diisi ke kolom chat ${acc.label}. Periksa lalu kirim sendiri.")
            }
        }
    }

    /** Mulai dikte suara untuk akun [id] (atau akun yang terakhir dibuka). */
    fun startVoice(id: String?) {
        val target = id ?: activeId ?: data.settings.lastActiveId?.takeIf { account(it) != null }
        if (target == null) {
            toast("Pilih akun dulu, lalu ketuk tombol mikrofon di kartu akunnya.")
            openTab(Tab.Accounts)
            return
        }
        voiceTarget = target
        if (!activity.launchVoice()) {
            voiceTarget = null
            toast("HP ini belum punya layanan dikte suara. Pasang atau aktifkan Google (Pengetikan suara).")
        }
    }

    fun onVoiceResult(text: String?) {
        val target = voiceTarget
        voiceTarget = null
        if (target == null || text.isNullOrBlank()) return
        insertInto(target, clampMultiline(text, 8000))
    }

    /**
     * Isi teks yang sama ke kolom chat beberapa akun, satu per satu.
     * Pesan baru dikirim bila [send] dicentang sendiri oleh pengguna.
     */
    fun startBroadcast(ids: List<String>, text: String, send: Boolean) {
        if (broadcast.running) return
        val msg = clampMultiline(text, 8000)
        if (msg.isEmpty()) {
            toast("Tulis teksnya dulu.")
            return
        }
        val list = ids.filter { account(it) != null }.take(MAX_BROADCAST)
        if (list.isEmpty()) {
            toast("Pilih minimal satu akun.")
            return
        }
        broadcast = BroadcastState(running = true, send = send, results = list.map { it to "Menunggu" })
        busyIds = list.toSet()
        activity.lifecycleScope.launch {
            for (id in list) {
                if (!broadcast.running) break
                val acc = account(id)
                if (acc == null) {
                    setResult(id, "Akun sudah dihapus")
                    continue
                }
                setResult(id, "Membuka halaman…")
                if (!pool.isOpen(id)) pool.obtain(acc, data.settings.maxWarm, keep = activeId)
                val wv = pool.get(id)
                if (wv == null) {
                    setResult(id, "Gagal membuka akun")
                    continue
                }
                setResult(id, "Mengisi teks…")
                val r = TextInserter.insert(
                    activity, wv, msg, send,
                    ready = { !pool.isLoading(id) },
                    alive = { pool.get(id) === wv },
                )
                setResult(
                    id,
                    when (r) {
                        InsertResult.Filled -> "Terisi, tinggal dikirim"
                        InsertResult.Sent -> "Terkirim"
                        is InsertResult.Failed -> "Gagal: ${r.reason}"
                    },
                )
                // Beri waktu tombol kirim di halaman ditekan sebelum lanjut.
                if (r == InsertResult.Sent) delay(1500)
                tick++
            }
            broadcast = broadcast.copy(running = false)
            busyIds = emptySet()
            // Tanpa kirim otomatis, halaman yang terisi dibiarkan terbuka
            // sampai pengguna membuka dan mengirimnya sendiri.
            if (send) pool.evict(data.settings.maxWarm, activeId)
            tick++
            beep()
        }
    }

    private fun setResult(id: String, text: String) {
        broadcast = broadcast.copy(results = broadcast.results.map { if (it.first == id) id to text else it })
    }

    fun stopBroadcast() {
        broadcast = broadcast.copy(running = false)
    }

    fun clearBroadcast() {
        if (!broadcast.running) broadcast = BroadcastState()
    }

    // ---------------------------------------------------------- pengaturan

    fun setQuotaMinutes(m: Int) {
        commit(data.copy(settings = data.settings.copy(quotaMinutes = m)))
        val t = now()
        nextQuotaAt.keys.toList().forEach { id ->
            val v = nextQuotaAt[id] ?: return@forEach
            if (v == Long.MAX_VALUE && m > 0) nextQuotaAt[id] = t + 5_000
        }
    }

    fun setSortMode(m: String) {
        if (SORT_MODES.none { it.first == m }) return
        commit(data.copy(settings = data.settings.copy(sortMode = m)))
    }

    fun setMaxWarm(n: Int) {
        commit(data.copy(settings = data.settings.copy(maxWarm = n.coerceIn(1, 5))))
        pool.evict(data.settings.maxWarm, activeId)
        tick++
    }

    fun setThemeMode(m: String) {
        if (THEME_MODES.none { it.first == m }) return
        commit(data.copy(settings = data.settings.copy(themeMode = m)))
    }

    fun setAccent(i: Int) = commit(data.copy(settings = data.settings.copy(accent = i.coerceIn(0, 3))))

    fun setSound(on: Boolean) {
        commit(data.copy(settings = data.settings.copy(sound = on)))
        if (on) beep()
    }

    fun setOpenLast(on: Boolean) = commit(data.copy(settings = data.settings.copy(openLast = on)))

    // --------------------------------------------------------------- kartu

    fun saveCard(id: String?, title: String, text: String): String? {
        val t = clampText(title, 60)
        val x = clampMultiline(text, 8000)
        if (t.isEmpty() || x.isEmpty()) return "Judul dan isi kartu wajib diisi."
        val cards = if (id == null) {
            if (data.cards.size >= 200) return "Maksimal 200 kartu."
            data.cards + Card(title = t, text = x)
        } else {
            data.cards.map { if (it.id == id) it.copy(title = t, text = x) else it }
        }
        commit(data.copy(cards = cards))
        return null
    }

    fun deleteCard(id: String) = commit(data.copy(cards = data.cards.filter { it.id != id }))

    // ------------------------------------------------------------ cadangan

    fun exportBackup(uri: Uri) {
        try {
            activity.contentResolver.openOutputStream(uri)?.use { it.write(Backup.export(data).toByteArray()) }
            toast("Cadangan disimpan.")
        } catch (e: Exception) {
            toast("Gagal menyimpan cadangan: ${e.message}")
        }
    }

    fun importBackup(uri: Uri) {
        try {
            val text = activity.contentResolver.openInputStream(uri)?.use { s ->
                val bytes = s.readBytes()
                if (bytes.size > 5_000_000) throw IllegalArgumentException("File cadangan terlalu besar.")
                String(bytes)
            } ?: throw IllegalArgumentException("File tidak bisa dibaca.")
            val (d, counts) = Backup.import(text, data)
            commit(d)
            toast("Dipulihkan: ${counts.first} akun, ${counts.second} kartu. Login lagi di tiap akun.")
        } catch (e: Exception) {
            toast(e.message ?: "Gagal memulihkan cadangan.")
        }
    }

    companion object {
        /** Batas akun sekali kirim, supaya semua halaman tetap terbuka di memori. */
        const val MAX_BROADCAST = 6
    }
}
