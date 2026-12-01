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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.common.FeedbackBanner
import com.chesscoachy.common.Pill
import com.chesscoachy.common.RadarPanel
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.common.overlay
import com.chesscoachy.common.toOverlay
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.theme.Coach

@Composable
fun ScanScreen(onBack: () -> Unit, vm: ScanViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    ScreenScaffold("3-Second Scan", onBack, subtitle = "Positions ${s.positions} · ${s.correctTotal}/${s.questionTotal} correct") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val hide = s.phase == ScanPhase.QUIZ || (s.phase == ScanPhase.LOADING && s.questions.isEmpty() && s.secondsLeft == 0 && s.puzzle != null)
            val overlay = when (s.phase) {
                ScanPhase.REVEAL, ScanPhase.DONE -> s.focused?.highlights?.toOverlay() ?: s.scan?.overlay() ?: com.chesscoachy.ui.board.BoardOverlay.EMPTY
                else -> com.chesscoachy.ui.board.BoardOverlay.EMPTY
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (s.phase) {
                    ScanPhase.SHOW -> { Pill("MEMORISE · ${s.secondsLeft}s", Coach.Tense, filled = true); Text("${s.orientation.label} to move. Read the story!", style = MaterialTheme.typography.bodyMedium) }
                    ScanPhase.QUIZ -> Pill("QUESTION ${s.index + 1}/${s.questions.size}", Coach.Forcing, filled = true)
                    ScanPhase.REVEAL -> Pill("A 2000's SCAN", Coach.Golden, filled = true)
                    ScanPhase.PLAY -> Pill("NOW PLAY THE BEST MOVE", Coach.Golden, filled = true)
                    ScanPhase.DONE -> Pill(if (s.playCorrect == true) "SOLVED" else "MISSED", if (s.playCorrect == true) Coach.Good else Coach.Bad, filled = true)
                    ScanPhase.LOADING -> { CircularProgressIndicator(Modifier.padding(4.dp)); Text("Thinking…") }
                }
            }
            if (s.fen.isNotEmpty()) {
                ChessBoard(
                    fen = s.fen,
                    orientation = s.orientation,
                    interactive = s.phase == ScanPhase.PLAY,
                    lastMove = if (hide) null else s.lastMove,
                    hidePieces = hide,
                    overlay = overlay,
                    onSquareTap = if (s.phase == ScanPhase.QUIZ) vm::tapSquare else null,
                    onMove = vm::play,
                )
            }
            when (s.phase) {
                ScanPhase.QUIZ -> {
                    val q = s.questions.getOrNull(s.index)
                    if (q != null) SectionCard {
                        Text(q.text, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        if (q is ScanQuestion.ChoiceQ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                q.options.forEachIndexed { i, o -> FilledTonalButton(onClick = { vm.choose(i) }, modifier = Modifier.weight(1f)) { Text(o) } }
                            }
                        } else Text("Tap the square on the (empty) board — from memory.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FeedbackBanner(s.flash?.let { if (it) "✓ Correct" else "✗ Not quite" }, if (s.flash == true) Coach.Good else Coach.Bad)
                }
                ScanPhase.REVEAL, ScanPhase.PLAY, ScanPhase.DONE -> {
                    SectionCard {
                        Text("Your answers", style = MaterialTheme.typography.titleMedium)
                        s.answers.forEach { a ->
                            val right = when (val q = a.question) {
                                is ScanQuestion.ChoiceQ -> q.options[q.correct]
                                is ScanQuestion.SquareQ -> q.answers.joinToString { com.chesscoachy.chess.Sq.name(it) }
                            }
                            Text("${if (a.correct) "✓" else "✗"} ${a.question.text}", style = MaterialTheme.typography.bodySmall, color = if (a.correct) Coach.Good else Coach.Bad)
                            if (!a.correct) Text("   you: ${a.given} · answer: $right", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    FeedbackBanner(s.playFeedback, if (s.playCorrect == true) Coach.Good else Coach.Bad)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (s.phase == ScanPhase.REVEAL) Button(onClick = vm::startPlay, modifier = Modifier.weight(1f)) { Text("Find the best move") }
                        OutlinedButton(onClick = vm::next, modifier = Modifier.weight(1f)) { Text("Next position") }
                    }
                    s.scan?.let { RadarPanel(it, focused = s.focused, onFocus = vm::focus) }
                }
                else -> Unit
            }
            Spacer(Modifier.height(24.dp).fillMaxWidth())
        }
    }
}
