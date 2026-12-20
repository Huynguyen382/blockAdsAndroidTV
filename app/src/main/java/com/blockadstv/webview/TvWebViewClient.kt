package com.blockadstv.webview

import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.util.Log
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.Locale

class TvWebViewClient(
    private val scriptInjector: ScriptInjector,
    private val documentStartInstalled: Boolean,
    private val onPageStartedCallback: ((String?) -> Unit)? = null,
    private val onPageCommitVisibleCallback: ((String?) -> Unit)? = null,
    private val onPageFinishedCallback: ((String?) -> Unit)? = null,
    private val onMainFrameErrorCallback: ((Int, String) -> Unit)? = null,
    private val onRenderProcessGoneCallback: ((Boolean) -> Unit)? = null
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val uri = request?.url ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return true

        if (scheme == "about") {
            return false
        }
        if (scheme != "https") {
            Log.w(TAG, "Đã chặn điều hướng không an toàn: $uri")
            return true
        }

        val host = uri.host?.lowercase(Locale.ROOT) ?: return true
        return if (isAllowedHost(host)) {
            false
        } else {
            Log.w(TAG, "Đã chặn mở domain ngoài WebView: $host")
            true
        }
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (!documentStartInstalled && view != null && isYoutubeUrl(url)) {
            scriptInjector.injectOnPageStarted(view)
        }
        onPageStartedCallback?.invoke(url)
    }

    override fun onPageCommitVisible(view: WebView?, url: String?) {
        super.onPageCommitVisible(view, url)
        onPageCommitVisibleCallback?.invoke(url)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        onPageFinishedCallback?.invoke(url)
    }

    override fun onReceivedSslError(
        view: WebView?,
        handler: SslErrorHandler?,
        error: SslError?
    ) {
        Log.e(
            TAG,
            "Lỗi chứng chỉ SSL (${error?.primaryError}) tại ${error?.url} — từ chối kết nối."
        )
        handler?.cancel()
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame == true) {
            val code = error?.errorCode ?: -1
            val desc = error?.description?.toString().orEmpty()
            Log.e(TAG, "Lỗi tải trang chính ($code): $desc")
            onMainFrameErrorCallback?.invoke(code, desc)
        }
    }

    override fun onReceivedHttpError(
        view: WebView?,
        request: WebResourceRequest?,
        errorResponse: WebResourceResponse?
    ) {
        super.onReceivedHttpError(view, request, errorResponse)
        if (request?.isForMainFrame == true) {
            val status = errorResponse?.statusCode ?: -1
            if (status >= 400) {
                Log.w(TAG, "Lỗi HTTP $status khi tải ${request.url}")
            }
        }
    }

    override fun onRenderProcessGone(
        view: WebView?,
        detail: RenderProcessGoneDetail?
    ): Boolean {
        val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            detail?.didCrash() ?: false
        } else {
            false
        }
        Log.e(
            TAG,
            if (didCrash) {
                "Tiến trình render WebView bị crash — đang khôi phục."
            } else {
                "Tiến trình render WebView bị hệ thống thu hồi (thiếu RAM) — đang khôi phục."
            }
        )
        onRenderProcessGoneCallback?.invoke(didCrash)
        return true
    }

    companion object {
        private const val TAG = "TvWebViewClient"

        private val ALLOWED_DOMAIN_SUFFIXES = listOf(
            "youtube.com",
            "youtu.be",
            "googlevideo.com",
            "google.com",
            "gstatic.com",
            "googleusercontent.com",
            "youtube-nocookie.com",
            "ytimg.com",
            "ggpht.com",
            "googleapis.com"
        )

        fun isAllowedHost(host: String): Boolean {
            val normalized = host.lowercase(Locale.ROOT)
            return ALLOWED_DOMAIN_SUFFIXES.any { suffix ->
                normalized == suffix || normalized.endsWith(".$suffix")
            }
        }

        fun isYoutubeUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val lower = url.lowercase(Locale.ROOT)
            return lower.startsWith("https://www.youtube.com") ||
                lower.startsWith("https://youtube.com") ||
                lower.startsWith("https://m.youtube.com")
        }
    }
}
