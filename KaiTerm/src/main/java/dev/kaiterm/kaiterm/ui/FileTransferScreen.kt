package dev.kaiterm.kaiterm.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.kaiterm.shared.ssh.FileTransferParams
import dev.kaiterm.shared.ssh.RemoteFileEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileTransferScreen(
    viewModel: FileTransferViewModel,
    params: FileTransferParams,
    onCloseClick: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val hostKeyFingerprint by viewModel.hostKeyFingerprint.collectAsState()
    val pane by viewModel.pane.collectAsState()
    val localState by viewModel.localState.collectAsState()
    val transfers by viewModel.transfers.collectAsState()
    // System back closes the connection too, as the Close button does.
    BackHandler { onCloseClick() }

    var creatingFolder by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<DeleteTarget?>(null) }

    val chooseFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.openLocalFolder(uri)
    }

    Scaffold { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp)
                ) {
                    SecondaryTabRow(selectedTabIndex = pane.ordinal, containerColor = Color.Transparent, divider = {}) {
                        Tab(selected = pane == FileTransferPane.Local, onClick = { viewModel.selectPane(FileTransferPane.Local) }, text = { Text("Local") })
                        Tab(selected = pane == FileTransferPane.Remote, onClick = { viewModel.selectPane(FileTransferPane.Remote) }, text = { Text("Remote") })
                    }
                }

                Box(Modifier.weight(1f)) {
                    when (pane) {
                        FileTransferPane.Local -> LocalPaneContent(
                            localState = localState,
                            canTransfer = state is FileTransferState.Connected,
                            onOpen = viewModel::openLocal,
                            onUp = viewModel::localParent,
                            onUpload = viewModel::upload,
                            onDelete = { deleteTarget = DeleteTarget.Local(it) },
                            onChooseFolder = { chooseFolder.launch(null) }
                        )
                        FileTransferPane.Remote -> RemotePaneContent(
                            state = state,
                            canTransfer = localState.current != null,
                            onOpenPath = viewModel::load,
                            onDownload = viewModel::download,
                            onDelete = { deleteTarget = DeleteTarget.Remote(it) },
                            onReconnect = viewModel::reconnect,
                            onClose = onCloseClick
                        )
                    }
                }

                if (transfers.isNotEmpty()) {
                    TransferQueuePanel(
                        transfers = transfers,
                        onCancel = viewModel::cancelTransfer,
                        onDismiss = viewModel::dismissTransfer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            FloatingRuntimeToolbar {
                ToolbarIconButton("New folder", { creatingFolder = true }) { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) }
                if (pane == FileTransferPane.Local) {
                    ToolbarIconButton("Choose folder", { chooseFolder.launch(null) }) { Icon(Icons.Rounded.FolderOpen, contentDescription = null) }
                } else {
                    ToolbarIconButton("Refresh", { viewModel.load() }) { Icon(Icons.Rounded.Refresh, contentDescription = null) }
                }
                ToolbarIconButton("Close", onCloseClick) { Icon(Icons.Rounded.Close, contentDescription = null) }
            }

            hostKeyFingerprint?.let { fingerprint ->
                AlertDialog(
                    onDismissRequest = { viewModel.trustHostKey(false) },
                    title = { Text("Verify Host Key") },
                    text = { Text("The host key fingerprint is:\n$fingerprint\n\nDo you trust this host?") },
                    confirmButton = { Button(onClick = { viewModel.trustHostKey(true) }) { Text("Trust") } },
                    dismissButton = { TextButton(onClick = { viewModel.trustHostKey(false) }) { Text("Cancel") } }
                )
            }

            if (creatingFolder) {
                NewFolderDialog(
                    onDismiss = { creatingFolder = false },
                    onCreate = { name -> creatingFolder = false; viewModel.createFolder(name) }
                )
            }

            deleteTarget?.let { target ->
                when (target) {
                    is DeleteTarget.Local -> DeleteConfirmDialog(
                        target.entry.name, target.entry.directory, local = true,
                        onDismiss = { deleteTarget = null },
                        onConfirm = { deleteTarget = null; viewModel.deleteLocal(target.entry) }
                    )
                    is DeleteTarget.Remote -> DeleteConfirmDialog(
                        target.entry.name, target.entry.directory, local = false,
                        onDismiss = { deleteTarget = null },
                        onConfirm = { deleteTarget = null; viewModel.deleteRemote(target.entry) }
                    )
                }
            }
        }
    }
}

