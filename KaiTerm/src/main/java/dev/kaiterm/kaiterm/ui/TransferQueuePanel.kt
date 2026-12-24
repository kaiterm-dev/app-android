package dev.kaiterm.kaiterm.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun TransferQueuePanel(
    transfers: List<TransferItem>,
    onCancel: (Long) -> Unit,
    onDismiss: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (transfers.isEmpty()) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Transfers", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            transfers.forEach { item -> TransferRow(item, onCancel, onDismiss) }
        }
    }
}

@Composable
private fun TransferRow(item: TransferItem, onCancel: (Long) -> Unit, onDismiss: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (item.toRemote) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(item.name, Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Text(
                item.error ?: if (item.finished) "Done" else formatProgress(item),
                style = MaterialTheme.typography.labelSmall,
                color = if (item.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(onClick = { if (item.finished) onDismiss(item.id) else onCancel(item.id) }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = if (item.finished) "Dismiss" else "Cancel", modifier = Modifier.size(16.dp))
            }
        }
        if (!item.finished) {
            val fraction = if (item.total > 0) (item.transferred.toFloat() / item.total.toFloat()).coerceIn(0f, 1f) else 0f
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun formatProgress(item: TransferItem): String {
    val transferred = formatBytes(item.transferred)
    return if (item.total > 0) "$transferred / ${formatBytes(item.total)}" else transferred
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}
