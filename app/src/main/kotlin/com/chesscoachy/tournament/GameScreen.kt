package com.chesscoachy.tournament

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.chess.PColor
import com.chesscoachy.common.FeedbackBanner
import com.chesscoachy.common.Pill
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.common.TemperatureChip
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.clock.ClockFace
import com.chesscoachy.ui.theme.Coach

@Composable
fun GameScreen(botId: String, color: String, round: Int, onBack: () -> Unit, onAudit: (Long) -> Unit, onAnalyze: (String) -> Unit = {}, vm: GameViewModel = hiltViewModel()) {
    LaunchedEffect(botId) { vm.start(botId, color, round) }
    val s by vm.state.collectAsStateWithLifecycle()
    var confirmResign by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) vm.pause()
            if (e == Lifecycle.Event.ON_START) vm.resume()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val back = { if (s.over) onBack() else confirmResign = true }
    BackHandler(enabled = !s.over) { confirmResign = true }
    ScreenScaffold("vs ${s.bot?.label ?: ""}", back, subtitle = s.bot?.personality?.title?.let { "$it · 5+3${if (round >= 0) " · Arena round ${round + 1}" else ""}" }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val botColor = s.userColor.opposite
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (s.botThinking) "${s.bot?.name} is thinking…" else s.bot?.name ?: "", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                ClockFace(if (botColor == PColor.WHITE) s.whiteMs else s.blackMs, s.running == botColor)
            }
            val replay = remember(s.over, s.moves.size) { if (s.over) com.chesscoachy.common.Lines.build(com.chesscoachy.chess.START_FEN, s.moves) else emptyList() }
            var navIndex by remember(replay.size) { mutableStateOf(replay.lastIndex.coerceAtLeast(0)) }
            val shown = replay.getOrNull(navIndex)
            ChessBoard(
                fen = shown?.fen ?: s.fen, orientation = s.userColor, lastMove = shown?.lastMove ?: s.lastMove,
                interactive = !s.over, movableColor = s.userColor,
                onMove = vm::userMove,
            )
            if (s.over && replay.size > 1) {
                com.chesscoachy.common.NavigatorBar(navIndex, replay, onIndex = { navIndex = it.coerceIn(0, replay.lastIndex) })
androidx.compose.material3.OutlinedButton(onClick = { onAnalyze(shown?.fen ?: s.fen) }, modifier = Modifier.fillMaxWidth()) { androidx.compose.material3.Text("🔍 Analyze with Stockfish") }
                Text("◀ ▶ step through the game. The Thought Audit marks your mistakes and shows the best moves.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ClockFace(if (s.userColor == PColor.WHITE) s.whiteMs else s.blackMs, s.running == s.userColor, label = "You")
                if (s.hints) s.temperature?.let { TemperatureChip(it) }
                Spacer(Modifier.weight(1f))
                if (!s.over) OutlinedButton(onClick = { confirmResign = true }) { Text("Resign") }
            }
            s.alert?.let { a ->
                FeedbackBanner(a.text, when (a.level) { AlertLevel.CRITICAL -> Coach.Critical; AlertLevel.WARN -> Coach.Tense; AlertLevel.INFO -> Coach.Calm })
            }
            if (s.over) {
                SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(s.resultText ?: "", style = MaterialTheme.typography.titleLarge)
                    s.ratingDelta?.let { Text("Training rating ${if (it >= 0) "+" else ""}$it", color = if (it >= 0) Coach.Good else Coach.Bad) }
                    Text("Now the most valuable part: find the 3 turning points and what you should have asked yourself.", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { s.gameId?.let(onAudit) }, enabled = s.gameId != null) { Text("Thought Audit") }
                        OutlinedButton(onClick = onBack) { Text("Lobby") }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                s.sanMoves.chunked(2).forEachIndexed { i, pair ->
                    Pill("${i + 1}. ${pair.joinToString(" ")}", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.padding(end = 4.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmResign) AlertDialog(
        onDismissRequest = { confirmResign = false },
        title = { Text("Resign?") },
        text = { Text("The game will count as a loss.") },
        confirmButton = { TextButton(onClick = { confirmResign = false; vm.resign() }) { Text("Resign") } },
        dismissButton = { TextButton(onClick = { confirmResign = false }) { Text("Keep playing") } },
    )
}
