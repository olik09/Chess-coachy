package com.chesscoachy.data

import com.chesscoachy.data.db.SrsCard
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.data.srs.Sm2
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class Sm2Test {
    private val card = SrsCard(id = "x", blindspot = "LOOSE_PIECES", fen = "", solution = "", prompt = "", source = "SCAN", dueAt = 0, createdAt = 0)

    @Test fun intervalsGrow() {
        var c = card
        c = Sm2.review(c, 5, 0); assertThat(c.intervalDays).isEqualTo(1)
        c = Sm2.review(c, 5, 0); assertThat(c.intervalDays).isEqualTo(4)
        c = Sm2.review(c, 4, 0); assertThat(c.intervalDays).isAtLeast(10)
        assertThat(c.ease).isAtLeast(2.5)
    }

    @Test fun lapseResets() {
        var c = Sm2.review(Sm2.review(card, 5, 0), 5, 0)
        c = Sm2.review(c, 1, 1000)
        assertThat(c.repetitions).isEqualTo(0)
        assertThat(c.lapses).isEqualTo(1)
        assertThat(c.dueAt).isEqualTo(1000 + Sm2.RELEARN_MS)
        assertThat(c.ease).isLessThan(2.5)
    }

    @Test fun gradingUsesSpeed() {
        assertThat(Sm2.grade(true, 2_000, 10_000)).isEqualTo(5)
        assertThat(Sm2.grade(true, 8_000, 10_000)).isEqualTo(4)
        assertThat(Sm2.grade(true, 20_000, 10_000)).isEqualTo(3)
        assertThat(Sm2.grade(false, 1_000, 10_000)).isEqualTo(1)
    }

    @Test fun themeMapping() {
        assertThat(Blindspot.fromThemes(listOf("backRankMate", "mateIn2"))).isEqualTo(Blindspot.BACK_RANK)
        assertThat(Blindspot.fromThemes(listOf("fork", "short"))).isEqualTo(Blindspot.MISSED_FORCING)
        assertThat(Blindspot.fromThemes(listOf("rookEndgame"))).isEqualTo(Blindspot.ENDGAME_TECHNIQUE)
    }
}
