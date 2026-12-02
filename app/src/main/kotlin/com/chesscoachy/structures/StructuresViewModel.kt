package com.chesscoachy.structures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.START_FEN
import com.chesscoachy.chess.Sq
import com.chesscoachy.coach.PuzzleSession
import com.chesscoachy.data.content.ContentRepository
import com.chesscoachy.data.content.StructureLesson
import com.chesscoachy.data.content.StructurePosition
import com.chesscoachy.data.content.Trap
import com.chesscoachy.data.repo.Module
import com.chesscoachy.data.repo.TrainingRepository
import com.chesscoachy.data.srs.Blindspot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LessonState(
    val lessons: List<StructureLesson> = emptyList(),
    val lesson: StructureLesson? = null,
    val posIndex: Int = 0,
    val fen: String = START_FEN,
    val lastMove: Mv? = null,
    val quizIndex: Int = 0,
    val quizFeedback: String? = null,
    val quizCorrect: Boolean? = null,
    val showGuides: Boolean = true,
) {
    val position: StructurePosition? get() = lesson?.positions?.getOrNull(posIndex)
    val orientation: PColor get() = if (position?.perspective == "black") PColor.BLACK else PColor.WHITE
}

@HiltViewModel
class StructuresViewModel @Inject constructor(
    private val content: ContentRepository,
    private val repo: TrainingRepository,
) : ViewModel() {
    private val _s = MutableStateFlow(LessonState())
    val state: StateFlow<LessonState> = _s

    init { viewModelScope.launch { _s.update { it.copy(lessons = content.structures()) } } }

    fun open(id: String) = viewModelScope.launch {
        val l = content.structures().firstOrNull { it.id == id } ?: return@launch
        _s.update { it.copy(lesson = l) }
        showPosition(0)
    }

    fun showPosition(i: Int) {
        val l = _s.value.lesson ?: return
        val p = l.positions.getOrNull(i) ?: return
        val moves = Rules.parseSanLine(START_FEN, p.moves) ?: emptyList()
        val fen = Rules.playAll(START_FEN, moves) ?: START_FEN
        _s.update { it.copy(posIndex = i, fen = fen, lastMove = moves.lastOrNull(), quizIndex = 0, quizFeedback = null, quizCorrect = null) }
    }

    fun toggleGuides() = _s.update { it.copy(showGuides = !it.showGuides) }

    private fun grade(correct: Boolean) {
        val s = _s.value
        val q = s.position?.quiz?.getOrNull(s.quizIndex) ?: return
        _s.update { it.copy(quizCorrect = correct, quizFeedback = (if (correct) "✓ " else "✗ Answer: ${q.answers.joinToString()} — ") + q.explanation) }
        viewModelScope.launch { repo.record(Module.STRUCTURE, "${s.position?.id}:${s.quizIndex}", correct, 0, Blindspot.PASSIVE_PLAN) }
    }

    fun tap(sq: Int) {
        val s = _s.value
        val q = s.position?.quiz?.getOrNull(s.quizIndex) ?: return
        if (q.type != "square" || s.quizFeedback != null) return
        grade(Sq.name(sq) in q.answers)
    }

    fun move(mv: Mv) {
        val s = _s.value
        val q = s.position?.quiz?.getOrNull(s.quizIndex) ?: return
        if (q.type != "move" || s.quizFeedback != null) return
        grade(mv.uci in q.answers)
    }

    fun nextQuiz() {
        val s = _s.value
        val count = s.position?.quiz?.size ?: 0
        if (s.quizIndex + 1 < count) _s.update { it.copy(quizIndex = it.quizIndex + 1, quizFeedback = null, quizCorrect = null) }
        else if (s.posIndex + 1 < (s.lesson?.positions?.size ?: 0)) showPosition(s.posIndex + 1)
        else _s.update { it.copy(quizIndex = count, quizFeedback = null) }
    }
}

// ------------------------------------------------------------------ traps

data class TrapState(
    val traps: List<Trap> = emptyList(),
    val current: Trap? = null,
    val fen: String = START_FEN,
    val orientation: PColor = PColor.WHITE,
    val lastMove: Mv? = null,
    val moveMs: Long = 0,
    val feedback: String? = null,
    val success: Boolean? = null,
    val finished: Boolean = false,
    val speedRun: Boolean = false,
    val speedIndex: Int = 0,
    val speedTotalMs: Long = 0,
    val speedFails: Int = 0,
    val hint: Mv? = null,
    val hints: List<com.chesscoachy.common.Hint> = emptyList(),
    val hintsUsed: Int = 0,
    val replay: List<com.chesscoachy.common.LinePos> = emptyList(),
    val replayIndex: Int = 0,
)

