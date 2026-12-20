package com.blockadstv.webview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import com.blockadstv.BuildConfig

object TvWebViewFactory {

    const val YOUTUBE_TV_URL = "https://www.youtube.com/tv"

    /**
     * Smart TV (Tizen) User-Agent so YouTube serves the 10-foot Leanback TV web app
     * instead of redirecting to mobile (m.youtube.com) or showing an unsupported browser page.
     * Can be overridden via AppSettings.customUserAgent when YouTube updates its allowlist.
     */
    const val DEFAULT_TV_USER_AGENT =
        "Mozilla/5.0 (SMART-TV; LINUX; Tizen 7.0) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) 94.0.4606.31/7.0 TV Safari/537.36"

    fun create(context: Context, customUserAgent: String = ""): WebView {
        val webView = WebView(context)
        configure(webView, customUserAgent)
        return webView
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(webView: WebView, customUserAgent: String = "") {
        if (BuildConfig.DEBUG) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            javaScriptCanOpenWindowsAutomatically = false
            userAgentString = resolveUserAgent(customUserAgent)
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            setBackgroundColor(Color.parseColor("#0F0F0F"))
            isFocusable = true
            isFocusableInTouchMode = true
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isLongClickable = false
            setOnLongClickListener { true }
        }
    }

    fun resolveUserAgent(customUserAgent: String): String {
        val trimmed = customUserAgent.trim()
        return trimmed.ifEmpty { DEFAULT_TV_USER_AGENT }
    }
}
