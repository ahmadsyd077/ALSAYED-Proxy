package com.alsayed.proxy

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val base = "/data/adb/alsayed-proxy"
    private val background = Color.rgb(16, 24, 39)
    private val surface = Color.rgb(24, 37, 57)
    private val ink = Color.rgb(233, 241, 251)
    private val muted = Color.rgb(155, 173, 198)
    private val accent = Color.rgb(96, 165, 250)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var body: LinearLayout
    private lateinit var output: TextView
    private lateinit var root: LinearLayout
    private var selected = 0
    private var busy = false
    private var statusText = "Not checked yet"
    private var tcp = "Not tested"
    private var udp = "Not tested"
    private var publicIp = "Not tested"
    private var country = "Not tested"
    private var lastReport = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(this@MainActivity.background)
        }
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                view.setPadding(0, bars.top, 0, bars.bottom)
                insets
            }
        } else {
            root.fitsSystemWindows = true
        }
        setContentView(root)
        render()
    }

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v).toInt()

    private fun rounded(fill: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(14).toFloat()
        }

    private fun label(value: String, size: Float = 16f, color: Int = ink, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(dp(3), dp(6), dp(3), dp(6))
            setTextIsSelectable(true)
        }

    private fun action(text: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            setTextColor(ink)
            background = rounded(surface)
            setOnClickListener { if (!busy) onClick() }
        }

    private fun addButton(text: String, action: () -> Unit) {
        body.addView(action(text, action), LinearLayout.LayoutParams(-1, dp(54)).apply {
            topMargin = dp(9)
        })
    }

    private fun addSection(title: String, subtitle: String) {
        body.addView(label(title, 20f, ink, true))
        body.addView(label(subtitle, 13f, muted))
    }

    private fun render() {
        root.removeAllViews()
        root.addView(label("ALSAYED PROXY", 23f, accent, true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(56)))
        root.addView(label("ARM64  •  Root  •  TPROXY", 12f, muted).apply {
            gravity = Gravity.CENTER
        })
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        val tabs = listOf("Home", "Apps", "Profiles", "Hotspot", "Logs")
        tabs.forEachIndexed { index, name ->
            val b = action(name) {
                selected = index
                render()
            }.apply {
                textSize = 11f
                setPadding(0, 0, 0, 0)
                if (selected == index) background = rounded(Color.rgb(35, 77, 118))
            }
            nav.addView(b, LinearLayout.LayoutParams(0, dp(49), 1f))
        }
        root.addView(nav)
        val scroller = ScrollView(this)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(15), dp(18), dp(16))
        }
        scroller.addView(body)
        root.addView(scroller, LinearLayout.LayoutParams(-1, 0, 1f))
        when (selected) {
            0 -> home()
            1 -> apps()
            2 -> profiles()
            3 -> hotspot()
            else -> logs()
        }
        output = label("Ready. Root access is requested only when needed.", 13f, muted)
        output.setPadding(dp(15), dp(12), dp(15), dp(18))
        output.maxLines = 12
        root.addView(output, LinearLayout.LayoutParams(-1, -2))
    }

    private fun infoCard(title: String, detail: String, emphasized: Boolean = false) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface)
            setPadding(dp(16), dp(11), dp(16), dp(11))
        }
        card.addView(label(title, 13f, muted))
        card.addView(label(detail, if (emphasized) 19f else 15f, ink, emphasized))
        body.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(9)
        })
    }

    private fun home() {
        addSection("Connection", "Existing ALSAYED engine • Root")
        infoCard("Engine", statusText, true)
        if (statusText.startsWith("Connected")) {
            addButton("Disconnect") {
                confirm("Disconnect proxy?", "The installed core will remove its active network rules.") {
                    runRoot("sh '$base/tool.sh' stop", "Disconnect", after = { refreshStatus() })
                }
            }
        } else if (statusText == "Disconnected") {
            addButton("Connect") {
                confirm("Connect proxy?", "The installed core will apply its transparent proxy rules.") {
                    runRoot("sh '$base/tool.sh' start", "Connect", after = { refreshStatus() })
                }
            }
        } else {
            body.addView(label("Refresh status before changing the connection.", 13f, muted))
        }
        addButton("Refresh status") { refreshStatus() }
        addSection("Connection diagnostics", "Run a manual test; results describe the engine's outbound traffic.")
        infoCard("TCP", tcp)
        infoCard("UDP / STUN", udp)
        infoCard("Public exit IP", publicIp, true)
        infoCard("Exit country", country)
        infoCard("DNS / IPv6 leaks", "Not independently verified")
        addButton("Run diagnostics") {
            runRoot("sh '$base/tool.sh' check", "Diagnostics", 120, showDialog = false) { result ->
                lastReport = result
                tcp = when {
                    result.contains("TCP: PASS") -> "PASS"
                    result.contains("TCP: FAIL") -> "FAIL"
                    else -> "Unknown"
                }
                udp = when {
                    result.contains("UDP: PASS") -> "PASS"
                    result.contains("UDP: FAIL") -> "FAIL"
                    else -> "Unknown"
                }
                publicIp = Regex("(?m)^ip=([^\\r\\n]+)").find(result)?.groupValues?.get(1) ?: "Unknown"
                country = Regex("(?m)^loc=([^\\r\\n]+)").find(result)?.groupValues?.get(1) ?: "Unknown"
                if (selected == 0) render()
            }
        }
        if (lastReport.isNotEmpty()) {
            addButton("View detailed report") {
                AlertDialog.Builder(this).setTitle("Diagnostics")
                    .setMessage(lastReport.take(12000))
                    .setPositiveButton("Close", null).show()
            }
        }
        body.addView(label("TCP/UDP PASS does not verify DNS leaks, IPv6 leaks or kill-switch behavior.", 13f, muted))
        body.addView(label("This APK controls an existing ALSAYED installation; it does not install sing-box or store credentials.", 13f, muted))
    }

    private fun refreshStatus() {
        runRoot(statusCommand(), "Connection status", showDialog = false) { result ->
            statusText = when {
                result.contains("CORE_NOT_INSTALLED") -> "Core not installed"
                result.startsWith("Exit: 0") && result.contains("Active marker: present") &&
                    result.contains("Engine: process present") && result.contains("Transition: none") ->
                    "Connected (process + marker)"
                result.startsWith("Exit: 0") && result.contains("Active marker: absent") &&
                    result.contains("Transition: none") -> "Disconnected"
                result.contains("Transition: pending") -> "Transition in progress"
                else -> "Status uncertain"
            }
            if (selected == 0) render()
        }
    }

    private fun apps() {
        addSection("App Routing", "Current stored preferences (read-only in this first APK).")
        addButton("View app routing") {
            runRoot(
                "B='$base'; " +
                "echo 'Mode:'; cat \"\$B/app-mode\" 2>/dev/null || echo all; " +
                "echo 'Exclude selections:'; wc -l < \"\$B/apps-exclude\" 2>/dev/null || echo 0; " +
                "echo 'Selected-only selections:'; wc -l < \"\$B/apps-only\" 2>/dev/null || echo 0; " +
                "echo 'Names cached:'; ls -1 \"\$B/app-info-cache\" 2>/dev/null | wc -l; " +
                "echo 'Icons cached:'; ls -1 \"\$B/icon-cache\" 2>/dev/null | wc -l",
                "App Routing"
            )
        }
        body.addView(label("Changing individual application selections will be implemented after checking compatibility with Android 15/16.", 13f, muted))
    }

    private fun profiles() {
        addSection("Saved Profiles", "Display names only; credentials are never printed.")
        addButton("List saved profile names") {
            runRoot(
                "B='$base'; for f in \"\$B\"/profiles/*.profile; do " +
                "[ -f \"\$f\" ] || continue; " +
                "sed -n '1p' \"\$f\"; done",
                "Saved profiles"
            )
        }
        body.addView(label("Use your existing panel to create and change profiles until the native profile editor is ready.", 13f, muted))
    }

    private fun hotspot() {
        addSection("Hotspot Sharing", "Change sharing mode only while disconnected.")
        addButton("Read current mode") {
            runRoot(
                "cat '$base/hotspot-mode' 2>/dev/null || echo direct",
                "Hotspot mode"
            )
        }
        addButton("Set Direct mode") {
            confirm("Use Direct mode?", "Existing connected clients will use the direct policy on the next start.") {
                runRoot("printf 'direct\\n' | sh '$base/tool.sh' hotspot-save", "Hotspot Direct")
            }
        }
        addButton("Set Proxy mode") {
            confirm("Use Proxy mode?", "Hotspot requires a working tether interface and disabled hardware offload.") {
                runRoot("printf 'proxy\\n' | sh '$base/tool.sh' hotspot-save", "Hotspot Proxy")
            }
        }
    }

    private fun logs() {
        addSection("Engine logs", "Read-only local troubleshooting.")
        addButton("Show last 50 log lines") {
            runRoot(
                "B='$base'; for f in \"\$B/logs/sing-box.log\" \"\$B/sing-box.log\"; do " +
                "if [ -f \"\$f\" ]; then tail -n 50 \"\$f\"; exit 0; fi; done; " +
                "echo 'No engine log found'",
                "Engine logs"
            )
        }
        body.addView(label("Logs may contain connection metadata. Avoid sharing unredacted logs publicly.", 13f, muted))
    }

    private fun statusCommand(): String =
        "B='$base'; " +
        "if [ ! -f \"\$B/tool.sh\" ]; then echo 'CORE_NOT_INSTALLED'; exit 3; fi; " +
        "echo 'Root: available'; " +
        "if [ -f \"\$B/active\" ]; then echo 'Active marker: present'; else echo 'Active marker: absent'; fi; " +
        "if [ -f \"\$B/transition\" ]; then echo 'Transition: pending'; else echo 'Transition: none'; fi; " +
        "if [ -f \"\$B/pid\" ]; then p=\$(cat \"\$B/pid\"); " +
        "case \"\$p\" in ''|*[!0-9]*) echo 'Engine: invalid PID';; " +
        "*) if kill -0 \"\$p\" 2>/dev/null; then echo 'Engine: process present'; " +
        "else echo 'Engine: not running'; fi;; esac; " +
        "else echo 'Engine: not running'; fi; " +
        "echo 'App mode:'; cat \"\$B/app-mode\" 2>/dev/null || echo all; " +
        "echo 'Hotspot mode:'; cat \"\$B/hotspot-mode\" 2>/dev/null || echo direct"

    private fun confirm(title: String, description: String, yes: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(description)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue") { _, _ -> yes() }
            .show()
    }

    private fun runRoot(
        command: String,
        title: String,
        timeoutSeconds: Long = 75,
        showDialog: Boolean = true,
        after: ((String) -> Unit)? = null
    ) {
        busy = true
        output.text = title + "\nRunning..."
        thread {
            val result = try {
                val proc = ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true).start()
                proc.outputStream.close()
                val buffer = StringBuilder()
                val streamThread = thread {
                    proc.inputStream.bufferedReader().useLines { lines ->
                        for (line in lines) {
                            synchronized(buffer) {
                                if (buffer.length < 14000) {
                                    buffer.append(line.take(400)).append('\n')
                                }
                            }
                        }
                    }
                }
                val finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                if (!finished) proc.destroyForcibly()
                streamThread.join(1500)
                val exit = if (finished) proc.exitValue().toString() else "timeout"
                val bodyText = synchronized(buffer) { buffer.toString() }
                "Exit: " + exit + "\n" + bodyText
            } catch (e: Exception) {
                "Cannot run Root command: " + (e.message ?: e.javaClass.simpleName)
            }
            handler.post {
                busy = false
                output.text = title + "\n" + result
                if (showDialog) {
                    AlertDialog.Builder(this)
                        .setTitle(title)
                        .setMessage(result.take(12000))
                        .setPositiveButton("OK", null)
                        .show()
                }
                after?.invoke(result)
            }
        }
    }
}
