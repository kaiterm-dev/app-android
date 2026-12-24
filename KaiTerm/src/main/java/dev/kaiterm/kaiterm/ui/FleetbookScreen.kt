package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.settings.text
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.settings.ConnectionResolution
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import kotlinx.serialization.json.*

private sealed interface FleetRow {
    data class Folder(val path: String, val depth: Int) : FleetRow
    data class Connection(val value: JsonObject, val depth: Int) : FleetRow
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FleetbookScreen(
    viewModel: SettingsViewModel,
    onBackClick: () -> Unit,
    onAddConnection: () -> Unit,
    onAddCluster: () -> Unit,
    onEditConnection: (String) -> Unit,
    onCloneConnection: (String) -> Unit,
    onEditCluster: (String) -> Unit,
    onCloneCluster: (String) -> Unit,
    onOpenCluster: (JsonObject) -> Unit,
    onOpenResolvedConnection: (ConnectionResolution, String?) -> Unit
) {
    val version by viewModel.workspaceVersion.collectAsState()
    val config by viewModel.config.collectAsState()
    val connections = remember(version) { viewModel.connections() }
    val clusters = remember(version) { viewModel.clusters() }
    val aiConfigurations = remember(version) { viewModel.objectList("ai_configurations") }
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var notice by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val filteredConnections = remember(connections, query) { connections.filter { it.matchesFleetQuery(query) } }
    val rows = remember(filteredConnections, expanded, query) { fleetRows(filteredConnections, expanded, query.isNotBlank()) }
    val filteredClusters = remember(clusters, connections, query) {
        clusters.filter { cluster -> cluster.matchesFleetQuery(query) || cluster.fbStrings("connection_uuids").mapNotNull { id -> connections.firstOrNull { it.text("uuid") == id } }.any { it.matchesFleetQuery(query) } }
            .sortedBy { it.text("name").lowercase() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Fleetbook") },
                navigationIcon = { IconButton(onBackClick) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    titleContentColor = MaterialTheme.colorScheme.primary,
                    navigationIconContentColor = MaterialTheme.colorScheme.primary
                )
            )
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp) { Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onAddCluster, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.Groups, null); Text("Cluster", Modifier.padding(start = 6.dp)) }
                Button(onClick = onAddConnection, modifier = Modifier.weight(1f)) { Icon(Icons.Rounded.Add, null); Text("Connection", Modifier.padding(start = 6.dp)) }
            } }
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { OutlinedTextField(query, { query = it }, label = { Text("Search connections and clusters") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, trailingIcon = if (query.isNotEmpty()) {{ IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } }} else null, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            if (notice.isNotBlank()) item { Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium) { Text(notice, Modifier.padding(12.dp)) } }
            if (connections.isEmpty() && clusters.isEmpty()) item { EmptyFleetbook(onAddConnection, onAddCluster) }
            if (rows.isNotEmpty()) item { Text("Connections", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(rows, key = { row -> when (row) { is FleetRow.Folder -> "folder:${row.path}"; is FleetRow.Connection -> "connection:${row.value.text("uuid")}" } }) { row ->
                when (row) {
                    is FleetRow.Folder -> FolderRow(row.path, row.depth, query.isNotBlank() || row.path in expanded, fleetColor(config, "tree_color_folder", MaterialTheme.colorScheme.primary)) { expanded = if (row.path in expanded) expanded - row.path else expanded + row.path }
                    is FleetRow.Connection -> ConnectionRow(
                        row.value, row.depth, config["show_connection_type"]?.jsonPrimitive?.booleanOrNull != false,
                        config["show_connection_host"]?.jsonPrimitive?.booleanOrNull != false,
                        fleetColor(config, "tree_color_${row.value.text("type", "ssh")}", MaterialTheme.colorScheme.primary),
                        aiConfigurations,
                        onOpen = {
                            val resolution = viewModel.resolveConnection(row.value)
                            if (resolution.terminalParams != null || resolution.databaseParams != null || resolution.fileTransferParams != null) {
                                viewModel.markConnectionUsed(row.value.text("uuid"))
                                onOpenResolvedConnection(resolution, null)
                            } else {
                                notice = resolution.error ?: "This connection could not be opened."
                            }
                        },
                        onOpenWithAi = { aiConfigurationUuid ->
                            val resolution = viewModel.resolveConnection(row.value)
                            if (resolution.terminalParams != null) {
                                viewModel.markConnectionUsed(row.value.text("uuid"))
                                onOpenResolvedConnection(resolution, aiConfigurationUuid)
                            } else {
                                notice = "AI mode is available for SSH terminal connections."
                            }
                        },
                        onEdit = { onEditConnection(row.value.text("uuid")) },
                        onClone = { onCloneConnection(row.value.text("uuid")) },
                        onDelete = { deleteTarget = row.value.text("uuid") to false }
                    )
                }
            }
            if (filteredClusters.isNotEmpty()) item { Text("Clusters", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp)) }
            items(filteredClusters, key = { "cluster:${it.text("uuid")}" }) { cluster ->
                ClusterFleetRow(cluster, connections, fleetColor(config, "tree_color_cluster", ClusterAccent), { onOpenCluster(cluster) },
                    { onEditCluster(cluster.text("uuid")) }, { onCloneCluster(cluster.text("uuid")) }, { deleteTarget = cluster.text("uuid") to true })
            }
            if ((connections.isNotEmpty() || clusters.isNotEmpty()) && rows.isEmpty() && filteredClusters.isEmpty()) item { Text("No Fleetbook entries match your search.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    deleteTarget?.let { (uuid, cluster) -> AlertDialog(
        onDismissRequest = { deleteTarget = null },
        title = { Text(if (cluster) "Delete cluster?" else "Delete connection?") },
        text = { Text("This removes the item from local settings and from the next uploaded settings document.") },
        confirmButton = { TextButton(onClick = { if (cluster) viewModel.deleteCluster(uuid) else viewModel.deleteConnection(uuid); deleteTarget = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
    ) }
}

@Composable private fun EmptyFleetbook(addConnection: () -> Unit, addCluster: () -> Unit) = SettingsSurface {
    Text("Your Fleetbook is empty", style = MaterialTheme.typography.titleMedium)
    Text("Create a connection or download your synced workspace.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(addConnection, Modifier.fillMaxWidth()) { Text("Add connection") }
    OutlinedButton(addCluster, Modifier.fillMaxWidth()) { Text("Add cluster") }
}

@Composable private fun FolderRow(path: String, depth: Int, open: Boolean, color: Color, toggle: () -> Unit) = Surface(
    modifier = Modifier.fillMaxWidth().padding(start = (depth * 12).dp).clickable(onClick = toggle), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, color.copy(alpha = 0.22f))
) { Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(if (open) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Icon(Icons.Rounded.Folder, null, tint = color, modifier = Modifier.padding(start = 4.dp))
    Text(path.substringAfterLast('/'), Modifier.padding(start = 10.dp), fontWeight = FontWeight.Medium)
} }

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun ConnectionRow(value: JsonObject, depth: Int, showType: Boolean, showHost: Boolean, typeColor: Color, aiConfigurations: List<JsonObject>, onOpen: () -> Unit, onOpenWithAi: (String) -> Unit, onEdit: () -> Unit, onClone: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (depth * 12).dp)
                .combinedClickable(onClick = onOpen, onLongClickLabel = "Show actions", onLongClick = { menu = true }),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (value.text("type", "ssh") in setOf("sftp", "ftp")) Icons.Rounded.Folder else Icons.Rounded.Terminal,
                contentDescription = null,
                tint = typeColor
            )
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(value.text("name", value.text("host", "Unnamed connection")), fontWeight = FontWeight.Medium)
                if (showHost && value.text("host").isNotBlank()) Text(displayConnectionHost(value.text("host")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (showType) Text(value.text("type", "ssh").uppercase(), style = MaterialTheme.typography.labelMedium, color = typeColor, fontWeight = FontWeight.SemiBold)
        }
        }
        ConnectionActionsMenu(
            expanded = menu,
            aiEnabled = value.text("type", "ssh") == "ssh",
            aiConfigurations = aiConfigurations,
            onDismiss = { menu = false },
            onOpenWithAi = onOpenWithAi,
            onEdit = onEdit,
            onClone = onClone,
            onDelete = onDelete
        )
    }
}

@Composable private fun ClusterFleetRow(value: JsonObject, connections: List<JsonObject>, clusterColor: Color, onOpen: () -> Unit, onEdit: () -> Unit, onClone: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val count = resolveClusterConnections(value, connections).size
    Surface(onClick = onOpen, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Groups, null, tint = clusterColor)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(value.text("name", "Cluster"), fontWeight = FontWeight.Medium); Text("$count connection${if (count == 1) "" else "s"} · ${if (value.text("open_mode") == "tabs") "Separate tabs" else "Split tab"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Box { IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Cluster actions") }; DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Edit") }, { menu = false; onEdit() }); DropdownMenuItem({ Text("Clone") }, { menu = false; onClone() }); DropdownMenuItem({ Text("Delete") }, { menu = false; onDelete() })
            } }
        }
    }
}

