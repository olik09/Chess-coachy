package com.chesscoachy.chess

enum class PColor {
    WHITE, BLACK;

    val opposite: PColor get() = if (this == WHITE) BLACK else WHITE
    val label: String get() = if (this == WHITE) "White" else "Black"
    /** +1 for white, -1 for black: direction pawns move in rank index. */
    val forward: Int get() = if (this == WHITE) 1 else -1
}

enum class PKind(val value: Int, val letter: Char, val label: String) {
    PAWN(100, 'p', "pawn"),
    KNIGHT(300, 'n', "knight"),
    BISHOP(320, 'b', "bishop"),
    ROOK(500, 'r', "rook"),
    QUEEN(900, 'q', "queen"),
    KING(20000, 'k', "king");

    val sanLetter: String get() = if (this == PAWN) "" else letter.uppercase()

    companion object {
        fun fromLetter(c: Char): PKind? = entries.firstOrNull { it.letter == c.lowercaseChar() }
    }
}

data class Piece(val color: PColor, val kind: PKind) {
    val fenChar: Char get() = if (color == PColor.WHITE) kind.letter.uppercaseChar() else kind.letter
    val value: Int get() = kind.value
    override fun toString(): String = "${color.label} ${kind.label}"

    companion object {
        fun fromFenChar(c: Char): Piece? {
            val kind = PKind.fromLetter(c) ?: return null
            return Piece(if (c.isUpperCase()) PColor.WHITE else PColor.BLACK, kind)
        }
    }
}

/** Squares are ints 0..63, a1 = 0, b1 = 1, ..., h8 = 63 (same ordering as chesslib). */
object Sq {
    fun file(sq: Int) = sq and 7
    fun rank(sq: Int) = sq shr 3
    fun of(file: Int, rank: Int) = rank * 8 + file
    fun onBoard(file: Int, rank: Int) = file in 0..7 && rank in 0..7
    fun name(sq: Int): String = "${'a' + file(sq)}${rank(sq) + 1}"
    fun parse(name: String): Int {
        require(name.length == 2) { "Bad square $name" }
        return of(name[0] - 'a', name[1] - '1')
    }
    fun isLight(sq: Int) = (file(sq) + rank(sq)) % 2 == 1
    /** Rank from [color]'s own point of view, 0 = own back rank. */
    fun relRank(sq: Int, color: PColor) = if (color == PColor.WHITE) rank(sq) else 7 - rank(sq)
    fun distance(a: Int, b: Int) = maxOf(kotlin.math.abs(file(a) - file(b)), kotlin.math.abs(rank(a) - rank(b)))
    fun fileName(file: Int) = "${'a' + file}"
}

data class Mv(val from: Int, val to: Int, val promo: PKind? = null) {
    val uci: String get() = Sq.name(from) + Sq.name(to) + (promo?.letter?.toString() ?: "")
    override fun toString() = uci

    companion object {
        fun fromUci(uci: String): Mv {
            val from = Sq.parse(uci.substring(0, 2))
            val to = Sq.parse(uci.substring(2, 4))
            val promo = if (uci.length > 4) PKind.fromLetter(uci[4]) else null
            return Mv(from, to, promo)
        }
    }
}

enum class GameStatus { ONGOING, CHECKMATE, STALEMATE, DRAW_REPETITION, DRAW_FIFTY, DRAW_MATERIAL, TIMEOUT, RESIGNED }

const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
