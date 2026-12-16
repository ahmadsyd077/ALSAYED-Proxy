package com.alsayed.proxy

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class RoutingActivity : Activity() {
    private val base = "/data/adb/alsayed-proxy"
    private val bg = Design.background
    private val panel = Design.panel
    private val white = Design.text
    private val subdued = Design.secondary
    private val highlight = Design.blue
    private data class AppItem(val user: String, val pkg: String, val title: String)
    private var apps = emptyList<AppItem>()
    private val exclude = mutableSetOf<String>()
    private val only = mutableSetOf<String>()
    private var mode = "all"
    private var busy = false
    private lateinit var page: LinearLayout
    private lateinit var modeChoice: RadioGroup
    private lateinit var query: EditText
    private lateinit var rows: LinearLayout
    private lateinit var counter: TextView

    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()

    private fun background(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    private fun text(value: String, size: Float = 14f, color: Int = white, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }

    private fun button(title: String, click: () -> Unit) =
        Design.action(this, title, when {
            title.contains("Save", true) -> "check"
            title.contains("Refresh", true) -> "refresh"
            else -> "apps"
        }) { if (!busy) click() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply { setBackgroundColor(bg); fitsSystemWindows = true }
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(17), dp(24), dp(17), dp(35))
        }
        scroll.addView(page)
        setContentView(scroll)

        page.addView(Design.title(this, "App routing", "Control how your applications use the proxy"))
        
        val modes = listOf(
            "All apps" to "all",
            "Exclude selected" to "exclude",
            "Selected only" to "only"
        )
        modeChoice = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        modes.forEachIndexed { i, p ->
            val radio = RadioButton(this).apply {
                id = 101 + i
                text = p.first
                setTextColor(white)
                buttonTintList = android.content.res.ColorStateList.valueOf(highlight)
                setPadding(dp(7), dp(11), dp(7), dp(11))
            }
            modeChoice.addView(radio)
        }
        modeChoice.background = Design.shape(this, panel, 20)
        modeChoice.setPadding(dp(14), dp(10), dp(14), dp(10))
        page.addView(modeChoice, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        query = EditText(this).apply {
            hint = "Search app or package..."
            setSingleLine(true)
            setTextColor(white)
            setHintTextColor(subdued)
        }
        query.background = Design.shape(this, Design.raised, 16)
        query.setPadding(dp(17), dp(13), dp(17), dp(13))
        page.addView(query, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(12) })
        counter = text("Reading applications...", 12f, subdued)
        page.addView(counter)
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(rows)
        val save = button("Save and apply routing") {
            AlertDialog.Builder(this)
                .setTitle("Apply routing changes?")
                .setMessage("Saving while connected can briefly disconnect and reconnect the proxy. This affects the phone's network rules.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply") { _, _ -> saveMode() }
                .show()
        }
        page.addView(save, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(16) })
        page.addView(button("Refresh app inventory") { load() },
            LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(8) })
        page.addView(text("Root and shared system UIDs are managed by the core, not independently switchable here. DNS and IPv6 protection require independent testing.", 12f, subdued))

        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { showApps() }
            override fun afterTextChanged(s: Editable?) {}
        })
        modeChoice.setOnCheckedChangeListener { _, chosen ->
            mode = when (chosen) {
                102 -> "exclude"
                103 -> "only"
                else -> "all"
            }
            showApps()
        }
        load()
    }

    private fun key(app: AppItem) = app.user + "|" + app.pkg
    private fun selected(): MutableSet<String> = if (mode == "exclude") exclude else only

    private fun showApps() {
        if (!::rows.isInitialized) return
        rows.removeAllViews()
        if (mode == "all") {
            counter.text = "All eligible apps will use the proxy."
            return
        }
        val term = query.text?.toString()?.trim()?.lowercase() ?: ""
        val filtered = apps.filter {
            term.isEmpty() || it.pkg.lowercase().contains(term) || it.title.lowercase().contains(term)
        }
        counter.text = "Selected: " + selected().size + " • showing " + minOf(filtered.size, 150) + " / " + filtered.size
        filtered.take(150).forEach { app ->
            val line = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(7), dp(7), dp(7), dp(7))
            }
            try {
                val icon = ImageView(this)
                icon.setImageDrawable(packageManager.getApplicationIcon(app.pkg))
                line.addView(icon, LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(10) })
            } catch (_: Exception) {}
            val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            names.addView(text(app.title, 14f, white, true))
            names.addView(text("User " + app.user + " • " + app.pkg, 11f, subdued))
            line.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
            val toggle = CheckBox(this).apply {
                buttonTintList = android.content.res.ColorStateList.valueOf(highlight)
                isChecked = key(app) in selected()
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected().add(key(app)) else selected().remove(key(app))
                    counter.text = "Selected: " + selected().size + " • showing " + minOf(filtered.size, 150) + " / " + filtered.size
                }
            }
            line.addView(toggle)
            line.background = Design.ripple(this, Design.raised, 16)
            line.setOnClickListener { toggle.isChecked = !toggle.isChecked }
            rows.addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        }
    }

    private fun exec(command: String, input: String? = null, done: (Boolean, String) -> Unit) {
        if (busy) return
        busy = true
        thread {
            val result = try {
                val p = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
                p.outputStream.use { stream ->
                    input?.let { stream.write(it.toByteArray(Charsets.UTF_8)) }
                    stream.flush()
                }
                val out = StringBuilder()
                val reader = thread {
                    p.inputStream.bufferedReader().useLines { lines ->
                        for (l in lines) if (out.length < 200000) out.append(l.take(600)).append('\n')
                    }
                }
                val finished = p.waitFor(160, TimeUnit.SECONDS)
                if (!finished) p.destroyForcibly()
                reader.join(1500)
                Pair(finished && p.exitValue() == 0, out.toString())
            } catch (e: Exception) { Pair(false, e.message ?: "Root command failed") }
            runOnUiThread { busy = false; done(result.first, result.second) }
        }
    }

    private fun load() {
        counter.text = "Loading installed apps..."
        val command = "B='$base'; " +
            "printf 'MODE|'; cat \"\$B/app-mode\" 2>/dev/null || echo all; " +
            "for t in exclude only; do " +
            "if [ -f \"\$B/apps-\$t\" ]; then sed \"s/^/SELECT|\$t|/\" \"\$B/apps-\$t\"; fi; done; " +
            "sh \"\$B/app-inventory.sh\" metadata"
        exec(command) { ok, out ->
            if (!ok) {
                counter.text = "Could not load apps"
                AlertDialog.Builder(this).setTitle("App inventory unavailable")
                    .setMessage(out.take(3500)).setPositiveButton("OK", null).show()
                return@exec
            }
            val fresh = mutableListOf<AppItem>()
            val currentExclude = mutableSetOf<String>()
            val currentOnly = mutableSetOf<String>()
            var currentMode = "all"
            out.lineSequence().forEach { line ->
                val p = line.split('|')
                if (p.size == 2 && p[0] == "MODE" && p[1] in listOf("all","exclude","only")) currentMode = p[1]
                if (p.size == 4 && p[0] == "SELECT") {
                    val id = p[2] + "|" + p[3]
                    if (p[1] == "exclude") currentExclude.add(id)
                    if (p[1] == "only") currentOnly.add(id)
                }
                if (p.size == 3 && p[0] == "APP" && p[1].matches(Regex("[0-9]+")) &&
                    p[2].matches(Regex("[a-zA-Z0-9_.]+"))) {
                    val title = try {
                        val app = packageManager.getApplicationInfo(p[2], 0)
                        packageManager.getApplicationLabel(app).toString()
                    } catch (_: Exception) { p[2].substringAfterLast('.') }
                    fresh.add(AppItem(p[1], p[2], title))
                }
            }
            exclude.clear(); exclude.addAll(currentExclude)
            only.clear(); only.addAll(currentOnly)
            apps = fresh.distinctBy { key(it) }.sortedBy { it.title.lowercase() }
            mode = currentMode
            modeChoice.check(when (mode) { "exclude" -> 102; "only" -> 103; else -> 101 })
            showApps()
        }
    }

    private fun saveMode() {
        val keys = if (mode == "all") emptyList() else selected().toList().sorted()
        val input = mode + "\n" + if (keys.isEmpty()) "" else keys.joinToString("\n", postfix = "\n")
        exec("sh '$base/tool.sh' app-save", input) { ok, result ->
            AlertDialog.Builder(this)
                .setTitle(if (ok) "Routing saved" else "Routing failed")
                .setMessage(if (ok) "The core reported that the routing preference was applied." else result.take(3500))
                .setPositiveButton("OK", null).show()
        }
    }
}
