package com.blockadstv.webview

import android.content.Context
import android.util.Log
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.IOException

class ScriptInjector(private val context: Context) {

    @Volatile
    private var cachedBundle: String? = null

    fun isDocumentStartSupported(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    fun loadBundledScript(): String {
        cachedBundle?.let { return it }
        synchronized(this) {
            cachedBundle?.let { return it }
            val builder = StringBuilder()
            for (assetPath in SCRIPT_ORDER) {
                try {
                    val content = context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use {
                        it.readText()
                    }
                    builder.append("\n/* === ").append(assetPath).append(" === */\n")
                    builder.append(content)
                    builder.append("\n;\n")
                } catch (e: IOException) {
                    Log.e(TAG, "Không thể đọc script JS: $assetPath", e)
                }
            }
            val bundled = builder.toString()
            cachedBundle = bundled
            return bundled
        }
    }

    /**
     * Installs all JS modules at document-start BEFORE webView.loadUrl() is called.
     * Returns true when WebViewFeature.DOCUMENT_START_SCRIPT is supported and installed.
     */
    fun installDocumentStart(webView: WebView): Boolean {
        val script = loadBundledScript()
        if (script.isBlank()) {
            Log.w(TAG, "Bundle script JS rỗng, bỏ qua inject.")
            return false
        }
        return if (isDocumentStartSupported()) {
            WebViewCompat.addDocumentStartJavaScript(webView, script, ALLOWED_ORIGINS)
            Log.i(TAG, "Đã cài đặt Document-Start JS thành công (${SCRIPT_ORDER.size} module).")
            true
        } else {
            Log.w(
                TAG,
                "WebView không hỗ trợ DOCUMENT_START_SCRIPT; sẽ dùng fallback onPageStarted."
            )
            false
        }
    }

    /**
     * Fallback injection for older WebViews that do not support DOCUMENT_START_SCRIPT.
     * Must be called on the main thread from WebViewClient.onPageStarted().
     */
    fun injectOnPageStarted(webView: WebView) {
        val script = loadBundledScript()
        if (script.isBlank()) return
        Log.w(TAG, "Đang bơm JS fallback trong onPageStarted (có thể bỏ lỡ payload khởi tạo).")
        webView.evaluateJavascript(script, null)
    }

    companion object {
        private const val TAG = "ScriptInjector"

        val SCRIPT_ORDER = listOf(
            "js/config_bridge.js",
            "js/toast_overlay.js",
            "js/innertube_patcher.js",
            "js/ad_dom_fallback.js",
            "js/sponsorblock.js"
        )

        val ALLOWED_ORIGINS = setOf(
            "https://www.youtube.com",
            "https://youtube.com",
            "https://m.youtube.com"
        )
    }
}
