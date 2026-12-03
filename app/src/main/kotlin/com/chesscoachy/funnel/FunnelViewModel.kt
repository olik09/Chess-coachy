package com.chesscoachy.funnel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.chess.analysis.CandidateKind
import com.chesscoachy.chess.analysis.PositionReport
import com.chesscoachy.coach.MoveDiagnosis
import com.chesscoachy.coach.RadarScan
import com.chesscoachy.coach.ThoughtProcessCoach
import com.chesscoachy.coach.llm.LlmCoach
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
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class FunnelStep { LOADING, THREAT, CANDIDATES, REFUTE, DECIDE, RESULT }

data class CandidateEval(
    val mv: Mv,
    val san: String,
    val kind: String,
    val evalCp: Int? = null,
    val bestReplySan: String? = null,
    val bestReply: Mv? = null,
    val userReplySan: String? = null,
    val replyCorrect: Boolean? = null,
)

data class FunnelState(
    val step: FunnelStep = FunnelStep.LOADING,
    val puzzle: Puzzle? = null,
    val rootFen: String = "",
    val boardFen: String = "",
    val me: PColor = PColor.WHITE,
    val lastMove: Mv? = null,
    val threat: Threat? = null,
    val threatVerdict: String? = null,
    val threatCorrect: Boolean? = null,
    val candidates: List<CandidateEval> = emptyList(),
    val nudge: String? = null,
    val refuteIndex: Int = 0,
    val refuteMessage: String? = null,
    val waitingEngine: Boolean = false,
    val engineBestSan: String? = null,
    val missedBest: String? = null,
    val finalMove: Mv? = null,
    val finalVerdict: String? = null,
    val finalGood: Boolean? = null,
    val diagnosis: MoveDiagnosis? = null,
    val scan: RadarScan? = null,
    val llmText: String? = null,
    val llmAvailable: Boolean = false,
    val solved: Int = 0,
    val total: Int = 0,
    val hints: List<com.chesscoachy.common.Hint> = emptyList(),
    val hintsUsed: Int = 0,
)

