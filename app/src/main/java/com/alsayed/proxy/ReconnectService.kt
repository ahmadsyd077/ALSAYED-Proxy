package com.alsayed.proxy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alsayed.proxy.ReconnectPolicy.State
import java.io.File
import java.util.UUID

internal val State.label: Int get() = when (this) {
    State.OFF -> R.string.inactive
    State.CONNECTING -> R.string.rc_connecting
    State.CHECKING -> R.string.rc_checking
    State.ONLINE -> R.string.rc_online
    State.WAITING -> R.string.rc_waiting
    State.RETRYING -> R.string.rc_retrying
    State.FAILED -> R.string.rc_failed
    State.UNAVAILABLE -> R.string.rc_unavailable
}

class ReconnectService : Service() {
    companion object {
        private const val CHANNEL = "device-recovery"
        private const val ID = 34
        private const val ENABLED = "auto-reconnect"
        private const val PAUSED = "manual-stop"
        private fun prefs(c: Context) = c.getSharedPreferences("alsayed-ui", Context.MODE_PRIVATE)
        private fun permit(c: Context) = File(c.noBackupFilesDir, "recovery-session")
        private fun allowed(c: Context) = enabled(c) && !prefs(c).getBoolean(PAUSED, false)
        fun enabled(c: Context) = prefs(c).getBoolean(ENABLED, false)
        internal var state by mutableStateOf(State.OFF)
            private set
        private var instance: ReconnectService? = null
        private var connecting = false

        fun configure(c: Context, enabled: Boolean, active: Boolean) {
            prefs(c).edit().putBoolean(ENABLED, enabled).remove(PAUSED).apply()
            if (!enabled) stop(c) else if (active) observe(c)
        }

        fun manualStop(c: Context) {
            if (!enabled(c)) return
            prefs(c).edit().putBoolean(PAUSED, true).apply()
            stop(c)
        }

        private fun stop(c: Context) {
            connecting = false
            instance?.cancel()
            permit(c).delete()
            state = State.OFF
            c.stopService(Intent(c, ReconnectService::class.java))
        }

        // Start from a visible user action even if the actual connect takes a while.
        fun beforeConnect(c: Context) {
            if (!enabled(c)) return
            prefs(c).edit().remove(PAUSED).apply()
            connecting = true
            instance?.reset() ?: observe(c)
        }

        fun afterConnect() {
            connecting = false
            instance?.reset()
        }

        fun observe(c: Context) {
            if (!allowed(c) || instance != null) return
            try {
                c.startForegroundService(Intent(c, ReconnectService::class.java))
            } catch (_: RuntimeException) {
                state = State.UNAVAILABLE
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val policy = ReconnectPolicy()
    private val core by lazy { CoreClient(applicationContext) }
    private val script by lazy { assets.open("reconnect.sh").bufferedReader().use { it.readText() } }
    private val network by lazy { getSystemService(ConnectivityManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java)!! }
    private var current: Network? = null
    private var subscribed = false
    private var token = ""
    private var running = false
    private var pending = false
    private val tick = Runnable { checkSession() }
    private val changes = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) {
            if (n != current) { current = n; reset() }
        }
        override fun onLost(n: Network) {
            if (n == current) { current = null; reset() }
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.rc_title),
            NotificationManager.IMPORTANCE_LOW))
        try {
            startForeground(ID, notification(if (connecting) State.CONNECTING else State.CHECKING))
        } catch (_: RuntimeException) {
            state = State.UNAVAILABLE
            stopSelf()
            return START_NOT_STICKY
        }
        if (!allowed(this)) { stopSelf(); return START_NOT_STICKY }
        instance = this
        current = network?.activeNetwork
        if (!subscribed) subscribed = try {
            network?.registerDefaultNetworkCallback(changes, handler) != null
        } catch (_: RuntimeException) { false }
        reset()
        return START_STICKY
    }

    private fun notification(value: State): Notification {
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, StudioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_alsayed)
            .setContentTitle(getString(R.string.rc_title)).setContentText(getString(value.label))
            .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true).build()
    }

    private fun publish(value: State) {
        if (state == value) return
        state = value
        if (notifications.areNotificationsEnabled()) {
            try { notifications.notify(ID, notification(value)) }
            catch (_: SecurityException) { /* Permission changed during the update. */ }
        }
    }

    private fun cancel() {
        handler.removeCallbacks(tick)
        pending = false
        token = ""
        permit(this).delete()
    }

    private fun reset() {
        if (instance !== this || !allowed(this)) return
        cancel()
        if (connecting) { publish(State.CONNECTING); return }
        token = UUID.randomUUID().toString()
        try {
            permit(this).writeText(token)
        } catch (_: java.io.IOException) {
            publish(State.UNAVAILABLE)
            stopSelf()
            return
        }
        policy.reset(current != null)
        publish(policy.state())
        handler.postDelayed(tick, 400)
    }

    private fun checkSession() {
        if (!allowed(this) || token.isEmpty() || connecting) return
        if (running) { pending = true; return }
        if (!subscribed && current != network?.activeNetwork) {
            current = network?.activeNetwork
            reset()
            return
        }
        val mode = policy.mode() ?: return
        running = true
        val request = token
        val command = "sh -s -- $mode '${permit(this).absolutePath}' $request"
        core.execute(command, stdin = script, seconds = 35) { reply ->
            running = false
            if (instance !== this || !allowed(this) || token.isEmpty()) return@execute
            if (request != token) {
                if (pending) { pending = false; checkSession() }
                return@execute
            }
            val outcome = if (reply.ok) reply.output.lineSequence()
                .singleOrNull { it.startsWith("RECOVERY=") }?.substringAfter('=') else null
            val delay = policy.accept(outcome ?: "RETRY", Math.random())
            if (delay < 0) {
                state = State.OFF
                cancel()
                stopSelf()
            } else {
                publish(policy.state())
                handler.postDelayed(tick, delay)
            }
        }
    }

    override fun onDestroy() {
        if (instance === this) {
            cancel()
            instance = null
            if (state != State.UNAVAILABLE) state = State.OFF
        }
        if (subscribed) network?.unregisterNetworkCallback(changes)
        super.onDestroy()
    }
}
