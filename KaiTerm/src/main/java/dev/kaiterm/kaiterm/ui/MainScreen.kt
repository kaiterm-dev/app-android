package dev.kaiterm.kaiterm.ui

import dev.kaiterm.kaiterm.ui.theme.StatusGreen
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.ui.theme.KaiTermTheme
import dev.kaiterm.shared.sync.SyncUiState
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import dev.kaiterm.shared.connection.displayHost

internal fun displayConnectionHost(host: String): String =
    displayHost(host) + if (host.split(',').count { it.isNotBlank() } > 1) " +" else ""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    connectionCount: Int,
    clusterCount: Int,
    recentConnections: List<JsonObject>,
    openTerminals: List<OpenTerminalSummary> = emptyList(),
    aiConfigurations: List<JsonObject> = emptyList(),
    syncState: SyncUiState = SyncUiState(),
    connectionConfig: JsonObject = JsonObject(emptyMap()),
    showConnectionHost: Boolean = true,
    onConnectClick: () -> Unit,
    onClusterClick: () -> Unit,
    onLocalTerminalClick: () -> Unit,
    onOpenTerminalClick: (String) -> Unit,
    onCloseTerminalClick: (String) -> Unit,
    onRecentConnectionClick: (String) -> Unit,
    onRecentConnectionOpenWithAi: (String, String) -> Unit,
    onRecentConnectionEdit: (String) -> Unit,
    onRecentConnectionClone: (String) -> Unit,
    onRecentConnectionDelete: (String) -> Unit,
    onFleetbookClick: () -> Unit,
    onRunbooksClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onSyncClick: () -> Unit,
    onSyncSettingsClick: () -> Unit
) {
    var deleteTarget by remember { mutableStateOf<JsonObject?>(null) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KaiTermMark(size = 34.dp)
                        Column(modifier = Modifier.padding(start = 10.dp)) {
                            Text("KaiTerm", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Mobile workspace",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onLocalTerminalClick) {
                        Icon(Icons.Rounded.Terminal, contentDescription = "Open local terminal", tint = MaterialTheme.colorScheme.primary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Quick start", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Create entries when you need them. Open saved hosts from recent connections or Fleetbook.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                )
            }
            if (openTerminals.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text("Open terminals", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f))
                    ) {
                        Column {
                            openTerminals.forEachIndexed { index, terminal ->
                                OpenTerminalRow(
                                    terminal = terminal,
                                    showHost = showConnectionHost,
                                    showType = connectionConfig["show_connection_type"]?.jsonPrimitive?.booleanOrNull != false,
                                    typeColor = if (connectionConfig["tree_colors_enabled"]?.jsonPrimitive?.booleanOrNull != false) {
                                        parseAccentColor(connectionConfig["tree_color_${terminal.protocol}"]?.jsonPrimitive?.contentOrNull, MaterialTheme.colorScheme.primary)
                                    } else MaterialTheme.colorScheme.primary,
                                    onClick = { onOpenTerminalClick(terminal.id) },
                                    onClose = { onCloseTerminalClick(terminal.id) }
                                )
                                if (index != openTerminals.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
            if (recentConnections.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    Text("Recent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column {
                            recentConnections.forEachIndexed { index, connection ->
                                RecentConnectionRow(
                                    connection = connection,
                                    showType = connectionConfig["show_connection_type"]?.jsonPrimitive?.booleanOrNull != false,
                                    showHost = showConnectionHost,
                                    typeColor = if (connectionConfig["tree_colors_enabled"]?.jsonPrimitive?.booleanOrNull != false) {
                                        parseAccentColor(connectionConfig["tree_color_${if (connection.msText("_recent_kind") == "cluster") "cluster" else connection.msText("type", "ssh")}"]?.jsonPrimitive?.contentOrNull, MaterialTheme.colorScheme.primary)
                                    } else MaterialTheme.colorScheme.primary,
                                    onClick = { onRecentConnectionClick(connection.msText("uuid")) },
                                    aiConfigurations = aiConfigurations,
                                    onOpenWithAi = { aiConfigurationUuid -> onRecentConnectionOpenWithAi(connection.msText("uuid"), aiConfigurationUuid) },
                                    onEdit = { onRecentConnectionEdit(connection.msText("uuid")) },
                                    onClone = { onRecentConnectionClone(connection.msText("uuid")) },
                                    onDelete = { deleteTarget = connection }
                                )
                                if (index != recentConnections.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                Text("Workspace", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            item {
                FleetbookCard(
                    connectionCount = connectionCount,
                    clusterCount = clusterCount,
                    onClick = onFleetbookClick
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    CompactActionCard(
                        title = "New connection",
                        icon = Icons.Rounded.Add,
                        onClick = onConnectClick,
                        modifier = Modifier.weight(1f)
                    )
                    CompactActionCard(
                        title = "New cluster",
                        icon = Icons.Rounded.Groups,
                        accent = ClusterAccent,
                        onClick = onClusterClick,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    HomeFooterButton("Runbooks", "Run", Icons.Rounded.Checklist, Modifier.weight(1f), onClick = onRunbooksClick)
                    HomeFooterButton("Settings", "Configure", Icons.Rounded.Settings, Modifier.weight(1f), onClick = onSettingsClick)
                    HomeFooterButton(
                        title = "Sync now",
                        status = syncState.homeSyncStatus(),
                        icon = Icons.Rounded.Sync,
                        modifier = Modifier.weight(1f),
                        accent = syncState.homeSyncColor(),
                        onClick = {
                            if (!syncState.homeSyncOpensSettings()) {
                                if (!syncState.busy) onSyncClick()
                            } else {
                                onSyncSettingsClick()
                            }
                        }
                    )
                }
            }
        }
    }
    deleteTarget?.let { connection ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete connection?") },
            text = { Text("This removes ${connection.msText("name", connection.msText("host", "this connection"))} from local settings and from the next uploaded settings document.") },
            confirmButton = {
                Button(onClick = {
                    onRecentConnectionDelete(connection.msText("uuid"))
                    deleteTarget = null
                }) {
                    Text("Delete")
                }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun HomeFooterButton(
    title: String,
    status: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.heightIn(min = 84.dp).clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent)
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(status, style = MaterialTheme.typography.labelSmall, color = accent, maxLines = 1)
        }
    }
}

private fun SyncUiState.homeSyncConfigured() = signedIn && hasStoredPassphrase
internal fun SyncUiState.homeSyncOpensSettings() = isError || !homeSyncConfigured()
private fun SyncUiState.homeSyncStatus() = when {
    busy -> "Syncing…"
    isError -> "Error"
    !signedIn -> "Sign in"
    !hasStoredPassphrase -> "Set up"
    else -> "Up to date"
}

@Composable
private fun SyncUiState.homeSyncColor() = when {
    isError -> MaterialTheme.colorScheme.error
    signedIn && hasStoredPassphrase -> StatusGreen
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OpenTerminalRow(terminal: OpenTerminalSummary, showHost: Boolean, showType: Boolean, typeColor: Color, onClick: () -> Unit, onClose: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClickLabel = "Show actions", onLongClick = { menu = true })
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (terminal.protocol in setOf("sftp", "ftp")) Icons.Rounded.Folder else Icons.Rounded.Terminal,
                contentDescription = null,
                tint = typeColor,
                modifier = Modifier.padding(10.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(terminal.name, fontWeight = FontWeight.Medium)
                if (showHost && terminal.host.isNotBlank()) {
                    Text(displayConnectionHost(terminal.host), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (showType) {
                Text(terminal.protocol.uppercase(), style = MaterialTheme.typography.labelMedium, color = typeColor, fontWeight = FontWeight.SemiBold)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Close connection") }, onClick = { menu = false; onClose() })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactActionCard(
    title: String,
    icon: ImageVector,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = 72.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = MaterialTheme.shapes.medium, color = accent.copy(alpha = 0.14f)) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.padding(8.dp))
            }
            Text(title, modifier = Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun FleetbookCard(connectionCount: Int, clusterCount: Int, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f))
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)) {
                Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(12.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Fleetbook", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "$connectionCount connection${if (connectionCount == 1) "" else "s"} · $clusterCount cluster${if (clusterCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentConnectionRow(
    connection: JsonObject,
    showType: Boolean,
    showHost: Boolean,
    typeColor: Color,
    aiConfigurations: List<JsonObject>,
    onClick: () -> Unit,
    onOpenWithAi: (String) -> Unit,
    onEdit: () -> Unit,
    onClone: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClickLabel = "Show actions", onLongClick = { menu = true })
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                when {
                    connection.msText("_recent_kind") == "cluster" -> Icons.Rounded.Groups
                    connection.msText("type", "ssh") in setOf("sftp", "ftp") -> Icons.Rounded.Folder
                    else -> Icons.Rounded.Terminal
                },
                contentDescription = null,
                tint = typeColor,
                modifier = Modifier.padding(10.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(connection.msText("name", connection.msText("host", if (connection.msText("_recent_kind") == "cluster") "Unnamed cluster" else "Unnamed connection")), fontWeight = FontWeight.Medium)
                if (showHost && connection.msText("host").isNotBlank()) Text(displayConnectionHost(connection.msText("host")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (showType) {
                Text(if (connection.msText("_recent_kind") == "cluster") "CLUSTER" else connection.msText("type", "ssh").uppercase(), style = MaterialTheme.typography.labelMedium, color = typeColor, fontWeight = FontWeight.SemiBold)
            }
        }
        ConnectionActionsMenu(
            expanded = menu,
            aiEnabled = connection.msText("_recent_kind") != "cluster" && connection.msText("type", "ssh") == "ssh",
            aiConfigurations = aiConfigurations,
            onDismiss = { menu = false },
            onOpenWithAi = onOpenWithAi,
            onEdit = onEdit,
            onClone = onClone,
            onDelete = onDelete
        )
    }
}

private fun JsonObject.msText(key: String, default: String = "") = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifBlank { null } ?: default
@Preview(showBackground = true)
@Composable
private fun MainScreenPreview() {
    KaiTermTheme {
        MainScreen(
            connectionCount = 0,
            clusterCount = 0,
            recentConnections = emptyList(),
            onConnectClick = {},
            onClusterClick = {},
            onLocalTerminalClick = {},
            onOpenTerminalClick = {},
            onCloseTerminalClick = {},
            onRecentConnectionClick = {},
            onRecentConnectionOpenWithAi = { _, _ -> },
            onRecentConnectionEdit = {},
            onRecentConnectionClone = {},
            onRecentConnectionDelete = {},
            onFleetbookClick = {},
            onRunbooksClick = {},
            onSettingsClick = {},
            onSyncClick = {},
            onSyncSettingsClick = {}
        )
    }
}
