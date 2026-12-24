package dev.kaiterm.kaiterm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

@Composable
fun AppearanceSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var colorMode by remember { mutableStateOf(viewModel.text("color_mode", "system")) }
    var fontFamily by remember { mutableStateOf(viewModel.text("font_family", "Noto Sans")) }
    var fontSize by remember { mutableStateOf(viewModel.number("font_size", 14)) }
    var accent by remember { mutableStateOf(viewModel.text("accent_color", "#58a6ff")) }
    var theme by remember { mutableStateOf(viewModel.text("theme", "KaiTerm Dark")) }
    var customColors by remember { mutableStateOf(viewModel.boolean("tree_colors_enabled", true)) }
    var folderColor by remember { mutableStateOf(viewModel.text("tree_color_folder", "#ffffff")) }
    var clusterColor by remember { mutableStateOf(viewModel.text("tree_color_cluster", "#ff9f6e")) }
    var sshColor by remember { mutableStateOf(viewModel.text("tree_color_ssh", "#8ff0a4")) }
    var sftpColor by remember { mutableStateOf(viewModel.text("tree_color_sftp", "#f9f06b")) }
    var mysqlColor by remember { mutableStateOf(viewModel.text("tree_color_mysql", "#62d6e8")) }
    var ftpColor by remember { mutableStateOf(viewModel.text("tree_color_ftp", "#dc8add")) }
    var sidebarRight by remember { mutableStateOf(viewModel.boolean("sidebar_on_right", false)) }
    var showTypes by remember { mutableStateOf(viewModel.boolean("show_connection_type", true)) }
    var showHosts by remember { mutableStateOf(viewModel.boolean("show_connection_host", true)) }
    AutoSaveEffect(viewModel, mapOf(
        "color_mode" to JsonPrimitive(colorMode), "font_family" to JsonPrimitive(fontFamily), "font_size" to JsonPrimitive(fontSize.toIntOrNull()?.coerceIn(8, 48) ?: 14),
        "accent_color" to JsonPrimitive(accent), "theme" to JsonPrimitive(theme), "tree_colors_enabled" to JsonPrimitive(customColors),
        "tree_color_folder" to JsonPrimitive(folderColor), "tree_color_cluster" to JsonPrimitive(clusterColor), "tree_color_ssh" to JsonPrimitive(sshColor),
        "tree_color_mysql" to JsonPrimitive(mysqlColor), "tree_color_sftp" to JsonPrimitive(sftpColor), "tree_color_ftp" to JsonPrimitive(ftpColor),
        "sidebar_on_right" to JsonPrimitive(sidebarRight),
        "show_connection_type" to JsonPrimitive(showTypes), "show_connection_host" to JsonPrimitive(showHosts)
    ))
    SettingsPanel("Appearance", onBackClick, viewModel) {
        item { SearchableDropdownSetting("Font family", fontFamily, viewModel.fontFamilies) { fontFamily = it } }
        item { TextSetting("Font size", fontSize, KeyboardType.Number) { fontSize = it } }
        item { ChoiceSetting("Color mode", colorMode, listOf("system" to "System", "light" to "Light", "dark" to "Dark")) { colorMode = it } }
        item { SearchableDropdownSetting("Theme", theme, viewModel.themeNames) { theme = it } }
        item { ColorSetting("Accent", accent) { accent = it } }
        item { SwitchSetting("Show connection type", "Display protocol labels in Fleetbook", showTypes) { showTypes = it } }
        item { SwitchSetting("Show connection host", "Display hosts in connection lists", showHosts) { showHosts = it } }
        item { SwitchSetting("Customize tree colors", "Use custom colors in the connection tree", customColors) { customColors = it } }
        if (customColors) {
            item { ColorSetting("Folder color", folderColor) { folderColor = it } }
            item { ColorSetting("Cluster color", clusterColor) { clusterColor = it } }
            item { ColorSetting("SSH color", sshColor) { sshColor = it } }
            item { ColorSetting("SFTP color", sftpColor) { sftpColor = it } }
            item { ColorSetting("MySQL / MariaDB color", mysqlColor) { mysqlColor = it } }
            item { ColorSetting("FTP color", ftpColor) { ftpColor = it } }
        }
        item { SwitchSetting("Sidebar on right", "Desktop layout preference", sidebarRight) { sidebarRight = it } }
    }
}

