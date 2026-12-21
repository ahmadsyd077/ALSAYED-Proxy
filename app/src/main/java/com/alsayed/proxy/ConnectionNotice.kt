package com.alsayed.proxy

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import com.alsayed.proxy.ReconnectPolicy.State

/** Only validated display fields may enter the notification or its intents. */
internal data class ConnectionNotice(
    val state: State,
    val detailed: Boolean,
    val session: String?,
    val stoppable: Boolean,
    val sample: ExitSample?
) {
    fun build(c: Context, channel: String): Notification {
        val open = PendingIntent.getActivity(c, 0, Intent(c, StudioActivity::class.java)
            .setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val name = c.getString(if (detailed) R.string.notice_app else R.string.rc_title)
        val status = c.getString(state.label)
        fun base() = Notification.Builder(c, channel)
            .setSmallIcon(R.drawable.ic_notice_shield).setColor(0xFF10B981.toInt()).setContentTitle(name).setContentText(status)
            .setOnlyAlertOnce(true).setOngoing(true).setShowWhen(false).setContentIntent(open)
        val builder = base().setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(base().build())
        if (!detailed) return builder.build()

        val data = sample?.takeIf { state == State.ONLINE && session != null && it.sessionKey == session }
        if (state == State.ONLINE && session != null) {
            val ticks = session.substringAfter(':').toLongOrNull()
            val hz = Os.sysconf(OsConstants._SC_CLK_TCK)
            if (ticks != null && ticks in 1..(Long.MAX_VALUE / 1000) && hz > 0) {
                val age = SystemClock.elapsedRealtime() - ticks * 1000 / hz
                if (age >= 0) builder.setWhen(System.currentTimeMillis() - age)
                    .setShowWhen(true).setUsesChronometer(true)
            }
        }
        if (data != null) {
            val location = data.location(c.resources.configuration.locales[0])
                ?: c.getString(R.string.location_unavailable)
            val timing = data.tcpMs?.let { "\u2066TCP $it ms · HTTPS ${data.latencyMs} ms\u2069" }
                ?: c.getString(R.string.latency_value, data.latencyMs)
            val ip = "\u2066${data.exitIp}\u2069"
            val title = listOfNotNull(data.profileName, location).joinToString(" · ")
            builder.setContentTitle("$name · $status").setContentText("$title · $ip")
                .setStyle(Notification.BigTextStyle().bigText("$title\n$ip · $timing"))
        }
        if (session != null && stoppable) {
            val stop = PendingIntent.getService(c, 1, Intent(c, ReconnectService::class.java)
                .setAction(STOP).putExtra(SESSION, session),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
            val action = Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
                c.getString(R.string.disconnect), stop)
            if (Build.VERSION.SDK_INT >= 31) action.setAuthenticationRequired(true)
            builder.addAction(action.build())
        }
        builder.addAction(Notification.Action.Builder(android.R.drawable.ic_menu_view,
            c.getString(R.string.notice_open), open).build())
        return builder.build()
    }

    companion object {
        const val OPEN = "com.alsayed.proxy.OPEN_HOME"
        const val STOP = "com.alsayed.proxy.DISCONNECT_DEVICE"
        const val SESSION = "session"
    }
}
