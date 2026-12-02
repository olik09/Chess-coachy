package com.chesscoachy.chess

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Compares legal moves after a double pawn push against python-chess (test resource ep_positions.txt). */
class EnPassantFuzzTest {
    @Test fun matchesPythonChess() {
        // 3000 random-game positions right after a double pawn push where e.p. is legal (python-chess).
        val text = javaClass.getResource("/ep_positions.txt")?.readText(); assumeTrue(text != null)
        var bad = 0
        text!!.lines().filter { it.isNotBlank() }.forEach { l ->
            val (pre, push, legal) = l.split("|")
            val fen = Rules.play(pre, Mv.fromUci(push))
            val g = GameState(pre); g.playUci(push)
            val mine = Rules.legalMoves(fen!!).map { it.uci }.sorted().joinToString(" ")
            val gs = g.legalMoves().map { it.uci }.sorted().joinToString(" ")
            if (mine != legal || gs != legal) { bad++; if (bad < 6) println("MISMATCH $pre $push\n  py: $legal\n  kt: $mine\n  gs: $gs\n  fen: $fen") }
        }
        assertWithMessage("mismatches").that(bad).isEqualTo(0)
    }
}