@Composable
fun TerminalSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var cursor by remember { mutableStateOf(viewModel.text("cursor_shape", "block")) }
    var disconnect by remember { mutableStateOf(viewModel.text("on_disconnect_behavior", "wait_for_key")) }
    var mobileAfterActions by remember { mutableStateOf(viewModel.text("mobile_after_connection_actions", "ask")) }
    var retainHistory by remember { mutableStateOf(viewModel.boolean("retain_terminal_history_on_reconnect", false)) }
    var hideFromHistory by remember { mutableStateOf(viewModel.boolean("hide_commands_from_history", true)) }
    var scrollback by remember { mutableStateOf(viewModel.number("scrollback_lines", -1)) }
    var scrollOnKey by remember { mutableStateOf(viewModel.boolean("scroll_on_keystroke", true)) }
    var scrollbar by remember { mutableStateOf(viewModel.boolean("scrollbar_visible", true)) }
    var bell by remember { mutableStateOf(viewModel.boolean("audible_bell", false)) }
    AutoSaveEffect(viewModel, mapOf("retain_terminal_history_on_reconnect" to JsonPrimitive(retainHistory), "hide_commands_from_history" to JsonPrimitive(hideFromHistory), "cursor_shape" to JsonPrimitive(cursor), "on_disconnect_behavior" to JsonPrimitive(disconnect), "mobile_after_connection_actions" to JsonPrimitive(mobileAfterActions), "scrollback_lines" to JsonPrimitive(scrollback.toIntOrNull() ?: -1), "scroll_on_keystroke" to JsonPrimitive(scrollOnKey), "scrollbar_visible" to JsonPrimitive(scrollbar), "audible_bell" to JsonPrimitive(bell)))
    SettingsPanel("Terminal", onBackClick, viewModel) {
        item { ChoiceSetting("Cursor shape", cursor, listOf("block" to "Block", "underline" to "Underline", "bar" to "Bar")) { cursor = it } }
        item { ChoiceSetting("On disconnect", disconnect, listOf("wait_for_key" to "Wait for key", "exit" to "Close immediately")) { disconnect = it } }
        item { ChoiceSetting("After connection actions on mobile", mobileAfterActions, listOf("ask" to "Ask", "run_remote" to "Run remote actions without prompting", "never" to "Never run")) { mobileAfterActions = it } }
        item { SwitchSetting("Retain terminal history on reconnect", "Keep the previous terminal output", retainHistory) { retainHistory = it } }
        item { SwitchSetting("Hide KaiTerm commands from shell history", "Keep actions, AI and MCP commands out of bash and zsh history", hideFromHistory) { hideFromHistory = it } }
        item { TextSetting("Scrollback lines", scrollback, KeyboardType.Number) { scrollback = it } }
        item { SwitchSetting("Scroll on keystroke", "Return to the prompt when typing", scrollOnKey) { scrollOnKey = it } }
        item { SwitchSetting("Scrollbar visible", "Show terminal scroll position", scrollbar) { scrollbar = it } }
        item { SwitchSetting("Audible bell", "Play terminal bell sounds", bell) { bell = it } }
    }
}

@Composable
fun ConnectionSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var probe by remember { mutableStateOf(viewModel.boolean("probe_connection_port", false)) }
    var probeTimeout by remember { mutableStateOf(viewModel.number("probe_connection_timeout", 5)) }
    var stagger by remember { mutableStateOf(viewModel.number("connection_stagger", 0)) }
    AutoSaveEffect(viewModel, mapOf("probe_connection_port" to JsonPrimitive(probe), "probe_connection_timeout" to JsonPrimitive(probeTimeout.toIntOrNull() ?: 5), "connection_stagger" to JsonPrimitive(stagger.toDoubleOrNull() ?: 0.0)))
    SettingsPanel("Connections", onBackClick, viewModel) {
        item { SwitchSetting("Probe connection port", "Check host availability before connecting", probe) { probe = it } }
        item { TextSetting("Probe connection timeout", probeTimeout, KeyboardType.Number, enabled = probe) { probeTimeout = it } }
        item { TextSetting("Connections and commands stagger", stagger, KeyboardType.Decimal) { stagger = it } }
    }
}