@HiltViewModel
class FunnelViewModel @Inject constructor(
    private val content: ContentRepository,
    private val scheduler: EngineScheduler,
    private val threatProbe: ThreatProbe,
    private val repo: TrainingRepository,
    private val settings: SettingsRepository,
    private val llm: LlmCoach,
) : ViewModel() {
    private val _s = MutableStateFlow(FunnelState())
    val state: StateFlow<FunnelState> = _s
    private var report: PositionReport? = null
    private var rootAnalysis: Deferred<Analysis?>? = null
    private var threatDeferred: Deferred<Threat?>? = null
    private var replyAnalysis: Deferred<Analysis?>? = null
    private var job: Job? = null
    private var nudged = false

    init { next() }

    fun hint() = _s.update { it.copy(hintsUsed = (it.hintsUsed + 1).coerceAtMost(it.hints.size)) }

    private fun ring(sq: Int, c: androidx.compose.ui.graphics.Color) = com.chesscoachy.ui.board.BoardOverlay(marks = listOf(com.chesscoachy.ui.board.SquareMark(sq, c, com.chesscoachy.ui.board.MarkStyle.RING)))

    private fun setThreatHints() = viewModelScope.launch {
        val base = com.chesscoachy.common.Hint("Start from their last move (yellow squares). What does that piece attack now? What line did it open behind it? Is any of your pieces loose?")
        _s.update { it.copy(hints = listOf(base), hintsUsed = 0) }
        val t = threatDeferred?.await() ?: return@launch
        val extra = if (t.isReal) com.chesscoachy.common.Hint("Their dangerous piece is ringed. Where does it want to go?", ring(t.move.from, com.chesscoachy.ui.theme.Coach.Threat))
        else com.chesscoachy.common.Hint("Count attackers and defenders on your pieces: if nothing of yours can be won and no mate is threatened, there is no REAL threat.")
        _s.update { if (it.step == FunnelStep.THREAT) it.copy(hints = listOf(base, extra)) else it }
    }

    private fun setCandidateHints() {
        val r = report ?: return
        val forcing = (r.checks + r.captures.filter { it.see >= 0 } + r.threats).distinctBy { it.mv }
        _s.update {
            it.copy(hintsUsed = 0, hints = listOf(
                com.chesscoachy.common.Hint("D · You have ${r.checks.size} check(s), ${r.captures.size} capture(s) and ${r.threats.size} threat-making move(s). Strong players look at these FIRST, then 1 quiet improving move."),
                com.chesscoachy.common.Hint("All your forcing moves are drawn in blue. Pick the 2–3 most promising.", com.chesscoachy.ui.board.BoardOverlay(arrows = forcing.map { c -> com.chesscoachy.ui.board.Arrow(c.mv.from, c.mv.to, com.chesscoachy.ui.theme.Coach.Forcing, dashed = true) })),
            ))
        }
    }

    fun next() {
        job?.cancel()
        nudged = false
        job = viewModelScope.launch {
            val rating = settings.current().rating
            val pool = content.funnelPositions()
            val p = pool.filter { kotlin.math.abs(it.rating - rating) < 400 }.ifEmpty { pool }.random()
            val fen = p.startFen
            _s.update {
                FunnelState(step = FunnelStep.LOADING, puzzle = p, rootFen = fen, boardFen = fen, me = Rules.sideToMove(fen), lastMove = p.setupMove,
                    solved = it.solved, total = it.total, llmAvailable = llm.available())
            }
            report = BoardAnalyzer.analyze(fen)
            threatDeferred = async { runCatching { threatProbe.probe(fen, depth = 11) }.getOrNull() }
            rootAnalysis = async { runCatching { scheduler.analyze(fen, depth = 13, multiPv = 3) }.getOrNull() }
            if (report!!.inCheck) {
                _s.update { it.copy(step = FunnelStep.CANDIDATES, threatVerdict = "You're in check: the threat is the check itself. List every way out.") }
                setCandidateHints()
            } else {
                _s.update { it.copy(step = FunnelStep.THREAT) }
                setThreatHints()
            }
        }
    }

    // ---- Step 1: threat
    fun answerThreat(tapped: Int?) {
        if (_s.value.step != FunnelStep.THREAT || _s.value.threatVerdict != null) return
        viewModelScope.launch {
            _s.update { it.copy(waitingEngine = true) }
            val t = threatDeferred?.await()
            val real = t?.isReal == true
            val correct = if (real) tapped != null && (tapped == t!!.move.to || tapped == t.move.from) else tapped == null
            val verdict = when {
                t == null -> "Couldn't evaluate the threat."
                real && correct -> "✓ Yes! " + com.chesscoachy.coach.MoveExplainer.threatStory(_s.value.rootFen, t)
                real -> "✗ They DO have a threat. " + com.chesscoachy.coach.MoveExplainer.threatStory(_s.value.rootFen, t) + "\nAlways ask 'what is their threat?' before your own move."
                correct -> "✓ Right: no real threat. " + com.chesscoachy.coach.MoveExplainer.threatStory(_s.value.rootFen, t)
                else -> "✗ No real threat here. " + com.chesscoachy.coach.MoveExplainer.threatStory(_s.value.rootFen, t) + "\nDon't defend against ghosts."
            }
            _s.update { it.copy(threat = t, threatVerdict = verdict, threatCorrect = correct, waitingEngine = false) }
            repo.record(Module.FUNNEL, "${_s.value.puzzle?.id}:threat", correct, 0, Blindspot.IGNORED_THREAT)
        }
    }

    fun toCandidates() { _s.update { it.copy(step = FunnelStep.CANDIDATES) }; setCandidateHints() }

    // ---- Step 2: candidates
    fun addCandidate(mv: Mv) {
        val s = _s.value
        if (s.step != FunnelStep.CANDIDATES) return
        if (s.candidates.any { it.mv == mv } || s.candidates.size >= 3) return
        val r = report ?: return
        val kinds = (r.checks + r.captures + r.threats).firstOrNull { it.mv == mv }?.kinds ?: setOf(CandidateKind.QUIET)
        _s.update { it.copy(candidates = it.candidates + CandidateEval(mv, Rules.san(s.rootFen, mv), ThoughtProcessCoach.candidateKindLabel(kinds)), nudge = null) }
    }

    fun removeCandidate(i: Int) = _s.update { it.copy(candidates = it.candidates.filterIndexed { idx, _ -> idx != i }) }

    fun testCandidates() {
        val s = _s.value
        val r = report ?: return
        val legal = Rules.legalMoves(s.rootFen).size
        if (s.candidates.size < minOf(2, legal)) { _s.update { it.copy(nudge = "Pick at least 2 candidates: comparing is the whole point.") }; return }
        val forcing = (r.checks + r.captures.filter { it.see >= 0 }).distinctBy { it.mv }
        val hasForcing = s.candidates.any { it.kind != "Quiet" }
        if (!nudged && forcing.isNotEmpty() && !hasForcing) {
            nudged = true
            _s.update { it.copy(nudge = "D · You have ${r.checks.size} check(s) and ${r.captures.size} capture(s). A 2000 looks at forcing moves first. Add one, or test anyway.") }
            return
        }
        startRefute(0)
    }

    // ---- Step 3: refute
    private fun startRefute(i: Int) {
        val s = _s.value
        val c = s.candidates.getOrNull(i) ?: return toDecide()
        val after = Rules.play(s.rootFen, c.mv) ?: return
        replyAnalysis = viewModelScope.async { runCatching { scheduler.analyze(after, depth = 12, multiPv = 3) }.getOrNull() }
        _s.update { it.copy(step = FunnelStep.REFUTE, refuteIndex = i, boardFen = after, lastMove = c.mv, refuteMessage = null, hintsUsed = 0,
            hints = listOf(com.chesscoachy.common.Hint("Be your opponent. After ${c.san}: what did your move leave undefended? Which checks and captures do they have now?"))) }
        viewModelScope.launch {
            val best = replyAnalysis?.await()?.best?.move?.let(Mv::fromUci) ?: return@launch
            _s.update { st -> if (st.step == FunnelStep.REFUTE && st.refuteIndex == i) st.copy(hints = st.hints.take(1) + com.chesscoachy.common.Hint("Their best reply uses the ringed piece.", ring(best.from, com.chesscoachy.ui.theme.Coach.Threat))) else st }
        }
    }

    fun opponentReply(mv: Mv) {
        val s = _s.value
        if (s.step != FunnelStep.REFUTE || s.refuteMessage != null) return
        viewModelScope.launch {
            _s.update { it.copy(waitingEngine = true) }
            val a = replyAnalysis?.await()
            val best = a?.best
            val bestMv = best?.move?.let(Mv::fromUci)
            val c = s.candidates[s.refuteIndex]
            val userLine = a?.lines?.firstOrNull { it.move == mv.uci }
            val userScore = userLine?.score ?: runCatching { scheduler.run { it.analyze(s.boardFen, depth = 10, searchMoves = listOf(mv.uci)) }.best?.score }.getOrNull()
            val correct = bestMv == mv || (best != null && userScore != null && best.score - userScore <= 40)
            val evalForMe = best?.let { -it.score }
            val bestSan = bestMv?.let { Rules.san(s.boardFen, it) }
            val updated = c.copy(evalCp = evalForMe, bestReply = bestMv, bestReplySan = bestSan, userReplySan = Rules.san(s.boardFen, mv), replyCorrect = correct)
            val msg = buildString {
                append(if (correct) "✓ You found their best reply" else "✗ Their best reply is $bestSan")
                append(". After ${c.san}: ${com.chesscoachy.chess.EvalMath.formatCp(evalForMe, null)} for you.")
                if (evalForMe != null && evalForMe < -150) append(" This candidate is REFUTED — exactly what the funnel is for.")
            }
            _s.update { st -> st.copy(candidates = st.candidates.mapIndexed { i, x -> if (i == st.refuteIndex) updated else x }, refuteMessage = msg, waitingEngine = false, boardFen = Rules.play(st.boardFen, mv) ?: st.boardFen, lastMove = mv) }
            repo.record(Module.FUNNEL, "${s.puzzle?.id}:refute${s.refuteIndex}", correct, 0, Blindspot.NO_BLUNDER_CHECK)
        }
    }

    fun nextRefute() = startRefute(_s.value.refuteIndex + 1)

    // ---- Step 4: decide
    private fun toDecide() {
        viewModelScope.launch {
            _s.update { it.copy(waitingEngine = true) }
            val root = rootAnalysis?.await()
            val s = _s.value
            val bestMv = root?.best?.move?.let(Mv::fromUci)
            val bestSan = bestMv?.let { Rules.san(s.rootFen, it) }
            val missed = if (bestMv != null && s.candidates.none { it.mv == bestMv }) {
                val r = report
                val kinds = r?.let { (it.checks + it.captures + it.threats).firstOrNull { c -> c.mv == bestMv }?.kinds } ?: setOf(CandidateKind.QUIET)
                "The engine's top move wasn't on your list: $bestSan (${ThoughtProcessCoach.candidateKindLabel(kinds)})."
            } else null
            _s.update { it.copy(hints = emptyList(), hintsUsed = 0, step = FunnelStep.DECIDE, boardFen = s.rootFen, lastMove = s.puzzle?.setupMove, engineBestSan = bestSan, missedBest = missed, waitingEngine = false) }
        }
    }

    fun finalMove(mv: Mv) {
        val s = _s.value
        if (s.step != FunnelStep.DECIDE) return
        viewModelScope.launch {
            _s.update { it.copy(waitingEngine = true) }
            val root = rootAnalysis?.await()
            val after = Rules.play(s.rootFen, mv) ?: return@launch
            val afterAnalysis = runCatching { scheduler.analyze(after, depth = 12) }.getOrNull()
            val bestScore = root?.best?.score ?: 0
            val myScore = -(afterAnalysis?.best?.score ?: 0)
            val loss = (bestScore - myScore).coerceAtLeast(0)
            val good = loss <= 60 || Rules.isCheckmate(after)
            val verdict = when {
                good -> "✓ Excellent decision: ${Rules.san(s.rootFen, mv)} (loses only ${loss / 100.0} pawns vs the engine)."
                loss <= 150 -> "~ Playable but imprecise: ${Rules.san(s.rootFen, mv)} costs ${loss / 100.0} pawns."
                else -> "✗ ${Rules.san(s.rootFen, mv)} costs ${loss / 100.0} pawns."
            }
            val threat = threatDeferred?.await()
            val diag = if (!good && root != null && afterAnalysis != null) ThoughtProcessCoach.diagnose(s.rootFen, mv, root, afterAnalysis, threat) else null
            val scan = report?.let { ThoughtProcessCoach.radar(it, threat, root) }
            _s.update {
                it.copy(step = FunnelStep.RESULT, finalMove = mv, finalVerdict = verdict, finalGood = good, diagnosis = diag, scan = scan,
                    boardFen = after, lastMove = mv, waitingEngine = false, solved = it.solved + if (good) 1 else 0, total = it.total + 1)
            }
            val p = s.puzzle ?: return@launch
            repo.record(Module.FUNNEL, p.id, good, 0, diag?.blindspot)
            repo.updateRating(p.rating, if (good) 1.0 else if (loss <= 150) 0.5 else 0.0, "funnel", kFactor = 12.0)
            if (diag != null) {
                val sol = root?.best?.pv?.take(3) ?: p.solution.map { it.uci }
                repo.addMistake("funnel:${p.id}", diag.blindspot, s.rootFen, sol, "Threat → candidates → refute. Find the best move.", diag.explanation, Module.FUNNEL)
            }
        }
    }

    fun askLlm() {
        val s = _s.value
        viewModelScope.launch {
            val facts = buildString {
                appendLine("Position FEN: ${s.rootFen}. ${s.me.label} to move.")
                s.threat?.let { appendLine("Opponent threat if we pass: ${it.san} (${it.severity}).") }
                s.candidates.forEach { appendLine("Candidate ${it.san} [${it.kind}]: eval ${it.evalCp} cp, refuted by ${it.bestReplySan}.") }
                appendLine("Engine best: ${s.engineBestSan}. Player chose: ${s.finalMove?.let { Rules.san(s.rootFen, it) }}. Verdict: ${s.finalVerdict}")
                s.diagnosis?.let { appendLine("Blindspot: ${it.blindspot.title}. ${it.explanation}") }
                s.scan?.steps?.forEach { st -> appendLine("${st.key.title}: ${st.findings.joinToString(" ")}") }
            }
            _s.update { it.copy(llmText = "…") }
            val r = llm.explain(facts)
            _s.update { it.copy(llmText = r.getOrElse { e -> "Coach unavailable: ${e.message}" }) }
        }
    }
}
