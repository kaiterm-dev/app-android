package dev.kaiterm.kaiterm.sync

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kaiterm.shared.sync.SettingsSchema
import dev.kaiterm.shared.sync.SyncRepository
import dev.kaiterm.shared.sync.SyncUiState
import dev.kaiterm.shared.sync.WorkspaceChanges
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SyncViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SyncRepository(application)
    private val _state = MutableStateFlow(snapshot())
    val state: StateFlow<SyncUiState> = _state.asStateFlow()
    private var passkeyJob: Job? = null

    init {
        viewModelScope.launch {
            WorkspaceChanges.syncStatusVersion.collect {
                _state.value = _state.value.copy(hasStoredPassphrase = repository.hasPassphrase)
            }
        }
        if (repository.signedIn && repository.hasPassphrase) {
            runAction("Cloud settings are up to date.") {
                val result = withContext(Dispatchers.IO) { repository.checkRemoteUpdates() }
                check(!result.conflict) { "Cloud settings changed on another device. Choose Download or Upload before saving again." }
            }
        }
    }

    fun setEmail(value: String) { _state.value = _state.value.copy(email = value) }
    fun refreshSession() {
        if (!repository.signedIn) return
        viewModelScope.launch {
            runCatching { repository.refreshInfo() }.onSuccess(::applySession)
        }
    }
    fun startEmailLogin() = runAction("Verification code sent.") { repository.startEmail(state.value.email); update { copy(verificationSent = true) } }
    fun cancelEmailLogin() { _state.value = _state.value.copy(verificationSent = false, message = "", isError = false) }
    fun verifyEmail(code: String) = runAction("Signed in.") { applySession(repository.verifyEmail(state.value.email, code)) }
    fun loginWithRecoveryCode(code: String) = runAction("Signed in. That recovery code has now been used.") {
        applySession(repository.loginWithRecoveryCode(state.value.email, code))
    }

    fun enterPasskeyCode(code: String) = repository.enterPasskeyCode(code)

    fun beginPasskey(enrollment: Boolean = false, replace: Boolean = false, openBrowser: (String) -> Unit) {
        passkeyJob?.cancel()
        passkeyJob = viewModelScope.launch {
            setBusy()
            runCatching {
                val started = if (enrollment) repository.startPasskeyEnrollment(replace) else repository.startPasskeyLogin()
                val url = started.getValue("browser_url").jsonPrimitive.content
                _state.value = _state.value.copy(
                    passkeyUrl = url,
                    message = if (enrollment) "Complete the passkey prompt in your browser." else "Approve the passkey in your browser, then enter the code it shows here."
                )
                openBrowser(url)
                repository.pollPasskey(
                    started.getValue("flow_id").jsonPrimitive.content,
                    started.getValue("poll_token").jsonPrimitive.content,
                    enrollment
                )
            }.onSuccess {
                runCatching { repository.refreshInfo() }
                _state.value = snapshot().copy(message = "Passkey ${if (enrollment) "updated" else "sign-in complete"}.")
            }.onFailure(::showError)
            _state.value = _state.value.copy(busy = false, passkeyUrl = null)
        }
    }

    fun download(passphrase: String) = runAction("Cloud settings downloaded.") {
        withContext(Dispatchers.IO) { repository.download(passphrase, preserveDirtyConfig = false) }
        WorkspaceChanges.syncStatusChanged()
    }

    fun savePassphrase(passphrase: String) {
        viewModelScope.launch {
            setBusy()
            try {
                repository.savePassphrase(passphrase)
            } catch (error: Exception) {
                showError(error)
                return@launch
            }
            WorkspaceChanges.syncStatusChanged()
            runCatching { withContext(Dispatchers.IO) { repository.syncAfterLocalSave() } }
                .onSuccess { result ->
                    WorkspaceChanges.syncStatusChanged()
                    _state.value = snapshot().copy(
                        message = if (result.conflict) "Sync passphrase saved, but cloud settings changed on another device. Choose Download or Upload." else "Sync passphrase saved and cloud settings are up to date.",
                        isError = result.conflict
                    )
                }
                .onFailure { error ->
                    _state.value = snapshot().copy(message = "Sync passphrase saved, but sync failed: ${error.message ?: "Unknown error."}", isError = true)
                }
            _state.value = _state.value.copy(busy = false)
        }
    }

    fun syncNow() = runAction("Cloud settings are up to date.") {
        val result = withContext(Dispatchers.IO) { repository.syncAfterLocalSave() }
        WorkspaceChanges.syncStatusChanged()
        check(!result.conflict) { "Cloud settings changed on another device. Choose Download or Upload before saving again." }
    }

    fun uploadRetained(passphrase: String = "") = runAction("Local settings uploaded.") {
        withContext(Dispatchers.IO) { repository.uploadRetained(passphrase, force = true) }
        WorkspaceChanges.syncStatusChanged()
    }
    fun createBackup(password: String, onReady: (String) -> Unit) = runResultAction("Backup is ready to save.") {
        val backup = withContext(Dispatchers.Default) { repository.exportBackup(password) }
        onReady(backup)
    }
    fun createConnectionsCsv(onReady: (String) -> Unit) = runResultAction("Connections CSV is ready to save.") {
        onReady(withContext(Dispatchers.Default) { repository.exportConnectionsCsv() })
    }
    fun restoreBackup(text: String, password: String) {
        viewModelScope.launch {
            setBusy()
            runCatching { withContext(NonCancellable + Dispatchers.IO) { repository.restoreBackup(text, password) } }
                .onSuccess { restored ->
                    WorkspaceChanges.syncStatusChanged()
                    _state.value = snapshot().copy(
                        message = "Backup restored locally with ${restored.connections} connection${if (restored.connections == 1) "" else "s"} and ${restored.clusters} cluster${if (restored.clusters == 1) "" else "s"}. Cloud settings were not changed."
                    )
                }
                .onFailure(::showError)
            _state.value = _state.value.copy(busy = false)
        }
    }
    fun importConnectionsCsv(text: String) {
        viewModelScope.launch {
            setBusy()
            runCatching { withContext(Dispatchers.Default) { repository.importConnectionsCsv(text) } }
                .onSuccess { result ->
                    val skipped = if (result.skippedRows > 0) " Skipped ${result.skippedRows} row${if (result.skippedRows == 1) "" else "s"}: ${result.skippedReasons.take(3).joinToString("; ")}." else ""
                    _state.value = snapshot().copy(message = "Imported ${result.connections.size} connection${if (result.connections.size == 1) "" else "s"} and ${result.secrets.size} secret${if (result.secrets.size == 1) "" else "s"}.$skipped Cloud settings were not changed.")
                }
                .onFailure(::showError)
            _state.value = _state.value.copy(busy = false)
        }
    }
    fun reportFileSaved(message: String) { _state.value = _state.value.copy(message = message, isError = false) }
    fun reportFileError(error: Throwable) = showError(error)
    fun refreshAccount(message: String = "Account refreshed.") = runAction(message) { applySession(repository.refreshInfo()) }
    fun logout() = runAction("Signed out.") { repository.logout() }

    private fun runAction(success: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            setBusy()
            runCatching { action() }.onSuccess {
                val current = _state.value
                val refreshed = snapshot()
                _state.value = refreshed.copy(
                    email = if (refreshed.signedIn) "" else current.email,
                    verificationSent = !refreshed.signedIn && current.verificationSent,
                    message = success
                )
            }.onFailure(::showError)
            _state.value = _state.value.copy(busy = false)
        }
    }

    private fun runResultAction(success: String, action: suspend () -> Unit) = runAction(success, action)

    private fun setBusy() { _state.value = _state.value.copy(busy = true, message = "", isError = false) }
    private fun showError(error: Throwable) {
        _state.value = _state.value.copy(busy = false, message = error.message ?: "Sync failed.", isError = true)
    }

    private fun applySession(result: JsonObject) {
        val user = result["user"] as? JsonObject ?: return
        applyUser(user)
    }

    private fun applyUser(user: JsonObject) {
        _state.value = snapshot().copy(
            userLabel = user["email"]?.jsonPrimitive?.content.orEmpty(),
            hasPasskey = user["has_passkey"]?.jsonPrimitive?.content == "true",
            recoveryCodeCount = user["recovery_code_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        )
    }

    private fun update(block: SyncUiState.() -> SyncUiState) { _state.value = _state.value.block() }

    private fun snapshot(): SyncUiState {
        val document = repository.retainedDocument
        val config = document?.get("config") as? JsonObject
        val user = repository.user?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        return SyncUiState(
            signedIn = repository.signedIn,
            userLabel = user?.get("email")?.jsonPrimitive?.content.orEmpty(),
            hasPasskey = user?.get("has_passkey")?.jsonPrimitive?.content == "true",
            recoveryCodeCount = user?.get("recovery_code_count")?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
            revision = repository.revision,
            updatedAt = repository.updatedAt,
            connectionCount = runCatching { document?.get("connections")?.jsonArray?.size ?: 0 }.getOrDefault(0),
            configFieldCount = config?.size ?: 0,
            unknownConfigFields = config?.keys?.count { it !in SettingsSchema.configFields } ?: 0,
            hasRetainedDocument = document != null,
            hasStoredPassphrase = repository.hasPassphrase
        )
    }
}