@Composable
fun SshSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var selectedAuth by remember { mutableStateOf(viewModel.boolean("ssh_force_selected_authentication", false)) }
    var compression by remember { mutableStateOf(viewModel.boolean("ssh_compression", false)) }
    var timeout by remember { mutableStateOf(viewModel.number("ssh_timeout", 30)) }
    var options by remember { mutableStateOf(viewModel.stringList("ssh_additional_options")) }
    AutoSaveEffect(viewModel, mapOf(
        "ssh_force_selected_authentication" to JsonPrimitive(selectedAuth), "ssh_compression" to JsonPrimitive(compression),
        "ssh_timeout" to JsonPrimitive(timeout.toIntOrNull() ?: 30),
        "ssh_additional_options" to JsonArray(options.map(String::trim).filter(String::isNotEmpty).map(::JsonPrimitive))
    ))
    SettingsPanel("SSH", onBackClick, viewModel) {
        item { SwitchSetting("Use selected authentication only", "Do not try additional SSH identities", selectedAuth) { selectedAuth = it } }
        item { SwitchSetting("Compression", "Enable SSH transport compression", compression) { compression = it } }
        item { TextSetting("Timeout", timeout, KeyboardType.Number) { timeout = it } }
        item { EditableStringList("Additional options", options) { options = it } }
    }
}

@Composable
fun SftpSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var selectedAuth by remember { mutableStateOf(viewModel.boolean("sftp_force_selected_authentication", false)) }
    var compression by remember { mutableStateOf(viewModel.boolean("sftp_compression", false)) }
    var timeout by remember { mutableStateOf(viewModel.number("sftp_timeout", 30)) }
    var options by remember { mutableStateOf(viewModel.stringList("sftp_additional_options")) }
    AutoSaveEffect(viewModel, mapOf(
        "sftp_force_selected_authentication" to JsonPrimitive(selectedAuth), "sftp_compression" to JsonPrimitive(compression),
        "sftp_timeout" to JsonPrimitive(timeout.toIntOrNull() ?: 30),
        "sftp_additional_options" to JsonArray(options.map(String::trim).filter(String::isNotEmpty).map(::JsonPrimitive))
    ))
    SettingsPanel("SFTP", onBackClick, viewModel) {
        item { SwitchSetting("Use selected authentication only", "Do not try additional SFTP identities", selectedAuth) { selectedAuth = it } }
        item { SwitchSetting("Compression", "Enable SFTP transport compression", compression) { compression = it } }
        item { TextSetting("Timeout", timeout, KeyboardType.Number) { timeout = it } }
        item { EditableStringList("Additional options", options) { options = it } }
    }
}

@Composable
fun FtpSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var active by remember { mutableStateOf(viewModel.boolean("ftp_active", false)) }
    var passive by remember { mutableStateOf(viewModel.boolean("ftp_passive", false)) }
    var trace by remember { mutableStateOf(viewModel.boolean("ftp_trace", false)) }
    var verbose by remember { mutableStateOf(viewModel.boolean("ftp_verbose", false)) }
    AutoSaveEffect(viewModel, mapOf("ftp_active" to JsonPrimitive(active), "ftp_passive" to JsonPrimitive(passive), "ftp_trace" to JsonPrimitive(trace), "ftp_verbose" to JsonPrimitive(verbose)))
    SettingsPanel("FTP", onBackClick, viewModel) {
        item { SwitchSetting("Active", "Use active FTP mode", active) { active = it } }
        item { SwitchSetting("Passive", "Use passive FTP mode", passive) { passive = it } }
        item { SwitchSetting("Trace", "Show FTP protocol tracing", trace) { trace = it } }
        item { SwitchSetting("Verbose", "Show FTP diagnostic output", verbose) { verbose = it } }
    }
}

@Composable
fun ShortcutsSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    val config by viewModel.config.collectAsState()
    val saved = config["keyboard_shortcuts"]?.jsonObject ?: JsonObject(emptyMap())
    var shortcuts by remember(saved) {
        mutableStateOf(shortcutDefinitions.associate { (id, _, defaultValue) ->
            id to (saved[id]?.jsonPrimitive?.contentOrNull ?: defaultValue)
        })
    }
    AutoSaveEffect(viewModel, mapOf("keyboard_shortcuts" to JsonObject(shortcuts.mapValues { JsonPrimitive(it.value.trim()) })))
    SettingsPanel("Shortcuts", onBackClick, viewModel) {
        shortcutDefinitions.forEach { (id, label, defaultValue) ->
            item { TextSetting(label, shortcuts[id] ?: defaultValue) { shortcuts = shortcuts + (id to it) } }
        }
    }
}

