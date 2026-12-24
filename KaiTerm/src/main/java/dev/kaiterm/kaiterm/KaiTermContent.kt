package dev.kaiterm.kaiterm

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import dev.kaiterm.kaiterm.ui.*
import dev.kaiterm.kaiterm.ui.theme.KaiTermTheme
import dev.kaiterm.kaiterm.sync.SyncViewModel
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import dev.kaiterm.kaiterm.settings.ConnectionResolution
import dev.kaiterm.shared.actions.buildCommandVariables
import dev.kaiterm.shared.actions.resolveRemoteActions
import dev.kaiterm.shared.actions.resolveStartupActionPlan
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Composable
internal fun KaiTermContent(activity: MainActivity) {
    val appSettingsViewModel = viewModel<SettingsViewModel>()
    val appSyncViewModel = viewModel<SyncViewModel>()
    val appConfig by appSettingsViewModel.config.collectAsState()
    val syncConflictPending by appSettingsViewModel.syncConflictPending.collectAsState()
    val syncConflictBusy by appSettingsViewModel.syncConflictBusy.collectAsState()
    val accentColor = remember(appConfig) {
        parseAccentColor(appConfig["accent_color"]?.jsonPrimitive?.contentOrNull)
    }
    // Dismissing the dialog defers the decision; the conflict stays pending and the dialog returns on resume.
    var syncConflictDeferred by remember { mutableStateOf(false) }
    KaiTermTheme(accentColor = accentColor) {
        if (syncConflictPending && !syncConflictDeferred) {
            AlertDialog(
                onDismissRequest = { syncConflictDeferred = true },
                title = { Text("Cloud Sync Conflict") },
                text = { Text("Cloud settings changed before this device finished uploading. Choose which configuration should win now.") },
                confirmButton = { TextButton(onClick = { appSettingsViewModel.resolveSyncConflict(downloadCloud = false) }, enabled = !syncConflictBusy) { Text("Upload Current Config") } },
                dismissButton = { TextButton(onClick = { appSettingsViewModel.resolveSyncConflict(downloadCloud = true) }, enabled = !syncConflictBusy) { Text("Download Cloud Config") } }
            )
        }
        UpdatePrompt()
        SyncLifecycle(appSettingsViewModel, activity.lifecycle) {
            syncConflictDeferred = false
        }
        var loading by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) {
            delay(900)
            loading = false
        }

        if (loading) {
            KaiTermSplashScreen()
            return@KaiTermTheme
        }

        val navigationState = rememberNavigationState(
            startRoute = KaiTermNavKey.Main,
            topLevelRoutes = setOf(KaiTermNavKey.Main)
        )
        val navigator = remember { Navigator(navigationState) }
        val context = LocalContext.current
        var optionsWarning by remember { mutableStateOf("") }
        var pendingConnectionOpen by remember { mutableStateOf<(() -> Unit)?>(null) }
        var pendingConnectionRemember by remember { mutableStateOf<(() -> Unit)?>(null) }
        var connectionError by remember { mutableStateOf("") }

        fun clearOptionsWarning() {
            optionsWarning = ""
            pendingConnectionOpen = null
            pendingConnectionRemember = null
        }

        fun connectionName(connection: JsonObject?, fallback: String): String =
            connection?.get("name")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
                ?: connection?.get("host")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf(String::isNotBlank)
                ?: fallback

        fun openManagedTerminal(
            settingsViewModel: SettingsViewModel,
            connection: JsonObject?,
            resolution: ConnectionResolution,
            aiConfigurationUuid: String? = null
        ) {
            resolution.error?.let {
                connectionError = it
                return
            }
            val open = {
                val session = when {
                    resolution.databaseParams != null -> TerminalSessionManager.createDatabase(
                        context, resolution.databaseParams, resolution.connectionUuid,
                        connectionName(connection, resolution.databaseParams.host)
                    )
                    resolution.terminalParams != null -> TerminalSessionManager.createSsh(
                        context = context,
                        params = resolution.terminalParams,
                        connectionUuid = resolution.connectionUuid,
                        name = connectionName(connection, resolution.terminalParams.host),
                        aiConfigurationUuid = aiConfigurationUuid
                    )
                    else -> null
                }
                resolution.connectionUuid?.let(settingsViewModel::markConnectionUsed)
                if (session != null) navigator.navigate(KaiTermNavKey.Terminal(session.id))
                else if (resolution.fileTransferParams != null) navigator.navigate(KaiTermNavKey.FileTransfer(resolution.fileTransferParams))
            }
            val warningChecksum = unsupportedOptionsChecksum(resolution)
            val alreadyAcknowledged = connection?.get("uuid")?.jsonPrimitive?.contentOrNull
                ?.let(settingsViewModel::acknowledgedOptionsWarning) == warningChecksum
            if (resolution.warnings.isNotEmpty() && !alreadyAcknowledged) {
                optionsWarning = "This connection will ignore these desktop-only SSH options:\n\n${resolution.warnings.joinToString(", ")}"
                pendingConnectionOpen = open
                pendingConnectionRemember = resolution.connectionUuid?.let { uuid ->
                    { settingsViewModel.acknowledgeOptionsWarning(uuid, warningChecksum) }
                }
            } else {
                open()
            }
        }

        fun openCluster(settingsViewModel: SettingsViewModel, cluster: JsonObject) {
            fun folderPath(value: String) = value.trim().replace('\\', '/').split('/').filter(String::isNotBlank).joinToString("/")
            val connectionIds = (cluster["connection_uuids"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty().toSet()
            val folders = (cluster["folder_paths"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }?.map(::folderPath).orEmpty()
            val connections = settingsViewModel.connections().filter { connection ->
                val uuid = connection["uuid"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val path = folderPath(connection["folder"]?.jsonPrimitive?.contentOrNull.orEmpty())
                uuid in connectionIds || folders.any { folder -> path == folder || path.startsWith("$folder/") }
            }.distinctBy { it["uuid"]?.jsonPrimitive?.contentOrNull }
            if (connections.isEmpty()) {
                connectionError = "This cluster has no available connections."
                return
            }
            val resolved = connections.map { it to settingsViewModel.resolveConnection(it) }
            resolved.firstNotNullOfOrNull { it.second.error }?.let {
                connectionError = it
                return
            }
            val terminalConnections = resolved.filter { it.second.terminalParams != null || it.second.databaseParams != null }
            if (terminalConnections.isEmpty()) {
                connectionError = "Clusters can open SSH and MySQL terminal connections only."
                return
            }
            val open = {
                val staggerMs = settingsViewModel.staggerMs()
                val ids = terminalConnections.mapIndexedNotNull { index, (connection, resolution) ->
                    if (resolution.databaseParams != null) {
                        return@mapIndexedNotNull TerminalSessionManager.createDatabase(context, resolution.databaseParams,
                            resolution.connectionUuid, connectionName(connection, resolution.databaseParams.host),
                            cluster["uuid"]?.jsonPrimitive?.contentOrNull, connectionName(cluster, "Cluster"),
                            cluster["open_mode"]?.jsonPrimitive?.contentOrNull != "tabs", connectDelayMs = index * staggerMs).id
                    }
                    val params = resolution.terminalParams ?: return@mapIndexedNotNull null
                    val session = TerminalSessionManager.createSsh(
                        context = context,
                        params = params,
                        connectionUuid = resolution.connectionUuid,
                        name = connectionName(connection, params.host),
                        clusterUuid = cluster["uuid"]?.jsonPrimitive?.contentOrNull,
                        clusterName = connectionName(cluster, "Cluster"),
                        clusterPreferSplit = cluster["open_mode"]?.jsonPrimitive?.contentOrNull != "tabs",
                        connectDelayMs = index * staggerMs
                    )
                    session.id
                }
                if (ids.isNotEmpty()) {
                    cluster["uuid"]?.jsonPrimitive?.contentOrNull?.let(settingsViewModel::markClusterUsed)
                    navigator.navigate(KaiTermNavKey.TerminalWorkspace(ids, cluster["open_mode"]?.jsonPrimitive?.contentOrNull != "tabs", replicateInput = true))
                }
            }
            val unacknowledged = terminalConnections.filter { (connection, resolution) ->
                resolution.warnings.isNotEmpty() &&
                    settingsViewModel.acknowledgedOptionsWarning(connection["uuid"]?.jsonPrimitive?.contentOrNull.orEmpty()) != unsupportedOptionsChecksum(resolution)
            }
            if (unacknowledged.isEmpty()) {
                open()
            } else {
                optionsWarning = "These cluster connections will ignore desktop-only SSH options:\n\n" +
                    unacknowledged.flatMap { (connection, resolution) -> resolution.warnings.map { "${connectionName(connection, "Connection")}: $it" } }.joinToString("\n")
                pendingConnectionOpen = open
                pendingConnectionRemember = {
                    unacknowledged.forEach { (_, resolution) ->
                        resolution.connectionUuid?.let { uuid ->
                            settingsViewModel.acknowledgeOptionsWarning(uuid, unsupportedOptionsChecksum(resolution))
                        }
                    }
                }
            }
        }

        val provider = entryProvider<NavKey> {
            entry<KaiTermNavKey.Main> {
                val settingsViewModel = viewModel<SettingsViewModel>()
                val syncState by appSyncViewModel.state.collectAsState()
                val workspaceVersion by settingsViewModel.workspaceVersion.collectAsState()
                val config by settingsViewModel.config.collectAsState()
                val openTerminals by TerminalSessionManager.summaries.collectAsState()
                val connectionCount = remember(workspaceVersion) { settingsViewModel.connections().size }
                val clusterCount = remember(workspaceVersion) { settingsViewModel.clusters().size }
                val recentConnections = remember(workspaceVersion) { settingsViewModel.recentConnections(5) }
                MainScreen(
                    connectionCount = connectionCount,
                    clusterCount = clusterCount,
                    recentConnections = recentConnections,
                    openTerminals = openTerminals,
                    aiConfigurations = settingsViewModel.objectList("ai_configurations"),
                    syncState = syncState,
                    connectionConfig = config,
                    showConnectionHost = config["show_connection_host"]?.jsonPrimitive?.booleanOrNull != false,
                    onConnectClick = { navigator.navigate(KaiTermNavKey.Connect()) },
                    onClusterClick = { navigator.navigate(KaiTermNavKey.NewCluster()) },
                    onLocalTerminalClick = { navigator.navigate(KaiTermNavKey.LocalTerminal) },
                    onOpenTerminalClick = { selected ->
                        val summary = openTerminals.firstOrNull { it.id == selected }
                        if (summary?.clusterUuid != null) {
                            navigator.navigate(KaiTermNavKey.TerminalWorkspace(TerminalSessionManager.clusterSessionIds(summary.clusterUuid), summary.clusterPreferSplit, replicateInput = true))
                        } else {
                            navigator.navigate(KaiTermNavKey.TerminalWorkspace(listOf(selected)))
                        }
                    },
                    onCloseTerminalClick = { selected ->
                        val clusterUuid = openTerminals.firstOrNull { it.id == selected }?.clusterUuid
                        val ids = clusterUuid?.let(TerminalSessionManager::clusterSessionIds) ?: listOf(selected)
                        ids.forEach { TerminalSessionManager.remove(it, activity) }
                    },
                    onRecentConnectionClick = { uuid ->
                        val connection = settingsViewModel.connections().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }
                        val cluster = settingsViewModel.clusters().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }
                        val resolution = connection?.let(settingsViewModel::resolveConnection)
                        if (connection != null && resolution != null) {
                            openManagedTerminal(settingsViewModel, connection, resolution)
                        } else if (cluster != null) openCluster(settingsViewModel, cluster)
                    },
                    onRecentConnectionOpenWithAi = { uuid, aiConfigurationUuid ->
                        val connection = settingsViewModel.connections().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }
                        val resolution = connection?.let(settingsViewModel::resolveConnection)
                        if (connection != null && resolution != null) {
                            openManagedTerminal(settingsViewModel, connection, resolution, aiConfigurationUuid)
                        }
                    },
                    onRecentConnectionEdit = { uuid ->
                        if (settingsViewModel.clusters().any { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }) navigator.navigate(KaiTermNavKey.NewCluster(uuid))
                        else navigator.navigate(KaiTermNavKey.Connect(uuid))
                    },
                    onRecentConnectionClone = { uuid ->
                        if (settingsViewModel.clusters().any { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }) navigator.navigate(KaiTermNavKey.NewCluster(uuid, true))
                        else navigator.navigate(KaiTermNavKey.Connect(uuid, true))
                    },
                    onRecentConnectionDelete = { uuid ->
                        if (settingsViewModel.clusters().any { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }) settingsViewModel.deleteCluster(uuid)
                        else settingsViewModel.deleteConnection(uuid)
                    },
                    onFleetbookClick = { navigator.navigate(KaiTermNavKey.Fleetbook) },
                    onRunbooksClick = { navigator.navigate(KaiTermNavKey.Runbooks) },
                    onSettingsClick = { navigator.navigate(KaiTermNavKey.Settings) },
                    onSyncClick = appSyncViewModel::syncNow,
                    onSyncSettingsClick = { navigator.navigate(KaiTermNavKey.Sync) }
                )
            }
            entry<KaiTermNavKey.LocalTerminal> {
                val settingsViewModel = viewModel<SettingsViewModel>()
                LocalTerminalScreen(
                    onCloseClick = { navigator.goBack() },
                    scrollOnUserInput = settingsViewModel.boolean("scroll_on_keystroke", true)
                )
            }
            entry<KaiTermNavKey.Connect> { key ->
                val settingsViewModel = viewModel<SettingsViewModel>()
                ConnectionScreen(
                    viewModel = settingsViewModel,
                    connectionUuid = key.uuid,
                    clone = key.clone,
                    onBackClick = { navigator.goBack() },
                    onOpenResolvedConnection = { resolution ->
                        val connection = resolution.connectionUuid?.let { uuid ->
                            settingsViewModel.connections().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }
                        }
                        openManagedTerminal(settingsViewModel, connection, resolution)
                    }
                )
            }
            entry<KaiTermNavKey.Terminal> { key ->
                val settingsViewModel = viewModel<SettingsViewModel>()
                val workspaceVersion by settingsViewModel.workspaceVersion.collectAsState()
                val session = remember(key.sessionId) { TerminalSessionManager.get(key.sessionId) }
                if (session == null) {
                    LaunchedEffect(key.sessionId) { navigator.goBack() }
                    return@entry
                }
                val connection = remember(session.connectionUuid, workspaceVersion) {
                    session.connectionUuid?.let { uuid -> settingsViewModel.connections().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid } }
                }
                val remoteActions = remember(connection, workspaceVersion) {
                    val connectionActions = (connection?.get("ssh_actions") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                    resolveRemoteActions(settingsViewModel.objectList("ssh_actions"), connectionActions)
                }
                val startupActionPlan = remember(connection, workspaceVersion, session.protocol) {
                    val connectionActions = (connection?.get("ssh_actions") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                    val selectedActions = (connection?.get("ssh_after_connection") as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                    resolveStartupActionPlan(settingsViewModel.objectList("ssh_actions"), connectionActions, selectedActions)
                }
                val resolvedHost by session.resolvedHost.collectAsState()
                val commandVariables = remember(connection, session.id, resolvedHost) {
                    session.sshParams?.let { params ->
                        buildCommandVariables(connection, params.host, params.port, params.username, params.authentication, resolvedHost)
                    } ?: emptyMap()
                }
                val startupChecksum = remember(startupActionPlan) { startupActionChecksum(startupActionPlan) }

                TerminalScreen(
                    viewModel = session,
                    onBackgroundClick = {
                        TerminalSessionManager.background(session.id, context) { navigator.goBack() }
                    },
                    onCloseConnectionClick = { TerminalSessionManager.remove(session.id, context) { navigator.goBack() } },
                    remoteActions = remoteActions,
                    startupActionPlan = startupActionPlan,
                    startupActionBehavior = settingsViewModel.text("mobile_after_connection_actions", "ask"),
                    scrollOnUserInput = settingsViewModel.boolean("scroll_on_keystroke", true),
                    startupActionChecksum = startupChecksum,
                    rememberedStartupActionChecksum = session.connectionUuid?.let(settingsViewModel::rememberedStartupActions).orEmpty(),
                    onRememberStartupActions = { checksum ->
                        session.connectionUuid?.let { settingsViewModel.rememberStartupActions(it, checksum) }
                    },
                    commandVariables = commandVariables,
                    resolveSecretPlaceholder = settingsViewModel::resolveSecretPlaceholder,
                    commandStaggerMs = settingsViewModel.staggerMs(),
                    connection = connection,
                    aiConfigurations = settingsViewModel.objectList("ai_configurations"),
                    aiConfigurationUuid = session.aiConfigurationUuid,
                    resolveAiApiKey = settingsViewModel::resolveAiApiKey,
                    saveAiMemory = settingsViewModel::saveAiMemory
                )
            }
            entry<KaiTermNavKey.TerminalWorkspace> { key ->
                TerminalWorkspaceScreen(
                    sessionIds = key.sessionIds,
                    preferSplit = key.preferSplit,
                    replicateInput = key.replicateInput,
                    settings = viewModel<SettingsViewModel>(),
                    context = context,
                    onEmpty = { navigator.goBack() }
                )
            }
            entry<KaiTermNavKey.FileTransfer> { key ->
                val transferViewModel: FileTransferViewModel = viewModel()

                LaunchedEffect(key.params) {
                    if (transferViewModel.state.value is FileTransferState.Disconnected) {
                        transferViewModel.connect(key.params)
                    }
                }

                FileTransferScreen(
                    viewModel = transferViewModel,
                    params = key.params,
                    onCloseClick = {
                        transferViewModel.close { navigator.goBack() }
                    }
                )
            }
            entry<KaiTermNavKey.Settings> {
                SettingsScreen(
                    onBackClick = { navigator.goBack() },
                    onAppearanceClick = { navigator.navigate(KaiTermNavKey.AppearanceSettings) },
                    onTerminalClick = { navigator.navigate(KaiTermNavKey.TerminalSettings) },
                    onConnectionClick = { navigator.navigate(KaiTermNavKey.ConnectionSettings) },
                    onSecretsClick = { navigator.navigate(KaiTermNavKey.SecretsSettings) },
                    onSshClick = { navigator.navigate(KaiTermNavKey.SshSettings) },
                    onSftpClick = { navigator.navigate(KaiTermNavKey.SftpSettings) },
                    onDatabaseClick = { navigator.navigate(KaiTermNavKey.DatabaseSettings) },
                    onSqlActionsClick = { navigator.navigate(KaiTermNavKey.SqlActionsSettings) },
                    onFtpClick = { navigator.navigate(KaiTermNavKey.FtpSettings) },
                    onActionsClick = { navigator.navigate(KaiTermNavKey.ActionsSettings) },
                    onTunnelsClick = { navigator.navigate(KaiTermNavKey.TunnelsSettings) },
                    onRunbooksClick = { navigator.navigate(KaiTermNavKey.RunbooksSettings) },
                    onAiClick = { navigator.navigate(KaiTermNavKey.AiSettings) },
                    onVariablesClick = { navigator.navigate(KaiTermNavKey.Variables) },
                    onAboutClick = { navigator.navigate(KaiTermNavKey.About) },
                    onSyncClick = { navigator.navigate(KaiTermNavKey.Sync) }
                )
            }
            entry<KaiTermNavKey.Runbooks> {
                RunbooksScreen(
                    viewModel = viewModel<SettingsViewModel>(),
                    onBackClick = { navigator.goBack() },
                    onOpenTerminal = { navigator.navigate(KaiTermNavKey.Terminal(it)) }
                )
            }
            entry<KaiTermNavKey.AppearanceSettings> {
                AppearanceSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.TerminalSettings> {
                TerminalSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.ConnectionSettings> {
                ConnectionSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.SecretsSettings> {
                SecretsSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.SshSettings> {
                SshSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.SftpSettings> {
                SftpSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.DatabaseSettings> {
                DatabaseSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.SqlActionsSettings> {
                ActionsSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack, sql = true)
            }
            entry<KaiTermNavKey.FtpSettings> {
                FtpSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.ActionsSettings> {
                ActionsSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.TunnelsSettings> {
                TunnelsSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.RunbooksSettings> {
                RunbooksSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.AiSettings> {
                AiSettingsScreen(viewModel<SettingsViewModel>(), navigator::goBack)
            }
            entry<KaiTermNavKey.Variables> {
                VariablesScreen(navigator::goBack)
            }
            entry<KaiTermNavKey.About> {
                AboutScreen(navigator::goBack) { url -> activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
            entry<KaiTermNavKey.NewCluster> { key ->
                NewClusterScreen(viewModel<SettingsViewModel>(), key.uuid, key.clone, onBackClick = { navigator.goBack() })
            }
            entry<KaiTermNavKey.Fleetbook> {
                val settingsViewModel = viewModel<SettingsViewModel>()
                FleetbookScreen(
                    viewModel = settingsViewModel,
                    onBackClick = { navigator.goBack() },
                    onAddConnection = { navigator.navigate(KaiTermNavKey.Connect()) },
                    onAddCluster = { navigator.navigate(KaiTermNavKey.NewCluster()) },
                    onEditConnection = { navigator.navigate(KaiTermNavKey.Connect(it)) },
                    onCloneConnection = { navigator.navigate(KaiTermNavKey.Connect(it, true)) },
                    onEditCluster = { navigator.navigate(KaiTermNavKey.NewCluster(it)) },
                    onCloneCluster = { navigator.navigate(KaiTermNavKey.NewCluster(it, true)) },
                    onOpenCluster = { openCluster(settingsViewModel, it) },
                    onOpenResolvedConnection = { resolution, aiConfigurationUuid ->
                        val connection = resolution.connectionUuid?.let { uuid ->
                            settingsViewModel.connections().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }
                        }
                        openManagedTerminal(settingsViewModel, connection, resolution, aiConfigurationUuid)
                    }
                )
            }
            entry<KaiTermNavKey.Sync> {
                SyncScreen(
                    viewModel = appSyncViewModel,
                    onBackClick = { navigator.goBack() },
                    openBrowser = { url -> activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            NavDisplay(
                entries = navigationState.toEntries(provider),
                transitionSpec = {
                    fadeIn(tween(50)) togetherWith fadeOut(tween(50))
                },
                popTransitionSpec = {
                    fadeIn(tween(50)) togetherWith fadeOut(tween(50))
                },
                predictivePopTransitionSpec = { _ ->
                    fadeIn(tween(50)) togetherWith fadeOut(tween(50))
                },
                onBack = { navigator.goBack() }
            )
        }
        if (optionsWarning.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { clearOptionsWarning() },
                title = { Text("Unsupported mobile SSH options") },
                text = { Text(optionsWarning) },
                confirmButton = {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = {
                            val open = pendingConnectionOpen
                            val remember = pendingConnectionRemember
                            clearOptionsWarning()
                            remember?.invoke()
                            open?.invoke()
                        }) { Text("Connect and remember") }
                        TextButton(onClick = {
                            val open = pendingConnectionOpen
                            clearOptionsWarning()
                            open?.invoke()
                        }) { Text("Connect") }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { clearOptionsWarning() }) { Text("Cancel") }
                }
            )
        }
        if (connectionError.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { connectionError = "" },
                title = { Text("Connection failed") },
                text = { Text(connectionError) },
                confirmButton = { TextButton(onClick = { connectionError = "" }) { Text("OK") } }
            )
        }
    }
}
