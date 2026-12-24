package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.settings.text
import dev.kaiterm.shared.settings.strings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import kotlinx.serialization.json.*
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewClusterScreen(viewModel: SettingsViewModel, clusterUuid: String? = null, clone: Boolean = false, onBackClick: () -> Unit) {
    val source = remember(clusterUuid) { viewModel.clusters().firstOrNull { it.text("uuid") == clusterUuid } }
    var clusterName by rememberSaveable(clusterUuid, clone) { mutableStateOf(source?.text("name")?.let { if (clone) "$it Copy" else it }.orEmpty()) }
    var openMode by rememberSaveable(clusterUuid) { mutableStateOf(source?.text("open_mode", "split") ?: "split") }
    var selectedConnections by rememberSaveable(clusterUuid) { mutableStateOf(source?.strings("connection_uuids")?.toSet().orEmpty()) }
    var selectedFolders by rememberSaveable(clusterUuid) { mutableStateOf(source?.strings("folder_paths")?.toSet().orEmpty()) }
    var section by rememberSaveable { mutableStateOf("general") }
    var error by rememberSaveable { mutableStateOf("") }
    val connections = remember { viewModel.connections() }
    val folders = remember(connections) { connectionFolders(connections) }

    Scaffold(
        topBar = { MobileTopBar(if (clusterUuid != null && !clone) "Edit cluster" else if (clone) "Clone cluster" else "New cluster", onBackClick) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { DropdownSetting("Section", section, listOf("general" to "General", "connections" to "Connections")) { section = it } }
            if (error.isNotBlank()) item { Text(error, color = MaterialTheme.colorScheme.error) }
            if (section == "general") item {
                OutlinedTextField(
                    value = clusterName,
                    onValueChange = { clusterName = it },
                    label = { Text("Cluster name") },
                    placeholder = { Text("Production") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (section == "general") item { SettingsSurface {
                Text("Open mode", style = MaterialTheme.typography.titleSmall)
                DropdownSetting("Layout", openMode, listOf("split" to "Split tab", "tabs" to "Separate tabs")) { openMode = it }
            } }
            if (section == "connections") {
                item {
                    Text("Connections and folders", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Choose at least one connection or folder. A folder includes its matching connections when the cluster opens.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (connections.isEmpty()) item { SettingsSurface { Text("No saved connections yet. Create a connection first, or sync desktop data.") } }
                if (connections.isNotEmpty()) item { Text("Connections", style = MaterialTheme.typography.titleSmall) }
                items(connections.size) { index ->
                    val connection = connections[index]
                    val uuid = connection.text("uuid")
                    ClusterSelectionRow(
                        connection.text("name", connection.text("host", "Unnamed connection")),
                        listOf(connection.text("type", "ssh").uppercase(), connection.text("host")).filter(String::isNotBlank).joinToString(" · "),
                        uuid in selectedConnections,
                        uuid.isNotBlank()
                    ) { selectedConnections = selectedConnections.toggle(uuid) }
                }
                if (folders.isNotEmpty()) item { Text("Folders", style = MaterialTheme.typography.titleSmall) }
                items(folders.size) { index ->
                    val folder = folders[index]
                    ClusterSelectionRow(folder, "All connections in this folder", folder in selectedFolders) { selectedFolders = selectedFolders.toggle(folder) }
                }
            }
            item {
                Button(onClick = {
                    error = when {
                        clusterName.isBlank() -> "Enter a cluster name."
                        selectedConnections.isEmpty() && selectedFolders.isEmpty() -> "Choose at least one connection or folder."
                        else -> ""
                    }
                    if (error.isEmpty()) {
                        val cluster = buildJsonObject {
                            put("name", clusterName.trim())
                            put("connection_uuids", JsonArray(selectedConnections.sorted().map(::JsonPrimitive)))
                            put("folder_paths", JsonArray(selectedFolders.map(::normalizeClusterFolder).filter(String::isNotBlank).distinct().sorted().map(::JsonPrimitive)))
                            put("open_mode", openMode)
                            put("uuid", if (clusterUuid != null && !clone) clusterUuid else UUID.randomUUID().toString())
                        }
                        if (viewModel.saveCluster(cluster)) onBackClick()
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    Text("Create cluster")
                }
            }
        }
    }
}

@Composable
private fun ClusterSelectionRow(title: String, subtitle: String, selected: Boolean, enabled: Boolean = true, onToggle: () -> Unit) {
    Surface(onClick = onToggle, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = selected, onCheckedChange = null, enabled = enabled)
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(title, fontWeight = FontWeight.Medium)
                if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun connectionFolders(connections: List<JsonObject>): List<String> = connections.flatMap { connection ->
    val parts = normalizeClusterFolder(connection.text("folder")).split('/').filter(String::isNotBlank)
    parts.indices.map { index -> parts.take(index + 1).joinToString("/") }
}.distinct().sorted()
private fun normalizeClusterFolder(value: String) = value.trim().replace('\\', '/').split('/').filter(String::isNotBlank).joinToString("/")
private fun Set<String>.toggle(value: String) = if (value in this) this - value else this + value

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EmptyPanelScreen(
    title: String,
    message: String,
    detail: String,
    icon: ImageVector,
    action: String,
    onBackClick: () -> Unit
) {
    Scaffold(topBar = { MobileTopBar(title, onBackClick) }) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(22.dp))
            }
            Text(message, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp))
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
            )
            Button(onClick = {}, enabled = false) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                Text(action, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileTopBar(title: String, onBackClick: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
    )
}
