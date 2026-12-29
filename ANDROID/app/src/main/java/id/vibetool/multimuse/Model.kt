// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
package id.vibetool.multimuse

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID

const val DEFAULT_SITE = "https://muse.ai/"

val COLORS = listOf(
    "#7c5cff", "#00c2a8", "#ff6b6b", "#ffb020", "#3aa0ff",
    "#e056fd", "#2ecc71", "#ff7f50", "#a0a7c4", "#1abc9c",
)

/** Situs bawaan. Hanya Muse yang punya tampilan kuota. */
val SITES = listOf(
    "Muse" to "https://muse.ai/",
    "ChatGPT" to "https://chatgpt.com/",
    "Gemini" to "https://gemini.google.com/",
    "Claude" to "https://claude.ai/",
    "Grok" to "https://grok.com/",
    "Perplexity" to "https://www.perplexity.ai/",
    "Copilot" to "https://copilot.microsoft.com/",
    "DeepSeek" to "https://chat.deepseek.com/",
    "Qwen" to "https://chat.qwen.ai/",
    "Kimi" to "https://www.kimi.com/",
    "Manus" to "https://manus.im/",
    "Genspark" to "https://www.genspark.ai/",
    "Poe" to "https://poe.com/",
    "Meta AI" to "https://www.meta.ai/",
)

fun hostOf(url: String): String =
    try {
        (Uri.parse(url).host ?: "").lowercase().removePrefix("www.")
    } catch (_: Exception) {
        ""
    }

fun isMuse(url: String): Boolean {
    val h = hostOf(url)
    return h == "muse.ai" || h.endsWith(".muse.ai")
}

fun siteName(url: String): String {
    val h = hostOf(url)
    return SITES.firstOrNull { hostOf(it.second) == h }?.first ?: h
}

/** Hanya https, wajib ada host, tanpa nama pengguna/sandi di alamat. */
fun normalizeSiteUrl(raw: String): String? {
    var t = raw.trim()
    if (t.isEmpty() || t.length > 300) return null
    if (!t.contains("://")) t = "https://$t"
    val u = try { Uri.parse(t) } catch (_: Exception) { return null }
    if (u.scheme?.lowercase() != "https") return null
    val host = u.host ?: return null
    if (host.isBlank() || !host.contains('.') || u.userInfo != null) return null
    return if (u.path.isNullOrEmpty()) "$t/" else t
}

fun clampText(s: String?, max: Int): String {
    val clean = (s ?: "").replace(Regex("[\\u0000-\\u001f\\u007f]"), " ").trim()
    return if (clean.length > max) clean.take(max) else clean
}

fun clampMultiline(s: String?, max: Int): String {
    val clean = (s ?: "").replace(Regex("[\\u0000-\\u0008\\u000b\\u000c\\u000e-\\u001f\\u007f]"), "").trim()
    return if (clean.length > max) clean.take(max) else clean
}

/** Panjang maksimum catatan akun (sama dengan versi Windows). */
const val NOTE_MAX = 500

/** Catatan akun: boleh beberapa baris (paling banyak 6), tanpa baris kosong berlebih. */
fun clampNote(s: String?): String {
    val lines = clampMultiline((s ?: "").replace("\r\n", "\n"), NOTE_MAX).lines().map { it.trimEnd() }
    val out = mutableListOf<String>()
    for (l in lines) if (!(l.isEmpty() && out.lastOrNull()?.isEmpty() == true)) out += l
    return out.take(6).joinToString("\n").trim()
}

fun isValidColor(c: String) = Regex("^#[0-9a-fA-F]{6}$").matches(c)

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

