package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.database.DatabaseTerminalSession

import android.content.Context
import android.content.res.Configuration
import android.content.ClipData
import android.text.InputType
import android.view.KeyEvent
import android.view.ActionMode
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.view.TerminalView
import dev.kaiterm.shared.actions.StartupActionPlan
import dev.kaiterm.shared.ssh.ConnectionState
import dev.kaiterm.shared.ssh.SshError
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    viewModel: TerminalController,
    onBackgroundClick: () -> Unit,
    onCloseConnectionClick: () -> Unit,
    modifier: Modifier = Modifier,
    remoteActions: List<JsonObject> = emptyList(),
    startupActionPlan: StartupActionPlan = StartupActionPlan(emptyList(), 0),
    startupActionBehavior: String = "ask",
    startupActionChecksum: String = "",
    rememberedStartupActionChecksum: String = "",
    onRememberStartupActions: (String) -> Unit = {},
    inputWriter: ((ByteArray) -> Unit)? = null,
    scrollOnUserInput: Boolean = true,
    showConnectionFailureDialog: Boolean = true,
    onRunRemoteAction: ((JsonObject) -> Unit)? = null,
    closeWithoutPrompt: Boolean = false,
    alwaysPromptOnClose: Boolean = false,
    commandVariables: Map<String, String> = emptyMap(),
    resolveSecretPlaceholder: (field: String, slug: String) -> String = { _, _ -> "" },
    commandStaggerMs: Long = 0,
    connection: JsonObject? = null,
    aiConfigurations: List<JsonObject> = emptyList(),
    aiConfigurationUuid: String? = null,
    resolveAiApiKey: (JsonObject) -> String = { "" },
    saveAiMemory: (String, String) -> Boolean = { _, _ -> false }
) {
    val context = LocalContext.current
    val connectionState by viewModel.connectionState.collectAsState()
    val bridgeSession by viewModel.bridgeSession.collectAsState()
    val hostKeyFingerprint by viewModel.hostKeyFingerprint.collectAsState()
    DatabaseFilePickers(bridgeSession?.sshSession as? DatabaseTerminalSession)
    val scope = rememberCoroutineScope()
    var showActionsPicker by remember { mutableStateOf(false) }
    var showClosePrompt by remember { mutableStateOf(false) }
    var runningAction by remember { mutableStateOf(false) }
    var startupPromptSession by remember { mutableStateOf<BridgeTerminalSession?>(null) }
    val showAiAssistant = aiConfigurationUuid?.isNotBlank() == true
    var showTerminal by remember(showAiAssistant) { mutableStateOf(!showAiAssistant) }

    var termView by remember { mutableStateOf<TerminalView?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var ctrlActive by remember { mutableStateOf(false) }
    var altActive by remember { mutableStateOf(false) }
    val inputPreferences = remember { context.getSharedPreferences("kaiterm_terminal_input", Context.MODE_PRIVATE) }
    var predictiveInput by remember { mutableStateOf(inputPreferences.getBoolean("predictive_input", true)) }

    DisposableEffect(bridgeSession, onCloseConnectionClick) {
        bridgeSession?.onCloseRequested = onCloseConnectionClick
        onDispose { bridgeSession?.onCloseRequested = null }
    }

    fun consumeModifiers() {
        ctrlActive = false
        altActive = false
    }

    fun writeUserInput(data: ByteArray) {
        if (scrollOnUserInput) termView?.setTopRow(0)
        inputWriter?.invoke(data) ?: bridgeSession?.write(data)
    }

    fun runStartupActions(session: BridgeTerminalSession) {
        if (startupActionPlan.remoteActions.isEmpty()) return
        runningAction = true
        scope.launch {
            try {
                startupActionPlan.remoteActions.forEachIndexed { index, action ->
                    val result = runRemoteAction(session, action, commandVariables, resolveSecretPlaceholder, commandStaggerMs)
                    if (result.exitCode != 0) {
                        val name = action["name"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "Action ${index + 1}" }
                        val command = result.failedCommand.takeIf(String::isNotBlank)?.let { "\nCommand: $it" }.orEmpty()
                        val reason = result.error.ifBlank { "Remote command exited with code ${result.exitCode}." }
                        session.appendLocalMessage("Startup action ${index + 1} \"$name\" failed: $reason$command")
                        return@launch
                    }
                }
            } finally {
                runningAction = false
            }
        }
    }

    // Update the Termux view with the SSH-backed emulator. Calling attachSession()
    // would create a local Android subprocess, so keep mTermSession null.
    LaunchedEffect(termView, bridgeSession) {
        val view = termView ?: return@LaunchedEffect

        viewModel.sessionClient.onTextChangedListener = {
            view.invalidate()
        }
        view.mTermSession = null
        view.mEmulator = bridgeSession?.emulator
        view.updateSshTerminalSize(bridgeSession)
        view.invalidate()
    }

    fun pasteFromClipboard() {
        val text = context.getSystemService(android.content.ClipboardManager::class.java).clipboardText() ?: return
        // The emulator applies bracketed paste mode; cluster input is broadcast as plain text.
        if (inputWriter != null) writeUserInput(text.replace("\n", "\r").toByteArray()) else bridgeSession?.emulator?.paste(text)
    }

    DisposableEffect(viewModel) {
        viewModel.sessionClient.onCopyText = { text ->
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Terminal", text))
        }
        onDispose {
            viewModel.sessionClient.onTextChangedListener = null
            viewModel.sessionClient.onCopyText = null
            viewModel.sessionClient.onPasteRequested = null
        }
    }

    SideEffect { viewModel.sessionClient.onPasteRequested = ::pasteFromClipboard }

    BackHandler(enabled = selecting) { termView?.stopTextSelectionMode() }

    LaunchedEffect(bridgeSession, connectionState, startupActionPlan) {
        val session = bridgeSession ?: return@LaunchedEffect
        if (!viewModel.runStartupActions || connectionState !is ConnectionState.Connected || startupActionPlan.remoteActions.isEmpty()) return@LaunchedEffect
        if (startupActionBehavior == "never") return@LaunchedEffect
        if (!viewModel.claimStartupActions(session)) return@LaunchedEffect
        when {
            startupActionBehavior == "run_remote" -> runStartupActions(session)
            startupActionBehavior == "ask" && startupActionChecksum == rememberedStartupActionChecksum -> runStartupActions(session)
            startupActionBehavior == "ask" -> startupPromptSession = session
            else -> runStartupActions(session)
        }
    }

    Scaffold(
        modifier = modifier.imePadding(),
        bottomBar = {
            if (!showAiAssistant || showTerminal) TerminalAccessoryRow(
                predictiveInput = predictiveInput,
                onPredictiveInputClick = {
                    predictiveInput = !predictiveInput
                    inputPreferences.edit().putBoolean("predictive_input", predictiveInput).apply()
                },
                ctrlActive = ctrlActive,
                altActive = altActive,
                onCtrlClick = { ctrlActive = !ctrlActive },
                onAltClick = { altActive = !altActive },
                onKeyClick = { key ->
                    when (key) {
                        "ESC" -> writeUserInput(byteArrayOf(27))
                        "TAB" -> writeUserInput(byteArrayOf(9))
                        "UP" -> writeUserInput("\u001B[A".toByteArray())
                        "DOWN" -> writeUserInput("\u001B[B".toByteArray())
                        "LEFT" -> writeUserInput("\u001B[D".toByteArray())
                        "RIGHT" -> writeUserInput("\u001B[C".toByteArray())
                        "HOME" -> writeUserInput("\u001B[H".toByteArray())
                        "END" -> writeUserInput("\u001B[F".toByteArray())
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color.Black)
        ) {
                Box(
                    modifier = Modifier
                        .then(if (!showAiAssistant || showTerminal) Modifier.fillMaxSize() else Modifier.size(0.dp))
                        .background(Color.Black)
                ) {
                AndroidView(
                    factory = { ctx ->
                        KaiTermSshTerminalContainer(ctx).apply {
                            onCopy = { text -> viewModel.sessionClient.onCopyTextToClipboard(null, text) }
                            onPaste = ::pasteFromClipboard
                            imeWriter = ::writeUserInput
                            controlDown = { ctrlActive }
                            altDown = { altActive }
                            onModifiersConsumed = ::consumeModifiers
                            this.predictiveInput = predictiveInput
                            terminalView.apply {
                                setTerminalViewClient(KaiTermTerminalViewClient(this, { bridgeSession }, inputWriter, { scrollOnUserInput }, { ctrlActive }, { altActive }, ::consumeModifiers, ::pasteFromClipboard) { selecting = it })
                                setTextSize(16)
                                isFocusableInTouchMode = true
                                setOnClickListener { focusInput() }
                                addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                                    updateSshTerminalSize(bridgeSession)
                                }
                                termView = this
                                mTermSession = null
                                mEmulator = bridgeSession?.emulator
                                updateSshTerminalSize(bridgeSession)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    update = { container ->
                        val view = container.terminalView
                        termView = view
                        container.imeWriter = ::writeUserInput
                        container.controlDown = { ctrlActive }
                        container.altDown = { altActive }
                        container.onModifiersConsumed = ::consumeModifiers
                        container.predictiveInput = predictiveInput
                        view.setTerminalViewClient(KaiTermTerminalViewClient(view, { bridgeSession }, inputWriter, { scrollOnUserInput }, { ctrlActive }, { altActive }, ::consumeModifiers, ::pasteFromClipboard) { selecting = it })
                        view.mTermSession = null
                        view.mEmulator = bridgeSession?.emulator
                        view.updateSshTerminalSize(bridgeSession)
                        view.invalidate()
                    }
                )

                FloatingRuntimeToolbar {
                    if (showAiAssistant) {
                        ToolbarIconButton(
                            contentDescription = "Show AI chat",
                            onClick = { showTerminal = false }
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                        }
                    }
                    if (remoteActions.isNotEmpty()) {
                        ToolbarIconButton(
                            contentDescription = "Remote actions",
                            onClick = { showActionsPicker = true },
                            enabled = connectionState is ConnectionState.Connected && !runningAction
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null)
                        }
                    }
                    ToolbarIconButton(
                        contentDescription = "Close terminal",
                        onClick = {
                            if (closeWithoutPrompt) {
                                onCloseConnectionClick()
                            } else if (alwaysPromptOnClose || !viewModel.hasPersistentSession && bridgeSession?.isWaitingForReconnect != true) {
                                showClosePrompt = true
                            } else {
                                onCloseConnectionClick()
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null)
                    }
                }

                if (showActionsPicker) {
                    RemoteActionsDialog(
                        actions = remoteActions,
                        onDismiss = { showActionsPicker = false },
                        onSelect = { action ->
                            showActionsPicker = false
                            if (onRunRemoteAction != null) {
                                onRunRemoteAction(action)
                            } else {
                                val session = bridgeSession
                                if (session != null) {
                                runningAction = true
                                scope.launch {
                                    try {
                                        val result = runRemoteAction(session, action, commandVariables, resolveSecretPlaceholder, commandStaggerMs)
                                        if (result.exitCode != 0) {
                                            val command = result.failedCommand.takeIf(String::isNotBlank)?.let { "\nCommand: $it" }.orEmpty()
                                            session.appendLocalMessage("Action \"${action["name"]?.jsonPrimitive?.contentOrNull.orEmpty()}\" failed: ${result.error}$command")
                                        }
                                    } finally {
                                        runningAction = false
                                    }
                                }
                            }
                            }
                        }
                    )
                }

                if (showClosePrompt) {
                    AlertDialog(
                        onDismissRequest = { showClosePrompt = false },
                        title = { Text(if (alwaysPromptOnClose) "Leave cluster?" else "Leave terminal?") },
                        text = { Text(if (alwaysPromptOnClose) "Keep every cluster connection running in the background, or close the full cluster now." else "Keep this connection running in the background, or close it now.") },
                        confirmButton = {
                            Column(horizontalAlignment = Alignment.End) {
                                TextButton(onClick = {
                                    showClosePrompt = false
                                    onBackgroundClick()
                                }) { Text("Background") }
                                Row {
                                    TextButton(onClick = { showClosePrompt = false }) { Text("Cancel") }
                                    TextButton(onClick = {
                                        showClosePrompt = false
                                        onCloseConnectionClick()
                                    }) { Text(if (alwaysPromptOnClose) "Close cluster" else "Close connection") }
                                }
                            }
                        },
                        dismissButton = {}
                    )
                }

                startupPromptSession?.let { session ->
                    AlertDialog(
                        onDismissRequest = { startupPromptSession = null },
                        title = { Text("Run startup actions?") },
                        text = {
                            Text(
                                buildString {
                                    append("${startupActionPlan.remoteActions.size} remote startup action${if (startupActionPlan.remoteActions.size == 1) "" else "s"} can run on mobile.")
                                    if (startupActionPlan.skippedLocalCount > 0) {
                                        append(" ${startupActionPlan.skippedLocalCount} desktop-only local action${if (startupActionPlan.skippedLocalCount == 1) "" else "s"} will be skipped.")
                                    }
                                }
                            )
                        },
                        confirmButton = {
                            Column(horizontalAlignment = Alignment.End) {
                                TextButton(onClick = {
                                    startupPromptSession = null
                                    onRememberStartupActions(startupActionChecksum)
                                    runStartupActions(session)
                                }) {
                                    Text("Run and remember")
                                }
                                TextButton(onClick = {
                                    startupPromptSession = null
                                    runStartupActions(session)
                                }) {
                                    Text("Run")
                                }
                            }
                        },
                        dismissButton = { TextButton(onClick = { startupPromptSession = null }) { Text("Skip") } }
                    )
                }

                if (connectionState is ConnectionState.Connecting) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                if (showConnectionFailureDialog && connectionState is ConnectionState.Failed) {
                    val error = (connectionState as ConnectionState.Failed).error
                    AlertDialog(
                        onDismissRequest = onBackgroundClick,
                        title = { Text("Connection Failed") },
                        text = { Text(getErrorMessage(error)) },
                        confirmButton = {
                            TextButton(onClick = onBackgroundClick) {
                                Text("OK")
                            }
                        }
                    )
                }

                hostKeyFingerprint?.let { fingerprint ->
                    AlertDialog(
                        onDismissRequest = { viewModel.trustHostKey(false) },
                        title = { Text("Verify Host Key") },
                        text = { Text("The host key fingerprint is:\n$fingerprint\n\nDo you trust this host?") },
                        confirmButton = {
                            Button(onClick = { viewModel.trustHostKey(true) }) {
                                Text("Trust")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { viewModel.trustHostKey(false) }) {
                                Text("Cancel")
                            }
                        }
                    )
                }

            }

                if (showAiAssistant) {
                    MobileAiAssistantPane(
                        aiConfigurationUuid = aiConfigurationUuid.orEmpty(),
                        connection = connection,
                        configurations = aiConfigurations,
                        connectionState = connectionState,
                        bridgeSession = bridgeSession,
                        resolveAiApiKey = resolveAiApiKey,
                        saveAiMemory = saveAiMemory,
                        consumeTerminalSelection = {
                            val view = termView
                            if (view?.isSelectingText == true) {
                                view.getSelectedText().orEmpty().also { view.stopTextSelectionMode() }
                            } else {
                                ""
                            }
                        },
                        onShowTerminal = { showTerminal = true },
                        modifier = Modifier
                            .then(if (showTerminal) Modifier.size(0.dp) else Modifier.fillMaxSize())
                    )
                }
        }
    }
}

private class KaiTermSshTerminalContainer(context: Context) : FrameLayout(context) {
    val terminalView = TerminalView(context, null)
    private val inputView = KaiTermSshInputView(context, terminalView)

    var onCopy: (String) -> Unit = {}
    var onPaste: () -> Unit = {}

    // Termux's selection menu calls mTermSession.onCopyTextToClipboard/onPasteTextFromClipboard,
    // and mTermSession is null for SSH, so Copy and Paste are handled here instead.
    override fun startActionModeForChild(originalView: View, callback: ActionMode.Callback, type: Int): ActionMode? =
        super.startActionModeForChild(originalView, object : ActionMode.Callback by callback {
            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                when (item.itemId) {
                    ACTION_COPY -> terminalView.getSelectedText()?.let(onCopy)
                    ACTION_PASTE -> onPaste()
                    else -> return callback.onActionItemClicked(mode, item)
                }
                terminalView.stopTextSelectionMode()
                // Selecting moved focus to the terminal view; typing goes through the input view.
                inputView.requestFocus()
                return true
            }
        }, type)

    var imeWriter: (ByteArray) -> Unit
        get() = inputView.imeWriter
        set(value) { inputView.imeWriter = value }
    var controlDown: () -> Boolean
        get() = inputView.controlDown
        set(value) { inputView.controlDown = value }
    var altDown: () -> Boolean
        get() = inputView.altDown
        set(value) { inputView.altDown = value }
    var onModifiersConsumed: () -> Unit
        get() = inputView.onModifiersConsumed
        set(value) { inputView.onModifiersConsumed = value }
    var predictiveInput: Boolean
        get() = inputView.predictiveInput
        set(value) {
            if (inputView.predictiveInput == value) return
            inputView.predictiveInput = value
            context.getSystemService(InputMethodManager::class.java).restartInput(inputView)
        }

    init {
        addView(terminalView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(inputView, LayoutParams(1, 1))
    }

    private companion object {
        // Item ids used by Termux's TextSelectionCursorController menu.
        const val ACTION_COPY = 1
        const val ACTION_PASTE = 2
    }

    fun focusInput() {
        inputView.requestFocus()
        if (!context.hasHardwareKeyboard()) {
            context.getSystemService(InputMethodManager::class.java)
                .showSoftInput(inputView, 0)
        }
    }
}

internal fun Context.hasHardwareKeyboard(): Boolean =
    resources.configuration.keyboard != Configuration.KEYBOARD_NOKEYS

private class KaiTermSshInputView(
    context: Context,
    private val terminalView: TerminalView
) : View(context) {
    var imeWriter: (ByteArray) -> Unit = {}
    var controlDown: () -> Boolean = { false }
    var altDown: () -> Boolean = { false }
    var onModifiersConsumed: () -> Unit = {}
    var predictiveInput = true

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        // Keyboards such as Gboard ignore NO_SUGGESTIONS alone; the password variation also disables swipe typing.
        outAttrs.inputType = if (predictiveInput) {
            InputType.TYPE_CLASS_TEXT
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI

        var lastCommittedCharacter: Char? = null
        var hasComposingText = false
        return object : BaseInputConnection(this, true) {
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                hasComposingText = !text.isNullOrEmpty()
                return super.setComposingText(text, newCursorPosition)
            }

            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                super.commitText(text, newCursorPosition)
                flushCommittedText(text)
                hasComposingText = false
                return true
            }

            override fun finishComposingText(): Boolean {
                if (hasComposingText) flushCommittedText(editable?.toString())
                super.finishComposingText()
                hasComposingText = false
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                val editable = editable
                val cursor = editable?.let { android.text.Selection.getSelectionStart(it) } ?: 0
                val locallyDeletable = cursor.coerceAtLeast(0)
                repeat((beforeLength - locallyDeletable).coerceAtLeast(0)) { imeWriter(byteArrayOf(127)) }
                return super.deleteSurroundingText(beforeLength, afterLength)
            }

            override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
                val editable = editable
                val cursor = editable?.let { android.text.Selection.getSelectionStart(it) } ?: 0
                val localText = editable?.subSequence(0, cursor.coerceIn(0, editable.length)) ?: ""
                val locallyDeletable = Character.codePointCount(localText, 0, localText.length)
                repeat((beforeLength - locallyDeletable).coerceAtLeast(0)) { imeWriter(byteArrayOf(127)) }
                return super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
            }

            private fun flushCommittedText(committedText: CharSequence?) {
                var text = committedText?.toString()?.replace("\n", "\r") ?: return
                if (text.isEmpty()) return
                // A single typed space is kept; only a multi-character commit is a suggestion's trailing space.
                if (lastCommittedCharacter == '/' && text.length > 1 && text.endsWith(' ')) text = text.dropLast(1)
                if (text.isEmpty()) {
                    editable?.clear()
                    return
                }
                val codePoint = text.codePointAt(0)
                val firstLength = Character.charCount(codePoint)
                imeWriter(terminalCodePointBytes(codePoint, controlDown(), altDown()))
                if (text.length > firstLength) imeWriter(text.substring(firstLength).toByteArray(Charsets.UTF_8))
                onModifiersConsumed()
                editable?.clear()
                lastCommittedCharacter = text.last()
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        terminalView.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        terminalView.onKeyUp(keyCode, event)
}

private fun TerminalView.updateSshTerminalSize(bridgeSession: BridgeTerminalSession?) {
    val bridge = bridgeSession ?: return
    val renderer = mRenderer ?: return
    val columns = (width / renderer.getFontWidth()).toInt().coerceAtLeast(4)
    val rows = (height / renderer.getFontLineSpacing()).coerceAtLeast(4)
    bridge.updateSize(columns, rows)
    mEmulator = bridge.emulator
}

@Composable
fun TerminalAccessoryRow(
    predictiveInput: Boolean? = null,
    onPredictiveInputClick: () -> Unit = {},
    ctrlActive: Boolean = false,
    altActive: Boolean = false,
    onCtrlClick: () -> Unit = {},
    onAltClick: () -> Unit = {},
    onKeyClick: (String) -> Unit
) {
    Surface(
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val keys = listOf(
                TerminalAccessoryKey("ESC", "Esc"),
                TerminalAccessoryKey("TAB", "Tab"),
                TerminalAccessoryKey("HOME", "Home", wide = true),
                TerminalAccessoryKey("END", "End")
            )

            if (predictiveInput != null) TerminalModifierKeyButton("Swipe", predictiveInput, onPredictiveInputClick)
            TerminalModifierKeyButton("Ctrl", ctrlActive, onCtrlClick)
            TerminalModifierKeyButton("Alt", altActive, onAltClick)
            keys.take(2).forEach { key ->
                TerminalAccessoryKeyButton(key = key, onClick = { onKeyClick(key.id) })
            }
            TerminalArrowKeyGroup(onKeyClick)
            keys.drop(2).forEach { key ->
                TerminalAccessoryKeyButton(key = key, onClick = { onKeyClick(key.id) })
            }
        }
    }
}

@Composable
private fun TerminalModifierKeyButton(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.height(32.dp).widthIn(min = 46.dp).clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun TerminalArrowKeyGroup(onKeyClick: (String) -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row {
            listOf(
                "UP" to Icons.Rounded.KeyboardArrowUp,
                "DOWN" to Icons.Rounded.KeyboardArrowDown,
                "LEFT" to Icons.Rounded.KeyboardArrowLeft,
                "RIGHT" to Icons.Rounded.KeyboardArrowRight
            ).forEach { (id, icon) ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(width = 38.dp, height = 32.dp).clickable { onKeyClick(id) }
                ) {
                    Icon(icon, contentDescription = id.lowercase().replaceFirstChar(Char::uppercase), modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

private data class TerminalAccessoryKey(
    val id: String,
    val label: String,
    val wide: Boolean = false
)

@Composable
private fun TerminalAccessoryKeyButton(key: TerminalAccessoryKey, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .height(32.dp)
            .widthIn(min = if (key.wide) 48.dp else 38.dp)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(key.label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private class KaiTermTerminalViewClient(
    private val view: TerminalView,
    private val bridgeSession: () -> BridgeTerminalSession?,
    private val inputWriter: ((ByteArray) -> Unit)?,
    private val scrollOnUserInput: () -> Boolean,
    private val controlDown: () -> Boolean,
    private val altDown: () -> Boolean,
    private val onModifiersConsumed: () -> Unit,
    private val onPaste: () -> Unit,
    private val onSelectionChanged: (Boolean) -> Unit
) : LoggingTerminalViewClient() {
    private fun write(data: ByteArray): Boolean {
        if (scrollOnUserInput()) view.setTopRow(0)
        inputWriter?.invoke(data) ?: bridgeSession()?.write(data) ?: return false
        return true
    }
    override fun onScale(scale: Float): Float = scale
    override fun onSingleTapUp(event: MotionEvent) {
        view.performClick()
    }
    override fun shouldBackButtonBeMappedToEscape(): Boolean = false
    override fun shouldEnforceCharBasedInput(): Boolean = true
    override fun shouldUseCtrlSpaceWorkaround(): Boolean = false
    override fun isTerminalViewSelected(): Boolean = true
    override fun copyModeChanged(copyMode: Boolean) = onSelectionChanged(copyMode)
    override fun onKeyDown(keyCode: Int, event: KeyEvent, session: com.termux.terminal.TerminalSession?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_V && event.isCtrlPressed && event.isShiftPressed) {
            onPaste()
            return true
        }
        val bytes = when (keyCode) {
            KeyEvent.KEYCODE_ENTER -> "\r".toByteArray()
            KeyEvent.KEYCODE_DEL -> byteArrayOf(127)
            KeyEvent.KEYCODE_FORWARD_DEL -> "\u001B[3~".toByteArray()
            KeyEvent.KEYCODE_TAB -> "\t".toByteArray()
            KeyEvent.KEYCODE_ESCAPE -> byteArrayOf(27)
            KeyEvent.KEYCODE_DPAD_UP -> "\u001B[A".toByteArray()
            KeyEvent.KEYCODE_DPAD_DOWN -> "\u001B[B".toByteArray()
            KeyEvent.KEYCODE_DPAD_RIGHT -> "\u001B[C".toByteArray()
            KeyEvent.KEYCODE_DPAD_LEFT -> "\u001B[D".toByteArray()
            else -> null
        } ?: event.getUnicodeChar(event.metaState).takeIf { it > 0 }?.let {
            terminalCodePointBytes(
                it and Int.MAX_VALUE,
                event.isCtrlPressed || controlDown(),
                event.isAltPressed || altDown()
            ).also { onModifiersConsumed() }
        } ?: return !event.isSystem
        write(bytes)
        return true
    }
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = false
    override fun onLongPress(event: MotionEvent): Boolean = false
    override fun readControlKey(): Boolean = controlDown()
    override fun readAltKey(): Boolean = altDown()
    override fun readShiftKey(): Boolean = false
    override fun readFnKey(): Boolean = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: com.termux.terminal.TerminalSession?): Boolean {
        write(terminalCodePointBytes(codePoint, ctrlDown, altDown()))
        onModifiersConsumed()
        return true
    }
    override fun onEmulatorSet() = Unit

}

private fun terminalCodePointBytes(codePoint: Int, ctrlDown: Boolean, altDown: Boolean): ByteArray {
    val bytes = if (ctrlDown) {
        val control = when (codePoint) {
            in 'a'.code..'z'.code -> codePoint - 'a'.code + 1
            in 'A'.code..'Z'.code -> codePoint - 'A'.code + 1
            '['.code -> 27
            '\\'.code -> 28
            ']'.code -> 29
            '^'.code -> 30
            '_'.code -> 31
            ' '.code -> 0
            else -> null
        }
        control?.let { byteArrayOf(it.toByte()) }
            ?: String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8)
    } else {
        String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8)
    }
    return if (altDown) byteArrayOf(27) + bytes else bytes
}

internal fun getErrorMessage(error: SshError): String {
    return when (error) {
        is SshError.AuthenticationFailed -> error.message?.takeIf(String::isNotBlank)
            ?.let { "Authentication failed: $it" }
            ?: "Authentication failed. Check your username and password."
        is SshError.ConnectionFailed -> error.message?.takeIf(String::isNotBlank)
            ?.let { "Could not connect to the host: $it" }
            ?: "Could not connect to the host."
        is SshError.DnsFailure -> "DNS lookup failed."
        is SshError.HostKeyMismatch -> "Host key verification failed."
        is SshError.InvalidInput -> "Invalid host or username."
        is SshError.Unknown -> "An unknown error occurred: ${error.message}"
    }
}
