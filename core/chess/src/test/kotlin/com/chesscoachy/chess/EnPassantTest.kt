package com.chesscoachy.chess

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EnPassantTest {
    private fun mv(u: String) = Mv.fromUci(u)

    @Test fun whiteCapturesEnPassantAfterDoublePush() {
        // 1.e4 a6 2.e5 d5 — exd6 e.p. must be legal.
        val fen = Rules.playAll(START_FEN, listOf("e2e4", "a7a6", "e4e5", "d7d5").map(::mv))!!
        assertThat(Rules.legalMoves(fen)).contains(mv("e5d6"))
        val after = Rules.play(fen, mv("e5d6"))!!
        assertThat(Pos.fromFen(after)[Sq.parse("d5")]).isNull()
        assertThat(Rules.san(fen, mv("e5d6"))).isEqualTo("exd6")
    }

    @Test fun blackCapturesEnPassant() {
        val fen = Rules.playAll(START_FEN, listOf("a2a3", "d7d5", "a3a4", "d5d4", "e2e4").map(::mv))!!
        assertThat(Rules.legalMoves(fen)).contains(mv("d4e3"))
    }
}

class EnPassantGameStateTest {
    @Test fun gameStateAllowsEnPassant() {
        val g = GameState()
        listOf("e2e4", "a7a6", "e4e5", "d7d5").forEach { assertThat(g.playUci(it)).isNotNull() }
        val rec = g.playUci("e5d6")
        assertThat(rec).isNotNull()
        assertThat(rec!!.san).isEqualTo("exd6")
        assertThat(rec.captured).isEqualTo(PKind.PAWN)
        assertThat(g.pos[Sq.parse("d5")]).isNull()
    }

    @Test fun gameStateBlackEnPassant() {
        val g = GameState()
        listOf("a2a3", "d7d5", "a3a4", "d5d4", "e2e4").forEach { assertThat(g.playUci(it)).isNotNull() }
        assertThat(g.playUci("d4e3")).isNotNull()
    }
}

class GameOverTest {
    @Test fun detectsMateAndStalemate() {
        assertThat(Rules.gameOver("6k1/5ppp/8/8/8/8/5PPP/1q4K1 w - - 0 1")).isEqualTo("Checkmate — Black wins")
        assertThat(Rules.gameOver("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")).isEqualTo("Stalemate — draw")
        assertThat(Rules.gameOver(START_FEN)).isNull()
    }
}
