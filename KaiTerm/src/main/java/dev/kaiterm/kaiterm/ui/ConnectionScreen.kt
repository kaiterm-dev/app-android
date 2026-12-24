package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.settings.text
import dev.kaiterm.shared.settings.int
import dev.kaiterm.shared.settings.bool
import dev.kaiterm.shared.settings.strings
import dev.kaiterm.shared.settings.objects
import dev.kaiterm.shared.connection.validateConnection
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.settings.ConnectionResolution
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import dev.kaiterm.shared.actions.normalizeActionFolder
import dev.kaiterm.shared.actions.actionCommands
import dev.kaiterm.shared.actions.toActionCommandsJson
import kotlinx.serialization.json.*
import java.util.UUID

private enum class ConnectionSection(val label: String) { General("General"), Connection("Connection"), Startup("Startup"), Actions("Actions") }

private val JsonObjectSaver = Saver<JsonObject, String>(save = { it.toString() }, restore = { Json.parseToJsonElement(it).jsonObject })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionScreen(
    viewModel: SettingsViewModel,
    connectionUuid: String? = null,
    clone: Boolean = false,
    onBackClick: () -> Unit,
    onOpenResolvedConnection: (ConnectionResolution) -> Unit
) {
    val source = remember(connectionUuid) { viewModel.connections().firstOrNull { it.text("uuid") == connectionUuid } }
    var draft by rememberSaveable(connectionUuid, clone, stateSaver = JsonObjectSaver) {
        mutableStateOf(source?.let {
            normalizeConnectionForEditor(JsonObject(defaultConnection() + it + if (clone) mapOf(
                "uuid" to JsonPrimitive(UUID.randomUUID().toString()),
                "name" to JsonPrimitive("${it.text("name", "Connection")} Copy")
            ) else emptyMap()))
        } ?: defaultConnection())
    }
    var section by rememberSaveable { mutableStateOf(ConnectionSection.General) }
    var error by rememberSaveable { mutableStateOf("") }
    val type = draft.text("type", "ssh")
    val port = draft.text("port", defaultPort(type).toString())
    val identities = remember { viewModel.secrets() }
    val connections = remember { viewModel.connections() }

    Scaffold(topBar = {
        TopAppBar(title = { Text(if (connectionUuid != null && !clone) "Edit Connection" else if (clone) "Clone Connection" else "New Connection") }, navigationIcon = {
            IconButton(onClick = onBackClick) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        })
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(4.dp))
            ConnectionSectionTabs(section) { section = it }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            when (section) {
                ConnectionSection.General -> GeneralConnectionFields(draft, identities) { draft = it }
                ConnectionSection.Connection -> TransportConnectionFields(draft, connections, identities) { draft = it }
                ConnectionSection.Startup -> StartupConnectionFields(draft, viewModel.objectList("ssh_actions")) { draft = it }
                ConnectionSection.Actions -> ConnectionActionsFields(draft) { draft = it }
            }
            Button(
                onClick = {
                    error = checkConnection(draft, viewModel)
                    if (error.isEmpty()) {
                        if (viewModel.saveConnection(normalizeConnection(draft))) onBackClick()
                        else error = viewModel.message.value
                    }
                }, Modifier.fillMaxWidth()
            ) { Text("Save connection") }
            if (type in setOf("ssh", "sftp", "ftp", "mysql") && draft.text("identity_uuid").isBlank()) {
                OutlinedButton(
                    onClick = {
                        error = checkConnection(draft, viewModel, requireInlineLogin = true)
                        if (error.isEmpty()) {
                            val saved = normalizeConnection(draft)
                            if (viewModel.saveConnection(saved)) {
                                val resolution = viewModel.resolveConnection(saved)
                                if (resolution.terminalParams != null || resolution.databaseParams != null || resolution.fileTransferParams != null) {
                                    viewModel.markConnectionUsed(saved.text("uuid"))
                                    onOpenResolvedConnection(resolution)
                                } else {
                                    error = resolution.error ?: "This connection could not be opened."
                                }
                            } else error = viewModel.message.value
                        }
                    }, Modifier.fillMaxWidth()
                ) { Text("Save and connect") }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable private fun ConnectionSectionTabs(selected: ConnectionSection, onSelect: (ConnectionSection) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        PrimaryScrollableTabRow(
            selectedTabIndex = ConnectionSection.entries.indexOf(selected),
            edgePadding = 0.dp,
            containerColor = Color.Transparent,
            divider = {}
        ) {
            ConnectionSection.entries.forEach { section ->
                Tab(selected = section == selected, onClick = { onSelect(section) }, text = { Text(section.label) })
            }
        }
    }
}

@Composable private fun GeneralConnectionFields(value: JsonObject, identities: List<JsonObject>, update: (JsonObject) -> Unit) {
    TextSetting("Name", value.text("name")) { update(value.with("name", it)) }
    DropdownSetting("Type", value.text("type", "ssh"), listOf("ssh" to "SSH", "sftp" to "SFTP", "ftp" to "FTP", "mysql" to "MySQL / MariaDB")) {
        val oldDefault = defaultPort(value.text("type"))
        val newDefault = defaultPort(it)
        update(value.with("type", it).let { updated -> if (value.int("port", oldDefault) == oldDefault) updated.with("port", newDefault) else updated })
    }
    TextSetting("Folder", value.text("folder")) { update(value.with("folder", it)) }
    if (value.text("type", "ssh") == "ssh") TextSetting("AI context", value.text("ai_context"), singleLine = false) { update(value.with("ai_context", it.take(4000))) }
    val identityChoices = listOf("" to "Enter credentials here") + identities.map { it.text("uuid") to it.text("label", "Unnamed secret") }
    SettingsSurface {
        Text("Secret", style = MaterialTheme.typography.titleSmall)
        DropdownSetting("Saved secret", value.text("identity_uuid"), identityChoices) { update(value.withNullable("identity_uuid", it)) }
    }
    if (value.text("identity_uuid").isBlank()) {
        TextSetting("Username", value.text("auth_user")) { update(value.with("auth_user", it)) }
        SecretTextSetting("Password", value.text("auth_password")) { update(value.withNullable("auth_password", it)) }
        if (value.text("type", "ssh") in setOf("ssh", "sftp")) {
            TextSetting("Private key", value.text("auth_private_key"), singleLine = false) { update(value.withNullable("auth_private_key", it)) }
            SecretTextSetting("Key passphrase", value.text("auth_key_passphrase")) { update(value.withNullable("auth_key_passphrase", it)) }
        }
    }
}

@Composable private fun TransportConnectionFields(value: JsonObject, connections: List<JsonObject>, identities: List<JsonObject>, update: (JsonObject) -> Unit) {
    val type = value.text("type", "ssh")
    TextSetting("Host", value.text("host")) { update(value.with("host", it)) }
    TextSetting("Port", value.text("port", defaultPort(type).toString()), KeyboardType.Number) { update(value.withNumberText("port", it)) }
    if (type == "mysql") {
        TextSetting("Default database", value.text("database_name")) { update(value.with("database_name", it)) }
        DropdownSetting("Route", value.text("database_route", "direct"), listOf("direct" to "Direct", "ssh" to "Via SSH")) { update(value.with("database_route", it)) }
        if (value.text("database_route") == "ssh") SearchableChoiceSetting("SSH connection", value.text("database_ssh_profile"),
            listOf("" to "Select connection") + connections.filter { it.text("type", "ssh") == "ssh" }.map { it.text("uuid") to proxyJumpConnectionLabel(it) }
        ) { update(value.withNullable("database_ssh_profile", it)) }
    }
    SettingsSurface {
        Text("Options", style = MaterialTheme.typography.titleSmall)
        if (type == "ssh" || type == "sftp") {
            val key = if (type == "sftp") "sftp_proxy_jump" else "ssh_proxy_jump"
            val currentUuid = value.text("uuid")
            val choices = remember(connections, currentUuid) {
                listOf("" to "None") + connections
                    .filter { it.text("type", "ssh") == "ssh" && it.text("uuid").isNotBlank() && it.text("uuid") != currentUuid }
                    .sortedWith(compareBy<JsonObject>(
                        { it.text("folder").lowercase() },
                        { it.text("name", it.text("host")).lowercase() },
                        { it.text("host").lowercase() }
                    ))
                    .map { it.text("uuid") to proxyJumpConnectionLabel(it) }
            }
            SearchableChoiceSetting("Proxy jump", value.text(key), choices) { update(value.withNullable(key, it)) }
            if (type == "ssh") {
                SearchableChoiceSetting("Connection persistence", value.text("ssh_persistence", "none"), listOf("none" to "None", "screen" to "screen", "tmux" to "tmux")) { update(value.with("ssh_persistence", it)) }
            }
        }
        SwitchSetting("Override global settings", "Use the connection-specific values below", value.bool("override_globals")) { update(value.with("override_globals", it)) }
        if (type == "ssh") {
            SwitchField(value, "ssh_force_selected_authentication", "Use selected authentication only", update)
        } else if (type == "sftp") SwitchField(value, "sftp_force_selected_authentication", "Use selected authentication only", update)
        SwitchField(value, "probe_connection_port", "Probe connection port", update)
        if (value.bool("probe_connection_port")) NumberField("Probe connection timeout", value.int("probe_connection_timeout")) { update(value.with("probe_connection_timeout", it)) }
        when (type) {
            "ssh" -> {
                SwitchField(value, "ssh_compression", "Compression", update)
                NumberField("Timeout", value.int("ssh_timeout")) { update(value.with("ssh_timeout", it)) }
                EditableStringList("Additional options", value.strings("ssh_additional_options")) { update(value.with("ssh_additional_options", strings(it))) }
            }
            "sftp" -> {
                SwitchField(value, "sftp_compression", "Compression", update)
                NumberField("Timeout", value.int("sftp_timeout")) { update(value.with("sftp_timeout", it)) }
                EditableStringList("Additional options", value.strings("sftp_additional_options")) { update(value.with("sftp_additional_options", strings(it))) }
            }
            "mysql" -> DatabaseProtocolFields(value, identities, update)
            "ftp" -> listOf("ftp_active" to "Active", "ftp_passive" to "Passive", "ftp_trace" to "Trace", "ftp_verbose" to "Verbose").forEach { (key, label) -> SwitchField(value, key, label, update) }
        }
    }
}

@Composable private fun StartupConnectionFields(value: JsonObject, globalActions: List<JsonObject>, update: (JsonObject) -> Unit) = SettingsSurface {
    Text("Startup", style = MaterialTheme.typography.titleSmall)
    val fields = when (value.text("type", "ssh")) {
        "ssh" -> listOf(Triple("ssh_before_connection", "Before connection starts", "local"), Triple("ssh_after_connection", "After connection connects", null))
        "sftp" -> listOf(Triple("sftp_before_connection", "Before connection starts", "local"))
        "mysql" -> emptyList()
        else -> listOf(Triple("ftp_before_connection", "Before connection starts", "local"))
    }
    val actions = (globalActions + value.objects("ssh_actions")).distinctBy { it.text("uuid") }
    fields.forEach { (key, label, execution) ->
        StartupActionList(
            label = label,
            selected = value.strings(key),
            actions = actions.filter { execution == null || it.text("execution", "remote") == execution },
            desktopOnly = key.contains("_before_connection")
        ) {
            update(value.with(key, strings(it)))
        }
    }
}

@Composable
private fun StartupActionList(
    label: String,
    selected: List<String>,
    actions: List<JsonObject>,
    desktopOnly: Boolean = false,
    onChange: (List<String>) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        if (desktopOnly) {
            AssistChip(
                onClick = {},
                label = { Text("Desktop only") },
                enabled = false
            )
        }
    }
    val choices = listOf("" to "Choose action") + actions
        .filter { it.text("uuid").isNotBlank() }
        .map { it.text("uuid") to "${it.text("name", "Unnamed action")} (${if (it.text("execution", "remote") == "local") "Local" else "Remote"})" }
        .sortedBy { it.second.lowercase() }
    selected.forEachIndexed { index, actionUuid ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                DropdownSetting("Action ${index + 1}", actionUuid, choices) { replacement ->
                    onChange(selected.toMutableList().also { it[index] = replacement }.filter(String::isNotBlank))
                }
            }
            IconButton(onClick = { onChange(selected.filterIndexed { selectedIndex, _ -> selectedIndex != index }) }) {
                Icon(Icons.Rounded.Delete, "Remove action")
            }
        }
    }
    OutlinedButton(
        onClick = { onChange(selected + actions.first().text("uuid")) },
        enabled = actions.isNotEmpty(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Rounded.Add, null)
        Text(if (actions.isEmpty()) "No compatible actions" else "Add action", Modifier.padding(start = 8.dp))
    }
}

