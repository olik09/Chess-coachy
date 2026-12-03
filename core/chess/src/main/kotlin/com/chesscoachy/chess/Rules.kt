package com.chesscoachy.chess

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Piece as CPiece
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.Square
import com.github.bhlangonijr.chesslib.move.Move
import com.github.bhlangonijr.chesslib.move.MoveList

/** Stateless rules helpers backed by chesslib. All functions take/return FEN strings. */
object Rules {

    fun board(fen: String): Board = Board().apply { loadFromFen(fen) }

    fun toChesslib(mv: Mv, side: Side): Move {
        val promo = mv.promo?.let { promoPiece(it, side) } ?: CPiece.NONE
        return Move(Square.squareAt(mv.from), Square.squareAt(mv.to), promo)
    }

    fun fromChesslib(m: Move): Mv {
        val promo = if (m.promotion == null || m.promotion == CPiece.NONE) null
        else PKind.fromLetter(m.promotion.fenSymbol[0])
        return Mv(m.from.ordinal, m.to.ordinal, promo)
    }

    private fun promoPiece(kind: PKind, side: Side): CPiece {
        val white = side == Side.WHITE
        return when (kind) {
            PKind.QUEEN -> if (white) CPiece.WHITE_QUEEN else CPiece.BLACK_QUEEN
            PKind.ROOK -> if (white) CPiece.WHITE_ROOK else CPiece.BLACK_ROOK
            PKind.BISHOP -> if (white) CPiece.WHITE_BISHOP else CPiece.BLACK_BISHOP
            PKind.KNIGHT -> if (white) CPiece.WHITE_KNIGHT else CPiece.BLACK_KNIGHT
            else -> CPiece.NONE
        }
    }

    fun legalMoves(fen: String): List<Mv> = board(fen).legalMoves().map(::fromChesslib)

    fun isLegal(fen: String, mv: Mv): Boolean = legalMoves(fen).contains(mv)

    /** Returns the FEN after [mv], or null if illegal. */
    fun play(fen: String, mv: Mv): String? {
        val b = board(fen)
        val m = toChesslib(mv, b.sideToMove)
        if (!b.legalMoves().contains(m)) return null
        b.doMove(m)
        return b.fen
    }

    fun playAll(fen: String, moves: List<Mv>): String? {
        var cur = fen
        for (m in moves) cur = play(cur, m) ?: return null
        return cur
    }

    fun san(fen: String, mv: Mv): String {
        val b = board(fen)
        val list = MoveList(fen)
        list.add(toChesslib(mv, b.sideToMove))
        return list.toSanArray().first()
    }

    fun sanLine(fen: String, moves: List<Mv>): List<String> {
        if (moves.isEmpty()) return emptyList()
        val list = MoveList(fen)
        var cur = fen
        for (m in moves) {
            val b = board(cur)
            val cm = toChesslib(m, b.sideToMove)
            if (!b.legalMoves().contains(cm)) break
            list.add(cm)
            b.doMove(cm)
            cur = b.fen
        }
        return if (list.isEmpty()) emptyList() else list.toSanArray().toList()
    }

    /** Parses a SAN move ("Nf3", "exd5", "O-O", "e8=Q+") in the given position. */
    fun parseSan(fen: String, san: String): Mv? {
        val clean = san.trim().replace("!", "").replace("?", "").replace("+", "").replace("#", "")
            .replace("0-0-0", "O-O-O").replace("0-0", "O-O")
        return legalMoves(fen).firstOrNull { mv ->
            val s = san(fen, mv).replace("+", "").replace("#", "")
            s == clean
        }
    }

    /** Parses a space-separated SAN line, ignoring move numbers. */
    fun parseSanLine(fen: String, line: String): List<Mv>? {
        val tokens = line.split(Regex("\\s+")).filter { it.isNotBlank() && !it.matches(Regex("\\d+\\.+")) }
            .map { it.replace(Regex("^\\d+\\.+"), "") }.filter { it.isNotBlank() }
        var cur = fen
        val out = mutableListOf<Mv>()
        for (t in tokens) {
            val mv = parseSan(cur, t) ?: return null
            out += mv
            cur = play(cur, mv) ?: return null
        }
        return out
    }

    fun isCheck(fen: String) = board(fen).isKingAttacked
    fun isCheckmate(fen: String) = board(fen).isMated
    fun isStalemate(fen: String) = board(fen).isStaleMate
    fun sideToMove(fen: String): PColor = if (fen.split(" ").getOrNull(1) == "b") PColor.BLACK else PColor.WHITE

    /** "Checkmate — Black wins" / "Stalemate — draw" when the game is over in [fen], else null. */
    fun gameOver(fen: String): String? = runCatching {
        val b = board(fen)
        when {
            b.isMated -> "Checkmate — ${sideToMove(fen).opposite.label} wins"
            b.isStaleMate -> "Stalemate — draw"
            b.isInsufficientMaterial -> "Draw — insufficient material"
            else -> null
        }
    }.getOrNull()

    fun givesCheck(fen: String, mv: Mv): Boolean = play(fen, mv)?.let { isCheck(it) } ?: false
    fun isCapture(fen: String, mv: Mv): Boolean {
        val pos = Pos.fromFen(fen)
        if (pos[mv.to] != null) return true
        val p = pos[mv.from] ?: return false
        return p.kind == PKind.PAWN && Sq.file(mv.from) != Sq.file(mv.to)
    }

    /** Position key ignoring move counters, good for dedup / transposition lookups. */
    fun key(fen: String): String = fen.split(" ").take(4).joinToString(" ")

    /** A FEN with the other side to move and no en-passant square (illegal if in check). */
    fun nullMoveFen(fen: String): String? {
        if (isCheck(fen)) return null
        val p = fen.split(" ").toMutableList()
        p[1] = if (p[1] == "w") "b" else "w"
        if (p.size > 3) p[3] = "-"
        val swapped = p.joinToString(" ")
        // If the side that would now move can capture the king, the null move is illegal.
        return if (board(swapped).let { b ->
                val kingSq = b.getKingSquare(b.sideToMove.flip())
                b.squareAttackedBy(kingSq, b.sideToMove) != 0L
            }) null else swapped
    }
}
