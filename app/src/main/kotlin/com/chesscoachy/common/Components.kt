package com.chesscoachy.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chesscoachy.chess.analysis.Temperature
import com.chesscoachy.coach.Highlight
import com.chesscoachy.coach.HighlightKind
import com.chesscoachy.coach.RadarScan
import com.chesscoachy.coach.RadarStep
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.MarkStyle
import com.chesscoachy.ui.board.SquareMark
import com.chesscoachy.ui.theme.Coach

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    onBack: (() -> Unit)?,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        content = content,
    )
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().let { if (onClick != null) it.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick) else it }
    Card(
        modifier = m,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = color ?: MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) { Column(Modifier.padding(16.dp), content = content) }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (filled) color else color.copy(alpha = 0.16f),
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color = if (filled) Color(0xFF0E1014) else color,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

fun Temperature.color(): Color = when (this) {
    Temperature.CALM -> Coach.Calm
    Temperature.TENSE -> Coach.Tense
    Temperature.CRITICAL -> Coach.Critical
}

@Composable
fun TemperatureChip(t: Temperature, modifier: Modifier = Modifier) =
    Pill("🌡 ${t.label.uppercase()}", t.color(), modifier, filled = true)

fun HighlightKind.color(): Color = when (this) {
    HighlightKind.THREAT -> Coach.Threat
    HighlightKind.LOOSE -> Coach.Loose
    HighlightKind.KING -> Coach.King
    HighlightKind.FORCING -> Coach.Forcing
    HighlightKind.GOLDEN -> Coach.Golden
    HighlightKind.BREAK -> Coach.Break
    HighlightKind.WORST -> Coach.Worst
    HighlightKind.BEST -> Coach.Good
    HighlightKind.PLAYED -> Coach.Bad
    HighlightKind.REFUTATION -> Coach.Threat
}

fun List<Highlight>.toOverlay(): BoardOverlay {
    val arrows = mutableListOf<Arrow>()
    val marks = mutableListOf<SquareMark>()
    val labels = mutableMapOf<Int, String>()
    forEach { h ->
        val c = h.kind.color()
        if (h.from != null && h.to != null) arrows += Arrow(h.from!!, h.to!!, c, dashed = h.kind == HighlightKind.REFUTATION)
        h.square?.let { s ->
            marks += SquareMark(
                s, c,
                when (h.kind) {
                    HighlightKind.GOLDEN -> MarkStyle.FILL
                    HighlightKind.WORST -> MarkStyle.CORNER
                    HighlightKind.KING -> MarkStyle.RING
                    else -> MarkStyle.RING
                },
            )
            h.label?.let { labels[s] = it }
        }
    }
    return BoardOverlay(arrows, marks, labels = labels)
}

fun RadarScan.overlay(only: Set<com.chesscoachy.coach.RadarKey>? = null): BoardOverlay =
    steps.filter { only == null || it.key in only }.flatMap { it.highlights }.toOverlay()

/** The RADAR checklist with each sweep's findings; tapping a row focuses its overlay. */
@Composable
fun RadarPanel(scan: RadarScan, modifier: Modifier = Modifier, focused: RadarStep? = null, onFocus: (RadarStep?) -> Unit = {}) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TemperatureChip(scan.temperature)
            Text(scan.temperature.budgetHint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(scan.headline, style = MaterialTheme.typography.titleMedium)
        scan.steps.forEach { step ->
            val c = Color(step.key.color)
            val isFocused = focused?.key == step.key
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isFocused) c.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onFocus(if (isFocused) null else step) },
            ) {
                Row(Modifier.padding(12.dp)) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
                        Text(step.key.letter, color = Color(0xFF0E1014), fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${step.key.title} — ${step.key.question}", style = MaterialTheme.typography.labelLarge, color = c)
                        if (step.findings.isEmpty()) Text("Nothing here: all clear.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        step.findings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}

@Composable
fun EvalBar(whiteCp: Int, modifier: Modifier = Modifier) {
    val pct = (com.chesscoachy.chess.EvalMath.winPercent(whiteCp) / 100.0).toFloat()
    Box(modifier.width(10.dp).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Color(0xFF2B2B2B))) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(pct).align(Alignment.BottomCenter).background(Color(0xFFEDEDED)))
    }
}

@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = color, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
}

@Composable
fun BigStat(value: String, label: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 26.sp, fontWeight = FontWeight.Black, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun FeedbackBanner(text: String?, color: Color, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = text != null, modifier = modifier) {
        Surface(shape = RoundedCornerShape(14.dp), color = color.copy(alpha = 0.18f), modifier = Modifier.fillMaxWidth()) {
            Text(text ?: "", Modifier.padding(12.dp), color = color, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun Expandable(title: String, initiallyOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(initiallyOpen) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(if (open) "−" else "+", style = MaterialTheme.typography.titleMedium)
        }
        AnimatedVisibility(open) { Column(content = content) }
    }
}

@Composable
fun Centered(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
