package com.chesscoachy.engine

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq

/**
 * The opponent's threat: what they would play NEXT if you ignored their move.
 *
 * Measured like with like, in one position (their side to move, yours skipped): their best
 * FORCING move (capture, check) versus their best QUIET move. A threat is real only if the
 * forcing move wins clearly more (≥ 1.5 pawns) or mates. A quiet move (e.g. a king step)
 * is never reported as a threat.
 */
data class Threat(
    val move: Mv,
    val san: String,
    val gain: Int,
    val mateIn: Int?,
    val line: List<String>,
    /** Plain-English description of what the move hits, e.g. "takes your knight on c6 with check". */
    val target: String = "",
) {
    val isReal: Boolean get() = (mateIn != null && mateIn > 0) || gain >= 150
    val severity: String get() = when {
        mateIn != null && mateIn > 0 -> "Mate in $mateIn"
        gain >= 300 -> "Wins a piece or more"
        gain >= 150 -> "Wins material"
        else -> "No serious threat"
    }
}

class ThreatProbe(private val scheduler: EngineScheduler) {

    suspend fun probe(fen: String, depth: Int = 11, priority: EnginePriority = EnginePriority.COACH): Threat? {
        val nullFen = Rules.nullMoveFen(fen) ?: return null
        val legal = Rules.legalMoves(nullFen)
        if (legal.isEmpty()) return null
        val forcing = legal.filter { Rules.isCapture(nullFen, it) || Rules.givesCheck(nullFen, it) }
        val quiet = legal - forcing.toSet()
        return scheduler.run(priority) { engine ->
            val f = if (forcing.isEmpty()) null else engine.analyze(nullFen, depth = depth, searchMoves = forcing.map { it.uci }).best
            val q = if (quiet.isEmpty()) null else engine.analyze(nullFen, depth = depth, searchMoves = quiet.map { it.uci }).best
            val pick = when {
                f == null -> q
                q == null -> f
                f.score >= q.score -> f
                else -> q
            } ?: return@run null
            val mv = Mv.fromUci(pick.move ?: return@run null)
            val isForcing = mv in forcing
            val gain = if (isForcing && q != null) (f!!.score - q.score) else 0
            val mate = if (isForcing) f?.mate else null
            Threat(
                move = mv,
                san = Rules.san(nullFen, mv),
                gain = gain.coerceIn(-5000, 5000),
                mateIn = mate,
                line = Rules.sanLine(nullFen, pick.pv.take(4).map(Mv::fromUci)),
                target = describe(nullFen, mv),
            )
        }
    }

    companion object {
        fun describe(fen: String, mv: Mv): String {
            val pos = Pos.fromFen(fen)
            val victim = pos[mv.to]
            val after = Rules.play(fen, mv)
            val parts = mutableListOf<String>()
            if (victim != null) parts += "takes your ${victim.kind.label} on ${Sq.name(mv.to)}"
            if (after != null && Rules.isCheckmate(after)) parts += "and it's checkmate" else if (after != null && Rules.isCheck(after)) parts += "with check"
            if (parts.isEmpty()) parts += "moves to ${Sq.name(mv.to)}"
            return parts.joinToString(" ")
        }
    }
}
