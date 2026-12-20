package com.blockadstv.bridge

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.annotation.Keep
import com.blockadstv.data.SponsorBlockClient
import com.blockadstv.model.AppSettings
import com.blockadstv.model.SponsorSegment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.lang.ref.WeakReference

/**
 * Safe @JavascriptInterface bridge between YouTube TV WebView JS and native Kotlin.
 * Holds only a WeakReference<WebView> to avoid memory leaks.
 * All WebView.evaluateJavascript calls are strictly dispatched on the Main thread.
 */
class AndroidBridge(
    webView: WebView,
    private val scope: CoroutineScope,
    private val sponsorBlockClient: SponsorBlockClient = SponsorBlockClient(),
    private val settingsProvider: () -> AppSettings,
    private val isDebugBuild: Boolean = false
) {
    private val webViewRef = WeakReference(webView)

    /**
     * Synchronously returns the current AppSettings as a JSON string for config_bridge.js.
     */
    @Keep
    @JavascriptInterface
    fun getConfigJson(): String {
        return try {
            settingsProvider().toJsonString()
        } catch (e: Exception) {
            if (isDebugBuild) {
                Log.w(TAG, "Failed to serialize settings config", e)
            }
            AppSettings().toJsonString()
        }
    }

    /**
     * Fetches SponsorBlock segments off the main thread via OkHttp and delivers the result
     * back to window.__onSponsorSegments(videoId, segmentsArray) strictly on Dispatchers.Main.
     */
    @Keep
    @JavascriptInterface
    fun fetchSponsorSegments(videoId: String) {
        if (!SponsorBlockClient.isValidVideoId(videoId)) {
            if (isDebugBuild) {
                Log.w(TAG, "Ignoring invalid videoId: $videoId")
            }
            return
        }

        val currentSettings = settingsProvider()
        if (!currentSettings.sponsorBlockEnabled || currentSettings.sbCategories.isEmpty()) {
            deliverSegments(videoId, emptyList())
            return
        }

        scope.launch(Dispatchers.IO) {
            val segments = sponsorBlockClient.fetchSegments(
                videoId = videoId,
                categories = currentSettings.sbCategories
            )
            if (isDebugBuild) {
                Log.d(TAG, "Fetched ${segments.size} SponsorBlock segments for $videoId")
            }
            withContext(Dispatchers.Main) {
                deliverSegmentsNow(videoId, segments)
            }
        }
    }

    /**
     * Logs a debug message from JS only when running a debug build.
     */
    @Keep
    @JavascriptInterface
    fun logDebug(message: String) {
        if (isDebugBuild) {
            Log.d(JS_LOG_TAG, message.take(MAX_LOG_LENGTH))
        }
    }

    private fun deliverSegments(videoId: String, segments: List<SponsorSegment>) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            deliverSegmentsNow(videoId, segments)
        } else {
            mainHandler.post { deliverSegmentsNow(videoId, segments) }
        }
    }

    private fun deliverSegmentsNow(videoId: String, segments: List<SponsorSegment>) {
        val webView = webViewRef.get() ?: return
        val quotedVideoId = JSONObject.quote(videoId)
        val jsonArray = SponsorSegment.listToJsonArray(segments).toString()
        val js = "window.__onSponsorSegments && window.__onSponsorSegments($quotedVideoId, $jsonArray);"
        webView.evaluateJavascript(js, null)
    }

    companion object {
        const val JS_INTERFACE_NAME = "AndroidBridge"
        private const val TAG = "AndroidBridge"
        private const val JS_LOG_TAG = "BlockAdsTV-JS"
        private const val MAX_LOG_LENGTH = 1000
        private val mainHandler = Handler(Looper.getMainLooper())

        /**
         * Pushes updated AppSettings JSON to window.__applyBlockAdsConfig(...) on the Main thread.
         */
        fun pushConfigToWebView(webView: WebView, settings: AppSettings) {
            val configJson = settings.toJsonString()
            val js = "window.__applyBlockAdsConfig && window.__applyBlockAdsConfig($configJson);"
            if (Looper.myLooper() == Looper.getMainLooper()) {
                webView.evaluateJavascript(js, null)
            } else {
                mainHandler.post {
                    webView.evaluateJavascript(js, null)
                }
            }
        }
    }
}
