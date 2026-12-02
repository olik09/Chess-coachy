package com.chesscoachy.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.Rules
import com.chesscoachy.coach.PuzzleSession
import com.chesscoachy.data.content.ContentRepository
import com.chesscoachy.data.db.BlindspotCount
import com.chesscoachy.data.db.SrsCard
import com.chesscoachy.data.repo.Module
import com.chesscoachy.data.repo.TrainingRepository
import com.chesscoachy.data.settings.SettingsRepository
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.data.srs.Sm2
import com.chesscoachy.engine.EngineScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One item to solve: an SRS card or a rated puzzle. */
data class SolveItem(
    val id: String,
    val fenBeforeSetup: String?,
    val setupMove: Mv?,
    val fen: String,
    val solution: List<Mv>,
    val prompt: String,
    val explanation: String,
    val rating: Int?,
    val blindspot: Blindspot,
    val card: SrsCard? = null,
    /** Engine-graded items accept any move within 40 cp of the best on the first move. */
    val flexible: Boolean = false,
)

data class SolveState(
    val mode: String = "",
    val queue: List<SolveItem> = emptyList(),
    val index: Int = 0,
    val fen: String = "",
    val orientation: PColor = PColor.WHITE,
    val lastMove: Mv? = null,
    val interactive: Boolean = false,
    val feedback: String? = null,
    val status: Boolean? = null,
    val hint: Mv? = null,
    val elapsedMs: Long = 0,
    val solved: Int = 0,
    val finished: Boolean = false,
    val ratingDelta: Int? = null,
    val busy: Boolean = false,
    val hints: List<com.chesscoachy.common.Hint> = emptyList(),
    val hintsUsed: Int = 0,
    val replay: List<com.chesscoachy.common.LinePos> = emptyList(),
    val replayIndex: Int = 0,
) {
    val item: SolveItem? get() = queue.getOrNull(index)
}

