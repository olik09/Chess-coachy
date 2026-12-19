package com.chesscoachy.learn

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.START_FEN
import com.chesscoachy.chess.Sq
import com.chesscoachy.chess.analysis.Attacks
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.MarkStyle
import com.chesscoachy.ui.board.SquareMark
import com.chesscoachy.ui.theme.Coach


/** Shared overlay builders for drill explanations. */
object Explain {
    fun pieceName(pos: Pos, sq: Int): String = pos[sq]?.let { "${it.kind.label} ${Sq.name(sq)}" } ?: Sq.name(sq)

    fun attackersDefenders(fen: String, sq: Int): Pair<BoardOverlay, String> {
        val pos = Pos.fromFen(fen)
        val p = pos[sq] ?: return BoardOverlay.EMPTY to ""
        val att = Attacks.attackers(pos.board, sq, p.color.opposite)
        val def = Attacks.attackers(pos.board, sq, p.color)
        val see = Attacks.see(pos.board, sq, p.color.opposite)
        val ov = BoardOverlay(
            arrows = att.map { Arrow(it, sq, Coach.Bad) } + def.map { Arrow(it, sq, Coach.Good, dashed = true) },
            marks = listOf(SquareMark(sq, Coach.Tense, MarkStyle.RING)),
        )
        val txt = "The ${p.kind.label} on ${Sq.name(sq)} is attacked ${att.size}× (${att.joinToString { pieceName(pos, it) }.ifEmpty { "nothing" }}) " +
            "and defended ${def.size}× (${def.joinToString { pieceName(pos, it) }.ifEmpty { "nothing" }}). " +
            if (see > 0) "Counting only the trades on ${Sq.name(sq)}: +${see / 100}." else "The trades on ${Sq.name(sq)} don't win anything."
        return ov to txt
    }

    fun attacks(fen: String, sq: Int): Pair<BoardOverlay, String> {
        val pos = Pos.fromFen(fen)
        val p = pos[sq] ?: return BoardOverlay.EMPTY to ""
        val squares = Attacks.from(pos.board, sq, p)
        val ov = BoardOverlay(marks = squares.map { SquareMark(it, Coach.Forcing, MarkStyle.DOT) } + SquareMark(sq, Coach.Golden, MarkStyle.RING))
        return ov to "The ${p.kind.label} on ${Sq.name(sq)} attacks ${squares.size} squares: ${squares.sorted().joinToString { Sq.name(it) }}."
    }
}
