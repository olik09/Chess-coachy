package com.chesscoachy.scan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.chess.Sq
import com.chesscoachy.common.FeedbackBanner
import com.chesscoachy.common.HintLadder
import com.chesscoachy.common.NavigatorBar
import com.chesscoachy.common.Pill
import com.chesscoachy.common.RadarPanel
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.common.overlay
import com.chesscoachy.common.overlayUpTo
import com.chesscoachy.common.toOverlay
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.theme.Coach

@Composable
fun ScanScreen(onBack: () -> Unit, mode: String = "learn", onAnalyze: (String) -> Unit = {}, vm: ScanViewModel = hiltViewModel()) {
    LaunchedEffect(mode) { vm.setMode(mode != "blind") }
    val s by vm.state.collectAsStateWithLifecycle()
    ScreenScaffold(if (s.learn) "Scan · Learn mode" else "3-Second Scan", onBack, subtitle = "Positions ${s.positions} · ${s.correctTotal}/${s.questionTotal} correct") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = s.learn, onClick = { vm.setMode(true) }, label = { Text("📘 Learn (board visible)") })
                FilterChip(selected = !s.learn, onClick = { vm.setMode(false) }, label = { Text("⚡ Blind (from memory)") })
            }
            if (s.learn && s.positions == 0 && s.phase == ScanPhase.QUIZ && s.index == 0 && !s.answeredCurrent) {
                SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Text("How this works", style = MaterialTheme.typography.titleSmall)
                    Text("You'll answer 4 questions about this position — the same questions a 2000-rated player asks automatically on every move. Read the '📘 How to find it' box, take your time, use hints. Speed comes later (Blind mode).", style = MaterialTheme.typography.bodySmall)
                }
            }
            val q = s.questions.getOrNull(s.index)
            val hide = !s.learn && (s.phase == ScanPhase.QUIZ || (s.phase == ScanPhase.LOADING && s.puzzle != null && s.secondsLeft == 0))
            val showReplay = s.phase == ScanPhase.DONE && s.replay.isNotEmpty()
            val overlay = when {
                showReplay -> BoardOverlay.EMPTY
                s.phase == ScanPhase.QUIZ && q != null && s.answeredCurrent -> q.teach.overlay
                s.phase == ScanPhase.QUIZ && q != null -> q.teach.hints.overlayUpTo(s.hintsUsed)
                s.phase == ScanPhase.PLAY -> s.playHints.overlayUpTo(s.playHintsUsed)
                s.phase == ScanPhase.REVEAL || s.phase == ScanPhase.DONE -> s.focused?.highlights?.toOverlay() ?: s.scan?.overlay() ?: BoardOverlay.EMPTY
                else -> BoardOverlay.EMPTY
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (s.phase) {
                    ScanPhase.SHOW -> { Pill("MEMORISE · ${s.secondsLeft}s", Coach.Tense, filled = true); Text("${s.orientation.label} to move. Read the story!", style = MaterialTheme.typography.bodyMedium) }
                    ScanPhase.QUIZ -> { Pill("QUESTION ${s.index + 1}/${s.questions.size}", Coach.Forcing, filled = true); Text("${s.orientation.label} to move", style = MaterialTheme.typography.labelLarge) }
                    ScanPhase.REVEAL -> Pill("A 2000's FULL SCAN", Coach.Golden, filled = true)
                    ScanPhase.PLAY -> Pill("NOW PLAY THE BEST MOVE", Coach.Golden, filled = true)
                    ScanPhase.DONE -> Pill(if (s.playCorrect == true) "SOLVED" else "MISSED", if (s.playCorrect == true) Coach.Good else Coach.Bad, filled = true)
                    ScanPhase.LOADING -> { CircularProgressIndicator(Modifier.padding(4.dp)); Text("Analysing the position…") }
                }
            }
            if (s.fen.isNotEmpty()) {
                ChessBoard(
                    fen = if (showReplay) s.replay[s.replayIndex].fen else s.fen,
                    orientation = s.orientation,
                    interactive = s.phase == ScanPhase.PLAY,
                    lastMove = if (hide) null else if (showReplay) s.replay[s.replayIndex].lastMove else s.lastMove,
                    hidePieces = hide,
                    overlay = overlay,
                    onSquareTap = if (s.phase == ScanPhase.QUIZ && !s.answeredCurrent) vm::tapSquare else null,
                    onMove = vm::play,
                )
            }
            if (showReplay) NavigatorBar(s.replayIndex, s.replay, vm::replayTo)
            when (s.phase) {
                ScanPhase.QUIZ -> if (q != null) {
                    SectionCard {
                        Text(q.text, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        if (q is ScanQuestion.ChoiceQ && !s.answeredCurrent) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                q.options.forEachIndexed { i, o -> FilledTonalButton(onClick = { vm.choose(i) }, modifier = Modifier.weight(1f)) { Text(o) } }
                            }
                        } else if (q is ScanQuestion.SquareQ && !s.answeredCurrent) {
                            Text(if (s.learn) "Tap the square on the board." else "Tap the square on the (empty) board — from memory.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (s.answeredCurrent) {
                        val a = s.answers.lastOrNull()
                        val right = when (q) {
                            is ScanQuestion.ChoiceQ -> q.options[q.correct]
                            is ScanQuestion.SquareQ -> q.answers.joinToString { Sq.name(it) }
                        }
                        SectionCard(color = if (a?.correct == true) Coach.Good.copy(alpha = 0.12f) else Coach.Bad.copy(alpha = 0.12f)) {
                            Text(if (a?.correct == true) "✓ Correct" else "✗ You said ${a?.given} — answer: $right", style = MaterialTheme.typography.titleMedium, color = if (a?.correct == true) Coach.Good else Coach.Bad)
                            Text("Why: ${q.teach.why}", style = MaterialTheme.typography.bodyMedium)
                            Text("📘 Next time: ${q.teach.tip}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                        }
                        androidx.compose.material3.OutlinedButton(onClick = { onAnalyze(s.fen) }, modifier = Modifier.fillMaxWidth()) { Text("🔍 Check it yourself with Stockfish") }
                        Button(onClick = vm::continueQuiz, modifier = Modifier.fillMaxWidth()) { Text(if (s.index + 1 >= s.questions.size) "See the full scan ▶" else "Next question ▶") }
                    } else if (s.learn) {
                        HintLadder(q.teach.hints, s.hintsUsed, vm::hint, tip = q.teach.tip)
                    } else {
                        FeedbackBanner(s.flash?.let { if (it) "✓ Correct" else "✗ Not quite" }, if (s.flash == true) Coach.Good else Coach.Bad)
                    }
                }
                ScanPhase.PLAY -> {
                    Text("Use what the scan showed you. Checks, captures and threats first!", style = MaterialTheme.typography.bodyMedium)
                    HintLadder(s.playHints, s.playHintsUsed, vm::playHint)
                }
                ScanPhase.REVEAL, ScanPhase.DONE -> {
                    SectionCard {
                        Text("Your answers", style = MaterialTheme.typography.titleMedium)
                        s.answers.forEach { a ->
                            Text("${if (a.correct) "✓" else "✗"} ${a.question.text}", style = MaterialTheme.typography.bodySmall, color = if (a.correct) Coach.Good else Coach.Bad)
                            if (!a.correct) Text("   ${a.question.teach.why}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    FeedbackBanner(s.playFeedback, if (s.playCorrect == true) Coach.Good else Coach.Bad)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (s.phase == ScanPhase.REVEAL) Button(onClick = vm::startPlay, modifier = Modifier.weight(1f)) { Text("Find the best move") }
                        OutlinedButton(onClick = vm::next, modifier = Modifier.weight(1f)) { Text("Next position") }
                    }
androidx.compose.material3.OutlinedButton(onClick = { onAnalyze(s.puzzle?.startFen ?: s.fen) }, modifier = Modifier.fillMaxWidth()) { androidx.compose.material3.Text("🔍 Analyze with Stockfish") }
                    Text("Tap a RADAR row to see it on the board:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    s.scan?.let { RadarPanel(it, focused = s.focused, onFocus = vm::focus) }
                }
                else -> Unit
            }
            Spacer(Modifier.height(24.dp).fillMaxWidth())
        }
    }
}