@Composable private fun ConnectionActionsFields(value: JsonObject, update: (JsonObject) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val field = if (value.text("type") == "mysql") "sql_actions" else "ssh_actions"
    val actions = value.objects(field)
    if (value.text("type", "ssh") !in setOf("ssh", "mysql")) Text("Connection actions apply to SSH connections only.")
    else {
        actions.forEachIndexed { index, action ->
            SettingsSurface {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(listOf(normalizeActionFolder(action.text("folder")), action.text("name").ifBlank { "Action ${index + 1}" }).filter(String::isNotBlank).joinToString(" / "), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { update(value.with(field, JsonArray(actions.filterIndexed { i, _ -> i != index }))) }) { Icon(Icons.Rounded.Delete, "Remove action") }
                }
                TextSetting("Name", action.text("name")) { update(value.withAction(index, action.with("name", it))) }
                if (field != "sql_actions") DropdownSetting("Execution", action.text("execution", "remote"), listOf("remote" to "Remote", "local" to "Local")) { update(value.withAction(index, action.with("execution", it))) }
                ActionCommandsEditor(action.actionCommands(), sql = field == "sql_actions") { updated ->
                    update(value.withAction(index, action.with("commands", updated.toActionCommandsJson())))
                }
                SwitchSetting("Show in terminal context menu", "Expose this action in terminal menus", action.bool("show_in_context_menu", true)) { update(value.withAction(index, action.with("show_in_context_menu", it))) }
                if (action.bool("show_in_context_menu", true)) {
                    TextSetting("Folder", action.text("folder")) { update(value.withAction(index, action.with("folder", it))) }
                }
                if (action.text("execution", "remote") == "local") {
                    SwitchSetting("Suppress output", "Don't pipe this action's output to the terminal", action.bool("suppress_output", false)) { update(value.withAction(index, action.with("suppress_output", it))) }
                    PlatformSelector(action.strings("platforms").ifEmpty { listOf("all") }) { update(value.withAction(index, action.with("platforms", strings(it)))) }
                }
            }
        }
        OutlinedButton(onClick = { update(value.with(field, JsonArray(actions + if (field == "sql_actions") defaultAction().with("action_kind", "sql") else defaultAction()))) }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Add, null); Text("Add action", Modifier.padding(start = 8.dp)) }
    }
}

