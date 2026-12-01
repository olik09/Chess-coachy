package com.chesscoachy.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.chess.analysis.PositionReport
import com.chesscoachy.chess.analysis.Temperature
import com.chesscoachy.coach.RadarScan
import com.chesscoachy.coach.RadarStep
import com.chesscoachy.coach.ThoughtProcessCoach
import com.chesscoachy.data.content.ContentRepository
import com.chesscoachy.data.content.Puzzle
import com.chesscoachy.data.repo.Module
import com.chesscoachy.data.repo.TrainingRepository
import com.chesscoachy.data.settings.SettingsRepository
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.engine.Analysis
import com.chesscoachy.engine.EngineScheduler
import com.chesscoachy.engine.Threat
import com.chesscoachy.engine.ThreatProbe
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class ScanPhase { LOADING, SHOW, QUIZ, REVEAL, PLAY, DONE }

sealed interface ScanQuestion {
    val text: String
    val blindspot: Blindspot
    data class SquareQ(override val text: String, val answers: Set<Int>, override val blindspot: Blindspot) : ScanQuestion
    data class ChoiceQ(override val text: String, val options: List<String>, val correct: Int, override val blindspot: Blindspot) : ScanQuestion
}

data class ScanAnswer(val question: ScanQuestion, val correct: Boolean, val given: String, val timeMs: Long)

data class ScanState(
    val phase: ScanPhase = ScanPhase.LOADING,
    val puzzle: Puzzle? = null,
    val fen: String = "",
    val orientation: PColor = PColor.WHITE,
    val lastMove: Mv? = null,
    val secondsLeft: Int = 0,
    val questions: List<ScanQuestion> = emptyList(),
    val index: Int = 0,
    val answers: List<ScanAnswer> = emptyList(),
    val flash: Boolean? = null,
    val scan: RadarScan? = null,
    val focused: RadarStep? = null,
    val playFeedback: String? = null,
    val playCorrect: Boolean? = null,
    val positions: Int = 0,
    val correctTotal: Int = 0,
    val questionTotal: Int = 0,
)

