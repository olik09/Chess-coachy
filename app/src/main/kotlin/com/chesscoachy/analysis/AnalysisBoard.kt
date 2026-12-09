package com.chesscoachy.analysis

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.EvalMath
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.START_FEN
import com.chesscoachy.common.LinePos
import com.chesscoachy.common.Lines
import com.chesscoachy.common.MoveList
import com.chesscoachy.common.NavigatorBar
import com.chesscoachy.common.Pill
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.engine.EnginePriority
import com.chesscoachy.engine.EngineScheduler
import com.chesscoachy.engine.PvLine
import com.chesscoachy.engine.Threat
import com.chesscoachy.engine.ThreatProbe
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.theme.Coach
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** FEN <-> route-safe text. */
object FenArg {
    fun encode(fen: String) = fen.replace("/", "~").replace(" ", "_")
    fun decode(s: String) = s.replace("~", "/").replace("_", " ")
}

data class AnalysisUi(
    val startFen: String = START_FEN,
    val moves: List<Mv> = emptyList(),
    val line: List<LinePos> = listOf(LinePos(START_FEN)),
    val index: Int = 0,
    val lines: List<PvLine> = emptyList(),
    val depth: Int = 0,
    val thinking: Boolean = false,
    val orientation: PColor = PColor.WHITE,
    val showArrows: Boolean = true,
    val threat: Threat? = null,
    val threatBusy: Boolean = false,
) {
    val fen: String get() = line.getOrNull(index)?.fen ?: startFen
}

/**
 * Live Stockfish analysis: the real engine searches the current position continuously
 * (deeper and deeper, top 3 lines) and restarts whenever the position changes.
 */
@HiltViewModel
class AnalysisViewModel @Inject constructor(
    private val scheduler: EngineScheduler,
    private val threatProbe: ThreatProbe,
) : ViewModel() {
    private val _s = MutableStateFlow(AnalysisUi())
    val state: StateFlow<AnalysisUi> = _s
    private var job: Job? = null
    private var started = false

    /** Opens at [fen] (index 0); [moves], if given, are loaded so the user can step forward through them. */
    fun start(fen: String, moves: List<Mv> = emptyList()) {
        if (started) return
        started = true
        val ok = runCatching { Rules.legalMoves(fen) }.isSuccess
        val f = if (ok) fen else START_FEN
        val line = if (ok && moves.isNotEmpty()) Lines.build(f, moves) else listOf(LinePos(f))
        _s.value = AnalysisUi(startFen = f, moves = line.drop(1).mapNotNull { it.lastMove }, line = line, orientation = Rules.sideToMove(f))
        analyse()
    }

    private fun analyse(deep: Boolean = false) {
        job?.cancel()
        val fen = _s.value.fen
        _s.update { it.copy(lines = emptyList(), depth = 0, thinking = true, threat = null) }
        if (Rules.legalMoves(fen).isEmpty()) { _s.update { it.copy(thinking = false) }; return }
        job = viewModelScope.launch {
            val final = runCatching {
                scheduler.run(EnginePriority.COACH) { e ->
                    e.analyze(fen, depth = if (deep) 30 else 22, movetimeMs = if (deep) 20_000 else 5_000, multiPv = 3) { a ->
                        _s.update { st -> if (st.fen == fen) st.copy(lines = a.lines, depth = a.lines.minOfOrNull { it.depth } ?: 0) else st }
                    }
                }
            }
            val done = final.getOrNull()
            _s.update { st ->
                if (st.fen != fen) st
                else if (done != null && done.lines.isNotEmpty()) st.copy(thinking = false, lines = done.lines, depth = done.lines.minOf { it.depth })
                else st.copy(thinking = false)
            }
        }
    }

    fun move(mv: Mv) {
        val s = _s.value
        val kept = s.moves.take(s.index)
        val newMoves = if (s.moves.getOrNull(s.index) == mv) s.moves else kept + mv
        val line = Lines.build(s.startFen, newMoves)
        _s.update { it.copy(moves = newMoves, line = line, index = (s.index + 1).coerceAtMost(line.lastIndex)) }
        analyse()
    }

    fun playLine(i: Int) {
        val m = _s.value.lines.getOrNull(i)?.move ?: return
        move(Mv.fromUci(m))
    }

    fun nav(i: Int) {
        val s = _s.value
        val ni = i.coerceIn(0, s.line.lastIndex)
        if (ni == s.index) return
        _s.update { it.copy(index = ni) }
        analyse()
    }

    /** User asked for more: one longer search on this position only. */
    fun deeper() = analyse(deep = true)

    fun flip() = _s.update { it.copy(orientation = it.orientation.opposite) }
    fun toggleArrows() = _s.update { it.copy(showArrows = !it.showArrows) }

    /** "What would they do if it were their move?" — a null-move search by the engine. */
    fun threat() {
        val fen = _s.value.fen
        job?.cancel()
        viewModelScope.launch {
            _s.update { it.copy(threatBusy = true) }
            val t = runCatching { threatProbe.probe(fen, depth = 14) }.getOrNull()
            _s.update { it.copy(threat = t, threatBusy = false) }
            val keep = t
            analyse()
            _s.update { it.copy(threat = keep) }
        }
    }

    override fun onCleared() { job?.cancel() }
}

