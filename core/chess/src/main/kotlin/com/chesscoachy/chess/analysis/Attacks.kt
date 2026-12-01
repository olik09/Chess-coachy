package com.chesscoachy.chess.analysis

import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Piece
import com.chesscoachy.chess.Sq

/** Plain attack generation over a 64-square array (pseudo-attacks, ignores pins). */
object Attacks {
    val KNIGHT = listOf(1 to 2, 2 to 1, 2 to -1, 1 to -2, -1 to -2, -2 to -1, -2 to 1, -1 to 2)
    val KING = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)
    val ORTHO = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    val DIAG = listOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)

    fun directions(kind: PKind): List<Pair<Int, Int>> = when (kind) {
        PKind.BISHOP -> DIAG
        PKind.ROOK -> ORTHO
        PKind.QUEEN -> ORTHO + DIAG
        else -> emptyList()
    }

    fun isSlider(kind: PKind) = kind == PKind.BISHOP || kind == PKind.ROOK || kind == PKind.QUEEN

    /** Squares attacked by the piece standing on [sq] in [board]. */
    fun from(board: Array<Piece?>, sq: Int): List<Int> {
        val p = board[sq] ?: return emptyList()
        return from(board, sq, p)
    }

    fun from(board: Array<Piece?>, sq: Int, p: Piece): List<Int> {
        val f = Sq.file(sq)
        val r = Sq.rank(sq)
        val out = ArrayList<Int>(16)
        when (p.kind) {
            PKind.PAWN -> {
                val nr = r + p.color.forward
                if (nr in 0..7) {
                    if (f > 0) out += Sq.of(f - 1, nr)
                    if (f < 7) out += Sq.of(f + 1, nr)
                }
            }
            PKind.KNIGHT -> KNIGHT.forEach { (df, dr) -> if (Sq.onBoard(f + df, r + dr)) out += Sq.of(f + df, r + dr) }
            PKind.KING -> KING.forEach { (df, dr) -> if (Sq.onBoard(f + df, r + dr)) out += Sq.of(f + df, r + dr) }
            else -> directions(p.kind).forEach { (df, dr) ->
                var nf = f + df
                var nr = r + dr
                while (Sq.onBoard(nf, nr)) {
                    val t = Sq.of(nf, nr)
                    out += t
                    if (board[t] != null) break
                    nf += df; nr += dr
                }
            }
        }
        return out
    }

    /** Squares of [color]'s pieces that attack [target]. */
    fun attackers(board: Array<Piece?>, target: Int, color: PColor): List<Int> =
        (0..63).filter { s -> val p = board[s]; p != null && p.color == color && target in from(board, s, p) }

    fun isAttacked(board: Array<Piece?>, target: Int, by: PColor) = attackers(board, target, by).isNotEmpty()

    /** Attack-count map per colour: index = square, value = number of attackers. */
    fun attackMap(board: Array<Piece?>, color: PColor): IntArray {
        val map = IntArray(64)
        for (s in 0..63) {
            val p = board[s] ?: continue
            if (p.color != color) continue
            from(board, s, p).forEach { map[it]++ }
        }
        return map
    }

    fun pawnAttackMap(board: Array<Piece?>, color: PColor): BooleanArray {
        val map = BooleanArray(64)
        for (s in 0..63) {
            val p = board[s] ?: continue
            if (p.color == color && p.kind == PKind.PAWN) from(board, s, p).forEach { map[it] = true }
        }
        return map
    }

    /**
     * Static exchange evaluation of [byColor] starting a capture sequence on [target], each side
     * always recapturing with its least valuable attacker (x-rays handled by recomputing
     * attackers). Returns the material balance for [byColor] (negative = losing capture),
     * or 0 if [byColor] cannot capture there.
     */
    fun see(board: Array<Piece?>, target: Int, byColor: PColor): Int {
        val b = board.copyOf()
        val victim = b[target] ?: return 0
        if (victim.color == byColor) return 0
        val first = leastAttacker(b, target, byColor) ?: return 0
        val gain = IntArray(40)
        var d = 0
        gain[0] = victim.value
        var onSquare = b[first]!!.value
        b[target] = b[first]; b[first] = null
        var side = byColor.opposite
        while (d < 38) {
            val atk = leastAttacker(b, target, side) ?: break
            d++
            gain[d] = onSquare - gain[d - 1]
            onSquare = b[atk]!!.value
            b[target] = b[atk]; b[atk] = null
            side = side.opposite
        }
        while (d > 0) {
            gain[d - 1] = -maxOf(-gain[d - 1], gain[d])
            d--
        }
        return gain[0]
    }

    private fun leastAttacker(b: Array<Piece?>, target: Int, side: PColor): Int? {
        val candidates = attackers(b, target, side).sortedBy { b[it]!!.value }
        for (c in candidates) {
            val piece = b[c]!!
            if (piece.kind == PKind.KING) {
                val tmp = b.copyOf(); tmp[target] = piece; tmp[c] = null
                if (isAttacked(tmp, target, side.opposite)) continue
            }
            return c
        }
        return null
    }
}
