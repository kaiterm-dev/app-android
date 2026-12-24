package dev.kaiterm.kaiterm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.BuildConfig
import dev.kaiterm.kaiterm.R

private val variableRows = listOf(
    "{name}" to "The name of the connection.",
    "{type}" to "The connection type, such as ssh, sftp, or ftp.",
    "{folder}" to "The folder the connection belongs to.",
    "{host}" to "The hostname or IP address.",
    "{host_rslv}" to "The selected host resolved to an IP address.",
    "{port}" to "The connection port.",
    "{identity_user}" to "The username from the selected secret, if stored.",
    "{identity_password}" to "The password from the selected secret, if stored.",
    "{identity_key_file}" to "Path to the selected secret key file, if any.",
    "{identity_key_passphrase}" to "The passphrase for the selected secret key.",
    "{proxy_port}" to "The dynamic SOCKS proxy port, if enabled.",
    "{proxy_host}" to "The SOCKS proxy host, currently 127.0.0.1 when enabled.",
    "{proxy_url}" to "The SOCKS proxy URL, such as socks5://127.0.0.1:12345.",
    "{uuid}" to "The connection UUID.",
    "{connection_path}" to "The folder plus connection name, useful for labels and paths.",
    "{user_host}" to "The SSH-style user@host target.",
    "{host_port}" to "The host:port pair.",
    "{home}" to "The current user home directory.",
    "{config_dir}" to "KaiTerm configuration directory.",
    "{password slug}" to "A saved secret password by slug.",
    "{user slug}" to "A saved secret username by slug.",
    "{key_file slug}" to "A saved secret key file by slug.",
    "{key_passphrase slug}" to "A saved secret key passphrase by slug."
)

@Composable
fun VariablesScreen(onBackClick: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val rows = remember(query) { variableRows.filter { (name, description) -> query.isBlank() || name.contains(query, true) || description.contains(query, true) } }
    Scaffold(topBar = { MobileTopBar("Variables", onBackClick) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Use these placeholders in actions, startup commands, tunnels, and runbooks.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
                OutlinedTextField(query, { query = it }, label = { Text("Search variables") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            }
            items(rows) { (name, description) ->
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(name, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private data class LegalDocument(val title: String, val asset: String)

private val legalDocuments = listOf(
    LegalDocument("KaiTerm license (GPL 3.0)", "legal/GPL-3.0.txt"),
    LegalDocument("Mobile third-party notices", "legal/MOBILE-THIRD-PARTY-NOTICES.txt"),
    LegalDocument("GNU Lesser General Public License 2.1", "legal/LGPL-2.1.txt"),
    LegalDocument("libssh2 license", "legal/libssh2.txt"),
    LegalDocument("Apache License 2.0", "legal/fonts/Apache-2.0.txt"),
    LegalDocument("SIL Open Font License", "legal/fonts/SIL-OFL-1.1.txt"),
    LegalDocument("Ubuntu Font License", "legal/fonts/Ubuntu-Font-Licence-1.0.txt"),
    LegalDocument("DejaVu font license", "legal/fonts/DejaVu-License.md"),
    LegalDocument("Hack font license", "legal/fonts/Hack-LICENSE.md"),
    LegalDocument("Gogh theme license", "legal/themes/Gogh-MIT-LICENSE.txt")
)

@Composable
fun AboutScreen(onBackClick: () -> Unit, openBrowser: (String) -> Unit) {
    val context = LocalContext.current
    var legal by remember { mutableStateOf<LegalDocument?>(null) }
    legal?.let { document ->
        val text = remember(document.asset) { context.assets.open(document.asset).bufferedReader().use { it.readText() } }
        AlertDialog(
            onDismissRequest = { legal = null },
            title = { Text(document.title) },
            text = { Text(text, modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton(onClick = { legal = null }) { Text("Close") } }
        )
    }
    Scaffold(topBar = { MobileTopBar("About", onBackClick) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(R.drawable.kaiterm_logo), contentDescription = null, tint = Color.Unspecified, modifier = Modifier.size(72.dp))
                    Text("KaiTerm", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                    Text("Terminal manager for SSH, SFTP, FTP, and local shells.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                AboutCard {
                    AboutValue("Version", BuildConfig.VERSION_NAME)
                    AboutValue("License", "GPL 3.0")
                    AboutLink("Homepage", "kaiterm.dev") { openBrowser("https://kaiterm.dev") }
                    AboutLink("Source code", "github.com/kaiterm-dev/app-android") { openBrowser("https://github.com/kaiterm-dev/app-android") }
                }
            }
            item { Text("Open-source licenses", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp)) }
            items(legalDocuments) { document -> AboutLink(document.title, "View license") { legal = document } }
        }
    }
}

@Composable private fun AboutCard(content: @Composable ColumnScope.() -> Unit) = Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content) }
@Composable private fun AboutValue(label: String, value: String) { Row(Modifier.fillMaxWidth()) { Text(label, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)); Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
@Composable private fun AboutLink(label: String, value: String, onClick: () -> Unit) = Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) { Row(Modifier.fillMaxWidth().padding(14.dp)) { Column(Modifier.weight(1f)) { Text(label, fontWeight = FontWeight.Medium); Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
