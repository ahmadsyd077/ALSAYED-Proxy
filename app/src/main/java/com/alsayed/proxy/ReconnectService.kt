package com.alsayed.proxy

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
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
        private const val DETAILS = "connection-details"
        fun wantsDetails(c: Context) = prefs(c).getBoolean(DETAILS, true)
        fun canNotify(c: Context): Boolean {
            val manager = c.getSystemService(NotificationManager::class.java) ?: return false
            return manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }
        private fun detailed(c: Context) = wantsDetails(c) && canNotify(c)
        fun directAllowed(c: Context) = prefs(c).getBoolean("direct-on-failure", false)
        fun setDirectAllowed(c: Context, enable: Boolean, active: Boolean) {
            prefs(c).edit().putBoolean("direct-on-failure", enable).apply()
            reconcile(c, active)
        }
        fun monitoring(c: Context) = enabled(c) || detailed(c) || directAllowed(c)
        private fun allowed(c: Context) = monitoring(c) && !prefs(c).getBoolean(PAUSED, false)
        internal var deviceStopped by mutableStateOf(0)
            private set
        private var preferredId = ""

        fun configureDetails(c: Context, show: Boolean, active: Boolean) {
            prefs(c).edit().putBoolean(DETAILS, show).apply()
            reconcile(c, active)
        }

        fun reconcile(c: Context, active: Boolean) {
            if (!allowed(c)) {
                if (instance != null) stop(c)
            } else if (instance != null) {
                instance?.reset()
            } else if (active) observe(c)
        }

        fun returnedFromPanel(c: Context, active: Boolean) {
            preferredId = ""
            if (!active) {
                if (instance != null && !connecting) stop(c)
            } else instance?.reset()
        }

        internal fun onHomeSample(sample: ExitSample) {
            val service = instance ?: return
            val current = service.notice ?: return
            if (!current.detailed || current.session == null || sample.sessionKey != current.session ||
                current.state != State.ONLINE || service.stopping) return
            service.publish(current.copy(sample = sample))
        }
        fun enabled(c: Context) = prefs(c).getBoolean(ENABLED, false)
        internal var state by mutableStateOf(State.OFF)
            private set
        private var instance: ReconnectService? = null
        private var connecting = false

        fun configure(c: Context, enabled: Boolean, active: Boolean) {
            prefs(c).edit().putBoolean(ENABLED, enabled).remove(PAUSED).apply()
            reconcile(c, active)
        }

        fun manualStop(c: Context) {
            if (!monitoring(c) && instance == null) return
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
            prefs(c).edit().remove(PAUSED).apply()
            if (!monitoring(c)) return
            connecting = true
            instance?.reset() ?: observe(c)
        }

        fun afterConnect(id: String = "") {
            preferredId = id.takeIf { it.matches(Regex("[a-f0-9]{24}")) }.orEmpty()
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
    private val validation = ReconnectPolicy.ValidationWatch()
    private val core by lazy { CoreClient(applicationContext) }
    private val script by lazy { assets.open("reconnect.sh").bufferedReader().use { it.readText() } }
    private val network by lazy { getSystemService(ConnectivityManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java)!! }
    private var current: Network? = null
    private var subscribed = false
    private var token = ""
    private var notice: ConnectionNotice? = null
    private var stopping = false
    private var running = false
    private var pending = false
    private val tick = Runnable { checkSession() }
    private val changes = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) {
            if (n != current) {
                current = n
                validation.clear()
                reset()
            }
        }
        override fun onLost(n: Network) {
            if (n == current) {
                current = null
                validation.clear()
                reset()
            }
        }
        override fun onCapabilitiesChanged(n: Network, capabilities: NetworkCapabilities) {
            // Internet validation can change without a new Network handle.
            // Revoke an old probe permit and recheck, but never require
            // Android validation for proxy traffic or restart a live engine.
            if (n == current && validation.changed(
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))) {
                reset()
            }
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ConnectionNotice.STOP) {
            if (instance !== this) { stopSelf(startId); return START_NOT_STICKY }
            disconnect(intent.getStringExtra(ConnectionNotice.SESSION))
            return START_STICKY
        }
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.notice_title),
            NotificationManager.IMPORTANCE_LOW))
        try {
            val start = if (connecting) State.CONNECTING else State.CHECKING
            startForeground(ID, ConnectionNotice(start, detailed(this), null, false, null).build(this, CHANNEL))
        } catch (_: RuntimeException) {
            state = State.UNAVAILABLE
            stopSelf()
            return START_NOT_STICKY
        }
        if (!allowed(this)) { stopSelf(); return START_NOT_STICKY }
        instance = this
        current = network?.activeNetwork
        validation.clear()
        // Initial snapshot is a baseline, not an extra probe.
        current?.let { n ->
            network?.getNetworkCapabilities(n)?.let { caps ->
                validation.changed(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
            }
        }
        if (!subscribed) subscribed = try {
            network?.registerDefaultNetworkCallback(changes, handler) != null
        } catch (_: RuntimeException) { false }
        reset()
        return START_STICKY
    }

    private fun publish(value: State) = publish(ConnectionNotice(value, detailed(this), null, false, null))

    private fun publish(next: ConnectionNotice) {
        val previous = notice
        if (previous != null && previous.copy(sample = previous.sample?.copy(
                measuredAt = next.sample?.measuredAt ?: 0L)) == next) return
        notice = next
        state = next.state
        if (notifications.areNotificationsEnabled()) {
            try { notifications.notify(ID, next.build(this, CHANNEL)) }
            catch (_: SecurityException) { /* Permission changed during the update. */ }
        }
    }

    private fun disconnect(key: String?) {
        val displayed = notice ?: return
        if (key == null || displayed.session != key || !displayed.stoppable || !detailed(this) ||
            !allowed(this) || stopping || connecting || token.isEmpty()) return
        stopping = true
        handler.removeCallbacks(tick)
        val request = token
        publish(State.CHECKING)
        core.execute("sh -s -- disconnect '${permit(this).absolutePath}' $request $key",
            stdin = script, seconds = 35) { reply ->
            stopping = false
            if (instance !== this || token != request) return@execute
            if (reply.ok && "RECOVERY=STOPPED" in reply.output.lines()) {
                manualStop(this)
                deviceStopped++
            } else {
                android.widget.Toast.makeText(this, R.string.notice_stop_blocked,
                    android.widget.Toast.LENGTH_SHORT).show()
                reset()
            }
        }
    }

    private fun cancel() {
        handler.removeCallbacks(tick)
        pending = false
        token = ""
        permit(this).delete()
    }

    private fun reset() {
        if (instance !== this || !allowed(this) || stopping) return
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
        if (!allowed(this)) { cancel(); stopSelf(); return }
        if (token.isEmpty() || connecting || stopping) return
        if (running) { pending = true; return }
        if (!subscribed && current != network?.activeNetwork) {
            current = network?.activeNetwork
            validation.clear()
            reset()
            return
        }
        val auto = enabled(this)
        val mode = policy.mode(auto) ?: return
        val details = detailed(this)
        val extra = if (details && mode != "offline") {
            try { " '${core.bridgePath()}' '$preferredId'" } catch (_: Exception) { "" }
        } else ""
        running = true
        val request = token
        val activeNetwork = current
        val eligible = directAllowed(this) && subscribed && activeNetwork != null &&
            activeNetwork == network?.activeNetwork && network?.getNetworkCapabilities(activeNetwork)
                ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val args = if (eligible) extra.ifEmpty { " '' ''" } + " " + policy.fallbackArgument() else extra
        val command = "sh -s -- $mode '${permit(this).absolutePath}' $request$args"
        core.execute(command, stdin = script, seconds = if (details && eligible) 75 else if (details) 55 else 35) { reply ->
            running = false
            if (instance !== this || token.isEmpty() || stopping) return@execute
            if (!allowed(this)) { cancel(); stopSelf(); return@execute }
            if (request != token) {
                if (pending) { pending = false; checkSession() }
                return@execute
            }
            val outcome = if (reply.ok) reply.output.lineSequence()
                .singleOrNull { it.startsWith("RECOVERY=") }?.substringAfter('=') else null
            if (outcome == "DIRECT") {
                manualStop(this)
                deviceStopped++
                android.widget.Toast.makeText(this, R.string.ks_switched, android.widget.Toast.LENGTH_LONG).show()
                return@execute
            }
            val failure = if (eligible && (outcome == "DEAD" || outcome == "RETRY"))
                Regex("(?m)^FAILED_SESSION=([0-9]{1,10}:[0-9]{1,18})$")
                    .find(reply.output)?.groupValues?.get(1) else null
            policy.recordFailure(failure)
            val normalDelay = policy.accept(outcome ?: "RETRY", Math.random(), auto)
            val delay = if (failure != null) 10_000L else normalDelay
            if (delay < 0) {
                if (outcome == "OFF") deviceStopped++
                state = State.OFF
                cancel()
                stopSelf()
            } else {
                val info = details && detailed(this) && reply.ok && outcome in listOf("OK", "RETRY")
                val key = if (info) Regex("(?m)^SESSION=([0-9]{1,10}:[0-9]{1,18})$")
                    .find(reply.output)?.groupValues?.get(1) else null
                val sample = if (key != null && outcome == "OK") ExitSample.parse(reply)
                    ?.takeIf { it.sessionKey == key } else null
                val canStop = key != null && "CAN_STOP=1" in reply.output.lines()
                publish(ConnectionNotice(policy.state(), details && detailed(this), key, canStop, sample))
                handler.postDelayed(tick, delay)
            }
        }
    }

    override fun onDestroy() {
        if (instance === this) {
            cancel()
            instance = null
            notice = null
            if (state != State.UNAVAILABLE) state = State.OFF
        }
        if (subscribed) network?.unregisterNetworkCallback(changes)
        super.onDestroy()
    }
}
