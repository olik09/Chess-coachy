package com.chesscoachy.tournament

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.EvalMath
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.START_FEN
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.chess.analysis.Temperature
import com.chesscoachy.coach.MoveDiagnosis
import com.chesscoachy.coach.ThoughtProcessCoach
import com.chesscoachy.coach.llm.LlmCoach
import com.chesscoachy.data.db.GameRecord
import com.chesscoachy.data.repo.Module
import com.chesscoachy.data.repo.TrainingRepository
import com.chesscoachy.engine.Analysis
import com.chesscoachy.engine.EnginePriority
import com.chesscoachy.engine.EngineScheduler
import com.chesscoachy.engine.ThreatProbe
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class TurningPoint(
    val ply: Int,
    val fenBefore: String,
    val played: Mv,
    val best: Mv?,
    val refutation: Mv?,
    val winLoss: Double,
    val thinkMs: Long,
    val clockMs: Long,
    val temperature: Temperature,
    val diagnosis: MoveDiagnosis,
    val timeVerdict: String,
)

data class MoveTime(val moveNo: Int, val ms: Long, val temperature: Temperature, val loss: Double)

data class AuditState(
    val game: GameRecord? = null,
    val progress: Float = 0f,
    val done: Boolean = false,
    val accuracy: Double? = null,
    val winCurve: List<Double> = emptyList(),
    val turningPoints: List<TurningPoint> = emptyList(),
    val times: List<MoveTime> = emptyList(),
    val timeSummary: List<String> = emptyList(),
    val selected: Int = 0,
    val llmAvailable: Boolean = false,
    val llmText: String? = null,
    val error: String? = null,
    /** Full game for ◀ ▶ replay: index 0 = start, index i = after ply i-1. */
    val line: List<com.chesscoachy.common.LinePos> = emptyList(),
    val navIndex: Int = 0,
    /** Engine best move in the position at each line index. */
    val bestAt: List<Mv?> = emptyList(),
    val whiteEval: List<Int> = emptyList(),
    /** Coach comment for the move that LEADS to line index i (keyed by i). */
    val comments: Map<Int, String> = emptyMap(),
    val userColor: PColor = PColor.WHITE,
)

