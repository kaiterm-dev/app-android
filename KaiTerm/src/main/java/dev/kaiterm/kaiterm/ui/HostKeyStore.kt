package dev.kaiterm.kaiterm.ui

import android.content.Context
import dev.kaiterm.shared.ssh.HostKeyPrompt
import dev.kaiterm.shared.ssh.HostKeyStorage
import dev.kaiterm.shared.ssh.hostKeyId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** Trusted host keys in SharedPreferences, keyed like every other platform (host lower-cased, plus port). */
class HostKeyStore(context: Context) : HostKeyStorage {
    private val preferences = context.getSharedPreferences("kaiterm_known_hosts", Context.MODE_PRIVATE)

    override fun fingerprint(host: String, port: Int): String? = preferences.getString(hostKeyId(host, port), null)

    override fun save(host: String, port: Int, fingerprint: String) {
        preferences.edit().putString(hostKeyId(host, port), fingerprint.trim()).apply()
    }
}

/**
 * Shows an unknown or changed host key through [shown] (the text the trust dialog displays) and waits for the user's
 * answer, which the screen delivers with [answer].
 */
class DeferredHostKeyPrompt(private val shown: MutableStateFlow<String?>) : HostKeyPrompt {
    @Volatile private var deferred: CompletableDeferred<Boolean>? = null

    override suspend fun trustNew(host: String, port: Int, fingerprint: String) = ask(fingerprint)

    override suspend fun trustChanged(host: String, port: Int, saved: String, presented: String) =
        ask("WARNING: host key changed\nOld: $saved\nNew: $presented")

    private suspend fun ask(message: String): Boolean {
        val pending = CompletableDeferred<Boolean>()
        deferred = pending
        shown.value = message
        return try { pending.await() } finally { shown.value = null; deferred = null }
    }

    fun answer(trust: Boolean) { deferred?.complete(trust) }
    fun cancel() { deferred?.complete(false) }
}
