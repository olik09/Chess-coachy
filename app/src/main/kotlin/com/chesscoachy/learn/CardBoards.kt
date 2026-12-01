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

data class BuiltBoard(val fen: String, val lastMove: Mv?, val overlay: BoardOverlay, val caption: String?, val orientation: PColor)

/** Shared overlay builders, used by teaching cards and drill explanations. */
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

object CardBoards {
    fun build(card: TeachCard): BuiltBoard? {
        val (fen, last) = when {
            card.line != null -> {
                val moves = Rules.parseSanLine(START_FEN, card.line) ?: return null
                (Rules.playAll(START_FEN, moves) ?: return null) to moves.lastOrNull()
            }
            card.fen != null -> card.fen to null
            else -> return null
        }
        val report = BoardAnalyzer.analyze(fen)
        val me = report.sideToMove
        val focus = card.focus?.let(Sq::parse)
        var caption: String? = null
        var ov = when (card.overlay) {
            CardOverlay.NONE -> BoardOverlay.EMPTY
            CardOverlay.ATTACKS -> focus?.let { Explain.attacks(fen, it).also { r -> caption = r.second }.first } ?: BoardOverlay.EMPTY
            CardOverlay.ATTACKERS_DEFENDERS -> focus?.let { Explain.attackersDefenders(fen, it).also { r -> caption = r.second }.first } ?: BoardOverlay.EMPTY
            CardOverlay.LOOSE -> {
                val l = report.practicalLoose
                caption = if (l.isEmpty()) "No loose pieces here." else "Loose: " + l.joinToString { "${it.color.label} ${it.label}" }
                BoardOverlay(marks = l.map { SquareMark(it.square, Coach.Loose, MarkStyle.RING) })
            }
            CardOverlay.EN_PRISE -> {
                caption = if (report.enPrise.isEmpty()) "Nothing can be won right now." else "En prise (counting the trades on its square): " + report.enPrise.joinToString { "${it.piece.color.label} ${it.piece.label} (+${it.gain / 100})" }
                BoardOverlay(marks = report.enPrise.map { SquareMark(it.piece.square, Coach.Bad, MarkStyle.RING) })
            }
            CardOverlay.CHECKS -> {
                caption = if (report.checks.isEmpty()) "${me.label} has no checks." else "${me.label}'s checks: " + report.checks.joinToString { it.san }
                BoardOverlay(arrows = report.checks.map { Arrow(it.mv.from, it.mv.to, Coach.Forcing) })
            }
            CardOverlay.CAPTURES -> {
                val good = report.captures.filter { it.see > 0 }
                caption = if (good.isEmpty()) "No winning captures." else "Captures that win on the square: " + good.joinToString { "${it.san} (+${it.see / 100})" }
                BoardOverlay(arrows = good.map { Arrow(it.mv.from, it.mv.to, Coach.Forcing) })
            }
            CardOverlay.PINS -> {
                caption = report.pins.joinToString("\n") { it.label }.ifEmpty { "No pins." }
                BoardOverlay(
                    arrows = report.pins.map { Arrow(it.pinner.square, it.behind.square, Coach.King, dashed = true) },
                    marks = report.pins.map { SquareMark(it.pinned.square, Coach.King, MarkStyle.RING) },
                )
            }
            CardOverlay.GOLDEN -> {
                val g = report.goldenSquares.getValue(me)
                caption = if (g.isEmpty()) "No golden squares for ${me.label} yet." else "Golden squares for ${me.label}: " + g.joinToString { Sq.name(it) }
                BoardOverlay(marks = g.map { SquareMark(it, Coach.Golden, MarkStyle.FILL) })
            }
            CardOverlay.BREAKS -> {
                val br = report.pawnBreaks.getValue(me)
                caption = if (br.isEmpty()) "No pawn breaks yet." else br.joinToString("\n") { "${it.label}: ${it.note}" }
                BoardOverlay(arrows = br.map { Arrow(it.mv.from, it.mv.to, Coach.Break) })
            }
            CardOverlay.WORST -> {
                val w = report.worstPiece[me]
                caption = w?.let { "${me.label}'s worst piece: ${it.piece.label}" + if (it.reasons.isNotEmpty()) " (${it.reasons.joinToString()})" else "" }
                BoardOverlay(marks = listOfNotNull(w?.let { SquareMark(it.piece.square, Coach.Worst, MarkStyle.CORNER) }))
            }
            CardOverlay.KING -> {
                caption = PColor.entries.joinToString("\n") { c ->
                    val k = report.kingSafety.getValue(c)
                    "${c.label} king danger ${k.danger}/100" + if (k.backRankWeak) " · back rank weak (no luft)" else ""
                }
                BoardOverlay(marks = PColor.entries.map { c -> val k = report.kingSafety.getValue(c); SquareMark(k.kingSquare, if (k.backRankWeak || k.danger >= 45) Coach.Bad else Coach.Good, MarkStyle.RING) })
            }
            CardOverlay.TEMPERATURE -> {
                caption = "Thermometer: ${report.temperature.label.uppercase()} — " + report.temperatureReasons.joinToString("; ")
                BoardOverlay.EMPTY
            }
            CardOverlay.ARROWS -> BoardOverlay.EMPTY
        }
        if (card.arrows.isNotEmpty()) {
            ov += BoardOverlay(arrows = card.arrows.map { a ->
                val dashed = a.startsWith("~")
                val m = Mv.fromUci(a.removePrefix("~"))
                Arrow(m.from, m.to, if (dashed) Coach.Threat else Coach.Golden, dashed = dashed)
            })
        }
        if (card.rings.isNotEmpty()) ov += BoardOverlay(marks = card.rings.map { SquareMark(Sq.parse(it), Coach.Loose, MarkStyle.RING) })
        return BuiltBoard(fen, last, ov, caption, me)
    }
}
