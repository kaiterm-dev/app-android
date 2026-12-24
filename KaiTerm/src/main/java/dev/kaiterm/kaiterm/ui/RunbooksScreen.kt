package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.automation.FleetHostResult
import dev.kaiterm.shared.automation.FleetRunEngine
import dev.kaiterm.shared.automation.FleetRunState
import dev.kaiterm.shared.automation.FleetRun
import dev.kaiterm.shared.settings.text
import dev.kaiterm.shared.actions.cleanActionOutput
import dev.kaiterm.shared.automation.resolveRunbookTargets
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import dev.kaiterm.shared.actions.buildCommandVariables
import dev.kaiterm.shared.actions.actionCommands
import dev.kaiterm.shared.actions.expandCommandVariables
import dev.kaiterm.shared.ssh.ConnectionState
import dev.kaiterm.shared.ssh.SshError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

// Wide enough that command echo/output essentially never wraps mid-token; nobody
// looks at this terminal live, so there's no real screen to fit.
private const val RUNBOOK_TERMINAL_COLUMNS = 500
private const val RUNBOOK_TERMINAL_ROWS = 50

private data class PendingHostKeyPrompt(
    val session: ManagedTerminalSession,
    val name: String,
    val fingerprint: String
)

private enum class RunbookResultPhase { Connect, Action }
private enum class RunbookResultStatus { Pending, Running, Success, Error, Skipped }

private class RunbookResultItem(
    val id: String,
    val phase: RunbookResultPhase,
    val stepId: String,
    val targetName: String,
    val label: String,
    status: RunbookResultStatus,
    message: String = ""
) {
    var status by mutableStateOf(status)
    var message by mutableStateOf(message)
}

private data class RunbookActionGroup(
    val stepId: String,
    val label: String,
    val results: List<RunbookResultItem>
)

