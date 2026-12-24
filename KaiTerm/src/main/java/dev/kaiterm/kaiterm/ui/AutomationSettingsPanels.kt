package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.settings.text
import dev.kaiterm.shared.settings.bool
import dev.kaiterm.shared.settings.int
import dev.kaiterm.shared.settings.strings
import dev.kaiterm.shared.automation.validateActions
import dev.kaiterm.shared.automation.validateRunbooks
import dev.kaiterm.shared.automation.validateTunnels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import dev.kaiterm.shared.actions.normalizeActionFolder
import dev.kaiterm.shared.actions.ActionCommand
import dev.kaiterm.shared.actions.ActionCommandMode
import dev.kaiterm.shared.actions.actionCommands
import dev.kaiterm.shared.actions.toActionCommandsJson
import kotlinx.serialization.json.*
import java.util.UUID

@Composable
fun ActionsSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit, sql: Boolean = false) {
    val field = if (sql) "sql_actions" else "ssh_actions"
    val title = if (sql) "SQL Actions" else "SSH Actions"
    val context = LocalContext.current
    val actionIconChoices = remember(context) { loadPhosphorIconChoices(context) }
    var actions by remember {
        mutableStateOf(viewModel.objectList(field).sortedWith(compareBy({ normalizeActionFolder(it.text("folder")).lowercase() }, { it.text("name").lowercase() })))
    }
    var query by remember { mutableStateOf("") }
    val filtered = remember(actions, query) {
        val needle = query.trim()
        actions.withIndex().filter { (_, action) ->
            needle.isBlank() || listOf(
                action.text("name"),
                action.text("folder"),
                action.text("execution", "remote"),
                action.actionCommands().joinToString("\n") { it.command }
            ).any { it.contains(needle, ignoreCase = true) }
        }
    }
    val grouped = filtered.groupBy { normalizeActionFolder(it.value.text("folder")).ifBlank { "General" } }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    SettingsPanel(title, onBackClick, viewModel) {
        item { OutlinedTextField(query, { query = it }, label = { Text("Search $title") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        grouped.forEach { (folder, entries) ->
            item { Text("$folder (${entries.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp)) }
            items(entries.size) { entryIndex ->
                val indexed = entries[entryIndex]
                val index = indexed.index
                val action = indexed.value
                ActionLibraryRow(index, action, actions, actionIconChoices) { actions = it }
            }
        }
        item { AddButton("Add action") { actions = actions + buildJsonObject { put("uuid", uuid()); if (sql) put("action_kind", "sql"); put("execution", "remote"); put("icon", "terminal"); put("show_in_context_menu", true); put("show_in_sidebar", false); putJsonArray("commands") {} } } }
        item { SaveButton {
            val error = validateActions(actions)
            if (error != null) viewModel.reportError(error) else {
                if (viewModel.save(mapOf(field to JsonArray(actions.mapNotNull(::normalizeAction).sortedWith(compareBy({ it.text("folder").lowercase() }, { it.text("name").lowercase() }, { it.text("execution") })))))) onBackClick()
            }
        } }
    }
}

@Composable
private fun ActionLibraryRow(index: Int, action: JsonObject, actions: List<JsonObject>, actionIconChoices: List<Pair<String, String>>, updateActions: (List<JsonObject>) -> Unit) {
    AutomationRow(
        stableKey = action.text("uuid", "action-$index"),
        title = listOf(normalizeActionFolder(action.text("folder")), action.text("name").ifBlank { "Action ${index + 1}" }).filter(String::isNotBlank).joinToString(" / "),
        summary = actionSummary(action),
        onDelete = { updateActions(actions.filterIndexed { i, _ -> i != index }) }
    ) {
        TextSetting("Name", action.text("name")) { updateActions(actions.updated(index, action.with("name", it))) }
        if (action.text("action_kind") != "sql") ChoiceSetting("Execution", action.text("execution", "remote"), executionChoices) { updateActions(actions.updated(index, action.with("execution", it))) }
        SwitchSetting("Show in terminal context menu", "Make this action available from terminal menus", action.bool("show_in_context_menu", true)) { updateActions(actions.updated(index, action.with("show_in_context_menu", it))) }
        SwitchSetting("Show in sidebar", "Pin this action above desktop connections", action.bool("show_in_sidebar", false)) { updateActions(actions.updated(index, action.with("show_in_sidebar", it))) }
        ActionIconChoiceSetting("Icon", normalizeActionIcon(action.text("icon")), actionIconChoices) { updateActions(actions.updated(index, action.with("icon", it))) }
        TextSetting("Folder", action.text("folder")) { updateActions(actions.updated(index, action.with("folder", it))) }
        Text("Commands", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        ActionCommandsEditor(action.actionCommands(), sql = action.text("action_kind") == "sql") { updated ->
            updateActions(actions.updated(index, action.with("commands", actionCommandsJson(updated))))
        }
        if (action.text("execution", "remote") == "local") {
            SwitchSetting("Suppress output", "Don't pipe this action's output to the terminal", action.bool("suppress_output", false)) { updateActions(actions.updated(index, action.with("suppress_output", it))) }
            PlatformSelector(action.strings("platforms").ifEmpty { listOf("all") }) { updateActions(actions.updated(index, action.with("platforms", strings(it)))) }
        }
    }
}

@Composable
internal fun PlatformSelector(selected: List<String>, onChange: (List<String>) -> Unit) = SettingsSurface {
    Text("Platforms", style = MaterialTheme.typography.titleSmall)
    listOf("all" to "All platforms", "linux" to "Linux", "macos" to "macOS", "windows" to "Windows").forEach { (key, label) ->
        val checked = key in selected
        Row(Modifier.fillMaxWidth().clickable {
            onChange(if (key == "all") listOf("all") else {
                val values = selected.filterNot { it == "all" }.toMutableSet()
                if (checked) values -= key else values += key
                values.toList().ifEmpty { listOf("all") }
            })
        }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked, onCheckedChange = null)
            Text(label, Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
fun TunnelsSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var tunnels by remember { mutableStateOf(viewModel.objectList("tunnels")) }
    val sshConnections = remember { viewModel.connections().filter { it.text("type") == "ssh" } }
    val connectionOptions = sshConnections.map { connection -> "${connection.text("name", connection.text("host"))} [${connection.text("uuid")}]" }
    val context = LocalContext.current
    val endpoints by TunnelRunner.endpoints.collectAsState()
    val starting by TunnelRunner.starting.collectAsState()
    val hostKey by TunnelRunner.hostKeyPrompt.collectAsState()
    hostKey?.let { message ->
        AlertDialog(
            onDismissRequest = { TunnelRunner.answerHostKey(false) },
            title = { Text("Verify Host Key") },
            text = { Text("The host key fingerprint is:\n$message\n\nDo you trust this host?") },
            confirmButton = { Button(onClick = { TunnelRunner.answerHostKey(true) }) { Text("Trust") } },
            dismissButton = { TextButton(onClick = { TunnelRunner.answerHostKey(false) }) { Text("Cancel") } }
        )
    }
    SettingsPanel("Tunnels", onBackClick, viewModel) {
        item { Text("Local and SOCKS tunnels run here while KaiTerm is open. Remote (-R) tunnels run in the desktop app. Save a tunnel before starting it.", style = MaterialTheme.typography.bodySmall) }
        items(tunnels.size) { index ->
            val tunnel = tunnels[index]
            AutomationRow(
                stableKey = tunnel.text("uuid", "tunnel-$index"),
                title = tunnel.text("name", "Tunnel ${index + 1}").ifBlank { "Tunnel ${index + 1}" },
                summary = tunnelSummary(tunnel),
                onDelete = { tunnels = tunnels.filterIndexed { i, _ -> i != index } }
            ) {
                val uuid = tunnel.text("uuid")
                val endpoint = endpoints[uuid]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        endpoint?.let { "Running on $it" } ?: if (uuid in starting) "Starting…" else "Stopped",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (endpoint != null) OutlinedButton(onClick = { TunnelRunner.stop(uuid) }) { Text("Stop") }
                    else Button(enabled = uuid !in starting && tunnel.text("type", "local") != "remote", onClick = { TunnelRunner.start(context, viewModel, tunnel, viewModel::reportError) }) { Text("Start") }
                }
                TextSetting("Name", tunnel.text("name")) { tunnels = tunnels.updated(index, tunnel.with("name", it)) }
                SearchableDropdownSetting("Host", connectionOptions.firstOrNull { it.endsWith("[${tunnel.text("connection_uuid")}]" ) }.orEmpty(), connectionOptions) { selected ->
                    tunnels = tunnels.updated(index, tunnel.with("connection_uuid", selected.substringAfterLast('[').removeSuffix("]")))
                }
                DropdownSetting("Type", tunnel.text("type", "local"), listOf("local" to "Local (-L)", "remote" to "Remote (-R)", "dynamic" to "Dynamic SOCKS (-D)")) { tunnels = tunnels.updated(index, tunnel.with("type", it)) }
                TextSetting("Bind address", tunnel.text("bind_host", "127.0.0.1")) { tunnels = tunnels.updated(index, tunnel.with("bind_host", it)) }
                NumberField("Listen port", tunnel.int("listen_port", 0)) { tunnels = tunnels.updated(index, tunnel.with("listen_port", it)) }
                if (tunnel.text("type", "local") != "dynamic") {
                    TextSetting("Target host", tunnel.text("target_host")) { tunnels = tunnels.updated(index, tunnel.with("target_host", it)) }
                    NumberField("Target port", tunnel.int("target_port", 0)) { tunnels = tunnels.updated(index, tunnel.with("target_port", it)) }
                }
                TextSetting("URL to open after start", tunnel.text("open_url")) { tunnels = tunnels.updated(index, tunnel.with("open_url", it)) }
                SwitchSetting("Start with KaiTerm", "Start this tunnel automatically", tunnel.bool("auto_start")) { tunnels = tunnels.updated(index, tunnel.with("auto_start", it)) }
            }
        }
        item { AddButton("Add tunnel") { tunnels = tunnels + defaultTunnel() } }
        item { SaveButton {
            val error = validateTunnels(tunnels)
            if (error != null) viewModel.reportError(error) else {
                if (viewModel.save(mapOf("tunnels" to JsonArray(tunnels)))) onBackClick()
            }
        } }
    }
}

@Composable
fun RunbooksSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var runbooks by remember { mutableStateOf(viewModel.objectList("runbooks")) }
    val sshConnections = remember { viewModel.connections().filter { it.text("type") == "ssh" } }
    val actions = remember { viewModel.objectList("ssh_actions").filter { it.text("execution", "remote") == "remote" } }
    SettingsPanel("Runbooks", onBackClick, viewModel) {
        items(runbooks.size) { index ->
            val runbook = runbooks[index]
            AutomationRow(
                stableKey = runbook.text("uuid", "runbook-$index"),
                title = runbook.text("name", "Runbook ${index + 1}").ifBlank { "Runbook ${index + 1}" },
                summary = runbookSummary(runbook),
                onDelete = { runbooks = runbooks.filterIndexed { i, _ -> i != index } }
            ) {
                TextSetting("Name", runbook.text("name")) { runbooks = runbooks.updated(index, runbook.with("name", it)) }
                RunbookTargets(runbook, sshConnections) { connectionIds, folders ->
                    runbooks = runbooks.updated(index, runbook.with("connection_uuids", strings(connectionIds)).with("folder_paths", strings(folders)))
                }
                DropdownSetting("Action", runbook.text("action_uuid"), listOf("" to "Choose action") + actions.map { it.text("uuid") to actionLabel(it) }) {
                    runbooks = runbooks.updated(index, runbook.with("action_uuid", it))
                }
            }
        }
        item { AddButton("Add runbook") { runbooks = runbooks + defaultRunbook() } }
        item { SaveButton {
            val normalized = runbooks.map(::normalizeRunbook)
            val error = validateRunbooks(normalized)
            if (error != null) viewModel.reportError(error) else {
                if (viewModel.save(mapOf("runbooks" to JsonArray(normalized.sortedBy { it.text("name").lowercase() })))) onBackClick()
            }
        } }
    }
}

@Composable
fun AiSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var configurations by remember { mutableStateOf(viewModel.objectList("ai_configurations")) }
    var modelOptions by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    SettingsPanel("AI", onBackClick, viewModel) {
        items(configurations.size) { index ->
            val configuration = configurations[index]
            var apiKey by remember(configuration.text("uuid")) { mutableStateOf("") }
            AutomationRow(
                stableKey = configuration.text("uuid", "ai-$index"),
                title = configuration.text("name", "AI configuration ${index + 1}").ifBlank { "AI configuration ${index + 1}" },
                summary = aiConfigurationSummary(configuration),
                onDelete = { configurations = configurations.filterIndexed { i, _ -> i != index } }
            ) {
                TextSetting("Name", configuration.text("name")) { configurations = configurations.updated(index, configuration.with("name", it)) }
                ChoiceSetting("Provider", configuration.text("provider", "openai"), listOf("openai" to "OpenAI", "xai" to "Grok (xAI)", "gemini" to "Gemini", "nvidia" to "NVIDIA", "groq" to "Groq", "cloudflare" to "Cloudflare Workers AI", "ollama" to "Ollama")) { configurations = configurations.updated(index, configuration.with("provider", it)) }
                if (configuration.text("provider", "openai") == "ollama") {
                    Text("Ollama can be configured and synced here, but it is desktop-only and will not be available on this device.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    if (configuration.text("provider") == "cloudflare") {
                        TextSetting("Cloudflare account ID", configuration.text("account_id")) { configurations = configurations.updated(index, configuration.with("account_id", it)) }
                    }
                    val saved = configuration["api_key"] is JsonObject
                    SecretTextSetting(if (saved) "Saved ${providerLabel(configuration.text("provider", "openai"))} API key" else "${providerLabel(configuration.text("provider", "openai"))} API key", apiKey) { apiKey = it; configurations = configurations.updated(index, configuration.with("api_key", it)) }
                }
                val id = configuration.text("uuid")
                val options = (modelOptions[id].orEmpty() + configuration.text("model")).filter(String::isNotBlank).distinct()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        SearchableDropdownSetting("${providerLabel(configuration.text("provider", "openai"))} model", configuration.text("model"), options) {
                            configurations = configurations.updated(index, configuration.with("model", it))
                        }
                    }
                    IconButton(onClick = {
                        viewModel.refreshAiModels(configuration, apiKey) { loaded -> modelOptions = modelOptions + (id to loaded) }
                    }, enabled = configuration.text("provider", "openai") != "ollama") { Icon(Icons.Rounded.Refresh, "Refresh models") }
                }
            }
        }
        item { AddButton("Add AI configuration") { configurations = configurations + buildJsonObject { put("uuid", uuid()); put("provider", "openai") } } }
        item { SaveButton {
            if (viewModel.saveAiConfigurations(JsonArray(configurations))) onBackClick()
        } }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun RunbookTargets(runbook: JsonObject, connections: List<JsonObject>, onChange: (List<String>, List<String>) -> Unit) {
    val selectedConnections = runbook.strings("connection_uuids")
    val selectedFolders = runbook.strings("folder_paths")
    val folders = connections.flatMap { connection ->
        val parts = connection.text("folder").trim().trim('/').split('/').filter(String::isNotBlank)
        parts.indices.map { parts.take(it + 1).joinToString("/") }
    }.distinct().sorted()
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val selectedCount = selectedConnections.size + selectedFolders.size
    val normalizedQuery = query.trim()
    val visibleFolders = remember(folders, normalizedQuery) {
        if (normalizedQuery.isBlank()) folders else folders.filter { it.contains(normalizedQuery, ignoreCase = true) }
    }
    val visibleConnections = remember(connections, normalizedQuery) {
        connections
            .filter { connection ->
                val folder = connection.text("folder").trim().trim('/')
                val name = connection.text("name", connection.text("host"))
                val host = connection.text("host")
                normalizedQuery.isBlank() ||
                    name.contains(normalizedQuery, ignoreCase = true) ||
                    host.contains(normalizedQuery, ignoreCase = true) ||
                    folder.contains(normalizedQuery, ignoreCase = true)
            }
            .sortedWith(compareBy<JsonObject> { it.text("folder").lowercase() }.thenBy { it.text("name", it.text("host")).lowercase() })
    }
    SettingsSurface {
        Text("Fleet hosts and folders", style = MaterialTheme.typography.titleSmall)
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = {
                expanded = it
                if (!it) query = ""
            }
        ) {
            OutlinedTextField(
                value = if (selectedCount == 0) "None selected" else "$selectedCount target${if (selectedCount == 1) "" else "s"} selected",
                onValueChange = {}, readOnly = true, label = { Text("Connections and folders") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true)
            )
            ExposedDropdownMenu(expanded, { expanded = false }) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Filter targets") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (visibleFolders.isNotEmpty()) DropdownMenuItem({ Text("Folders (including subfolders)", style = MaterialTheme.typography.labelLarge) }, {}, enabled = false)
                visibleFolders.forEach { folder ->
                    val checked = folder in selectedFolders
                    DropdownMenuItem({ Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked, null); Text(folder, Modifier.padding(start = 8.dp)) } }, {
                        onChange(selectedConnections, if (checked) selectedFolders - folder else selectedFolders + folder)
                    })
                }
                if (visibleConnections.isNotEmpty()) DropdownMenuItem({ Text("SSH hosts", style = MaterialTheme.typography.labelLarge) }, {}, enabled = false)
                visibleConnections.forEach { connection ->
                    val id = connection.text("uuid"); val checked = id in selectedConnections
                    DropdownMenuItem({
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, null)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(connection.text("name", connection.text("host")))
                                connection.text("folder").trim().trim('/').takeIf(String::isNotBlank)?.let { folder ->
                                    Text(folder, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }, {
                        onChange(if (checked) selectedConnections - id else selectedConnections + id, selectedFolders)
                    })
                }
                if (visibleFolders.isEmpty() && visibleConnections.isEmpty()) {
                    DropdownMenuItem({ Text("No matching targets") }, {}, enabled = false)
                }
            }
        }
        if (connections.isEmpty()) Text("No saved SSH connections are available.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AutomationRow(
    stableKey: String,
    title: String,
    summary: String,
    onDelete: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) = SettingsSurface {
    var expanded by remember(stableKey) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = if (expanded) "Collapse" else "Expand")
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (summary.isNotBlank()) {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, contentDescription = "Delete") }
    }
    if (expanded) {
        content()
    }
}

@Composable private fun AddButton(label: String, onClick: () -> Unit) = OutlinedButton(onClick, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Add, null); Text(label, Modifier.padding(start = 8.dp)) }
@Composable internal fun NumberField(label: String, value: Int, onChange: (Int) -> Unit) = OutlinedTextField(value.toString(), { it.toIntOrNull()?.let(onChange) }, label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())

