package com.alsayed.proxy

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** Read-only baseline audit. Explicit probes are separate from passive collection. */
class NetworkAuditActivity : Activity() {
    private lateinit var report: TextView
    private lateinit var snapshot: Button
    private lateinit var probes: Button
    private lateinit var copy: Button
    private var running = false
    private var lastReport = ""
    private lateinit var guide: TextView
    private lateinit var measure: Button
    private lateinit var reset: Button
    private var first = ""
    private var second = ""
    private var foreground = false
    private var pending: CoreReply? = null
    private val groups = mapOf("store" to R.string.pc_store, "services" to R.string.pc_services,
        "downloads" to R.string.pc_downloads)

    override fun onResume() {
        super.onResume()
        foreground = true
        pending?.let { pending = null; comparisonResult(it) }
    }

    override fun onPause() {
        foreground = false
        super.onPause()
    }

    private fun openPlay() {
        if (!foreground || !running || isFinishing || isDestroyed) return
        guide.setText(R.string.pc_sampling)
        try {
            val intent = packageManager.getLaunchIntentForPackage("com.android.vending")
            if (intent != null) startActivity(intent) else guide.setText(R.string.pc_manual)
        } catch (_: android.content.ActivityNotFoundException) {
            guide.setText(R.string.pc_manual)
        } catch (_: SecurityException) {
            guide.setText(R.string.pc_manual)
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putString("first", first)
        out.putString("second", second)
        super.onSaveInstanceState(out)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = getString(R.string.audit_title)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(Design.dp(this@NetworkAuditActivity, 16), Design.dp(this@NetworkAuditActivity, 16), Design.dp(this@NetworkAuditActivity, 16), Design.dp(this@NetworkAuditActivity, 16))
        }
        root.addView(TextView(this).apply { text = getString(R.string.audit_title); textSize = 24f })
        first = state?.getString("first").orEmpty()
        second = state?.getString("second").orEmpty()
        guide = TextView(this).apply { textSize = 16f; setPadding(0,24,0,16) }
        measure = Button(this).apply { setText(R.string.pc_start); setOnClickListener { runAudit(false, true) } }
        reset = Button(this).apply {
            setText(R.string.pc_reset)
            setOnClickListener { first = ""; second = ""; showComparison() }
        }
        root.addView(guide)
        root.addView(measure)
        root.addView(reset)
        snapshot = Button(this).apply { setText(R.string.audit_snapshot); setOnClickListener { runAudit(false) } }
        probes = Button(this).apply { setText(R.string.audit_probes); setOnClickListener { runAudit(true) } }
        copy = Button(this).apply {
            setText(R.string.audit_copy)
            isEnabled = false
            setOnClickListener {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("AlSayed diagnostic report", lastReport))
                Toast.makeText(this@NetworkAuditActivity, R.string.audit_copied, Toast.LENGTH_SHORT).show()
            }
        }
        root.addView(copy)
        val advanced = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
            addView(TextView(context).apply { setText(R.string.audit_explanation) })
            addView(snapshot); addView(probes)
        }
        root.addView(Button(this).apply {
            setText(R.string.pc_advanced)
            setOnClickListener {
                advanced.visibility = if (advanced.visibility == android.view.View.GONE)
                    android.view.View.VISIBLE else android.view.View.GONE
                if (!running && advanced.visibility == android.view.View.GONE) showComparison()
            }
        })
        root.addView(advanced)
        report = TextView(this).apply { textSize = 12f; setTextIsSelectable(true); textDirection = android.view.View.TEXT_DIRECTION_LTR }
        root.addView(report)
        root.addView(Button(this).apply { setText(android.R.string.cancel); setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(root) })
        showComparison()
    }

    private fun String.metric(key: String) = lineSequence().firstOrNull { it.startsWith("$key=") }
        ?.substringAfter('=') ?: "—"

    private fun showComparison() {
        val complete = second.isNotEmpty()
        val partial = listOf(first, second).any { it.isNotEmpty() && it.metric("status") != "complete" }
        measure.visibility = if (complete) android.view.View.GONE else android.view.View.VISIBLE
        reset.visibility = if (first.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        report.text = ""
        lastReport = if (complete) "[Private DNS off]\n$first\n[dns.google]\n$second" else ""
        copy.isEnabled = complete
        guide.text = buildString {
            if (!complete) {
                appendLine(getString(if (first.isEmpty()) R.string.pc_off else R.string.pc_on))
                if (partial) appendLine(getString(R.string.pc_partial))
                append(getString(R.string.pc_hint))
            } else {
                appendLine(getString(if (partial) R.string.pc_partial else R.string.pc_done))
                appendLine(getString(R.string.pc_cols))
                fun outcome(sample: String) = getString(when (sample.metric("download")) {
                    "started" -> R.string.pc_yes
                    "stuck" -> R.string.pc_no
                    else -> R.string.pc_other
                })
                appendLine(outcome(first) + " → " + outcome(second))
                fun pair(key: String) = "\u2066" + first.metric(key) + " → " + second.metric(key) + "\u2069"
                appendLine(getString(R.string.pc_dns))
                appendLine(pair("dns_delta"))
                appendLine(getString(R.string.pc_dns_note))
                for ((key, label) in groups) {
                    appendLine(getString(label))
                    appendLine(pair(key))
                }
                append(getString(R.string.pc_legend))
            }
        }
    }

    private fun comparisonResult(result: CoreReply) {
        val expected = if (first.isEmpty()) "off" else "google"
        if (!result.ok || result.output.metric("dns_mode") != expected ||
            result.output.metric("status") !in listOf("complete", "partial")) {
            showComparison()
            guide.append("\n" + getString(R.string.pc_error))
            return
        }
        showComparison()
        android.app.AlertDialog.Builder(this).setTitle(R.string.pc_outcome)
            .setItems(arrayOf(getString(R.string.pc_yes), getString(R.string.pc_no), getString(R.string.pc_other))) { _, index ->
                val outcome = listOf("started", "stuck", "unknown")[index]
                val allowed = Regex("dns_mode=(off|google)|socket_tables=(complete|partial)|" +
                    "socket_source=(proc|ss|mixed|parser_error|unavailable)|uid_map=unavailable|" +
                    "resolver=(measured|changed|unavailable)|dns_delta=[0-9]+(/[0-9]+){4}|" +
                    "samples=[0-9]+|(store|services|downloads)=[0-9]+(/[0-9]+){2}")
                val data = result.output.lineSequence().map { it.trim() }
                    .filter { allowed.matches(it) }.joinToString("\n")
                val full = result.output.metric("status") == "complete" &&
                    data.metric("samples") == "16" && data.metric("socket_tables") == "complete" &&
                    data.metric("dns_delta") != "—" && groups.keys.all { data.metric(it) != "—" }
                val status = if (full) "complete" else "partial"
                val sample = "$data\nstatus=$status\ndownload=$outcome"
                if (first.isEmpty()) first = sample else second = sample
                showComparison()
            }.show()
    }

    private fun runAudit(active: Boolean, compare: Boolean = false) {
        if (running) return
        val file = try {
            File.createTempFile("p0-audit-", ".sh", cacheDir).apply {
                assets.open("p0-network-audit.sh").use { input ->
                    outputStream().use { output -> input.copyTo(output) }
                }
            }
        } catch (_: Exception) {
            report.setText(R.string.audit_unavailable)
            return
        }
        running = true; snapshot.isEnabled = false; probes.isEnabled = false; copy.isEnabled = false
        measure.isEnabled = false; reset.isEnabled = false
        if (compare) guide.setText(R.string.pc_wait)
        report.setText(R.string.audit_running)
        val expected = if (first.isEmpty()) "off" else "google"
        val mode = if (compare) "--compare $expected" else if (active) "--probe" else "--snapshot"
        CoreClient(this).execute("sh '" + file.absolutePath + "' " + mode, seconds = if (active) 280 else 120,
            onReady = if (compare) ::openPlay else null) { result ->
            file.delete()
            if (isFinishing || isDestroyed) return@execute
            if (compare) {
                finishReport("")
                if (foreground) comparisonResult(result) else pending = result
                return@execute
            }
            if (active) {
                // Resolve as this app, never as root. Do not report addresses.
                Thread {
                    val dns = try {
                        val answers = java.net.InetAddress.getAllByName("play.googleapis.com")
                        if (answers.any { it is java.net.Inet4Address }) "ipv4_available" else "no_ipv4"
                    } catch (_: java.net.UnknownHostException) {
                        "resolution_failed"
                    } catch (_: SecurityException) {
                        "permission_denied"
                    }
                    runOnUiThread {
                        finishReport("app_dns_play_googleapis=$dns\n" + result.output)
                    }
                }.start()
            } else finishReport(result.output)
        }
    }

    private fun finishReport(output: String) {
        if (isFinishing || isDestroyed) return
        measure.isEnabled = true; reset.isEnabled = true
        running = false; snapshot.isEnabled = true; probes.isEnabled = true
        lastReport = output
        report.text = lastReport.ifBlank { getString(R.string.audit_unavailable) }
        copy.isEnabled = lastReport.isNotBlank()
    }
}