private data class ActiveRunbookTarget(
    val key: String,
    val session: ManagedTerminalSession,
    val bridge: BridgeTerminalSession,
    val variables: Map<String, String>,
    val hostKeyWatcher: Job
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunbooksScreen(
    viewModel: SettingsViewModel,
    onBackClick: () -> Unit,
    onOpenTerminal: (String) -> Unit
) {
    val context = LocalContext.current
    val workspaceVersion by viewModel.workspaceVersion.collectAsState()
    val runbooks = remember(workspaceVersion) { viewModel.objectList("runbooks").sortedBy { it.text("name").lowercase() } }
    val sshConnections = remember(workspaceVersion) { viewModel.connections().filter { it.text("type", "ssh") == "ssh" } }
    val scope = rememberCoroutineScope()
    val resultsByRunbook = remember { mutableStateMapOf<String, SnapshotStateList<RunbookResultItem>>() }
    var runJob by remember { mutableStateOf<Job?>(null) }
    val pendingHostKeyPrompts = remember { mutableStateListOf<PendingHostKeyPrompt>() }
    var runningRunbookUuid by remember { mutableStateOf<String?>(null) }
    var pendingRunbook by remember { mutableStateOf<JsonObject?>(null) }
    var pendingOptionsRunbook by remember { mutableStateOf<JsonObject?>(null) }
    var optionsWarning by remember { mutableStateOf("") }

    fun launchRunbook(runbook: JsonObject) {
        val uuid = runbook.text("uuid")
        val results = mutableStateListOf<RunbookResultItem>()
        resultsByRunbook[uuid] = results
        val action = resolveRunbookActions(runbook, viewModel.objectList("ssh_actions")).firstOrNull()
        val engine = FleetRunEngine { state -> showFleetState(results, state, action?.text("name").orEmpty().ifBlank { "Action" }) }
        runningRunbookUuid = uuid
        runJob = scope.launch {
            try {
                engine.run(runbook, viewModel.workspaceDocument()) { connection, step, onConnected ->
                    runMobileTarget(context, viewModel, connection, step, onConnected, pendingHostKeyPrompts)
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } finally {
                runningRunbookUuid = null
                runJob = null
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Runbooks") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (runbooks.isEmpty()) {
                item {
                    SettingsSurface {
                        Text("No runbooks are configured.", style = MaterialTheme.typography.titleMedium)
                        Text("Create and edit runbooks from Settings.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(runbooks.size) { index ->
                val runbook = runbooks[index]
                RunbookRunCard(
                    runbook = runbook,
                    targetCount = resolveRunbookTargets(runbook, sshConnections).size,
                    actionCount = runbookActionCount(runbook, viewModel.objectList("ssh_actions")),
                    running = runningRunbookUuid == runbook.text("uuid"),
                    disabled = runningRunbookUuid != null,
                    results = resultsByRunbook[runbook.text("uuid")].orEmpty(),
                    onStop = { runJob?.cancel() },
                    onRun = {
                        val warnings = resolveRunbookTargets(runbook, sshConnections)
                            .flatMap { viewModel.resolveConnection(it).warnings }
                            .distinct()
                        if (warnings.isNotEmpty()) {
                            optionsWarning = "This runbook will ignore these desktop-only SSH options:\n\n${warnings.joinToString(", ")}"
                            pendingOptionsRunbook = runbook
                        } else if (resolveRunbookActions(runbook, viewModel.objectList("ssh_actions")).any { it.text("execution", "remote") == "local" }) pendingRunbook = runbook
                        else launchRunbook(runbook)
                    }
                )
            }
        }
    }
    if (optionsWarning.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { optionsWarning = ""; pendingOptionsRunbook = null },
            title = { Text("Unsupported mobile SSH options") },
            text = { Text(optionsWarning) },
            confirmButton = {
                TextButton(onClick = {
                    val runbook = pendingOptionsRunbook
                    optionsWarning = ""
                    pendingOptionsRunbook = null
                    if (runbook != null) {
                        if (resolveRunbookActions(runbook, viewModel.objectList("ssh_actions")).any { it.text("execution", "remote") == "local" }) pendingRunbook = runbook
                        else launchRunbook(runbook)
                    }
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { optionsWarning = ""; pendingOptionsRunbook = null }) { Text("Cancel") } }
        )
    }
    pendingRunbook?.let { runbook ->
        val localCount = resolveRunbookActions(runbook, viewModel.objectList("ssh_actions")).count { it.text("execution", "remote") == "local" }
        AlertDialog(
            onDismissRequest = { pendingRunbook = null },
            title = { Text("Skip local actions?") },
            text = { Text("$localCount desktop-only local runbook action${if (localCount == 1) "" else "s"} will be skipped on mobile. Continue with the remote actions?") },
            confirmButton = {
                TextButton(onClick = {
                    pendingRunbook = null
                    launchRunbook(runbook)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRunbook = null }) { Text("Cancel") }
            }
        )
    }
    pendingHostKeyPrompts.firstOrNull()?.let { pending ->
        AlertDialog(
            onDismissRequest = { pending.session.trustHostKey(false) },
            title = { Text("Verify host key") },
            text = { Text("${pending.name}\n\nThe host key fingerprint is:\n${pending.fingerprint}\n\nDo you trust this host?") },
            confirmButton = {
                Button(onClick = { pending.session.trustHostKey(true) }) { Text("Trust") }
            },
            dismissButton = {
                TextButton(onClick = { pending.session.trustHostKey(false) }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun RunbookRunCard(
    runbook: JsonObject,
    targetCount: Int,
    actionCount: Int,
    running: Boolean,
    disabled: Boolean,
    results: List<RunbookResultItem>,
    onStop: () -> Unit,
    onRun: () -> Unit
) = Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
) {
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(runbook.text("name", "Runbook").ifBlank { "Runbook" }, fontWeight = FontWeight.SemiBold)
                Text("$targetCount host${if (targetCount == 1) "" else "s"} · $actionCount action${if (actionCount == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (running) OutlinedButton(onClick = onStop) { Text("Stop") }
            else Button(onClick = onRun, enabled = !disabled && targetCount > 0) { Text("Run") }
        }
        RunbookGroupedSection(results)
    }
}

@Composable
private fun RunbookGroupedSection(results: List<RunbookResultItem>) {
    if (results.isEmpty()) return

    Spacer(Modifier.height(8.dp))
    val groups = results
        .groupBy { it.stepId }
        .map { (stepId, items) -> RunbookActionGroup(stepId, items.firstOrNull()?.label ?: "Action", items) }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }

    Text(
        runbookSummary(results),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(4.dp))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        groups.forEach { group ->
            RunbookActionGroupRow(
                group = group,
                expanded = expanded[group.stepId] ?: false,
                onToggle = { expanded[group.stepId] = !(expanded[group.stepId] ?: false) }
            )
        }
    }
}

@Composable
private fun RunbookActionGroupRow(
    group: RunbookActionGroup,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val status = aggregateRunbookStatus(group.results)
    val color = runbookStatusColor(status)
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                RunbookStatusDot(color)
                Column(Modifier.weight(1f)) {
                    Text(group.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = color)
                    Text(
                        runbookSummary(group.results),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    group.results.forEach { item ->
                        RunbookResultRow(item, showLabel = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun RunbookResultRow(item: RunbookResultItem, showLabel: Boolean = true) {
    val color = runbookStatusColor(item.status)
    var expanded by remember(item.id) { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = { expanded = !expanded }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                RunbookStatusDot(color)
                Column(Modifier.weight(1f)) {
                    Text(if (showLabel) item.label else item.targetName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = color)
                    if (showLabel) {
                        Text(item.targetName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (expanded && item.message.isNotBlank()) {
                Text(
                    runbookAnsiOutput(item.message, MaterialTheme.colorScheme.onSurface),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()).padding(8.dp),
                )
            }
        }
    }
}

private fun runbookStatusName(status: RunbookResultStatus) = when (status) {
    RunbookResultStatus.Success -> FleetRun.PASSED
    RunbookResultStatus.Error -> FleetRun.FAILED
    RunbookResultStatus.Skipped -> FleetRun.SKIPPED
    RunbookResultStatus.Running -> FleetRun.RUNNING
    RunbookResultStatus.Pending -> FleetRun.PENDING
}

private fun runbookSummary(results: List<RunbookResultItem>) = FleetRun.summary(results.map { runbookStatusName(it.status) })

private fun aggregateRunbookStatus(results: List<RunbookResultItem>): RunbookResultStatus =
    when (FleetRun.aggregate(results.map { runbookStatusName(it.status) })) {
        FleetRun.PASSED -> RunbookResultStatus.Success
        FleetRun.FAILED -> RunbookResultStatus.Error
        FleetRun.SKIPPED -> RunbookResultStatus.Skipped
        FleetRun.RUNNING -> RunbookResultStatus.Running
        else -> RunbookResultStatus.Pending
    }

@Composable
private fun RunbookStatusDot(color: Color) = Surface(
    modifier = Modifier.size(8.dp),
    shape = androidx.compose.foundation.shape.CircleShape,
    color = color,
    content = {}
)

@Composable
private fun runbookStatusColor(status: RunbookResultStatus): Color = when (status) {
    RunbookResultStatus.Pending -> MaterialTheme.colorScheme.outlineVariant
    RunbookResultStatus.Running -> MaterialTheme.colorScheme.primary
    RunbookResultStatus.Success -> Color(0xFF57E389)
    RunbookResultStatus.Error -> Color(0xFFF85149)
    RunbookResultStatus.Skipped -> Color(0xFFD29922)
}

private fun runbookRowStatus(status: String) = when (status) {
    FleetRun.PASSED -> RunbookResultStatus.Success
    FleetRun.FAILED -> RunbookResultStatus.Error
    FleetRun.SKIPPED -> RunbookResultStatus.Skipped
    FleetRun.RUNNING -> RunbookResultStatus.Running
    else -> RunbookResultStatus.Pending
}

/** Shows the shared engine's state as the screen's rows: a Connection group and the action's group, one row per host. */
private fun showFleetState(results: SnapshotStateList<RunbookResultItem>, state: FleetRunState, actionLabel: String) {
    val rows = state.connectionResults().mapIndexed { index, result ->
        RunbookResultItem("connect:$index", RunbookResultPhase.Connect, "connect", result.name, "Connection", runbookRowStatus(result.status), result.details())
    } + state.results.mapIndexed { index, result ->
        RunbookResultItem("action:$index", RunbookResultPhase.Action, "action", result.name, actionLabel, runbookRowStatus(result.status), result.details())
    }
    results.clear()
    results.addAll(rows)
}

/** One host of a run: connect, run the action, close. The same steps as the desktop's per-host run. */
private suspend fun runMobileTarget(
    context: android.content.Context,
    viewModel: SettingsViewModel,
    connection: JsonObject,
    action: JsonObject,
    onConnected: () -> Unit,
    pendingHostKeyPrompts: SnapshotStateList<PendingHostKeyPrompt>
): FleetHostResult {
    if (action.text("execution", "remote") == "local") return FleetRunEngine.localOnly()
    val (target, failure) = connectMobileRunbookTarget(context, viewModel, connection, pendingHostKeyPrompts)
    if (target == null) return FleetRunEngine.notConnected(failure)
    try {
        onConnected()
        return runMobileAction(target, action, viewModel)
    } finally {
        withContext(NonCancellable) { closeRunbookTargets(listOf(target), pendingHostKeyPrompts) }
    }
}

private suspend fun connectMobileRunbookTarget(
    context: android.content.Context,
    viewModel: SettingsViewModel,
    connection: JsonObject,
    pendingHostKeyPrompts: SnapshotStateList<PendingHostKeyPrompt>
): Pair<ActiveRunbookTarget?, String> {
    val key = runbookTargetKey(connection)
    val name = runbookTargetName(connection)
    val resolution = viewModel.resolveConnection(connection)
    val params = resolution.terminalParams
    if (resolution.error != null || params == null) return null to (resolution.error ?: "Not an SSH terminal connection.")

    val session = ManagedTerminalSession(
        context = context.applicationContext,
        protocol = "ssh",
        connectionUuid = resolution.connectionUuid,
        name = name,
        subtitle = "${params.username}@${params.host}:${params.port}",
        sshParams = params,
        runStartupActions = false
    )
    val hostKeyWatcher = CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
        session.hostKeyFingerprint.collect { fingerprint ->
            pendingHostKeyPrompts.removeAll { it.session === session }
            if (fingerprint != null) {
                pendingHostKeyPrompts.add(PendingHostKeyPrompt(session, name, fingerprint))
            }
        }
    }

    return try {
        session.connect()
        val bridge = waitForRunbookTerminal(session)
        if (bridge == null) {
            val state = session.connectionState.value
            val error = if (state is ConnectionState.Failed) formatRunbookSshError(state.error) else "Terminal did not become ready."
            hostKeyWatcher.cancel()
            pendingHostKeyPrompts.removeAll { it.session === session }
            session.disconnect()
            return null to error
        }

        bridge.updateSize(RUNBOOK_TERMINAL_COLUMNS, RUNBOOK_TERMINAL_ROWS)
        ActiveRunbookTarget(
            key = key,
            session = session,
            bridge = bridge,
            variables = buildCommandVariables(connection, params.host, params.port, params.username, params.authentication, session.resolvedHost.value),
            hostKeyWatcher = hostKeyWatcher
        ) to ""
    } catch (error: Throwable) {
        hostKeyWatcher.cancel()
        pendingHostKeyPrompts.removeAll { it.session === session }
        session.disconnect()
        if (error is kotlinx.coroutines.CancellationException) throw error
        null to (error.message ?: "Could not connect to this host.")
    }
}

private suspend fun runMobileAction(target: ActiveRunbookTarget, action: JsonObject, viewModel: SettingsViewModel): FleetHostResult {
    val commands = runCatching { expandCommandVariables(action.rbStrings("commands"), target.variables, viewModel::resolveSecretPlaceholder) }
        .getOrElse { return FleetRunEngine.actionFailed("", it.message ?: "This action could not be prepared.") }
    if (commands.isEmpty()) return FleetRunEngine.passed("")
    val baseline = target.bridge.transcriptPosition()
    return try {
        val result = runRemoteActionForResult(
            session = target.bridge,
            action = action,
            variables = target.variables,
            resolveSecretPlaceholder = viewModel::resolveSecretPlaceholder,
            commandStaggerMs = viewModel.staggerMs()
        )
        val output = cleanActionOutput(result.output, commands).takeLast(8000)
        if (result.exitCode == 0 && result.error.isBlank()) FleetRunEngine.passed(output)
        else FleetRunEngine.actionFailed(output, result.error.ifBlank { "Command exited with code ${result.exitCode}." })
    } catch (error: Throwable) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        FleetRunEngine.actionFailed(cleanActionOutput(target.bridge.transcriptSince(baseline), commands).takeLast(8000), error.message ?: "Command failed before the shell prompt returned.")
    }
}

private suspend fun closeRunbookTargets(
    targets: List<ActiveRunbookTarget>,
    pendingHostKeyPrompts: SnapshotStateList<PendingHostKeyPrompt>
) {
    targets.forEach { target ->
        target.hostKeyWatcher.cancel()
        pendingHostKeyPrompts.removeAll { it.session === target.session }
        target.bridge.close()
        target.session.disconnect()
    }
}

private suspend fun waitForRunbookTerminal(session: ManagedTerminalSession): BridgeTerminalSession? =
    withTimeoutOrNull<BridgeTerminalSession?>(120_000) {
        while (true) {
            val bridge = session.bridgeSession.value
            if (bridge != null && session.connectionState.value is ConnectionState.Connected) return@withTimeoutOrNull bridge
            if (session.connectionState.value is ConnectionState.Failed) return@withTimeoutOrNull null
            delay(100)
        }
        null
    }

private fun formatRunbookSshError(error: SshError): String = when (error) {
    SshError.InvalidInput -> "Invalid SSH connection settings."
    SshError.DnsFailure -> "DNS lookup failed."
    is SshError.ConnectionFailed -> error.message ?: "Could not connect to this host."
    is SshError.AuthenticationFailed -> error.message ?: "Authentication failed."
    SshError.HostKeyMismatch -> "Host key verification failed."
    is SshError.Unknown -> error.message
}

private fun resolveRunbookActions(runbook: JsonObject, actions: List<JsonObject>): List<JsonObject> {
    val byUuid = actions.associateBy { it.text("uuid") }
    return listOfNotNull(byUuid[runbook.text("action_uuid")])
}

private fun runbookActionCount(runbook: JsonObject, actions: List<JsonObject>): Int =
    resolveRunbookActions(runbook, actions).size

private fun runbookTargetKey(connection: JsonObject): String =
    connection.text("uuid", connection.text("host", connection.text("name", "host"))).ifBlank { "host" }

private fun runbookTargetName(connection: JsonObject): String =
    connection.text("name", connection.text("host")).ifBlank { "SSH host" }




private val ansiSgrRegex = Regex("\u001B\\[([0-9;]*)m")
private val ansiControlRegex = Regex("\u001B\\[[0-?]*[ -/]*[@-~]")

private fun runbookAnsiOutput(value: String, defaultColor: Color): AnnotatedString {
    val builder = AnnotatedString.Builder()
    var index = 0
    var currentColor = defaultColor

    for (match in ansiSgrRegex.findAll(value)) {
        if (match.range.first > index) {
            builder.pushStyle(SpanStyle(color = currentColor))
            builder.append(value.substring(index, match.range.first))
            builder.pop()
        }

        currentColor = applyRunbookAnsiSgr(match.groupValues[1], currentColor, defaultColor)
        index = match.range.last + 1
    }

    if (index < value.length) {
        builder.pushStyle(SpanStyle(color = currentColor))
        builder.append(ansiControlRegex.replace(value.substring(index), ""))
        builder.pop()
    }

    return builder.toAnnotatedString()
}

private fun applyRunbookAnsiSgr(codesText: String, currentColor: Color, defaultColor: Color): Color {
    val codes = codesText.split(';').mapNotNull { it.toIntOrNull() }.ifEmpty { listOf(0) }
    var color = currentColor
    var bright = false

    for (code in codes) {
        when (code) {
            0 -> {
                color = defaultColor
                bright = false
            }
            1 -> bright = true
            22 -> bright = false
            39 -> color = defaultColor
            in 30..37 -> color = runbookAnsiColor(code - 30, bright)
            in 90..97 -> color = runbookAnsiColor(code - 90, true)
        }
    }

    return color
}

private fun runbookAnsiColor(index: Int, bright: Boolean): Color = when (index) {
    0 -> if (bright) Color(0xFF74808B) else Color(0xFF101214)
    1 -> if (bright) Color(0xFFFF8787) else Color(0xFFFF6B6B)
    2 -> if (bright) Color(0xFF69F0AE) else Color(0xFF57E389)
    3 -> if (bright) Color(0xFFFFE08A) else Color(0xFFFFD166)
    4 -> if (bright) Color(0xFF9BB8FF) else Color(0xFF7AA2FF)
    5 -> if (bright) Color(0xFFE0A3FF) else Color(0xFFD183FF)
    6 -> if (bright) Color(0xFF72EFDD) else Color(0xFF4DD4D4)
    else -> if (bright) Color(0xFFFFFFFF) else Color(0xFFD9DEE4)
}
private fun JsonObject.rbStrings(key: String) = if (key == "commands") actionCommands().map { it.command }
else (this[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
