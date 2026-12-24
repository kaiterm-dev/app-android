package dev.kaiterm.kaiterm.ui

import dev.kaiterm.shared.database.DatabaseTerminalSession

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun DatabaseFilePickers(session: DatabaseTerminalSession?) {
    val context = LocalContext.current
    var sourceRequest by remember { mutableStateOf<CompletableDeferred<Uri?>?>(null) }
    var teeRequest by remember { mutableStateOf<CompletableDeferred<Uri?>?>(null) }
    val sourcePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { sourceRequest?.complete(it) }
    val teePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { teeRequest?.complete(it) }
    DisposableEffect(session) {
        session?.selectSource = {
            val uri = withContext(Dispatchers.Main) {
                val request = CompletableDeferred<Uri?>()
                sourceRequest = request
                sourcePicker.launch(arrayOf("*/*"))
                request.await()
            }
            uri?.let {
                context.contentResolver.openInputStream(it)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16384)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(output.size() + count <= 32 * 1024 * 1024) { "SQL source files cannot exceed 32 MB." }
                        output.write(buffer, 0, count)
                    }
                    output.toString("UTF-8")
                }
            }
        }
        session?.selectTee = {
            val uri = withContext(Dispatchers.Main) {
                val request = CompletableDeferred<Uri?>()
                teeRequest = request
                teePicker.launch("mysql-output.log")
                request.await()
            }
            uri?.let { context.contentResolver.openOutputStream(it, "w") }
        }
        onDispose {
            sourceRequest?.complete(null)
            teeRequest?.complete(null)
            session?.selectSource = null
            session?.selectTee = null
        }
    }
}
