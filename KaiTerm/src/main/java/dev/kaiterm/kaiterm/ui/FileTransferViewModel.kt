package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.ssh.connectVerified
import dev.kaiterm.shared.ssh.HostKeyVerifier
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kaiterm.shared.ssh.NativeFileTransferBackend
import dev.kaiterm.shared.ssh.FileTransferBackend
import dev.kaiterm.shared.ssh.FileTransferParams
import dev.kaiterm.shared.ssh.FileTransferSession
import dev.kaiterm.shared.ssh.RemoteFileEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed class FileTransferState {
    data object Disconnected : FileTransferState()
    data object Connecting : FileTransferState()
    data object Loading : FileTransferState()
    data class Connected(val path: String, val entries: List<RemoteFileEntry>, val encrypted: Boolean = true) : FileTransferState()
    data class Failed(val message: String) : FileTransferState()
}

enum class FileTransferPane { Local, Remote }

data class LocalPaneState(
    val stack: List<LocalFolder> = emptyList(),
    val entries: List<LocalFileEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
) {
    val current: LocalFolder? get() = stack.lastOrNull()
}

data class TransferItem(
    val id: Long,
    val name: String,
    val toRemote: Boolean,
    val transferred: Long = 0,
    val total: Long = 0,
    val finished: Boolean = false,
    val error: String? = null
)

