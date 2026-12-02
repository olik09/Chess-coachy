package com.chesscoachy.funnel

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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.chess.EvalMath
import com.chesscoachy.common.FeedbackBanner
import com.chesscoachy.common.HintLadder
import com.chesscoachy.common.overlayUpTo
import com.chesscoachy.common.Pill
import com.chesscoachy.common.RadarPanel
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.common.overlay
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.theme.Coach

@Composable
fun FunnelScreen(onBack: () -> Unit, onAnalyze: (String) -> Unit = {}, vm: FunnelViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    ScreenScaffold("Thought Funnel", onBack, subtitle = "${s.solved}/${s.total} good decisions") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StepHeader(s.step)
            if (s.waitingEngine) LinearProgressIndicator(Modifier.padding(vertical = 2.dp))
            val overlay = when (s.step) {
                FunnelStep.THREAT -> s.threat?.takeIf { s.threatVerdict != null }?.let { BoardOverlay(arrows = listOf(Arrow(it.move.from, it.move.to, Coach.Threat, dashed = true))) } ?: BoardOverlay.EMPTY
                FunnelStep.CANDIDATES, FunnelStep.DECIDE -> BoardOverlay(
                    arrows = s.candidates.map { Arrow(it.mv.from, it.mv.to, Coach.Forcing) } +
                        (s.threat?.takeIf { it.isReal }?.let { listOf(Arrow(it.move.from, it.move.to, Coach.Threat, dashed = true)) } ?: emptyList()),
                    labels = s.candidates.mapIndexed { i, c -> c.mv.to to "${i + 1}" }.toMap(),
                )
                FunnelStep.RESULT -> s.scan?.overlay() ?: BoardOverlay.EMPTY
                else -> BoardOverlay.EMPTY
            } + (if (s.step != FunnelStep.RESULT) s.hints.overlayUpTo(s.hintsUsed) else BoardOverlay.EMPTY)
            if (s.boardFen.isNotEmpty()) {
                ChessBoard(
                    fen = s.boardFen,
                    orientation = s.me,
                    lastMove = s.lastMove,
                    interactive = s.step in setOf(FunnelStep.CANDIDATES, FunnelStep.REFUTE, FunnelStep.DECIDE) && !s.waitingEngine,
                    overlay = overlay,
                    onSquareTap = if (s.step == FunnelStep.THREAT && s.threatVerdict == null) { sq -> vm.answerThreat(sq) } else null,
                    onMove = { mv ->
                        when (s.step) {
                            FunnelStep.CANDIDATES -> vm.addCandidate(mv)
                            FunnelStep.REFUTE -> vm.opponentReply(mv)
                            FunnelStep.DECIDE -> vm.finalMove(mv)
                            else -> Unit
                        }
                    },
                )
            }
            when (s.step) {
                FunnelStep.THREAT -> SectionCard {
                    Text("Step 1 · R — Opponent's intent", style = MaterialTheme.typography.titleMedium, color = Coach.Threat)
                    Text("What is ${s.me.opposite.label} threatening? If you ignored their last move, what would they play NEXT? Tap the square their piece would land on.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    if (s.threatVerdict == null) {
                        OutlinedButton(onClick = { vm.answerThreat(null) }) { Text("No real threat") }
                        HintLadder(s.hints, s.hintsUsed, vm::hint, Modifier.padding(top = 8.dp))
                    }
                    FeedbackBanner(s.threatVerdict, if (s.threatCorrect == true) Coach.Good else Coach.Bad)
                    if (s.threatVerdict != null) Button(onClick = vm::toCandidates, modifier = Modifier.padding(top = 8.dp)) { Text("Next: candidates →") }
                }
                FunnelStep.CANDIDATES -> SectionCard {
                    Text("Step 2 · D — Candidates (CCT first)", style = MaterialTheme.typography.titleMedium, color = Coach.Forcing)
                    s.threatVerdict?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text("Make 2–3 candidate moves on the board. They are NOT played — just collected.", style = MaterialTheme.typography.bodyMedium)
                    s.candidates.forEachIndexed { i, c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill("${i + 1}", Coach.Forcing, filled = true)
                            Text("  ${c.san}  ", style = MaterialTheme.typography.titleMedium)
                            Pill(c.kind, if (c.kind == "Quiet") Coach.Calm else Coach.Tense)
                            TextButton(onClick = { vm.removeCandidate(i) }) { Text("remove") }
                        }
                    }
                    FeedbackBanner(s.nudge, Coach.Tense)
                    HintLadder(s.hints, s.hintsUsed, vm::hint, Modifier.padding(top = 8.dp), tip = "A candidate is a move worth checking. Take: your checks, captures that win material, moves that create a threat, and one move that improves your worst piece.")
                    Button(onClick = vm::testCandidates, modifier = Modifier.padding(top = 8.dp)) { Text("Test my candidates →") }
                }
                FunnelStep.REFUTE -> SectionCard {
                    val c = s.candidates.getOrNull(s.refuteIndex)
                    Text("Step 3 · R — Refute yourself (${s.refuteIndex + 1}/${s.candidates.size})", style = MaterialTheme.typography.titleMedium, color = Coach.Worst)
                    Text("You played ${c?.san}. Now switch sides: play ${s.me.opposite.label}'s BEST reply.", style = MaterialTheme.typography.bodyMedium)
                    if (s.refuteMessage == null) HintLadder(s.hints, s.hintsUsed, vm::hint, Modifier.padding(top = 8.dp))
                    FeedbackBanner(s.refuteMessage, if (c?.replyCorrect == true) Coach.Good else Coach.Bad)
                    if (s.refuteMessage != null) Button(onClick = vm::nextRefute, modifier = Modifier.padding(top = 8.dp)) {
                        Text(if (s.refuteIndex + 1 < s.candidates.size) "Next candidate →" else "Compare & decide →")
                    }
                }
                FunnelStep.DECIDE -> SectionCard {
                    Text("Step 4 · Decide", style = MaterialTheme.typography.titleMedium, color = Coach.Golden)
                    s.candidates.sortedByDescending { it.evalCp ?: -99999 }.forEach { c ->
                        Text("${c.san} [${c.kind}] → ${EvalMath.formatCp(c.evalCp, null)}  (their best: ${c.bestReplySan ?: "?"})", style = MaterialTheme.typography.bodyMedium)
                    }
                    FeedbackBanner(s.missedBest, Coach.Tense)
                    Text("Now play your final move on the board.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FunnelStep.RESULT -> {
                    FeedbackBanner(s.finalVerdict, if (s.finalGood == true) Coach.Good else Coach.Bad)
                    s.diagnosis?.let { d ->
                        SectionCard {
                            Text("What you saw vs. what a 2000 asks", style = MaterialTheme.typography.titleMedium)
                            Text(d.sawText, style = MaterialTheme.typography.bodyMedium)
                            d.strongPlayerAsks.forEach { Text("→ $it", style = MaterialTheme.typography.bodyMedium, color = Coach.Forcing) }
                            Text(d.explanation, style = MaterialTheme.typography.bodySmall)
                            Pill("Blindspot: ${d.blindspot.title}", Coach.Loose, Modifier.padding(top = 6.dp))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::next, modifier = Modifier.weight(1f)) { Text("Next position") }
                        if (s.llmAvailable) OutlinedButton(onClick = vm::askLlm, modifier = Modifier.weight(1f)) { Text("Coach, explain") }
                    }
androidx.compose.material3.OutlinedButton(onClick = { onAnalyze(s.rootFen) }, modifier = Modifier.fillMaxWidth()) { androidx.compose.material3.Text("🔍 Analyze with Stockfish") }
                    s.llmText?.let { SectionCard { Text(it, style = MaterialTheme.typography.bodyMedium) } }
                    s.scan?.let { RadarPanel(it) }
                }
                FunnelStep.LOADING -> Text("Loading position…")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StepHeader(step: FunnelStep) {
    val steps = listOf(FunnelStep.THREAT to "Threat", FunnelStep.CANDIDATES to "Candidates", FunnelStep.REFUTE to "Refute", FunnelStep.DECIDE to "Decide")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEach { (st, label) ->
            val active = step == st
            val done = step.ordinal > st.ordinal
            AssistChip(onClick = {}, label = { Text((if (done) "✓ " else "") + label) }, enabled = active || done)
        }
    }
}