private fun fleetRows(connections: List<JsonObject>, expanded: Set<String>, searching: Boolean): List<FleetRow> {
    val rows = mutableListOf<FleetRow>()
    val folders = connections.flatMap { connection ->
        val parts = normalizeFleetFolder(connection.text("folder")).split('/').filter(String::isNotBlank)
        parts.indices.map { index -> parts.take(index + 1).joinToString("/") }
    }.distinct()
    fun append(parent: String, depth: Int) {
        connections.filter { normalizeFleetFolder(it.text("folder")) == parent }.sortedBy { it.text("name").lowercase() }.forEach { rows += FleetRow.Connection(it, depth) }
        val children = folders.filter { it.substringBeforeLast('/', "") == parent }.sorted()
        children.forEach { folder -> rows += FleetRow.Folder(folder, depth); if (searching || folder in expanded) append(folder, depth + 1) }
    }
    append("", 0); return rows
}

private fun JsonObject.matchesFleetQuery(query: String): Boolean { val q = query.trim().lowercase(); return q.isEmpty() || listOf("name", "folder", "host", "auth_user", "type").any { text(it).lowercase().contains(q) } }
private fun resolveClusterConnections(cluster: JsonObject, connections: List<JsonObject>): List<JsonObject> { val ids = cluster.fbStrings("connection_uuids").toSet(); val folders = cluster.fbStrings("folder_paths").map(::normalizeFleetFolder); return connections.filter { it.text("uuid") in ids || folders.any { folder -> val path = normalizeFleetFolder(it.text("folder")); path == folder || path.startsWith("$folder/") } }.distinctBy { it.text("uuid") } }
private fun normalizeFleetFolder(value: String) = value.trim().replace('\\', '/').split('/').filter(String::isNotBlank).joinToString("/")
private fun fleetColor(config: JsonObject, key: String, fallback: Color): Color {
    if (config["tree_colors_enabled"]?.jsonPrimitive?.booleanOrNull != true) return fallback
    return runCatching { Color(android.graphics.Color.parseColor(config[key]?.jsonPrimitive?.contentOrNull)) }.getOrDefault(fallback)
}
private fun JsonObject.fbStrings(key: String) = (this[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
