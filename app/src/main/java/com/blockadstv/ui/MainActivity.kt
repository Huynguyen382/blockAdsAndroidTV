package com.blockadstv.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.blockadstv.BuildConfig
import com.blockadstv.R
import com.blockadstv.bridge.AndroidBridge
import com.blockadstv.data.SettingsRepository
import com.blockadstv.data.SponsorBlockClient
import com.blockadstv.model.AppSettings
import com.blockadstv.webview.ScriptInjector
import com.blockadstv.webview.TvWebViewClient
import com.blockadstv.webview.TvWebViewFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private var webView: WebView? = null
    private var loadingOverlay: View? = null
    private var errorOverlay: View? = null
    private var btnRetry: Button? = null
    private var settingsDialog: SettingsDialog? = null
    private var androidBridge: AndroidBridge? = null

    private var hasMainFrameError: Boolean = false
    private var isLoadingOverlayDismissed: Boolean = false

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var scriptInjector: ScriptInjector
    private val sponsorBlockClient = SponsorBlockClient()
    private val keyEventHandler = KeyEventHandler()

    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null

    @Volatile
    private var currentSettings: AppSettings = AppSettings()
    private var appliedUserAgent: String = TvWebViewFactory.DEFAULT_TV_USER_AGENT
    private var lastKnownUrl: String? = TvWebViewFactory.YOUTUBE_TV_URL

    private val mainHandler = Handler(Looper.getMainLooper())
    private val backLongPressRunnable = Runnable {
        val action = keyEventHandler.onBackLongPressTimeout(isSettingsOpen())
        executeKeyAction(action)
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                pauseWebViewMedia()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        applyImmersiveFullscreen()

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        settingsRepository = SettingsRepository(applicationContext)
        scriptInjector = ScriptInjector(applicationContext)

        loadingOverlay = findViewById(R.id.loading_overlay)
        errorOverlay = findViewById(R.id.error_overlay)
        btnRetry = findViewById<Button>(R.id.btn_retry).also { button ->
            button.setOnClickListener { retryLoading() }
        }

        val tvWebView = findViewById<WebView>(R.id.tv_webview)
        webView = tvWebView

        lifecycleScope.launch {
            currentSettings = try {
                settingsRepository.settingsFlow.first()
            } catch (e: Exception) {
                Log.w(TAG, "Không thể đọc cài đặt ban đầu, dùng mặc định.", e)
                AppSettings()
            }
            appliedUserAgent = TvWebViewFactory.resolveUserAgent(currentSettings.customUserAgent)
            setupWebView(tvWebView)
            observeSettings(tvWebView)
        }
    }

    private fun setupWebView(tvWebView: WebView) {
        if (isFinishing || isDestroyed) return

        TvWebViewFactory.configure(tvWebView, currentSettings.customUserAgent)

        val bridge = AndroidBridge(
            webView = tvWebView,
            scope = lifecycleScope,
            sponsorBlockClient = sponsorBlockClient,
            settingsProvider = { currentSettings },
            isDebugBuild = BuildConfig.DEBUG
        )
        androidBridge = bridge
        tvWebView.addJavascriptInterface(bridge, AndroidBridge.JS_INTERFACE_NAME)

        val documentStartInstalled = scriptInjector.installDocumentStart(tvWebView)

        tvWebView.webViewClient = TvWebViewClient(
            scriptInjector = scriptInjector,
            documentStartInstalled = documentStartInstalled,
            onPageStartedCallback = { url -> lastKnownUrl = url },
            onPageCommitVisibleCallback = { url ->
                lastKnownUrl = url
                if (!hasMainFrameError) {
                    fadeOutLoadingOverlay()
                }
            },
            onPageFinishedCallback = { url ->
                lastKnownUrl = url
                AndroidBridge.pushConfigToWebView(tvWebView, currentSettings)
                if (!hasMainFrameError) {
                    fadeOutLoadingOverlay()
                }
            },
            onMainFrameErrorCallback = { code, desc ->
                Log.w(TAG, "Hiển thị màn hình thử lại do lỗi tải trang ($code): $desc")
                showErrorOverlay()
            },
            onRenderProcessGoneCallback = { didCrash ->
                handleWebViewRenderProcessGone(didCrash)
            }
        )

        tvWebView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                if (BuildConfig.DEBUG && consoleMessage != null) {
                    Log.d(
                        "WebViewConsole",
                        "${consoleMessage.messageLevel()}: ${consoleMessage.message()} " +
                            "(${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})"
                    )
                }
                return super.onConsoleMessage(consoleMessage)
            }
        }

        tvWebView.requestFocus()
        tvWebView.loadUrl(TvWebViewFactory.YOUTUBE_TV_URL)
    }

    private fun observeSettings(tvWebView: WebView) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                settingsRepository.settingsFlow.collect { updated ->
                    currentSettings = updated
                    AndroidBridge.pushConfigToWebView(tvWebView, updated)

                    val resolvedUa = TvWebViewFactory.resolveUserAgent(updated.customUserAgent)
                    if (resolvedUa != appliedUserAgent) {
                        appliedUserAgent = resolvedUa
                        tvWebView.settings.userAgentString = resolvedUa
                        tvWebView.loadUrl(TvWebViewFactory.YOUTUBE_TV_URL)
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isErrorOverlayVisible() && !isSettingsOpen() &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                event.keyCode == KeyEvent.KEYCODE_ENTER ||
                event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                retryLoading()
            }
            return true
        }

        val action = keyEventHandler.handleKeyEvent(
            keyCode = event.keyCode,
            action = event.action,
            repeatCount = event.repeatCount,
            eventTimeMs = event.eventTime,
            isSettingsOpen = isSettingsOpen(),
            isAtHome = isAtHomeScreen()
        )

        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0) {
                        mainHandler.removeCallbacks(backLongPressRunnable)
                        mainHandler.postDelayed(
                            backLongPressRunnable,
                            KeyEventHandler.DEFAULT_LONG_PRESS_MS
                        )
                    }
                }
                KeyEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(backLongPressRunnable)
                }
            }
        }

        return when (action) {
            KeyAction.PassThrough -> super.dispatchKeyEvent(event)
            else -> {
                executeKeyAction(action)
                true
            }
        }
    }

    private fun executeKeyAction(action: KeyAction) {
        when (action) {
            KeyAction.OpenSettings -> openSettingsDialog()
            KeyAction.CloseSettings -> settingsDialog?.dismiss()
            KeyAction.NavigateBackInWebView -> forwardBackToWebView()
            KeyAction.ShowExitPrompt -> {
                Toast.makeText(
                    this,
                    "Nhấn Back lần nữa để thoát",
                    Toast.LENGTH_SHORT
                ).show()
            }
            KeyAction.ExitApp -> finish()
            KeyAction.Consume, KeyAction.PassThrough -> Unit
        }
    }

    private fun isSettingsOpen(): Boolean = settingsDialog?.isShowing == true

    private fun isErrorOverlayVisible(): Boolean = errorOverlay?.visibility == View.VISIBLE

    private fun isAtHomeScreen(): Boolean {
        if (isErrorOverlayVisible()) return true
        val currentUrl = webView?.url ?: lastKnownUrl
        return KeyEventHandler.isHomeUrl(currentUrl)
    }

    private fun applyImmersiveFullscreen() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    private fun showLoadingOverlay() {
        isLoadingOverlayDismissed = false
        loadingOverlay?.apply {
            animate().cancel()
            alpha = 1f
            visibility = View.VISIBLE
        }
    }

    private fun fadeOutLoadingOverlay() {
        if (isLoadingOverlayDismissed) return
        val overlay = loadingOverlay ?: return
        isLoadingOverlayDismissed = true
        if (overlay.visibility != View.VISIBLE) return
        overlay.animate()
            .alpha(0f)
            .setDuration(250L)
            .withEndAction {
                overlay.visibility = View.GONE
            }
            .start()
    }

    private fun showErrorOverlay() {
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            hasMainFrameError = true
            isLoadingOverlayDismissed = true
            loadingOverlay?.apply {
                animate().cancel()
                visibility = View.GONE
            }
            errorOverlay?.visibility = View.VISIBLE
            btnRetry?.requestFocus()
        }
    }

    private fun retryLoading() {
        val wv = webView ?: return
        hasMainFrameError = false
        errorOverlay?.visibility = View.GONE
        showLoadingOverlay()
        wv.requestFocus()
        wv.loadUrl(TvWebViewFactory.YOUTUBE_TV_URL)
    }

    private fun forwardBackToWebView() {
        val wv = webView ?: return
        val dispatchEscJs = """
            (function() {
              try {
                var evt = new KeyboardEvent('keydown', {
                  key: 'Escape',
                  code: 'Escape',
                  keyCode: 27,
                  which: 27,
                  bubbles: true,
                  cancelable: true
                });
                (document.activeElement || document.body || document).dispatchEvent(evt);
              } catch (e) {}
            })();
        """.trimIndent()
        wv.evaluateJavascript(dispatchEscJs, null)
        mainHandler.post {
            lastKnownUrl = wv.url
        }
    }

    private fun openSettingsDialog() {
        if (isFinishing || isDestroyed || isSettingsOpen()) return
        mainHandler.removeCallbacks(backLongPressRunnable)
        keyEventHandler.reset()
        settingsDialog = SettingsDialog.show(
            context = this,
            scope = lifecycleScope,
            settingsRepository = settingsRepository,
            onClearCacheAndCookies = { clearCacheAndCookies() },
            onDismissed = {
                settingsDialog = null
                webView?.requestFocus()
            }
        )
    }

    private fun handleWebViewRenderProcessGone(didCrash: Boolean) {
        mainHandler.post {
            settingsDialog?.dismiss()
            settingsDialog = null

            webView?.let { wv ->
                wv.removeJavascriptInterface(AndroidBridge.JS_INTERFACE_NAME)
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.destroy()
            }
            androidBridge = null
            webView = null

            if (!isFinishing && !isDestroyed) {
                Toast.makeText(
                    this,
                    if (didCrash) {
                        "WebView gặp sự cố, đang khởi động lại..."
                    } else {
                        "Bộ nhớ thấp, đang tải lại WebView..."
                    },
                    Toast.LENGTH_SHORT
                ).show()
                recreate()
            }
        }
    }

    private fun clearCacheAndCookies() {
        val wv = webView ?: return
        wv.stopLoading()
        wv.clearCache(true)
        wv.clearHistory()
        CookieManager.getInstance().removeAllCookies {
            CookieManager.getInstance().flush()
        }
        WebStorage.getInstance().deleteAllData()
        Toast.makeText(this, "Đã xóa cache và cookies", Toast.LENGTH_SHORT).show()
        wv.loadUrl(TvWebViewFactory.YOUTUBE_TV_URL)
    }

    private fun pauseWebViewMedia() {
        mainHandler.post {
            webView?.evaluateJavascript(
                "try { document.querySelectorAll('video').forEach(function(v){ v.pause(); }); } catch(e){}",
                null
            )
        }
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusChangeListener)
                .build()
                .also { audioFocusRequest = it }
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(audioFocusChangeListener)
        }
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestAudioFocus()
        webView?.onResume()
        webView?.requestFocus()
    }

    override fun onPause() {
        mainHandler.removeCallbacks(backLongPressRunnable)
        keyEventHandler.reset()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        abandonAudioFocus()
        webView?.onPause()
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        settingsDialog?.dismiss()
        settingsDialog = null

        webView?.let { wv ->
            wv.removeJavascriptInterface(AndroidBridge.JS_INTERFACE_NAME)
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.clearHistory()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.removeAllViews()
            wv.destroy()
        }
        loadingOverlay?.animate()?.cancel()
        btnRetry?.setOnClickListener(null)
        loadingOverlay = null
        errorOverlay = null
        btnRetry = null
        androidBridge = null
        webView = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}