private sealed class DeleteTarget {
    data class Local(val entry: LocalFileEntry) : DeleteTarget()
    data class Remote(val entry: RemoteFileEntry) : DeleteTarget()
}

@Composable
private fun LocalPaneContent(
    localState: LocalPaneState,
    canTransfer: Boolean,
    onOpen: (LocalFileEntry) -> Unit,
    onUp: () -> Unit,
    onUpload: (LocalFileEntry) -> Unit,
    onDelete: (LocalFileEntry) -> Unit,
    onChooseFolder: () -> Unit
) {
    val folder = localState.current
    if (folder == null) {
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            SettingsSurface {
                Text("No local folder selected", style = MaterialTheme.typography.titleMedium)
                Text("Choose a folder to browse and transfer files.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onChooseFolder, Modifier.fillMaxWidth()) { Text("Choose folder") }
            }
        }
        return
    }
    val rows = localState.entries.map { entry ->
        FileBrowserRow(
            key = entry.uri.toString(),
            name = entry.name,
            directory = entry.directory,
            detail = if (entry.directory) "DIR" else formatEntrySize(entry.size),
            onClick = { if (entry.directory) onOpen(entry) },
            transferLabel = if (!entry.directory) "Upload to Remote" else null,
            onTransfer = if (!entry.directory && canTransfer) ({ onUpload(entry) }) else null,
            onDelete = { onDelete(entry) }
        )
    }
    FileBrowserPane(
        title = folder.name,
        canGoUp = localState.stack.size > 1,
        loading = localState.loading,
        error = localState.error,
        rows = rows,
        onUp = onUp
    )
}

@Composable
private fun RemotePaneContent(
    state: FileTransferState,
    canTransfer: Boolean,
    onOpenPath: (String) -> Unit,
    onDownload: (RemoteFileEntry) -> Unit,
    onDelete: (RemoteFileEntry) -> Unit,
    onReconnect: () -> Unit,
    onClose: () -> Unit
) {
    when (state) {
        FileTransferState.Disconnected, FileTransferState.Connecting, FileTransferState.Loading ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is FileTransferState.Connected -> {
            val rows = state.entries.map { entry ->
                FileBrowserRow(
                    key = "${entry.path}:${entry.directory}",
                    name = entry.name,
                    directory = entry.directory,
                    detail = if (entry.directory) "DIR" else formatEntrySize(entry.size),
                    onClick = { if (entry.directory) onOpenPath(entry.path) },
                    transferLabel = if (!entry.directory) "Download to Local" else null,
                    onTransfer = if (!entry.directory && canTransfer) ({ onDownload(entry) }) else null,
                    onDelete = { onDelete(entry) }
                )
            }
            FileBrowserPane(
                title = pathLabel(state.path),
                canGoUp = state.path != "." && state.path != "/",
                loading = false,
                error = if (state.encrypted) null else "Warning: this connection is not encrypted.",
                rows = rows,
                onUp = { onOpenPath(parentPath(state.path)) }
            )
        }
        is FileTransferState.Failed -> FileTransferFailure(state.message, onReconnect, onClose)
    }
}

@Composable
private fun FileTransferFailure(message: String, onReconnect: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Connection Failed") },
        text = { Text(message) },
        confirmButton = { Button(onClick = onReconnect) { Text("Reconnect") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}

private fun pathLabel(path: String) = if (path == ".") "Remote home" else path
private fun parentPath(path: String): String {
    val normalized = path.trimEnd('/')
    if (normalized.isBlank() || normalized == "." || normalized == "/") return "."
    val parent = normalized.substringBeforeLast('/', "")
    return parent.ifBlank { "/" }
}

private fun formatEntrySize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}
