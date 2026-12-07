package com.chesscoachy.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.common.BigStat
import com.chesscoachy.common.Pill
import com.chesscoachy.common.ProgressLine
import com.chesscoachy.common.SectionCard
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.nav.Routes
import com.chesscoachy.ui.theme.Coach

private data class ModuleTile(val title: String, val blurb: String, val icon: ImageVector, val route: String, val color: Color)

private val tiles = listOf(
    ModuleTile("Learning Path", "22 lessons, step by step", Icons.Filled.School, Routes.PATH, Coach.Golden),
    ModuleTile("Method", "RADAR + Thermometer", Icons.Filled.MenuBook, Routes.METHOD, Coach.Forcing),
    ModuleTile("Analysis board", "Live Stockfish on any position", Icons.Filled.Insights, Routes.analysis(), Coach.Good),
    ModuleTile("3-Second Scan", "Read the board's story in one glance", Icons.Filled.Radar, Routes.SCAN, Coach.Forcing),
    ModuleTile("Thought Funnel", "Threat → candidates → refute", Icons.Filled.Psychology, Routes.FUNNEL, Coach.Threat),
    ModuleTile("Structure Lab", "Plans from pawns, not memory", Icons.Filled.AccountTree, Routes.STRUCTURES, Coach.Golden),
    ModuleTile("5+3 Tournament", "Calibrated bots, clock coaching", Icons.Filled.EmojiEvents, Routes.LOBBY, Coach.Break),
    ModuleTile("Woodpecker", "30 s → 3 s pattern reflexes", Icons.Filled.Bolt, Routes.WOODPECKER, Coach.Worst),
    ModuleTile("Blindspot Review", "Spaced repetition of YOUR mistakes", Icons.Filled.Replay, Routes.REVIEW, Coach.Loose),
    ModuleTile("Daily Puzzles", "Rated, adaptive", Icons.Filled.Extension, Routes.DAILY, Coach.Calm),
    ModuleTile("Progress", "Rating, accuracy, leaks", Icons.Filled.Insights, Routes.PROGRESS, Coach.King),
)

@Composable
fun HomeScreen(onNavigate: (String) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Coachy", style = MaterialTheme.typography.headlineMedium)
                        Text("Think like a 2000. Play like it in 5+3.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onNavigate(Routes.SETTINGS) }) { Icon(Icons.Filled.Settings, "Settings") }
                }
            }
            item {
                SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BigStat("${s.settings.rating}", "training rating", color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Road to ${s.settings.targetRating}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Spacer(Modifier.height(6.dp))
                            ProgressLine((s.settings.rating - 900f) / (s.settings.targetRating - 900f))
                            Spacer(Modifier.height(6.dp))
                            Text("${s.activeDays} active day(s) in the last 30 · ${s.due} review(s) due", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
            item {
                // Hero: always one tap away from the next lesson.
                com.chesscoachy.learn.ContinueHero(com.chesscoachy.learn.PathProgress.resume(s.learn), s.learn) { id -> onNavigate(Routes.lesson(id)) }
            }
            item {
                val done = com.chesscoachy.learn.Curriculum.lessons.count { it.id in s.learn.completed }
                SectionCard(onClick = { onNavigate(Routes.PATH) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🗺", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Learning Path", style = MaterialTheme.typography.titleMedium)
                            Text("$done/${com.chesscoachy.learn.Curriculum.lessons.size} lessons · 4 tiers, 900 → 2000", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(" ★ ${s.learn.stars.values.sum()}", color = com.chesscoachy.ui.theme.Brand.Gold, fontWeight = FontWeight.Bold)
                    }
                    com.chesscoachy.learn.GreenBar(done / com.chesscoachy.learn.Curriculum.lessons.size.toFloat(), Modifier.padding(top = 10.dp))
                }
            }
            item {
                SectionCard(onClick = { onNavigate(Routes.METHOD) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("R·A·D·A·R", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = Coach.Forcing)
                        Spacer(Modifier.width(12.dp))
                        Icon(Icons.Filled.Timer, null, tint = Coach.Tense)
                        Spacer(Modifier.width(4.dp))
                        Text("+ Thermometer", color = Coach.Tense, fontWeight = FontWeight.Bold)
                    }
                    Text("The thinking system behind every drill. Tap to learn it (2 min).", style = MaterialTheme.typography.bodyMedium)
                }
            }
            item { Text("Today's prescription", style = MaterialTheme.typography.titleLarge) }
            items(s.plan) { p ->
                SectionCard(onClick = { onNavigate(p.route) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.title, style = MaterialTheme.typography.titleMedium)
                            Text(p.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill("${p.minutes} min", MaterialTheme.colorScheme.secondary)
                    }
                }
            }
            if (s.blindspots.isNotEmpty()) {
                item {
                    SectionCard(onClick = { onNavigate(Routes.REVIEW) }) {
                        Text("Your blindspots", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        val max = s.blindspots.maxOf { it.total }.coerceAtLeast(1)
                        s.blindspots.take(5).forEach { b ->
                            val bs = runCatching { Blindspot.valueOf(b.blindspot) }.getOrNull() ?: return@forEach
                            Text("${bs.radarStep} · ${bs.title}  (${b.total}, ${b.due} due)", style = MaterialTheme.typography.labelLarge)
                            ProgressLine(b.total / max.toFloat(), Modifier.padding(vertical = 4.dp), color = Coach.Loose)
                        }
                    }
                }
            }
            item { Text("Free practice", style = MaterialTheme.typography.titleLarge) }
            items(tiles.chunked(2)) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { t ->
                        SectionCard(Modifier.weight(1f), onClick = { onNavigate(t.route) }) {
                            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { Icon(t.icon, null, tint = t.color, modifier = Modifier.size(30.dp)) }
                            Spacer(Modifier.height(6.dp))
                            Text(t.title, style = MaterialTheme.typography.titleSmall)
                            Text(t.blurb, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
