package dev.kaiterm.kaiterm.ui

import android.content.ClipboardManager
import android.util.Log
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalViewClient
import dev.kaiterm.shared.ssh.*
import kotlinx.coroutines.flow.StateFlow

interface TerminalController {
    val connectionState: StateFlow<ConnectionState>
    val bridgeSession: StateFlow<BridgeTerminalSession?>
    val hostKeyFingerprint: StateFlow<String?>
    val sessionClient: KaiTermSessionClient
    val hasPersistentSession: Boolean get() = false
    val runStartupActions: Boolean get() = true
    fun trustHostKey(trust: Boolean)
    fun claimStartupActions(session: BridgeTerminalSession): Boolean = true
}

internal fun ClipboardManager?.clipboardText(): String? =
    this?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.takeIf(String::isNotEmpty)

abstract class LoggingTerminalSessionClient : TerminalSessionClient {
    override fun logError(tag: String?, message: String?) { Log.e(tag, message ?: "") }
    override fun logWarn(tag: String?, message: String?) { Log.w(tag, message ?: "") }
    override fun logInfo(tag: String?, message: String?) { Log.i(tag, message ?: "") }
    override fun logDebug(tag: String?, message: String?) { Log.d(tag, message ?: "") }
    override fun logVerbose(tag: String?, message: String?) { Log.v(tag, message ?: "") }
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) { Log.e(tag, message, e) }
    override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag, "Stack trace", e) }
}

abstract class LoggingTerminalViewClient : TerminalViewClient {
    override fun logError(tag: String, message: String) { Log.e(tag, message) }
    override fun logWarn(tag: String, message: String) { Log.w(tag, message) }
    override fun logInfo(tag: String, message: String) { Log.i(tag, message) }
    override fun logDebug(tag: String, message: String) { Log.d(tag, message) }
    override fun logVerbose(tag: String, message: String) { Log.v(tag, message) }
    override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) { Log.e(tag, message, e) }
    override fun logStackTrace(tag: String, e: Exception) { Log.e(tag, "Stack trace", e) }
}

class KaiTermSessionClient : LoggingTerminalSessionClient() {
    var onTextChangedListener: (() -> Unit)? = null
    var onCopyText: ((String) -> Unit)? = null
    var onPasteRequested: (() -> Unit)? = null

    override fun onTextChanged(session: TerminalSession?) { onTextChangedListener?.invoke() }
    override fun onTitleChanged(session: TerminalSession?) {}
    override fun onSessionFinished(session: TerminalSession?) {}
    override fun onCopyTextToClipboard(session: TerminalSession?, text: String?) {
        text?.takeIf(String::isNotEmpty)?.let { onCopyText?.invoke(it) }
    }
    override fun onPasteTextFromClipboard(session: TerminalSession?) { onPasteRequested?.invoke() }
    override fun onBell(session: TerminalSession?) {}
    override fun onColorsChanged(session: TerminalSession?) {}
    override fun onTerminalCursorStateChange(state: Boolean) {}
    fun setTerminalShellPid(session: TerminalSession?, pid: Int) {}
    override fun getTerminalCursorStyle(): Int = 0
}
