package dev.kaiterm.kaiterm.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.kaiterm.kaiterm.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

private const val RELEASES_REPO = "kaiterm-dev/KaiTerm"
private const val RELEASE_API_URL = "https://api.github.com/repos/$RELEASES_REPO/releases/latest"
private const val SKIPPED_KEY = "skipped_update_version"

private class AvailableUpdate(val version: String, val assetName: String, val downloadUrl: String)

/** Returns the newer Android release, or null when up to date, skipped, offline or no APK asset. */
private fun checkForUpdate(skippedVersion: String): AvailableUpdate? = runCatching {
    val connection = URL(RELEASE_API_URL).openConnection() as HttpURLConnection
    connection.connectTimeout = 7000
    connection.readTimeout = 7000
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    if (connection.responseCode != 200) return null
    val release = Json.parseToJsonElement(connection.inputStream.bufferedReader().use { it.readText() }).jsonObject
    val latest = normalizeVersion(release["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty())
    if (latest.isEmpty() || latest == normalizeVersion(skippedVersion) || compareVersions(latest, BuildConfig.VERSION_NAME) <= 0) return null
    release["assets"]?.jsonArray?.map { it.jsonObject }
        ?.firstOrNull { asset -> asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase().let { it.startsWith("kaiterm-android-") && it.endsWith(".apk") } }
        ?.let { AvailableUpdate(latest, it["name"]!!.jsonPrimitive.content, it["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null) }
}.getOrNull()

private fun openTrustedDownload(context: Context, rawUrl: String) {
    val url = runCatching { Uri.parse(rawUrl) }.getOrNull()
    val trusted = url != null && url.scheme == "https" && url.host == "github.com" && url.path.orEmpty().startsWith("/$RELEASES_REPO/releases/")
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, if (trusted) url else Uri.parse("https://kaiterm.dev/#download")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun normalizeVersion(version: String) = version.trim().removePrefix("v").removePrefix("V")

internal fun compareVersions(a: String, b: String): Int {
    fun parts(v: String) = normalizeVersion(v).split('.', '+', '-').mapNotNull { it.toIntOrNull() }
    val x = parts(a)
    val y = parts(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val diff = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}

/** Checks GitHub once at launch and offers Cancel / Download / Skip Release when a newer APK exists. */
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("kaiterm_updates", Context.MODE_PRIVATE) }
    var update by remember { mutableStateOf<AvailableUpdate?>(null) }
    LaunchedEffect(Unit) {
        update = withContext(Dispatchers.IO) { checkForUpdate(preferences.getString(SKIPPED_KEY, "").orEmpty()) }
    }
    update?.let { available ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text("KaiTerm update available") },
            text = { Text("KaiTerm ${available.version} is available.\n\nCurrent version: ${BuildConfig.VERSION_NAME}\n\nDownload ${available.assetName}?") },
            confirmButton = {
                TextButton(onClick = { openTrustedDownload(context, available.downloadUrl); update = null }) { Text("Download") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { preferences.edit().putString(SKIPPED_KEY, available.version).apply(); update = null }) { Text("Skip Release") }
                    TextButton(onClick = { update = null }) { Text("Cancel") }
                }
            }
        )
    }
}
