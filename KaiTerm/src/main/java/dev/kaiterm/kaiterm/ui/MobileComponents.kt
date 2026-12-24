package dev.kaiterm.kaiterm.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kaiterm.kaiterm.R

val ClusterAccent = Color(0xFFFF9F6E)
val TerminalAccent = Color(0xFF5FFFE0)
val DefaultAccent = Color(0xFF58A6FF)

fun parseAccentColor(value: String?, fallback: Color = DefaultAccent): Color =
    runCatching { Color(android.graphics.Color.parseColor(value?.trim())) }.getOrDefault(fallback)

@Composable
fun KaiTermMark(size: Dp = 72.dp) {
    Image(
        painter = painterResource(R.drawable.kaiterm_logo),
        contentDescription = null,
        modifier = Modifier.size(size)
    )
}
