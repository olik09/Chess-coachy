package com.chesscoachy.chess

import com.chesscoachy.chess.clock.FischerClock
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ClockTest {
    @Test fun incrementAndSwitch() {
        var t = 0L
        val c = FischerClock(300_000, 3_000) { t }
        c.start(PColor.WHITE)
        t = 10_000
        assertThat(c.remaining(PColor.WHITE)).isEqualTo(290_000)
        assertThat(c.press()).isEqualTo(10_000)
        assertThat(c.remaining(PColor.WHITE)).isEqualTo(293_000)
        assertThat(c.running).isEqualTo(PColor.BLACK)
        t = 15_000
        assertThat(c.remaining(PColor.BLACK)).isEqualTo(295_000)
        c.pause(); t = 100_000; c.resume(); t = 101_000
        assertThat(c.remaining(PColor.BLACK)).isEqualTo(294_000)
    }

    @Test fun flagFall() {
        var t = 0L
        val c = FischerClock(1_000, 3_000) { t }
        c.start(PColor.WHITE)
        t = 1_500
        assertThat(c.flagged()).isEqualTo(PColor.WHITE)
        assertThat(FischerClock.format(9_450)).isEqualTo("9.4")
        assertThat(FischerClock.format(185_000)).isEqualTo("3:05")
    }
}