@Composable private fun SwitchField(value: JsonObject, key: String, label: String, update: (JsonObject) -> Unit) =
    SwitchSetting(label, "", value.bool(key)) { update(value.with(key, it)) }

private fun defaultConnection() = buildJsonObject {
    put("name", ""); put("type", "ssh"); put("folder", ""); put("ai_context", ""); putJsonArray("ai_memories") {}
    put("host", ""); put("port", 22); put("identity_uuid", JsonNull); put("auth_user", ""); put("auth_password", JsonNull); put("auth_private_key", JsonNull); put("auth_key_passphrase", JsonNull); put("uuid", UUID.randomUUID().toString())
    listOf("probe_connection_port", "ssh_compression", "ssh_force_selected_authentication", "sftp_compression", "sftp_force_selected_authentication", "ftp_active", "ftp_passive", "ftp_trace", "ftp_verbose", "override_globals").forEach { put(it, false) }
    put("probe_connection_timeout", 0); put("ssh_timeout", 0); put("sftp_timeout", 0)
    put("ssh_persistence", "none")
    put("database_name", ""); put("database_route", "direct"); put("database_tls_mode", "verify"); put("database_timeout", 30)
    put("database_ssh_profile", JsonNull); put("database_tls_certificate", JsonNull); putJsonArray("sql_actions") {}
    listOf("ssh_additional_options", "ssh_before_connection", "ssh_after_connection", "ssh_actions", "sftp_additional_options", "sftp_before_connection", "ftp_before_connection").forEach { putJsonArray(it) {} }
    put("ssh_proxy_jump", JsonNull); put("sftp_proxy_jump", JsonNull)
}

