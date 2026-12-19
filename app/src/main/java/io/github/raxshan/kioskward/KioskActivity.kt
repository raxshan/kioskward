package io.github.raxshan.kioskward

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The kiosk itself: one full-screen web page, locked in.
 *
 * The way out is hidden: tap the top-left corner [EXIT_TAPS] times within [EXIT_WINDOW_MS],
 * then enter the PIN.
 */
class KioskActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var webView: WebView
    private lateinit var offlineView: View

    private val handler = Handler(Looper.getMainLooper())
    private val retry = Runnable { reload() }
    private var showingError = false
    private var loadedUrl: String? = null

    private var cornerTaps = 0
    private var firstCornerTapAt = 0L

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(buildLayout())
        configureWebView()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_EXIT, false)) {
            // "Exit kiosk until restart": unlock and hand over to the device's usual home screen.
            Kiosk.stopLockTask(this)
            showHomeChooser()
        }
    }

    private fun showHomeChooser() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        runCatching {
            startActivity(Intent.createChooser(home, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun onResume() {
        super.onResume()
        if (!prefs.isConfigured) {
            startActivity(Intent(this, SettingsActivity::class.java))
            return
        }

        // Back from the PIN-protected settings: shut the door on Android's Settings app again.
        Kiosk.allowSettingsApp(this, false)

        if (prefs.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation =
            if (prefs.allowRotation) ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            else ActivityInfo.SCREEN_ORIENTATION_LOCKED

        if (!prefs.pausedUntilReboot) {
            Kiosk.applyPolicies(this, prefs)
            Kiosk.startLockTask(this)
        }
        hideSystemBars()

        if (loadedUrl != prefs.url) {
            loadedUrl = prefs.url
            webView.loadUrl(prefs.url)
        }
        webView.onResume()
        watchNetwork(true)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush() // keep the page's login across restarts
        webView.onPause()
        watchNetwork(false)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        webView.destroy()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    @Deprecated("Back stays inside the page")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack()
    }

    /** Counts taps in the top-left corner without taking them away from the page. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val corner = CORNER_DP * resources.displayMetrics.density
            if (ev.x < corner && ev.y < corner) onCornerTap() else cornerTaps = 0
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun onCornerTap() {
        val now = SystemClock.elapsedRealtime()
        if (cornerTaps == 0 || now - firstCornerTapAt > EXIT_WINDOW_MS) {
            cornerTaps = 0
            firstCornerTapAt = now
        }
        cornerTaps++
        if (cornerTaps >= EXIT_TAPS) {
            cornerTaps = 0
            PinDialog.show(this, prefs) {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        }
    }

    private fun buildLayout(): View {
        webView = WebView(this)
        val dp = resources.displayMetrics.density

        offlineView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F4F4F4"))
            visibility = View.GONE
            isClickable = true
            addView(TextView(context).apply {
                setText(R.string.offline_title)
                textSize = 24f
                setTextColor(Color.parseColor("#222222"))
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                setText(R.string.offline_body)
                textSize = 16f
                setTextColor(Color.parseColor("#555555"))
                gravity = Gravity.CENTER
                setPadding(0, (12 * dp).toInt(), 0, (24 * dp).toInt())
            })
            addView(Button(context).apply {
                setText(R.string.action_retry)
                setOnClickListener { reload() }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        }

        return FrameLayout(this).apply {
            addView(webView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(offlineView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            // Dashboards often play a sound for new events; nobody taps first on a kiosk.
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            setSupportMultipleWindows(false) // target=_blank opens in the same view
            allowFileAccess = false
            allowContentAccess = false
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                // Web pages stay in the kiosk; links to other apps (tel:, intent:, market:) go nowhere.
                val scheme = request.url.scheme?.lowercase()
                return scheme != "http" && scheme != "https"
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (!showingError) offlineView.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showError()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // The page's renderer crashed or was killed for memory: start over cleanly.
                recreate()
                return true
            }
        }
    }

    private fun showError() {
        showingError = true
        offlineView.visibility = View.VISIBLE
        handler.removeCallbacks(retry)
        handler.postDelayed(retry, RETRY_MS)
    }

    private fun reload() {
        handler.removeCallbacks(retry)
        showingError = false
        val url = prefs.url
        if (webView.url.isNullOrEmpty() || webView.url == "about:blank") webView.loadUrl(url) else webView.reload()
    }

    /** Reload as soon as the network comes back, instead of waiting for the next retry. */
    private fun watchNetwork(on: Boolean) {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        if (on && networkCallback == null) {
            networkCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    handler.post { if (showingError) reload() }
                }
            }.also { runCatching { cm.registerDefaultNetworkCallback(it) } }
        } else if (!on) {
            networkCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
            networkCallback = null
        }
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                )
        }
    }

    companion object {
        const val EXTRA_EXIT = "exit"
        private const val CORNER_DP = 80
        private const val EXIT_TAPS = 5
        private const val EXIT_WINDOW_MS = 3_000L
        private const val RETRY_MS = 15_000L

        fun isWebUrl(text: String): Boolean {
            val uri = runCatching { Uri.parse(text.trim()) }.getOrNull() ?: return false
            return (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrBlank()
        }
    }
}
