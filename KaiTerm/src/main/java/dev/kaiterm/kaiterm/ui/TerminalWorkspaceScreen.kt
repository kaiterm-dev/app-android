package dev.kaiterm.kaiterm.ui

import dev.kaiterm.kaiterm.ui.theme.StatusGreen
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import dev.kaiterm.shared.actions.buildCommandVariables
import dev.kaiterm.shared.actions.resolveRemoteActions
import dev.kaiterm.shared.actions.resolveStartupActionPlan
import dev.kaiterm.shared.actions.StartupActionPlan
import dev.kaiterm.shared.ssh.ConnectionState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Composable
fun TerminalWorkspaceScreen(
    sessionIds: List<String>,
    preferSplit: Boolean,
    replicateInput: Boolean,
    settings: SettingsViewModel,
    context: Context,
    onEmpty: () -> Unit
) {
    val visibleIds = remember(sessionIds) { mutableStateListOf<String>().apply { addAll(sessionIds.distinct()) } }
    var primaryIndex by remember { mutableIntStateOf(0) }
    var secondaryIndex by remember { mutableIntStateOf(if (visibleIds.size > 1) 1 else 0) }
    var layoutMode by remember { mutableIntStateOf(if (preferSplit && visibleIds.size > 1) 1 else 0) }
    var startupChoice by remember(sessionIds) { mutableStateOf<Boolean?>(null) }
    var failedSessionIds by remember(sessionIds) { mutableStateOf<List<String>>(emptyList()) }
    var connectionAttemptsComplete by remember(sessionIds) { mutableStateOf(false) }
    var connectionAttempt by remember(sessionIds) { mutableIntStateOf(0) }
    var showingClusterStatus by remember(sessionIds, replicateInput) { mutableStateOf(replicateInput) }
    val workspaceVersion by settings.workspaceVersion.collectAsState()
    val scope = rememberCoroutineScope()

    val startupConfigurations = remember(visibleIds.toList(), workspaceVersion, connectionAttemptsComplete) {
        visibleIds.mapNotNull { id ->
            val session = TerminalSessionManager.get(id) ?: return@mapNotNull null
            val connection = session.connectionUuid?.let { uuid ->
                settings.connections().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }
            } ?: return@mapNotNull null
            val connectionActions = (connection["ssh_actions"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            val selectedActions = (connection["ssh_after_connection"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
            val plan = resolveStartupActionPlan(settings.objectList("ssh_actions"), connectionActions, selectedActions)
            val commandVariables = session.sshParams?.let { params ->
                buildCommandVariables(connection, params.host, params.port, params.username, params.authentication, session.resolvedHost.value)
            }.orEmpty()
            WorkspaceStartupConfiguration(
                session = session,
                connectionUuid = session.connectionUuid.orEmpty(),
                checksum = startupActionChecksum(plan),
                rememberedChecksum = settings.rememberedStartupActions(session.connectionUuid.orEmpty()).orEmpty(),
                plan = plan,
                commandVariables = commandVariables,
                remoteActionCount = plan.remoteActions.size,
                skippedLocalCount = plan.skippedLocalCount
            )
        }.filter { it.remoteActionCount > 0 }
    }
    val configuredStartupBehavior = settings.text("mobile_after_connection_actions", "ask")
    val allStartupActionsRemembered = startupConfigurations.all { it.checksum == it.rememberedChecksum }
    val showStartupPrompt = replicateInput && connectionAttemptsComplete && failedSessionIds.isEmpty() && configuredStartupBehavior == "ask" &&
        startupConfigurations.isNotEmpty() && !allStartupActionsRemembered && startupChoice == null
    val workspaceStartupBehavior = when {
        !replicateInput -> configuredStartupBehavior
        configuredStartupBehavior != "ask" -> configuredStartupBehavior
        allStartupActionsRemembered || startupChoice == true -> "run_remote"
        else -> "never"
    }

    fun broadcastInput(data: ByteArray) {
        visibleIds.forEach { id -> TerminalSessionManager.get(id)?.bridgeSession?.value?.write(data) }
    }

    fun runClusterAction(action: JsonObject) {
        scope.launch {
            coroutineScope {
                visibleIds.forEach { id ->
                    val session = TerminalSessionManager.get(id) ?: return@forEach
                    val bridge = session.bridgeSession.value ?: return@forEach
                    val connection = session.connectionUuid?.let { uuid ->
                        settings.connections().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }
                    }
                    val variables = session.sshParams?.let { params ->
                        buildCommandVariables(connection, params.host, params.port, params.username, params.authentication, session.resolvedHost.value)
                    }.orEmpty()
                    launch {
                        val result = runRemoteAction(bridge, action, variables, settings::resolveSecretPlaceholder, settings.staggerMs())
                        if (result.exitCode != 0) {
                            val name = action["name"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "Action" }
                            bridge.appendLocalMessage("Action \"$name\" failed: ${result.error}")
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(workspaceStartupBehavior, startupConfigurations) {
        if (!replicateInput || workspaceStartupBehavior != "run_remote") return@LaunchedEffect
        coroutineScope {
            startupConfigurations.forEach { configuration ->
                launch {
                    val bridge = withTimeoutOrNull(120_000) {
                        configuration.session.bridgeSession.filterNotNull().first()
                    } ?: return@launch
                    if (!configuration.session.claimStartupActions(bridge)) return@launch
                    configuration.plan.remoteActions.forEachIndexed { index, action ->
                        val result = runRemoteAction(bridge, action, configuration.commandVariables, settings::resolveSecretPlaceholder, settings.staggerMs())
                        if (result.exitCode != 0) {
                            val name = action["name"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "Action ${index + 1}" }
                            val command = result.failedCommand.takeIf(String::isNotBlank)?.let { "\nCommand: $it" }.orEmpty()
                            bridge.appendLocalMessage("Startup action ${index + 1} \"$name\" failed: ${result.error}$command")
                            return@launch
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(replicateInput, visibleIds.toList(), connectionAttempt) {
        if (!replicateInput || visibleIds.isEmpty()) return@LaunchedEffect
        connectionAttemptsComplete = false
        if (connectionAttempt > 0) delay(100)
        while (true) {
            val sessions = visibleIds.mapNotNull(TerminalSessionManager::get)
            val attemptsComplete = sessions.size == visibleIds.size && sessions.all {
                it.connectionState.value is ConnectionState.Connected || it.connectionState.value is ConnectionState.Failed
            }
            if (attemptsComplete) {
                failedSessionIds = sessions.filter { it.connectionState.value is ConnectionState.Failed }.map { it.id }
                connectionAttemptsComplete = true
                break
            }
            delay(100)
        }
    }

    fun remove(id: String) {
        val index = visibleIds.indexOf(id)
        if (index < 0) return
        visibleIds.removeAt(index)
        if (visibleIds.isEmpty()) {
            onEmpty()
        } else {
            primaryIndex = primaryIndex.coerceAtMost(visibleIds.lastIndex)
            secondaryIndex = secondaryIndex.coerceAtMost(visibleIds.lastIndex)
            if (secondaryIndex == primaryIndex && visibleIds.size > 1) secondaryIndex = (primaryIndex + 1) % visibleIds.size
        }
    }

    val closeCluster: () -> Unit = {
        visibleIds.toList().forEach { id -> TerminalSessionManager.remove(id, context) { remove(id) } }
    }
    val backgroundCluster: () -> Unit = onEmpty

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp
        val veryWide = maxWidth >= 1000.dp
        val split = wide && layoutMode > 0 && visibleIds.size > 1
        val stacked = veryWide && layoutMode == 2
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (replicateInput) Surface(color = Color.Transparent) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (replicateInput) {
                        FilterChip(
                            selected = showingClusterStatus,
                            onClick = { showingClusterStatus = true },
                            label = { ClusterStatusChipLabel(visibleIds) }
                        )
                    }
                    visibleIds.forEachIndexed { index, id ->
                        val session = TerminalSessionManager.get(id) ?: return@forEachIndexed
                        FilterChip(
                            selected = !showingClusterStatus && (index == primaryIndex || split && index == secondaryIndex),
                            onClick = {
                                showingClusterStatus = false
                                if (split && index != primaryIndex) secondaryIndex = index else primaryIndex = index
                            },
                            label = { Text(session.summary().name) }
                        )
                    }
                    if (wide && visibleIds.size > 1) {
                        IconButton(onClick = {
                            layoutMode = if (veryWide) (layoutMode + 1) % 3 else if (layoutMode == 0) 1 else 0
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.CallSplit, when { !split -> "Split terminals"; stacked -> "Use tabs"; veryWide -> "Stack terminals"; else -> "Use tabs" })
                        }
                    }
                }
            }
            if (visibleIds.isNotEmpty()) {
                if (replicateInput && showingClusterStatus) {
                    ClusterStatusScreen(
                        ids = visibleIds,
                        onOpenTerminal = { id ->
                            visibleIds.indexOf(id).takeIf { it >= 0 }?.let { index ->
                                primaryIndex = index
                                showingClusterStatus = false
                            }
                        },
                        onBackgroundCluster = backgroundCluster,
                        onCloseCluster = closeCluster
                    )
                } else if (split) {
                    if (stacked) {
                        Column(Modifier.fillMaxSize()) {
                            WorkspaceTerminal(visibleIds[primaryIndex], settings, context, { remove(visibleIds[primaryIndex]) }, Modifier.weight(1f), workspaceStartupBehavior, if (replicateInput) ::broadcastInput else null, if (replicateInput) ::runClusterAction else null, if (replicateInput) closeCluster else null, if (replicateInput) backgroundCluster else null)
                            WorkspaceTerminal(visibleIds[secondaryIndex], settings, context, { remove(visibleIds[secondaryIndex]) }, Modifier.weight(1f), workspaceStartupBehavior, if (replicateInput) ::broadcastInput else null, if (replicateInput) ::runClusterAction else null, if (replicateInput) closeCluster else null, if (replicateInput) backgroundCluster else null)
                        }
                    } else {
                        Row(Modifier.fillMaxSize()) {
                            WorkspaceTerminal(visibleIds[primaryIndex], settings, context, { remove(visibleIds[primaryIndex]) }, Modifier.weight(1f), workspaceStartupBehavior, if (replicateInput) ::broadcastInput else null, if (replicateInput) ::runClusterAction else null, if (replicateInput) closeCluster else null, if (replicateInput) backgroundCluster else null)
                            WorkspaceTerminal(visibleIds[secondaryIndex], settings, context, { remove(visibleIds[secondaryIndex]) }, Modifier.weight(1f), workspaceStartupBehavior, if (replicateInput) ::broadcastInput else null, if (replicateInput) ::runClusterAction else null, if (replicateInput) closeCluster else null, if (replicateInput) backgroundCluster else null)
                        }
                    }
                } else {
                    WorkspaceTerminal(visibleIds[primaryIndex], settings, context, { remove(visibleIds[primaryIndex]) }, Modifier.fillMaxSize(), workspaceStartupBehavior, if (replicateInput) ::broadcastInput else null, if (replicateInput) ::runClusterAction else null, if (replicateInput) closeCluster else null, if (replicateInput) backgroundCluster else null)
                }
            }
        }
        if (showStartupPrompt) {
            val remoteCount = startupConfigurations.sumOf { it.remoteActionCount }
            val skippedCount = startupConfigurations.sumOf { it.skippedLocalCount }
            AlertDialog(
                onDismissRequest = { startupChoice = false },
                title = { Text("Run cluster startup actions?") },
                text = {
                    Text(buildString {
                        append("Run $remoteCount remote startup action${if (remoteCount == 1) "" else "s"} across ${startupConfigurations.size} connection${if (startupConfigurations.size == 1) "" else "s"}.")
                        if (skippedCount > 0) append(" $skippedCount desktop-only local action${if (skippedCount == 1) "" else "s"} will be skipped.")
                    })
                },
                confirmButton = {
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                        TextButton(onClick = {
                            startupConfigurations.forEach { settings.rememberStartupActions(it.connectionUuid, it.checksum) }
                            startupChoice = true
                        }) { Text("Run and remember") }
                        TextButton(onClick = { startupChoice = true }) { Text("Run") }
                    }
                },
                dismissButton = { TextButton(onClick = { startupChoice = false }) { Text("Skip") } }
            )
        }
        if (replicateInput && failedSessionIds.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Cluster connections failed") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        failedSessionIds.forEach { id ->
                            val session = TerminalSessionManager.get(id) ?: return@forEach
                            val failure = session.connectionState.value as? ConnectionState.Failed ?: return@forEach
                            Text("${session.summary().name}: ${getErrorMessage(failure.error)}")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val retryIds = failedSessionIds
                        failedSessionIds = emptyList()
                        connectionAttemptsComplete = false
                        retryIds.forEach { TerminalSessionManager.get(it)?.connect() }
                        connectionAttempt++
                    }) { Text("Retry") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        val closeIds = failedSessionIds
                        failedSessionIds = emptyList()
                        connectionAttemptsComplete = false
                        closeIds.forEach { id ->
                            TerminalSessionManager.remove(id, context) { remove(id) }
                        }
                    }) { Text("Close tabs") }
                }
            )
        }
    }
}

@Composable
private fun ClusterStatusChipLabel(ids: List<String>) {
    var finished = 0
    ids.forEach { id ->
        val session = TerminalSessionManager.get(id) ?: return@forEach
        val state by session.connectionState.collectAsState()
        val bridge by session.bridgeSession.collectAsState()
        if (state is ConnectionState.Failed || bridge != null) finished += 1
    }
    Text("Cluster $finished/${ids.size}")
}

@Composable
private fun ClusterStatusScreen(
    ids: List<String>,
    onOpenTerminal: (String) -> Unit,
    onBackgroundCluster: () -> Unit,
    onCloseCluster: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Opening cluster", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "Terminals are being established. Open a ready session when you want to start working.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ids.forEach { id ->
            val session = TerminalSessionManager.get(id) ?: return@forEach
            ClusterStatusRow(session = session, onOpenTerminal = { onOpenTerminal(id) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = onBackgroundCluster, modifier = Modifier.weight(1f)) { Text("Background") }
            TextButton(onClick = onCloseCluster, modifier = Modifier.weight(1f)) { Text("Close cluster") }
        }
    }
}

@Composable
private fun ClusterStatusRow(session: ManagedTerminalSession, onOpenTerminal: () -> Unit) {
    val state by session.connectionState.collectAsState()
    val bridge by session.bridgeSession.collectAsState()
    val failed = state as? ConnectionState.Failed
    val ready = bridge != null
    val status = when {
        ready -> "Ready"
        failed != null -> "Failed"
        state is ConnectionState.Connected -> "Opening terminal"
        state is ConnectionState.Connecting -> "Connecting"
        else -> "Waiting"
    }
    val statusColor = when {
        ready -> StatusGreen
        failed != null -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!ready && failed == null) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                Surface(
                    modifier = Modifier.size(22.dp),
                    shape = MaterialTheme.shapes.extraSmall,
                    color = statusColor.copy(alpha = 0.18f)
                ) {}
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(session.summary().name, fontWeight = FontWeight.Medium)
                Text(
                    failed?.let { getErrorMessage(it.error) } ?: session.summary().subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(status, color = statusColor, style = MaterialTheme.typography.labelLarge)
            if (ready) TextButton(onClick = onOpenTerminal) { Text("Open") }
        }
    }
}

@Composable
private fun WorkspaceTerminal(
    id: String,
    settings: SettingsViewModel,
    context: Context,
    onRemoved: () -> Unit,
    modifier: Modifier,
    startupBehavior: String,
    inputWriter: ((ByteArray) -> Unit)?,
    actionRunner: ((JsonObject) -> Unit)?,
    closeCluster: (() -> Unit)?,
    backgroundCluster: (() -> Unit)?
) {
    val session = TerminalSessionManager.get(id) ?: return
    val workspaceVersion by settings.workspaceVersion.collectAsState()
    val connection = remember(session.connectionUuid, workspaceVersion) {
        session.connectionUuid?.let { uuid -> settings.connections().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid } }
    }
    val connectionActions = remember(connection, workspaceVersion) {
        (connection?.get(if (session.protocol == "mysql") "sql_actions" else "ssh_actions") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    }
    val remoteActions = remember(connectionActions, workspaceVersion) {
        resolveRemoteActions(settings.objectList(if (session.protocol == "mysql") "sql_actions" else "ssh_actions"), connectionActions).map { action ->
            if (session.protocol == "mysql") JsonObject(action + ("action_kind" to kotlinx.serialization.json.JsonPrimitive("sql"))) else action
        }
    }
    val startupActionPlan = remember(connection, connectionActions, workspaceVersion) {
        val selectedActions = (connection?.get("ssh_after_connection") as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
        resolveStartupActionPlan(settings.objectList("ssh_actions"), connectionActions, selectedActions)
    }
    val startupChecksum = remember(startupActionPlan) { startupActionChecksum(startupActionPlan) }
    val resolvedHost by session.resolvedHost.collectAsState()
    val commandVariables = remember(connection, session.id, resolvedHost) {
        session.sshParams?.let { params ->
            buildCommandVariables(connection, params.host, params.port, params.username, params.authentication, resolvedHost)
        }.orEmpty()
    }
    TerminalScreen(
        viewModel = session,
        onBackgroundClick = backgroundCluster ?: { TerminalSessionManager.background(id, context, onRemoved) },
        onCloseConnectionClick = closeCluster ?: { TerminalSessionManager.remove(id, context, onRemoved) },
        modifier = modifier,
        remoteActions = remoteActions,
        startupActionPlan = startupActionPlan,
        startupActionBehavior = if (inputWriter != null) "never" else startupBehavior,
        scrollOnUserInput = settings.boolean("scroll_on_keystroke", true),
        startupActionChecksum = startupChecksum,
        rememberedStartupActionChecksum = session.connectionUuid?.let(settings::rememberedStartupActions).orEmpty(),
        onRememberStartupActions = { checksum ->
            session.connectionUuid?.let { settings.rememberStartupActions(it, checksum) }
        },
        inputWriter = inputWriter,
        showConnectionFailureDialog = inputWriter == null,
        onRunRemoteAction = actionRunner,
        closeWithoutPrompt = false,
        alwaysPromptOnClose = closeCluster != null,
        commandVariables = commandVariables,
        resolveSecretPlaceholder = settings::resolveSecretPlaceholder,
        commandStaggerMs = settings.staggerMs(),
        connection = connection,
        aiConfigurations = settings.objectList("ai_configurations"),
        aiConfigurationUuid = session.aiConfigurationUuid,
        resolveAiApiKey = settings::resolveAiApiKey,
        saveAiMemory = settings::saveAiMemory
    )
}

private data class WorkspaceStartupConfiguration(
    val session: ManagedTerminalSession,
    val connectionUuid: String,
    val checksum: String,
    val rememberedChecksum: String,
    val plan: StartupActionPlan,
    val commandVariables: Map<String, String>,
    val remoteActionCount: Int,
    val skippedLocalCount: Int
)
