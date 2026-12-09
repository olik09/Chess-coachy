package com.chesscoachy.learn

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.analysis.Attacks
import com.chesscoachy.coach.LessonCoach
import com.chesscoachy.data.settings.LearnProgress
import com.chesscoachy.data.settings.LearnRepository
import com.chesscoachy.engine.EngineScheduler
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.MarkStyle
import com.chesscoachy.ui.board.MoveBadge
import com.chesscoachy.ui.board.SquareMark
import com.chesscoachy.ui.theme.Coach
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LessonStep { LOADING, HOOK, SPOT, MISTAKES, EXAMPLE, GUIDED, CHALLENGE, SUMMARY, MISSING }

/** Steps before the first interactive position: idea, how to spot it, mistakes, worked example. */
const val TEACH_STEPS = 4
enum class BubbleTone { NEUTRAL, GOOD, BAD, HINT }
enum class Pulse { NONE, GOOD, BAD, CAPTURE }

data class LessonUi(
    val lesson: PathLesson? = null,
    val tier: Tier? = null,
    val unit: PathUnit? = null,
    val step: LessonStep = LessonStep.LOADING,
    /** 0-based position in the loop: hook, guided, challenges… */
    val stepIndex: Int = 0,
    val totalSteps: Int = 1,
    val bubble: String = "",
    val tone: BubbleTone = BubbleTone.NEUTRAL,
    /** Short line under the board (the hook's concrete example). */
    val caption: String? = null,
    val fen: String = "",
    val orientation: PColor = PColor.WHITE,
    val lastMove: Mv? = null,
    val interactive: Boolean = false,
    val overlay: BoardOverlay = BoardOverlay.EMPTY,
    val badge: MoveBadge? = null,
    val hintsUsed: Int = 0,
    val mistakes: Int = 0,
    val solved: Boolean = false,
    val solutionShown: Boolean = false,
    val busy: Boolean = false,
    /** Seconds left on the optional blitz timer (null = untimed). */
    val timerLeft: Int? = null,
    val timerSeconds: Int? = null,
    val blitzAvailable: Boolean = false,
    val blitzOn: Boolean = false,
    val scores: List<Double> = emptyList(),
    val accuracy: Int = 0,
    val stars: Int = 0,
    val nextLessonId: String? = null,
    val pulse: Pulse = Pulse.NONE,
    val pulseId: Long = 0,
    val theory: Theory? = null,
    /** Worked example: its position, solution, and how many of its moves are on the board. */
    val exampleStart: String = "",
    val exampleSolution: List<Mv> = emptyList(),
    val exampleIndex: Int = 0,
    /** Position + line to open in the analysis board ("Check it yourself with Stockfish"). */
    val analysisStart: String = "",
    val analysisMoves: List<Mv> = emptyList(),
) {
    val teaching: Boolean get() = step == LessonStep.HOOK || step == LessonStep.SPOT || step == LessonStep.MISTAKES || step == LessonStep.EXAMPLE
    val canShowSolution: Boolean get() = (step == LessonStep.CHALLENGE || step == LessonStep.GUIDED) && !solved && mistakes >= 3
    val challengeNumber: Int get() = (stepIndex - TEACH_STEPS).coerceAtLeast(0)
}

