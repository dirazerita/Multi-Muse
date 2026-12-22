// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
package id.vibetool.multimuse

import android.net.Uri
import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        app = AppController(this)
        setContent {
            MultiMuseTheme {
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

/** Semua status aplikasi. Hidup selama Activity hidup (rotasi tidak membuat ulang Activity). */
class AppController(private val activity: MainActivity) {
    private val store = Store(activity)
    var data by mutableStateOf(store.load())
        private set
    var activeId by mutableStateOf<String?>(null)
        private set
    var refreshing by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Naik setiap ada perubahan di WebView (dibuka, dimuat, ditutup). */
    var tick by mutableIntStateOf(0)
        private set

    private val nextQuotaAt = HashMap<String, Long>()

    /** Jumlah kegagalan baca kuota berturut-turut per akun, untuk jeda coba ulang. */
    private val quotaErrors = mutableMapOf<String, Int>()

    /** Terakhir kali halaman akun dimuat ulang karena kuota ditolak (HTTP 409). */
    private val quotaReloadedAt = mutableMapOf<String, Long>()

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
    )

    init {
        val last = data.settings.lastActiveId
        if (last != null && data.accounts.any { it.id == last }) switchTo(last)
    }

    private fun now() = System.currentTimeMillis()

    fun account(id: String?) = data.accounts.firstOrNull { it.id == id }
    val active get() = account(activeId)

    private fun commit(d: StoreData) {
        data = d
        try {
            store.save(d)
        } catch (e: Exception) {
            toast("Gagal menyimpan: ${e.message}")
        }
    }

    fun toast(msg: String) = Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()

    // ------------------------------------------------------------- akun

    fun addAccount(label: String, note: String, color: String, url: String, group: String): String? {
        val l = clampText(label, 60)
        if (l.isEmpty()) return "Nama akun wajib diisi."
        val site = normalizeSiteUrl(url) ?: return "Alamat situs harus https:// dan lengkap."
        val acc = Account(
            label = l,
            note = clampText(note, 200),
            color = if (isValidColor(color)) color else COLORS[0],
            url = site,
            group = clampText(group, 30),
        )
        commit(data.copy(accounts = data.accounts + acc))
        switchTo(acc.id)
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
            note = clampText(note, 200),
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

    fun deleteAccount(id: String) {
        pool.deleteProfile(id)
        nextQuotaAt.remove(id)
        if (activeId == id) activeId = null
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

    /** Dipanggil setelah akun ditutup dari memori. */
    fun switchToNothingIf(id: String) {
        if (activeId == id) activeId = null
        tick++
    }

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
            val t = now()
            val interval = data.settings.quotaMinutes
            val acc = account(id) ?: return@launch
            when (outcome) {
                is ReadOutcome.Ok -> {
                    quotaErrors.remove(id)
                    setQuota(id, outcome.quota)
                    nextQuotaAt[id] = if (interval <= 0) Long.MAX_VALUE else t + interval * 60_000L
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
    }

    private fun setQuota(id: String, q: Quota) {
        commit(data.copy(accounts = data.accounts.map { if (it.id == id) it.copy(quota = q) else it }))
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
}
