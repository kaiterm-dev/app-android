package dev.kaiterm.kaiterm.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.TableView
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.sync.SyncViewModel
import dev.kaiterm.shared.sync.CONNECTIONS_CSV_TEMPLATE
import dev.kaiterm.shared.sync.SyncUiState
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun SyncScreen(viewModel: SyncViewModel, onBackClick: () -> Unit, openBrowser: (String) -> Unit) {
    val state by viewModel.state.collectAsState()
    var code by remember { mutableStateOf("") }
    var passkeyCode by remember(state.passkeyUrl) { mutableStateOf("") }
    var recoveryCode by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var savingPassphrase by remember { mutableStateOf(false) }
    var confirmPasskeyReplacement by remember { mutableStateOf(false) }
    var confirmCsvExport by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var exportPasswordConfirmation by remember { mutableStateOf("") }
    var restorePassword by remember { mutableStateOf("") }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    var pendingCsv by remember { mutableStateOf<String?>(null) }
    var pendingWrite by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.refreshSession() }
    LaunchedEffect(state.busy) {
        if (!state.busy) savingPassphrase = false
    }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val content = pendingWrite
        pendingWrite = null
        if (uri != null && content != null) runCatching { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(content) } ?: error("Could not open the selected file.") }
            .onSuccess { viewModel.reportFileSaved("Backup saved.") }.onFailure(viewModel::reportFileError)
    }
    val createTemplate = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) runCatching { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(CONNECTIONS_CSV_TEMPLATE) } ?: error("Could not open the selected file.") }
            .onSuccess { viewModel.reportFileSaved("CSV template saved.") }.onFailure(viewModel::reportFileError)
    }
    val createCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val content = pendingWrite; pendingWrite = null
        if (uri != null && content != null) runCatching { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(content) } ?: error("Could not open the selected file.") }
            .onSuccess { viewModel.reportFileSaved("Connections CSV saved.") }.onFailure(viewModel::reportFileError)
    }
    val selectBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { readDocument(context.contentResolver.openInputStream(uri)?.use { it.readBytes() }, "backup") }
            .onSuccess { pendingRestore = it }.onFailure(viewModel::reportFileError)
    }
    val selectCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { readDocument(context.contentResolver.openInputStream(uri)?.use { it.readBytes() }, "CSV") }
            .onSuccess { pendingCsv = it }.onFailure(viewModel::reportFileError)
    }

    if (confirmPasskeyReplacement) {
        AlertDialog(
            onDismissRequest = { confirmPasskeyReplacement = false },
            title = { Text("Replace passkey?") },
            text = { Text("The current passkey and every existing recovery code will stop working after the new passkey is verified.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmPasskeyReplacement = false
                    viewModel.beginPasskey(enrollment = true, replace = true, openBrowser = openBrowser)
                }) { Text("Replace") }
            },
            dismissButton = { TextButton(onClick = { confirmPasskeyReplacement = false }) { Text("Cancel") } }
        )
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false; exportPassword = ""; exportPasswordConfirmation = "" },
            title = { Text("Export backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Use a password of at least 8 characters. Settings remain readable JSON, while passwords, private keys, passphrases, and API keys are encrypted.")
                    OutlinedTextField(exportPassword, { exportPassword = it }, label = { Text("Backup password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(
                        exportPasswordConfirmation,
                        { exportPasswordConfirmation = it },
                        label = { Text("Confirm backup password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = exportPasswordConfirmation.isNotEmpty() && exportPasswordConfirmation != exportPassword,
                        supportingText = if (exportPasswordConfirmation.isNotEmpty() && exportPasswordConfirmation != exportPassword) ({ Text("Passwords do not match.") }) else null
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = exportPassword.length >= 8 && exportPassword == exportPasswordConfirmation,
                    onClick = {
                        val password = exportPassword
                        showExportDialog = false
                        exportPassword = ""
                        exportPasswordConfirmation = ""
                        viewModel.createBackup(password) { content ->
                            pendingWrite = content
                            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                            createBackup.launch("kaiterm-backup-$stamp.json")
                        }
                    }
                ) { Text("Export") }
            },
            dismissButton = { TextButton(onClick = { showExportDialog = false; exportPassword = ""; exportPasswordConfirmation = "" }) { Text("Cancel") } }
        )
    }
    pendingRestore?.let { backup ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null; restorePassword = "" },
            title = { Text("Restore backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("This replaces local settings. It does not upload or change cloud settings.")
                    OutlinedTextField(restorePassword, { restorePassword = it }, label = { Text("Backup password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                }
            },
            confirmButton = { TextButton(enabled = restorePassword.length >= 8, onClick = { pendingRestore = null; viewModel.restoreBackup(backup, restorePassword); restorePassword = "" }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { pendingRestore = null; restorePassword = "" }) { Text("Cancel") } }
        )
    }
    pendingCsv?.let { csv ->
        AlertDialog(
            onDismissRequest = { pendingCsv = null },
            title = { Text("Import connections?") },
            text = { Text("New connections and generated login secrets will be appended locally. Nothing is uploaded automatically.") },
            confirmButton = { TextButton(onClick = { pendingCsv = null; viewModel.importConnectionsCsv(csv) }) { Text("Import") } },
            dismissButton = { TextButton(onClick = { pendingCsv = null }) { Text("Cancel") } }
        )
    }
    if (confirmCsvExport) {
        AlertDialog(
            onDismissRequest = { confirmCsvExport = false },
            title = { Text("Download unencrypted CSV?") },
            text = { Text("Anyone with the file can read its passwords and private keys.") },
            confirmButton = { TextButton(onClick = { confirmCsvExport = false; viewModel.createConnectionsCsv { pendingWrite = it; createCsv.launch("kaiterm-connections.csv") } }) { Text("Download") } },
            dismissButton = { TextButton(onClick = { confirmCsvExport = false }) { Text("Cancel") } }
        )
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(topBar = { MobileTopBar("Account & Data", onBackClick) }) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Encrypted Cloud Sync", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Use a sync passphrase to encrypt settings before they leave this device.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (state.message.isNotBlank()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (state.isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            state.message,
                            color = if (state.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(12.dp)
                        )
                    }
                }
            }
            if (!state.signedIn) {
                item {
                    SyncCard {
                        Text("Sign in", style = MaterialTheme.typography.titleMedium)
                        Text("First time here? Verify your account by email once, then add a passkey after signing in.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = state.email,
                            onValueChange = viewModel::setEmail,
                            label = { Text("Email") },
                            singleLine = true,
                            readOnly = state.verificationSent,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!state.verificationSent) {
                            Button(
                                onClick = viewModel::startEmailLogin,
                                enabled = !state.busy && state.email.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Set Up with Email") }
                        } else {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it.filter(Char::isDigit).take(6) },
                                label = { Text("Verification code") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { viewModel.verifyEmail(code) },
                                enabled = !state.busy && code.length == 6,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Verify") }
                            TextButton(
                                onClick = {
                                    code = ""
                                    viewModel.cancelEmailLogin()
                                },
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Cancel") }
                        }
                        if (!state.verificationSent) {
                            OutlinedButton(
                                onClick = { viewModel.beginPasskey(openBrowser = openBrowser) },
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Key, contentDescription = null)
                                Text("Sign in with Passkey", modifier = Modifier.padding(start = 8.dp))
                            }
                            if (state.passkeyUrl != null) {
                                OutlinedTextField(
                                    value = passkeyCode,
                                    onValueChange = {
                                        passkeyCode = it.filter(Char::isDigit).take(6)
                                        viewModel.enterPasskeyCode(passkeyCode)
                                    },
                                    label = { Text("Code shown in the browser") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                if (!state.verificationSent) {
                    item {
                        SyncCard {
                            Text("Recovery code", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = recoveryCode,
                                onValueChange = { recoveryCode = it },
                                label = { Text("Recovery code") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = {
                                    viewModel.loginWithRecoveryCode(recoveryCode)
                                    recoveryCode = ""
                                },
                                enabled = !state.busy && state.email.isNotBlank() && recoveryCode.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Use Recovery Code") }
                        }
                    }
                }
            } else {
                item {
                    AccountCard(
                        state = state,
                        viewModel = viewModel,
                        openBrowser = openBrowser,
                        confirmReplacement = { confirmPasskeyReplacement = true }
                    )
                }
                item {
                    SyncCard {
                        Text("Sync passphrase", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Use the same passphrase as desktop. It never leaves this device.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text(if (state.hasStoredPassphrase) "Saved in settings" else "Passphrase") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            trailingIcon = {
                                TextButton(
                                    onClick = { savingPassphrase = true; viewModel.savePassphrase(passphrase); passphrase = "" },
                                    enabled = !state.busy && passphrase.length >= 8
                                ) { Text("Save") }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = { viewModel.download("") },
                            enabled = !state.busy && state.hasStoredPassphrase,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                            Text("Download Cloud", modifier = Modifier.padding(start = 8.dp))
                        }
                        OutlinedButton(
                            onClick = { viewModel.uploadRetained() },
                            enabled = !state.busy && state.hasStoredPassphrase,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                            Text("Upload Local", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
            item {
                SyncCard {
                    Text("Backup / Restore", style = MaterialTheme.typography.titleMedium)
                    Text("Back up or restore all local settings and secrets.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { showExportDialog = true }, enabled = !state.busy && state.hasRetainedDocument, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null)
                        Text("Backup", modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(onClick = { selectBackup.launch(arrayOf("application/json", "text/json", "*/*")) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null)
                        Text("Restore", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            item {
                SyncCard {
                    Text("Connections CSV", style = MaterialTheme.typography.titleMedium)
                    Text("Import connections or download an unencrypted, importable copy.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { selectCsv.launch(arrayOf("text/csv", "text/comma-separated-values", "*/*")) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.TableView, contentDescription = null)
                        Text("Import CSV", modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(onClick = { confirmCsvExport = true }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null)
                        Text("Download CSV", modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(onClick = { createTemplate.launch("kaiterm-connections-template.csv") }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null)
                        Text("Download Template", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
    if (state.busy) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text(if (savingPassphrase) "Saving sync passphrase…" else "Working…", style = MaterialTheme.typography.titleMedium)
                        Text(if (savingPassphrase) "Encrypting and checking cloud settings." else "Please wait.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    }
}

private fun readDocument(bytes: ByteArray?, label: String): String {
    require(bytes != null) { "Could not open the selected $label file." }
    require(bytes.size <= 10 * 1024 * 1024) { "The selected $label file is larger than 10 MB." }
    return bytes.toString(Charsets.UTF_8)
}

@Composable
private fun AccountCard(
    state: SyncUiState,
    viewModel: SyncViewModel,
    openBrowser: (String) -> Unit,
    confirmReplacement: () -> Unit
) {
    SyncCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(state.userLabel.ifBlank { "KaiTerm account" }, style = MaterialTheme.typography.titleMedium)
                Text("Signed in", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = TerminalAccent)
        }
        Text(
            if (state.hasPasskey) "Passkey enabled. ${state.recoveryCodeCount} recovery codes remain."
            else "Add a passkey so future sign-ins do not need email.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = {
                if (state.hasPasskey) confirmReplacement()
                else viewModel.beginPasskey(enrollment = true, openBrowser = openBrowser)
            },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (state.hasPasskey) "Replace Passkey & Recovery Codes" else "Add Passkey") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { viewModel.refreshAccount() }, enabled = !state.busy) { Text("Refresh") }
            TextButton(onClick = viewModel::logout, enabled = !state.busy) { Text("Logout") }
        }
    }
}

@Composable
private fun SyncCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}