@HiltViewModel
class LessonViewModel @Inject constructor(
    private val content: LessonContent,
    private val learnRepo: LearnRepository,
    private val scheduler: EngineScheduler,
) : ViewModel() {
    private val _s = MutableStateFlow(LessonUi())
    val state: StateFlow<LessonUi> = _s
    val progress: StateFlow<LearnProgress> = learnRepo.progress.stateIn(viewModelScope, SharingStarted.Eagerly, LearnProgress())

    private var positions: LessonPositions? = null
    private var item: PathItem? = null
    /** Index into the current item's solution (player and opponent plies). */
    private var ply = 0
    private var itemFen = ""
    private var job: Job? = null
    private var timer: Job? = null

    fun open(id: String) {
        if (_s.value.lesson?.id == id) return
        val l = Curriculum.lesson(id) ?: return
        val tier = Curriculum.tierOf(id)
        _s.value = LessonUi(lesson = l, tier = tier, unit = Curriculum.unitOf(id), nextLessonId = Curriculum.next(id)?.id, blitzAvailable = tier.timed, theory = LessonTheory.of(id))
        viewModelScope.launch {
            learnRepo.setCurrent(id)
            val p = learnRepo.progress.first()
            val pos = content.positions(id, Curriculum.challengeCount(tier.number))
            if (pos == null) { _s.update { it.copy(step = LessonStep.MISSING) }; return@launch }
            positions = pos
            _s.update { it.copy(blitzOn = tier.timed && p.blitzTimer, totalSteps = TEACH_STEPS + 1 + pos.challenges.size) }
            showHook()
        }
    }

    // ------------------------------------------------------------------ steps

    private fun showHook() {
        val pos = positions ?: return
        val h = pos.hook
        val mv = h.solution.first()
        val orientation = Rules.sideToMove(h.start)
        _s.update {
            it.copy(
                step = LessonStep.HOOK, stepIndex = 0, fen = h.start, orientation = orientation, lastMove = h.lastMove,
                interactive = false, overlay = hookOverlay(h.start, mv), badge = null, bubble = it.lesson!!.hook, tone = BubbleTone.NEUTRAL,
                caption = "In this position: ${Rules.san(h.start, mv)} — ${LessonCoach.why(h.start, mv)}", solved = true, timerLeft = null,
                exampleStart = h.start, exampleSolution = h.solution, exampleIndex = 0, analysisStart = h.start, analysisMoves = h.solution,
            )
        }
    }

    /** Teaching pages share the hook's board (with the idea drawn on it). */
    private fun showPage(step: LessonStep, index: Int, bubble: String) {
        val h = positions?.hook ?: return
        _s.update {
            it.copy(step = step, stepIndex = index, fen = h.start, lastMove = h.lastMove, overlay = hookOverlay(h.start, h.solution.first()),
                badge = null, bubble = bubble, tone = BubbleTone.NEUTRAL, interactive = false, solved = true)
        }
    }

    fun exampleTo(played: Int) = showExample(played)

    private fun showExample(played: Int) {
        val s = _s.value
        val sol = s.exampleSolution
        val n = played.coerceIn(0, sol.size)
        val fen = Rules.playAll(s.exampleStart, sol.take(n)) ?: return
        val last = sol.getOrNull(n - 1) ?: positions?.hook?.lastMove
        val solver = Rules.sideToMove(s.exampleStart)
        val bubble = when {
            n == 0 -> "Worked example — ${solver.label} to move. Look for the idea yourself, then press Next ▶ to see the solution one move at a time."
            n >= sol.size -> "That's the whole idea. " + runCatching { com.chesscoachy.coach.MoveExplainer.summary(s.exampleStart, sol, solver, verifiedWin = true) }.getOrDefault("") + " Now it's your turn."
            n % 2 == 1 -> "Move $n of ${sol.size}: ${Rules.san(Rules.playAll(s.exampleStart, sol.take(n - 1))!!, sol[n - 1])} — read why below."
            else -> "They reply ${Rules.san(Rules.playAll(s.exampleStart, sol.take(n - 1))!!, sol[n - 1])}. Press Next ▶."
        }
        val mv = sol.getOrNull(n - 1)
        _s.update {
            it.copy(step = LessonStep.EXAMPLE, stepIndex = 3, fen = fen, lastMove = last, exampleIndex = n, bubble = bubble, tone = BubbleTone.NEUTRAL,
                overlay = if (mv != null && (n - 1) % 2 == 0) BoardOverlay.arrow(mv, Coach.Good) else BoardOverlay.EMPTY,
                badge = if (mv != null && (n - 1) % 2 == 0) MoveBadge(mv.to, true) else null, interactive = false, solved = true, caption = null)
        }
    }

    /** ◀ Back on the teaching pages. */
    fun back() {
        val s = _s.value
        when (s.step) {
            LessonStep.SPOT -> showHook()
            LessonStep.MISTAKES -> showPage(LessonStep.SPOT, 1, "How to spot it: run these steps on every move until they are automatic. The board shows the idea in a real game.")
            LessonStep.EXAMPLE -> if (s.exampleIndex > 0) showExample(s.exampleIndex - 1) else showPage(LessonStep.MISTAKES, 2, "Common mistakes: the traps club players fall into. Knowing them is half the cure.")
            else -> Unit
        }
    }

    /** The idea drawn on the board: the key move plus what it hits. */
    private fun hookOverlay(fen: String, mv: Mv): BoardOverlay {
        val after = Rules.play(fen, mv) ?: return BoardOverlay.EMPTY
        val pos = Pos.fromFen(after)
        val moved = pos[mv.to] ?: return BoardOverlay.arrow(mv, Coach.Good)
        val them = moved.color.opposite
        val values = mapOf(PKind.PAWN to 1, PKind.KNIGHT to 3, PKind.BISHOP to 3, PKind.ROOK to 5, PKind.QUEEN to 9, PKind.KING to 100)
        val targets = Attacks.from(pos.board, mv.to, moved).filter { t ->
            val q = pos[t] ?: return@filter false
            q.color == them && q.kind != PKind.PAWN && (values.getValue(q.kind) > values.getValue(moved.kind) || Attacks.attackers(pos.board, t, them).isEmpty())
        }
        return BoardOverlay(
            arrows = listOf(Arrow(mv.from, mv.to, Coach.Good)) + targets.map { Arrow(mv.to, it, Coach.Threat, dashed = true) },
            marks = targets.map { SquareMark(it, Coach.Threat, MarkStyle.RING) },
        )
    }

    private fun startItem(it0: PathItem, step: LessonStep, index: Int) {
        job?.cancel(); timer?.cancel()
        item = it0; ply = 0; itemFen = it0.start
        val l = _s.value.lesson!!
        val side = Rules.sideToMove(it0.start)
        val bubble = if (step == LessonStep.GUIDED) LessonCoach.instruction(it0.start, it0.solution.first())
        else "${side.label} to move. ${l.task}"
        _s.update {
            it.copy(
                step = step, stepIndex = index, fen = it0.start, orientation = side, lastMove = it0.lastMove, interactive = true,
                overlay = BoardOverlay.EMPTY, badge = null, bubble = bubble, tone = BubbleTone.NEUTRAL, caption = null,
                hintsUsed = 0, mistakes = 0, solved = false, solutionShown = false, busy = false, timerLeft = null,
                analysisStart = it0.start, analysisMoves = it0.solution,
            )
        }
        val secs = _s.value.tier?.blitzTimerSeconds
        if (step == LessonStep.CHALLENGE && _s.value.blitzOn && secs != null) startTimer(secs)
    }

    private fun startTimer(secs: Int) {
        timer = viewModelScope.launch {
            _s.update { it.copy(timerLeft = secs, timerSeconds = secs) }
            for (t in secs - 1 downTo 0) {
                delay(1000)
                if (_s.value.solved) return@launch
                _s.update { it.copy(timerLeft = t) }
            }
            if (!_s.value.solved) {
                _s.update { it.copy(bubble = "⏱ Time's up! In a 5+3 game this is where you'd play the first safe forcing move. Here's the solution.", tone = BubbleTone.BAD) }
                pulse(Pulse.BAD)
                delay(900)
                showSolution()
            }
        }
    }

    /** Continue / Next button. */
    fun next() {
        val s = _s.value
        val pos = positions ?: return
        when (s.step) {
            LessonStep.HOOK -> if (s.theory != null) showPage(LessonStep.SPOT, 1, "How to spot it: run these steps on every move until they are automatic. The board shows the idea in a real game.") else showExample(0)
            LessonStep.SPOT -> showPage(LessonStep.MISTAKES, 2, "Common mistakes: the traps club players fall into. Knowing them is half the cure.")
            LessonStep.MISTAKES -> showExample(0)
            LessonStep.EXAMPLE -> if (s.exampleIndex < s.exampleSolution.size) showExample(s.exampleIndex + 1) else startItem(pos.guided, LessonStep.GUIDED, TEACH_STEPS)
            LessonStep.GUIDED -> if (s.solved) nextChallenge(0)
            LessonStep.CHALLENGE -> if (s.solved) {
                val scores = s.scores + PathProgress.challengeScore(true, s.mistakes, s.hintsUsed, s.solutionShown)
                _s.update { it.copy(scores = scores) }
                nextChallenge(scores.size)
            }
            else -> Unit
        }
    }

    private fun nextChallenge(i: Int) {
        val pos = positions ?: return
        val c = pos.challenges.getOrNull(i)
        if (c == null) finishLesson() else startItem(c, LessonStep.CHALLENGE, TEACH_STEPS + 1 + i)
    }

    private fun finishLesson() {
        timer?.cancel()
        val s = _s.value
        val acc = if (s.scores.isEmpty()) 1.0 else s.scores.average()
        val stars = PathProgress.stars(acc)
        _s.update { it.copy(step = LessonStep.SUMMARY, stepIndex = it.totalSteps, accuracy = (acc * 100).toInt(), stars = stars, interactive = false, timerLeft = null, badge = null) }
        viewModelScope.launch { learnRepo.complete(s.lesson!!.id, stars, (acc * 100).toInt()) }
    }

    // ------------------------------------------------------------------ moves

    fun move(mv: Mv) {
        val s = _s.value
        val it0 = item ?: return
        if (!s.interactive || s.solved || s.busy) return
        val before = s.fen
        val accepted = it0.accepted(ply / 2)
        // Promotions: accept the stored promotion piece even if the board offered another.
        val ok = mv in accepted || accepted.any { a -> a.from == mv.from && a.to == mv.to && a.promo != null && mv.promo != null }
        if (ok) correct(before, mv, it0) else wrong(before, mv, it0)
    }

    private fun correct(before: String, mv: Mv, it0: PathItem) {
        val after = Rules.play(before, mv) ?: return
        val capture = Rules.isCapture(before, mv)
        pulse(if (capture) Pulse.CAPTURE else Pulse.GOOD)
        val why = LessonCoach.why(before, mv)
        val sol = it0.solution
        val alternative = sol.getOrNull(ply) != mv
        ply += 1
        val done = ply >= sol.size || alternative
        _s.update {
            it.copy(
                fen = after, lastMove = mv, badge = MoveBadge(mv.to, true), overlay = BoardOverlay.EMPTY,
                bubble = "✓ ${Rules.san(before, mv)}! $why" + if (alternative && ply < sol.size) " (Stockfish rates it as good as the main line.)" else "",
                tone = BubbleTone.GOOD, interactive = false, hintsUsed = it.hintsUsed,
            )
        }
        if (done) { solvedNow(); return }
        // Opponent's reply, played automatically after a short pause.
        job = viewModelScope.launch {
            delay(700)
            val reply = sol[ply]
            val afterReply = Rules.play(after, reply) ?: return@launch
            val rSan = Rules.san(after, reply)
            ply += 1
            itemFen = afterReply
            val nextMine = sol.getOrNull(ply)
            val prompt = when {
                nextMine == null -> ""
                _s.value.step == LessonStep.GUIDED -> " " + LessonCoach.instruction(afterReply, nextMine)
                else -> " Your move — keep going."
            }
            _s.update {
                it.copy(fen = afterReply, lastMove = reply, badge = null, bubble = "They reply $rSan.$prompt", tone = BubbleTone.NEUTRAL, interactive = nextMine != null, hintsUsed = 0)
            }
            if (nextMine == null) solvedNow()
        }
    }

    private fun solvedNow() {
        timer?.cancel()
        val it0 = item ?: return
        val shown = _s.value.solutionShown
        val summary = runCatching { com.chesscoachy.coach.MoveExplainer.summary(it0.start, it0.solution, Rules.sideToMove(it0.start), verifiedWin = true) }.getOrDefault("")
        _s.update {
            it.copy(
                solved = true, interactive = false, timerLeft = null,
                bubble = if (shown) it.bubble else it.bubble + if (summary.isNotBlank()) "\n$summary" else "",
            )
        }
    }

    private fun wrong(before: String, mv: Mv, it0: PathItem) {
        val after = Rules.play(before, mv) ?: return
        pulse(Pulse.BAD)
        val san = Rules.san(before, mv)
        _s.update {
            it.copy(fen = after, lastMove = mv, badge = MoveBadge(mv.to, false), interactive = false, busy = true,
                bubble = "✗ $san? Let's see why…", tone = BubbleTone.BAD, mistakes = it.mistakes + 1)
        }
        job = viewModelScope.launch {
            val refutation = runCatching { scheduler.analyze(after, depth = 12) }.getOrNull()
            val bestBefore = runCatching { scheduler.analyze(before, depth = 12) }.getOrNull()?.best?.score
            val theirs = refutation?.best?.score
            val loss = if (bestBefore != null && theirs != null) (bestBefore + theirs).coerceAtLeast(0) / 100.0 else null
            val text = LessonCoach.whyWrong(before, mv, refutation?.best?.pv.orEmpty().map(Mv::fromUci), loss)
            val tail = if (_s.value.mistakes >= 3) " Tap “Show solution” or try again." else " Try again."
            _s.update { it.copy(bubble = "✗ $text$tail") }
            delay(1300)
            _s.update { it.copy(fen = before, lastMove = if (ply == 0) it0.lastMove else it0.solution.getOrNull(ply - 1), badge = null, interactive = true, busy = false) }
        }
    }

    // ------------------------------------------------------------------ help

    /** Hint ladder: 1 = idea (text), 2 = which piece (square), 3 = the move (arrow). */
    fun hint() {
        val s = _s.value
        val it0 = item ?: return
        if (s.solved || !s.interactive) return
        val expected = it0.solution.getOrNull(ply) ?: return
        val n = (s.hintsUsed + 1).coerceAtMost(3)
        _s.update {
            when (n) {
                1 -> it.copy(hintsUsed = 1, bubble = "💡 ${it.lesson!!.nudge}", tone = BubbleTone.HINT)
                2 -> it.copy(hintsUsed = 2, bubble = "💡 Move the highlighted piece.", tone = BubbleTone.HINT,
                    overlay = BoardOverlay(marks = listOf(SquareMark(expected.from, Coach.Tense, MarkStyle.FILL), SquareMark(expected.from, Coach.Tense, MarkStyle.RING))))
                else -> it.copy(hintsUsed = 3, bubble = "💡 Play the arrow.", tone = BubbleTone.HINT,
                    overlay = BoardOverlay(arrows = listOf(Arrow(expected.from, expected.to, Coach.Tense))))
            }
        }
    }

    /** Back to the start of the current position (keeps mistake / hint counts). */
    fun retry() {
        val it0 = item ?: return
        if (_s.value.busy) return
        job?.cancel()
        ply = 0; itemFen = it0.start
        _s.update { it.copy(fen = it0.start, lastMove = it0.lastMove, badge = null, overlay = BoardOverlay.EMPTY, interactive = !it.solved, solved = it.solved) }
    }

    /** Plays the whole solution with explanations (counts as unsolved for stars). */
    fun showSolution() {
        val it0 = item ?: return
        job?.cancel(); timer?.cancel()
        _s.update { it.copy(solutionShown = true, interactive = false, busy = true, timerLeft = null, overlay = BoardOverlay.EMPTY) }
        job = viewModelScope.launch {
            var fen = _s.value.fen
            // Restart from the current ply's position.
            while (ply < it0.solution.size) {
                val mv = it0.solution[ply]
                val after = Rules.play(fen, mv) ?: break
                val mine = ply % 2 == 0
                val text = if (mine) "Solution: ${Rules.san(fen, mv)} — ${LessonCoach.why(fen, mv)}" else "They reply ${Rules.san(fen, mv)}."
                _s.update { it.copy(fen = after, lastMove = mv, badge = if (mine) MoveBadge(mv.to, true) else null, bubble = text, tone = BubbleTone.HINT) }
                fen = after; ply += 1
                delay(1100)
            }
            _s.update { it.copy(busy = false) }
            solvedNow()
        }
    }

    fun toggleBlitz(on: Boolean) {
        _s.update { it.copy(blitzOn = on) }
        viewModelScope.launch { learnRepo.setBlitzTimer(on) }
        if (!on) { timer?.cancel(); _s.update { it.copy(timerLeft = null) } }
    }

    private fun pulse(p: Pulse) = _s.update { it.copy(pulse = p, pulseId = it.pulseId + 1) }

    override fun onCleared() { job?.cancel(); timer?.cancel() }
}
