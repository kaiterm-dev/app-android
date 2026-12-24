package dev.kaiterm.kaiterm.settings

import dev.kaiterm.shared.sync.DefaultSettings
import dev.kaiterm.shared.connection.ConnectionResolver
import dev.kaiterm.shared.connection.HostTrust
import dev.kaiterm.shared.database.DatabaseParams

import android.content.Context
import android.util.Log
import dev.kaiterm.shared.sync.SecureSyncStore
import dev.kaiterm.shared.sync.SyncCrypto
import dev.kaiterm.shared.ssh.ConnectionParams
import dev.kaiterm.shared.ssh.FileTransferParams
import dev.kaiterm.shared.ai.AI_PROVIDERS
import dev.kaiterm.shared.ai.validateAiConfigurations
import dev.kaiterm.shared.ai.normalizeAiMemoryText
import dev.kaiterm.shared.secrets.slugifySecret
import dev.kaiterm.shared.secrets.uniqueSecretSlug
import dev.kaiterm.shared.secrets.validateSecrets
import dev.kaiterm.shared.ai.addConnectionAiMemory
import dev.kaiterm.shared.ai.fetchAiModels
import kotlinx.serialization.json.*
import java.util.UUID

class SettingsRepository(context: Context) {
    private val store = SecureSyncStore(context)

    fun document(): JsonObject = store.loadDocument() ?: buildJsonObject {
        put("config", buildJsonObject {})
        put("connections", buildJsonArray {})
    }

