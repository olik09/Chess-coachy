package com.chesscoachy.engine

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Rules

/** Small engine-backed fairness checks shared by all puzzle-style screens. */
object EngineChecks {
    /** Score (cp, side to move POV) of [fen] when forced to play [mv]. */
    suspend fun scoreOf(scheduler: EngineScheduler, fen: String, mv: Mv, depth: Int = 13): Int? =
        runCatching { scheduler.run { it.analyze(fen, depth = depth, searchMoves = listOf(mv.uci)) }.best?.score }.getOrNull()

    /**
     * True when [played] is as good as the puzzle's [expected] move: it still wins clearly
     * (≥ +2 or mate) and is within half a pawn of the expected move. Puzzles shouldn't punish
     * a different winning move.
     */
    suspend fun alsoWins(scheduler: EngineScheduler, fen: String, played: Mv, expected: Mv): Boolean {
        val after = Rules.play(fen, played) ?: return false
        if (Rules.isCheckmate(after)) return true
        val mine = scoreOf(scheduler, fen, played) ?: return false
        val theirs = scoreOf(scheduler, fen, expected) ?: return false
        return mine >= 200 && mine >= theirs - 50
    }
}