data class Quota(
    val status: String = "ok", // ok | login | error
    val message: String = "",
    val planLabel: String = "",
    val planValue: String = "",
    val planSubtext: String = "",
    val planUsedPercent: Int? = null,
    val resetsAtMs: Long? = null,
    val unlimited: Boolean = false,
    val depleted: Boolean = false,
    val extraLabel: String = "",
    val extraValue: String = "",
    val extraSubtext: String = "",
    val extraUsedPercent: Int? = null,
    /** Sisa token tambahan (angka dari Muse, atau dari teks "1B tokens left"). */
    val extraLeft: Double? = null,
    val extraTotal: Double? = null,
    /** true bila [extraLeft] dibulatkan dari teks Muse. */
    val extraLeftApprox: Boolean = false,
    val updatedMs: Long = 0,
    val checkedMs: Long = 0,
) {
    fun hasData() = updatedMs > 0

    fun toJson(): JSONObject = JSONObject()
        .put("status", status).put("message", message)
        .put("planLabel", planLabel).put("planValue", planValue).put("planSubtext", planSubtext)
        .put("planUsedPercent", planUsedPercent ?: JSONObject.NULL)
        .put("resetsAtMs", resetsAtMs ?: JSONObject.NULL)
        .put("unlimited", unlimited).put("depleted", depleted)
        .put("extraLabel", extraLabel).put("extraValue", extraValue).put("extraSubtext", extraSubtext)
        .put("extraUsedPercent", extraUsedPercent ?: JSONObject.NULL)
        .put("extraLeft", extraLeft ?: JSONObject.NULL).put("extraTotal", extraTotal ?: JSONObject.NULL)
        .put("extraLeftApprox", extraLeftApprox)
        .put("updatedMs", updatedMs).put("checkedMs", checkedMs)

    companion object {
        fun fromJson(o: JSONObject?): Quota? {
            if (o == null) return null
            return Quota(
                status = o.optString("status", "ok"),
                message = clampText(o.optString("message"), 140),
                planLabel = clampText(o.optString("planLabel"), 40),
                planValue = clampText(o.optString("planValue"), 60),
                planSubtext = clampText(o.optString("planSubtext"), 80),
                planUsedPercent = optPct(o, "planUsedPercent"),
                resetsAtMs = optLong(o, "resetsAtMs"),
                unlimited = o.optBoolean("unlimited"),
                depleted = o.optBoolean("depleted"),
                extraLabel = clampText(o.optString("extraLabel"), 40),
                extraValue = clampText(o.optString("extraValue"), 60),
                extraSubtext = clampText(o.optString("extraSubtext"), 60),
                extraUsedPercent = optPct(o, "extraUsedPercent"),
                extraLeft = optTokens(o, "extraLeft"),
                extraTotal = optTokens(o, "extraTotal"),
                extraLeftApprox = o.optBoolean("extraLeftApprox"),
                updatedMs = o.optLong("updatedMs"),
                checkedMs = o.optLong("checkedMs"),
            )
        }
    }
}

fun optPct(o: JSONObject, k: String): Int? {
    if (!o.has(k) || o.isNull(k)) return null
    val d = o.optDouble(k, Double.NaN)
    if (d.isNaN()) return null
    return d.toInt().coerceIn(0, 100)
}

/** Jumlah token: bilangan non-negatif yang masuk akal (di bawah 10^15). */
fun optTokens(o: JSONObject, k: String): Double? {
    if (!o.has(k) || o.isNull(k)) return null
    val d = o.optDouble(k, Double.NaN)
    if (d.isNaN() || d.isInfinite() || d < 0 || d >= 1e15) return null
    return Math.round(d).toDouble()
}

data class TokenInfo(val left: Double, val approx: Boolean, val total: Double?)

private val TOKENS_LEFT_RE = Regex("([0-9][0-9.,]*)\\s*([KMBTkmbt])?\\s*tokens?\\s*left", RegexOption.IGNORE_CASE)

/** Sisa token tambahan sebuah akun. Data lama dibaca dari teksnya. */
fun tokenInfo(q: Quota?): TokenInfo? {
    if (q == null || !q.hasData()) return null
    q.extraLeft?.let { return TokenInfo(it, q.extraLeftApprox, q.extraTotal) }
    val m = TOKENS_LEFT_RE.find(q.extraValue) ?: return null
    val base = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
    val unit = m.groupValues[2].uppercase()
    val mult = when (unit) { "K" -> 1e3; "M" -> 1e6; "B" -> 1e9; "T" -> 1e12; else -> 1.0 }
    return TokenInfo(Math.round(base * mult).toDouble(), unit.isNotEmpty(), null)
}

private fun idNumber(digits: Int): NumberFormat =
    NumberFormat.getNumberInstance(Locale("id", "ID")).apply { maximumFractionDigits = digits }

/** 1500000000 → "1,5 miliar"; 250000 → "250 ribu". */
fun fmtTokens(n: Double): String {
    val units = listOf(1e12 to "triliun", 1e9 to "miliar", 1e6 to "juta", 1e3 to "ribu")
    for ((v, name) in units) {
        if (n >= v) {
            val x = n / v
            return "${idNumber(if (x < 10) 2 else if (x < 100) 1 else 0).format(x)} $name"
        }
    }
    return idNumber(0).format(n)
}

fun fmtExact(n: Double): String = idNumber(0).format(n)

/** Urutan daftar: "" bawaan, "desc" token terbanyak, "asc" token tersedikit. */
val SORT_MODES = listOf("" to "Urutan bawaan", "desc" to "Token terbanyak", "asc" to "Token tersedikit")

/** Akun tanpa data token (atau bukan Muse) selalu di bawah. Urutan stabil. */
fun sortByTokens(list: List<Account>, mode: String): List<Account> {
    if (mode != "desc" && mode != "asc") return list
    val keyed = list.map { a -> a to (if (isMuse(a.url)) tokenInfo(a.quota)?.left else null) }
    val known = keyed.filter { it.second != null }
    val sorted = if (mode == "desc") known.sortedByDescending { it.second } else known.sortedBy { it.second }
    return sorted.map { it.first } + keyed.filter { it.second == null }.map { it.first }
}

