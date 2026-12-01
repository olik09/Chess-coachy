package com.chesscoachy.engine

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

enum class Personality(val title: String, val blurb: String) {
    AGGRESSIVE("Attacker", "Loves checks, sacrifices and king hunts. Punishes passivity, overpresses."),
    POSITIONAL("Grinder", "Solid, trades into better endgames, rarely blunders, squeezes slowly."),
    GAMBITEER("Trickster", "Plays dubious gambits and traps. Know your opening principles!"),
}

data class BotProfile(val id: String, val name: String, val elo: Int, val personality: Personality) {
    val label: String get() = "$name ($elo)"
}

data class BotDecision(val move: Mv, val thinkMs: Long, val fromBook: Boolean, val evalCp: Int?)

/**
 * Human-like opponent calibrated by sampling among Stockfish's top lines.
 *  - shallow depth for low ratings (tactical horizon ≈ human horizon)
 *  - softmax over line scores with a rating-dependent temperature
 *  - occasional "human" slips, more often at low ratings and in time trouble
 *  - personality bias on move types, gambit book for the Trickster
 * Stockfish's own UCI_Elo stops at 1320, so this covers the full 1000–2000 band.
 */
class HumanBot(
    private val scheduler: EngineScheduler,
    val profile: BotProfile,
    private val random: Random = Random.Default,
) {
    private val elo get() = profile.elo

    private fun depthFor(): Int = when {
        elo < 1100 -> 3
        elo < 1300 -> 4
        elo < 1500 -> 6
        elo < 1700 -> 8
        elo < 1900 -> 10
        else -> 12
    }

    private fun temperature(): Double = (12.0 + (2050 - elo) * 0.11).coerceAtLeast(8.0)
    private fun slipChance(timeTrouble: Boolean): Double =
        ((2150.0 - elo) / 9000.0).coerceIn(0.008, 0.13) * if (timeTrouble) 2.0 else 1.0

    suspend fun decide(fen: String, history: List<String>, myClockMs: Long, incrementMs: Long, moveNumber: Int): BotDecision {
        val legal = Rules.legalMoves(fen)
        val think = thinkTime(fen, legal.size, myClockMs, incrementMs, moveNumber)
        if (legal.size == 1) return BotDecision(legal[0], think.coerceAtMost(600), false, null)

        if (profile.personality == Personality.GAMBITEER || moveNumber <= 6) {
            OpeningBook.pick(history, profile.personality, random)?.let { san ->
                Rules.parseSan(fen, san)?.let { return BotDecision(it, (think * 0.4).toLong().coerceAtLeast(400), true, null) }
            }
        }

        val analysis = scheduler.run(EnginePriority.BOT_MOVE) { it.analyze(fen, depth = depthFor(), multiPv = 5) }
        val lines = analysis.lines.filter { it.move != null }
        if (lines.isEmpty()) {
            val mv = analysis.bestMove?.let(Mv::fromUci) ?: legal.random(random)
            return BotDecision(mv, think, false, null)
        }

        val pos = Pos.fromFen(fen)
        val enemyKing = pos.king(pos.sideToMove.opposite)
        val scored = lines.map { line ->
            val mv = Mv.fromUci(line.move!!)
            var s = line.score.toDouble()
            val capture = Rules.isCapture(fen, mv)
            val check = Rules.givesCheck(fen, mv)
            when (profile.personality) {
                Personality.AGGRESSIVE, Personality.GAMBITEER -> {
                    if (check) s += 35
                    if (capture) s += 15
                    if (Sq.distance(mv.to, enemyKing) < Sq.distance(mv.from, enemyKing)) s += 12
                }
                Personality.POSITIONAL -> {
                    if (!capture && !check) s += 15
                    if (pos[mv.from]?.kind == PKind.PAWN && Sq.file(mv.from) in 2..5) s += 8
                }
            }
            mv to s
        }

        val timeTrouble = myClockMs < 20_000
        val forcedMate = lines.first().mate?.let { it in 1..2 } ?: false
        val chosen = if (!forcedMate && random.nextDouble() < slipChance(timeTrouble) && scored.size > 1) {
            // A human slip: one of the lower lines, chosen uniformly.
            scored.drop(1).random(random).first
        } else {
            softmaxPick(scored, temperature())
        }
        val eval = lines.firstOrNull { it.move == chosen.uci }?.score
        return BotDecision(chosen, think, false, eval)
    }

    private fun softmaxPick(scored: List<Pair<Mv, Double>>, t: Double): Mv {
        val best = scored.maxOf { it.second }
        val weights = scored.map { exp((it.second - best) / t) }
        var r = random.nextDouble() * weights.sum()
        scored.forEachIndexed { i, p -> r -= weights[i]; if (r <= 0) return p.first }
        return scored.first().first
    }

    /** Human-ish clock usage for a 5+3 game. */
    private fun thinkTime(fen: String, legalCount: Int, clockMs: Long, incMs: Long, moveNumber: Int): Long {
        val movesLeft = (38 - moveNumber).coerceIn(12, 38)
        var base = clockMs / movesLeft + incMs * 0.75
        if (moveNumber <= 6) base *= 0.35
        if (legalCount <= 3) base *= 0.4
        if (Rules.isCheck(fen)) base *= 0.7
        // Log-normal noise: mostly quick, sometimes a long think.
        val noise = exp(random.nextGaussian() * 0.45)
        var ms = (base * noise).toLong()
        if (clockMs < 15_000) ms = ms.coerceAtMost(1_500)
        if (clockMs < 5_000) ms = ms.coerceAtMost(600)
        return ms.coerceIn(350, (clockMs * 0.25).toLong().coerceAtLeast(400))
    }

    private fun Random.nextGaussian(): Double {
        val u1 = nextDouble().coerceAtLeast(1e-9)
        val u2 = nextDouble()
        return kotlin.math.sqrt(-2 * ln(u1)) * kotlin.math.cos(2 * Math.PI * u2)
    }

    companion object {
        val ROSTER = listOf(
            BotProfile("rex", "Rex", 1000, Personality.AGGRESSIVE),
            BotProfile("tina", "Tina", 1100, Personality.GAMBITEER),
            BotProfile("paul", "Paul", 1200, Personality.POSITIONAL),
            BotProfile("ava", "Ava", 1300, Personality.AGGRESSIVE),
            BotProfile("gus", "Gus", 1400, Personality.GAMBITEER),
            BotProfile("mira", "Mira", 1500, Personality.POSITIONAL),
            BotProfile("kai", "Kai", 1600, Personality.AGGRESSIVE),
            BotProfile("lena", "Lena", 1700, Personality.GAMBITEER),
            BotProfile("igor", "Igor", 1800, Personality.POSITIONAL),
            BotProfile("zara", "Zara", 1900, Personality.AGGRESSIVE),
            BotProfile("max", "Magnus Jr.", 2000, Personality.POSITIONAL),
        )
    }
}
