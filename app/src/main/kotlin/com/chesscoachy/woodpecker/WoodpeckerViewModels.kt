package com.chesscoachy.woodpecker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.Rules
import com.chesscoachy.coach.PuzzleSession
import com.chesscoachy.data.content.ContentRepository
import com.chesscoachy.data.content.Puzzle
import com.chesscoachy.data.content.WoodpeckerSet
import com.chesscoachy.data.db.WoodpeckerResult
import com.chesscoachy.data.repo.Module
import com.chesscoachy.data.repo.TrainingRepository
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.data.srs.Sm2
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

object WoodpeckerPlan {
    private val targets = listOf(30_000L, 20_000L, 12_000L, 8_000L, 5_000L, 3_000L)
    fun targetMs(cycle: Int): Long = targets[(cycle - 1).coerceIn(0, targets.lastIndex)]
}

data class CycleStats(val cycle: Int, val done: Int, val correct: Int, val avgMs: Long)
data class SetSummary(val set: WoodpeckerSet, val cycles: List<CycleStats>) {
    val currentCycle: Int get() = cycles.lastOrNull()?.let { if (it.done >= set.puzzles.size) it.cycle + 1 else it.cycle } ?: 1
}

@HiltViewModel
class WoodpeckerListViewModel @Inject constructor(
    private val content: ContentRepository,
    private val repo: TrainingRepository,
) : ViewModel() {
    private val _s = MutableStateFlow<List<SetSummary>>(emptyList())
    val state: StateFlow<List<SetSummary>> = _s

    fun refresh() = viewModelScope.launch {
        _s.value = content.woodpeckerSets().map { set ->
            val results = repo.woodpeckerAll(set.id).first()
            val cycles = results.groupBy { it.cycle }.toSortedMap().map { (c, rs) ->
                CycleStats(c, rs.size, rs.count { it.correct }, if (rs.isEmpty()) 0 else rs.sumOf { it.timeMs } / rs.size)
            }
            SetSummary(set, cycles)
        }
    }

    fun reset(setId: String) = viewModelScope.launch { repo.woodpeckerReset(setId); refresh() }
}

data class RunState(
    val set: WoodpeckerSet? = null,
    val cycle: Int = 1,
    val index: Int = 0,
    val puzzle: Puzzle? = null,
    val fen: String = "",
    val orientation: PColor = PColor.WHITE,
    val lastMove: Mv? = null,
    val elapsedMs: Long = 0,
    val targetMs: Long = 30_000,
    val feedback: String? = null,
    val status: Boolean? = null,
    val hint: Mv? = null,
    val solvedThisCycle: Int = 0,
    val doneThisCycle: Int = 0,
    val cycleComplete: Boolean = false,
    val interactive: Boolean = false,
    val hints: List<com.chesscoachy.common.Hint> = emptyList(),
    val hintsUsed: Int = 0,
    val replay: List<com.chesscoachy.common.LinePos> = emptyList(),
    val replayIndex: Int = 0,
)