private fun normalizeConnectionForEditor(value: JsonObject): JsonObject = JsonObject(value + (
    "ssh_actions" to JsonArray(value.objects("ssh_actions").sortedWith(compareBy({ normalizeActionFolder(it.text("folder")).lowercase() }, { it.text("name").lowercase() })))
))

private fun normalizeConnection(value: JsonObject): JsonObject {
    val type = value.text("type", "ssh").lowercase()
    val actions = value.objects("ssh_actions").map { action ->
        val folder = normalizeActionFolder(action.text("folder"))
        JsonObject(action.filterKeys { it != "folder" } + if (folder.isEmpty()) emptyMap() else mapOf("folder" to JsonPrimitive(folder)))
    }.sortedWith(compareBy({ it.text("folder").lowercase() }, { it.text("name").lowercase() }))
    return JsonObject(value + mapOf(
        "name" to JsonPrimitive(value.text("name").trim()), "type" to JsonPrimitive(type),
        "folder" to JsonPrimitive(value.text("folder")), "host" to JsonPrimitive(value.text("host").trim()),
        "port" to JsonPrimitive(value.int("port", defaultPort(type))),
        "identity_uuid" to value.text("identity_uuid").takeIf(String::isNotBlank)?.let(::JsonPrimitive).orNull(),
        "ssh_actions" to JsonArray(actions)
    ) + if (value.text("identity_uuid").isNotBlank()) mapOf(
        "auth_user" to JsonPrimitive(""), "auth_password" to JsonNull, "auth_private_key" to JsonNull, "auth_key_passphrase" to JsonNull
    ) else emptyMap())
}


