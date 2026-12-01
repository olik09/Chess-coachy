package com.chesscoachy.tournament

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.chess.GameState
import com.chesscoachy.chess.GameStatus
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.chess.analysis.Temperature
import com.chesscoachy.chess.clock.FischerClock
import com.chesscoachy.coach.ThoughtProcessCoach
import com.chesscoachy.data.db.GameRecord
import com.chesscoachy.data.repo.Module
import com.chesscoachy.data.repo.TrainingRepository
import com.chesscoachy.data.settings.SettingsRepository
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.engine.BotProfile
import com.chesscoachy.engine.EnginePriority
import com.chesscoachy.engine.EngineScheduler
import com.chesscoachy.engine.HumanBot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class AlertLevel { INFO, WARN, CRITICAL }
data class GameAlert(val text: String, val level: AlertLevel)

data class GameUi(
    val fen: String = com.chesscoachy.chess.START_FEN,
    val lastMove: Mv? = null,
    val userColor: PColor = PColor.WHITE,
    val bot: BotProfile? = null,
    val whiteMs: Long = 300_000,
    val blackMs: Long = 300_000,
    val running: PColor? = null,
    val sanMoves: List<String> = emptyList(),
    val over: Boolean = false,
    val resultText: String? = null,
    val alert: GameAlert? = null,
    val temperature: Temperature? = null,
    val botThinking: Boolean = false,
    val gameId: Long? = null,
    val hints: Boolean = true,
    val ratingDelta: Int? = null,
    val moves: List<Mv> = emptyList(),
)

