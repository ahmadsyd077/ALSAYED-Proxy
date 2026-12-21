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
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        title = getString(R.string.audit_title)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(Design.dp(this@NetworkAuditActivity, 16), Design.dp(this@NetworkAuditActivity, 16), Design.dp(this@NetworkAuditActivity, 16), Design.dp(this@NetworkAuditActivity, 16))
        }
        root.addView(TextView(this).apply { text = getString(R.string.audit_title); textSize = 24f })
        root.addView(TextView(this).apply { text = getString(R.string.audit_explanation); textSize = 14f })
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
        root.addView(snapshot); root.addView(probes); root.addView(copy)
        report = TextView(this).apply { textSize = 12f; setTextIsSelectable(true); textDirection = android.view.View.TEXT_DIRECTION_LTR }
        root.addView(ScrollView(this).apply { addView(report) }, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(Button(this).apply { setText(android.R.string.cancel); setOnClickListener { finish() } })
        setContentView(root)
    }
    private fun runAudit(active: Boolean) {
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
        report.setText(R.string.audit_running)
        val mode = if (active) "--probe" else "--snapshot"
        CoreClient(this).execute("sh '" + file.absolutePath + "' " + mode, seconds = if (active) 280 else 120) { result ->
            file.delete()
            if (isFinishing || isDestroyed) return@execute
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
        running = false; snapshot.isEnabled = true; probes.isEnabled = true
        lastReport = output
        report.text = lastReport.ifBlank { getString(R.string.audit_unavailable) }
        copy.isEnabled = lastReport.isNotBlank()
    }
}
