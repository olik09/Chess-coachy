package com.chesscoachy.learn

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Sq
import com.chesscoachy.coach.PuzzleSession
import com.chesscoachy.common.LinePos
import com.chesscoachy.common.Lines
import com.chesscoachy.data.repo.Module
import com.chesscoachy.data.repo.TrainingRepository
import com.chesscoachy.data.settings.LearnProgress
import com.chesscoachy.data.settings.LearnRepository
import com.chesscoachy.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LessonPhase { THEORY, PRACTICE, RESULT }

data class LessonUi(
    val lesson: Lesson? = null,
    val phase: LessonPhase = LessonPhase.THEORY,
    val cardIndex: Int = 0,
    val boards: List<BuiltBoard?> = emptyList(),
    /** Worked examples by card index, and the replay position shown for each. */
    val examples: Map<Int, WorkedExample> = emptyMap(),
    val exampleIndex: Map<Int, Int> = emptyMap(),
    val q: DrillQ? = null,
    val loading: Boolean = false,
    val qIndex: Int = 0,
    val score: Double = 0.0,
    val history: List<Double> = emptyList(),
    val answered: Boolean = false,
    val correct: Boolean = false,
    val hintsUsed: Int = 0,
    val found: Set<Int> = emptySet(),
    val wrongTaps: Set<Int> = emptySet(),
    val foundMoves: Set<Mv> = emptySet(),
    val wrongCount: Int = 0,
    val feedback: String? = null,
    val boardFen: String = "",
    val boardLast: Mv? = null,
    val replay: List<LinePos> = emptyList(),
    val replayIndex: Int = 0,
    val percent: Int = 0,
    val passed: Boolean = false,
    val nextLessonId: String? = null,
)

data class WorkedExample(val puzzle: com.chesscoachy.data.content.Puzzle, val line: List<LinePos>)

