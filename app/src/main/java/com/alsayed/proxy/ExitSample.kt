package com.alsayed.proxy

import android.system.Os
import android.system.OsConstants
import java.util.Locale

/** A single SOCKS HTTPS request. Never persist it across a change of session. */
internal data class ExitSample(
    val exitIp: String,
    val countryCode: String?,
    val latencyMs: Long,
    val measuredAt: Long,
    val profileId: String?,
    val profileName: String?,
    val sessionKey: String?,
    val tcpMs: Long? = null
) {
    fun location(locale: Locale): String? {
        val code = countryCode ?: return null
        val flag = code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
        return "$flag  ${Locale("", code).getDisplayCountry(locale)}"
    }

    companion object {
        private val countries by lazy { Locale.getISOCountries().toSet() }

        fun parse(reply: CoreReply): ExitSample? {
            if (!reply.ok) return null
            val lines = reply.output.lines()
            fun field(key: String) = lines.singleOrNull { it.startsWith("$key=") }?.substringAfter('=')
            val ip = field("EXIT_IP") ?: return null
            if (!ip.matches(Regex("[0-9a-fA-F:.]{2,45}"))) return null
            val family = if (':' in ip) OsConstants.AF_INET6 else OsConstants.AF_INET
            val address = Os.inet_pton(family, ip) ?: return null
            if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
                address.isSiteLocalAddress || address.isMulticastAddress) return null
            val ms = field("LATENCY_MS")?.toLongOrNull()?.takeIf { it in 0L..30_000L } ?: return null
            val code = field("EXIT_COUNTRY")?.takeIf { it in countries }
            val id = field("ACTIVE_PROFILE")?.takeIf { it.matches(Regex("[0-9a-f]{24}")) }
            val name = field("PROFILE_NAME")?.takeIf { id != null && it.matches(Regex("[a-zA-Z0-9._ -]{1,64}")) }
            val session = field("SAMPLE_SESSION")?.takeIf { it.matches(Regex("[0-9]+:[0-9]+")) }
            return ExitSample(ip, code, ms, System.currentTimeMillis(), id, name, session,
                field("TCP_MS")?.toLongOrNull()?.takeIf { it in 0L..ms })
        }
    }
}