@Composable
internal fun DropdownSetting(label: String, value: String, choices: List<Pair<String, String>>, onChange: (String) -> Unit) {
    SearchableChoiceSetting(label, value, choices, onChange)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionIconChoiceSetting(label: String, selected: String, choices: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val selectedLabel = remember(selected, choices) { choices.firstOrNull { it.first == selected }?.second ?: selected }
    val filtered = remember(query, choices) {
        if (query.isBlank()) choices else choices.filter { (value, text) ->
            value.contains(query, ignoreCase = true) || text.contains(query, ignoreCase = true)
        }
    }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = {
            expanded = it
            if (it) query = ""
        }
    ) {
        OutlinedTextField(
            value = if (expanded) query else selectedLabel,
            onValueChange = { query = it; expanded = true },
            label = { Text(label) },
            leadingIcon = { PhosphorActionIcon(selected, context, Modifier.size(18.dp)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = true)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            filtered.take(60).forEach { (value, text) ->
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PhosphorActionIcon(value, context, Modifier.size(18.dp))
                            Text(text)
                        }
                    },
                    onClick = {
                        onSelect(value)
                        query = ""
                        expanded = false
                    }
                )
            }
            if (filtered.isEmpty()) {
                DropdownMenuItem(text = { Text("No matches") }, onClick = {}, enabled = false)
            }
        }
    }
}