@HiltViewModel
class WoodpeckerRunViewModel @Inject constructor(
    private val content: ContentRepository,
    private val repo: TrainingRepository,
    private val scheduler: com.chesscoachy.engine.EngineScheduler,
) : ViewModel() {
    private val _s = MutableStateFlow(RunState())
    val state: StateFlow<RunState> = _s
    private var session: PuzzleSession? = null
    private var started = 0L
    private var timer: Job? = null
    private var failed = false
    private var assisted = false

    private fun hintsFor(ses: PuzzleSession, p: Puzzle) = ses.expected?.let { com.chesscoachy.common.PuzzleHints.forMove(ses.fen, it, p.themes) } ?: emptyList()

    fun hint() = _s.update { it.copy(hintsUsed = (it.hintsUsed + 1).coerceAtMost(it.hints.size)) }.also { assisted = true }

    fun replayTo(i: Int) = _s.update { it.copy(replayIndex = i.coerceIn(0, (it.replay.size - 1).coerceAtLeast(0))) }

    fun open(setId: String) = viewModelScope.launch {
        val set = content.woodpeckerSets().firstOrNull { it.id == setId } ?: return@launch
        var cycle = repo.woodpeckerMaxCycle(setId)
        var results = repo.woodpeckerCycle(setId, cycle)
        if (results.size >= set.puzzles.size) { cycle += 1; results = emptyList() }
        val doneIds = results.map { it.puzzleId }.toSet()
        val idx = set.puzzles.indexOfFirst { it.id !in doneIds }.coerceAtLeast(0)
        _s.update { it.copy(set = set, cycle = cycle, targetMs = WoodpeckerPlan.targetMs(cycle), solvedThisCycle = results.count { r -> r.correct }, doneThisCycle = results.size) }
        load(idx)
    }

    private fun load(i: Int) {
        val set = _s.value.set ?: return
        val p = set.puzzles.getOrNull(i) ?: run { _s.update { it.copy(cycleComplete = true) }; return }
        val ses = PuzzleSession(p.startFen, p.solution)
        session = ses
        failed = false
        assisted = false
        _s.update { it.copy(index = i, puzzle = p, fen = p.fen, orientation = Rules.sideToMove(p.startFen), lastMove = null, feedback = null, status = null, hint = null, interactive = false, elapsedMs = 0,
            hints = hintsFor(ses, p), hintsUsed = 0, replay = emptyList()) }
        viewModelScope.launch {
            delay(450)
            _s.update { it.copy(fen = p.startFen, lastMove = p.setupMove, interactive = true) }
            started = System.currentTimeMillis()
            timer?.cancel()
            timer = launch { while (isActive) { _s.update { it.copy(elapsedMs = System.currentTimeMillis() - started) }; delay(500) } }
        }
    }

    fun move(mv: Mv) {
        val ses = session ?: return
        if (!_s.value.interactive) return
        when (val o = ses.tryMove(mv)) {
            is PuzzleSession.Outcome.Correct -> {
                _s.update { it.copy(fen = ses.fen, lastMove = mv, hint = null) }
                if (o.solved) finish() else viewModelScope.launch {
                    _s.update { it.copy(interactive = false) }
                    delay(300); ses.applyReply()
                    val pz = _s.value.puzzle
                    _s.update { it.copy(fen = ses.fen, lastMove = ses.lastMove, interactive = true, hints = if (pz != null) hintsFor(ses, pz) else emptyList(), hintsUsed = 0) }
                }
            }
            is PuzzleSession.Outcome.Wrong -> {
                val fen = ses.fen
                viewModelScope.launch {
                    _s.update { it.copy(interactive = false) }
                    if (!failed && com.chesscoachy.engine.EngineChecks.alsoWins(scheduler, fen, mv, o.expected)) {
                        _s.update { it.copy(fen = Rules.play(fen, mv) ?: fen, lastMove = mv) }
                        finish()
                        _s.update { it.copy(feedback = "✓ Also wins (engine-checked)! The pattern line was ${Rules.san(fen, o.expected)} — replay it with ◀ ▶.") }
                    } else {
                        failed = true
                        _s.update { it.copy(feedback = "✗ Missed. Play the arrow to finish the pattern.", status = false, hint = o.expected, interactive = true) }
                    }
                }
            }
            PuzzleSession.Outcome.Illegal -> Unit
        }
    }

    private fun finish() {
        timer?.cancel()
        val s = _s.value
        val p = s.puzzle ?: return
        val set = s.set ?: return
        val t = System.currentTimeMillis() - started
        val ok = !failed && !assisted
        val fast = t <= s.targetMs
        _s.update {
            it.copy(
                interactive = false, status = ok,
                replay = com.chesscoachy.common.Lines.build(p.fen, p.moves.map(Mv::fromUci)), replayIndex = 1,
                feedback = when {
                    !failed && assisted -> "Solved with hints — it counts as a miss so the pattern comes back. Replay it with ◀ ▶."
                    ok && fast -> "✓ ${t / 1000.0}s — under the ${s.targetMs / 1000}s target"
                    ok -> "✓ but ${t / 1000.0}s — target ${s.targetMs / 1000}s. Again next cycle, faster."
                    else -> "Pattern: ${p.themes.filter { th -> th !in setOf("short", "long", "middlegame", "endgame", "crushing", "advantage", "oneMove", "veryLong") }.joinToString()}"
                },
                solvedThisCycle = it.solvedThisCycle + if (ok) 1 else 0, doneThisCycle = it.doneThisCycle + 1,
            )
        }
        viewModelScope.launch {
            repo.woodpeckerResult(WoodpeckerResult(set.id, p.id, s.cycle, ok, t, System.currentTimeMillis()))
            val bs = Blindspot.fromThemes(p.themes)
            repo.record(Module.WOODPECKER, p.id, ok, t, if (ok) null else bs)
            if (!ok) repo.addMistake("wp:${p.id}", bs, p.startFen, p.solution.map { it.uci }, "Woodpecker pattern", p.themes.joinToString(), Module.WOODPECKER)
            else if (!fast) Unit
        }
    }

    fun next() = load(_s.value.index + 1)

    fun nextCycle() {
        val s = _s.value
        _s.update { it.copy(cycle = s.cycle + 1, targetMs = WoodpeckerPlan.targetMs(s.cycle + 1), cycleComplete = false, solvedThisCycle = 0, doneThisCycle = 0) }
        load(0)
    }

    @Suppress("unused") private val day = Sm2.DAY_MS
}
