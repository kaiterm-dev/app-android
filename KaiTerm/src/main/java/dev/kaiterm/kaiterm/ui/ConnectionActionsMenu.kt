package dev.kaiterm.kaiterm.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
internal fun ConnectionActionsMenu(
    expanded: Boolean,
    aiEnabled: Boolean,
    aiConfigurations: List<JsonObject>,
    onDismiss: () -> Unit,
    onOpenWithAi: (String) -> Unit,
    onEdit: () -> Unit,
    onClone: () -> Unit,
    onDelete: () -> Unit
) {
    var aiPickerOpen by remember { mutableStateOf(false) }
    val mobileAiConfigurations = remember(aiConfigurations) {
        aiConfigurations.filter { it.camText("provider", "openai") != "ollama" }
    }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Open with AI") },
            onClick = {
                onDismiss()
                aiPickerOpen = true
            },
            enabled = aiEnabled && mobileAiConfigurations.isNotEmpty(),
            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) }
        )
        DropdownMenuItem(
            text = { Text("Edit") },
            onClick = { onDismiss(); onEdit() },
            leadingIcon = { Icon(Icons.Rounded.Edit, null) }
        )
        DropdownMenuItem(
            text = { Text("Clone") },
            onClick = { onDismiss(); onClone() },
            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }
        )
        DropdownMenuItem(
            text = { Text("Delete") },
            onClick = { onDismiss(); onDelete() },
            leadingIcon = { Icon(Icons.Rounded.Delete, null) }
        )
    }
    if (aiPickerOpen) {
        AlertDialog(
            onDismissRequest = { aiPickerOpen = false },
            title = { Text("Open with AI") },
            text = {
                androidx.compose.foundation.layout.Column {
                    mobileAiConfigurations.forEach { configuration ->
                        TextButton(
                            onClick = {
                                aiPickerOpen = false
                                onOpenWithAi(configuration.camText("uuid"))
                            }
                        ) {
                            Text("${configuration.camText("name", "AI")} · ${connectionMenuProviderLabel(configuration.camText("provider", "openai"))}")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { aiPickerOpen = false }) { Text("Cancel") } }
        )
    }
}

private fun JsonObject.camText(key: String, default: String = "") = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifBlank { null } ?: default
private fun connectionMenuProviderLabel(provider: String) = mapOf("openai" to "OpenAI", "xai" to "Grok (xAI)", "gemini" to "Gemini", "nvidia" to "NVIDIA", "groq" to "Groq", "cloudflare" to "Cloudflare Workers AI")[provider] ?: "OpenAI"
