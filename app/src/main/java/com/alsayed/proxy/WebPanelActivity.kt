package com.alsayed.proxy

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * Displays only the existing local ALSAYED panel. The token stays in memory;
 * it is never placed in an Intent, address bar, diagnostic message or log.
 */
class WebPanelActivity : Activity() {
    private lateinit var core: CoreClient
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private var web: WebView? = null
    private var opening = false
    private var disposed = false
    private var pageFailed = false

    private fun dp(n: Int) = Design.dp(this, n)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        core = CoreClient(this)
        window.statusBarColor = Design.background
        window.navigationBarColor = Design.background
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Design.background)
            setOnApplyWindowInsetsListener { v, i ->
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    val bars = i.getInsets(WindowInsets.Type.systemBars())
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(0, i.systemWindowInsetTop, 0, i.systemWindowInsetBottom)
                }
                i
            }
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val back = toolbarButton("‹", "Return to ALSAYED") { finish() }
        top.addView(back, LinearLayout.LayoutParams(dp(44), dp(44)))
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        titles.addView(Design.label(this, "ALSAYED Web", 16f, Design.text, true))
        status = Design.label(this, "Opening local panel…", 11f, Design.secondary)
        titles.addView(status)
        top.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(toolbarButton("↻", "Reconnect local panel") { openPanel() },
            LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(top)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            isIndeterminate = true
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(3)))
        val frame = FrameLayout(this).apply { setBackgroundColor(Design.background) }
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        root.requestApplyInsets()

        val view = try { WebView(this) } catch (_: Exception) {
            status.text = "Android System WebView is unavailable"
            progress.visibility = View.GONE
            return
        }
        web = view
        view.setBackgroundColor(Design.background)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        WebView.setWebContentsDebuggingEnabled(false)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView?, value: Int) {
                if (disposed) return
                progress.isIndeterminate = false
                progress.progress = value
                progress.visibility = if (value < 100) View.VISIBLE else View.GONE
            }
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return true
                return handleNavigation(request.url)
            }

            @Deprecated("Compatibility with older WebView versions")
            override fun shouldOverrideUrlLoading(v: WebView, url: String): Boolean =
                handleNavigation(Uri.parse(url))

            override fun onPageFinished(v: WebView, url: String) {
                if (disposed) return
                if (isPanel(Uri.parse(url)) && !pageFailed) {
                    status.text = "Local panel • on this device"
                    opening = false
                }
                progress.visibility = View.GONE
            }

            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && !disposed) showFailure("Local panel unavailable. Tap refresh to retry.")
            }

            override fun onReceivedHttpError(v: WebView, request: WebResourceRequest, error: WebResourceResponse) {
                if (request.isForMainFrame && !disposed) showFailure("Local panel returned an error. Tap refresh.")
            }
        }
        frame.addView(view, FrameLayout.LayoutParams(-1, -1))
        openPanel()
    }

    private fun toolbarButton(label: String, description: String, click: () -> Unit): TextView =
        Design.label(this, label, 26f, Design.blue, true).apply {
            gravity = Gravity.CENTER
            background = Design.ripple(this@WebPanelActivity, Design.raised, 12)
            contentDescription = description
            isFocusable = true
            setOnClickListener { click() }
        }

    private fun isPanel(uri: Uri): Boolean =
        uri.scheme == "http" && uri.host == "127.0.0.1" &&
            uri.port == 8787 && uri.userInfo == null && uri.query == null &&
            (uri.path == "/" || uri.path == "/index.html")

    private fun handleNavigation(uri: Uri): Boolean {
        if (isPanel(uri)) return false
        // Only independent diagnostics explicitly selected by the user may
        // leave the privileged panel, and only after confirmation.
        val externalTests = setOf("www.dnsleaktest.com", "dnsleaktest.com", "test-ipv6.com", "browserleaks.com")
        if (uri.scheme == "https" && uri.host in externalTests &&
            uri.userInfo == null && (uri.port == -1 || uri.port == 443)) {
            AlertDialog.Builder(this)
                .setTitle("Open independent test?")
                .setMessage("This test opens in your browser, outside the local ALSAYED panel.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Open") { _, _ ->
                    try {
                        // Do not forward a token, fragment, query or referrer.
                        val clean = uri.buildUpon().clearQuery().fragment(null).build()
                        startActivity(Intent(Intent.ACTION_VIEW, clean))
                    } catch (_: Exception) {
                        Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show()
                    }
                }.show()
        } else {
            Toast.makeText(this, "Navigation outside the local panel was blocked", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    private fun openPanel() {
        val view = web ?: return
        if (opening || disposed) return
        opening = true
        pageFailed = false
        status.text = "Starting local panel…"
        progress.isIndeterminate = true
        progress.visibility = View.VISIBLE
        core.execute("sh /data/adb/alsayed-proxy/launch.sh url", seconds = 35) { result ->
            if (disposed || isFinishing) return@execute
            val url = result.output.lineSequence().map { it.trim() }.firstOrNull {
                it.matches(Regex("http://127\\.0\\.0\\.1:8787/#[0-9a-f]{64}"))
            }
            if (!result.ok || url == null) {
                showFailure("Install the core or grant Root, then tap refresh.")
            } else {
                status.text = "Loading local panel…"
                view.loadUrl(url)
            }
        }
    }

    private fun showFailure(message: String) {
        opening = false
        pageFailed = true
        status.text = message
        progress.visibility = View.GONE
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
    }

    override fun onPause() {
        web?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        disposed = true
        web?.let {
            it.stopLoading()
            (it.parent as? android.view.ViewGroup)?.removeView(it)
            it.destroy()
        }
        web = null
        super.onDestroy()
    }
}