private fun whiteCp(fen: String, l: PvLine): Int = if (Rules.sideToMove(fen) == PColor.WHITE) l.score else -l.score

private fun fmt(fen: String, l: PvLine): String {
    val white = Rules.sideToMove(fen) == PColor.WHITE
    val mate = l.mate?.let { if (white) it else -it }
    return EvalMath.formatCp(if (white) l.cp else l.cp?.let { -it }, mate)
}

@Composable
fun AnalysisScreen(fenArg: String, onBack: () -> Unit, movesArg: String = "", vm: AnalysisViewModel = hiltViewModel()) {
    LaunchedEffect(fenArg) { vm.start(FenArg.decode(fenArg), movesArg.split(",").filter { it.length >= 4 }.map(Mv::fromUci)) }
    val s by vm.state.collectAsStateWithLifecycle()
    val fen = s.fen
    ScreenScaffold("Stockfish analysis", onBack, subtitle = "Live engine · depth ${s.depth}${if (s.thinking) " · thinking…" else ""}", actions = {
        IconButton(onClick = vm::flip) { Icon(Icons.Filled.SwapVert, "Flip board") }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val best = s.lines.firstOrNull()
            val over = androidx.compose.runtime.remember(fen) { Rules.gameOver(fen) }
            val evalText = over ?: best?.let { fmt(fen, it) } ?: "…"
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (over != null) evalText else "Eval $evalText (White's view)", if (over != null) Coach.Bad else Coach.Calm, filled = true)
                Text("${Rules.sideToMove(fen).label} to move", style = MaterialTheme.typography.labelLarge)
            }
            val whiteEval = best?.let { whiteCp(fen, it) } ?: 0
            LinearProgressIndicator(
                progress = { (EvalMath.winPercent(whiteEval) / 100.0).toFloat() },
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                color = androidx.compose.ui.graphics.Color(0xFFEDEDED), trackColor = androidx.compose.ui.graphics.Color(0xFF2B2B2B),
            )
            val arrows = if (!s.showArrows) emptyList() else s.lines.take(3).mapIndexedNotNull { i, l ->
                l.move?.let { Mv.fromUci(it) }?.let { Arrow(it.from, it.to, listOf(Coach.Good, Coach.Forcing, Coach.Worst)[i]) }
            } + listOfNotNull(s.threat?.takeIf { it.isReal }?.let { Arrow(it.move.from, it.move.to, Coach.Threat, dashed = true) })
            ChessBoard(
                fen = fen, orientation = s.orientation, lastMove = s.line.getOrNull(s.index)?.lastMove,
                interactive = true, overlay = BoardOverlay(arrows = arrows), onMove = vm::move,
            )
            NavigatorBar(s.index, s.line, vm::nav)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = s.showArrows, onClick = vm::toggleArrows, label = { Text("Best-move arrows") })
                OutlinedButton(onClick = vm::threat, enabled = !s.threatBusy) { Text(if (s.threatBusy) "Checking…" else "What do they threaten?") }
            }
            s.threat?.let { t ->
                val c = if (t.isReal) Coach.Threat else Coach.Calm
                SectionCard(color = c.copy(alpha = 0.12f)) {
                    Text(if (t.isReal) "${Rules.sideToMove(fen).opposite.label} threatens ${t.san} next move (if ${Rules.sideToMove(fen).label} ignores it) — ${t.severity.lowercase()}" else "No real threat", color = c, fontWeight = FontWeight.SemiBold)
                    Text(androidx.compose.runtime.remember(fen, t) { runCatching { com.chesscoachy.coach.MoveExplainer.threatStory(fen, t) }.getOrDefault("Line: " + t.line.joinToString(" ")) }, style = MaterialTheme.typography.bodySmall)
                }
            }
            SectionCard {
                Text("Stockfish's top lines (tap to play the first move)", style = MaterialTheme.typography.titleSmall)
                if (s.lines.isEmpty()) Text(over ?: "Thinking…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                s.lines.forEachIndexed { i, l ->
                    val san = Rules.sanLine(fen, l.pv.take(10).map(Mv::fromUci)).joinToString(" ")
                    Surface(
                        shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).clickable { vm.playLine(i) },
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
                            Text(fmt(fen, l), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = listOf(Coach.Good, Coach.Forcing, Coach.Worst)[i], modifier = Modifier.width(64.dp))
                            Text(san, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Text("Depth ${s.depth}. Stockfish 17.1 runs on your phone; it stops after a few seconds to save battery.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                if (!s.thinking && s.lines.isNotEmpty()) OutlinedButton(onClick = vm::deeper, modifier = Modifier.padding(top = 4.dp)) { Text("Think deeper (20 s)") }
            }
            if (s.line.size > 1) MoveList(s.line, s.index, vm::nav)
            Spacer(Modifier.height(24.dp))
        }
    }
}