private fun JsonObject.with(key: String, value: String) = JsonObject(this + (key to JsonPrimitive(value)))
private fun JsonObject.with(key: String, value: Int) = JsonObject(this + (key to JsonPrimitive(value)))
private fun JsonObject.with(key: String, value: Boolean) = JsonObject(this + (key to JsonPrimitive(value)))
private fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))
private fun JsonObject.withNullable(key: String, value: String) = JsonObject(this + (key to if (value.isBlank()) JsonNull else JsonPrimitive(value)))
private fun JsonObject.withNumberText(key: String, value: String) = JsonObject(this + (key to (value.toIntOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(value))))
private fun JsonObject.withAction(index: Int, action: JsonObject): JsonObject {
    val field = if (text("type") == "mysql") "sql_actions" else "ssh_actions"
    val values = objects(field).toMutableList()
    values[index] = action
    return with(field, JsonArray(values))
}
private fun JsonElement?.orNull(): JsonElement = this ?: JsonNull
private fun strings(values: List<String>) = JsonArray(values.map(String::trimEnd).filter(String::isNotBlank).map(::JsonPrimitive))
private fun mergeActionLists(first: JsonElement?, second: JsonElement?): JsonArray {
    val values = ((first as? JsonArray).orEmpty() + (second as? JsonArray).orEmpty())
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
        .filter(String::isNotBlank)
        .distinct()
    return JsonArray(values.map(::JsonPrimitive))
}
private fun proxyJumpConnectionLabel(connection: JsonObject): String {
    val name = connection.text("name", connection.text("host", "Unnamed SSH connection"))
    val folder = connection.text("folder").takeIf(String::isNotBlank)
    val host = connection.text("auth_user").takeIf(String::isNotBlank)?.let { "$it@${connection.text("host")}" } ?: connection.text("host")
    val port = connection.text("port").takeIf { it.isNotBlank() && it != "22" }?.let { ":$it" }.orEmpty()
    val target = host.takeIf(String::isNotBlank)?.let { "$it$port" }
    return listOf(folder?.let { "$it / $name" } ?: name, target).filterNotNull().joinToString("  ")
}
private fun defaultAction() = buildJsonObject { put("uuid", UUID.randomUUID().toString()); put("name", ""); put("execution", "remote"); put("show_in_context_menu", true); putJsonArray("commands") {} }

private fun defaultPort(type: String) = when (type) { "mysql" -> 3306; "ftp" -> 21; else -> 22 }

/** The shared connection check (same rules and messages as the desktop editor), as the text to show. */
private fun checkConnection(draft: JsonObject, viewModel: SettingsViewModel, requireInlineLogin: Boolean = false): String =
    validateConnection(draft, viewModel.objectList("encrypted_entities"), requireInlineLogin)?.message.orEmpty()
