package com.alsayed.proxy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.concurrent.thread

/** Android owns the TUN. Only this package's upstream sockets stay outside it. */
class PhoneVpnService : VpnService() {
    companion object {
        private const val CHANNEL = "phone-vpn"
        private const val ID = 36
        private const val START = "com.alsayed.proxy.START_VPN"
        private const val STOP = "com.alsayed.proxy.STOP_VPN"
        @Volatile var activeInterface: String? = null
            private set
        private var instance: PhoneVpnService? = null
        fun refreshNotice() {
            val service = instance ?: return
            if (phase == "on") runCatching {
                service.getSystemService(NotificationManager::class.java)?.notify(ID, service.notice(R.string.vpn_running))
            }
        }
        var profile by mutableStateOf("")
            private set
        var phase by mutableStateOf("off")
            private set

        fun connect(c: Context, id: String) {
            if (phase !in listOf("off", "failed")) return
            profile = id
            phase = "starting"
            try {
                c.startForegroundService(Intent(c, PhoneVpnService::class.java)
                    .setAction(START).putExtra("profile", id))
            } catch (_: RuntimeException) {
                phase = "failed"
                profile = ""
            }
        }

        fun disconnect(c: Context) {
            if (profile.isNotEmpty()) c.startService(Intent(c, PhoneVpnService::class.java).setAction(STOP))
        }
    }

    private external fun tunnelInterface(fd: Int): String?
    private var displayName = ""
    private external fun runTunnel(config: ByteArray, fd: Int): Int
    private external fun stopTunnel()
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    @Volatile private var cancelled = false
    private var entered = false
    private var worker: Thread? = null

    private fun notice(status: Int): Notification {
        val open = PendingIntent.getActivity(this, ID, Intent(this, StudioActivity::class.java)
            .setAction(ConnectionNotice.OPEN).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, ID, Intent(this, PhoneVpnService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
        val action = Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
            getString(R.string.disconnect), stop)
        if (android.os.Build.VERSION.SDK_INT >= 31) action.setAuthenticationRequired(true)
        val detail = status == R.string.vpn_running && displayName.isNotBlank() && ReconnectService.wantsDetails(this)
        val line = if (detail) getString(status) + " · " + displayName else getString(status)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notice_shield).setColor(0xFF10B981.toInt())
            .setContentTitle(getString(R.string.notice_app) + " · VPN").setContentText(line)
            .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE).addAction(action.build()).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { shutdown(); return START_NOT_STICKY }
        if (worker != null) return START_NOT_STICKY
        val id = intent?.getStringExtra("profile")
        if (intent?.action != START || id.isNullOrEmpty() || id != profile || phase != "starting") {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val manager = getSystemService(NotificationManager::class.java)!!
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "VPN", NotificationManager.IMPORTANCE_LOW))
            startForeground(ID, notice(R.string.rc_connecting))
            instance = this
            worker = thread(name = "phone-tunnel") {
                try {
                    System.loadLibrary("hev-socks5-tunnel")
                    val settings = VpnSettings(this)
                    val mtu = settings.mtu
                    val selected = VpnProfiles(this).read(id)
                    val config = TunnelConfig.render(selected, mtu, settings.timeout).toByteArray()
                    try {
                        if (cancelled || prepare(this) != null) return@thread
                        val builder = Builder().setSession("AlSayed VPN").setMtu(mtu)
                            .addAddress(TunnelConfig.ADDRESS, 32).addRoute("0.0.0.0", 0)
                            .addDnsServer(settings.dns)
                        settings.configure(builder)
                        // No IPv6 address, DNS or allowFamily: do not bypass an IPv4-only VPN.
                        if (android.os.Build.VERSION.SDK_INT >= 29) builder.setMetered(false)
                        requireNotNull(builder.establish()).use { tun ->
                            synchronized(lock) {
                                if (cancelled) return@thread
                                activeInterface = tunnelInterface(tun.fd)?.takeIf {
                                    it.matches(Regex("[a-zA-Z][a-zA-Z0-9_.-]{0,14}"))
                                }
                                entered = true
                            }
                            main.postDelayed({
                                if (!cancelled && worker?.isAlive == true && phase == "starting") {
                                    displayName = selected.name
                                    phase = "on"
                                    runCatching { manager.notify(ID, notice(R.string.vpn_running)) }
                                }
                            }, 450)
                            runTunnel(config, tun.fd)
                        }
                    } finally {
                        config.fill(0)
                    }
                } catch (_: Exception) {
                    // Never put a profile, address or credential in logs or notification text.
                } catch (_: LinkageError) {
                    // Unsupported native runtime.
                } finally {
                    synchronized(lock) { entered = false; activeInterface = null }
                    main.post { finishSession() }
                }
            }
        } catch (_: RuntimeException) {
            finishSession()
        }
        return START_NOT_STICKY
    }

    private fun finishSession() {
        main.removeCallbacksAndMessages(null)
        if (instance === this) instance = null
        worker = null
        phase = if (cancelled) "off" else "failed"
        profile = ""
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun shutdown() {
        if (cancelled) return
        cancelled = true
        if (worker == null) { finishSession(); return }
        phase = "stopping"
        synchronized(lock) { activeInterface = null; if (entered) stopTunnel() }
    }

    override fun onRevoke() { main.post { shutdown() } }
    override fun onDestroy() {
        if (worker != null) shutdown()
        super.onDestroy()
    }
}