    /** The saved settings over the shipped defaults, so a setting nobody changed reads the same on every device. */
    fun config(): JsonObject = DefaultSettings.withDefaults(document())["config"]?.jsonObject ?: JsonObject(emptyMap())
    fun connections(): List<JsonObject> = (document()["connections"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    fun clusters(): List<JsonObject> = (document()["clusters"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    fun recentConnectionUuids(): List<String> = store.recentConnectionUuids
    fun markConnectionUsed(uuid: String) {
        if (uuid.isBlank()) return
        store.recentConnectionUuids = listOf(uuid) + store.recentConnectionUuids.filterNot { it == uuid }
    }

    fun saveConnection(connection: JsonObject) {
        val current = document()
        val securedConnection = secureConnectionCredentials(connection)
        val uuid = securedConnection["uuid"]?.jsonPrimitive?.contentOrNull
        val connections = (current["connections"] as? JsonArray)?.toMutableList().orEmpty().toMutableList()
        val index = connections.indexOfFirst { (it as? JsonObject)?.get("uuid")?.jsonPrimitive?.contentOrNull == uuid }
        if (index >= 0) connections[index] = securedConnection else connections += securedConnection
        save(JsonObject(current + ("connections" to JsonArray(connections))))
    }

    fun resolveConnection(connection: JsonObject): ConnectionResolution {
        val resolution = resolveConnectionInternal(connection)
        return if (resolution.error != null) resolution
        else resolution.copy(connectionUuid = connection.textValue("uuid").ifBlank { null })
    }

    private fun resolveConnectionInternal(connection: JsonObject): ConnectionResolution = runCatching {
        val resolved = ConnectionResolver(document(), ::materializeSecret).resolve(connection)
        ConnectionResolution(
            terminalParams = resolved.terminalParams, databaseParams = resolved.databaseParams, fileTransferParams = resolved.fileTransferParams,
            warnings = resolved.warnings, warningConfiguration = resolved.warningConfiguration,
            trust = resolved.trust, proxyTrust = resolved.proxyTrust
        )
    }.getOrElse {
        Log.e(SSH_LOG_TAG, "Failed to resolve connection: ${it::class.simpleName}")
        ConnectionResolution(error = it.message ?: "This connection could not be opened.")
    }

    fun resolveSecretPlaceholder(field: String, slug: String): String =
        ConnectionResolver(document(), ::materializeSecret).secretPlaceholder(field, slug)

    private fun secureConnectionCredentials(connection: JsonObject): JsonObject {
        if (connection.textValue("identity_uuid").isNotBlank()) return JsonObject(connection + mapOf(
            "auth_password" to JsonNull, "auth_private_key" to JsonNull, "auth_key_passphrase" to JsonNull
        ))
        return JsonObject(connection.mapValues { (key, value) ->
            if (key !in setOf("auth_password", "auth_private_key", "auth_key_passphrase") || value !is JsonPrimitive || value is JsonNull || value.content.isEmpty()) value
            else store.encryptLocalSecret(value.content)
        })
    }

    fun saveCluster(cluster: JsonObject) {
        val current = document()
        val uuid = cluster["uuid"]?.jsonPrimitive?.contentOrNull
        val clusters = (current["clusters"] as? JsonArray)?.toMutableList().orEmpty().toMutableList()
        val index = clusters.indexOfFirst { (it as? JsonObject)?.get("uuid")?.jsonPrimitive?.contentOrNull == uuid }
        if (index >= 0) clusters[index] = cluster else clusters += cluster
        save(JsonObject(current + ("clusters" to JsonArray(clusters))))
    }

    fun deleteConnection(uuid: String) = deleteFromList("connections", uuid)
    fun deleteCluster(uuid: String) = deleteFromList("clusters", uuid)

    fun saveConnectionAiMemory(connectionUuid: String, text: String) {
        val normalized = normalizeAiMemoryText(text)
        require(normalized.isNotBlank()) { "Enter a memory to save." }
        save(addConnectionAiMemory(document(), connectionUuid, normalized, java.time.Instant.now().toString()) { UUID.randomUUID().toString() })
    }

    fun acknowledgeConnectionOptionsWarning(connectionUuid: String, checksum: String) {
        store.acknowledgeOptionsWarning(connectionUuid, checksum)
    }

    fun rememberStartupActions(connectionUuid: String, checksum: String) {
        store.rememberStartupActions(connectionUuid, checksum)
    }

    fun acknowledgedOptionsWarning(connectionUuid: String): String? = store.acknowledgedOptionsWarning(connectionUuid)
    fun rememberedStartupActions(connectionUuid: String): String? = store.rememberedStartupActions(connectionUuid)

    private fun deleteFromList(key: String, uuid: String) {
        val current = document()
        val values = (current[key] as? JsonArray)?.filterNot { (it as? JsonObject)?.get("uuid")?.jsonPrimitive?.contentOrNull == uuid }.orEmpty()
        save(JsonObject(current + (key to JsonArray(values))))
    }

    fun updateConfig(values: Map<String, JsonElement>) {
        val current = document()
        val config = current["config"]?.jsonObject ?: JsonObject(emptyMap())
        val updated = JsonObject(config + values)
        save(JsonObject(current + ("config" to updated)))
    }

    fun secrets(): List<JsonObject> = config()["encrypted_entities"]?.jsonArray
        ?.mapNotNull { it as? JsonObject }
        .orEmpty()

    fun saveSecret(value: JsonObject) {
        val supported = setOf("password", "login_password", "login_key", "ssh_agent", "tls_certificate")
        val uuid = value["uuid"]?.jsonPrimitive?.contentOrNull?.ifBlank { null } ?: UUID.randomUUID().toString()
        val type = value["type"]?.jsonPrimitive?.contentOrNull?.takeIf(supported::contains) ?: "password"
        val label = value["label"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        require(label.isNotEmpty()) { "Enter a secret name." }
        val existing = secrets().firstOrNull { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }
        val keyType = type == "login_key"
        val slugValue = value["slug"]?.jsonPrimitive?.contentOrNull.orEmpty().trim().ifBlank { slugifySecret(label) }
        val saved = buildJsonObject {
            put("uuid", uuid); put("type", type); put("label", label); put("slug", slugValue)
            put("user", if (type == "password" || type == "tls_certificate") "" else value.textValue("user"))
            putSecretReplacement("password", value, existing, type != "login_key" && type != "ssh_agent" && type != "tls_certificate")
            putSecretReplacement("private_key", value, existing, type == "login_key")
            putSecretReplacement("key_passphrase", value, existing, type == "login_key")
            put("public_key", if (keyType || type == "ssh_agent" || type == "tls_certificate") value.textValue("public_key") else "")
            put("agent_fingerprint", if (type == "ssh_agent") value.textValue("agent_fingerprint") else "")
        }
        require(type !in setOf("password", "login_password") || saved["password"] !is JsonNull) { "Enter the password." }
        require(type != "login_password" || saved.textValue("user").isNotBlank()) { "Enter the username." }
        require(type != "login_key" || saved["private_key"] !is JsonNull || saved.textValue("public_key").isNotBlank()) { "Enter a private or public key." }
        require(type != "ssh_agent" || saved.textValue("user").isNotBlank() || saved.textValue("public_key").isNotBlank() || saved.textValue("agent_fingerprint").isNotBlank()) { "Enter an SSH agent username, public key, or fingerprint." }
        val values = secrets().toMutableList()
        val index = values.indexOfFirst { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid }
        if (index >= 0) values[index] = saved else values += saved
        validateSecrets(values)?.let { throw IllegalArgumentException(it) }
        updateConfig(mapOf("encrypted_entities" to JsonArray(values)))
    }

    fun deleteSecret(uuid: String) = updateConfig(mapOf("encrypted_entities" to JsonArray(secrets().filterNot { it["uuid"]?.jsonPrimitive?.contentOrNull == uuid })))

    private fun JsonObjectBuilder.putSecretReplacement(key: String, value: JsonObject, existing: JsonObject?, allowed: Boolean) {
        if (!allowed) { put(key, JsonNull); return }
        val replacement = (value[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val retained = existing?.get(key)
        put(key, if (replacement.isNotEmpty()) store.encryptLocalSecret(replacement) else retained ?: JsonNull)
    }

    private fun JsonObject.textValue(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()

    fun saveAiConfigurations(value: JsonArray) {
        validateAiConfigurations(value.map { it.jsonObject })?.let { throw IllegalArgumentException(it) }
        val names = mutableSetOf<String>()
        val secured = JsonArray(value.map { element ->
            var configuration = element.jsonObject
            val name = configuration["name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val provider = configuration["provider"]?.jsonPrimitive?.contentOrNull.orEmpty().takeIf { it in AI_PROVIDERS } ?: "openai"
            val model = configuration["model"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            require(name.isNotEmpty()) { "Every AI configuration needs a name." }
            require(names.add(name.lowercase())) { "AI configuration names must be unique." }
            require(model.isNotEmpty()) { "Choose a model for \"$name\"." }
            configuration = JsonObject(configuration + mapOf("name" to JsonPrimitive(name), "provider" to JsonPrimitive(provider), "model" to JsonPrimitive(model)))
            if (provider == "ollama") return@map JsonObject(configuration - "api_key")
            val apiKey = configuration["api_key"]
            require(apiKey != null && apiKey !is JsonNull && !(apiKey is JsonPrimitive && apiKey.content.isBlank())) { "Enter a provider API key for \"$name\"." }
            if (apiKey is JsonPrimitive && apiKey.content.isNotBlank()) {
                JsonObject(configuration + ("api_key" to store.encryptLocalSecret(apiKey.content)))
            } else configuration
        })
        updateConfig(mapOf("ai_configurations" to secured))
    }

    suspend fun loadAiModels(configuration: JsonObject, enteredApiKey: String): List<String> {
        val provider = configuration.textValue("provider").ifBlank { "openai" }
        require(provider != "ollama") { "Ollama is desktop-only on mobile." }
        return fetchAiModels(provider, enteredApiKey.ifBlank { materializeSecret(configuration["api_key"]) }, configuration.textValue("account_id"))
    }

    fun resolveAiApiKey(configuration: JsonObject): String {
        return materializeSecret(configuration["api_key"])
    }

    private fun materializeSecret(value: JsonElement?): String = when {
        value is JsonObject && value["__kaiterm_local_secret"]?.jsonPrimitive?.booleanOrNull == true -> store.decryptLocalSecret(value)
        value is JsonObject && value["__kaiterm_secret"]?.jsonPrimitive?.booleanOrNull == true -> store.passphrase?.let { SyncCrypto.decryptSecret(value, it.toCharArray()) }.orEmpty()
        value is JsonPrimitive -> value.contentOrNull.orEmpty()
        else -> ""
    }

    private fun save(document: JsonObject) {
        store.saveDocument(document)
    }


    private companion object {
        const val SSH_LOG_TAG = "KaiTerm-SSH"
    }
}

data class ConnectionResolution(
    val terminalParams: ConnectionParams? = null,
    val databaseParams: DatabaseParams? = null,
    val fileTransferParams: FileTransferParams? = null,
    val error: String? = null,
    val connectionUuid: String? = null,
    val warnings: List<String> = emptyList(),
    val warningConfiguration: List<String> = emptyList(),
    val trust: HostTrust = HostTrust(),
    val proxyTrust: HostTrust = HostTrust()
) {
    val params: ConnectionParams? get() = terminalParams
}
