package com.chesscoachy.coach

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PuzzleSessionTest {
    @Test fun solvesLineWithReplies() {
        // Back-rank: 1.Rd8+ Rxd8?? no — simple mate in one.
        val s = PuzzleSession("6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1", listOf(Mv.fromUci("d1d8")))
        assertThat(s.tryMove(Mv.fromUci("d1d7"))).isInstanceOf(PuzzleSession.Outcome.Wrong::class.java)
        val r = s.tryMove(Mv.fromUci("d1d8")) as PuzzleSession.Outcome.Correct
        assertThat(r.solved).isTrue()
        assertThat(s.done).isTrue()
    }

    @Test fun radarFindsMateAndBackRank() {
        val report = BoardAnalyzer.analyze("6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1")
        val scan = ThoughtProcessCoach.radar(report, null)
        assertThat(scan.headline).contains("Mate")
        assertThat(scan.steps.first { it.key == RadarKey.DIRECT }.findings.joinToString()).contains("Rd8#")
    }
}
