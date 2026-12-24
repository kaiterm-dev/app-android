package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.actions.StartupActionPlan
import dev.kaiterm.kaiterm.settings.ConnectionResolution
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest

internal fun startupActionChecksum(plan: StartupActionPlan): String = configurationChecksum(
    JsonObject(
        mapOf(
            "remote_actions" to JsonArray(plan.remoteActions),
            "skipped_local_count" to JsonPrimitive(plan.skippedLocalCount)
        )
    )
)

internal fun unsupportedOptionsChecksum(resolution: ConnectionResolution): String = configurationChecksum(
    JsonArray(resolution.warningConfiguration.map(::JsonPrimitive))
)

private fun configurationChecksum(value: JsonElement): String {
    val canonical = value.canonicalJson()
    return MessageDigest.getInstance("SHA-256")
        .digest(canonical.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
}

private fun JsonElement.canonicalJson(): String = when (this) {
    is JsonObject -> entries.sortedBy(Map.Entry<String, JsonElement>::key)
        .joinToString(prefix = "{", postfix = "}") { (key, value) ->
            "${JsonPrimitive(key)}:${value.canonicalJson()}"
        }
    is JsonArray -> joinToString(prefix = "[", postfix = "]") { it.canonicalJson() }
    JsonNull -> "null"
    is JsonPrimitive -> toString()
}
