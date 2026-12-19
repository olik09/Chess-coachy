package com.chesscoachy.woodpecker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.common.FeedbackBanner
import com.chesscoachy.common.Pill
import com.chesscoachy.common.ProgressLine
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.common.overlayUpTo
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.theme.Coach

@Composable
fun WoodpeckerScreen(onBack: () -> Unit, onRun: (String) -> Unit, vm: WoodpeckerListViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { vm.refresh() }
    val sets by vm.state.collectAsStateWithLifecycle()
    ScreenScaffold("Woodpecker", onBack, subtitle = "Same 50 patterns · faster every cycle") { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Text("How it works", style = MaterialTheme.typography.titleMedium)
                    Text("Solve the whole set. Then solve the SAME set again, faster. Target per puzzle: 30 s → 20 → 12 → 8 → 5 → 3 s. By cycle 5 the patterns fire on sight — exactly what 5+3 needs.", style = MaterialTheme.typography.bodyMedium)
                }
            }
            items(sets) { sum ->
                SectionCard(onClick = { onRun(sum.set.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(sum.set.title, style = MaterialTheme.typography.titleMedium)
                            Text(sum.set.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill("Cycle ${sum.currentCycle} · ${WoodpeckerPlan.targetMs(sum.currentCycle) / 1000}s", Coach.Worst)
                    }
                    sum.cycles.forEach { c ->
                        Text("Cycle ${c.cycle}: ${c.done}/${sum.set.puzzles.size} · ${if (c.done > 0) c.correct * 100 / c.done else 0}% · avg ${c.avgMs / 1000.0}s", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                        ProgressLine(c.done / sum.set.puzzles.size.toFloat(), Modifier.padding(top = 2.dp), color = Coach.Worst)
                    }
                    if (sum.cycles.isNotEmpty()) TextButton(onClick = { vm.reset(sum.set.id) }) { Text("Reset set") }
                }
            }
        }
    }
}

@Composable
fun WoodpeckerRunScreen(setId: String, onBack: () -> Unit, onAnalyze: (String) -> Unit = {}, onAnalyzeLine: ((String, List<com.chesscoachy.chess.Mv>) -> Unit)? = null, vm: WoodpeckerRunViewModel = hiltViewModel()) {
    LaunchedEffect(setId) { vm.open(setId) }
    val s by vm.state.collectAsStateWithLifecycle()
    val total = s.set?.puzzles?.size ?: 50
    ScreenScaffold(s.set?.title ?: "Woodpecker", onBack, subtitle = "Cycle ${s.cycle} · ${s.doneThisCycle}/$total · ${s.solvedThisCycle} solved") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (s.cycleComplete) {
                SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Text("Cycle ${s.cycle} complete!", style = MaterialTheme.typography.headlineSmall)
                    Text("${s.solvedThisCycle}/$total solved. Next cycle target: ${WoodpeckerPlan.targetMs(s.cycle + 1) / 1000}s per puzzle. Rest a day between cycles for best retention.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = vm::nextCycle, modifier = Modifier.padding(top = 8.dp)) { Text("Start cycle ${s.cycle + 1}") }
                }
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(String.format(java.util.Locale.US, "%.1f / %d s", s.elapsedMs / 1000.0, s.targetMs / 1000), if (s.elapsedMs <= s.targetMs) Coach.Good else Coach.Bad, filled = true)
                Text("#${s.index + 1} · ${s.orientation.label} to move · ${s.puzzle?.rating ?: ""}", style = MaterialTheme.typography.labelLarge)
            }
            ProgressLine((s.elapsedMs / s.targetMs.toFloat()).coerceAtMost(1f), color = if (s.elapsedMs <= s.targetMs) Coach.Good else Coach.Bad)
            val replaying = s.status != null && !s.interactive && s.replay.isNotEmpty()
            if (s.fen.isNotEmpty()) ChessBoard(
                fen = if (replaying) s.replay[s.replayIndex].fen else s.fen, orientation = s.orientation,
                lastMove = if (replaying) s.replay[s.replayIndex].lastMove else s.lastMove, interactive = s.interactive,
                overlay = if (replaying) BoardOverlay.EMPTY else (s.hint?.let { BoardOverlay.arrow(it, Coach.Golden) } ?: BoardOverlay.EMPTY) + s.hints.overlayUpTo(s.hintsUsed),
                onMove = vm::move,
            )
            if (replaying) com.chesscoachy.common.NavigatorBar(s.replayIndex, s.replay, vm::replayTo)
            FeedbackBanner(s.feedback, if (s.status == false) Coach.Bad else Coach.Good)
            if (replaying) s.puzzle?.let { p -> com.chesscoachy.common.WhyItWorks(p.startFen, p.solution, s.replayIndex - 2) { vm.replayTo(it + 2) } }
            if (s.interactive && s.status == null) com.chesscoachy.common.HintLadder(s.hints, s.hintsUsed, vm::hint, tip = if (s.cycle == 1) "Ask in order: Checks? Captures? Threats? Then look for the pattern (fork, pin, mate…). Speed comes from recognising patterns, so learn each one well in cycle 1." else null)
            if (s.status != null && !s.interactive) {
                androidx.compose.material3.OutlinedButton(onClick = { val p = s.puzzle; if (p != null && onAnalyzeLine != null) onAnalyzeLine(p.startFen, p.solution) else onAnalyze(p?.startFen ?: s.fen) }, modifier = Modifier.fillMaxWidth()) { androidx.compose.material3.Text("🔍 Check the solution with Stockfish") }
                Button(onClick = vm::next) { Text("Next pattern") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
