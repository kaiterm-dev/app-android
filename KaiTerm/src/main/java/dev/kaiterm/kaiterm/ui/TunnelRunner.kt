package dev.kaiterm.kaiterm.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import dev.kaiterm.shared.automation.tunnelBindHost
import dev.kaiterm.shared.automation.tunnelOpenUrl
import dev.kaiterm.shared.automation.validateTunnel
import dev.kaiterm.shared.settings.int
import dev.kaiterm.shared.settings.text
import dev.kaiterm.shared.ssh.ConnectionState
import dev.kaiterm.shared.ssh.HostKeyVerifier
import dev.kaiterm.shared.ssh.NativeSshBackend
import dev.kaiterm.shared.ssh.NativeSshConnection
import dev.kaiterm.shared.ssh.SshConnection
import dev.kaiterm.shared.ssh.SshTunnel
import dev.kaiterm.shared.ssh.connectVerified
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * Runs the saved local (-L) and dynamic SOCKS (-D) tunnels while the app is open, over the same SSH connection setup and host
 * key checks as a terminal. Remote (-R) tunnels need the server to listen, which only the desktop app does.
 */
object TunnelRunner {
    private class Running(val connection: SshConnection, val tunnel: SshTunnel, val endpoint: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val running = HashMap<String, Running>()
    private val _endpoints = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _starting = MutableStateFlow<Set<String>>(emptySet())
    private val _hostKey = MutableStateFlow<String?>(null)
    private val prompt = DeferredHostKeyPrompt(_hostKey)

    /** Tunnel uuid to its endpoint, for every running tunnel. */
    val endpoints: StateFlow<Map<String, String>> = _endpoints.asStateFlow()
    val starting: StateFlow<Set<String>> = _starting.asStateFlow()
    val hostKeyPrompt: StateFlow<String?> = _hostKey.asStateFlow()

    fun answerHostKey(trust: Boolean) = prompt.answer(trust)

    fun start(context: Context, viewModel: SettingsViewModel, tunnel: JsonObject, onError: (String) -> Unit) {
        val uuid = tunnel.text("uuid")
        if (uuid.isBlank() || uuid in _endpoints.value || uuid in _starting.value) return
        val app = context.applicationContext
        _starting.update { it + uuid }
        scope.launch {
            var connection: SshConnection? = null
            try {
                validateTunnel(tunnel)?.let { throw IllegalArgumentException(it) }
                val type = tunnel.text("type", "local").ifBlank { "local" }
                require(type != "remote") { "Remote (-R) tunnels run in the desktop app." }
                val saved = viewModel.connections().firstOrNull { it.text("uuid") == tunnel.text("connection_uuid") && it.text("type").ifBlank { "ssh" } == "ssh" }
                    ?: error("Choose an SSH connection for this tunnel.")
                val resolution = viewModel.resolveConnection(saved)
                val params = resolution.terminalParams ?: error(resolution.error ?: "The tunnel's connection could not be loaded.")
                val opened = NativeSshBackend().connectVerified(params, HostKeyVerifier(HostKeyStore(app), prompt)).getOrThrow()
                connection = opened
                val bind = tunnelBindHost(tunnel)
                val target = if (type == "dynamic") null else tunnel.text("target_host") to tunnel.int("target_port")
                val forward = (opened as NativeSshConnection).openTunnel(bind, tunnel.int("listen_port"), target)
                val endpoint = if (type == "dynamic") "socks5://$bind:${forward.port}" else "$bind:${forward.port}"
                running[uuid] = Running(opened, forward, endpoint)
                _endpoints.update { it + (uuid to endpoint) }
                scope.launch {
                    opened.state.first { it is ConnectionState.Disconnected || it is ConnectionState.Failed }
                    stop(uuid)
                }
                if (tunnel.text("open_url").isNotBlank()) open(app, tunnel, forward.port)
            } catch (error: Exception) {
                withContext(NonCancellable) { runCatching { connection?.disconnect() } }
                onError(error.message ?: "The tunnel could not start.")
            } finally {
                _starting.update { it - uuid }
            }
        }
    }

    fun stop(uuid: String) {
        val entry = running.remove(uuid) ?: return
        _endpoints.update { it - uuid }
        scope.launch(Dispatchers.IO) {
            runCatching { entry.tunnel.close() }
            runCatching { entry.connection.disconnect() }
        }
    }

    fun open(context: Context, tunnel: JsonObject, port: Int) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tunnelOpenUrl(tunnel, port))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
