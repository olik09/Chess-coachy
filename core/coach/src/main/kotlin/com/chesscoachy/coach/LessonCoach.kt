package com.chesscoachy.coach

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq
import com.chesscoachy.chess.analysis.Attacks

/**
 * The coach's voice in Learning Path lessons: short, concrete, and only built from board facts.
 *  - [instruction]: the guided-step bubble ("Move your knight to attack the king and the rook")
 *  - [why]: one sentence on why a correct move works
 *  - [whyWrong]: why a wrong move fails, from the engine's refutation
 */
object LessonCoach {
    private val points = mapOf(PKind.PAWN to 1, PKind.KNIGHT to 3, PKind.BISHOP to 3, PKind.ROOK to 5, PKind.QUEEN to 9, PKind.KING to 0)

    /** Guided walkthrough prompt: names the piece and the goal, not the square. */
    fun instruction(fen: String, mv: Mv): String {
        val before = Pos.fromFen(fen)
        val p = before[mv.from] ?: return "Find the best move."
        val after = Rules.play(fen, mv) ?: return "Find the best move."
        val pos = Pos.fromFen(after)
        val them = before.sideToMove.opposite
        val piece = p.kind.label
        val victim = before[mv.to]
        if (Rules.isCheckmate(after)) return "Your $piece can deliver checkmate. Find the square."
        if (p.kind == PKind.KING && kotlin.math.abs(Sq.file(mv.to) - Sq.file(mv.from)) == 2) return "Castle now: get your king to safety."
        mv.promo?.let { return "Push your pawn and promote it!" }
        val moved = pos[mv.to]!!
        val targets = Attacks.from(pos.board, mv.to, moved).filter { t ->
            val q = pos[t] ?: return@filter false
            q.color == them && q.kind != PKind.PAWN && (q.kind == PKind.KING || points.getValue(q.kind) > points.getValue(moved.kind) || Attacks.attackers(pos.board, t, them).isEmpty())
        }.map { pos[it]!!.kind.label }
        return when {
            targets.size >= 2 -> "Move your $piece to attack the ${targets.take(2).joinToString(" and the ")} at the same time."
            victim != null -> "Your $piece can win their ${victim.kind.label}. Take it!"
            Rules.isCheck(after) -> "Give check with your $piece — they'll have to answer it."
            targets.size == 1 -> "Move your $piece to attack their ${targets[0]}."
            p.kind == PKind.PAWN -> "Push the right pawn."
            else -> "Improve your $piece: find its best square."
        }
    }

    /** One sentence: the most important fact about a (correct) move. */
    fun why(fen: String, mv: Mv): String {
        val after = Rules.play(fen, mv) ?: return ""
        val facts = MoveExplainer.attackerFacts(fen, after, mv)
        val priority = listOf("CHECKMATE", "FORK", "DOUBLE CHECK", "DISCOVERED", "PIN", "REMOVING THE DEFENDER", "SACRIFICE", "promotes", "It attacks", "Check", "Takes", "Castles")
        for (key in priority) facts.firstOrNull { key in it }?.let { return it }
        return facts.lastOrNull() ?: ""
    }

    /**
     * Why [wrong] fails. [refutation] = the engine's best line after it (their reply first);
     * [lossPawns] = how much worse it is than the best move (engine), if known.
     */
    fun whyWrong(fen: String, wrong: Mv, refutation: List<Mv>, lossPawns: Double?): String {
        val san = Rules.san(fen, wrong)
        val after = Rules.play(fen, wrong) ?: return "$san isn't legal here."
        val me = Rules.sideToMove(fen)
        val reply = refutation.firstOrNull()?.takeIf { Rules.isLegal(after, it) }
        val parts = mutableListOf<String>()
        if (reply != null) {
            val rSan = Rules.san(after, reply)
            val afterReply = Rules.play(after, reply)!!
            val line = (listOf(wrong) + refutation).take(4)
            val end = Rules.playAll(fen, line) ?: afterReply
            val swing = balance(Pos.fromFen(end), me) - balance(Pos.fromFen(fen), me)
            val victim = Pos.fromFen(after)[reply.to]
            when {
                Rules.isCheckmate(afterReply) -> parts += "$san? allows $rSan — checkmate."
                victim != null && swing <= -2 -> parts += "$san? loses material: $rSan takes your ${victim.kind.label} on ${Sq.name(reply.to)}."
                swing <= -2 -> parts += "$san? runs into $rSan, and you lose material (${-swing} points)."
                Rules.isCheck(afterReply) -> parts += "$san? lets them hit back with $rSan."
                else -> parts += "$san? Their best answer is $rSan."
            }
        } else {
            parts += "$san? doesn't do the job."
        }
        // A piece left hanging by the move itself
        val pos = Pos.fromFen(after)
        val moved = pos[wrong.to]
        if (moved != null && moved.kind != PKind.KING && Attacks.see(pos.board, wrong.to, me.opposite) > 0 && parts.none { "takes your" in it })
            parts += "Your ${moved.kind.label} on ${Sq.name(wrong.to)} can be taken."
        lossPawns?.takeIf { it >= 0.3 }?.let { parts += "Stockfish: it's %.1f pawns worse than the best move.".format(it) }
        return parts.joinToString(" ")
    }

    private fun balance(p: Pos, me: PColor): Int =
        p.pieces(me).sumOf { points.getValue(p[it]!!.kind) } - p.pieces(me.opposite).sumOf { points.getValue(p[it]!!.kind) }
}