private val executionChoices = listOf("remote" to "Remote", "local" to "Local")
@Composable
internal fun ActionCommandsEditor(commands: List<ActionCommand>, sql: Boolean, onChange: (List<ActionCommand>) -> Unit) {
    commands.forEachIndexed { commandIndex, command ->
        SettingsSurface {
            if (!sql) DropdownSetting("Mode", command.mode.value, commandModeChoices) { mode ->
                onChange(commands.toMutableList().also { it[commandIndex] = command.copy(mode = actionCommandMode(mode)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(command.command, { text ->
                    onChange(commands.toMutableList().also { it[commandIndex] = command.copy(command = text) })
                }, label = { Text(if (sql) "SQL statement" else "Command") }, singleLine = !sql, modifier = Modifier.weight(1f))
                IconButton(onClick = { onChange(commands.filterIndexed { i, _ -> i != commandIndex }) }) { Icon(Icons.Rounded.Delete, contentDescription = "Remove command") }
            }
        }
    }
    AddButton("Add command") { onChange(commands + ActionCommand("")) }
}
private val commandModeChoices = listOf("text" to "Text", "hidden" to "Hidden", "password" to "Password")
private fun normalizeActionIcon(value: String): String =
    when (val icon = value.trim().lowercase().replace(Regex("[^a-z0-9-]"), "")) {
        "bolt" -> "lightning"
        "server" -> "hard-drives"
        "sync" -> "arrows-clockwise"
        "settings" -> "gear"
        "" -> "terminal"
        else -> icon
    }

private val phosphorPathRegex = Regex("""<path[^>]*\sd="([^"]+)"""")

@Composable
private fun PhosphorActionIcon(icon: String, context: android.content.Context, modifier: Modifier = Modifier) {
    Icon(
        remember(icon, context) { phosphorIconVector(icon, context) },
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = modifier
    )
}

private fun phosphorIconVector(icon: String, context: android.content.Context): ImageVector {
    val name = normalizeActionIcon(icon)
    val text = runCatching {
        context.assets.open("phosphoricons/$name.svg").bufferedReader().use { it.readText() }
    }.getOrElse {
        runCatching {
            context.assets.open("phosphoricons/terminal.svg").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }
    val paths = phosphorPathRegex.findAll(text).mapNotNull { match ->
        runCatching { PathParser().parsePathString(match.groupValues[1]).toNodes() }.getOrNull()
    }.toList()
    return ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 256f, viewportHeight = 256f).apply {
        paths.forEach { nodes ->
            addPath(pathData = nodes, fill = SolidColor(Color.Black))
        }
    }.build()
}

private fun loadPhosphorIconChoices(context: android.content.Context): List<Pair<String, String>> {
    val names = runCatching {
        context.assets.open("phosphoricons/index.json").bufferedReader().use { reader ->
            Json.decodeFromString<List<String>>(reader.readText())
        }
    }.getOrDefault(emptyList())
    return names.map(::normalizeActionIcon).filter(String::isNotBlank).distinct().sorted()
        .let { icons -> if ("terminal" in icons) icons else listOf("terminal") + icons }
        .map { it to it.split('-').filter(String::isNotBlank).joinToString(" ") { part -> part.replaceFirstChar(Char::titlecase) } }
}
private fun actionCommandMode(value: String) = when (value) {
    "hidden" -> ActionCommandMode.Hidden
    "password" -> ActionCommandMode.Password
    else -> ActionCommandMode.Text
}
private fun actionCommandsJson(values: List<ActionCommand>) = values.toActionCommandsJson()
private fun defaultTunnel() = buildJsonObject { put("uuid", uuid()); put("name", ""); put("connection_uuid", ""); put("type", "local"); put("bind_host", "127.0.0.1"); put("listen_port", 0); put("target_host", ""); put("target_port", 0); put("auto_start", false); put("open_url", "") }
private fun defaultRunbook() = buildJsonObject { put("uuid", uuid()); put("name", ""); putJsonArray("connection_uuids") {}; putJsonArray("folder_paths") {}; put("action_uuid", "") }
private fun normalizeAction(value: JsonObject): JsonObject? {
    val name = value.text("name").trim()
    val execution = if (value.text("execution") == "local") "local" else "remote"
    val command = value.actionCommands().map { entry ->
        entry.copy(command = entry.command.trimEnd(), mode = if (execution == "local") ActionCommandMode.Text else entry.mode)
    }.filter { it.command.isNotBlank() }
    if (name.isEmpty() || command.isEmpty()) return null
    return buildJsonObject {
        put("uuid", value.text("uuid").ifBlank(::uuid)); put("name", name)
        if (value.text("action_kind") == "sql") put("action_kind", "sql")
        put("execution", execution); put("commands", actionCommandsJson(command))
        if (!value.bool("show_in_context_menu", true)) put("show_in_context_menu", false)
        if (value.bool("show_in_sidebar", false)) put("show_in_sidebar", true)
        normalizeActionIcon(value.text("icon")).takeIf { it != "terminal" }?.let { put("icon", it) }
        normalizeActionFolder(value.text("folder")).takeIf(String::isNotEmpty)?.let { put("folder", it) }
        if (execution == "local") {
            if (value.bool("suppress_output", false)) put("suppress_output", true)
            val platforms = value.strings("platforms").map(String::lowercase).filter { it in setOf("all", "linux", "macos", "windows") }.distinct().ifEmpty { listOf("all") }
            if ("all" !in platforms) put("platforms", strings(platforms))
        }
    }
}
private fun normalizeRunbook(value: JsonObject): JsonObject = buildJsonObject {
    put("uuid", value.text("uuid").ifBlank(::uuid)); put("name", value.text("name").trim())
    put("connection_uuids", strings(value.strings("connection_uuids"))); put("folder_paths", strings(value.strings("folder_paths").map { it.trim().trim('/') }))
    put("action_uuid", value.text("action_uuid"))
}
private fun providerLabel(provider: String) = mapOf("openai" to "OpenAI", "xai" to "Grok (xAI)", "gemini" to "Gemini", "nvidia" to "NVIDIA", "groq" to "Groq", "cloudflare" to "Cloudflare Workers AI", "ollama" to "Ollama")[provider] ?: "OpenAI"
private fun tunnelSummary(tunnel: JsonObject): String {
    val type = when (tunnel.text("type", "local")) {
        "remote" -> "Remote"
        "dynamic" -> "Dynamic SOCKS"
        else -> "Local"
    }
    val listen = tunnel.int("listen_port").takeIf { it > 0 }?.let { ":$it" }.orEmpty()
    val target = if (tunnel.text("type", "local") == "dynamic") "" else listOf(tunnel.text("target_host"), tunnel.int("target_port").takeIf { it > 0 }?.toString().orEmpty()).filter(String::isNotBlank).joinToString(":")
    return listOf(type, "${tunnel.text("bind_host", "127.0.0.1")}$listen", target).filter(String::isNotBlank).joinToString(" · ")
}
private fun runbookSummary(runbook: JsonObject): String {
    val targets = runbook.strings("connection_uuids").size + runbook.strings("folder_paths").size
    val actions = if (runbook.text("action_uuid").isBlank()) 0 else 1
    return "$targets target${if (targets == 1) "" else "s"} · $actions action${if (actions == 1) "" else "s"}"
}
private fun actionSummary(action: JsonObject): String {
    val detail = listOf(action.text("execution", "remote").replaceFirstChar(Char::titlecase), action.actionCommands().firstOrNull()?.command).filterNotNull().filter(String::isNotBlank).joinToString(" · ")
    return listOf(detail, if (action.bool("show_in_context_menu", true)) "Menu" else "Hidden").filter(String::isNotBlank).joinToString(" · ")
}
private fun actionLabel(action: JsonObject): String =
    listOf(normalizeActionFolder(action.text("folder")), action.text("name")).filter(String::isNotBlank).joinToString(" / ").ifBlank { "Action" }
private fun aiConfigurationSummary(configuration: JsonObject): String {
    return listOf(providerLabel(configuration.text("provider", "openai")), configuration.text("model")).filter(String::isNotBlank).joinToString(" · ")
}
private fun uuid() = UUID.randomUUID().toString()
private fun lines(value: String) = JsonArray(value.lines().map { it.trimEnd() }.filter { it.isNotBlank() }.map(::JsonPrimitive))
private fun strings(values: List<String>) = JsonArray(values.map(String::trim).filter(String::isNotEmpty).distinct().map(::JsonPrimitive))
private fun JsonObject.with(key: String, value: String) = JsonObject(this + (key to JsonPrimitive(value)))
private fun JsonObject.with(key: String, value: Int) = JsonObject(this + (key to JsonPrimitive(value)))
private fun JsonObject.with(key: String, value: Boolean) = JsonObject(this + (key to JsonPrimitive(value)))
private fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))
private fun <T> List<T>.updated(index: Int, value: T) = toMutableList().also { it[index] = value }
