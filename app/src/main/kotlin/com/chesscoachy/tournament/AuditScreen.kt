package com.chesscoachy.tournament

import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.chesscoachy.common.NavigatorBar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chesscoachy.chess.Rules
import com.chesscoachy.common.BigStat
import com.chesscoachy.common.Pill
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.common.TemperatureChip
import com.chesscoachy.common.color
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.theme.Coach

@Composable
fun AuditScreen(gameId: Long, onBack: () -> Unit, onAnalyze: (String) -> Unit = {}, vm: AuditViewModel = hiltViewModel()) {
    LaunchedEffect(gameId) { vm.load(gameId) }
    val s by vm.state.collectAsStateWithLifecycle()
    val g = s.game
    ScreenScaffold("Thought Audit", onBack, subtitle = g?.let { "${it.result} vs ${it.botName} (${it.botElo}) · ${it.endedBy}" }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!s.done) {
                Text("Stockfish is auditing your game…", style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                return@Column
            }
            s.error?.let { Text("Audit failed: $it", color = Coach.Bad) }
            if (s.line.size > 1) GameReplay(s, vm, onAnalyze)
            SectionCard {
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    BigStat(s.accuracy?.let { "${it.toInt()}%" } ?: "–", "accuracy")
                    BigStat("${s.turningPoints.size}", "turning points")
                    BigStat("${s.times.size}", "your moves")
                }
                val curve = s.winCurve
                val outline = MaterialTheme.colorScheme.outline
                if (curve.size > 1) Canvas(Modifier.fillMaxWidth().height(90.dp).padding(top = 10.dp)) {
                    drawLine(outline, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
                    val p = Path()
                    curve.forEachIndexed { i, w ->
                        val x = size.width * i / (curve.size - 1)
                        val y = size.height * (1 - w.toFloat() / 100f)
                        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    drawPath(p, Color(0xFFEDEDED), style = Stroke(4f))
                    s.turningPoints.forEach { tp ->
                        val x = size.width * tp.ply / (curve.size - 1)
                        drawCircle(Coach.Bad, 8f, Offset(x, size.height * (1 - curve[tp.ply].toFloat() / 100f)))
                    }
                }
                Text("White's winning chances through the game · red dots = your turning points", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SectionCard {
                Text("Clock vs. Thermometer", style = MaterialTheme.typography.titleMedium)
                val times = s.times
                if (times.isNotEmpty()) Canvas(Modifier.fillMaxWidth().height(110.dp).padding(vertical = 8.dp)) {
                    val max = (times.maxOf { it.ms }.coerceAtLeast(10_000)).toFloat()
                    val w = size.width / times.size
                    times.forEachIndexed { i, t ->
                        val h = size.height * (t.ms / max)
                        drawRect(t.temperature.color(), Offset(i * w + 1, size.height - h), Size((w - 2).coerceAtLeast(1f), h))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Calm", Coach.Calm); Pill("Tense", Coach.Tense); Pill("Critical", Coach.Critical)
                }
                Text("Bar height = seconds spent. Tall bars should be red, not blue.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                s.timeSummary.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
            if (s.turningPoints.isEmpty()) {
                SectionCard { Text("No turning points: you never dropped more than 8% winning chances in one move. Clean game!", style = MaterialTheme.typography.bodyMedium) }
            } else {
                Text("The 3 turning points", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.turningPoints.forEachIndexed { i, tp -> FilterChip(selected = i == s.selected, onClick = { vm.select(i) }, label = { Text("Move ${tp.ply / 2 + 1}") }) }
                }
                val tp = s.turningPoints[s.selected.coerceIn(0, s.turningPoints.lastIndex)]
                val user = Rules.sideToMove(tp.fenBefore)
                ChessBoard(
                    fen = tp.fenBefore, orientation = user, interactive = false,
                    overlay = BoardOverlay(
                        arrows = listOfNotNull(
                            Arrow(tp.played.from, tp.played.to, Coach.Bad),
                            tp.best?.let { Arrow(it.from, it.to, Coach.Good) },
                        ),
                    ),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TemperatureChip(tp.temperature)
                    Pill("−${tp.winLoss.toInt()}% win", Coach.Bad)
                    Pill("${tp.thinkMs / 1000}s used", Coach.Forcing)
                }
                SectionCard {
                    Text("What you saw", style = MaterialTheme.typography.titleMedium, color = Coach.Bad)
                    Text(tp.diagnosis.sawText, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text("What a 2000-rated player asks here", style = MaterialTheme.typography.titleMedium, color = Coach.Good)
                    tp.diagnosis.strongPlayerAsks.forEach { Text("→ $it", style = MaterialTheme.typography.bodyMedium) }
                    Spacer(Modifier.height(8.dp))
                    Text(tp.diagnosis.explanation, style = MaterialTheme.typography.bodyMedium)
                    Text(tp.timeVerdict, style = MaterialTheme.typography.bodySmall, color = Coach.Tense, modifier = Modifier.padding(top = 6.dp))
                    Pill("Blindspot: ${tp.diagnosis.blindspot.title} → added to Review", Coach.Loose, Modifier.padding(top = 8.dp))
                }
                if (s.llmAvailable) OutlinedButton(onClick = vm::askLlm) { Text("Coach, explain this moment") }
                s.llmText?.let { SectionCard { Text(it, style = MaterialTheme.typography.bodyMedium) } }
            }
            g?.let { SectionCard { Text("PGN", style = MaterialTheme.typography.titleSmall); Text(it.pgn, style = MaterialTheme.typography.bodySmall) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun GameReplay(s: AuditState, vm: AuditViewModel, onAnalyze: (String) -> Unit) {
    val i = s.navIndex.coerceIn(0, s.line.lastIndex)
    val pos = s.line[i]
    val next = s.line.getOrNull(i + 1)
    val best = s.bestAt.getOrNull(i)
    val userToMove = Rules.sideToMove(pos.fen) == s.userColor
    val nextIsMistake = next?.tag?.let { it.ordinal >= com.chesscoachy.common.MoveTag.INACCURACY.ordinal } == true
    val arrows = buildList {
        if (userToMove && best != null && next != null) add(Arrow(best.from, best.to, Coach.Good))
        if (nextIsMistake && next?.lastMove != null) add(Arrow(next.lastMove.from, next.lastMove.to, Coach.Bad, dashed = true))
    }
    SectionCard {
        Text("Replay your game", style = MaterialTheme.typography.titleMedium)
        Text("◀ ▶ step through every move. Coloured moves are your mistakes. On your turns: green = engine's best, red dashed = what you played (if it was a mistake).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val ev = s.whiteEval.getOrNull(i)
        if (ev != null) Pill("Eval ${com.chesscoachy.chess.EvalMath.formatCp(ev, null)}", Coach.Calm)
        Text(if (userToMove) "Your move here" else "Opponent to move", style = MaterialTheme.typography.labelLarge)
    }
    ChessBoard(fen = pos.fen, orientation = s.userColor, lastMove = pos.lastMove, interactive = false, overlay = BoardOverlay(arrows = arrows))
    NavigatorBar(i, s.line, vm::nav)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = vm::nextMistake) { Text("⏭ Next mistake") }
        OutlinedButton(onClick = { onAnalyze(pos.fen) }) { Text("🔍 Stockfish") }
    }
    s.comments[i]?.let { c ->
        SectionCard(color = (pos.tag?.color ?: Coach.Calm).copy(alpha = 0.12f)) {
            Text((pos.tag?.label?.let { "$it · " } ?: "") + pos.label, style = MaterialTheme.typography.titleSmall, color = pos.tag?.color ?: MaterialTheme.colorScheme.onSurface)
            Text(c, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (nextIsMistake && userToMove) {
        SectionCard(color = Coach.Tense.copy(alpha = 0.12f)) {
            Text("🧠 Your turn to think", style = MaterialTheme.typography.titleSmall, color = Coach.Tense)
            Text("In the game you played ${next?.san} here — a ${next?.tag?.label?.lowercase()}. Before pressing ▶, run RADAR: what did they threaten? What's loose? What are your checks and captures? Then compare with the green arrow.", style = MaterialTheme.typography.bodyMedium)
        }
    }
    com.chesscoachy.common.MoveList(s.line, i, vm::nav)
}
