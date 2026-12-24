package dev.kaiterm.kaiterm.settings

import dev.kaiterm.shared.settings.staggerMillis
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kaiterm.shared.sync.SyncRepository
import dev.kaiterm.shared.sync.WorkspaceChanges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)
    private val syncRepository = SyncRepository(application)
    private val _config = MutableStateFlow(repository.config())
    val config = _config.asStateFlow()
    private val _message = MutableStateFlow("")
    val message = _message.asStateFlow()
    private val _syncConflictPending = MutableStateFlow(false)
    val syncConflictPending = _syncConflictPending.asStateFlow()
    private val _syncConflictBusy = MutableStateFlow(false)
    val syncConflictBusy = _syncConflictBusy.asStateFlow()
    private val _workspaceVersion = MutableStateFlow(0)
    val workspaceVersion = _workspaceVersion.asStateFlow()
    val fontFamilies = DesktopSettingsResources.fontFamilies
    val themeNames by lazy { DesktopSettingsResources.themeNames(application) }

    init {
        viewModelScope.launch {
            config.collect { dev.kaiterm.shared.actions.HistoryHiding.enabled = it["hide_commands_from_history"]?.jsonPrimitive?.booleanOrNull ?: true }
        }
        viewModelScope.launch {
            WorkspaceChanges.version.collect {
                _config.value = repository.config()
                _workspaceVersion.value++
            }
        }
        viewModelScope.launch {
            var initial = true
            WorkspaceChanges.conflictVersion.collect {
                if (initial) initial = false else _syncConflictPending.value = true
            }
        }
    }

    fun text(key: String, default: String) = _config.value[key]?.jsonPrimitive?.content ?: default
    fun boolean(key: String, default: Boolean) = _config.value[key]?.jsonPrimitive?.booleanOrNull ?: default
    /** The "Connections and commands stagger" setting, in milliseconds (pause between connections and between commands). */
    fun staggerMs(): Long = _config.value.staggerMillis()
    fun number(key: String, default: Number) = _config.value[key]?.jsonPrimitive?.content ?: default.toString()
    fun stringList(key: String) = (_config.value[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
    fun objectList(key: String): List<JsonObject> = (_config.value[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    fun connections() = repository.connections()
    /** The saved document with the shared defaults filled in, as the shared runbook engine reads it. */
    fun workspaceDocument() = dev.kaiterm.shared.sync.DefaultSettings.withDefaults(repository.document())
    fun clusters() = repository.clusters()
    fun secrets() = repository.secrets()
    fun recentConnections(limit: Int = 5): List<JsonObject> {
        val entries = (repository.connections().map { it to "connection" } + repository.clusters().map { it to "cluster" })
            .associateBy { it.first.textValue("uuid") }
        return repository.recentConnectionUuids().mapNotNull { uuid ->
            entries[uuid]?.let { (entry, kind) -> JsonObject(entry + ("_recent_kind" to JsonPrimitive(kind))) }
        }.take(limit)
    }
    fun resolveConnection(connection: JsonObject) = repository.resolveConnection(connection)
    fun resolveSecretPlaceholder(field: String, slug: String): String = repository.resolveSecretPlaceholder(field, slug)
    fun acknowledgedOptionsWarning(connectionUuid: String): String? = repository.acknowledgedOptionsWarning(connectionUuid)
    fun rememberedStartupActions(connectionUuid: String): String? = repository.rememberedStartupActions(connectionUuid)
    fun markConnectionUsed(uuid: String) {
        repository.markConnectionUsed(uuid)
        _workspaceVersion.value++
    }
    fun markClusterUsed(uuid: String) = markConnectionUsed(uuid)

    fun saveConnection(connection: JsonObject): Boolean = runCatching { repository.saveConnection(connection) }
        .onSuccess { syncAfterSave("Connection saved.") }
        .onFailure { _message.value = it.message ?: "Could not save connection." }
        .isSuccess

    fun saveCluster(cluster: JsonObject): Boolean = runCatching { repository.saveCluster(cluster) }
        .onSuccess { syncAfterSave("Cluster saved.") }
        .onFailure { _message.value = it.message ?: "Could not save cluster." }
        .isSuccess

    fun deleteConnection(uuid: String) {
        repository.deleteConnection(uuid)
        _workspaceVersion.value++
        syncAfterSave("Connection deleted.")
    }
    fun deleteCluster(uuid: String) {
        repository.deleteCluster(uuid)
        _workspaceVersion.value++
        syncAfterSave("Cluster deleted.")
    }

    fun save(values: Map<String, JsonElement>): Boolean = runCatching { repository.updateConfig(values) }
        .onSuccess { _config.value = repository.config(); syncAfterSave("Settings saved.") }
        .onFailure { _message.value = it.message ?: "Could not save settings." }
        .isSuccess
    fun reportError(value: String) { _message.value = value }

    fun saveAiConfigurations(value: JsonArray): Boolean =
        runCatching { repository.saveAiConfigurations(value) }
            .onSuccess { _config.value = repository.config(); syncAfterSave("AI settings saved.") }
            .onFailure { _message.value = it.message ?: "Could not save AI configurations." }
            .isSuccess

    fun refreshAiModels(configuration: JsonObject, apiKey: String, onLoaded: (List<String>) -> Unit) {
        viewModelScope.launch {
            _message.value = "Refreshing models…"
            runCatching { withContext(Dispatchers.IO) { repository.loadAiModels(configuration, apiKey) } }
                .onSuccess { models -> onLoaded(models); _message.value = "Loaded ${models.size} model${if (models.size == 1) "" else "s"}." }
                .onFailure { _message.value = it.message ?: "Could not refresh models." }
        }
    }

    fun resolveAiApiKey(configuration: JsonObject): String = repository.resolveAiApiKey(configuration)

    fun saveAiMemory(connectionUuid: String, text: String): Boolean = runCatching {
        repository.saveConnectionAiMemory(connectionUuid, text)
    }.onSuccess {
        _config.value = repository.config()
        _workspaceVersion.value++
        syncAfterSave("AI memory saved.")
    }.onFailure {
        _message.value = it.message ?: "Could not save AI memory."
    }.isSuccess

    fun acknowledgeOptionsWarning(connectionUuid: String, checksum: String): Boolean = runCatching {
        repository.acknowledgeConnectionOptionsWarning(connectionUuid, checksum)
    }.onSuccess {
        _config.value = repository.config()
        _workspaceVersion.value++
    }.isSuccess

    fun rememberStartupActions(connectionUuid: String, checksum: String): Boolean = runCatching {
        repository.rememberStartupActions(connectionUuid, checksum)
    }.onSuccess {
        _config.value = repository.config()
        _workspaceVersion.value++
    }.isSuccess

    fun saveSecret(value: JsonObject): Boolean = runCatching { repository.saveSecret(value) }
        .onSuccess { _config.value = repository.config(); syncAfterSave("Secret encrypted and saved.") }
        .onFailure { _message.value = it.message ?: "Could not save secret." }
        .isSuccess

    fun deleteSecret(uuid: String) {
        repository.deleteSecret(uuid)
        _config.value = repository.config()
        syncAfterSave("Secret deleted.")
    }

    fun startAutoSyncChecks() {
        viewModelScope.launch {
            syncOnOpen()
            while (true) {
                delay(300_000)
                checkForRemoteSyncUpdates()
            }
        }
    }

    fun syncOnOpen() {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { syncRepository.checkRemoteUpdates() } }
                .onSuccess { result ->
                    if (result.reason == "downloaded_remote_changes") {
                        _config.value = repository.config()
                        _workspaceVersion.value++
                        _message.value = "Cloud settings downloaded."
                    } else if (result.conflict) {
                        _message.value = "Cloud settings changed on another device. Open Account & Data to choose download or upload."
                        _syncConflictPending.value = true
                    }
                }
        }
    }

    fun checkForRemoteSyncUpdates() = syncOnOpen()

    private fun syncAfterSave(localMessage: String) {
        _message.value = "$localMessage Uploading cloud settings..."
        viewModelScope.launch {
            runCatching { withContext(NonCancellable + Dispatchers.IO) { syncRepository.syncAfterLocalSave() } }
                .onSuccess { result ->
                    _config.value = repository.config()
                    _workspaceVersion.value++
                    _message.value = when {
                        result.conflict -> {
                            _syncConflictPending.value = true
                            "$localMessage Cloud settings changed on another device. Choose which configuration should win."
                        }
                        result.reason == "no_changes" -> "$localMessage Cloud upload skipped because nothing changed."
                        result.reason == "downloaded_remote_changes" -> "$localMessage Cloud settings were newer and have been downloaded."
                        result.reason == "not_configured" -> "$localMessage Cloud sync is not configured."
                        result.skipped -> localMessage
                        else -> "$localMessage Cloud settings uploaded."
                    }
                }
                .onFailure { _message.value = "$localMessage Cloud sync failed: ${it.message ?: "Unknown error."}" }
        }
    }

    fun resolveSyncConflict(downloadCloud: Boolean) {
        if (_syncConflictBusy.value) return
        viewModelScope.launch {
            _syncConflictBusy.value = true
            runCatching {
                withContext(Dispatchers.IO) {
                    if (downloadCloud) syncRepository.download("", preserveDirtyConfig = false)
                    else syncRepository.uploadRetained(force = true)
                }
            }.onSuccess {
                _syncConflictPending.value = false
                _config.value = repository.config()
                _workspaceVersion.value++
                _message.value = if (downloadCloud) "Cloud settings downloaded." else "Current settings uploaded."
            }.onFailure {
                _message.value = "Could not resolve cloud sync conflict: ${it.message ?: "Unknown error."}"
            }
            _syncConflictBusy.value = false
        }
    }

    private fun JsonObject.textValue(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
}
