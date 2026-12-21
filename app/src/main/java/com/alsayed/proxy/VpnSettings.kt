package com.alsayed.proxy

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import java.net.Inet4Address

internal class VpnSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("phone-routing", Context.MODE_PRIVATE)
    val user = android.os.Process.myUid() / 100000
    private val self = context.packageName
    val mode get() = prefs.getString("mode", "all") ?: "all"
    val pending get() = prefs.getBoolean("pending", false)
    val dns get() = prefs.getString("dns", TunnelConfig.DNS) ?: TunnelConfig.DNS
    val mtu get() = prefs.getInt("mtu", TunnelConfig.MTU)
    val timeout get() = prefs.getInt("timeout", 10000)
    val lan get() = prefs.getBoolean("lan", false)
    fun number(key: String, value: Int) = prefs.edit().putInt(key, value).apply()
    fun setDns(value: String) = prefs.edit().putString("dns", value).apply()
    fun setLan(value: Boolean) = prefs.edit().putBoolean("lan", value).apply()
    private fun names(policy: String) = prefs.getStringSet(policy, emptySet()).orEmpty().toSet()
    private fun current() = PhoneRouting(mode, names(mode), self)

    @Suppress("DEPRECATION")
    private fun installed() = context.packageManager.getInstalledApplications(0)
        .filter { it.uid > 0 && it.uid != android.os.Process.myUid() && it.uid / 100000 == user }

    fun inventory(): RoutingList {
        val apps = installed()
        val valid = apps.mapTo(hashSetOf()) { it.packageName }
        return RoutingList(buildString {
            appendLine("MODE|$mode")
            for (kind in listOf("only", "exclude")) {
                names(kind).filter { it in valid }.forEach { appendLine("SELECT|$kind|$user|$it") }
            }
            for (app in apps) {
                val key = "$user|${app.packageName}"
                appendLine("$key|${app.uid}")
                if (app.flags and ApplicationInfo.FLAG_SYSTEM == 0) appendLine("APP|$key")
            }
            appendLine("END_APPS")
        })
    }

    fun save(payload: String, fromVpn: Boolean): Boolean {
        val parts = payload.trimEnd().lines()
        val policy = PhoneRouting.fromKeys(parts.first(), parts.drop(1), user, self)
        if (fromVpn && policy.mode == "only" && policy.packages.isEmpty()) return false
        val edit = prefs.edit().putString("mode", policy.mode).putBoolean("pending", fromVpn)
        if (policy.mode != "all") edit.putStringSet(policy.mode, policy.packages)
        return edit.commit()
    }

    // Read only the saved rules. A VPN-only device never executes this code.
    private fun rootRules(core: CoreClient, done: (RoutingList?) -> Unit) {
        val command = "cd /data/adb/alsayed-proxy && [ -f tool.sh ] || exit 1; " +
            "printf 'MODE|'; if [ -f app-mode ]; then cat app-mode || exit 1; else echo all; fi; " +
            "for t in only exclude; do if [ -f apps-\$t ]; then " +
            "sed \"s/^/SELECT|\$t|/\" apps-\$t || exit 1; fi; done; echo END_APPS"
        core.execute(command, seconds = 20, maxOutput = 2_000_000) { result ->
            done(if (result.ok) runCatching { RoutingList(result.output) }.getOrNull() else null)
        }
    }

    fun importRoot(core: CoreClient, done: (Boolean) -> Unit) {
        if (pending) { done(true); return }
        rootRules(core) { root ->
            if (root == null) { done(false); return@rootRules }
            val edit = prefs.edit().putString("mode", root.mode)
            for (kind in listOf("only", "exclude")) {
                val policy = PhoneRouting.fromKeys(kind, root.selection(kind), user, self)
                edit.putStringSet(kind, policy.packages)
            }
            edit.apply()
            done(true)
        }
    }

    fun applyPending(core: CoreClient, done: (Boolean) -> Unit) {
        if (!pending) { done(true); return }
        val policy = current()
        rootRules(core) { root ->
            val request = root?.let { runCatching { policy.injectionRequest(it, user, self) }.getOrNull() }
            if (request == null) { done(false); return@rootRules }
            core.execute("cd /data/adb/alsayed-proxy && [ ! -e active ] && sh tool.sh app-save",
                stdin = request, seconds = 160) { result ->
                if (result.ok) prefs.edit().putBoolean("pending", false).apply()
                done(result.ok)
            }
        }
    }

    fun configure(builder: VpnService.Builder) {
        val policy = current()
        val available = if (policy.mode == "all") emptySet() else installed().mapTo(hashSetOf()) { it.packageName }
        for (pkg in policy.vpnPackages(available, self)) {
            if (policy.mode == "only") builder.addAllowedApplication(pkg)
            else builder.addDisallowedApplication(pkg)
        }
        if (lan && Build.VERSION.SDK_INT >= 33) {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
            val net = manager.activeNetwork ?: return
            val caps = manager.getNetworkCapabilities(net) ?: return
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return
            val routes = manager.getLinkProperties(net)?.routes ?: return
            for (route in routes) {
                val prefix = route.destination
                if (route.hasGateway() || prefix.address !is Inet4Address) continue
                val address = prefix.address.hostAddress ?: continue
                if (PhoneRouting.wifiPrefix(address, prefix.prefixLength) != null)
                    builder.excludeRoute(prefix)
            }
        }
    }
}