fun optLong(o: JSONObject, k: String): Long? {
    if (!o.has(k) || o.isNull(k)) return null
    val d = o.optDouble(k, Double.NaN)
    if (d.isNaN() || d <= 0) return null
    return d.toLong()
}

data class Account(
    val id: String = newId(),
    val label: String,
    val note: String = "",
    val color: String = COLORS[0],
    val pinned: Boolean = false,
    val url: String = DEFAULT_SITE,
    val group: String = "",
    val createdMs: Long = System.currentTimeMillis(),
    val lastUsedMs: Long = 0,
    val quota: Quota? = null,
    /** Tetap terbuka di memori selama aplikasi berjalan, supaya kuota ikut diperbarui. */
    val keepAlive: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("label", label).put("note", note).put("color", color)
        .put("pinned", pinned).put("url", url).put("group", group)
        .put("createdMs", createdMs).put("lastUsedMs", lastUsedMs)
        .put("quota", quota?.toJson() ?: JSONObject.NULL)
        .put("keepAlive", keepAlive)

    companion object {
        fun fromJson(o: JSONObject): Account? {
            val label = clampText(o.optString("label"), 60)
            if (label.isEmpty()) return null
            val id = o.optString("id").takeIf { it.matches(Regex("^[A-Za-z0-9_-]{1,40}$")) } ?: newId()
            val color = o.optString("color").takeIf { isValidColor(it) } ?: COLORS[0]
            return Account(
                id = id,
                label = label,
                note = clampNote(o.optString("note")),
                color = color,
                pinned = o.optBoolean("pinned"),
                url = normalizeSiteUrl(o.optString("url")) ?: DEFAULT_SITE,
                group = clampText(o.optString("group"), 30),
                createdMs = o.optLong("createdMs", System.currentTimeMillis()),
                lastUsedMs = o.optLong("lastUsedMs"),
                quota = Quota.fromJson(o.optJSONObject("quota")),
                keepAlive = o.optBoolean("keepAlive"),
            )
        }
    }
}

data class Card(val id: String = newId(), val title: String, val text: String)

data class Settings(
    val quotaMinutes: Int = 10, // 0 = mati
    val maxWarm: Int = 3,
    val lastActiveId: String? = null,
    val sortMode: String = "",
    /** "light", "dark" atau "system". */
    val themeMode: String = "light",
    /** Indeks warna aksen di [ACCENTS]. */
    val accent: Int = 0,
    /** Bunyi singkat saat kiriman selesai, tes selesai atau kuota akun habis. */
    val sound: Boolean = false,
    /** Siapkan akun terakhir di latar saat aplikasi dibuka. */
    val openLast: Boolean = true,
)

val THEME_MODES = listOf("light" to "Terang", "dark" to "Gelap", "system" to "Ikuti sistem")

/** Batas akun Keep-Alive, supaya memori HP tidak habis. */
const val MAX_KEEP_ALIVE = 4

data class StoreData(
    val accounts: List<Account> = emptyList(),
    val cards: List<Card> = emptyList(),
    val settings: Settings = Settings(),
)

/** Data disimpan di penyimpanan internal aplikasi (tidak bisa dibaca aplikasi lain). */
class Store(context: Context) {
    private val file = File(context.filesDir, "multi-muse.json")

    fun load(): StoreData {
        if (!file.exists()) return StoreData()
        return try {
            val o = JSONObject(file.readText())
            val accounts = mutableListOf<Account>()
            val seen = HashSet<String>()
            o.optJSONArray("accounts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i)?.let { Account.fromJson(it) } ?: continue
                    if (seen.add(a.id)) accounts += a
                }
            }
            val cards = mutableListOf<Card>()
            o.optJSONArray("cards")?.let { arr ->
                for (i in 0 until minOf(arr.length(), 200)) {
                    val c = arr.optJSONObject(i) ?: continue
                    val t = clampText(c.optString("title"), 60)
                    val x = clampMultiline(c.optString("text"), 8000)
                    if (t.isNotEmpty() && x.isNotEmpty()) cards += Card(c.optString("id").ifBlank { newId() }, t, x)
                }
            }
            val s = o.optJSONObject("settings")
            val settings = Settings(
                quotaMinutes = (s?.optInt("quotaMinutes", 10) ?: 10).let { if (it in listOf(0, 5, 10, 15, 30, 60)) it else 10 },
                maxWarm = (s?.optInt("maxWarm", 3) ?: 3).coerceIn(1, 5),
                lastActiveId = s?.optString("lastActiveId")?.takeIf { it.isNotBlank() },
                sortMode = (s?.optString("sortMode") ?: "").let { m -> if (SORT_MODES.any { it.first == m }) m else "" },
                themeMode = (s?.optString("themeMode") ?: "light").let { m -> if (THEME_MODES.any { it.first == m }) m else "light" },
                accent = (s?.optInt("accent", 0) ?: 0).coerceIn(0, 3),
                sound = s?.optBoolean("sound", false) ?: false,
                openLast = s?.optBoolean("openLast", true) ?: true,
            )
            StoreData(accounts, cards, settings)
        } catch (_: Exception) {
            StoreData()
        }
    }

    fun save(d: StoreData) {
        val o = JSONObject()
            .put("format", 1)
            .put("accounts", JSONArray().apply { d.accounts.forEach { put(it.toJson()) } })
            .put("cards", JSONArray().apply { d.cards.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("text", it.text)) } })
            .put(
                "settings",
                JSONObject()
                    .put("quotaMinutes", d.settings.quotaMinutes)
                    .put("maxWarm", d.settings.maxWarm)
                    .put("lastActiveId", d.settings.lastActiveId ?: JSONObject.NULL)
                    .put("sortMode", d.settings.sortMode)
                    .put("themeMode", d.settings.themeMode)
                    .put("accent", d.settings.accent)
                    .put("sound", d.settings.sound)
                    .put("openLast", d.settings.openLast),
            )
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(o.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(o.toString())
            tmp.delete()
        }
    }
}

