package com.chesscoachy.learn

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.common.FeedbackBanner
import com.chesscoachy.common.HintLadder
import com.chesscoachy.common.NavigatorBar
import com.chesscoachy.common.Pill
import com.chesscoachy.common.ProgressLine
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.common.overlayUpTo
import com.chesscoachy.data.settings.LearnProgress
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.board.MarkStyle
import com.chesscoachy.ui.board.SquareMark
import com.chesscoachy.ui.theme.Coach

@Composable
fun PathScreen(onBack: () -> Unit, onLesson: (String) -> Unit, vm: PathViewModel = hiltViewModel()) {
    val p by vm.progress.collectAsStateWithLifecycle()
    val total = Curriculum.lessons.size
    val done = Curriculum.lessons.count { it.id in p.completed }
    ScreenScaffold("Learning Path", onBack, subtitle = "$done / $total lessons · from 1000 to 2000, step by step") { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Text("Your coach's plan", style = MaterialTheme.typography.titleMedium)
                    Text("Each lesson explains ONE skill with examples, then you practise it with hints until you pass ${Curriculum.PASS_PERCENT}%. Passing unlocks the next lesson. Don't skip: every skill is built on the previous one.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    ProgressLine(done / total.toFloat())
                    val cur = p.current()
                    Button(onClick = { onLesson(cur.id) }, modifier = Modifier.padding(top = 10.dp)) { Text(if (done == 0) "Start lesson 1: ${cur.title}" else "Continue: ${cur.title}") }
                }
            }
            Curriculum.stages.forEach { stage ->
                item {
                    Column(Modifier.padding(top = 8.dp)) {
                        Text("Stage ${stage.number} · ${stage.title}", style = MaterialTheme.typography.titleLarge)
                        Text(stage.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(stage.lessons) { l -> LessonRow(l, p, onLesson) }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun LessonRow(l: Lesson, p: LearnProgress, onLesson: (String) -> Unit) {
    val unlocked = p.isUnlocked(l)
    val done = l.id in p.completed
    val num = Curriculum.lessons.indexOf(l) + 1
    SectionCard(onClick = if (unlocked) ({ onLesson(l.id) }) else null, color = if (!unlocked) MaterialTheme.colorScheme.surfaceContainerLow else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(when { done -> Coach.Good; unlocked -> Coach.Forcing; else -> MaterialTheme.colorScheme.surfaceContainerHighest }), contentAlignment = Alignment.Center) {
                Text(if (done) "✓" else if (unlocked) "$num" else "🔒", color = Color(0xFF0E1014), fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(l.title, style = MaterialTheme.typography.titleMedium, color = if (unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(l.goal, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Pill(l.radar, Coach.Forcing)
                p.best[l.id]?.let { Text("best $it%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
fun LessonScreen(id: String, onBack: () -> Unit, onOpen: (String) -> Unit, vm: LessonViewModel = hiltViewModel()) {
    LaunchedEffect(id) { vm.open(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    val reps by vm.moduleReps.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val l = s.lesson ?: return
    val stage = Curriculum.stageOf(l.id)
    ScreenScaffold(l.title, onBack, subtitle = "Stage ${stage.number} · ${stage.title} · ${l.radar}") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (s.phase) {
                LessonPhase.THEORY -> Theory(l, s, vm, reps, progress, onOpen)
                LessonPhase.PRACTICE -> Practice(l, s, vm, onOpen)
                LessonPhase.RESULT -> Result(l, s, vm, onBack, onOpen)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Theory(l: Lesson, s: LessonUi, vm: LessonViewModel, reps: Int, progress: LearnProgress, onOpen: (String) -> Unit) {
    val card = l.cards.getOrNull(s.cardIndex) ?: return
    val board = s.boards.getOrNull(s.cardIndex)
    Text("🎯 Goal: ${l.goal}", style = MaterialTheme.typography.titleSmall, color = Coach.Golden)
    Pill("Lesson card ${s.cardIndex + 1} / ${l.cards.size}", Coach.Forcing, filled = true)
    Text(card.title, style = MaterialTheme.typography.headlineSmall)
    Text(card.text, style = MaterialTheme.typography.bodyLarge)
    val example = s.examples[s.cardIndex]
    if (card.example.isNotEmpty() && example != null) {
        val idx = s.exampleIndex[s.cardIndex] ?: 1
        val p = example.puzzle
        val solver = com.chesscoachy.chess.Rules.sideToMove(p.startFen)
        SectionCard(color = Coach.Forcing.copy(alpha = 0.10f)) {
            Text("Worked example · ${solver.label} to move", style = MaterialTheme.typography.titleSmall)
            Text("First try to find the idea yourself (10 seconds), then press ▶ to step through the solution and read why each move works.", style = MaterialTheme.typography.bodyMedium)
        }
        val pos = example.line[idx]
        ChessBoard(fen = pos.fen, orientation = solver, lastMove = pos.lastMove, interactive = false)
        NavigatorBar(idx, example.line, onIndex = { vm.exampleTo(s.cardIndex, it.coerceAtLeast(1)) })
        com.chesscoachy.common.WhyItWorks(p.startFen, p.solution, if (idx >= 2) idx - 2 else null, progressive = true) { vm.exampleTo(s.cardIndex, it + 2) }
    } else if (card.example.isNotEmpty()) {
        CircularProgressIndicator()
    } else if (board != null) {
        ChessBoard(fen = board.fen, orientation = board.orientation, lastMove = board.lastMove, interactive = false, overlay = board.overlay)
        board.caption?.let { SectionCard { Text("🔍 $it", style = MaterialTheme.typography.bodyMedium) } }
    } else if (card.line != null || card.fen != null) {
        CircularProgressIndicator()
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { vm.card(s.cardIndex - 1) }, enabled = s.cardIndex > 0, modifier = Modifier.weight(1f)) { Text("◀ Previous") }
        if (s.cardIndex < l.cards.size - 1) {
            Button(onClick = { vm.card(s.cardIndex + 1) }, modifier = Modifier.weight(1f)) { Text("Next ▶") }
        } else if (l.drill != null) {
            Button(onClick = vm::startPractice, modifier = Modifier.weight(1f)) { Text("Practise (${l.drillCount}) ▶") }
        }
    }
    if (s.cardIndex == l.cards.size - 1 && l.moduleRoute != null) {
        SectionCard(color = MaterialTheme.colorScheme.secondaryContainer) {
            Text("Practise in: ${l.moduleLabel}", style = MaterialTheme.typography.titleMedium)
            if (l.module != null && l.moduleReps > 0) {
                Text("Goal: ${l.moduleReps} reps · done $reps", style = MaterialTheme.typography.bodyMedium)
                ProgressLine(reps / l.moduleReps.toFloat(), Modifier.padding(vertical = 6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onOpen(l.moduleRoute) }) { Text("Open ▶") }
                val canComplete = l.drill == null && (l.module == null || reps >= l.moduleReps)
                if (l.drill == null && l.id !in progress.completed) {
                    OutlinedButton(onClick = vm::markModuleDone, enabled = canComplete) { Text(if (canComplete) "Mark lesson complete ✓" else "Complete the reps first") }
                }
            }
            if (l.id in progress.completed) Text("✓ Lesson complete", color = Coach.Good)
        }
    }
}

@Composable
private fun Practice(l: Lesson, s: LessonUi, vm: LessonViewModel, onOpen: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Question ${s.qIndex + 1} / ${l.drillCount}", Coach.Forcing, filled = true)
        Pill("Score ${"%.1f".format(s.score)}", Coach.Good)
        TextButton(onClick = vm::backToTheory) { Text("Re-read lesson") }
    }
    ProgressLine((s.qIndex) / l.drillCount.toFloat())
    val q = s.q
    if (s.loading || q == null) {
        Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(); Spacer(Modifier.width(12.dp)); Text("Finding a good position for you…") }
        return
    }
    Text(q.prompt, style = MaterialTheme.typography.titleMedium)
    val showingReplay = s.answered && s.replay.isNotEmpty()
    val fen = if (showingReplay) s.replay[s.replayIndex].fen else s.boardFen
    val last = if (showingReplay) s.replay[s.replayIndex].lastMove else s.boardLast
    val live = BoardOverlay(
        marks = s.found.map { SquareMark(it, Coach.Good, MarkStyle.FILL) } + s.wrongTaps.map { SquareMark(it, Coach.Bad, MarkStyle.FILL) },
        arrows = s.foundMoves.map { Arrow(it.from, it.to, Coach.Good) },
    )
    val overlay = when {
        s.answered && !showingReplay -> q.preOverlay + q.explainOverlay + live
        s.answered -> BoardOverlay.EMPTY
        else -> q.preOverlay + live + q.hints.overlayUpTo(s.hintsUsed)
    }
    val tapMode = !s.answered && (q.type == QType.TAP_ALL || q.type == QType.TAP_ONE)
    ChessBoard(
        fen = fen, orientation = q.orientation, lastMove = last,
        interactive = !s.answered && (q.type == QType.FIND_MOVES || q.type == QType.PLAY_LINE),
        overlay = overlay,
        onSquareTap = if (tapMode) vm::tap else null,
        onMove = vm::move,
    )
    if (showingReplay) NavigatorBar(s.replayIndex, s.replay, vm::replayTo)
    FeedbackBanner(s.feedback, if (s.answered && !s.correct) Coach.Bad else if (s.feedback?.startsWith("✗") == true) Coach.Bad else Coach.Good)
    if (q.type == QType.CHOICE && !s.answered) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            q.options.forEachIndexed { i, o -> FilledTonalButton(onClick = { vm.choose(i) }, modifier = Modifier.fillMaxWidth()) { Text(o) } }
        }
    }
    if (!s.answered) {
        HintLadder(q.hints, s.hintsUsed, vm::hint, tip = q.tip)
        TextButton(onClick = vm::giveUp) { Text("I don't know — show me") }
    } else {
        SectionCard(color = if (s.correct) Coach.Good.copy(alpha = 0.12f) else Coach.Bad.copy(alpha = 0.12f)) {
            Text(if (s.correct) "Why it's right" else "Learn from it", style = MaterialTheme.typography.titleMedium, color = if (s.correct) Coach.Good else Coach.Bad)
            Text(q.explanation, style = MaterialTheme.typography.bodyMedium)
            Text("📘 Remember: ${q.tip}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        OutlinedButton(onClick = { onOpen(com.chesscoachy.nav.Routes.analysis(q.fen)) }, modifier = Modifier.fillMaxWidth()) { Text("🔍 Check it yourself with live Stockfish") }
        Button(onClick = vm::nextQuestion, modifier = Modifier.fillMaxWidth()) { Text(if (s.qIndex + 1 >= l.drillCount) "See my result" else "Next question ▶") }
    }
}

@Composable
private fun Result(l: Lesson, s: LessonUi, vm: LessonViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    SectionCard(color = if (s.passed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
        Text(if (s.passed) "Lesson passed! ${s.percent}%" else "${s.percent}% — not yet", style = MaterialTheme.typography.headlineSmall)
        Text(
            if (s.passed) "You've got this skill. The next lesson is unlocked. Keep using it in every game: skills only stick when used."
            else "You need ${Curriculum.PASS_PERCENT}% to pass. That's normal on the first try! Re-read the lesson cards, use the hints, and try again — each attempt uses new positions.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            OutlinedButton(onClick = vm::startPractice) { Text("Practise again") }
            if (s.passed && s.nextLessonId != null) Button(onClick = { onOpen("lesson/${s.nextLessonId}") }) { Text("Next lesson ▶") }
            else if (!s.passed) Button(onClick = vm::backToTheory) { Text("Re-read lesson") }
            else Button(onClick = onBack) { Text("Back to path") }
        }
    }
    l.moduleRoute?.let { r -> OutlinedButton(onClick = { onOpen(r) }) { Text("Also practise: ${l.moduleLabel}") } }
}
