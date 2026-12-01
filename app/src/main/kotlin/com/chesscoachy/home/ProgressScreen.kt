package com.chesscoachy.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.common.ProgressLine
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.data.repo.Module
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.ui.theme.Coach

@Composable
fun ProgressScreen(onBack: () -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    ScreenScaffold("Progress", onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionCard {
                Text("Training rating: ${s.settings.rating}", style = MaterialTheme.typography.titleMedium)
                val pts = s.ratings.map { it.rating }
                if (pts.size < 2) Text("Play games and puzzles to build your curve.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Canvas(Modifier.fillMaxWidth().height(160.dp).padding(top = 8.dp)) {
                    val lo = (pts.min() - 50).toFloat(); val hi = (pts.max() + 50).toFloat()
                    for (g in 0..4) { val y = size.height * g / 4f; drawLine(grid, Offset(0f, y), Offset(size.width, y)) }
                    val path = Path()
                    pts.forEachIndexed { i, r ->
                        val x = size.width * i / (pts.size - 1).toFloat()
                        val y = size.height * (1 - (r - lo) / (hi - lo))
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, primary, style = Stroke(width = 5f))
                }
            }
            SectionCard {
                Text("Last 30 days by module", style = MaterialTheme.typography.titleMedium)
                if (s.stats.isEmpty()) Text("No training yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                s.stats.forEach { st ->
                    val title = runCatching { Module.valueOf(st.module).title }.getOrDefault(st.module)
                    val acc = if (st.attempts == 0) 0f else st.correct.toFloat() / st.attempts
                    Text("$title — ${st.attempts} attempts · ${(acc * 100).toInt()}% · avg ${"%.1f".format(st.avgMs / 1000)} s", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    ProgressLine(acc, Modifier.padding(top = 4.dp))
                }
            }
            SectionCard {
                Text("Blindspots (all time)", style = MaterialTheme.typography.titleMedium)
                if (s.blindspots.isEmpty()) Text("None recorded yet — that changes once you start missing things. That's the point.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                val max = s.blindspots.maxOfOrNull { it.total }?.coerceAtLeast(1) ?: 1
                s.blindspots.forEach { b ->
                    val bs = runCatching { Blindspot.valueOf(b.blindspot) }.getOrNull() ?: return@forEach
                    Row(Modifier.padding(top = 8.dp)) { Text("${bs.radarStep} · ${bs.title}: ${b.total}", style = MaterialTheme.typography.labelLarge) }
                    Text(bs.fix, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ProgressLine(b.total / max.toFloat(), Modifier.padding(top = 4.dp), color = Coach.Loose)
                }
            }
        }
    }
}
