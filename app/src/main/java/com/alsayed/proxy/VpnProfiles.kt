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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Encrypted phone catalogue. Root is accessed only while injection mode is selected. */
internal class VpnProfiles(private val context: Context) {
    companion object {
        // Serialize imports, edits and deferred deletes even across Activity recreation.
        private val queue = Executors.newSingleThreadExecutor()
    }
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

    fun read(id: String): ProfileLink = decrypt(id, id)

    private fun decrypt(id: String, slot: String): ProfileLink {
        require(valid.matches(id))
        val encrypted = Base64.decode(requireNotNull(prefs.getString(slot, null)), Base64.NO_WRAP)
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
        check(edit(actual).putString(actual, encrypt(actual, link)).commit())
        return "PROFILE_SAVED $actual"
    }

    private fun encrypt(actual: String, link: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(actual.toByteArray())
        check(cipher.iv.size == 12)
        val encrypted = cipher.iv + cipher.doFinal(link.toByteArray())
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    private fun ProfileLink.auth() = if (username.isEmpty()) "" else ":$username:$password"

    private fun ProfileLink.row() = "$name|$host:$port${auth()}"
    private fun ids(key: String) = prefs.getStringSet(key, emptySet()).orEmpty().toSet()

    // Keep the original ciphertext once, so later edits can detect a concurrent web change.
    private fun edit(id: String) = prefs.edit().also { editor ->
        if (id in ids("linked") && !prefs.contains("before.$id")) {
            editor.putString("before.$id", requireNotNull(prefs.getString(id, null)))
        }
    }

    private fun snapshot(core: CoreClient, payload: String? = null): ProfileMerge {
        val latch = CountDownLatch(1)
        var reply: CoreReply? = null
        core.profile(if (payload == null) "shared-read" else "shared-apply", payload = payload) {
            reply = it
            latch.countDown()
        }
        check(latch.await(55, TimeUnit.SECONDS))
        val result = requireNotNull(reply)
        check(result.ok)
        return ProfileMerge(result.output)
    }

    // Only called in injection mode. Never surface private bridge output in dialogs.
    fun synchronize(core: CoreClient, done: (CoreReply, Map<String,String>, Boolean) -> Unit) {
        queue.execute {
            val result = runCatching {
                val keys = prefs.all.keys
                val local = keys.filter { valid.matches(it) }.associateWith { read(it).row() }
                val before = keys.filter { it.startsWith("before.") }
                    .associate { it.drop(7) to decrypt(it.drop(7), it).row() }
                val linked = ids("linked")
                val plan = snapshot(core)
                plan.merge(local, linked, before)
                val synced = if (plan.fresh || plan.writes.isNotEmpty()) {
                    snapshot(core, plan.writes.toString() + "END_SYNC\n").also {
                        check(it.records == plan.records)
                    }
                } else plan
                val editor = prefs.edit()
                for ((id,row) in synced.records) {
                    if (local[id] != row) editor.putString(id, encrypt(id, ProfileMerge.link(row)))
                }
                for (id in local.keys - synced.records.keys) editor.remove(id)
                for (id in before.keys) editor.remove("before.$id")
                editor.putStringSet("linked", synced.records.keys.toSet())
                    .putStringSet("bound", synced.bound.toSet())
                check(editor.commit())
                Triple(CoreReply(true, synced.list()), plan.aliases.toMap(), plan.restoredDelete)
            }.getOrElse {
                Triple(CoreReply(false, context.getString(R.string.shared_sync_failed)), emptyMap(), false)
            }
            Handler(Looper.getMainLooper()).post { done(result.first, result.second, result.third) }
        }
    }

    fun rememberAssignments(targets: Collection<String>) {
        val assigned = targets.filter { valid.matches(it) }.toSet()
        queue.execute { prefs.edit().putStringSet("bound", assigned).commit() }
    }

    fun command(verb: String, id: String, payload: String?, done: (CoreReply) -> Unit) {
        queue.execute {
            if (verb == "delete" && id in ids("bound")) {
                Handler(Looper.getMainLooper()).post {
                    done(CoreReply(false, context.getString(R.string.shared_bound)))
                }
                return@execute
            }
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
                    "delete" -> { check(edit(id).remove(id).commit()); "OK" }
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
