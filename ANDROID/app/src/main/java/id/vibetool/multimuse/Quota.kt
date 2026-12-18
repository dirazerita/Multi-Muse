// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
package id.vibetool.multimuse

import android.content.Context
import android.webkit.WebView
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/** Hasil satu kali baca dari halaman. */
sealed interface ReadOutcome {
    data object Pending : ReadOutcome
    data object NotReady : ReadOutcome
    data object Login : ReadOutcome
    data class Ok(val quota: Quota) : ReadOutcome
    data class Error(val message: String) : ReadOutcome
}

object QuotaReader {
    private const val READ_JS = "JSON.stringify(window.__mmQuota || null)"
    @Volatile private var triggerJs: String? = null

    /** Skrip yang sama dengan versi Windows (folder shared/ di repo). */
    fun trigger(context: Context): String =
        triggerJs ?: context.assets.open("quota-trigger.js").bufferedReader().use { it.readText() }.also { triggerJs = it }

    /** Sama seperti parse_read di versi Windows. */
    fun parse(raw: String?, sinceMs: Long, nowMs: Long): ReadOutcome {
        val obj = decode(raw) ?: return ReadOutcome.Pending
        val ts = obj.optLong("ts", 0)
        if (ts + 2000 < sinceMs) return ReadOutcome.Pending
        return when (obj.optString("state")) {
            "ok" -> {
                val d = obj.optJSONObject("detail") ?: return ReadOutcome.Error("Data kuota kosong")
                ReadOutcome.Ok(
                    Quota(
                        status = "ok",
                        planLabel = clampText(d.optString("planLabel"), 40),
                        planValue = clampText(d.optString("planValue"), 60),
                        planSubtext = clampText(d.optString("planSubtext"), 80),
                        planUsedPercent = optPct(d, "planUsedPercent"),
                        resetsAtMs = optLong(d, "resetsAtMs"),
                        unlimited = d.optBoolean("unlimited"),
                        depleted = d.optBoolean("depleted"),
                        extraLabel = clampText(d.optString("extraLabel"), 40),
                        extraValue = clampText(d.optString("extraValue"), 60),
                        extraSubtext = clampText(d.optString("extraSubtext"), 60),
                        extraUsedPercent = optPct(d, "extraUsedPercent"),
                        extraLeft = optTokens(d, "extraLeft"),
                        extraTotal = optTokens(d, "extraTotal"),
                        extraLeftApprox = d.optBoolean("extraLeftApprox"),
                        updatedMs = nowMs,
                        checkedMs = nowMs,
                    ),
                )
            }
            "login" -> ReadOutcome.Login
            "notready" -> ReadOutcome.NotReady
            "error" -> ReadOutcome.Error(clampText(obj.optString("message"), 140))
            else -> ReadOutcome.Pending
        }
    }

    /** evaluateJavascript mengembalikan nilai dalam bentuk JSON; di sini nilainya string JSON. */
    private fun decode(raw: String?): JSONObject? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return try {
            when (val v = JSONTokener(raw).nextValue()) {
                is String -> JSONObject(v)
                is JSONObject -> v
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun eval(wv: WebView, js: String): String? = suspendCancellableCoroutine { cont ->
        try {
            wv.evaluateJavascript(js) { r -> if (cont.isActive) cont.resume(r) }
        } catch (_: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    /**
     * Jalankan pembaruan kuota di halaman lalu tunggu hasilnya (maks. 45 detik).
     * [alive] dipanggil sebelum tiap langkah; jika false, berhenti.
     */
    suspend fun read(context: Context, wv: WebView, alive: () -> Boolean): ReadOutcome {
        val since = System.currentTimeMillis()
        eval(wv, trigger(context))
        repeat(45) {
            delay(1000)
            if (!alive()) return ReadOutcome.Error("Akun ditutup")
            when (val r = parse(eval(wv, READ_JS), since, System.currentTimeMillis())) {
                ReadOutcome.Pending -> Unit
                else -> return r
            }
        }
        return ReadOutcome.Error("Waktu habis saat membaca kuota")
    }
}
