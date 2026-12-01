package com.chesscoachy.engine

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Rules

/**
 * "If I did nothing, what would my opponent do?" — answered with a null-move search:
 * same position, opponent to move. The [gain] is how much the opponent's evaluation improves
 * compared with the real position, i.e. the size of the threat.
 */
data class Threat(
    val move: Mv,
    val san: String,
    val gain: Int,
    val mateIn: Int?,
    val line: List<String>,
) {
    val isReal: Boolean get() = mateIn != null && mateIn > 0 || gain >= 120
    val severity: String get() = when {
        mateIn != null && mateIn > 0 -> "Mate threat in $mateIn"
        gain >= 300 -> "Wins a piece or more"
        gain >= 120 -> "Wins material / big positional gain"
        else -> "No serious threat"
    }
}

class ThreatProbe(private val scheduler: EngineScheduler) {

    suspend fun probe(fen: String, depth: Int = 11, priority: EnginePriority = EnginePriority.COACH): Threat? {
        val nullFen = Rules.nullMoveFen(fen) ?: return null
        return scheduler.run(priority) { engine ->
            val real = engine.analyze(fen, depth = depth)
            val passed = engine.analyze(nullFen, depth = depth)
            val oppBest = passed.best ?: return@run null
            val moveUci = oppBest.move ?: return@run null
            // real.score is from our perspective; the opponent's baseline is its negation.
            val baseline = -(real.best?.score ?: 0)
            val gain = oppBest.score - baseline
            val mv = Mv.fromUci(moveUci)
            Threat(
                move = mv,
                san = Rules.san(nullFen, mv),
                gain = gain.coerceIn(-5000, 5000),
                mateIn = oppBest.mate,
                line = Rules.sanLine(nullFen, oppBest.pv.take(4).map(Mv::fromUci)),
            )
        }
    }
}
