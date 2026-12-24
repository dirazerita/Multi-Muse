// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
package id.vibetool.multimuse

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Menyimpan WebView yang sedang terbuka. Setiap akun memakai profil WebView
 * sendiri (cookie, penyimpanan, cache terpisah) bila perangkat mendukung.
 */
class WebPool(
    private val activity: ComponentActivity,
    private val onPageChanged: (id: String) -> Unit,
    private val onFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean,
    /** Akun yang tidak boleh ditutup otomatis (Keep-Alive, sedang dikirimi teks). */
    private val protectedIds: () -> Set<String> = { emptySet() },
) {
    /** Urutan akses: yang paling lama tidak dipakai di depan. */
    private val views = LinkedHashMap<String, WebView>(8, 0.75f, true)
    private val loading = HashSet<String>()

    val profilesSupported: Boolean by lazy {
        try {
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        } catch (_: Throwable) {
            false
        }
    }

    fun profileName(id: String) = "mm_$id"

    fun get(id: String): WebView? = views[id]
    fun isOpen(id: String) = views.containsKey(id)
    fun isLoading(id: String) = loading.contains(id)
    fun openIds(): Set<String> = views.keys.toSet()

    @SuppressLint("SetJavaScriptEnabled")
    fun obtain(acc: Account, maxWarm: Int, keep: String?): WebView {
        views[acc.id]?.let { return it }
        val wv = WebView(activity)
        if (profilesSupported) {
            // Harus dilakukan sebelum WebView dipakai untuk apa pun.
            val name = profileName(acc.id)
            ProfileStore.getInstance().getOrCreateProfile(name)
            WebViewCompat.setProfile(wv, name)
        }
        wv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
        }
        cookieManagerFor(acc.id).setAcceptThirdPartyCookies(wv, true)
        val id = acc.id
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                val scheme = url.scheme?.lowercase()
                if (scheme == "http" || scheme == "https") return false
                if (scheme == "about" || scheme == "data" || scheme == "blob" || scheme == "javascript") return false
                // mailto:, tel:, intent:// dan sejenisnya dibuka oleh aplikasi lain bila ada.
                if (scheme == "mailto" || scheme == "tel") {
                    openExternal(url.toString())
                }
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                loading += id
                onPageChanged(id)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                loading -= id
                onPageChanged(id)
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams,
            ): Boolean = onFileChooser(filePathCallback, fileChooserParams)

            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?) = false
        }
        wv.setDownloadListener { url, _, _, _, _ ->
            if (url.startsWith("https://") || url.startsWith("http://")) openExternal(url)
        }
        views[id] = wv
        wv.loadUrl(acc.url)
        evict(maxWarm, keep ?: id)
        return wv
    }

    /**
     * Tutup akun yang paling lama tidak dipakai bila melebihi batas. Akun
     * yang dilindungi tidak ditutup dan tidak dihitung dalam batas.
     */
    fun evict(maxWarm: Int, keep: String?) {
        val guard = protectedIds()
        while (views.keys.count { it !in guard } > maxWarm.coerceAtLeast(1)) {
            val victim = views.keys.firstOrNull { it != keep && it !in guard } ?: break
            close(victim)
        }
    }

    fun close(id: String) {
        val wv = views.remove(id) ?: return
        loading -= id
        (wv.parent as? ViewGroup)?.removeView(wv)
        try {
            wv.stopLoading()
            wv.destroy()
        } catch (_: Exception) {
        }
    }

    /** Hapus akun: tutup WebView lalu hapus profil (cookie dan data login). */
    fun deleteProfile(id: String) {
        close(id)
        if (!profilesSupported) return
        try {
            ProfileStore.getInstance().deleteProfile(profileName(id))
        } catch (_: Exception) {
            // Profil masih dipakai atau tidak ada; tidak apa-apa.
        }
    }

    fun cookieManagerFor(id: String): CookieManager =
        if (profilesSupported) {
            try {
                ProfileStore.getInstance().getOrCreateProfile(profileName(id)).cookieManager
            } catch (_: Exception) {
                CookieManager.getInstance()
            }
        } else {
            CookieManager.getInstance()
        }

    fun flushAll() {
        views.keys.forEach { id -> runCatching { cookieManagerFor(id).flush() } }
        runCatching { CookieManager.getInstance().flush() }
    }

    fun destroyAll() {
        flushAll()
        views.keys.toList().forEach { close(it) }
    }

    fun openExternal(url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }
}
