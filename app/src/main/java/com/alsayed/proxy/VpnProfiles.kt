package com.alsayed.proxy

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.concurrent.thread

/** A separate Android-private store. Switching modes never copies root credentials. */
internal class VpnProfiles(private val context: Context) {
    private val prefs = context.getSharedPreferences("vpn-profiles", Context.MODE_PRIVATE)
    private val valid = Regex("[a-f0-9]{24}")
    private fun key(): SecretKey = synchronized(VpnProfiles::class.java) {
        val alias = "alsayed-vpn-v1"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }

    fun read(id: String): ProfileLink {
        require(valid.matches(id))
        val encrypted = Base64.decode(requireNotNull(prefs.getString(id, null)), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, encrypted, 0, 12))
        cipher.updateAAD(id.toByteArray())
        return requireNotNull(ProfileLink.parse(String(cipher.doFinal(encrypted, 12, encrypted.size - 12), Charsets.UTF_8)))
    }

    private fun save(id: String, name: String, raw: String): String {
        val actual = id.ifBlank { UUID.randomUUID().toString().replace("-", "").take(24) }
        require(valid.matches(actual))
        val link = requireNotNull(ProfileLink.fromBridge("$name\n$raw\nEND_PROFILE\n"))
        TunnelConfig.render(ProfileLink.parse(link))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(actual.toByteArray())
        check(cipher.iv.size == 12)
        val encrypted = cipher.iv + cipher.doFinal(link.toByteArray())
        check(prefs.edit().putString(actual, Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit())
        return "PROFILE_SAVED $actual"
    }

    private fun ProfileLink.auth() = if (username.isEmpty()) "" else ":$username:$password"

    fun command(verb: String, id: String, payload: String?, done: (CoreReply) -> Unit) {
        thread(name = "vpn-profile") {
            val result = runCatching {
                require(id.isEmpty() || valid.matches(id))
                val output = when (verb) {
                    "list-modes" -> prefs.all.keys.filter { valid.matches(it) }.sorted().joinToString("\n") {
                        val p = read(it)
                        "$it|${p.name}|${p.host}:${p.port}|both"
                    }
                    "save" -> {
                        val parts = requireNotNull(payload).lines()
                        require(parts[3] == "both")
                        val auth = if (parts[2] == "keep-auth") read(id).auth() else ""
                        save(id, parts[0], parts[1] + auth)
                    }
                    "duplicate" -> read(id).run { save("", name.take(59) + " Copy", "$host:$port" + auth()) }
                    "delete" -> { check(prefs.edit().remove(id).commit()); "OK" }
                    "export-link" -> read(id).run { "$name\n$host:$port${auth()}\nEND_PROFILE\n" }
                    "test" -> VpnProbe.test(read(id))
                    else -> error("Unknown VPN operation")
                }
                CoreReply(true, output)
            }.getOrElse { CoreReply(false, context.getString(R.string.vpn_profile_failed)) }
            Handler(Looper.getMainLooper()).post { done(result) }
        }
    }
}
