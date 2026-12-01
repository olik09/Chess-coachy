package com.chesscoachy.coach

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Rules

/**
 * Line-solving state machine shared by Woodpecker, Daily puzzles, Trap drills and SRS reviews.
 * [solution] starts with the player's move and alternates player / opponent.
 * Any move that mates is accepted (like Lichess), even if the stored line differs.
 */
class PuzzleSession(val startFen: String, val solution: List<Mv>) {
    var fen: String = startFen
        private set
    var index: Int = 0
        private set
    var lastMove: Mv? = null
        private set
    var mistakes: Int = 0
        private set

    val playerColor = Rules.sideToMove(startFen)
    val done: Boolean get() = index >= solution.size
    val expected: Mv? get() = solution.getOrNull(index)

    sealed interface Outcome {
        /** Correct; [reply] is the opponent's answer still to be shown (null if solved). */
        data class Correct(val reply: Mv?, val solved: Boolean) : Outcome
        data class Wrong(val expected: Mv) : Outcome
        data object Illegal : Outcome
    }

    fun tryMove(mv: Mv): Outcome {
        val exp = expected ?: return Outcome.Illegal
        val after = Rules.play(fen, mv) ?: return Outcome.Illegal
        val ok = mv == exp || Rules.isCheckmate(after)
        if (!ok) { mistakes++; return Outcome.Wrong(exp) }
        fen = after
        lastMove = mv
        index++
        if (Rules.isCheckmate(after)) index = solution.size
        val reply = solution.getOrNull(index)
        return Outcome.Correct(reply, done || reply == null)
    }

    /** Applies the opponent's scripted reply (call after a short animation delay). */
    fun applyReply(): Mv? {
        val reply = solution.getOrNull(index) ?: return null
        fen = Rules.play(fen, reply) ?: return null
        lastMove = reply
        index++
        return reply
    }

    /** Plays the expected move for the player (used after a miss to show the line). */
    fun reveal(): Mv? {
        val exp = expected ?: return null
        fen = Rules.play(fen, exp) ?: return null
        lastMove = exp
        index++
        return exp
    }
}