@Composable
fun SecretsSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var draft by remember { mutableStateOf<JsonObject?>(null) }
    val config by viewModel.config.collectAsState()
    SettingsPanel("Secrets", onBackClick, viewModel) {
        item { Text("Saved secrets", style = MaterialTheme.typography.titleMedium) }
        val secrets = config["encrypted_entities"]?.let { runCatching { it.jsonArray }.getOrNull() }.orEmpty()
        if (secrets.isEmpty()) item { Text("No secrets saved.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(secrets.size) { index ->
            val secret = secrets[index].jsonObject
            SettingsSurface {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(secret["label"]?.jsonPrimitive?.content ?: "Secret")
                        Text(secretTypeChoices.toMap()[secret["type"]?.jsonPrimitive?.content] ?: "Password", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { draft = secret }) { Text("Edit") }
                    IconButton(onClick = { viewModel.deleteSecret(secret["uuid"]?.jsonPrimitive?.content.orEmpty()) }) { Icon(Icons.Rounded.Delete, "Delete secret") }
                }
            }
        }
        item { OutlinedButton(onClick = { draft = buildJsonObject { put("uuid", java.util.UUID.randomUUID().toString()); put("type", "login_password") } }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Add, null); Text("Add secret", Modifier.padding(start = 8.dp)) } }
        draft?.let { current -> item { SecretEditor(current, { draft = it }, {
            if (viewModel.saveSecret(current)) draft = null
        }, { draft = null }) } }
    }
}

private val secretTypeChoices = listOf(
    "password" to "Password", "login_password" to "Login password", "login_key" to "Login key",
    "ssh_agent" to "SSH agent identity", "tls_certificate" to "TLS CA certificate"
)

private val shortcutDefinitions = listOf(
    Triple("edit_selected", "Edit selected item", "Alt+E"),
    Triple("focus_search", "Focus search", "Primary+F"),
    Triple("toggle_connection_tree", "Collapse or expand connection tree", "Primary+Alt+B"),
    Triple("split_horizontal", "Split horizontally", "Primary+Alt+H"),
    Triple("split_vertical", "Split vertically", "Primary+Alt+V"),
    Triple("copy_terminal", "Copy terminal selection", "Primary+Shift+C"),
    Triple("paste_terminal", "Paste into terminal", "Primary+Shift+V"),
    Triple("duplicate_terminal", "Duplicate terminal", "Primary+Shift+D"),
    Triple("open_local_terminal", "Open local terminal", "Primary+Shift+T"),
    Triple("switch_tab_previous", "Previous tab", "Shift+ArrowLeft"),
    Triple("switch_tab_next", "Next tab", "Shift+ArrowRight")
)