@HiltViewModel
class LessonViewModel @Inject constructor(
    private val content: com.chesscoachy.data.content.ContentRepository,
    private val generator: DrillGenerator,
    private val learnRepo: LearnRepository,
    private val repo: TrainingRepository,
    private val settings: SettingsRepository,
    private val scheduler: com.chesscoachy.engine.EngineScheduler,
) : ViewModel() {
    private val _s = MutableStateFlow(LessonUi())
    val state: StateFlow<LessonUi> = _s
    val progress: StateFlow<LearnProgress> = learnRepo.progress.stateIn(viewModelScope, SharingStarted.Eagerly, LearnProgress())
    var moduleReps: StateFlow<Int> = MutableStateFlow(0)
        private set
    private var session: PuzzleSession? = null
    private var genJob: Job? = null

    fun open(id: String) {
        if (_s.value.lesson?.id == id) return
        val l = Curriculum.lesson(id) ?: return
        val idx = Curriculum.lessons.indexOf(l)
        _s.value = LessonUi(lesson = l, nextLessonId = Curriculum.lessons.getOrNull(idx + 1)?.id)
        moduleReps = (l.module?.let { repo.attemptCount(it) } ?: flowOf(0)).stateIn(viewModelScope, SharingStarted.Eagerly, 0)
        viewModelScope.launch {
            val boards = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { l.cards.map { runCatching { CardBoards.build(it) }.getOrNull() } }
            _s.update { it.copy(boards = boards) }
            val examples = l.cards.withIndex().filter { it.value.example.isNotEmpty() }.mapNotNull { (i, c) -> pickExample(l.id, c)?.let { i to it } }.toMap()
            _s.update { it.copy(examples = examples, exampleIndex = examples.mapValues { 1 }) }
        }
    }

    /** A short, easy, verified puzzle with the card's theme; fixed per lesson so the text stays stable. */
    private suspend fun pickExample(lessonId: String, c: TeachCard): WorkedExample? = runCatching {
        val pool = (content.woodpeckerSets().flatMap { it.puzzles } + content.dailyPool())
            .filter { p -> p.themes.any { it in c.example } && p.moves.size in 2..6 && p.rating <= 1600 }
            .distinctBy { it.id }.sortedBy { it.id }
        if (pool.isEmpty()) return null
        val p = pool[Math.floorMod((lessonId + c.title).hashCode(), pool.size)]
        WorkedExample(p, Lines.build(p.fen, p.moves.map(Mv::fromUci)))
    }.getOrNull()

    fun exampleTo(card: Int, i: Int) = _s.update { st ->
        val ex = st.examples[card] ?: return@update st
        st.copy(exampleIndex = st.exampleIndex + (card to i.coerceIn(0, ex.line.lastIndex)))
    }

    fun card(i: Int) = _s.update { it.copy(cardIndex = i.coerceIn(0, (it.lesson?.cards?.size ?: 1) - 1)) }

    fun markModuleDone() = viewModelScope.launch { _s.value.lesson?.let { learnRepo.markDone(it.id) } }

    fun startPractice() {
        _s.update { it.copy(phase = LessonPhase.PRACTICE, qIndex = 0, score = 0.0, history = emptyList()) }
        loadQuestion()
    }

    private fun loadQuestion() {
        val l = _s.value.lesson ?: return
        val kind = l.drill ?: return
        genJob?.cancel()
        genJob = viewModelScope.launch {
            _s.update { it.copy(loading = true, q = null, answered = false, correct = false, hintsUsed = 0, found = emptySet(), wrongTaps = emptySet(), foundMoves = emptySet(), wrongCount = 0, feedback = null, replay = emptyList()) }
            val q = generator.next(kind, settings.current().rating)
            session = if (q.type == QType.PLAY_LINE) PuzzleSession(q.fen, q.solution) else null
            _s.update { it.copy(loading = false, q = q, boardFen = q.puzzle?.fen ?: q.fen, boardLast = if (q.puzzle == null) q.lastMove else null) }
            if (q.puzzle != null) {
                delay(500)
                _s.update { it.copy(boardFen = q.fen, boardLast = q.lastMove) }
            }
        }
    }

    fun hint() = _s.update { s -> if (s.answered) s else s.copy(hintsUsed = (s.hintsUsed + 1).coerceAtMost(s.q?.hints?.size ?: 0)) }

    fun tap(sq: Int) {
        val s = _s.value
        val q = s.q ?: return
        if (s.answered) return
        when (q.type) {
            QType.TAP_ONE -> finish(sq in q.squares, if (sq in q.squares) null else "${Sq.name(sq)} isn't it.")
            QType.TAP_ALL -> {
                if (sq in q.squares) {
                    val f = s.found + sq
                    _s.update { it.copy(found = f, feedback = "✓ ${Sq.name(sq)} (${f.size}/${q.squares.size})") }
                    if (f.size == q.squares.size) finish(s.wrongTaps.size <= 1)
                } else if (sq !in s.wrongTaps) {
                    val w = s.wrongTaps + sq
                    _s.update { it.copy(wrongTaps = w, feedback = "✗ ${Sq.name(sq)} is not one (${w.size} miss${if (w.size > 1) "es" else ""})") }
                    if (w.size >= 4) finish(false)
                }
            }
            else -> Unit
        }
    }

    fun choose(i: Int) {
        val q = _s.value.q ?: return
        if (_s.value.answered || q.type != QType.CHOICE) return
        finish(i == q.correct, if (i == q.correct) null else "Answer: ${q.options[q.correct]}")
    }

    fun move(mv: Mv) {
        val s = _s.value
        val q = s.q ?: return
        if (s.answered) return
        when (q.type) {
            QType.FIND_MOVES -> {
                if (mv in q.moves) {
                    val f = s.foundMoves + mv
                    _s.update { it.copy(foundMoves = f, feedback = "✓ ${com.chesscoachy.chess.Rules.san(q.fen, mv)} (${f.size}/${if (q.needAll) q.moves.size else 1})") }
                    if (!q.needAll || f.size == q.moves.size) finish(s.wrongCount <= 1)
                } else {
                    val w = s.wrongCount + 1
                    _s.update { it.copy(wrongCount = w, feedback = "✗ ${com.chesscoachy.chess.Rules.san(q.fen, mv)} doesn't fit.") }
                    if (w >= 3) finish(false)
                }
            }
            QType.PLAY_LINE -> {
                val ses = session ?: return
                when (val o = ses.tryMove(mv)) {
                    is PuzzleSession.Outcome.Correct -> {
                        _s.update { it.copy(boardFen = ses.fen, boardLast = mv, feedback = "✓ Good move!") }
                        if (o.solved) finish(true) else viewModelScope.launch {
                            delay(400); ses.applyReply()
                            _s.update { it.copy(boardFen = ses.fen, boardLast = ses.lastMove, feedback = "✓ Correct — they replied. Keep going!") }
                        }
                    }
                    is PuzzleSession.Outcome.Wrong -> viewModelScope.launch {
                        val fen = ses.fen
                        _s.update { it.copy(feedback = "Checking your move with the engine…") }
                        if (com.chesscoachy.engine.EngineChecks.alsoWins(scheduler, fen, mv, o.expected)) {
                            _s.update { it.copy(boardFen = com.chesscoachy.chess.Rules.play(fen, mv) ?: fen, boardLast = mv) }
                            finish(true, "✓ Also wins! The puzzle line was ${com.chesscoachy.chess.Rules.san(fen, o.expected)}, but the engine confirms your ${com.chesscoachy.chess.Rules.san(fen, mv)} is just as strong.")
                        } else finish(false, "✗ ${com.chesscoachy.chess.Rules.san(fen, mv)} isn't the solution.")
                    }
                    PuzzleSession.Outcome.Illegal -> Unit
                }
            }
            else -> Unit
        }
    }

    fun giveUp() = finish(false, "Here's the answer — study it.")

    private fun finish(correct: Boolean, msg: String? = null) {
        val s = _s.value
        val q = s.q ?: return
        val pts = if (!correct) 0.0 else if (s.hintsUsed > 0) 0.5 else 1.0
        val replay = q.puzzle?.let { Lines.build(it.fen, it.moves.map(Mv::fromUci)) } ?: emptyList()
        _s.update {
            it.copy(
                answered = true, correct = correct, score = it.score + pts, history = it.history + pts,
                feedback = msg ?: if (correct) (if (s.hintsUsed > 0) "✓ Correct (with hints: half point)" else "✓ Correct!") else it.feedback,
                replay = replay, replayIndex = if (replay.isEmpty()) 0 else 1,
            )
        }
        viewModelScope.launch {
            repo.record(Module.LEARN, "${s.lesson?.id}:${q.type}", correct && s.hintsUsed == 0, 0, if (correct) null else q.blindspot)
            if (!correct && q.puzzle != null) {
                repo.addMistake("learn:${q.puzzle.id}", q.blindspot, q.fen, q.solution.map { it.uci }, q.prompt, q.tip, Module.LEARN)
            }
        }
    }

    fun replayTo(i: Int) = _s.update { it.copy(replayIndex = i.coerceIn(0, (it.replay.size - 1).coerceAtLeast(0))) }

    fun nextQuestion() {
        val s = _s.value
        val l = s.lesson ?: return
        if (s.qIndex + 1 >= l.drillCount) {
            val pct = (s.score / l.drillCount * 100).toInt()
            val passed = pct >= Curriculum.PASS_PERCENT
            _s.update { it.copy(phase = LessonPhase.RESULT, percent = pct, passed = passed) }
            viewModelScope.launch { learnRepo.recordScore(l.id, pct, passed) }
        } else {
            _s.update { it.copy(qIndex = it.qIndex + 1) }
            loadQuestion()
        }
    }

    fun backToTheory() = _s.update { it.copy(phase = LessonPhase.THEORY, cardIndex = 0) }
}

@HiltViewModel
class PathViewModel @Inject constructor(private val learnRepo: LearnRepository) : ViewModel() {
    val progress: StateFlow<LearnProgress> = learnRepo.progress.stateIn(viewModelScope, SharingStarted.Eagerly, LearnProgress())
}

/** Lesson i is open when the previous one is completed (or everything is unlocked). */
fun LearnProgress.isUnlocked(lesson: Lesson): Boolean {
    if (unlockAll) return true
    val idx = Curriculum.lessons.indexOf(lesson)
    return idx <= 0 || Curriculum.lessons[idx - 1].id in completed
}

fun LearnProgress.current(): Lesson = Curriculum.lessons.firstOrNull { it.id !in completed } ?: Curriculum.lessons.last()
