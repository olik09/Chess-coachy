package com.chesscoachy.coach

import com.chesscoachy.chess.Mv
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LessonCoachTest {
    private fun mv(u: String) = Mv.fromUci(u)

    @Test fun guidedInstructionNamesPieceAndTargetsNotTheSquare() {
        // Nb5-c7+ forks king e8 and rook a8
        val fen = "r3k3/8/8/1N6/8/8/8/4K3 w - - 0 1"
        val t = LessonCoach.instruction(fen, mv("b5c7"))
        assertThat(t).contains("knight")
        assertThat(t).contains("king")
        assertThat(t).contains("rook")
        assertThat(t).doesNotContain("c7")
    }

    @Test fun instructionForMateAndCapture() {
        assertThat(LessonCoach.instruction("6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1", mv("a1a8"))).contains("checkmate")
        assertThat(LessonCoach.instruction("4k3/8/8/3q4/8/8/8/3QK3 w - - 0 1", mv("d1d5"))).contains("win their queen")
    }

    @Test fun whyPicksTheKeyFact() {
        assertThat(LessonCoach.why("r3k3/8/8/1N6/8/8/8/4K3 w - - 0 1", mv("b5c7"))).contains("FORK")
        assertThat(LessonCoach.why("6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1", mv("a1a8"))).contains("CHECKMATE")
    }

    @Test fun whyWrongNamesMateAndMaterial() {
        // Kh1?? allows Rd1# (back rank, no luft)
        val mate = LessonCoach.whyWrong("3r2k1/5ppp/8/8/8/8/5PPP/6K1 w - - 0 1", mv("g1h1"), listOf(mv("d8d1")), null)
        assertThat(mate).contains("checkmate")
        val hang = LessonCoach.whyWrong("4k3/8/2p5/8/8/2N5/8/4K3 w - - 0 1", mv("c3b5"), listOf(mv("c6b5")), 3.0)
        assertThat(hang).contains("takes your knight")
        assertThat(hang).contains("3.0 pawns worse")
    }
}
