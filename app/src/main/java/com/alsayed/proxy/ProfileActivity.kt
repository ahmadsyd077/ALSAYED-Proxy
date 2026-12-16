package com.alsayed.proxy

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ProfileActivity : Activity() {
    private val base = "/data/adb/alsayed-proxy"
    private val handler = Handler(Looper.getMainLooper())
    private val bg = Color.rgb(9, 17, 30)
    private val panel = Color.rgb(19, 33, 53)
    private val fg = Color.rgb(235, 243, 253)
    private val faded = Color.rgb(163, 177, 197)
    private val blue = Color.rgb(67, 184, 249)
    private val green = Color.rgb(71, 217, 155)
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private var working = false
    private data class Entry(val id: String, val name: String, val endpoint: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            fitsSystemWindows = true
        }
        setContentView(root)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(21), dp(20), dp(21), dp(12))
        }
        header.addView(text("SOCKS5 PROFILES", 23f, blue, true))
        header.addView(text("Private • root-managed • IPv4", 12f, faded))
        root.addView(header)
        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(26))
        }
        scroll.addView(content)
        root.addView(scroll)
        addButton("＋ Add SOCKS5 profile") { editProfile() }
        addButton("↻ Refresh profiles") { loadProfiles() }
        loadProfiles()
    }

    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()

    private fun shape(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(15).toFloat()
    }

    private fun text(message: String, size: Float = 15f, color: Int = fg, bold: Boolean = false) =
        TextView(this).apply {
            this.text = message
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(dp(3), dp(5), dp(3), dp(5))
        }

    private fun button(title: String, click: () -> Unit): Button =
        Button(this).apply {
            text = title
            textSize = 13f
            isAllCaps = false
            setTextColor(fg)
            background = shape(panel)
            setOnClickListener { if (!working) click() }
        }

    private fun addButton(title: String, click: () -> Unit) {
        content.addView(button(title, click), LinearLayout.LayoutParams(-1, dp(51)).apply {
            topMargin = dp(8)
        })
    }

    private fun bridgePath(): String {
        val file = File(filesDir, "profile-bridge.sh")
        assets.open("profile-bridge.sh").use { source ->
            file.outputStream().use { source.copyTo(it) }
        }
        return file.absolutePath
    }

    private fun rootCall(command: String, payload: String? = null, maxSeconds: Long = 120, callback: (Boolean, String) -> Unit) {
        if (working) return
        working = true
        thread {
            val result: Pair<Boolean, String> = try {
                val proc = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
                proc.outputStream.use { stdin ->
                    if (payload != null) stdin.write(payload.toByteArray(Charsets.UTF_8))
                    stdin.flush()
                }
                val output = StringBuilder()
                val reader = thread {
                    proc.inputStream.bufferedReader().useLines { lines ->
                        for (line in lines) {
                            synchronized(output) {
                                if (output.length < 7000) output.append(line.take(300)).append('\n')
                            }
                        }
                    }
                }
                val ok = proc.waitFor(maxSeconds, TimeUnit.SECONDS)
                if (!ok) proc.destroyForcibly()
                reader.join(1500)
                Pair(ok && proc.exitValue() == 0, synchronized(output) { output.toString().take(7000) })
            } catch (ex: Exception) {
                Pair(false, ex.message ?: "Root command failed")
            }
            handler.post {
                working = false
                callback(result.first, result.second)
            }
        }
    }

    private fun runBridge(action: String, payload: String? = null, callback: (Boolean, String) -> Unit) {
        val path = try { bridgePath() } catch (e: Exception) {
            popup("Profile manager", e.message ?: "Unable to load profile bridge")
            return
        }
        val command = "sh '" + path + "' " + action
        rootCall(command, payload, if (action.startsWith("connect ")) 140 else 45, callback)
    }

    private fun popup(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message.take(7000))
            .setPositiveButton("OK", null).show()
    }

    private fun loadProfiles() {
        runBridge("list") { ok, response ->
            if (!ok) { popup("Cannot read profiles", response); return@runBridge }
            val entries = response.lineSequence().mapNotNull { line ->
                val pieces = line.split('|')
                if (pieces.size == 3 && pieces[0].matches(Regex("[0-9a-f]{24}"))) {
                    Entry(pieces[0], pieces[1], pieces[2])
                } else null
            }.toList()
            showProfiles(entries)
        }
    }

    private fun showProfiles(entries: List<Entry>) {
        val remove = content.childCount - 2
        if (remove > 0) content.removeViews(2, remove)
        if (entries.isEmpty()) {
            content.addView(text("No profiles saved yet. Add your SOCKS5 server above.", 14f, faded))
        }
        entries.forEach { entry ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = shape(panel)
                setPadding(dp(15), dp(13), dp(15), dp(13))
            }
            card.addView(text(entry.name, 18f, fg, true))
            card.addView(text(entry.endpoint, 12f, faded))
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val connect = button("Connect") {
                AlertDialog.Builder(this).setTitle("Use " + entry.name + "?")
                    .setMessage("The proxy core will test and apply this profile, changing network routing.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Connect") { _, _ ->
                        runBridge("connect " + entry.id) { ok, response ->
                            popup(if (ok) "Profile connected" else "Connection failed",
                                if (ok) "The core reported success. Verify your public IP and routing." else response)
                        }
                    }.show()
            }
            connect.setTextColor(green)
            val delete = button("Delete") {
                AlertDialog.Builder(this).setTitle("Delete " + entry.name + "?")
                    .setMessage("The saved profile will be removed. A running connection is not automatically stopped.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete") { _, _ ->
                        runBridge("delete " + entry.id) { ok, response ->
                            if (ok) loadProfiles() else popup("Delete failed", response)
                        }
                    }.show()
            }
            actions.addView(connect, LinearLayout.LayoutParams(0, dp(47), 1f).apply { rightMargin = dp(5) })
            actions.addView(delete, LinearLayout.LayoutParams(0, dp(47), 1f).apply { leftMargin = dp(5) })
            card.addView(actions)
            content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
    }

    private fun field(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText =
        EditText(this).apply {
            this.hint = hint
            this.inputType = inputType
            setSingleLine(true)
            setTextColor(fg)
            setHintTextColor(faded)
            textSize = 15f
            setPadding(dp(13), dp(12), dp(13), dp(12))
        }

    private fun editProfile() {
        val host = field("Server IPv4 (e.g. 203.0.113.10)")
        val port = field("Port", InputType.TYPE_CLASS_NUMBER)
        val name = field("Profile name (English letters)")
        val user = field("Username (optional)")
        val pass = field("Password (optional)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(6), dp(20), dp(6))
            addView(name)
            addView(host)
            addView(port)
            addView(user)
            addView(pass)
        }
        val scroller = ScrollView(this).apply { addView(layout) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("New SOCKS5 profile")
            .setView(scroller)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = name.text.toString().trim()
                val h = host.text.toString().trim()
                val p = port.text.toString().trim()
                val u = user.text.toString()
                val pw = pass.text.toString()
                val parsedPort = p.toIntOrNull()
                val validIp = h.split('.').let { arr ->
                    arr.size == 4 && arr.all { part ->
                        part.matches(Regex("[0-9]{1,3}")) && (part.toIntOrNull() ?: 256) <= 255
                    }
                }
                val validName = n.matches(Regex("[a-zA-Z0-9._ -]{1,64}"))
                val validAuth = (u.isEmpty() && pw.isEmpty()) ||
                    (u.isNotEmpty() && pw.isNotEmpty() && (u + pw).matches(Regex("[a-zA-Z0-9._@%+=:/-]+")))
                if (!validIp || parsedPort == null || parsedPort !in 1..65535 || !validName || !validAuth) {
                    popup("Invalid data", "Use an IPv4 address, a port from 1 to 65535, an English profile name, and valid SOCKS5 credentials.")
                    return@setOnClickListener
                }
                val raw = if (u.isEmpty()) h + ":" + p else h + ":" + p + ":" + u + ":" + pw
                runBridge("save", n + "\n" + raw + "\n") { ok, response ->
                    if (ok && response.contains("PROFILE_SAVED")) {
                        dialog.dismiss()
                        loadProfiles()
                    } else popup("Could not save profile", response)
                }
            }
        }
        dialog.show()
    }
}
