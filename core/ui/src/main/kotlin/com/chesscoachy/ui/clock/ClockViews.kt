package com.chesscoachy.ui.clock

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.chesscoachy.chess.clock.FischerClock
import com.chesscoachy.ui.theme.ClockText
import kotlinx.coroutines.delay

/** Emits a changing value every [periodMs] so clock text recomposes while time runs. */
@Composable
fun rememberTicker(periodMs: Long = 100, active: Boolean = true): State<Long> {
    val tick = remember { mutableLongStateOf(0L) }
    LaunchedEffect(active, periodMs) {
        while (active) {
            delay(periodMs)
            tick.longValue = tick.longValue + 1
        }
    }
    return tick
}

@Composable
fun ClockFace(ms: Long, active: Boolean, modifier: Modifier = Modifier, label: String? = null) {
    val low = ms < 20_000
    val bg by animateColorAsState(
        when {
            active && low -> Color(0xFFB3261E)
            active -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        label = "clockBg",
    )
    val fg = if (active) Color(0xFF0E1014) else MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(bg).padding(horizontal = 14.dp, vertical = 6.dp)) {
        Column {
            if (label != null) Text(label, style = MaterialTheme.typography.labelSmall, color = fg)
            Text(FischerClock.format(ms), style = ClockText, color = if (active && low) Color.White else fg)
        }
    }
}