@HiltViewModel
class GameViewModel @Inject constructor(
    private val scheduler: EngineScheduler,
    private val repo: TrainingRepository,
    private val settings: SettingsRepository,
    private val arena: ArenaManager,
) : ViewModel() {
    private val _s = MutableStateFlow(GameUi())
    val state: StateFlow<GameUi> = _s

    private val game = GameState()
    private val clock = FischerClock(5 * 60_000L, 3_000L)
    private lateinit var bot: HumanBot
    private var started = false
    private var round = -1
    private var botJob: Job? = null
    private var coachJob: Job? = null
    private var lowTimeWarned = false
    private var sinkWarned = false
    private var routineTurn = false
    private var lastWhiteEval: Int? = null
    private var ended = false

    fun start(botId: String, color: String, round: Int) {
        if (started) return
        started = true
        this.round = round
        val profile = HumanBot.ROSTER.firstOrNull { it.id == botId } ?: HumanBot.ROSTER.first()
        bot = HumanBot(scheduler, profile)
        val user = when (color) { "white" -> PColor.WHITE; "black" -> PColor.BLACK; else -> if (Math.random() < 0.5) PColor.WHITE else PColor.BLACK }
        viewModelScope.launch {
            val hints = settings.current().coachHintsInGames
            _s.update { it.copy(userColor = user, bot = profile, hints = hints) }
            runCatching { scheduler.run(EnginePriority.BOT_MOVE) { it.newGame() } }
            clock.start(PColor.WHITE)
            tick()
            if (user == PColor.WHITE) onUserTurn() else botTurn()
        }
    }

    private fun tick() = viewModelScope.launch {
        while (!ended) {
            delay(100)
            val user = _s.value.userColor
            _s.update { it.copy(whiteMs = clock.remaining(PColor.WHITE), blackMs = clock.remaining(PColor.BLACK), running = clock.running) }
            clock.flagged()?.let { flagged ->
                val score = if (flagged == user) 0.0 else 1.0
                end(score, if (flagged == PColor.WHITE) "0-1" else "1-0", "time", "${flagged.label} flagged")
                return@launch
            }
            if (!_s.value.hints || clock.running != user) continue
            val mine = clock.remaining(user)
            if (!lowTimeWarned && mine < 30_000) {
                lowTimeWarned = true
                alert("⏱ Under 30 s: Gear 1 only. Safe moves, live on the +3 s increment.", AlertLevel.WARN)
            }
            if (!sinkWarned && routineTurn && clock.currentThinkMs() > 25_000) {
                sinkWarned = true
                alert("⏱ 25 s on a routine move! Recaptures and book moves are Gear 1 (≤ 3 s).", AlertLevel.WARN)
            }
        }
    }

    private fun alert(text: String, level: AlertLevel) = _s.update { it.copy(alert = GameAlert(text, level)) }

    fun userMove(mv: Mv) {
        val s = _s.value
        if (s.over || game.sideToMove != s.userColor) return
        val thinkMs = clock.currentThinkMs()
        val prevTo = game.lastMove?.mv?.to
        val fenBefore = game.fen
        if (!apply(mv)) return
        if (_s.value.hints && thinkMs > 25_000 && ThoughtProcessCoach.isRoutine(fenBefore, mv, prevTo, game.ply - 1, Rules.legalMoves(fenBefore).size) && game.ply > 2) {
            viewModelScope.launch { repo.record(Module.TOURNAMENT, "timesink", false, thinkMs, Blindspot.TIME_SINK) }
        }
        if (!ended) botTurn()
    }

    private fun apply(mv: Mv): Boolean {
        val rec = game.play(mv) ?: return false
        clock.press()
        _s.update { it.copy(fen = game.fen, lastMove = mv, sanMoves = game.sanMoves(), moves = game.history.map { h -> h.mv }, alert = if (rec.mover == it.userColor) null else it.alert) }
        checkEnd()
        return true
    }

    private fun checkEnd() {
        val user = _s.value.userColor
        when (game.status) {
            GameStatus.CHECKMATE -> {
                val loser = game.sideToMove
                end(if (loser == user) 0.0 else 1.0, if (loser == PColor.WHITE) "0-1" else "1-0", "checkmate", "Checkmate")
            }
            GameStatus.STALEMATE -> end(0.5, "1/2-1/2", "stalemate", "Stalemate")
            GameStatus.DRAW_REPETITION -> end(0.5, "1/2-1/2", "repetition", "Draw by repetition")
            GameStatus.DRAW_FIFTY -> end(0.5, "1/2-1/2", "50-move rule", "Draw (50 moves)")
            GameStatus.DRAW_MATERIAL -> end(0.5, "1/2-1/2", "insufficient material", "Draw (insufficient material)")
            else -> Unit
        }
    }

    private fun botTurn() {
        botJob?.cancel()
        botJob = viewModelScope.launch {
            _s.update { it.copy(botThinking = true) }
            val t0 = System.currentTimeMillis()
            val botColor = _s.value.userColor.opposite
            val decision = runCatching {
                bot.decide(game.fen, game.sanMoves(), clock.remaining(botColor), clock.incrementMs, game.ply / 2 + 1)
            }.getOrElse { Rules.legalMoves(game.fen).randomOrNull()?.let { m -> com.chesscoachy.engine.BotDecision(m, 800, false, null) } }
            if (decision == null || ended) return@launch
            val wait = decision.thinkMs - (System.currentTimeMillis() - t0)
            if (wait > 0) delay(wait)
            if (ended) return@launch
            _s.update { it.copy(botThinking = false) }
            if (apply(decision.move) && !ended) onUserTurn()
        }
    }

    private fun onUserTurn() {
        sinkWarned = false
        val fen = game.fen
        val last = game.lastMove
        val legal = Rules.legalMoves(fen)
        routineTurn = game.ply < 12 || legal.size == 1 || (last?.captured != null && legal.any { it.to == last.mv.to && Rules.isCapture(fen, it) })
        if (!_s.value.hints) return
        coachJob?.cancel()
        coachJob = viewModelScope.launch {
            val report = withContext(Dispatchers.Default) { BoardAnalyzer.analyze(fen) }
            val analysis = runCatching { scheduler.analyze(fen, depth = 9, multiPv = 2, priority = EnginePriority.BACKGROUND) }.getOrNull()
            if (game.fen != fen || ended) return@launch
            val (temp, reasons) = ThoughtProcessCoach.refineTemperature(report, analysis)
            val white = analysis?.whiteScore()
            val swing = if (white != null && lastWhiteEval != null) kotlin.math.abs(white - lastWhiteEval!!) else 0
            lastWhiteEval = white ?: lastWhiteEval
            _s.update { it.copy(temperature = temp) }
            when {
                swing >= 150 && game.ply > 6 -> alert("⚡ Turning point: the evaluation just swung. STOP — use your increment and run RADAR.", AlertLevel.CRITICAL)
                temp == Temperature.CRITICAL -> alert("🌡 CRITICAL · ${reasons.firstOrNull() ?: ""}. Gear 3: 15–30 s, forcing moves first.", AlertLevel.CRITICAL)
                temp == Temperature.TENSE -> alert("🌡 Tense · Gear 2: RADAR + compare 2 candidates (≤ 10 s).", AlertLevel.INFO)
                else -> alert("🌡 Calm · Gear 1: improve your worst piece and bank time.", AlertLevel.INFO)
            }
        }
    }

    fun resign() {
        if (ended) return
        val user = _s.value.userColor
        end(0.0, if (user == PColor.WHITE) "0-1" else "1-0", "resignation", "You resigned")
    }

    fun pause() = clock.pause()
    fun resume() = clock.resume()

    private fun end(score: Double, result: String, endedBy: String, text: String) {
        if (ended) return
        ended = true
        botJob?.cancel(); coachJob?.cancel()
        clock.stop()
        val s = _s.value
        val profile = s.bot ?: return
        val verdict = when (score) { 1.0 -> "You won!"; 0.5 -> "Draw."; else -> "You lost." }
        _s.update { it.copy(over = true, resultText = "$text · $verdict", running = null, botThinking = false) }
        viewModelScope.launch {
            val record = GameRecord(
                pgn = game.pgn(mapOf("Event" to "Coachy 5+3", "White" to if (s.userColor == PColor.WHITE) "You" else profile.label, "Black" to if (s.userColor == PColor.BLACK) "You" else profile.label, "TimeControl" to "300+3"), result),
                uciMoves = game.history.joinToString(" ") { it.mv.uci },
                result = result, userColor = s.userColor.name.lowercase(), botId = profile.id, botName = profile.name, botElo = profile.elo,
                moveTimesMs = clock.moveTimes.joinToString(","), clockAfterMs = clock.clockAfter.joinToString(","),
                endedBy = endedBy, playedAt = System.currentTimeMillis(),
            )
            val id = repo.saveGame(record)
            val before = settings.current().rating
            val after = repo.updateRating(profile.elo, score, "game", kFactor = 20.0)
            repo.record(Module.TOURNAMENT, "game:$id", score >= 0.5, 0)
            if (round >= 0) arena.report(round, score, id)
            _s.update { it.copy(gameId = id, ratingDelta = after - before) }
        }
    }
}