/** Format cadangan yang sama dengan versi Windows dan web. Tanpa data login. */
object Backup {
    fun export(d: StoreData): String {
        val accounts = JSONArray()
        d.accounts.forEach { a ->
            val q = a.quota?.takeIf { it.hasData() }?.let {
                JSONObject()
                    .put("planLabel", it.planLabel)
                    .put("planUsedPercent", it.planUsedPercent ?: JSONObject.NULL)
                    .put("resetsAtMs", it.resetsAtMs ?: JSONObject.NULL)
                    .put("extraValue", it.extraValue)
                    .put("extraLeft", it.extraLeft ?: JSONObject.NULL)
                    .put("updatedMs", it.updatedMs)
            }
            accounts.put(
                JSONObject()
                    .put("label", a.label).put("note", a.note).put("color", a.color)
                    .put("pinned", a.pinned).put("url", a.url).put("group", a.group)
                    .put("quota", q ?: JSONObject.NULL),
            )
        }
        val cards = JSONArray()
        d.cards.forEach { cards.put(JSONObject().put("title", it.title).put("text", it.text)) }
        return JSONObject()
            .put("app", "multi-muse")
            .put("format", 1)
            .put("exportedMs", System.currentTimeMillis())
            .put("accounts", accounts)
            .put("cards", cards)
            .toString(2)
    }

    /** Akun dari cadangan selalu mendapat id dan sesi baru (perlu login lagi). */
    fun import(json: String, current: StoreData): Pair<StoreData, Pair<Int, Int>> {
        if (json.length > 5_000_000) throw IllegalArgumentException("File cadangan terlalu besar.")
        val o = try { JSONObject(json) } catch (_: Exception) {
            throw IllegalArgumentException("File bukan cadangan Multi-Muse yang sah.")
        }
        if (o.optString("app") != "multi-muse") throw IllegalArgumentException("File bukan cadangan Multi-Muse.")
        val accounts = current.accounts.toMutableList()
        var na = 0
        o.optJSONArray("accounts")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 500)) {
                val a = arr.optJSONObject(i) ?: continue
                val label = clampText(a.optString("label"), 60)
                if (label.isEmpty()) continue
                accounts += Account(
                    label = label,
                    note = clampNote(a.optString("note")),
                    color = a.optString("color").takeIf { isValidColor(it) } ?: COLORS[accounts.size % COLORS.size],
                    pinned = a.optBoolean("pinned"),
                    url = normalizeSiteUrl(a.optString("url")) ?: DEFAULT_SITE,
                    group = clampText(a.optString("group"), 30),
                )
                na++
            }
        }
        val cards = current.cards.toMutableList()
        var nc = 0
        o.optJSONArray("cards")?.let { arr ->
            for (i in 0 until arr.length()) {
                if (cards.size >= 200) break
                val c = arr.optJSONObject(i) ?: continue
                val t = clampText(c.optString("title"), 60)
                val x = clampMultiline(c.optString("text"), 8000)
                if (t.isEmpty() || x.isEmpty()) continue
                cards += Card(title = t, text = x)
                nc++
            }
        }
        return current.copy(accounts = accounts, cards = cards) to (na to nc)
    }
}

/** Urutan tampil: disematkan dulu, lalu urutan dibuat (stabil saat berpindah akun). */
fun sortedAccounts(list: List<Account>): List<Account> =
    list.sortedWith(compareByDescending<Account> { it.pinned }.thenBy { it.createdMs })
