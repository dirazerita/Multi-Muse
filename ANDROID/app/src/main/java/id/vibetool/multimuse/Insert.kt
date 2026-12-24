// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
package id.vibetool.multimuse

import android.content.Context
import android.webkit.WebView
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/** Hasil mengisi teks ke kolom chat sebuah akun. */
sealed interface InsertResult {
    data object Filled : InsertResult
    data object Sent : InsertResult
    data class Failed(val reason: String) : InsertResult
}

/**
 * Mengisi teks ke kolom chat halaman akun. Pesan hanya dikirim bila
 * [send] true, yaitu bila pengguna sendiri mencentang "kirim otomatis".
 */
object TextInserter {
    @Volatile
    private var fnCache: String? = null

    private fun fn(context: Context): String =
        fnCache ?: context.assets.open("insert-text.js").bufferedReader().use { it.readText() }.also { fnCache = it }

    fun script(context: Context, text: String, send: Boolean): String =
        "(" + fn(context) + "\n)(" + JSONObject.quote(text) + ", " + send + ")"

    private suspend fun eval(wv: WebView, js: String): String? = suspendCancellableCoroutine { cont ->
        try {
            wv.evaluateJavascript(js) { r -> if (cont.isActive) cont.resume(r) }
        } catch (_: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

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

    /**
     * Coba isi teks sampai halaman dan kolom chat siap (maks. [seconds] detik).
     * [ready] false selama halaman masih dimuat; [alive] false bila akun ditutup.
     */
    suspend fun insert(
        context: Context,
        wv: WebView,
        text: String,
        send: Boolean,
        seconds: Int = 40,
        ready: () -> Boolean,
        alive: () -> Boolean,
    ): InsertResult {
        val js = script(context, text, send)
        repeat(seconds) {
            if (!alive()) return InsertResult.Failed("akun ditutup sebelum teks terisi")
            if (ready()) {
                val o = decode(eval(wv, js))
                when (o?.optString("state")) {
                    "done" -> return if (send) InsertResult.Sent else InsertResult.Filled
                    "error" -> return InsertResult.Failed(clampText(o.optString("message"), 120).ifEmpty { "galat di halaman" })
                }
            }
            delay(1000)
        }
        return InsertResult.Failed("kolom chat tidak ditemukan. Pastikan akun sudah login.")
    }
}
