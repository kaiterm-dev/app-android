package dev.kaiterm.kaiterm.ui

import androidx.compose.runtime.*
import dev.kaiterm.kaiterm.settings.SettingsViewModel
import kotlinx.serialization.json.*

@Composable
fun DatabaseSettingsScreen(viewModel: SettingsViewModel, onBackClick: () -> Unit) {
    var value by remember { mutableStateOf(buildJsonObject {
        put("database_tls_mode", viewModel.text("database_tls_mode", "verify"))
        put("database_tls_certificate", viewModel.config.value["database_tls_certificate"] ?: JsonNull)
        put("database_timeout", viewModel.number("database_timeout", 30).toIntOrNull() ?: 30)
    }) }
    AutoSaveEffect(viewModel, value)
    SettingsPanel("MySQL / MariaDB", onBackClick, viewModel) {
        item { DatabaseProtocolFields(value, viewModel.secrets()) { value = it } }
    }
}

@Composable
internal fun DatabaseProtocolFields(value: JsonObject, secrets: List<JsonObject>, update: (JsonObject) -> Unit) {
    fun text(key: String, fallback: String = "") = value[key]?.jsonPrimitive?.contentOrNull ?: fallback
    fun set(key: String, entry: JsonElement) = update(JsonObject(value + (key to entry)))
    DropdownSetting("TLS", text("database_tls_mode", "verify"), listOf(
        "disabled" to "Disabled", "trust" to "Enabled, trust everything", "verify" to "Enabled, verify certificate"
    )) { set("database_tls_mode", JsonPrimitive(it)) }
    if (text("database_tls_mode", "verify") == "verify") {
        val choices = listOf("" to "System trust store") + secrets.filter { it["type"]?.jsonPrimitive?.contentOrNull == "tls_certificate" }
            .map { it["uuid"]!!.jsonPrimitive.content to (it["label"]?.jsonPrimitive?.contentOrNull ?: "Certificate") }
        SearchableChoiceSetting("CA certificate", text("database_tls_certificate"), choices) { set("database_tls_certificate", if (it.isBlank()) JsonNull else JsonPrimitive(it)) }
    }
    TextSetting("Timeout", text("database_timeout", "30"), androidx.compose.ui.text.input.KeyboardType.Number) {
        set("database_timeout", JsonPrimitive(it.toIntOrNull() ?: 30))
    }
}
