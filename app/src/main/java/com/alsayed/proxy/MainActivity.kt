package com.alsayed.proxy

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.Intent
import android.net.Uri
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
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val base = "/data/adb/alsayed-proxy"
    private val installerSha256 = "32b91b546bf01e9e9c8885046d38659c1f838ac02a2e223a539930c229d34e75"
    private val installerRequest = 4211
    private val background = Design.background
    private val surface = Design.panel
    private val ink = Design.text
    private val muted = Design.secondary
    private val accent = Design.blue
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
        handler.post { if (!busy) refreshStatus() }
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

    private fun action(text: String, onClick: () -> Unit): View =
        Design.action(this, text, when {
            text.contains("Refresh", true) -> "refresh"
            text.contains("diagnos", true) -> "pulse"
            text.contains("Profile", true) -> "profiles"
            text.contains("App", true) -> "apps"
            text.contains("Hotspot", true) -> "wifi"
            text.contains("Install", true) -> "shield"
            text.contains("log", true) -> "log"
            else -> "chevron"
        }) { if (!busy) onClick() }

    private fun addButton(text: String, action: () -> Unit) {
        body.addView(action(text, action), LinearLayout.LayoutParams(-1, dp(57)).apply {
            topMargin = dp(11)
        })
    }

    private fun addSection(title: String, subtitle: String) {
        body.addView(Design.title(this, title, subtitle))
    }

    private fun render() {
        root.removeAllViews()
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(16), dp(20), dp(13))
        }
        header.addView(Glyph(this, "shield", accent),
            LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(13) })
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(Design.label(this, "ALSAYED", 21f, ink, true))
        brand.addView(Design.label(this, "P R O X Y   M A N A G E R", 10f, muted))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        val setting = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = Design.ripple(this@MainActivity, Design.raised, 15)
            isClickable = true
            isFocusable = true
            contentDescription = "Open settings"
            setOnClickListener { if (!busy) { selected = 3; render() } }
        }
        setting.addView(Glyph(this, "settings", accent),
            LinearLayout.LayoutParams(dp(23), dp(23)))
        header.addView(setting, LinearLayout.LayoutParams(dp(45), dp(45)))
        root.addView(header)

        val scroller = ScrollView(this).apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
        }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(19), dp(3), dp(19), dp(29))
        }
        scroller.addView(body)
        root.addView(scroller, LinearLayout.LayoutParams(-1, 0, 1f))
        when (selected) {
            0 -> home()
            1 -> profiles()
            2 -> apps()
            else -> settings()
        }
        output = label("Ready", 11f, muted).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(20), dp(7), dp(20), dp(7))
        }
        root.addView(output, LinearLayout.LayoutParams(-1, -2))

        val tabs = listOf("Home", "Profiles", "Apps", "Settings")
        val symbols = listOf("home", "profiles", "apps", "settings")
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), dp(6), dp(7), dp(9))
            background = Design.shape(this@MainActivity, surface, 22)
        }
        tabs.forEachIndexed { index, name ->
            val chosen = selected == index
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = Design.ripple(this@MainActivity,
                    if (chosen) Color.rgb(29, 72, 102) else surface, 17)
                isFocusable = true
                contentDescription = name
                setOnClickListener {
                    if (!busy && selected != index) { selected = index; render() }
                }
            }
            item.addView(Glyph(this, symbols[index], if (chosen) accent else muted),
                LinearLayout.LayoutParams(dp(23), dp(23)))
            item.addView(Design.label(this, name, 11f, if (chosen) ink else muted, chosen).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
            nav.addView(item, LinearLayout.LayoutParams(0, dp(61), 1f).apply {
                leftMargin = dp(2); rightMargin = dp(2)
            })
        }
        root.addView(nav)
    }

    private fun largePowerButton(connected: Boolean, enabled: Boolean, onClick: () -> Unit): View {
        val outer = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.VERTICAL
            val circle = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (connected) Color.rgb(17, 83, 75) else Color.rgb(21, 60, 89))
                setStroke(dp(3), if (connected) Design.mint else Design.blue)
            }
            background = circle
            elevation = dp(5).toFloat()
            alpha = if (enabled) 1f else 0.48f
            isClickable = enabled
            isFocusable = true
            contentDescription = if (connected) "Disconnect proxy" else "Connect proxy"
            setOnClickListener { if (enabled && !busy) onClick() }
        }
        outer.addView(Glyph(this, "power", if (connected) Design.mint else Design.blue),
            LinearLayout.LayoutParams(dp(68), dp(68)))
        outer.addView(Design.label(this, if (connected) "DISCONNECT" else "CONNECT", 11f, ink, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.12f
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
        return outer
    }

    private fun metricTile(title: String, value: String, good: Boolean): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(17), dp(12), dp(17))
            background = Design.shape(this@MainActivity, surface, 20, Color.rgb(37, 58, 78))
            val head = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(Glyph(this@MainActivity, if (title.contains("TCP")) "pulse" else "wifi",
                accent), LinearLayout.LayoutParams(dp(19), dp(19)).apply { rightMargin = dp(8) })
            head.addView(Design.label(this@MainActivity, title, 11f, muted))
            addView(head)
            addView(Design.label(this@MainActivity, value, 21f,
                if (good) Design.mint else ink, true),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }

    private fun infoCard(title: String, detail: String, emphasized: Boolean = false) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface)
            elevation = dp(2).toFloat()
            setPadding(dp(17), dp(14), dp(17), dp(14))
        }
        card.addView(label(title, 13f, muted))
        card.addView(label(detail, if (emphasized) 19f else 15f, ink, emphasized))
        body.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(9)
        })
    }

    private fun home() {
        val connected = statusText.startsWith("Connected")
        val disconnected = statusText == "Disconnected"
        val coreMissing = statusText == "Core not installed"
        val ready = connected || disconnected

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val gradient = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(19, 68, 101), Color.rgb(14, 32, 54), Color.rgb(17, 39, 61)))
            gradient.cornerRadius = dp(25).toFloat()
            background = gradient
            setPadding(dp(15), dp(24), dp(15), dp(22))
            elevation = dp(3).toFloat()
        }
        val badge = label(when {
            connected -> "●  ENGINE CONNECTED"
            disconnected -> "○  READY TO CONNECT"
            coreMissing -> "○  INITIAL SETUP REQUIRED"
            else -> "◌  CHECKING ENGINE"
        }, 12f, if (connected) Color.rgb(96, 239, 184) else Color.rgb(156, 214, 252), true).apply {
            gravity = Gravity.CENTER
        }
        hero.addView(badge)
        hero.addView(largePowerButton(connected, ready) {
            if (connected) {
                confirm("Disconnect ALSAYED?", "This stops the proxy and removes the core's active routing rules.") {
                    runRoot("sh '$base/tool.sh' stop", "Disconnect", after = { refreshStatus() })
                }
            } else {
                confirm("Connect ALSAYED?", "This starts the installed TPROXY core and changes network routing.") {
                    runRoot("sh '$base/tool.sh' start", "Connect", after = { refreshStatus() })
                }
            }
        }, LinearLayout.LayoutParams(dp(170), dp(170)).apply {
            gravity = Gravity.CENTER
            topMargin = dp(16)
            bottomMargin = dp(14)
        })
        hero.addView(label(when {
            connected -> "Proxy engine is running"
            disconnected -> "Tap to establish your connection"
            coreMissing -> "Install the core to get started"
            else -> statusText
        }, 16f, ink, true).apply { gravity = Gravity.CENTER })
        hero.addView(label(
            if (publicIp == "Not tested") "Check diagnostics to see your public IP" else publicIp,
            if (publicIp == "Not tested") 12f else 23f, if (publicIp == "Not tested") muted else ink,
            publicIp != "Not tested"
        ).apply { gravity = Gravity.CENTER })
        if (country != "Not tested") {
            hero.addView(label("EXIT LOCATION  •  " + country, 11f, muted).apply {
                gravity = Gravity.CENTER
            })
        }
        body.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })

        val metrics = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        metrics.addView(metricTile("TCP", tcp, tcp == "PASS"),
            LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(5) })
        metrics.addView(metricTile("UDP / STUN", udp, udp == "PASS"),
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(5) })
        body.addView(metrics)
        body.addView(label("Engine tests only • DNS and IPv6 leak safety not verified.", 11f, muted))
        addButton("Refresh status") { refreshStatus() }
        addButton("Run connection diagnostics") {
            runRoot("sh '$base/tool.sh' check", "Diagnostics", 120, showDialog = false) { result ->
                lastReport = result
                val ok = result.startsWith("Exit: 0")
                tcp = if (!ok) "ERROR" else when {
                    result.contains("TCP: PASS") -> "PASS"
                    result.contains("TCP: FAIL") -> "FAIL"
                    else -> "UNKNOWN"
                }
                udp = if (!ok) "ERROR" else when {
                    result.contains("UDP: PASS") -> "PASS"
                    result.contains("UDP: FAIL") -> "FAIL"
                    else -> "UNKNOWN"
                }
                publicIp = if (!ok) "Unavailable" else
                    Regex("(?m)^ip=([^\\r\\n]+)").find(result)?.groupValues?.get(1) ?: "Unavailable"
                country = if (!ok) "Unknown" else
                    Regex("(?m)^loc=([^\\r\\n]+)").find(result)?.groupValues?.get(1) ?: "Unknown"
                if (selected == 0) render()
            }
        }

        val quick = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val profilesButton = action("Profiles") {
            startActivity(Intent(this, ProfileActivity::class.java))
        }
        val appsButton = action("App Routing") {
            startActivity(Intent(this, RoutingActivity::class.java))
        }
        quick.addView(profilesButton, LinearLayout.LayoutParams(0, dp(56), 1f).apply {
            rightMargin = dp(6)
        })
        quick.addView(appsButton, LinearLayout.LayoutParams(0, dp(56), 1f).apply {
            leftMargin = dp(6)
        })
        body.addView(quick, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(11) })

        if (coreMissing) {
            addSection("FIRST-TIME SETUP", "No aShell required on a compatible rooted phone.")
            addButton("Install ALSAYED core from APK") {
                confirm("Install ALSAYED core?", "Requires Android 15+ ARM64, Root and a working download connection. Installation modifies your system network configuration.") {
                    installBundledCore()
                }
            }
        }
        if (lastReport.isNotEmpty()) {
            addButton("View technical diagnostics") {
                AlertDialog.Builder(this).setTitle("Diagnostics report")
                    .setMessage(lastReport.take(12000)).setPositiveButton("Close", null).show()
            }
        }
    }

    private fun settings() {
        addSection("SETTINGS", "Configure your installed ALSAYED system.")
        addButton("Install / update core from APK") {
            confirm("Install ALSAYED core?", "Disconnect first. This modifies files in /data/adb/alsayed-proxy and may download required binaries.") {
                installBundledCore()
            }
        }
        addButton("Import verified installer file") { chooseInstaller() }
        addSection("Hotspot sharing", "Change the mode only while disconnected.")
        addButton("Read hotspot mode") {
            runRoot("cat '$base/hotspot-mode' 2>/dev/null || echo direct", "Hotspot mode")
        }
        addButton("Use Direct hotspot") {
            confirm("Change hotspot mode?", "Requires a disconnected connection and restart to apply.") {
                runRoot("printf 'direct\\n' | sh '$base/tool.sh' hotspot-save", "Hotspot Direct")
            }
        }
        addButton("Use Proxy hotspot") {
            confirm("Change hotspot mode?", "Hotspot proxying depends on device interfaces and disabled hardware offload.") {
                runRoot("printf 'proxy\\n' | sh '$base/tool.sh' hotspot-save", "Hotspot Proxy")
            }
        }
        addSection("Advanced diagnostics", "Technical output may reveal network metadata.")
        addButton("View engine logs") {
            runRoot(
                "B='$base'; for f in \"\$B/logs/sing-box.log\" \"\$B/sing-box.log\"; do " +
                "if [ -f \"\$f\" ]; then tail -n 50 \"\$f\"; exit 0; fi; done; echo 'No log found'",
                "Engine logs"
            )
        }
        body.addView(label("ARM64 • Android 15+ • Root / TPROXY. No VPNService. DNS, IPv6 and kill-switch end-to-end verification is still required.", 12f, muted))
    }

    private fun installBundledCore() {
        if (busy) return
        busy = true
        output.text = "Checking bundled installer..."
        thread {
            val result = try {
                val file = java.io.File(filesDir, "alsayed-core-bundled.sh")
                val digest = MessageDigest.getInstance("SHA-256")
                assets.open("alsayed-install-v4.2.3-arm64.sh").use { source ->
                    file.outputStream().use { destination ->
                        val buffer = ByteArray(16384)
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            digest.update(buffer, 0, count)
                            destination.write(buffer, 0, count)
                        }
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (actual == installerSha256) {
                    handler.post {
                        busy = false
                        val path = file.absolutePath
                        runRoot(
                            "F='" + path + "'; " +
                            "[ ! -e '$base/active' ] && [ ! -e '$base/transition' ] || { echo 'Disconnect first'; exit 2; }; " +
                            "sh -n \"\$F\" && ALSAYED_NO_BROWSER=1 sh \"\$F\"",
                            "Install core",
                            900,
                            after = { refreshStatus() }
                        )
                    }
                    "Verified"
                } else {
                    file.delete()
                    "Bundled installer checksum mismatch. Installation blocked."
                }
            } catch (e: Exception) {
                "Installer preparation failed: " + (e.message ?: "unknown error")
            }
            handler.post {
                if (result != "Verified") {
                    busy = false
                    output.text = result
                    AlertDialog.Builder(this).setTitle("Setup error")
                        .setMessage(result).setPositiveButton("OK", null).show()
                }
            }
        }
    }

    private fun chooseInstaller() {
        if (busy) return
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, installerRequest)
    }

    @Deprecated("Compatibility with old activity APIs")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != installerRequest || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        busy = true
        output.text = "Verifying installer..."
        thread {
            val result = try {
                val file = java.io.File(filesDir, "alsayed-installer-verified.sh")
                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                contentResolver.openInputStream(uri).use { source ->
                    requireNotNull(source) { "Cannot open selected file" }
                    file.outputStream().use { destination ->
                        val buffer = ByteArray(16384)
                        while (true) {
                            val read = source.read(buffer)
                            if (read < 0) break
                            size += read
                            require(size <= 300000L) { "Installer too large" }
                            digest.update(buffer, 0, read)
                            destination.write(buffer, 0, read)
                        }
                    }
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                if (hash != installerSha256) {
                    file.delete()
                    "Rejected: installer checksum mismatch. Select ALSAYED Final ARM64 v7 (Google DNS)."
                } else {
                    val path = file.absolutePath
                    handler.post {
                        busy = false
                        confirm("Install verified ALSAYED core?", "Installer SHA256 verified. Root required. Stop proxy before installation. External binaries may download from GitHub.") {
                            runRoot(
                                "F='" + path + "'; " +
                                "[ ! -e '$base/active' ] && [ ! -e '$base/transition' ] || { echo 'Disconnect first'; exit 2; }; " +
                                "sh -n \"\$F\" && ALSAYED_NO_BROWSER=1 sh \"\$F\"",
                                "Install core",
                                900,
                                after = { refreshStatus() }
                            )
                        }
                    }
                    "Verified"
                }
            } catch (e: Exception) {
                "Cannot read installer: " + (e.message ?: "unknown error")
            }
            handler.post {
                if (result != "Verified") {
                    busy = false
                    output.text = result
                    AlertDialog.Builder(this).setTitle("Installer verification")
                        .setMessage(result).setPositiveButton("OK", null).show()
                }
            }
        }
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
        addSection("App Routing", "Change which apps use the proxy without Chrome.")
        addButton("Manage App Routing") {
            startActivity(Intent(this, RoutingActivity::class.java))
        }
        addButton("Read current routing") {
            runRoot(
                "B='$base'; echo 'MODE:'; cat \"\$B/app-mode\" 2>/dev/null || echo all; " +
                "echo 'EXCLUDED:'; wc -l < \"\$B/apps-exclude\" 2>/dev/null || echo 0; " +
                "echo 'ONLY:'; wc -l < \"\$B/apps-only\" 2>/dev/null || echo 0",
                "App Routing"
            )
        }
        body.addView(label("All Apps, Exclude Selected and Selected Only are supported. Shared Android UIDs cannot be isolated separately.", 13f, muted))
    }

    private fun profiles() {
        addSection("SOCKS5 Profiles", "Manage saved proxies securely from the native app.")
        addButton("Open profile manager") {
            startActivity(Intent(this, ProfileActivity::class.java))
        }
        body.addView(label("Save, connect and delete profiles without Chrome or aShell. Credentials are kept in the root-only core directory.", 13f, muted))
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