@HiltViewModel
class AuditViewModel @Inject constructor(
    private val repo: TrainingRepository,
    private val scheduler: EngineScheduler,
    private val threatProbe: ThreatProbe,
    private val llm: LlmCoach,
) : ViewModel() {
    private val _s = MutableStateFlow(AuditState())
    val state: StateFlow<AuditState> = _s
    private var loaded = -1L

    fun load(id: Long) {
        if (loaded == id) return
        loaded = id
        viewModelScope.launch {
            val g = repo.game(id) ?: run { _s.update { it.copy(error = "Game not found") }; return@launch }
            _s.update { it.copy(game = g, llmAvailable = llm.available()) }
            runCatching { audit(g) }.onFailure { e -> _s.update { it.copy(error = e.message, done = true) } }
        }
    }

    private suspend fun audit(g: GameRecord) {
        val moves = g.uciMoves.split(" ").filter { it.length >= 4 }.map(Mv::fromUci)
        val fens = mutableListOf(START_FEN)
        moves.forEach { fens += Rules.play(fens.last(), it) ?: return }
        val user = if (g.userColor == "white") PColor.WHITE else PColor.BLACK
        val times = g.moveTimesMs.split(",").mapNotNull { it.toLongOrNull() }
        val clocks = g.clockAfterMs.split(",").mapNotNull { it.toLongOrNull() }

        // One analysis per position, reused as "before" for ply i and "after" for ply i-1.
        val analyses = ArrayList<Analysis?>()
        fens.forEachIndexed { i, fen ->
            val a = if (Rules.isCheckmate(fen) || Rules.isStalemate(fen)) null
            else runCatching { scheduler.analyze(fen, depth = 10, multiPv = 2, priority = EnginePriority.COACH) }.getOrNull()
            analyses += a
            _s.update { it.copy(progress = (i + 1f) / fens.size * 0.85f) }
        }

        fun scoreFor(i: Int, side: PColor): Int {
            val fen = fens[i]
            val toMove = Rules.sideToMove(fen)
            val raw = when {
                Rules.isCheckmate(fen) -> -10000
                Rules.isStalemate(fen) -> 0
                else -> analyses[i]?.best?.score ?: 0
            }
            return if (toMove == side) raw else -raw
        }

        val whiteCurve = fens.indices.map { EvalMath.winPercent(scoreFor(it, PColor.WHITE)) }
        val losses = mutableListOf<Triple<Int, Double, Int>>() // ply, winLoss, cpLoss
        val moveTimes = mutableListOf<MoveTime>()
        val accs = mutableListOf<Double>()
        val temps = HashMap<Int, Temperature>()
        for (i in moves.indices) {
            if (Rules.sideToMove(fens[i]) != user) continue
            val before = scoreFor(i, user)
            val after = scoreFor(i + 1, user)
            val wl = EvalMath.winPercent(before) - EvalMath.winPercent(after)
            accs += EvalMath.moveAccuracy(EvalMath.winPercent(before), EvalMath.winPercent(after))
            losses += Triple(i, wl, before - after)
            val report = withContext(Dispatchers.Default) { BoardAnalyzer.analyze(fens[i]) }
            val temp = ThoughtProcessCoach.refineTemperature(report, analyses[i]).first
            temps[i] = temp
            moveTimes += MoveTime(i / 2 + 1, times.getOrElse(i) { 0 }, temp, wl)
        }
        val accuracy = if (accs.isEmpty()) null else accs.average()

        // Tags and comments for the ◀ ▶ replay.
        val lossByPly = losses.associate { it.first to it.second }
        val bestAt = fens.indices.map { i -> analyses[i]?.best?.move?.let(Mv::fromUci) }
        val tagFor: (Int) -> com.chesscoachy.common.MoveTag? = { ply ->
            lossByPly[ply]?.let { wl ->
                when {
                    wl >= 20 -> com.chesscoachy.common.MoveTag.BLUNDER
                    wl >= 10 -> com.chesscoachy.common.MoveTag.MISTAKE
                    wl >= 5 -> com.chesscoachy.common.MoveTag.INACCURACY
                    bestAt[ply] == moves[ply] -> com.chesscoachy.common.MoveTag.BEST
                    else -> com.chesscoachy.common.MoveTag.GOOD
                }
            }
        }
        val line = com.chesscoachy.common.Lines.build(START_FEN, moves, tagFor)
        val comments = HashMap<Int, String>()
        losses.forEach { (ply, wl, _) ->
            val best = bestAt[ply]
            val bestSan = best?.let { runCatching { Rules.san(fens[ply], it) }.getOrNull() }
            val playedSan = runCatching { Rules.san(fens[ply], moves[ply]) }.getOrDefault("")
            val temp = temps[ply]
            val think = times.getOrElse(ply) { 0 }
            comments[ply + 1] = when {
                wl >= 5 -> "You played $playedSan (${think / 1000}s, ${temp?.label?.lowercase() ?: "?"} position) and lost ${wl.toInt()}% winning chances. Better was $bestSan (green arrow). Go back one move (◀) and look for it yourself first."
                best == moves[ply] -> "$playedSan — the engine's top choice. Well played."
                else -> "$playedSan — fine (${think / 1000}s). The engine slightly preferred $bestSan."
            }
        }
        _s.update { it.copy(line = line, bestAt = bestAt, whiteEval = fens.indices.map { i -> scoreFor(i, PColor.WHITE) }, comments = comments, userColor = user, navIndex = 0) }

        val tpPlies = losses.filter { it.second >= 8.0 }.sortedByDescending { it.second }.take(3).sortedBy { it.first }
        val tps = tpPlies.mapNotNull { (ply, wl, _) ->
            val a = analyses[ply] ?: return@mapNotNull null
            val after = analyses[ply + 1] ?: Analysis(fens[ply + 1], emptyList(), null)
            val threat = runCatching { threatProbe.probe(fens[ply], depth = 10) }.getOrNull()
            val think = times.getOrElse(ply) { 0 }
            val clockBefore = (clocks.getOrElse(ply) { 0 } - 3_000 + think).coerceAtLeast(0)
            val diag = ThoughtProcessCoach.diagnose(fens[ply], moves[ply], a, after, threat, clockBefore, think)
            val temp = temps[ply] ?: Temperature.TENSE
            val tv = when {
                temp == Temperature.CRITICAL && think < 5_000 -> "You spent ${think / 1000}s on a CRITICAL move. This is exactly where your banked time belongs (15–30 s)."
                temp == Temperature.CALM && think > 20_000 -> "You spent ${think / 1000}s on a CALM move: the time was spent, but in the wrong place."
                clockBefore < 20_000 -> "Only ${clockBefore / 1000}s left on your clock: the mistake started earlier, when time was wasted."
                else -> "Time spent: ${think / 1000}s on a ${temp.label.lowercase()} position (budget: ${temp.budgetHint.substringAfter(": ")})."
            }
            TurningPoint(ply, fens[ply], moves[ply], a.best?.move?.let(Mv::fromUci), after.best?.move?.let(Mv::fromUci), wl, think, clockBefore, temp, diag, tv)
        }

        val summary = mutableListOf<String>()
        val userTimes = moveTimes
        val sinks = userTimes.count { it.temperature == Temperature.CALM && it.ms > 20_000 }
        val rushed = userTimes.count { it.temperature == Temperature.CRITICAL && it.ms < 4_000 }
        val critical = userTimes.count { it.temperature == Temperature.CRITICAL }
        summary += "Critical moves: $critical — rushed (< 4 s): $rushed."
        summary += "Calm moves over 20 s: $sinks."
        val avgCalm = userTimes.filter { it.temperature == Temperature.CALM }.map { it.ms }.average().takeIf { !it.isNaN() }
        val avgCrit = userTimes.filter { it.temperature == Temperature.CRITICAL }.map { it.ms }.average().takeIf { !it.isNaN() }
        if (avgCalm != null && avgCrit != null) summary += "Average time — calm: ${"%.1f".format(avgCalm / 1000)} s, critical: ${"%.1f".format(avgCrit / 1000)} s. ${if (avgCrit > avgCalm * 1.5) "✓ You spent time where it mattered." else "✗ Your clock didn't follow the Thermometer."}"

        _s.update { it.copy(progress = 1f, done = true, accuracy = accuracy, winCurve = whiteCurve, turningPoints = tps, times = moveTimes, timeSummary = summary) }

        val json = buildString {
            append("{\"accuracy\":").append(accuracy ?: 0.0).append(",\"turningPoints\":[")
            append(tps.joinToString(",") { "{\"ply\":${it.ply},\"blindspot\":\"${it.diagnosis.blindspot.name}\"}" })
            append("]}")
        }
        repo.setAudit(g.id, json, accuracy)
        tps.forEach { tp ->
            val sol = analyses[tp.ply]?.best?.pv?.take(3) ?: return@forEach
            repo.addMistake("game:${g.id}:${tp.ply}", tp.diagnosis.blindspot, tp.fenBefore, sol, "Turning point vs ${g.botName}: find the move a 2000 plays.", tp.diagnosis.explanation, Module.TOURNAMENT)
            repo.record(Module.TOURNAMENT, "tp:${g.id}:${tp.ply}", false, tp.thinkMs, tp.diagnosis.blindspot)
        }
        if (sinks > 0) repo.record(Module.TOURNAMENT, "sinks:${g.id}", false, 0, com.chesscoachy.data.srs.Blindspot.TIME_SINK)
    }

    fun select(i: Int) = _s.update { st -> st.copy(selected = i, llmText = null, navIndex = st.turningPoints.getOrNull(i)?.ply ?: st.navIndex) }

    fun nav(i: Int) = _s.update { it.copy(navIndex = i.coerceIn(0, (it.line.size - 1).coerceAtLeast(0))) }

    /** Jump to the position before your next mistake (?! ? ??) after the current index. */
    fun nextMistake() = _s.update { st ->
        val next = st.line.indices.firstOrNull { i -> i > st.navIndex + 1 && st.line[i].tag?.let { t -> t.ordinal >= com.chesscoachy.common.MoveTag.INACCURACY.ordinal } == true }
        if (next == null) st else st.copy(navIndex = next - 1)
    }

    fun askLlm() {
        val s = _s.value
        val tp = s.turningPoints.getOrNull(s.selected) ?: return
        viewModelScope.launch {
            _s.update { it.copy(llmText = "…") }
            val facts = buildString {
                appendLine("FEN: ${tp.fenBefore}")
                appendLine("Player played ${tp.diagnosis.playedSan}; engine best ${tp.diagnosis.bestSan}; refutation ${tp.diagnosis.refutationSan}.")
                appendLine("Win chance lost: ${"%.0f".format(tp.winLoss)}%. Blindspot: ${tp.diagnosis.blindspot.title}.")
                appendLine("Thermometer: ${tp.temperature.label}. ${tp.timeVerdict}")
                tp.diagnosis.strongPlayerAsks.forEach { appendLine("Strong player asks: $it") }
            }
            val r = llm.explain(facts)
            _s.update { it.copy(llmText = r.getOrElse { e -> "Coach unavailable: ${e.message}" }) }
        }
    }
}
