package dev.kaiterm.kaiterm.ui

import android.view.KeyEvent
import android.view.MotionEvent
import android.content.ClipData
import android.content.ClipboardManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import kotlin.math.roundToInt

@Composable
fun LocalTerminalScreen(onCloseClick: () -> Unit, scrollOnUserInput: Boolean = true) {
    val context = LocalContext.current
    var ctrlActive by remember { mutableStateOf(false) }
    var altActive by remember { mutableStateOf(false) }
    val client = remember {
        LocalTerminalSessionClient(context.getSystemService(ClipboardManager::class.java))
    }
    val session = remember {
        TerminalSession(
            "/system/bin/sh",
            "/",
            emptyArray<String>(),
            arrayOf(
                "TERM=xterm-256color",
                "HOME=/",
                "PWD=/",
                "PATH=/system/bin:/system/xbin:/vendor/bin:/product/bin:/apex/com.android.runtime/bin"
            ),
            2000,
            client
        )
    }
    var terminalView by remember { mutableStateOf<TerminalView?>(null) }

    LaunchedEffect(terminalView) {
        val view = terminalView ?: return@LaunchedEffect
        client.onTextChangedListener = { view.onScreenUpdated() }
        if (view.mTermSession !== session) view.attachSession(session)
        view.requestFocus()
    }

    DisposableEffect(Unit) {
        onDispose {
            client.onTextChangedListener = null
            session.finishIfRunning()
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        bottomBar = {
            TerminalAccessoryRow(
                ctrlActive = ctrlActive,
                altActive = altActive,
                onCtrlClick = { ctrlActive = !ctrlActive },
                onAltClick = { altActive = !altActive },
                onKeyClick = { key ->
                    val bytes = when (key) {
                        "ESC" -> byteArrayOf(27)
                        "TAB" -> byteArrayOf(9)
                        "CTRL_C" -> byteArrayOf(3)
                        "UP" -> "\u001B[A".toByteArray()
                        "DOWN" -> "\u001B[B".toByteArray()
                        "LEFT" -> "\u001B[D".toByteArray()
                        "RIGHT" -> "\u001B[C".toByteArray()
                        "HOME" -> "\u001B[H".toByteArray()
                        "END" -> "\u001B[F".toByteArray()
                        else -> ByteArray(0)
                    }
                    if (bytes.isNotEmpty()) {
                        if (scrollOnUserInput) terminalView?.setTopRow(0)
                        session.write(bytes, 0, bytes.size)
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
            AndroidView(
                factory = { ctx ->
                    TerminalView(ctx, null).apply {
                        setTerminalViewClient(LocalTerminalViewClient(this, { scrollOnUserInput }, { ctrlActive }, { altActive }) {
                            ctrlActive = false
                            altActive = false
                        })
                        setTextSize(16)
                        isFocusableInTouchMode = true
                        setOnClickListener {
                            requestFocus()
                            if (!ctx.hasHardwareKeyboard()) {
                                ctx.getSystemService(InputMethodManager::class.java)
                                    .showSoftInput(this, 0)
                            }
                        }
                        attachSession(session)
                        terminalView = this
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { view ->
                    terminalView = view
                    if (view.mTermSession !== session) view.attachSession(session)
                }
            )

            FloatingRuntimeToolbar {
                ToolbarIconButton(contentDescription = "Close local terminal", onClick = onCloseClick) {
                    Icon(Icons.Rounded.Close, contentDescription = null)
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.FloatingRuntimeToolbar(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = LocalContext.current
    val store = remember { ToolbarPositionStore(context) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var toolbarSize by remember { mutableStateOf(IntSize.Zero) }
    var offset by remember { mutableStateOf<IntOffset?>(null) }

    fun maxX() = (containerSize.width - toolbarSize.width).coerceAtLeast(0)
    fun maxY() = (containerSize.height - toolbarSize.height).coerceAtLeast(0)

    LaunchedEffect(containerSize, toolbarSize) {
        if (offset == null && containerSize != IntSize.Zero && toolbarSize != IntSize.Zero) {
            val (fractionX, fractionY) = store.position() ?: (1f to 0f)
            offset = IntOffset((fractionX * maxX()).roundToInt(), (fractionY * maxY()).roundToInt())
        }
    }

    val current = (offset ?: IntOffset(maxX(), 0)).let {
        IntOffset(it.x.coerceIn(0, maxX()), it.y.coerceIn(0, maxY()))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(6.dp)
            .onSizeChanged { containerSize = it }
    ) {
        Surface(
            modifier = Modifier
                .offset { current }
                .onSizeChanged { toolbarSize = it },
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ToolbarDragHandle(
                    onDrag = { dx, dy ->
                        val base = offset ?: current
                        offset = IntOffset(
                            (base.x + dx.roundToInt()).coerceIn(0, maxX()),
                            (base.y + dy.roundToInt()).coerceIn(0, maxY())
                        )
                    },
                    onDragEnd = {
                        val final = offset ?: current
                        store.savePosition(
                            if (maxX() > 0) final.x / maxX().toFloat() else 1f,
                            if (maxY() > 0) final.y / maxY().toFloat() else 0f
                        )
                    }
                )
                content()
            }
        }
    }
}

@Composable
private fun ToolbarDragHandle(onDrag: (dx: Float, dy: Float) -> Unit, onDragEnd: () -> Unit) {
    Box(
        modifier = Modifier
            .width(36.dp)
            .height(14.dp)
            .pointerInput(Unit) {
                detectDragGestures(onDragEnd = onDragEnd) { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.DragHandle,
            contentDescription = "Move toolbar",
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun ToolbarIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).semantics { this.contentDescription = contentDescription }
    ) {
        content()
    }
}

private class LocalTerminalSessionClient(private val clipboard: ClipboardManager?) : LoggingTerminalSessionClient() {
    var onTextChangedListener: (() -> Unit)? = null

    override fun onTextChanged(session: TerminalSession?) { onTextChangedListener?.invoke() }
    override fun onTitleChanged(session: TerminalSession?) {}
    override fun onSessionFinished(session: TerminalSession?) { onTextChangedListener?.invoke() }
    override fun onCopyTextToClipboard(session: TerminalSession?, text: String?) {
        text?.takeIf(String::isNotEmpty)?.let { clipboard?.setPrimaryClip(ClipData.newPlainText("Terminal", it)) }
    }
    override fun onPasteTextFromClipboard(session: TerminalSession?) {
        clipboard.clipboardText()?.let { session?.emulator?.paste(it) }
    }
    override fun onBell(session: TerminalSession?) {}
    override fun onColorsChanged(session: TerminalSession?) {}
    override fun onTerminalCursorStateChange(state: Boolean) {}
    fun setTerminalShellPid(session: TerminalSession?, pid: Int) {}
    override fun getTerminalCursorStyle(): Int = 0
}

private class LocalTerminalViewClient(
    private val view: TerminalView,
    private val scrollOnUserInput: () -> Boolean,
    private val controlDown: () -> Boolean,
    private val altDown: () -> Boolean,
    private val onModifiersConsumed: () -> Unit
) : LoggingTerminalViewClient() {
    override fun onScale(scale: Float): Float = scale
    override fun onSingleTapUp(event: MotionEvent) {
        view.performClick()
    }
    override fun shouldBackButtonBeMappedToEscape(): Boolean = false
    override fun shouldEnforceCharBasedInput(): Boolean = true
    override fun shouldUseCtrlSpaceWorkaround(): Boolean = false
    override fun isTerminalViewSelected(): Boolean = true
    override fun copyModeChanged(copyMode: Boolean) = Unit
    override fun onKeyDown(keyCode: Int, event: KeyEvent, session: TerminalSession?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_V && event.isCtrlPressed && event.isShiftPressed) {
            session?.onPasteTextFromClipboard()
            return true
        }
        if (scrollOnUserInput()) view.setTopRow(0)
        return false
    }
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = false
    override fun onLongPress(event: MotionEvent): Boolean = false
    override fun readControlKey(): Boolean = controlDown()
    override fun readAltKey(): Boolean = altDown()
    override fun readShiftKey(): Boolean = false
    override fun readFnKey(): Boolean = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?): Boolean {
        if (scrollOnUserInput()) view.setTopRow(0)
        onModifiersConsumed()
        return false
    }
    override fun onEmulatorSet() = Unit
}
