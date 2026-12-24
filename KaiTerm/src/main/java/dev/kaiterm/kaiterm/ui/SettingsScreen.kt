package dev.kaiterm.kaiterm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    onAppearanceClick: () -> Unit,
    onTerminalClick: () -> Unit,
    onConnectionClick: () -> Unit,
    onSecretsClick: () -> Unit,
    onSshClick: () -> Unit,
    onSftpClick: () -> Unit,
    onFtpClick: () -> Unit,
    onDatabaseClick: () -> Unit,
    onSqlActionsClick: () -> Unit,
    onActionsClick: () -> Unit,
    onTunnelsClick: () -> Unit,
    onRunbooksClick: () -> Unit,
    onAiClick: () -> Unit,
    onVariablesClick: () -> Unit,
    onAboutClick: () -> Unit,
    onSyncClick: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp)
        ) {
            item {
                Text("KaiTerm", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Configure this mobile workspace.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
                )
            }
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column {
                        SettingsRow("Appearance", "Theme and interface density", Icons.Rounded.Palette, onAppearanceClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("Terminal", "Cursor, scrollback and behavior", Icons.Rounded.Terminal, onTerminalClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("Connections", "Display, probing and stagger", Icons.Rounded.AccountTree, onConnectionClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("Secrets", "Passwords, logins and private keys", Icons.Rounded.Key, onSecretsClick)
                    }
                }
            }
            item {
                Text(
                    "Protocols",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)
                )
            }
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column {
                        SettingsRow("SSH", "Authentication and transport defaults", Icons.Rounded.Lan, onSshClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("SFTP", "Authentication and transfer defaults", Icons.Rounded.FolderOpen, onSftpClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("MySQL / MariaDB", "TLS and database defaults", Icons.Rounded.Lan, onDatabaseClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("FTP", "Transfer mode and diagnostics", Icons.Rounded.SwapHoriz, onFtpClick)
                    }
                }
            }
            item {
                Text(
                    "Automation",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)
                )
            }
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column {
                        SettingsRow("SQL Actions", "Reusable SQL statements", Icons.AutoMirrored.Rounded.Rule, onSqlActionsClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("SSH Actions", "Reusable commands", Icons.AutoMirrored.Rounded.Rule, onActionsClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("Runbooks", "Ordered fleet command workflows", Icons.Rounded.Checklist, onRunbooksClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("Tunnels", "Reusable SSH port forwards", Icons.AutoMirrored.Rounded.AltRoute, onTunnelsClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("AI", "Provider and model configurations", Icons.Rounded.AutoAwesome, onAiClick)
                    }
                }
            }
            item {
                Text(
                    "Advanced",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)
                )
            }
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column {
                        SettingsRow("Variables", "Placeholders for actions and automation", Icons.Rounded.DataObject, onVariablesClick)
                    }
                }
            }
            item {
                Text(
                    "KaiTerm",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 20.dp, bottom = 12.dp)
                )
            }
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column {
                        SettingsRow("Account & Data", "Sync and local storage", Icons.Rounded.CloudSync, onSyncClick)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SettingsRow("About", "Version and open-source licenses", Icons.Rounded.Info, onAboutClick)
                    }
                }
            }
            item {
                Text(
                    "Settings are stored in the complete desktop-compatible document and retain unsupported fields.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsRow(title: String, subtitle: String, icon: ImageVector, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