@Composable
private fun SecretEditor(value: JsonObject, update: (JsonObject) -> Unit, save: () -> Unit, cancel: () -> Unit) = SettingsSurface {
    val type = value["type"]?.jsonPrimitive?.contentOrNull ?: "password"
    val keyType = type == "login_key"
    Text(if (value["label"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()) "New secret" else "Edit secret", style = MaterialTheme.typography.titleMedium)
    DropdownSetting("Type", type, secretTypeChoices) { update(value.setting("type", it)) }
    TextSetting("Name", value.settingText("label")) { update(value.setting("label", it)) }
    TextSetting("Slug", value.settingText("slug")) { update(value.setting("slug", it)) }
    if (type !in setOf("password", "tls_certificate")) TextSetting("Username", value.settingText("user")) { update(value.setting("user", it)) }
    if (type !in setOf("login_key", "ssh_agent", "tls_certificate")) SecretTextSetting(if (value["password"] is JsonObject) "Saved password" else "Password", value.settingText("password")) { update(value.setting("password", it)) }
    if (type == "login_key") {
        TextSetting(if (value["private_key"] is JsonObject) "Saved private key" else "Private key", value.settingText("private_key"), singleLine = false) { update(value.setting("private_key", it)) }
        SecretTextSetting(if (value["key_passphrase"] is JsonObject) "Saved key passphrase" else "Key passphrase", value.settingText("key_passphrase")) { update(value.setting("key_passphrase", it)) }
    }
    if (keyType || type == "ssh_agent" || type == "tls_certificate") TextSetting(if (type == "tls_certificate") "CA certificate (PEM)" else "Public key", value.settingText("public_key"), singleLine = false) { update(value.setting("public_key", it)) }
    if (type == "ssh_agent") TextSetting("Agent fingerprint", value.settingText("agent_fingerprint")) { update(value.setting("agent_fingerprint", it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(cancel, Modifier.weight(1f)) { Text("Cancel") }
        Button(save, Modifier.weight(1f)) { Text("Save secret") }
    }
}

private fun JsonObject.setting(key: String, value: String) = JsonObject(this + (key to JsonPrimitive(value)))
private fun JsonObject.settingText(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

@Composable
internal fun SettingsPanel(title: String, onBackClick: () -> Unit, viewModel: SettingsViewModel, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val message by viewModel.message.collectAsState()
    Scaffold(topBar = { MobileTopBar(title, onBackClick) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (message.isNotBlank()) item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(12.dp))
                }
            }
            content()
        }
    }
}

@Composable internal fun ChoiceSetting(label: String, value: String, choices: List<Pair<String, String>>, onChange: (String) -> Unit) = SettingsSurface {
    Text(label, style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { choices.forEach { (key, text) -> FilterChip(selected = value == key, onClick = { onChange(key) }, label = { Text(text) }) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchableDropdownSetting(label: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    SearchableChoiceSetting(label, selected, options.map { it to it }, onSelect)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchableChoiceSetting(label: String, selected: String, choices: List<Pair<String, String>>, onSelect: (String) -> Unit) {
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
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = true)
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            filtered.take(60).forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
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

@Composable
private fun ColorSetting(label: String, value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val color = remember(value) { parseColor(value) }
    SettingsSurface {
        Row(
            Modifier.fillMaxWidth().clickable { open = true },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = MaterialTheme.shapes.small,
                color = color,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {}
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(value.uppercase(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Choose", color = MaterialTheme.colorScheme.primary)
        }
    }
    if (open) {
        ColorPickerDialog(
            label = label,
            initial = color,
            onDismiss = { open = false },
            onSelect = {
                onChange(String.format("#%06x", it.toArgb() and 0xFFFFFF))
                open = false
            }
        )
    }
}

@Composable
private fun ColorPickerDialog(label: String, initial: Color, onDismiss: () -> Unit, onSelect: (Color) -> Unit) {
    val initialHsv = remember(initial) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) }
    }
    var hue by remember(initial) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(initial) { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember(initial) { mutableFloatStateOf(initialHsv[2]) }
    val selected = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth().height(72.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = selected,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {}
                Text(String.format("#%06X", selected.toArgb() and 0xFFFFFF))
                ColorSlider("Hue", hue, 0f..360f) { hue = it }
                ColorSlider("Saturation", saturation, 0f..1f) { saturation = it }
                ColorSlider("Brightness", brightness, 0f..1f) { brightness = it }
            }
        },
        confirmButton = { TextButton(onClick = { onSelect(selected) }) { Text("Select") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ColorSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
internal fun EditableStringList(label: String, values: List<String>, onChange: (List<String>) -> Unit) = SettingsSurface {
    Text(label, style = MaterialTheme.typography.titleSmall)
    values.forEachIndexed { index, value ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = value,
                onValueChange = { updated -> onChange(values.toMutableList().also { it[index] = updated }) },
                label = { Text("Option ${index + 1}") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onChange(values.filterIndexed { itemIndex, _ -> itemIndex != index }) }) {
                Icon(Icons.Rounded.Delete, contentDescription = "Remove option")
            }
        }
    }
    OutlinedButton(onClick = { onChange(values + "") }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.Add, contentDescription = null)
        Text("Add option", modifier = Modifier.padding(start = 8.dp))
    }
}

private fun parseColor(value: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(value))
}.getOrDefault(Color.White)

@Composable internal fun TextSetting(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, enabled: Boolean = true, singleLine: Boolean = true, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = keyboard), enabled = enabled, singleLine = singleLine, modifier = Modifier.fillMaxWidth())

@Composable internal fun SecretTextSetting(label: String, value: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, label = { Text(label) }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())

@Composable internal fun SwitchSetting(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title); Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable internal fun SettingsSurface(content: @Composable ColumnScope.() -> Unit) = Surface(
    shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
) { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }

@Composable
internal fun AutoSaveEffect(viewModel: SettingsViewModel, values: Map<String, JsonElement>) {
    var initialized by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    val latestValues by rememberUpdatedState(values)
    LaunchedEffect(values) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        pending = true
        delay(450)
        viewModel.save(values)
        pending = false
    }
    DisposableEffect(viewModel) { onDispose { if (pending) viewModel.save(latestValues) } }
}

@Composable internal fun SaveButton(onClick: () -> Unit) = Button(onClick, Modifier.fillMaxWidth()) { Text("Save settings") }
