package com.chesscoachy.tournament

import com.chesscoachy.engine.BotProfile
import com.chesscoachy.engine.HumanBot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.pow

data class ArenaRound(val bot: BotProfile, val color: String, val score: Double? = null, val gameId: Long? = null)

data class Arena(val rounds: List<ArenaRound>) {
    val played get() = rounds.count { it.score != null }
    val points get() = rounds.sumOf { it.score ?: 0.0 }
    val nextIndex get() = rounds.indexOfFirst { it.score == null }
    val finished get() = nextIndex < 0

    /** Performance rating via the standard "average opponent + dp(score%)" approximation. */
    fun performance(): Int? {
        val done = rounds.filter { it.score != null }
        if (done.isEmpty()) return null
        val avg = done.map { it.bot.elo }.average()
        val p = (done.sumOf { it.score!! } / done.size).coerceIn(0.01, 0.99)
        val dp = -400 * kotlin.math.log10(1 / p - 1)
        return (avg + dp).toInt()
    }
}

/** Holds the running 5-round blitz arena (simulated Swiss vs calibrated bots). */
@Singleton
class ArenaManager @Inject constructor() {
    private val _arena = MutableStateFlow<Arena?>(null)
    val arena: StateFlow<Arena?> = _arena

    fun create(userRating: Int, rounds: Int = 5) {
        // Opponents from slightly below to slightly above your level, like a real open.
        val offsets = listOf(-150, -50, 50, 0, 150, 100, -100).take(rounds)
        val roster = HumanBot.ROSTER
        val used = mutableSetOf<String>()
        val list = offsets.mapIndexed { i, off ->
            val target = userRating + off
            val bot = roster.filter { it.id !in used }.minByOrNull { abs(it.elo - target) } ?: roster.random()
            used += bot.id
            ArenaRound(bot, if (i % 2 == 0) "white" else "black")
        }
        _arena.value = Arena(list)
    }

    fun report(round: Int, score: Double, gameId: Long) = _arena.update { a ->
        a?.copy(rounds = a.rounds.mapIndexed { i, r -> if (i == round) r.copy(score = score, gameId = gameId) else r })
    }

    fun clear() { _arena.value = null }

    @Suppress("unused") private fun expected(a: Int, b: Int) = 1 / (1 + 10.0.pow((b - a) / 400.0))
}
