package dev.kaiterm.kaiterm.ui

import android.util.Log
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TerminalSessionClient
import dev.kaiterm.shared.ssh.TerminalSession
import dev.kaiterm.shared.actions.ActionCommand
import dev.kaiterm.shared.actions.ActionRunner
import dev.kaiterm.shared.actions.RemoteActionRunResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class BridgeTerminalSession(
    sshSession: TerminalSession,
    private val client: TerminalSessionClient,
    private val onReconnect: () -> Unit,
    private val onDisconnected: () -> Unit,
    private val waitOnDisconnect: Boolean
) {
    var sshSession: TerminalSession = sshSession
        private set

    var onCloseRequested: (() -> Unit)? = null

    val emulator = TerminalEmulator(
        SshTerminalOutput(),
        80,
        24,
        0,
        0,
        2000,
        client
    )

    private var scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    @Volatile
    private var closed = false
    @Volatile
    private var waitingForReconnect = false
    @Volatile
    private var disconnectHandled = false
    val isWaitingForReconnect: Boolean
        get() = waitingForReconnect
    private val transcript = StringBuilder()
    private var transcriptTrimmed = 0L
    private var hiddenOutputStart = ""
    private var hiddenOutputEnd = ""
    private var hiddenOutputBuffer = ""
    private var hidingOutput = false
    private val deferredUserInput = ByteArrayOutputStream()
    // The same prompt-driven action engine the desktop runs: it watches the output for the shell prompt, sends each
    // command with an exit-status marker, answers password prompts, and hides the echo of hidden commands.
    private val actionRunner = ActionRunner(
        startupActions = emptyList(), passwords = emptyList(), usernames = emptyList(), keyPassphrases = emptyList(),
        write = { writeSystemCommand(it.toByteArray()) },
        runLocal = { _, onOutput -> onOutput("Local actions run on the desktop app."); 1 },
        schedule = { delayMillis, task -> scope.launch { delay(delayMillis); task() } },
        newId = { java.util.UUID.randomUUID().toString() }
    )
    private val actionMutex = Mutex()
    private val writeMutex = Mutex()
    private var actionOutput: StringBuilder? = null

    init { startReading() }

    fun replaceTransport(session: TerminalSession) {
        sshSession = session
        closed = false
        waitingForReconnect = false
        disconnectHandled = false
        actionRunner.clearHidden()
        scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        startReading()
    }

    private fun startReading() {
        Log.d("KaiTerm-SSH", "Created SSH terminal emulator bridge without local process")
        scope.launch {
            sshSession.output.collect { data ->
                if (!closed) {
                    val sanitized = actionRunner.filter(data)
                    appendTranscript(sanitized)
                    actionOutput?.append(sanitized.toString(Charsets.UTF_8))
                    val visible = visibleOutput(sanitized)
                    if (visible.isNotEmpty()) {
                        emulator.append(visible, visible.size)
                        client.onTextChanged(null)
                    }
                }
            }
        }
        scope.launch {
            sshSession.closed.collect {
                handleDisconnect()
                onDisconnected()
            }
        }
    }

    fun write(data: ByteArray) {
        if (closed || data.isEmpty()) return
        if (waitingForReconnect) {
            if (data.contentEquals(byteArrayOf(27))) {
                onCloseRequested?.invoke()
                return
            }
            if (data.contentEquals(byteArrayOf(13)) || data.contentEquals(byteArrayOf(10))) {
                waitingForReconnect = false
                onReconnect()
            }
            return
        }
        // While a hidden system command (e.g. AI environment discovery) is in flight, defer
        // rather than send this, otherwise a command the user types concurrently can have its
        // output land inside the hidden window and get silently discarded by visibleOutput().
        val deferring = synchronized(this) {
            if (hiddenOutputStart.isNotEmpty()) {
                deferredUserInput.write(data)
                true
            } else {
                false
            }
        }
        if (deferring) return
        dispatchWrite(data)
    }

    fun writeSystemCommand(data: ByteArray) {
        if (closed || data.isEmpty()) return
        dispatchWrite(data)
    }

    private fun dispatchWrite(data: ByteArray) {
        // Started in call order on the main dispatcher and serialized by the lock, so input reaches the channel in the order it was typed.
        scope.launch {
            writeMutex.withLock {
                runCatching {
                    withContext(Dispatchers.IO) { sshSession.write(data) }
                }.onFailure {
                    handleDisconnect()
                    Log.d("KaiTerm-SSH", "Ignoring write after SSH terminal channel closed", it)
                }
            }
        }
    }

    fun updateSize(columns: Int, rows: Int) {
        if (closed || columns <= 0 || rows <= 0) return
        emulator.resize(columns, rows, 0, 0)
        scope.launch(Dispatchers.IO) {
            runCatching {
                sshSession.resize(columns, rows)
            }.onFailure {
                closed = true
                Log.d("KaiTerm-SSH", "Ignoring resize after SSH terminal channel closed", it)
            }
        }
    }

    fun visibleText(): String = emulator.getSelectedText(0, 0, emulator.mRows - 1, emulator.mColumns).trim()
    /** A position in everything this session has output so far. It stays valid after older output is trimmed. */
    fun transcriptPosition(): Long = synchronized(transcript) { transcriptTrimmed + transcript.length }

    /** The output received since [position], or the part of it that is still kept. */
    fun transcriptSince(position: Long): String = synchronized(transcript) {
        transcript.substring((position - transcriptTrimmed).coerceIn(0L, transcript.length.toLong()).toInt())
    }

    fun appendLocalMessage(message: String) {
        val data = "\r\n$message\r\n".toByteArray()
        appendLocalOutput(data)
    }

    fun appendLocalOutput(data: ByteArray) {
        emulator.append(data, data.size)
        client.onTextChanged(null)
    }

    fun hideNextInputEcho(command: String, marker: String = "") {
        actionRunner.beginHidden(command, marker)
    }

    /**
     * Runs [commands] one after another in the shell, waiting for each to finish; stops at the first that fails.
     * The result carries the terminal output of the run and the failure, if any.
     */
    suspend fun runActions(name: String, commands: List<ActionCommand>, staggerMillis: Long): RemoteActionRunResult = actionMutex.withLock {
        suspendCancellableCoroutine { continuation ->
            val output = StringBuilder()
            actionOutput = output
            actionRunner.commandStaggerMillis = staggerMillis
            actionRunner.onActionsFinished = { code, reason ->
                actionOutput = null
                actionRunner.onActionsFinished = { _, _ -> }
                val failed = if (code != 0) actionRunner.failedCommand else ""
                continuation.resume(RemoteActionRunResult(code, output.toString(), failed, reason))
            }
            continuation.invokeOnCancellation {
                actionOutput = null
                actionRunner.onActionsFinished = { _, _ -> }
                actionRunner.abort()
            }
            actionRunner.enqueue(name, "remote", commands)
        }
    }

    @Synchronized
    fun hideOutputBetween(start: String, end: String) {
        hiddenOutputStart = start
        hiddenOutputEnd = end
        hiddenOutputBuffer = ""
        hidingOutput = false
    }

    @Synchronized
    fun stopHidingOutput() {
        clearHiding()
    }

    private fun clearHiding() {
        hiddenOutputStart = ""
        hiddenOutputEnd = ""
        hiddenOutputBuffer = ""
        hidingOutput = false
        if (deferredUserInput.size() > 0) {
            val flushed = deferredUserInput.toByteArray()
            deferredUserInput.reset()
            writeSystemCommand(flushed)
        }
    }

    suspend fun close() {
        if (closed) return
        closed = true
        scope.cancel()
        sshSession.close()
    }

    private fun showDisconnectMessage(status: String = "Connection closed") {
        if (waitingForReconnect || closed) return
        waitingForReconnect = true
        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        val message = buildString {
            append("\r\n")
            append("\u001B[33m-------------------------------------------\u001B[0m\r\n")
            append("\u001B[33m $status at $timestamp\u001B[0m\r\n")
            append("\u001B[33m Enter: restart        Esc: close terminal\u001B[0m\r\n")
            append("\u001B[33m-------------------------------------------\u001B[0m\r\n")
        }.toByteArray()
        emulator.append(message, message.size)
        client.onTextChanged(null)
    }

    @Synchronized
    private fun handleDisconnect() {
        if (disconnectHandled) return
        disconnectHandled = true
        if (waitOnDisconnect) showDisconnectMessage() else onCloseRequested?.invoke()
    }

    private fun appendTranscript(data: ByteArray) {
        synchronized(transcript) {
            transcript.append(data.toString(Charsets.UTF_8))
            if (transcript.length > 120_000) {
                val removed = transcript.length - 120_000
                transcript.delete(0, removed)
                transcriptTrimmed += removed
            }
        }
    }

    @Synchronized
    private fun visibleOutput(data: ByteArray): ByteArray {
        if (hiddenOutputStart.isEmpty()) return data
        hiddenOutputBuffer += data.toString(Charsets.UTF_8)
        val visible = StringBuilder()
        while (hiddenOutputBuffer.isNotEmpty()) {
            if (!hidingOutput) {
                val startIndex = hiddenOutputBuffer.indexOf(hiddenOutputStart)
                if (startIndex >= 0) {
                    visible.append(hiddenOutputBuffer.take(startIndex))
                    hiddenOutputBuffer = hiddenOutputBuffer.drop(startIndex + hiddenOutputStart.length)
                    hidingOutput = true
                } else {
                    val retained = hiddenOutputStart.length.coerceAtMost(hiddenOutputBuffer.length)
                    visible.append(hiddenOutputBuffer.dropLast(retained))
                    hiddenOutputBuffer = hiddenOutputBuffer.takeLast(retained)
                    break
                }
            } else {
                val endIndex = hiddenOutputBuffer.indexOf(hiddenOutputEnd)
                if (endIndex < 0) {
                    hiddenOutputBuffer = hiddenOutputBuffer.takeLast(hiddenOutputEnd.length)
                    break
                }
                val terminatorIndex = hiddenOutputBuffer.indexOf('\u0007', endIndex + hiddenOutputEnd.length)
                if (terminatorIndex < 0) break
                hiddenOutputBuffer = hiddenOutputBuffer.drop(terminatorIndex + 1)
                visible.append(hiddenOutputBuffer)
                hiddenOutputBuffer = ""
                clearHiding()
                break
            }
        }
        return visible.toString().toByteArray()
    }

    private inner class SshTerminalOutput : TerminalOutput() {
        override fun write(data: ByteArray, offset: Int, count: Int) {
            this@BridgeTerminalSession.write(data.copyOfRange(offset, offset + count))
        }

        override fun titleChanged(oldTitle: String?, newTitle: String?) {
            client.onTitleChanged(null)
        }

        override fun onCopyTextToClipboard(text: String?) {
            client.onCopyTextToClipboard(null, text)
        }

        override fun onPasteTextFromClipboard() {
            client.onPasteTextFromClipboard(null)
        }

        override fun onBell() {
            client.onBell(null)
        }

        override fun onColorsChanged() {
            client.onColorsChanged(null)
        }
    }
}