@HiltViewModel
class ScanViewModel @Inject constructor(
    private val content: ContentRepository,
    private val scheduler: EngineScheduler,
    private val threatProbe: ThreatProbe,
    private val repo: TrainingRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ScanState())
    val state: StateFlow<ScanState> = _state
    private var report: PositionReport? = null
    private var threat: Threat? = null
    private var analysis: Analysis? = null
    private var questionStarted = 0L
    private var job: Job? = null

    init { next() }

    fun next() {
        job?.cancel()
        job = viewModelScope.launch {
            val s = settings.current()
            val pool = content.scanPositions()
            val near = pool.filter { kotlin.math.abs(it.rating - s.rating) < 350 }.ifEmpty { pool }
            val p = near.random()
            val fen = p.startFen
            _state.update {
                it.copy(phase = ScanPhase.SHOW, puzzle = p, fen = fen, orientation = Rules.sideToMove(fen), lastMove = p.setupMove,
                    questions = emptyList(), index = 0, answers = emptyList(), scan = null, focused = null, playFeedback = null, playCorrect = null, flash = null)
            }
            val analysisJob = async(Dispatchers.Default) {
                val rep = BoardAnalyzer.analyze(fen)
                report = rep
                threat = runCatching { threatProbe.probe(fen, depth = 10) }.getOrNull()
                analysis = runCatching { scheduler.analyze(fen, depth = 11, multiPv = 2) }.getOrNull()
            }
            for (sec in s.scanSeconds downTo 1) {
                _state.update { it.copy(secondsLeft = sec) }
                delay(1000)
            }
            _state.update { it.copy(phase = ScanPhase.LOADING, secondsLeft = 0) }
            analysisJob.await()
            val rep = report ?: return@launch
            val scan = ThoughtProcessCoach.radar(rep, threat, analysis)
            val qs = buildQuestions(rep, threat, scan.temperature)
            questionStarted = System.currentTimeMillis()
            _state.update { it.copy(phase = ScanPhase.QUIZ, questions = qs, index = 0, scan = scan) }
        }
    }

    private fun buildQuestions(r: PositionReport, threat: Threat?, temp: Temperature): List<ScanQuestion> {
        val me = r.sideToMove
        val them = me.opposite
        val qs = mutableListOf<ScanQuestion>()
        qs += if (threat != null && threat.isReal) {
            ScanQuestion.SquareQ("R · What does ${them.label} threaten? Tap the square their piece wants to go to (or the piece itself).", setOf(threat.move.to, threat.move.from), Blindspot.IGNORED_THREAT)
        } else {
            ScanQuestion.ChoiceQ("R · Does ${them.label} have a real threat right now?", listOf("Yes", "No"), if (threat?.isReal == true) 0 else 1, Blindspot.IGNORED_THREAT)
        }
        val loose = r.loose.filter { it.kind != PKind.PAWN }
        qs += if (loose.isNotEmpty()) ScanQuestion.SquareQ("A · Tap an undefended piece (any colour, not pawns).", loose.map { it.square }.toSet(), Blindspot.LOOSE_PIECES)
        else ScanQuestion.ChoiceQ("A · How many undefended pieces (not pawns) are on the board?", listOf("0", "1", "2", "3+"), 0, Blindspot.LOOSE_PIECES)

        val pool = mutableListOf<ScanQuestion>()
        val myActivity = r.activity.filter { it.piece.color == me }.sortedBy { it.score }
        if (myActivity.size >= 3) pool += ScanQuestion.SquareQ("A · Tap your worst-placed piece.", myActivity.take(2).map { it.piece.square }.toSet(), Blindspot.PASSIVE_PLAN)
        val breaks = r.pawnBreaks.getValue(me)
        if (breaks.isNotEmpty()) pool += ScanQuestion.SquareQ("A · Tap a pawn that can make a pawn break.", breaks.map { it.mv.from }.toSet(), Blindspot.PASSIVE_PLAN)
        pool += ScanQuestion.ChoiceQ("D · How many checks do you have?", listOf("0", "1", "2", "3+"), r.checks.size.coerceAtMost(3), Blindspot.MISSED_FORCING)
        val dw = r.kingSafety.getValue(PColor.WHITE).danger
        val db = r.kingSafety.getValue(PColor.BLACK).danger
        pool += ScanQuestion.ChoiceQ("A · Whose king is less safe?", listOf("White", "Black", "Equal"), when { dw - db >= 15 -> 0; db - dw >= 15 -> 1; else -> 2 }, Blindspot.KING_SAFETY)
        qs += pool.shuffled().first()
        qs += ScanQuestion.ChoiceQ("🌡 Thermometer: how hot is this position for ${me.label}?", listOf("Calm", "Tense", "Critical"), temp.ordinal, Blindspot.TIME_SINK)
        return qs
    }

    fun tapSquare(sq: Int) {
        val s = _state.value
        val q = s.questions.getOrNull(s.index) as? ScanQuestion.SquareQ ?: return
        answer(q, sq in q.answers, Sq.name(sq))
    }

    fun choose(i: Int) {
        val s = _state.value
        val q = s.questions.getOrNull(s.index) as? ScanQuestion.ChoiceQ ?: return
        answer(q, i == q.correct, q.options[i])
    }

    private fun answer(q: ScanQuestion, correct: Boolean, given: String) {
        val t = System.currentTimeMillis() - questionStarted
        val s = _state.value
        val answers = s.answers + ScanAnswer(q, correct, given, t)
        _state.update { it.copy(answers = answers, flash = correct, correctTotal = it.correctTotal + if (correct) 1 else 0, questionTotal = it.questionTotal + 1) }
        viewModelScope.launch {
            repo.record(Module.SCAN, s.puzzle?.id ?: "", correct, t, q.blindspot, q.text)
            delay(450)
            questionStarted = System.currentTimeMillis()
            if (s.index + 1 >= s.questions.size) {
                _state.update { it.copy(phase = ScanPhase.REVEAL, flash = null, positions = it.positions + 1) }
                val missed = answers.filter { !it.correct }
                val p = s.puzzle
                if (missed.isNotEmpty() && p != null) {
                    repo.addMistake(
                        "scan:${p.id}", missed.first().question.blindspot, p.startFen, p.solution.map { it.uci },
                        "Run RADAR, then find the best move.", missed.joinToString("\n") { it.question.text }, Module.SCAN,
                    )
                }
            } else {
                _state.update { it.copy(index = it.index + 1, flash = null) }
            }
        }
    }

    fun focus(step: RadarStep?) = _state.update { it.copy(focused = step) }

    fun startPlay() = _state.update { it.copy(phase = ScanPhase.PLAY, focused = null) }

    fun play(mv: Mv) {
        val s = _state.value
        val p = s.puzzle ?: return
        val best = p.solution.first()
        val after = Rules.play(s.fen, mv) ?: return
        val ok = mv == best || Rules.isCheckmate(after)
        _state.update {
            it.copy(
                phase = ScanPhase.DONE, playCorrect = ok, fen = after, lastMove = mv,
                playFeedback = if (ok) "Correct! ${Rules.san(s.fen, mv)} is the move." else "Best was ${Rules.san(s.fen, best)}. Your scan should have pointed there: check the overlays.",
            )
        }
        viewModelScope.launch {
            repo.record(Module.SCAN, "${p.id}:move", ok, 0, if (ok) null else Blindspot.fromThemes(p.themes))
            repo.updateRating(p.rating, if (ok) 1.0 else 0.0, "scan", kFactor = 8.0)
            if (!ok) repo.addMistake("scanmove:${p.id}", Blindspot.fromThemes(p.themes), p.startFen, p.solution.map { it.uci }, "Find the best move.", "Themes: ${p.themes.joinToString()}", Module.SCAN)
        }
    }
}
