package com.alsayed.proxy

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.security.MessageDigest
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class ProxyEntry(val id: String, val name: String, val endpoint: String, val transport: String = "both")
data class CoreReply(val ok: Boolean, val output: String)

class CoreClient(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val base = "/data/adb/alsayed-proxy"
    private val installerDigest = "dc5051275e2a9441bbd87bcaa1f9efe3e0cebe5f9dec119353b3adefc0df7010"

    fun execute(command: String, stdin: String? = null, seconds: Long = 90, maxOutput: Int = 24000,
                onReady: (() -> Unit)? = null, callback: (CoreReply) -> Unit) {
        thread {
            val result = try {
                val process = ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true).start()
                process.outputStream.use {
                    if (stdin != null) it.write(stdin.toByteArray(Charsets.UTF_8))
                    it.flush()
                }
                val capture = StringBuilder()
                val reading = thread {
                    var signaled = false
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { line ->
                            if (onReady != null && !signaled && line == "READY") {
                                signaled = true
                                handler.post { onReady() }
                            }
                            synchronized(capture) {
                                if (capture.length < maxOutput) capture.append(line.take(650)).append('\n')
                            }
                        }
                    }
                }
                val done = process.waitFor(seconds, TimeUnit.SECONDS)
                if (!done) process.destroyForcibly()
                reading.join(1500)
                val output = synchronized(capture) { capture.toString() }
                CoreReply(done && process.exitValue() == 0,
                    if (!done) "Command timed out.\n" + output else output)
            } catch (e: Exception) {
                CoreReply(false, "Root command failed: " + (e.message ?: "Unknown error"))
            }
            handler.post { callback(result) }
        }
    }

    fun status(done: (CoreReply) -> Unit) {
        val command = "B='$base'; " +
            "if [ ! -f \"\$B/tool.sh\" ]; then echo CORE_MISSING; exit 3; fi; " +
            "if [ -f \"\$B/active\" ]; then echo ACTIVE; else echo INACTIVE; fi; " +
            "if [ -f \"\$B/transition\" ]; then echo TRANSITION; fi; " +
            "if [ -f \"\$B/pid\" ]; then p=\$(cat \"\$B/pid\"); " +
            "case \"\$p\" in ''|*[!0-9]*) echo PID_INVALID;; " +
            "*) if [ \"\$p\" -gt 1 ] 2>/dev/null && kill -0 \"\$p\" 2>/dev/null && [ \"\$(readlink /proc/\$p/exe 2>/dev/null)\" = \"\$B/sing-box\" ]; then echo ENGINE_RUNNING; " +
            "ticks=\$(awk 'NR==1{print \$22}' /proc/\$p/stat 2>/dev/null); " +
            "case \"\$ticks\" in ''|*[!0-9]*) ;; *) echo CORE_SESSION=\$p:\$ticks;; esac; else echo ENGINE_STOPPED; fi;; esac; " +
            "else echo ENGINE_STOPPED; fi; " +
            "if iptables -t mangle -C OUTPUT -j ASPT_OUT 2>/dev/null && " +
            "iptables -t mangle -C PREROUTING -j ASPT_IN 2>/dev/null && " +
            "iptables -t filter -C OUTPUT -j ASPT_KILL 2>/dev/null && " +
            "ip6tables -t filter -C OUTPUT -j ASPT_V6 2>/dev/null; then echo ROUTING_PRESENT; else echo ROUTING_UNVERIFIED; fi; " +
            "cat \"\$B/server\" 2>/dev/null | head -c 150"
        execute(command, callback = done)
    }

    // Android must report a VPN for this user. Never guess tun0 or use a physical network.
    private fun vpnDevice(): String? = runCatching {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return null
        val network = manager.activeNetwork ?: return null
        val caps = manager.getNetworkCapabilities(network) ?: return null
        if (!caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) return null
        val link = manager.getLinkProperties(network) ?: return null
        if (link.linkAddresses.none { it.address is java.net.Inet4Address }) return null
        link.interfaceName?.takeIf { it.matches(Regex("[a-zA-Z][a-zA-Z0-9_.-]{0,14}")) }
    }.getOrNull()

    private val hotspotReader by lazy {
        context.assets.open("hotspot-read.sh").bufferedReader().use { it.readText() }
    }

    private val hotspotStarter by lazy {
        context.assets.open("hotspot-start.sh").bufferedReader().use { it.readText() }
    }

    private fun quoteShell(arg: String) = "'" + arg.replace("'", "'\\''") + "'"

    fun tether(verb: String, payload: String? = null, done: (CoreReply) -> Unit) {
        require(verb in listOf("read", "inspect", "start", "save", "stop"))
        if (verb == "read" || verb == "inspect") {
            // Use the same live snapshot for the dashboard and its notification.
            val apk = "HS_APK=" + quoteShell(context.applicationInfo.sourceDir) + " "
            execute(apk + if (verb == "inspect") "HS_COMPARE=1 sh -s" else "sh -s",
                stdin = hotspotReader, seconds = 30, maxOutput = 64000, callback = done)
            return
        }
        val vpn = if (verb == "start" && payload?.lineSequence()?.any { it.endsWith(" vpn") } == true)
            if (PhoneVpnService.profile.isNotEmpty()) PhoneVpnService.activeInterface else vpnDevice()
        else null
        val command = if (verb == "start") {
            "sh -c " + quoteShell(hotspotStarter) + " hs-start " +
                quoteShell(context.applicationInfo.sourceDir) + " " + quoteShell(vpn.orEmpty())
        } else "sh '$base/tool.sh' hs-$verb"
        execute(command, stdin = payload, seconds = if (verb == "start") 300 else 30, callback = done)
    }

    fun action(verb: String, done: (CoreReply) -> Unit) {
        require(verb in listOf("start", "stop", "check"))
        execute("sh '$base/tool.sh' " + verb, seconds = if (verb == "check") 120 else 90, callback = done)
    }

    internal fun bridgePath(): String {
        val file = File(context.filesDir, "profile-bridge-v2.sh")
        // A background probe may still be reading the previous script.
        val tmp = File.createTempFile("profile-", ".tmp", context.filesDir)
        try {
            context.assets.open("profile-bridge.sh").use { source ->
                tmp.outputStream().use { target -> source.copyTo(target) }
            }
            check(tmp.renameTo(file))
        } finally {
            tmp.delete()
        }
        return file.absolutePath
    }

    fun profile(verb: String, id: String = "", payload: String? = null, done: (CoreReply) -> Unit) {
        if (verb !in listOf("list", "save", "connect", "delete", "test", "active-test", "duplicate", "export-link", "list-modes", "shared-read", "shared-apply") ||
            (id.isNotEmpty() && !id.matches(Regex("[0-9a-f]{24}")))) {
            done(CoreReply(false, "Invalid profile request"))
            return
        }
        val path = try { bridgePath() } catch (e: Exception) {
            done(CoreReply(false, "Cannot load profile manager"))
            return
        }
        execute("sh '" + path + "' " + verb + if (id.isEmpty()) "" else " " + id,
            stdin = payload, seconds = if (verb == "connect") 150 else 45,
            maxOutput = if (verb.startsWith("shared-")) 2_000_000 else 24000, callback = done)
    }

    private fun verifiedInstaller(dir: File): File {
        val file = File(dir, "verified.sh")
        val digest = MessageDigest.getInstance("SHA-256")
        context.assets.open("alsayed-install-v4.2.3-arm64.sh").use { src ->
            file.outputStream().use { dst ->
                val buffer = ByteArray(16384)
                while (true) {
                    val read = src.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    dst.write(buffer, 0, read)
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        check(actual == installerDigest)
        return file
    }

    // Explicit read-only check: never run the normal installer or download assets.
    internal fun compatibility(done: (CompatibilityReport) -> Unit) {
        thread {
            var staging: File? = null
            try {
                val dir = Files.createTempDirectory(context.cacheDir.toPath(), "core-compat-").toFile()
                staging = dir
                val file = quoteShell(verifiedInstaller(dir).absolutePath)
                execute("sh -n $file && sh $file --compat-check", seconds = 45, maxOutput = 8000) { reply ->
                    runCatching { dir.deleteRecursively() }
                    done(CompatibilityReport.parse(reply.ok, reply.output))
                }
            } catch (_: Exception) {
                runCatching { staging?.deleteRecursively() }
                handler.post { done(CompatibilityReport.unknown()) }
            }
        }
    }

    private companion object {
        val installing = AtomicBoolean(false)
    }

    fun install(done: (CoreReply) -> Unit) {
        if (!installing.compareAndSet(false, true)) {
            handler.post { done(CoreReply(false, "A core installation is already running.")) }
            return
        }
        thread {
            var staging: File? = null
            try {
                val dir = Files.createTempDirectory(context.cacheDir.toPath(), "core-install-").toFile()
                staging = dir
                val file = verifiedInstaller(dir)
                val prepared = quoteShell(file.absolutePath)
                val guard = "[ ! -e '$base/active' ] && [ ! -e '$base/transition' ] || " +
                    "{ echo 'Disconnect first'; exit 2; }; "
                val finish: (CoreReply) -> Unit = { reply ->
                    runCatching { dir.deleteRecursively() }
                    installing.set(false)
                    done(reply)
                }
                // Root and platform checks happen before any download or installation writes.
                execute(guard + "sh -n $prepared && sh $prepared --bootstrap-check", seconds = 45) { preflight ->
                    if (!preflight.ok) {
                        finish(preflight)
                    } else thread {
                        try {
                            val plan = InstallerBootstrap.plan(preflight.output)
                            val prefix = if (plan == InstallerBootstrap.READY) "" else {
                                InstallerBootstrap.prepare(dir, plan)
                                "ALSAYED_BOOTSTRAP_DIR=" + quoteShell(dir.absolutePath) + " "
                            }
                            execute(guard + "sh -n $prepared && " + prefix +
                                "ALSAYED_NO_BROWSER=1 sh $prepared", seconds = 900, callback = finish)
                        } catch (_: Exception) {
                            // Never output signed download URLs or platform exception details.
                            handler.post { finish(CoreReply(false,
                                "Bootstrap preparation failed. Check internet access and retry. Existing installation unchanged.")) }
                        }
                    }
                }
            } catch (_: Exception) {
                runCatching { staging?.deleteRecursively() }
                installing.set(false)
                handler.post { done(CoreReply(false, "Installer verification failed; setup blocked.")) }
            }
        }
    }
}
