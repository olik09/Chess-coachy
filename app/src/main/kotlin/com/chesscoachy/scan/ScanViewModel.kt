package com.chesscoachy.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.common.Hint
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.MarkStyle
import com.chesscoachy.ui.board.SquareMark
import com.chesscoachy.ui.theme.Coach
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

/** Coaching attached to every scan question: how to find it, hints, and why. */
data class Teach(
    val tip: String,
    val hints: List<com.chesscoachy.common.Hint>,
    val why: String,
    val overlay: com.chesscoachy.ui.board.BoardOverlay,
)

sealed interface ScanQuestion {
    val text: String
    val blindspot: Blindspot
    val teach: Teach
    data class SquareQ(override val text: String, val answers: Set<Int>, override val blindspot: Blindspot, override val teach: Teach) : ScanQuestion
    data class ChoiceQ(override val text: String, val options: List<String>, val correct: Int, override val blindspot: Blindspot, override val teach: Teach) : ScanQuestion
}

data class ScanAnswer(val question: ScanQuestion, val correct: Boolean, val given: String, val timeMs: Long)

data class ScanState(
    val learn: Boolean = true,
    val playHints: List<Hint> = emptyList(),
    val playHintsUsed: Int = 0,
    val replay: List<com.chesscoachy.common.LinePos> = emptyList(),
    val replayIndex: Int = 0,
    val answeredCurrent: Boolean = false,
    val hintsUsed: Int = 0,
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

    private var started = false

    fun setMode(learn: Boolean) {
        if (started && _state.value.learn == learn) return
        started = true
        _state.update { it.copy(learn = learn) }
        next()
    }

    fun next() {
        job?.cancel()
        job = viewModelScope.launch {
            val s = settings.current()
            val pool = content.scanPositions()
            val near = pool.filter { kotlin.math.abs(it.rating - s.rating) < 350 }.ifEmpty { pool }
            val p = near.random()
            val fen = p.startFen
            _state.update {
                it.copy(phase = if (it.learn) ScanPhase.LOADING else ScanPhase.SHOW, puzzle = p, fen = fen, orientation = Rules.sideToMove(fen), lastMove = p.setupMove,
                    questions = emptyList(), index = 0, answers = emptyList(), scan = null, focused = null, playFeedback = null, playCorrect = null, flash = null,
                    answeredCurrent = false, hintsUsed = 0)
            }
            val analysisJob = async(Dispatchers.Default) {
                val rep = BoardAnalyzer.analyze(fen)
                report = rep
                threat = runCatching { threatProbe.probe(fen, depth = 14) }.getOrNull()
                analysis = runCatching { scheduler.analyze(fen, depth = 16, multiPv = 2) }.getOrNull()
            }
            if (!_state.value.learn) for (sec in s.scanSeconds downTo 1) {
                _state.update { it.copy(secondsLeft = sec) }
                delay(1000)
            }
            _state.update { it.copy(phase = ScanPhase.LOADING, secondsLeft = 0) }
            analysisJob.await()
            val rep = report ?: return@launch
            val scan = ThoughtProcessCoach.radar(rep, threat, analysis)
            val qs = buildQuestions(rep, threat, scan.temperature, fen, p.setupMove?.let { runCatching { Rules.san(p.fen, it) }.getOrNull() })
            questionStarted = System.currentTimeMillis()
            _state.update { it.copy(phase = ScanPhase.QUIZ, questions = qs, index = 0, scan = scan) }
        }
    }

    /** Their most dangerous try ("if it were their move"), explained move by move. */
    private fun threatStory(fen: String, t: Threat): String {
        val nullFen = Rules.nullMoveFen(fen) ?: return t.san
        val moves = Rules.parseSanLine(nullFen, t.line.joinToString(" ")) ?: listOf(t.move)
        return com.chesscoachy.coach.MoveExplainer.narrate(nullFen, moves.take(4), theirs = true)
    }

    /** Stockfish's best line for YOU, explained — always shown, highlighted when it's decisive. */
    private fun yourBestStory(fen: String): String {
        val a = analysis ?: return ""
        val best = a.best ?: return ""
        val pv = best.pv.take(5).map(com.chesscoachy.chess.Mv::fromUci)
        if (pv.isEmpty()) return ""
        val decisive = (best.mate ?: 0) > 0 || (best.score >= 300 && a.onlyMoveGap >= 150)
        val head = when {
            (best.mate ?: 0) > 0 -> "⚡ Don't miss YOUR chance: you have a forced mate in ${best.mate}!"
            decisive -> "⚡ Don't miss YOUR chance: Stockfish finds a winning blow (${"%+.1f".format(best.score / 100.0)})."
            else -> "Your move — Stockfish's choice (${"%+.1f".format(best.score / 100.0)} for you):"
        }
        return "\n\n$head\n" + com.chesscoachy.coach.MoveExplainer.narrate(fen, pv, verifiedWin = decisive)
    }

    private fun buildQuestions(r: PositionReport, threat: Threat?, temp: Temperature, fen: String, lastSan: String?): List<ScanQuestion> {
        val me = r.sideToMove
        val them = me.opposite
        val pos = com.chesscoachy.chess.Pos.fromFen(fen)
        val qs = mutableListOf<ScanQuestion>()
        val lastTip = "Start from their last move${lastSan?.let { " ($it, yellow squares)" } ?: ""}: what does that piece attack now? What line did it open behind it? Is anything of yours loose?"

        qs += if (threat != null && threat.isReal) {
            ScanQuestion.SquareQ(
                "R · What is ${them.label} threatening to play NEXT if you ignore it? Tap the square their piece wants to go to (or the piece itself).",
                setOf(threat.move.to, threat.move.from), Blindspot.IGNORED_THREAT,
                Teach(
                    lastTip,
                    listOf(
                        Hint("The threat is made by their ${pos[threat.move.from]?.kind?.label ?: "piece"}."),
                        Hint("That piece is ringed.", BoardOverlay(marks = listOf(SquareMark(threat.move.from, Coach.Threat, MarkStyle.RING)))),
                    ),
                    com.chesscoachy.coach.MoveExplainer.threatStory(fen, threat) +
                        "\nThat's why R (Reply) comes first in RADAR: deal with this before your own plans." + yourBestStory(fen),
                    BoardOverlay(arrows = listOf(Arrow(threat.move.from, threat.move.to, Coach.Threat))),
                ),
            )
        } else {
            ScanQuestion.ChoiceQ(
                "R · Does ${them.label} have a real threat right now?", listOf("Yes", "No"), if (threat?.isReal == true) 0 else 1, Blindspot.IGNORED_THREAT,
                Teach(
                    lastTip + " A real threat wins material or attacks the king. If nothing like that exists, answer No.",
                    listOf(Hint("Look at their pieces that attack yours: is any of your pieces attacked more times than defended?")),
                    (threat?.let {
                        "No real threat. " + com.chesscoachy.coach.MoveExplainer.threatStory(fen, it)
                    } ?: "No real threat: ${them.label} has no capture or check that wins anything.") + yourBestStory(fen),
                    threat?.let { BoardOverlay(arrows = listOf(Arrow(it.move.from, it.move.to, Coach.Calm, dashed = true))) } ?: BoardOverlay.EMPTY,
                ),
            )
        }

        val loose = r.practicalLoose
        val looseOverlay = BoardOverlay(marks = loose.map { SquareMark(it.square, Coach.Loose, MarkStyle.RING) })
        val looseTip = "For each piece ask: 'If it were captured, could its own side take back?' No recapture = loose. Check both colours."
        qs += if (loose.isNotEmpty()) ScanQuestion.SquareQ(
            "A · Tap an undefended piece (any colour, not pawns).", loose.map { it.square }.toSet(), Blindspot.LOOSE_PIECES,
            Teach(
                looseTip,
                listOf(
                    Hint("There ${if (loose.size == 1) "is 1 loose piece" else "are ${loose.size} loose pieces"}: ${loose.count { it.color == PColor.WHITE }} white, ${loose.count { it.color == PColor.BLACK }} black."),
                    Hint("One of them is ringed.", BoardOverlay(marks = listOf(SquareMark(loose.first().square, Coach.Loose, MarkStyle.RING)))),
                ),
                "Loose: " + loose.joinToString { "${it.color.label} ${it.label}" } + ". Loose pieces drop off: they're the targets of forks.",
                looseOverlay,
            ),
        ) else ScanQuestion.ChoiceQ(
            "A · How many undefended pieces (not pawns) are on the board?", listOf("0", "1", "2", "3+"), 0, Blindspot.LOOSE_PIECES,
            Teach(looseTip, listOf(Hint("Go piece by piece. Pieces next to their own king or in a pawn chain are usually defended.")), "Every piece is defended here — a solid position.", BoardOverlay.EMPTY),
        )

        val pool = mutableListOf<ScanQuestion>()
        // Plan questions (worst piece, pawn break) only when no tactic dominates the position.
        val quiet = temp != Temperature.CRITICAL
        val myActivity = r.activity.filter { it.piece.color == me }.sortedBy { it.score }
        if (quiet && myActivity.size >= 3) pool += ScanQuestion.SquareQ(
            "A · Tap your worst-placed piece.", myActivity.take(2).map { it.piece.square }.toSet(), Blindspot.PASSIVE_PLAN,
            Teach(
                "Count each piece's safe squares. Usual suspects: knight on the edge, bishop blocked by its own pawns, undeveloped piece, rook behind its own pawn.",
                listOf(Hint("It has only ${myActivity.first().mobility} safe square(s).")),
                "Least active: " + myActivity.take(3).joinToString { "${it.piece.label} (${it.mobility} safe squares${if (it.reasons.isNotEmpty()) ", " + it.reasons.joinToString() else ""})" } + ".",
                BoardOverlay(marks = myActivity.take(2).map { SquareMark(it.piece.square, Coach.Worst, MarkStyle.CORNER) }),
            ),
        )
        val breaks = r.pawnBreaks.getValue(me)
        if (quiet && breaks.isNotEmpty()) pool += ScanQuestion.SquareQ(
            "A · Tap a pawn that can make a pawn break.", breaks.map { it.mv.from }.toSet(), Blindspot.PASSIVE_PLAN,
            Teach(
                "A pawn break is a pawn push that touches an enemy pawn to open lines. Look at your pawns facing theirs.",
                listOf(Hint("Look at the ${Sq.fileName(Sq.file(breaks.first().mv.from))}-file.")),
                breaks.joinToString("; ") { "${it.label}: ${it.note}" } + ".",
                BoardOverlay(arrows = breaks.map { Arrow(it.mv.from, it.mv.to, Coach.Break) }),
            ),
        )
        pool += ScanQuestion.ChoiceQ(
            "D · How many checks do you have?", listOf("0", "1", "2", "3+"), r.checks.size.coerceAtMost(3), Blindspot.MISSED_FORCING,
            Teach(
                "Go piece by piece (queen, rooks, bishops, knights, pawns): which can reach a square that attacks the enemy king? Count even bad checks.",
                listOf(Hint("Look at the lines (files, diagonals) that lead to their king, and the knight jumps around it.")),
                if (r.checks.isEmpty()) "No checks here." else "Checks: " + r.checks.joinToString { it.san } + (if (r.mateInOne.isNotEmpty()) " — one is MATE!" else "."),
                BoardOverlay(arrows = r.checks.map { Arrow(it.mv.from, it.mv.to, Coach.Forcing) }),
            ),
        )
        val ws = r.kingSafety.getValue(PColor.WHITE)
        val bs = r.kingSafety.getValue(PColor.BLACK)
        pool += ScanQuestion.ChoiceQ(
            "A · Whose king is less safe?", listOf("White", "Black", "Equal"), when { ws.danger - bs.danger >= 15 -> 0; bs.danger - ws.danger >= 15 -> 1; else -> 2 }, Blindspot.KING_SAFETY,
            Teach(
                "For each king count: missing pawn shields in front of it, open files next to it, enemy pieces aiming at it, and escape squares.",
                listOf(Hint("Is either king still in the centre, or missing pawns in front of it?")),
                "White king danger ${ws.danger}/100 (${ws.attackersInZone} attackers near it, ${3 - ws.shelterPawns} missing shield pawns). Black king danger ${bs.danger}/100 (${bs.attackersInZone} attackers, ${3 - bs.shelterPawns} missing shield pawns).",
                BoardOverlay(marks = listOf(SquareMark(ws.kingSquare, if (ws.danger >= 45) Coach.Bad else Coach.Good, MarkStyle.RING), SquareMark(bs.kingSquare, if (bs.danger >= 45) Coach.Bad else Coach.Good, MarkStyle.RING))),
            ),
        )
        qs += pool.shuffled().first()
        qs += ScanQuestion.ChoiceQ(
            "🌡 Thermometer: how hot is this position for ${me.label}?", listOf("Calm", "Tense", "Critical"), temp.ordinal, Blindspot.TIME_SINK,
            Teach(
                "CALM = nothing touches, no threats. TENSE = pieces in contact, pins, checks. CRITICAL = something hangs, a king is under fire, a tactic exists, or only one move holds.",
                listOf(Hint("Use your previous answers: was there a real threat? Loose pieces? Checks?")),
                "${temp.label.uppercase()}: " + (_state.value.scan?.temperatureReasons?.joinToString("; ") ?: "") + ". " + temp.budgetHint,
                BoardOverlay.EMPTY,
            ),
        )
        return qs
    }

    fun hint() = _state.update { s ->
        val q = s.questions.getOrNull(s.index) ?: return@update s
        if (s.answeredCurrent) s else s.copy(hintsUsed = (s.hintsUsed + 1).coerceAtMost(q.teach.hints.size))
    }

    fun continueQuiz() {
        val s = _state.value
        questionStarted = System.currentTimeMillis()
        if (s.index + 1 >= s.questions.size) finishQuiz(s.answers)
        else _state.update { it.copy(index = it.index + 1, flash = null, answeredCurrent = false, hintsUsed = 0) }
    }

    private suspend fun addScanMistake(answers: List<ScanAnswer>) {
        val missed = answers.filter { !it.correct }
        val p = _state.value.puzzle
        if (missed.isNotEmpty() && p != null) {
            repo.addMistake(
                "scan:${p.id}", missed.first().question.blindspot, p.startFen, p.solution.map { it.uci },
                "Run RADAR, then find the best move.", missed.joinToString("\n") { it.question.text }, Module.SCAN,
            )
        }
    }

    private fun finishQuiz(answers: List<ScanAnswer>) {
        _state.update { it.copy(phase = ScanPhase.REVEAL, flash = null, positions = it.positions + 1, answeredCurrent = false) }
        viewModelScope.launch { addScanMistake(answers) }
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
        val s = _state.value
        if (s.answeredCurrent) return
        val t = System.currentTimeMillis() - questionStarted
        val clean = correct && s.hintsUsed == 0
        val answers = s.answers + ScanAnswer(q, correct, given, t)
        _state.update { it.copy(answers = answers, flash = correct, correctTotal = it.correctTotal + if (correct) 1 else 0, questionTotal = it.questionTotal + 1, answeredCurrent = it.learn) }
        viewModelScope.launch {
            repo.record(Module.SCAN, s.puzzle?.id ?: "", clean, t, q.blindspot, q.text)
            if (!s.learn) {
                delay(450)
                questionStarted = System.currentTimeMillis()
                if (s.index + 1 >= s.questions.size) finishQuiz(answers)
                else _state.update { it.copy(index = it.index + 1, flash = null) }
            }
        }
    }

    fun focus(step: RadarStep?) = _state.update { it.copy(focused = step) }

    fun startPlay() = _state.update { s ->
        val p = s.puzzle
        s.copy(phase = ScanPhase.PLAY, focused = null, playHintsUsed = 0,
            playHints = p?.let { com.chesscoachy.common.PuzzleHints.forMove(it.startFen, it.solution.first(), it.themes) } ?: emptyList())
    }

    fun playHint() = _state.update { it.copy(playHintsUsed = (it.playHintsUsed + 1).coerceAtMost(it.playHints.size)) }

    fun replayTo(i: Int) = _state.update { it.copy(replayIndex = i.coerceIn(0, (it.replay.size - 1).coerceAtLeast(0))) }

    fun play(mv: Mv) {
        val s = _state.value
        val p = s.puzzle ?: return
        val best = p.solution.first()
        val after = Rules.play(s.fen, mv) ?: return
        val ok = mv == best || Rules.isCheckmate(after)
        val replay = com.chesscoachy.common.Lines.build(p.fen, p.moves.map(Mv::fromUci))
        _state.update {
            it.copy(
                phase = ScanPhase.DONE, playCorrect = ok, fen = after, lastMove = mv, replay = replay, replayIndex = 1,
                playFeedback = if (ok) "Correct! ${Rules.san(s.fen, mv)} is the move." else "Best was ${Rules.san(s.fen, best)}. Use ◀ ▶ below to replay the whole solution and see why.",
            )
        }
        viewModelScope.launch {
            repo.record(Module.SCAN, "${p.id}:move", ok && s.playHintsUsed == 0, 0, if (ok) null else Blindspot.fromThemes(p.themes))
            repo.updateRating(p.rating, if (ok) 1.0 else 0.0, "scan", kFactor = 8.0)
            if (!ok) repo.addMistake("scanmove:${p.id}", Blindspot.fromThemes(p.themes), p.startFen, p.solution.map { it.uci }, "Find the best move.", "Themes: ${p.themes.joinToString()}", Module.SCAN)
        }
    }
}
