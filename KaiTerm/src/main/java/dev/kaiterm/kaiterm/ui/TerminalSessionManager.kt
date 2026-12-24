package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.ssh.connectVerified
import dev.kaiterm.shared.automation.PersistenceCommands
import dev.kaiterm.shared.ssh.HostKeyVerifier
import dev.kaiterm.shared.database.DatabaseTerminalSession
import dev.kaiterm.shared.database.DatabaseParams

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.kaiterm.kaiterm.TerminalKeepAliveService
import dev.kaiterm.kaiterm.settings.SettingsRepository
import dev.kaiterm.shared.ssh.SshForward
import dev.kaiterm.shared.ssh.NativeSshConnection
import dev.kaiterm.shared.ssh.NativeSshBackend
import dev.kaiterm.shared.ssh.ConnectionParams
import dev.kaiterm.shared.ssh.ConnectionState
import dev.kaiterm.shared.ssh.SshBackend
import dev.kaiterm.shared.ssh.SshConnection
import dev.kaiterm.shared.ssh.SshError
import dev.kaiterm.shared.ssh.SshException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

data class OpenTerminalSummary(
    val id: String,
    val connectionUuid: String?,
    val name: String,
    val host: String,
    val subtitle: String,
    val protocol: String,
    val connected: Boolean,
    val aiConfigurationUuid: String?,
    val clusterUuid: String? = null,
    val clusterName: String? = null,
    val clusterPreferSplit: Boolean = false
)

object TerminalSessionManager {
    private val sessions = mutableMapOf<String, ManagedTerminalSession>()
    private val _summaries = MutableStateFlow<List<OpenTerminalSummary>>(emptyList())
    val summaries: StateFlow<List<OpenTerminalSummary>> = _summaries.asStateFlow()

    fun createSsh(
        context: Context,
        params: ConnectionParams,
        connectionUuid: String?,
        name: String,
        aiConfigurationUuid: String? = null,
        runStartupActions: Boolean = true,
        clusterUuid: String? = null,
        clusterName: String? = null,
        clusterPreferSplit: Boolean = false,
        connectDelayMs: Long = 0
    ): ManagedTerminalSession {
        val session = ManagedTerminalSession(
            context.applicationContext,
            protocol = "ssh",
            connectionUuid = connectionUuid,
            name = name,
            subtitle = "${params.username}@${params.host}:${params.port}",
            sshParams = params,
            aiConfigurationUuid = aiConfigurationUuid,
            runStartupActions = runStartupActions,
            clusterUuid = clusterUuid,
            clusterName = clusterName,
            clusterPreferSplit = clusterPreferSplit
        )
        sessions[session.id] = session
        refresh()
        ensureService(context)
        connectAfter(session, connectDelayMs)
        return session
    }

    // Starts the connection after the cluster stagger; skipped if the session was removed meanwhile.
    private fun connectAfter(session: ManagedTerminalSession, delayMs: Long) {
        if (delayMs <= 0) { session.connect(); return }
        Handler(Looper.getMainLooper()).postDelayed({ if (sessions[session.id] === session) session.connect() }, delayMs)
    }

    fun createDatabase(context: Context, params: DatabaseParams, connectionUuid: String?, name: String,
        clusterUuid: String? = null, clusterName: String? = null, clusterPreferSplit: Boolean = false,
        connectDelayMs: Long = 0
    ): ManagedTerminalSession {
        val session = ManagedTerminalSession(context.applicationContext, protocol = "mysql", connectionUuid = connectionUuid,
            name = name, subtitle = "${params.username}@${params.host}:${params.port}", databaseParams = params,
            runStartupActions = false, clusterUuid = clusterUuid, clusterName = clusterName, clusterPreferSplit = clusterPreferSplit)
        sessions[session.id] = session
        refresh()
        ensureService(context)
        connectAfter(session, connectDelayMs)
        return session
    }

    fun get(id: String): ManagedTerminalSession? = sessions[id]
    fun clusterSessionIds(clusterUuid: String): List<String> = sessions.values.filter { it.clusterUuid == clusterUuid }.map { it.id }

    fun remove(id: String, context: Context? = null, onComplete: () -> Unit = {}) {
        val session = sessions[id] ?: run {
            refresh()
            onComplete()
            return
        }
        session.disconnect(terminatePersistence = true) {
            sessions.remove(id)
            refresh()
            context?.let(::syncService)
            onComplete()
        }
    }

    fun background(id: String, context: Context? = null, onComplete: () -> Unit = {}) {
        val session = sessions[id]
        if (session == null || (!session.hasPersistentSession && session.isResumable())) {
            onComplete()
            return
        }
        session.disconnect {
            sessions.remove(id)
            refresh()
            context?.let(::syncService)
            onComplete()
        }
    }

    fun notifyChanged(context: Context? = null) {
        refresh()
        context?.let(::syncService)
    }

