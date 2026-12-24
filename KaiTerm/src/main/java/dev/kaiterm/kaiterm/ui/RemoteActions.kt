package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.settings.text
import dev.kaiterm.shared.database.DatabaseTerminalSession

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.kaiterm.shared.actions.RemoteActionRunResult
import dev.kaiterm.shared.actions.actionCommands
import dev.kaiterm.shared.actions.expandActionCommands
import dev.kaiterm.shared.actions.normalizeActionFolder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

internal suspend fun runRemoteAction(
    session: BridgeTerminalSession,
    action: JsonObject,
    variables: Map<String, String> = emptyMap(),
    resolveSecretPlaceholder: (field: String, slug: String) -> String = { _, _ -> "" },
    commandStaggerMs: Long = 0
): RemoteActionRunResult = runRemoteActionForResult(session, action, variables, resolveSecretPlaceholder, commandStaggerMs)

/**
 * Runs a saved action on [session]: SQL actions through the database, shell actions through the shared action engine
 * (the same one the desktop app uses), which waits for the prompt, checks each command's exit status, and stops at the
 * first failure.
 */
internal suspend fun runRemoteActionForResult(
    session: BridgeTerminalSession,
    action: JsonObject,
    variables: Map<String, String> = emptyMap(),
    resolveSecretPlaceholder: (field: String, slug: String) -> String = { _, _ -> "" },
    commandStaggerMs: Long = 0
): RemoteActionRunResult {
    val database = session.sshSession as? DatabaseTerminalSession
    val sqlAction = action["action_kind"]?.jsonPrimitive?.contentOrNull == "sql"
    if (sqlAction != (database != null)) return RemoteActionRunResult(1, "", "", "This action is not supported by this terminal.")
    if (database != null) {
        for (command in action.actionCommands()) {
            if (command.command.isNotBlank() && !database.execute(command.command)) return RemoteActionRunResult(1, "", "", "SQL action failed.")
        }
        return RemoteActionRunResult(0, "")
    }
    val commands = runCatching { expandActionCommands(action.actionCommands().filter { it.command.isNotBlank() }, variables, resolveSecretPlaceholder) }
        .getOrElse { return RemoteActionRunResult(1, "", "", it.message ?: "This action could not be prepared.") }
    if (commands.isEmpty()) return RemoteActionRunResult(0, "")
    return session.runActions(action.text("name").ifBlank { "Action" }, commands, commandStaggerMs)
}

@Composable
internal fun RemoteActionsDialog(
    actions: List<JsonObject>,
    onDismiss: () -> Unit,
    onSelect: (JsonObject) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remote actions") },
        text = {
            if (actions.isEmpty()) {
                Text("No remote actions are configured for this connection.")
            } else {
                Column {
                    actions.groupBy { normalizeActionFolder(it.text("folder")) }
                        .toSortedMap(compareBy<String> { it.isNotEmpty() }.thenBy(String::lowercase))
                        .forEach { (folder, folderActions) ->
                            Text(folder.ifEmpty { "Root" }, style = MaterialTheme.typography.titleSmall)
                            folderActions.forEach { action ->
                                TextButton(onClick = { onSelect(action) }, modifier = Modifier.fillMaxWidth()) {
                                    Text(action.text("name"), modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

