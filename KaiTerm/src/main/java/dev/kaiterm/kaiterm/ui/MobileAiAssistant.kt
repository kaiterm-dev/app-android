package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.ai.limitTerminalSelection
import dev.kaiterm.shared.ai.AI_ENVIRONMENT_DISCOVERY_COMMAND
import dev.kaiterm.shared.ai.AI_MOBILE_PROVIDERS
import dev.kaiterm.shared.ai.AiChatSession
import dev.kaiterm.shared.ai.AiCommandProposal
import dev.kaiterm.shared.ai.AiMemoryProposal
import dev.kaiterm.shared.ai.AiMessage
import dev.kaiterm.shared.ai.AiTurnResult
import dev.kaiterm.shared.ai.HttpAiTransport
import dev.kaiterm.shared.ai.AiCommandCapture
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kaiterm.shared.ssh.ConnectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MobileAiAssistantPane(
    aiConfigurationUuid: String,
    connection: JsonObject?,
    configurations: List<JsonObject>,
    connectionState: ConnectionState,
    bridgeSession: BridgeTerminalSession?,
    resolveAiApiKey: (JsonObject) -> String,
    saveAiMemory: (String, String) -> Boolean,
    consumeTerminalSelection: () -> String,
    onShowTerminal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = remember(configurations, aiConfigurationUuid) {
        configurations.firstOrNull { it.aiText("uuid") == aiConfigurationUuid && it.aiText("provider", "openai") != "ollama" }
    }
    var session by remember(selected?.aiText("uuid"), connection?.aiText("uuid")) { mutableStateOf<AiChatSession?>(null) }
    val messages = remember(selected?.aiText("uuid"), connection?.aiText("uuid")) { mutableStateListOf<AiMessage>() }
    val commands = remember(selected?.aiText("uuid"), connection?.aiText("uuid")) { mutableStateListOf<AiCommandProposal>() }
    val memories = remember(selected?.aiText("uuid"), connection?.aiText("uuid")) { mutableStateListOf<AiMemoryProposal>() }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var thinking by remember { mutableStateOf(false) }
    var runningCommand by remember { mutableStateOf<AiCommandProposal?>(null) }
    var abortRequested by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val itemCount = messages.size + commands.size + memories.size + if (thinking) 1 else 0

    LaunchedEffect(selected, connection, connectionState, bridgeSession) {
        if (selected == null || connection == null || connectionState !is ConnectionState.Connected || bridgeSession == null || session != null) return@LaunchedEffect
        busy = true
        error = ""
        val discoveryMessage = AiMessage("system", "Discovering remote environment...")
        messages += discoveryMessage
        try {
            val discovery = withContext(Dispatchers.IO) {
                executeAiCommand(bridgeSession, AI_ENVIRONMENT_DISCOVERY_COMMAND, hideOutput = true)
            }
            session = AiChatSession(selected, resolveAiApiKey(selected), connection, discovery.output, discovery.ok, HttpAiTransport(), { java.util.UUID.randomUUID().toString() }, AI_MOBILE_PROVIDERS)
            messages[messages.indexOf(discoveryMessage)] = AiMessage("system", "Discovery complete.")
        } catch (throwable: Throwable) {
            messages[messages.indexOf(discoveryMessage)] = AiMessage("system", "Discovery did not complete.")
            error = throwable.message ?: "Could not discover the remote environment."
        } finally {
            busy = false
        }
    }

    LaunchedEffect(messages.lastOrNull(), commands.lastOrNull(), memories.lastOrNull(), thinking) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }

    fun appendResult(result: AiTurnResult) {
        if (result.text.isNotBlank()) messages += AiMessage("assistant", result.text)
        commands += result.commands
        memories += result.memories
    }

    fun currentSession(): AiChatSession? {
        if (connection == null) { error = "The AI connection is no longer available."; return null }
        if (selected == null) { error = "Create an OpenAI, Grok, or Gemini configuration in Settings > AI."; return null }
        if (connectionState !is ConnectionState.Connected || bridgeSession == null) {
            error = "Connect the terminal before using AI mode."
            return null
        }
        return session ?: run { error = "Wait for environment discovery to complete."; null }
    }

    fun withSession(block: suspend (AiChatSession) -> AiTurnResult) {
        val active = currentSession() ?: return
        busy = true
        thinking = true
        error = ""
        scope.launch {
            try {
                appendResult(withContext(Dispatchers.IO) { block(active) })
            } catch (throwable: Throwable) {
                error = throwable.message ?: "The AI request failed."
            } finally {
                thinking = false
                busy = false
            }
        }
    }

    fun runProposal(proposal: AiCommandProposal) {
        val terminal = bridgeSession ?: run { error = "Connect the terminal before running AI commands."; return }
        val active = currentSession() ?: return
        runningCommand = proposal
        abortRequested = false
        busy = true
        error = ""
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { executeAiCommand(terminal, proposal.command, allowLongRunning = true) }
                val aborted = abortRequested
                commands.remove(proposal)
                thinking = true
                try {
                    appendResult(withContext(Dispatchers.IO) { active.submitCommandResult(proposal, result.output, ok = result.ok && !aborted, aborted = aborted) })
                } finally {
                    thinking = false
                }
            } catch (throwable: Throwable) {
                error = throwable.message ?: "Could not run the proposed command."
            } finally {
                runningCommand = null
                busy = false
            }
        }
    }

    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text("AI assistant · ${selected?.aiText("name", "AI").orEmpty()}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(connection?.aiText("name", connection.aiText("host", "Current terminal")).orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                TextButton(onClick = onShowTerminal) { Text("Show terminal") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (selected == null) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("The selected mobile AI configuration is unavailable.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages) { message -> AiMessageBubble(message) }
                    if (thinking) item { AiThinkingRow(onStop = { session?.stop() }) }
                    items(commands) { proposal ->
                        AiCommandProposalCard(
                            proposal = proposal,
                            enabled = !busy && runningCommand == null && connectionState is ConnectionState.Connected && bridgeSession != null,
                            running = runningCommand == proposal,
                            onRun = { runProposal(proposal) },
                            onAbort = {
                                abortRequested = true
                                bridgeSession?.write(byteArrayOf(3))
                            },
                            abortRequested = abortRequested,
                            onSkip = {
                                commands.remove(proposal)
                                withSession { it.declineCommand(proposal) }
                            }
                        )
                    }
                    items(memories) { memory ->
                        AiMemoryProposalCard(
                            memory = memory,
                            enabled = !busy,
                            onSave = {
                                memories.remove(memory)
                                val saved = connection?.aiText("uuid")?.takeIf(String::isNotBlank)?.let { saveAiMemory(it, memory.text) } == true
                                session?.memoryResult(memory, saved)
                            },
                            onDismiss = {
                                memories.remove(memory)
                                session?.memoryResult(memory, false)
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Ask what to inspect or change") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 4,
                    enabled = !busy,
                    trailingIcon = {
                        IconButton(
                            enabled = input.isNotBlank() && !busy,
                            onClick = {
                                val message = input
                                messages += AiMessage("user", message)
                                input = ""
                                val selection = limitTerminalSelection(consumeTerminalSelection())
                                if (selection.text.isNotEmpty()) {
                                    messages += AiMessage("system", if (selection.truncated) {
                                        "Terminal selection included · last ${selection.includedLength} of ${selection.totalLength} characters"
                                    } else {
                                        "Terminal selection included · ${selection.includedLength} characters"
                                    })
                                }
                                withSession { it.chat(message, selection.text) }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, "Send")
                        }
                    }
                )
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun AiMessageBubble(message: AiMessage) {
    val color = when (message.role) {
        "user" -> MaterialTheme.colorScheme.primaryContainer
        "system" -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Surface(shape = MaterialTheme.shapes.medium, color = color, modifier = Modifier.fillMaxWidth()) {
        Text(message.text, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AiThinkingRow(onStop: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Text("Thinking…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TextButton(onClick = onStop) { Text("Stop") }
        }
    }
}

@Composable
private fun AiCommandProposalCard(proposal: AiCommandProposal, enabled: Boolean, running: Boolean, abortRequested: Boolean, onRun: () -> Unit, onAbort: () -> Unit, onSkip: () -> Unit) = AiProposalSurface {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(onClick = {}, label = { Text(proposal.risk.replace('_', ' ')) })
        Text("Command", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
    if (proposal.explanation.isNotBlank()) Text(proposal.explanation, style = MaterialTheme.typography.bodySmall)
    Text(proposal.command, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = enabled, onClick = onSkip) { Text("Skip") }
        if (running) TextButton(onClick = onAbort) { Text(if (abortRequested) "Send Ctrl+C again" else "Abort") }
        Button(enabled = enabled, onClick = onRun) { Icon(Icons.Rounded.PlayArrow, null); Text(if (running) "Running" else "Run", Modifier.padding(start = 6.dp)) }
    }
}

@Composable
private fun AiMemoryProposalCard(memory: AiMemoryProposal, enabled: Boolean, onSave: () -> Unit, onDismiss: () -> Unit) = AiProposalSurface {
    Text("Memory", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    Text(memory.text, style = MaterialTheme.typography.bodySmall)
    Text(memory.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(enabled = enabled, onClick = onDismiss) { Text("Dismiss") }
        Button(enabled = enabled, onClick = onSave) { Icon(Icons.Rounded.Save, null); Text("Save", Modifier.padding(start = 6.dp)) }
    }
}

@Composable
private fun AiProposalSurface(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

private data class AiCommandRunResult(val ok: Boolean, val output: String)

private suspend fun executeAiCommand(session: BridgeTerminalSession, command: String, hideOutput: Boolean = false, allowLongRunning: Boolean = false): AiCommandRunResult {
    val capture = AiCommandCapture(command, java.util.UUID.randomUUID().toString().replace("-", ""))
    val baseline = session.transcriptPosition()
    if (hideOutput) session.hideOutputBetween(capture.startMarker, capture.endPrefix)
    val input = "${capture.line}\r"
    session.hideNextInputEcho(input, capture.startMarker)
    session.writeSystemCommand(input.toByteArray())
    val deadline = System.currentTimeMillis() + 120_000
    while (!session.isWaitingForReconnect && (allowLongRunning || System.currentTimeMillis() < deadline)) {
        val outcome = capture.result(session.transcriptSince(baseline))
        if (outcome != null) {
            if (hideOutput) session.stopHidingOutput()
            return AiCommandRunResult(outcome.ok, outcome.output)
        }
        delay(150)
    }
    if (hideOutput) session.stopHidingOutput()
    return AiCommandRunResult(false, capture.partial(session.transcriptSince(baseline)).ifBlank { session.visibleText().takeLast(12000) })
}


private fun JsonObject.aiText(key: String, default: String = "") = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifBlank { null } ?: default
