package com.chesscoachy.review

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.common.FeedbackBanner
import com.chesscoachy.common.Pill
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.common.overlayUpTo
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.theme.Coach

@Composable
fun ReviewScreen(onBack: () -> Unit, onAnalyze: (String, List<com.chesscoachy.chess.Mv>) -> Unit = { _, _ -> }, vm: SolveViewModel = hiltViewModel()) {
    var inSession by remember { mutableStateOf(false) }
    val counts by vm.blindspots.collectAsStateWithLifecycle()
    if (inSession) {
        SolveBody("Blindspot Review", { inSession = false }, vm, onAnalyze)
        return
    }
    ScreenScaffold("Blindspot Review", onBack, subtitle = "Spaced repetition of your own mistakes") { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                val due = counts.sumOf { it.due }
                SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Text("$due position(s) due", style = MaterialTheme.typography.headlineSmall)
                    Text("Every position you miss anywhere in the app lands here, tagged with the RADAR step you skipped. SM-2 brings it back right before you'd forget it.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { vm.startReview(); inSession = true }, enabled = due > 0, modifier = Modifier.padding(top = 8.dp)) { Text("Review due now") }
                }
            }
            if (counts.isEmpty()) item { Text("No mistakes recorded yet. Train a bit and come back!", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(counts) { c ->
                val bs = runCatching { Blindspot.valueOf(c.blindspot) }.getOrNull() ?: return@items
                SectionCard(onClick = { vm.startReview(bs); inSession = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(bs.title, style = MaterialTheme.typography.titleMedium)
                            Text(bs.radarStep, style = MaterialTheme.typography.labelMedium, color = Coach.Forcing)
                            Text(bs.fix, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill("${c.total} · ${c.due} due", Coach.Loose)
                    }
                }
            }
        }
    }
}

@Composable
fun DailyScreen(onBack: () -> Unit, onAnalyze: (String, List<com.chesscoachy.chess.Mv>) -> Unit = { _, _ -> }, vm: SolveViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { vm.startDaily() }
    SolveBody("Daily Puzzles", onBack, vm, onAnalyze)
}

@Composable
private fun SolveBody(title: String, onBack: () -> Unit, vm: SolveViewModel, onAnalyze: (String, List<com.chesscoachy.chess.Mv>) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    ScreenScaffold(title, onBack, subtitle = if (s.queue.isEmpty()) null else "${(s.index + 1).coerceAtMost(s.queue.size)}/${s.queue.size} · ${s.solved} solved") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (s.finished) {
                SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(if (s.queue.isEmpty()) "Nothing to review" else "Session complete: ${s.solved}/${s.queue.size}", style = MaterialTheme.typography.headlineSmall)
                    Button(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) { Text("Done") }
                }
                return@Column
            }
            val item = s.item ?: return@Column
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(String.format(java.util.Locale.US, "%.1f s", s.elapsedMs / 1000.0), Coach.Forcing, filled = true)
                Pill(item.blindspot.radarStep, Coach.Loose)
                item.rating?.let { Pill("$it", Coach.Calm) }
            }
            Text("${s.orientation.label} to move · ${item.prompt}", style = MaterialTheme.typography.titleSmall)
            if (s.busy) LinearProgressIndicator()
            val replaying = s.status != null && !s.interactive && s.replay.isNotEmpty()
            if (s.fen.isNotEmpty()) ChessBoard(
                fen = if (replaying) s.replay[s.replayIndex].fen else s.fen, orientation = s.orientation,
                lastMove = if (replaying) s.replay[s.replayIndex].lastMove else s.lastMove, interactive = s.interactive,
                overlay = if (replaying) BoardOverlay.EMPTY else (s.hint?.let { BoardOverlay.arrow(it, Coach.Golden) } ?: BoardOverlay.EMPTY) + s.hints.overlayUpTo(s.hintsUsed),
                onMove = vm::move,
            )
            if (replaying) com.chesscoachy.common.NavigatorBar(s.replayIndex, s.replay, vm::replayTo)
            FeedbackBanner(s.feedback, if (s.status == false) Coach.Bad else Coach.Good)
            if (replaying) {
                val off = if (item.setupMove != null && item.fenBeforeSetup != null) 1 else 0
                com.chesscoachy.common.WhyItWorks(item.fen, item.solution, s.replayIndex - off - 1) { vm.replayTo(it + off + 1) }
            }
            if (s.interactive && s.status == null) com.chesscoachy.common.HintLadder(s.hints, s.hintsUsed, vm::hint,
                tip = "RADAR in 10 seconds: R — what do they threaten? A — what's loose? D — list your checks, captures, threats. Then pick the most forcing one that works.")
            s.ratingDelta?.let { Text("Rating ${if (it >= 0) "+" else ""}$it", color = if (it >= 0) Coach.Good else Coach.Bad) }
            if (s.status != null && !s.interactive) {
                androidx.compose.material3.OutlinedButton(onClick = { onAnalyze(item.fen, item.solution) }, modifier = Modifier.fillMaxWidth()) { androidx.compose.material3.Text("🔍 Check the solution with Stockfish") }
                Button(onClick = vm::next) { Text("Next") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
