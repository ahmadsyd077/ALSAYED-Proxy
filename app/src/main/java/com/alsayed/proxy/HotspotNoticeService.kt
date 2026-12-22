package com.alsayed.proxy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/** Read-only monitor. Its lifecycle never starts or stops a route. */
class HotspotNoticeService : Service() {
    companion object {
        const val OPEN = "com.alsayed.proxy.OPEN_HOTSPOT"
        private const val ID = 35
        private const val CHANNEL = "hotspot-routing"
        private var instance: HotspotNoticeService? = null

        private fun enabled(c: Context): Boolean {
            val manager = c.getSystemService(NotificationManager::class.java) ?: return false
            return ReconnectService.wantsDetails(c) && manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        fun dismiss(c: Context) {
            c.stopService(Intent(c, HotspotNoticeService::class.java))
        }

        fun sync(c: Context, lines: List<String>) {
            if ("HS_OFF" in lines || !enabled(c)) {
                if (instance != null) dismiss(c)
                return
            }
            if (lines.none { it == "HS_ON" || it == "HS_CHANGED" || it == "HS_REPAIR" }) return
            val summary = summary(lines)
            val service = instance
            if (service != null) service.update(summary)
            else runCatching {
                c.startForegroundService(Intent(c, HotspotNoticeService::class.java)
                    .putExtra("status", summary.first).putExtra("devices", summary.second))
            }
        }

        private fun summary(lines: List<String>): Pair<Int, Int> {
            val state = when {
                "HS_CHANGED" in lines || "HS_REPAIR" in lines -> R.string.dashboard_status_warn
                "HS_ON" !in lines -> R.string.dashboard_status_fail
                "DOWN vpn" in lines -> R.string.hs_notice_blocked
                lines.any { it.startsWith("DOWN ") } -> R.string.dashboard_status_warn
                else -> R.string.dashboard_status_on
            }
            return state to deviceCount(lines)
        }

        internal fun deviceCount(lines: List<String>): Int {
            if ("HS_END" !in lines || "HS_V1" !in lines || "HS_CLIENTS_UNAVAILABLE" in lines) return -1
            val reported = lines.firstOrNull { it.startsWith("HS_TOTAL ") }
                ?.substringAfter(' ')?.toIntOrNull()?.takeIf { it >= 0 }
            return reported ?: lines.asSequence().filter { it.startsWith("CLIENT ") }
                .map { it.substringAfter(' ').substringBefore(' ') }.distinct().count()
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val core by lazy { CoreClient(this) }
    private var current: Pair<Int, Int>? = null
    private var revision = 0
    private val poll = Runnable { refresh() }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java) ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.hs_notice_title),
            NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val initial = (intent?.getIntExtra("status", R.string.hs_loading) ?: R.string.hs_loading) to
            (intent?.getIntExtra("devices", -1) ?: -1)
        try {
            startForeground(ID, buildNotice(initial))
        } catch (_: RuntimeException) {
            stopSelf()
            return START_NOT_STICKY
        }
        instance = this
        current = initial
        if (!enabled(this)) { stopSelf(); return START_NOT_STICKY }
        if (intent == null) refresh() else update(initial)
        return START_STICKY
    }

    private fun buildNotice(value: Pair<Int, Int>): Notification {
        val open = PendingIntent.getActivity(this, ID, Intent(this, StudioActivity::class.java)
            .setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val status = getString(value.first)
        val line = if (value.second < 0) status else status + "  •  " + getString(R.string.hs_notice_count, value.second)
        fun base() = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notice_shield)
            .setColor(0xFF10B981.toInt()).setContentTitle(getString(R.string.hs_notice_title))
            .setContentText(status).setOnlyAlertOnce(true).setOngoing(true).setShowWhen(false)
            .setContentIntent(open).setCategory(Notification.CATEGORY_SERVICE)
        return base().setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(base().build())
            .setContentText(line).setStyle(Notification.BigTextStyle().bigText(line))
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_view,
                getString(R.string.hs_manage), open).build()).build()
    }

    private fun update(value: Pair<Int, Int>) {
        revision++
        if (current != value) {
            runCatching { getSystemService(NotificationManager::class.java)?.notify(ID, buildNotice(value)) }
            current = value
        }
        // Dashboard reads reset this timer. Never launch probes or duplicate its polling loop.
        handler.removeCallbacks(poll)
        handler.postDelayed(poll, 30_000L)
    }

    private fun refresh() {
        if (!enabled(this)) { stopSelf(); return }
        val ticket = ++revision
        core.tether("read") { result ->
            if (instance !== this || ticket != revision) return@tether
            val lines = result.output.lines().takeIf { result.ok && "HS_END" in it } ?: emptyList()
            if ("HS_OFF" in lines) stopSelf() else update(summary(lines))
        }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacks(poll)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
