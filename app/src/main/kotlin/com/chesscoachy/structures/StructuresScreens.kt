package com.chesscoachy.structures

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.chesscoachy.chess.Sq
import com.chesscoachy.common.Expandable
import com.chesscoachy.common.FeedbackBanner
import com.chesscoachy.common.Pill
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.common.overlayUpTo
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.board.MarkStyle
import com.chesscoachy.ui.board.SquareMark
import com.chesscoachy.ui.theme.Coach

@Composable
fun StructuresScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onTraps: () -> Unit, vm: StructuresViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    ScreenScaffold("Structure Lab", onBack, subtitle = "Plans from pawns — no memorisation") { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Text("Why structures beat theory", style = MaterialTheme.typography.titleMedium)
                    Text("At 1000–1600 your opponent leaves 'theory' by move 5. But the pawns still form one of a handful of structures, and each one tells you where your pieces belong (green squares) and which pawn to push (yellow arrows). Learn 5 structures and you have a plan in every game.", style = MaterialTheme.typography.bodyMedium)
                }
            }
            items(s.lessons) { l ->
                SectionCard(onClick = { onOpen(l.id) }) {
                    Text(l.title, style = MaterialTheme.typography.titleMedium)
                    Text(l.tagline, style = MaterialTheme.typography.bodyMedium, color = Coach.Golden)
                    Text(l.openings.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                SectionCard(onClick = onTraps, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("Trap & Punishment drills", style = MaterialTheme.typography.titleMedium)
                    Text("The 10 opening mistakes you'll meet most in 5+3. Punish each in under 5 seconds per move.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun StructureLessonScreen(id: String, onBack: () -> Unit, onAnalyze: (String) -> Unit = {}, vm: StructuresViewModel = hiltViewModel()) {
    LaunchedEffect(id) { vm.open(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    val l = s.lesson
    val p = s.position
    ScreenScaffold(l?.title ?: "", onBack, subtitle = l?.tagline) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (l == null || p == null) return@Column
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                l.positions.forEachIndexed { i, pos -> FilterChip(selected = i == s.posIndex, onClick = { vm.showPosition(i) }, label = { Text("${i + 1}") }) }
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = s.showGuides, onClick = vm::toggleGuides, label = { Text("Guides") })
            }
            Text(p.title, style = MaterialTheme.typography.titleMedium)
            val quiz = p.quiz.getOrNull(s.quizIndex)
            var hintsUsed by remember(p.id, s.quizIndex) { mutableStateOf(0) }
            val guides = BoardOverlay(
                marks = p.goldenWhite.map { SquareMark(Sq.parse(it), Coach.Golden, MarkStyle.FILL) } +
                    p.goldenBlack.map { SquareMark(Sq.parse(it), Coach.Golden, MarkStyle.RING) },
                arrows = p.breaks.map { Arrow(Sq.parse(it.from), Sq.parse(it.to), Coach.Break) },
            )
            val quizHints = listOf(
                com.chesscoachy.common.Hint("Read the 'Plans in this position' box below — the answer follows from it. Rule: ${l.keyRules.first()}"),
                com.chesscoachy.common.Hint("The structure guides are now on the board: green = golden squares, yellow = pawn breaks.", guides),
            )
            val overlay = if ((s.showGuides && (quiz == null || s.quizFeedback != null)) || (quiz != null && s.quizFeedback == null && hintsUsed >= 2)) guides else BoardOverlay.EMPTY
            ChessBoard(
                fen = s.fen, orientation = s.orientation, lastMove = s.lastMove,
                interactive = quiz?.type == "move" && s.quizFeedback == null,
                overlay = overlay,
                onSquareTap = if (quiz?.type == "square" && s.quizFeedback == null) vm::tap else null,
                onMove = vm::move,
            )
            Text("Green fill = White's golden squares · green ring = Black's · yellow = pawn breaks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (quiz != null) SectionCard {
                Pill("QUIZ ${s.quizIndex + 1}/${p.quiz.size}", Coach.Forcing, filled = true)
                Spacer(Modifier.height(6.dp))
                Text(quiz.question, style = MaterialTheme.typography.titleSmall)
                if (s.quizFeedback == null) com.chesscoachy.common.HintLadder(quizHints, hintsUsed, { hintsUsed++ }, Modifier.padding(top = 6.dp))
                FeedbackBanner(s.quizFeedback, if (s.quizCorrect == true) Coach.Good else Coach.Bad, Modifier.padding(top = 6.dp))
                if (s.quizFeedback != null) Button(onClick = vm::nextQuiz, modifier = Modifier.padding(top = 6.dp)) { Text("Continue") }
            }
androidx.compose.material3.OutlinedButton(onClick = { onAnalyze(s.fen) }, modifier = Modifier.fillMaxWidth()) { androidx.compose.material3.Text("🔍 Analyze with Stockfish") }
            SectionCard {
                Text("Plans in this position", style = MaterialTheme.typography.titleSmall)
                p.plans.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
            SectionCard {
                Text(l.summary, style = MaterialTheme.typography.bodyMedium)
                Expandable("White's plans") { l.whitePlans.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) } }
                Expandable("Black's plans") { l.blackPlans.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) } }
                Expandable("Golden rules", initiallyOpen = true) { l.keyRules.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = Coach.Golden) } }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun TrapDrillScreen(onBack: () -> Unit, onAnalyze: (String) -> Unit = {}, vm: TrapsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val trap = s.current
    ScreenScaffold("Trap & Punishment", if (trap != null) vm::close else onBack, subtitle = trap?.name ?: "Punish in < 5 s per move") { pad ->
        if (trap == null) {
            LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Button(onClick = vm::speedRun, modifier = Modifier.padding(bottom = 4.dp)) { Text("⚡ Speed run: all ${s.traps.size} traps") }
                    if (s.speedTotalMs > 0) Text("Last speed run: ${s.speedTotalMs / 1000.0}s, ${s.speedFails} fail(s)", style = MaterialTheme.typography.labelMedium)
                }
                items(s.traps) { t ->
                    SectionCard(onClick = { vm.start(t) }) {
                        Text(t.name, style = MaterialTheme.typography.titleMedium)
                        Text("${t.opening} · you play ${t.playerColor}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(t.principle, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val secs = s.moveMs / 1000.0
                    Pill(String.format(java.util.Locale.US, "%.1f s", secs), if (s.moveMs <= 5000) Coach.Good else Coach.Bad, filled = true)
                    if (s.speedRun) Pill("Run ${s.speedIndex + 1}/${s.traps.size} · ${s.speedTotalMs / 1000}s", Coach.Forcing)
                }
                val replaying = s.finished && s.replay.isNotEmpty()
                ChessBoard(
                    fen = if (replaying) s.replay[s.replayIndex].fen else s.fen, orientation = s.orientation,
                    lastMove = if (replaying) s.replay[s.replayIndex].lastMove else s.lastMove, interactive = !s.finished,
                    overlay = if (replaying) BoardOverlay.EMPTY else (s.hint?.let { BoardOverlay.arrow(it, Coach.Golden) } ?: BoardOverlay.EMPTY) + s.hints.overlayUpTo(s.hintsUsed),
                    onMove = vm::move,
                )
                if (replaying) {
                    com.chesscoachy.common.NavigatorBar(s.replayIndex, s.replay, vm::replayTo)
                    Text("◀ ▶ Replay the whole opening: find the exact move where they broke a principle.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FeedbackBanner(s.feedback, if (s.success == false) Coach.Bad else Coach.Tense)
                if (!s.finished) {
                    SectionCard { Text("Why it's a mistake", style = MaterialTheme.typography.titleSmall); Text(trap.mistake, style = MaterialTheme.typography.bodyMedium) }
                    com.chesscoachy.common.HintLadder(s.hints, s.hintsUsed, vm::hint, tip = "Their mistake usually leaves something loose or their king exposed. Look at checks and captures first.")
                }
                if (s.finished) {
                    androidx.compose.material3.OutlinedButton(onClick = { onAnalyze(s.replay.getOrNull(s.replayIndex)?.fen ?: s.fen) }, modifier = Modifier.fillMaxWidth()) { androidx.compose.material3.Text("🔍 Analyze with Stockfish") }
                    SectionCard {
                        Text("Principle", style = MaterialTheme.typography.titleSmall)
                        Text(trap.principle, style = MaterialTheme.typography.bodyMedium, color = Coach.Golden)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.start(trap, s.speedRun, s.speedIndex) }, modifier = Modifier.weight(1f)) { Text("Again") }
                        if (s.speedRun) Button(onClick = vm::nextInRun, modifier = Modifier.weight(1f)) { Text("Next trap") }
                        else Button(onClick = vm::close, modifier = Modifier.weight(1f)) { Text("Done") }
                    }
                }
            }
        }
    }
}