@HiltViewModel
class TrapsViewModel @Inject constructor(
    private val content: ContentRepository,
    private val repo: TrainingRepository,
) : ViewModel() {
    private val _s = MutableStateFlow(TrapState())
    val state: StateFlow<TrapState> = _s
    private var session: PuzzleSession? = null
    private var moveStart = 0L
    private var timer: Job? = null
    private var failed = false
    private var fullLine: List<Mv> = emptyList()

    init { viewModelScope.launch { _s.update { it.copy(traps = content.traps()) } } }

    private fun trapHints(trap: Trap, ses: PuzzleSession): List<com.chesscoachy.common.Hint> {
        val exp = ses.expected ?: return emptyList()
        val base = com.chesscoachy.common.PuzzleHints.forMove(ses.fen, exp)
        return listOf(com.chesscoachy.common.Hint("Principle: ${trap.principle}")) + base.drop(1)
    }

    fun hint() { failed = true; _s.update { it.copy(hintsUsed = (it.hintsUsed + 1).coerceAtMost(it.hints.size)) } }

    fun replayTo(i: Int) = _s.update { it.copy(replayIndex = i.coerceIn(0, (it.replay.size - 1).coerceAtLeast(0))) }

    fun start(trap: Trap, speedRun: Boolean = false, index: Int = 0) {
        val setup = Rules.parseSanLine(START_FEN, trap.setup) ?: return
        val fen = Rules.playAll(START_FEN, setup) ?: return
        var cur = fen
        val line = trap.punish.mapNotNull { san -> Rules.parseSan(cur, san)?.also { cur = Rules.play(cur, it)!! } }
        val ses = PuzzleSession(fen, line)
        session = ses
        failed = false
        fullLine = setup + line
        _s.update {
            it.copy(current = trap, fen = fen, orientation = Rules.sideToMove(fen), lastMove = setup.lastOrNull(), feedback = "They played ${trap.mistake}", success = null,
                finished = false, speedRun = speedRun, speedIndex = index, hint = null, hints = trapHints(trap, ses), hintsUsed = 0, replay = emptyList(),
                speedTotalMs = if (speedRun && index == 0) 0 else it.speedTotalMs, speedFails = if (speedRun && index == 0) 0 else it.speedFails)
        }
        startTimer()
    }

    fun speedRun() { _s.value.traps.firstOrNull()?.let { start(it, true, 0) } }

    private fun startTimer() {
        timer?.cancel()
        moveStart = System.currentTimeMillis()
        timer = viewModelScope.launch { while (isActive) { _s.update { it.copy(moveMs = System.currentTimeMillis() - moveStart) }; delay(500) } }
    }

    fun move(mv: Mv) {
        val ses = session ?: return
        val t = System.currentTimeMillis() - moveStart
        when (val o = ses.tryMove(mv)) {
            is PuzzleSession.Outcome.Correct -> {
                _s.update { it.copy(fen = ses.fen, lastMove = mv, speedTotalMs = it.speedTotalMs + t, hint = null, feedback = if (t <= 5000) "✓ ${t / 1000.0}s" else "✓ but slow: ${t / 1000.0}s (target 5 s)") }
                if (o.solved) finish(true) else viewModelScope.launch {
                    delay(350); ses.applyReply()
                    val tr = _s.value.current
                    _s.update { it.copy(fen = ses.fen, lastMove = ses.lastMove, hints = if (tr != null) trapHints(tr, ses) else emptyList(), hintsUsed = 0) }; startTimer()
                }
            }
            is PuzzleSession.Outcome.Wrong -> {
                failed = true
                _s.update { it.copy(feedback = "✗ Not that. Look at the arrow and play it.", hint = o.expected) }
            }
            PuzzleSession.Outcome.Illegal -> Unit
        }
    }

    private fun finish(solved: Boolean) {
        timer?.cancel()
        val trap = _s.value.current ?: return
        val ok = solved && !failed
        val replay = com.chesscoachy.common.Lines.build(START_FEN, fullLine)
        _s.update { it.copy(replay = replay, replayIndex = replay.lastIndex, finished = true, success = ok, speedFails = it.speedFails + if (ok) 0 else 1, feedback = if (ok) "Punished! ${trap.idea}" else "Line complete. ${trap.idea}") }
        viewModelScope.launch {
            repo.record(Module.TRAP, trap.id, ok, _s.value.speedTotalMs, if (ok) null else Blindspot.OPENING_TRAP)
            if (!ok) {
                val setup = Rules.parseSanLine(START_FEN, trap.setup)!!
                val fen = Rules.playAll(START_FEN, setup)!!
                repo.addMistake("trap:${trap.id}", Blindspot.OPENING_TRAP, fen, session!!.solution.map { it.uci }, "Punish: ${trap.mistake}", trap.principle, Module.TRAP)
            }
        }
    }

    fun nextInRun() {
        val s = _s.value
        val nextIdx = s.speedIndex + 1
        s.traps.getOrNull(nextIdx)?.let { start(it, true, nextIdx) } ?: _s.update { it.copy(current = null) }
    }

    fun close() { timer?.cancel(); _s.update { it.copy(current = null) } }
}
