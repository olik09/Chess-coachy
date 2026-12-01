package com.chesscoachy.chess

/**
 * Lightweight immutable-ish position used by the analyzer. Legal move generation and SAN
 * come from chesslib (see [Rules]); this class only needs piece placement for heuristics.
 */
class Pos(
    val board: Array<Piece?>,
    val sideToMove: PColor,
    val castling: String = "-",
    val epSquare: Int? = null,
    val halfmove: Int = 0,
    val fullmove: Int = 1,
) {
    operator fun get(sq: Int): Piece? = board[sq]

    fun pieces(color: PColor): List<Int> = (0..63).filter { board[it]?.color == color }
    fun pieces(color: PColor, kind: PKind): List<Int> = (0..63).filter { val p = board[it]; p != null && p.color == color && p.kind == kind }
    fun king(color: PColor): Int = (0..63).first { val p = board[it]; p != null && p.color == color && p.kind == PKind.KING }

    fun material(color: PColor): Int = pieces(color).sumOf { val k = board[it]!!.kind; if (k == PKind.KING) 0 else k.value }

    fun copyBoard(): Array<Piece?> = board.copyOf()

    fun toFen(): String {
        val sb = StringBuilder()
        for (r in 7 downTo 0) {
            var empty = 0
            for (f in 0..7) {
                val p = board[Sq.of(f, r)]
                if (p == null) empty++ else {
                    if (empty > 0) { sb.append(empty); empty = 0 }
                    sb.append(p.fenChar)
                }
            }
            if (empty > 0) sb.append(empty)
            if (r > 0) sb.append('/')
        }
        sb.append(if (sideToMove == PColor.WHITE) " w " else " b ")
        sb.append(castling.ifEmpty { "-" })
        sb.append(' ').append(epSquare?.let { Sq.name(it) } ?: "-")
        sb.append(' ').append(halfmove).append(' ').append(fullmove)
        return sb.toString()
    }

    /** Same placement, other side to move, no en passant: used for "what if I pass?" threat probes. */
    fun withSideToMove(color: PColor) = Pos(board, color, castling, null, halfmove, fullmove)

    companion object {
        fun fromFen(fen: String): Pos {
            val parts = fen.trim().split(Regex("\\s+"))
            val board = arrayOfNulls<Piece>(64)
            var rank = 7
            var file = 0
            for (c in parts[0]) {
                when {
                    c == '/' -> { rank--; file = 0 }
                    c.isDigit() -> file += c - '0'
                    else -> { board[Sq.of(file, rank)] = Piece.fromFenChar(c); file++ }
                }
            }
            val side = if (parts.getOrNull(1) == "b") PColor.BLACK else PColor.WHITE
            val castling = parts.getOrNull(2) ?: "-"
            val ep = parts.getOrNull(3)?.takeIf { it != "-" }?.let { Sq.parse(it) }
            val half = parts.getOrNull(4)?.toIntOrNull() ?: 0
            val full = parts.getOrNull(5)?.toIntOrNull() ?: 1
            return Pos(board, side, castling, ep, half, full)
        }
    }
}