@HiltViewModel
class SolveViewModel @Inject constructor(
    private val repo: TrainingRepository,
    private val content: ContentRepository,
    private val settings: SettingsRepository,
    private val scheduler: EngineScheduler,
) : ViewModel() {
    private val _s = MutableStateFlow(SolveState())
    val state: StateFlow<SolveState> = _s
    val blindspots: StateFlow<List<BlindspotCount>> = repo.blindspotCounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    private var session: PuzzleSession? = null
    private var started = 0L
    private var timer: Job? = null
    private var failed = false
    private var assisted = false

    private fun hintsFor(ses: PuzzleSession, item: SolveItem) =
        ses.expected?.let { com.chesscoachy.common.PuzzleHints.forMove(ses.fen, it, item.explanation.split(", ", " ")) } ?: emptyList()

    fun hint() { assisted = true; _s.update { it.copy(hintsUsed = (it.hintsUsed + 1).coerceAtMost(it.hints.size)) } }

    fun replayTo(i: Int) = _s.update { it.copy(replayIndex = i.coerceIn(0, (it.replay.size - 1).coerceAtLeast(0))) }

    fun startReview(blindspot: Blindspot? = null) = viewModelScope.launch {
        val cards = if (blindspot == null) repo.dueCards(30) else repo.cardsFor(blindspot)
        val items = cards.mapNotNull { c ->
            val sol = c.solution.split(" ").filter { it.length >= 4 }.map(Mv::fromUci)
            if (sol.isEmpty()) return@mapNotNull null
            val bs = runCatching { Blindspot.valueOf(c.blindspot) }.getOrDefault(Blindspot.CALCULATION)
            SolveItem(c.id, null, null, c.fen, sol, c.prompt, c.explanation, null, bs, c, flexible = c.source in setOf(Module.TOURNAMENT.name, Module.FUNNEL.name))
        }
        _s.value = SolveState(mode = "review", queue = items, finished = items.isEmpty())
        if (items.isNotEmpty()) load(0)
    }

    fun startDaily() = viewModelScope.launch {
        val rating = settings.current().rating
        val pool = content.dailyPool()
        val pick = pool.filter { kotlin.math.abs(it.rating - rating) <= 200 }.ifEmpty { pool }.shuffled().take(10)
        val items = pick.map { p ->
            SolveItem("daily:${p.id}", p.fen, p.setupMove, p.startFen, p.solution, "Find the best move", p.themes.joinToString(), p.rating, Blindspot.fromThemes(p.themes))
        }
        _s.value = SolveState(mode = "daily", queue = items)
        load(0)
    }

    private fun load(i: Int) {
        val item = _s.value.queue.getOrNull(i) ?: run { _s.update { it.copy(finished = true) }; return }
        val ses = PuzzleSession(item.fen, item.solution)
        session = ses
        failed = false
        assisted = false
        _s.update { it.copy(hints = hintsFor(ses, item), hintsUsed = 0, replay = emptyList(), index = i, fen = item.fenBeforeSetup ?: item.fen, orientation = Rules.sideToMove(item.fen), lastMove = null, interactive = false, feedback = null, status = null, hint = null, ratingDelta = null) }
        viewModelScope.launch {
            if (item.fenBeforeSetup != null) delay(450)
            _s.update { it.copy(fen = item.fen, lastMove = item.setupMove, interactive = true) }
            started = System.currentTimeMillis()
            timer?.cancel()
            timer = launch { while (isActive) { _s.update { it.copy(elapsedMs = System.currentTimeMillis() - started) }; delay(500) } }
        }
    }

    fun move(mv: Mv) {
        val ses = session ?: return
        val item = _s.value.item ?: return
        if (!_s.value.interactive) return
        when (val o = ses.tryMove(mv)) {
            is PuzzleSession.Outcome.Correct -> {
                _s.update { it.copy(fen = ses.fen, lastMove = mv, hint = null) }
                if (o.solved) finish() else viewModelScope.launch {
                    _s.update { it.copy(interactive = false) }
                    delay(300); ses.applyReply()
                    _s.update { it.copy(fen = ses.fen, lastMove = ses.lastMove, interactive = true, hints = hintsFor(ses, item), hintsUsed = 0) }
                }
            }
            is PuzzleSession.Outcome.Wrong -> {
                if (!failed) {
                    val fen = ses.fen
                    viewModelScope.launch {
                        _s.update { it.copy(busy = true, interactive = false) }
                        val ok = if (item.flexible && ses.index == 0) runCatching {
                            val best = scheduler.analyze(fen, depth = 12).best?.score ?: 0
                            val mine = scheduler.run { it.analyze(fen, depth = 12, searchMoves = listOf(mv.uci)) }.best?.score ?: -9999
                            best - mine <= 40
                        }.getOrDefault(false) else com.chesscoachy.engine.EngineChecks.alsoWins(scheduler, fen, mv, o.expected)
                        _s.update { it.copy(busy = false) }
                        if (ok) {
                            _s.update { it.copy(fen = Rules.play(fen, mv) ?: it.fen, lastMove = mv) }
                            finish(altAccepted = true)
                        } else wrong(o.expected)
                    }
                } else wrong(o.expected)
            }
            PuzzleSession.Outcome.Illegal -> Unit
        }
    }

    private fun wrong(expected: Mv) {
        failed = true
        _s.update { it.copy(feedback = "✗ Not it. Play the arrow to see the idea.", status = false, hint = expected, interactive = true) }
    }

    private fun finish(altAccepted: Boolean = false) {
        timer?.cancel()
        val s = _s.value
        val item = s.item ?: return
        val t = System.currentTimeMillis() - started
        val ok = !failed && !assisted
        val replay = if (item.fenBeforeSetup != null && item.setupMove != null)
            com.chesscoachy.common.Lines.build(item.fenBeforeSetup, listOf(item.setupMove) + item.solution)
        else com.chesscoachy.common.Lines.build(item.fen, item.solution)
        _s.update {
            it.copy(interactive = false, status = ok, solved = it.solved + if (ok) 1 else 0, replay = replay, replayIndex = if (item.setupMove != null) 1 else 0,
                feedback = (if (!failed && assisted) "Solved with hints — it will come back for review. Replay the line with ◀ ▶." else if (ok) "✓ ${t / 1000.0}s" + if (altAccepted) " (engine-approved alternative)" else "" else "Remember: ${item.blindspot.fix}") +
                    if (item.explanation.isNotBlank() && s.mode == "review") "\n${item.explanation}" else "")
        }
        viewModelScope.launch {
            if (item.card != null) {
                repo.review(item.card, Sm2.grade(ok, t, 15_000))
            } else {
                repo.record(Module.DAILY, item.id, ok, t, if (ok) null else item.blindspot)
                item.rating?.let { r ->
                    val before = settings.current().rating
                    val after = repo.updateRating(r, if (ok) 1.0 else 0.0, "puzzle", kFactor = 16.0)
                    _s.update { st -> st.copy(ratingDelta = after - before) }
                }
                if (!ok) repo.addMistake(item.id, item.blindspot, item.fen, item.solution.map { it.uci }, item.prompt, item.explanation, Module.DAILY)
            }
        }
    }

    fun next() = load(_s.value.index + 1)
}