    private fun refresh() {
        _summaries.value = sessions.values.filter { it.isResumable() }.groupBy { it.clusterUuid ?: it.id }.values.map { group ->
            val first = group.first()
            if (first.clusterUuid == null) first.summary() else first.summary().copy(
                name = first.clusterName.orEmpty().ifBlank { "Cluster" },
                host = "${group.size} connection${if (group.size == 1) "" else "s"}",
                subtitle = "${group.size} connection${if (group.size == 1) "" else "s"}",
                protocol = "cluster",
                connected = group.any { it.summary().connected }
            )
        }.sortedByDescending { it.connected }
    }

    private fun ensureService(context: Context) {
        TerminalKeepAliveService.start(context)
    }

    private fun syncService(context: Context) {
        if (sessions.isEmpty()) TerminalKeepAliveService.stop(context)
        else ensureService(context)
    }
}

class ManagedTerminalSession(
    private val context: Context,
    val id: String = UUID.randomUUID().toString(),
    val protocol: String,
    val connectionUuid: String?,
    private val name: String,
    private val subtitle: String,
    sshParams: ConnectionParams? = null,
    private var databaseParams: DatabaseParams? = null,
    val aiConfigurationUuid: String? = null,
    override val runStartupActions: Boolean = true,
    val clusterUuid: String? = null,
    val clusterName: String? = null,
    val clusterPreferSplit: Boolean = false,
    private val sshBackend: SshBackend = NativeSshBackend(),
    private val hostKeyStore: HostKeyStore = HostKeyStore(context)
) : TerminalController {
    var sshParams: ConnectionParams? = sshParams
        private set

    override val hasPersistentSession: Boolean
        get() = sshParams?.protocolSettings?.persistence in setOf("tmux", "screen")

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _bridgeSession = MutableStateFlow<BridgeTerminalSession?>(null)
    override val bridgeSession: StateFlow<BridgeTerminalSession?> = _bridgeSession.asStateFlow()

    private val _resolvedHost = MutableStateFlow(sshParams?.host.orEmpty())
    val resolvedHost: StateFlow<String> = _resolvedHost.asStateFlow()

    private val _hostKeyFingerprint = MutableStateFlow<String?>(null)
    override val hostKeyFingerprint: StateFlow<String?> = _hostKeyFingerprint.asStateFlow()

    override val sessionClient = KaiTermSessionClient()

    private val hostKeyPrompt = DeferredHostKeyPrompt(_hostKeyFingerprint)
    private val hostKeyVerifier = HostKeyVerifier(hostKeyStore, hostKeyPrompt)
    private var activeConnection: SshConnection? = null
    private var databaseForward: SshForward? = null
    private var retainedBridge: BridgeTerminalSession? = null
    private var startupActionsHandledFor: BridgeTerminalSession? = null

    fun summary() = OpenTerminalSummary(
        id = id,
        connectionUuid = connectionUuid,
        name = name.ifBlank { subtitle },
        host = databaseParams?.host ?: sshParams?.host.orEmpty(),
        subtitle = subtitle,
        protocol = protocol,
        connected = _connectionState.value is ConnectionState.Connected,
        aiConfigurationUuid = aiConfigurationUuid,
        clusterUuid = clusterUuid,
        clusterName = clusterName,
        clusterPreferSplit = clusterPreferSplit
    )

    fun isResumable(): Boolean = _connectionState.value !is ConnectionState.Disconnected && _connectionState.value !is ConnectionState.Failed

    fun connect(reloadSettings: Boolean = _connectionState.value is ConnectionState.Failed) {
        scope.launch {
            if (_connectionState.value !is ConnectionState.Disconnected && _connectionState.value !is ConnectionState.Failed) return@launch
            _connectionState.value = ConnectionState.Connecting
            TerminalSessionManager.notifyChanged(context)
            if (reloadSettings && !reloadConnectionParams()) return@launch
            if (databaseParams != null) connectDatabase(checkNotNull(databaseParams)) else sshParams?.let { connectSsh(it) }
        }
    }

    private fun reloadConnectionParams(): Boolean {
        val uuid = connectionUuid ?: return true
        val repository = SettingsRepository(context)
        val connection = repository.connections().firstOrNull {
            it["uuid"]?.jsonPrimitive?.contentOrNull == uuid
        }
        val resolution = connection?.let(repository::resolveConnection)
        if (protocol == "mysql" && resolution?.databaseParams != null) {
            databaseParams = resolution.databaseParams
            return true
        }
        val refreshedParams = resolution?.terminalParams

        if (refreshedParams == null) {
            val message = resolution?.error ?: "The saved connection could not be loaded."
            _connectionState.value = ConnectionState.Failed(SshError.Unknown(message))
            TerminalSessionManager.notifyChanged(context)
            return false
        }

        sshParams = refreshedParams
        return true
    }

    private suspend fun connectDatabase(params: DatabaseParams) {
        try {
            val forward = params.ssh?.let { ssh ->
                val connection = sshBackend.connectVerified(ssh, hostKeyVerifier).getOrThrow()
                activeConnection = connection
                (connection as NativeSshConnection).openForward(params.host, params.port).also { databaseForward = it }
            }
            val session = DatabaseTerminalSession.connect(params, forward?.port)
            _bridgeSession.value = createBridge(session)
            _connectionState.value = ConnectionState.Connected
        } catch (error: Exception) {
            withContext(NonCancellable) { closeResources(resetState = false) }
            _connectionState.value = ConnectionState.Failed(SshError.Unknown(error.message ?: "Database connection failed."))
        }
        TerminalSessionManager.notifyChanged(context)
    }

    private suspend fun connectSsh(params: ConnectionParams) {
        val result = sshBackend.connectVerified(params, hostKeyVerifier)
        result.fold(
            onSuccess = { connection ->
                activeConnection = connection
                _resolvedHost.value = connection.resolvedHost
                _connectionState.value = ConnectionState.Connected
                TerminalSessionManager.notifyChanged(context)
                connection.openTerminal(80, 24, persistenceStartCommand()).onSuccess { session ->
                    val bridge = createBridge(session)
                    _bridgeSession.value = bridge
                    TerminalSessionManager.notifyChanged(context)
                }.onFailure {
                    withContext(NonCancellable) { closeResources(resetState = false) }
                    _connectionState.value = ConnectionState.Failed(SshError.Unknown(it.message ?: "Failed to open terminal"))
                    TerminalSessionManager.notifyChanged(context)
                }
            },
            onFailure = { error ->
                _connectionState.value = ConnectionState.Failed(if (error is SshException) error.error else SshError.Unknown(error.message ?: "Unknown error"))
                TerminalSessionManager.notifyChanged(context)
            }
        )
    }

    override fun trustHostKey(trust: Boolean) {
        hostKeyPrompt.answer(trust)
    }

    override fun claimStartupActions(session: BridgeTerminalSession): Boolean {
        if (startupActionsHandledFor === session) return false
        startupActionsHandledFor = session
        return true
    }

    private fun createBridge(session: dev.kaiterm.shared.ssh.TerminalSession): BridgeTerminalSession {
        val retained = retainedBridge
        retainedBridge = null
        if (retained != null) {
            retained.replaceTransport(session)
            return retained
        }
        val waitOnDisconnect = SettingsRepository(context).config()["on_disconnect_behavior"]?.jsonPrimitive?.contentOrNull != "exit"
        return BridgeTerminalSession(session, sessionClient, ::reconnect, {
            _connectionState.value = ConnectionState.Disconnected
            if (protocol == "mysql") scope.launch { closeDatabaseRoute() }
            TerminalSessionManager.notifyChanged(context)
        }, waitOnDisconnect)
    }

    fun reconnect() {
        scope.launch {
            if (SettingsRepository(context).config()["retain_terminal_history_on_reconnect"]?.jsonPrimitive?.contentOrNull == "true") {
                retainedBridge = _bridgeSession.value
            }
            withContext(NonCancellable) { closeResources(resetState = true) }
            connect(reloadSettings = true)
        }
    }

    fun disconnect(terminatePersistence: Boolean = false, onComplete: () -> Unit = {}) {
        scope.launch {
            if (terminatePersistence) {
                persistenceStopCommand()?.let {
                    _bridgeSession.value?.write("$it\r".toByteArray())
                    delay(250)
                }
            }
            withContext(NonCancellable) { closeResources(resetState = true) }
            onComplete()
            scope.cancel()
        }
    }

    private suspend fun closeResources(resetState: Boolean) {
        Log.d("KaiTerm-SSH", "Closing managed terminal resources id=$id protocol=$protocol")
        hostKeyPrompt.cancel()
        _bridgeSession.value?.close()
        _bridgeSession.value = null
        startupActionsHandledFor = null
        closeDatabaseRoute()
        activeConnection?.disconnect()
        activeConnection = null
        if (resetState) _connectionState.value = ConnectionState.Disconnected
        TerminalSessionManager.notifyChanged(context)
    }

    private suspend fun closeDatabaseRoute() {
        if (protocol != "mysql") return
        val forward = databaseForward
        val connection = activeConnection
        databaseForward = null
        activeConnection = null
        withContext(NonCancellable) {
            forward?.close()
            connection?.disconnect()
        }
    }

    private fun persistenceSessionName(): String = PersistenceCommands.sessionName(connectionUuid.orEmpty(), id)

    private fun persistenceStartCommand(): String? = when (sshParams?.protocolSettings?.persistence) {
        "tmux" -> PersistenceCommands.start("tmux", persistenceSessionName())
        "screen" -> PersistenceCommands.start("screen", persistenceSessionName())
        else -> null
    }

    private fun persistenceStopCommand(): String? = when (sshParams?.protocolSettings?.persistence) {
        "tmux" -> PersistenceCommands.stop("tmux", persistenceSessionName())
        "screen" -> PersistenceCommands.stop("screen", persistenceSessionName())
        else -> null
    }
}