class FileTransferViewModel(
    application: Application,
    private val backend: FileTransferBackend = NativeFileTransferBackend(),
    private val hostKeyStore: HostKeyStore = HostKeyStore(application),
    private val localFileSession: LocalFileSession = LocalFileSession(application)
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, NativeFileTransferBackend(), HostKeyStore(application), LocalFileSession(application))

    private val _state = MutableStateFlow<FileTransferState>(FileTransferState.Disconnected)
    val state: StateFlow<FileTransferState> = _state.asStateFlow()

    private val _pane = MutableStateFlow(FileTransferPane.Remote)
    val pane: StateFlow<FileTransferPane> = _pane.asStateFlow()

    private val _localState = MutableStateFlow(LocalPaneState())
    val localState: StateFlow<LocalPaneState> = _localState.asStateFlow()

    private val _transfers = MutableStateFlow<List<TransferItem>>(emptyList())
    val transfers: StateFlow<List<TransferItem>> = _transfers.asStateFlow()

    private val transferLock = Mutex()
    private val transferJobs = mutableMapOf<Long, Job>()
    private var nextTransferId = 0L

    init {
        localFileSession.savedRoot()?.let { root -> loadLocal(listOf(root)) }
    }

    private val _hostKeyFingerprint = MutableStateFlow<String?>(null)
    val hostKeyFingerprint: StateFlow<String?> = _hostKeyFingerprint.asStateFlow()

    private val hostKeyPrompt = DeferredHostKeyPrompt(_hostKeyFingerprint)
    private val hostKeyVerifier = HostKeyVerifier(hostKeyStore, hostKeyPrompt)
    private var session: FileTransferSession? = null
    private var lastParams: FileTransferParams? = null
    private var currentPath = "."

    fun connect(params: FileTransferParams) {
        viewModelScope.launch {
            if (_state.value !is FileTransferState.Disconnected && _state.value !is FileTransferState.Failed) return@launch
            lastParams = params
            currentPath = "."
            _state.value = FileTransferState.Connecting
            val result = backend.connectVerified(params, hostKeyVerifier)
            result.fold(
                onSuccess = {
                    session = it
                    load(".")
                },
                onFailure = { _state.value = FileTransferState.Failed(it.message ?: "File transfer connection failed.") }
            )
        }
    }

    fun load(path: String = currentPath) {
        viewModelScope.launch {
            val activeSession = session ?: return@launch
            currentPath = path.ifBlank { "." }
            _state.value = FileTransferState.Loading
            activeSession.list(currentPath).fold(
                onSuccess = { _state.value = FileTransferState.Connected(currentPath, it, activeSession.encrypted) },
                onFailure = { _state.value = FileTransferState.Failed(it.message ?: "Directory listing failed.") }
            )
        }
    }

    fun trustHostKey(trust: Boolean) {
        hostKeyPrompt.answer(trust)
    }

    fun reconnect() {
        viewModelScope.launch {
            // A running transfer still uses the session, so it must have stopped before the session is freed.
            transferJobs.values.toList().forEach { it.cancelAndJoin() }
            session?.close()
            session = null
            _state.value = FileTransferState.Disconnected
            lastParams?.let(::connect)
        }
    }

    fun close(onClosed: () -> Unit) {
        viewModelScope.launch {
            transferJobs.values.toList().forEach { it.cancelAndJoin() }
            session?.close()
            session = null
            _state.value = FileTransferState.Disconnected
            onClosed()
        }
    }

    fun selectPane(value: FileTransferPane) {
        _pane.value = value
    }

    fun openLocalFolder(treeUri: Uri) {
        val root = localFileSession.selectTree(treeUri)
        loadLocal(listOf(root))
    }

    fun openLocal(entry: LocalFileEntry) {
        if (!entry.directory) return
        loadLocal(_localState.value.stack + LocalFolder(entry.name, entry.uri))
    }

    fun localParent() {
        val stack = _localState.value.stack
        if (stack.size > 1) loadLocal(stack.dropLast(1))
    }

    fun refreshLocal() {
        loadLocal(_localState.value.stack)
    }

    private fun loadLocal(stack: List<LocalFolder>) {
        val folder = stack.lastOrNull() ?: run { _localState.value = LocalPaneState(); return }
        viewModelScope.launch {
            _localState.value = _localState.value.copy(stack = stack, loading = true, error = null)
            localFileSession.list(folder).fold(
                onSuccess = { entries -> _localState.value = _localState.value.copy(stack = stack, entries = entries, loading = false) },
                onFailure = { error -> _localState.value = _localState.value.copy(stack = stack, loading = false, error = error.message ?: "Could not list the local folder.") }
            )
        }
    }

    fun createFolder(name: String) {
        when (_pane.value) {
            FileTransferPane.Remote -> viewModelScope.launch {
                val activeSession = session ?: return@launch
                activeSession.createDirectory(joinRemotePath(currentPath, name)).fold(
                    onSuccess = { load() },
                    onFailure = { _state.value = FileTransferState.Failed(it.message ?: "Could not create the folder.") }
                )
            }
            FileTransferPane.Local -> {
                val folder = _localState.value.current ?: return
                viewModelScope.launch {
                    localFileSession.createDirectory(folder, name).fold(
                        onSuccess = { refreshLocal() },
                        onFailure = { error -> _localState.value = _localState.value.copy(error = error.message ?: "Could not create the folder.") }
                    )
                }
            }
        }
    }

    fun deleteRemote(entry: RemoteFileEntry) {
        viewModelScope.launch {
            val activeSession = session ?: return@launch
            activeSession.delete(entry.path, entry.directory).fold(
                onSuccess = { load() },
                onFailure = { _state.value = FileTransferState.Failed(it.message ?: "Could not delete ${entry.name}.") }
            )
        }
    }

    fun deleteLocal(entry: LocalFileEntry) {
        viewModelScope.launch {
            localFileSession.delete(entry).fold(
                onSuccess = { refreshLocal() },
                onFailure = { error -> _localState.value = _localState.value.copy(error = error.message ?: "Could not delete ${entry.name}.") }
            )
        }
    }

    /** Downloads a remote file into the local pane's current folder. */
    fun download(entry: RemoteFileEntry) {
        val activeSession = session ?: return
        val folder = _localState.value.current ?: return
        val id = nextTransferId++
        addTransfer(TransferItem(id, entry.name, toRemote = false, total = entry.size))
        var targetUri: Uri? = null
        runTransfer(id, cleanupOnFailure = { targetUri?.let { localFileSession.delete(it, entry.name) } }) {
            val uri = localFileSession.createFile(folder, entry.name).getOrThrow()
            targetUri = uri
            var transferred = 0L
            var lastReported = 0L
            localFileSession.openOutput(uri).use { stream ->
                activeSession.download(entry.path) { buffer, length ->
                    stream.write(buffer, 0, length)
                    transferred += length
                    if (transferred - lastReported >= PROGRESS_REPORT_BYTES) {
                        lastReported = transferred
                        updateTransfer(id) { it.copy(transferred = transferred) }
                    }
                }.getOrThrow()
            }
            refreshLocal()
            transferred
        }
    }

    /** Uploads a local file into the remote pane's current directory. */
    fun upload(entry: LocalFileEntry) {
        val activeSession = session ?: return
        val id = nextTransferId++
        addTransfer(TransferItem(id, entry.name, toRemote = true, total = entry.size))
        val targetPath = joinRemotePath(currentPath, entry.name)
        // Set once the remote file was opened for writing: before that, a failure must not delete an existing remote file.
        var uploadStarted = false
        runTransfer(id, cleanupOnFailure = { if (uploadStarted) activeSession.delete(targetPath, false) }) {
            var transferred = 0L
            var lastReported = 0L
            localFileSession.openInput(entry.uri).use { stream ->
                activeSession.upload(targetPath) { buffer ->
                    uploadStarted = true
                    val count = stream.read(buffer)
                    if (count > 0) {
                        transferred += count
                        if (transferred - lastReported >= PROGRESS_REPORT_BYTES) {
                            lastReported = transferred
                            updateTransfer(id) { it.copy(transferred = transferred) }
                        }
                    }
                    count
                }.getOrThrow()
            }
            load()
            transferred
        }
    }

    fun cancelTransfer(id: Long) {
        transferJobs[id]?.cancel()
    }

    fun dismissTransfer(id: Long) {
        _transfers.update { transfers -> transfers.filterNot { it.id == id } }
    }

    private fun runTransfer(id: Long, cleanupOnFailure: suspend () -> Unit, block: suspend () -> Long) {
        val job = viewModelScope.launch {
            var started = false
            try {
                transferLock.withLock {
                    started = true
                    val transferred = block()
                    updateTransfer(id) { it.copy(transferred = transferred, finished = true) }
                }
            } catch (error: CancellationException) {
                withContext(NonCancellable) {
                    if (started) cleanupOnFailure()
                    updateTransfer(id) { it.copy(finished = true, error = "Cancelled") }
                }
            } catch (error: Exception) {
                if (started) cleanupOnFailure()
                updateTransfer(id) { it.copy(finished = true, error = error.message ?: "Transfer failed.") }
            } finally {
                transferJobs.remove(id)
            }
        }
        transferJobs[id] = job
    }

    private fun addTransfer(item: TransferItem) {
        _transfers.update { (it + item).takeLast(MAX_TRANSFER_HISTORY) }
    }

    private fun updateTransfer(id: Long, update: (TransferItem) -> TransferItem) {
        _transfers.update { transfers -> transfers.map { if (it.id == id) update(it) else it } }
    }

    private companion object {
        const val PROGRESS_REPORT_BYTES = 256 * 1024L
        const val MAX_TRANSFER_HISTORY = 10
    }
}

private fun joinRemotePath(parent: String, name: String): String {
    val normalized = parent.ifBlank { "." }
    return if (normalized == "." || normalized == "/") "/$name" else "${normalized.trimEnd('/')}/$name"
}
