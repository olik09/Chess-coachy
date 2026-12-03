package com.chesscoachy

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.START_FEN
import com.chesscoachy.chess.Sq
import com.chesscoachy.ui.board.ChessBoard
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Taps an en-passant capture on the real board composable, both orientations, tap and drag. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardEnPassantTest {
    @get:Rule val compose = createComposeRule()

    private fun run(fen: String, from: String, to: String, orientation: PColor, drag: Boolean): Mv? {
        var got: Mv? = null
        compose.setContent { ChessBoard(fen, Modifier.size(400.dp).testTag("b"), orientation = orientation, movableColor = Rules.sideToMove(fen), onMove = { got = it }) }
        compose.onNodeWithTag("b").performTouchInput {
            val sq = width / 8f
            fun c(name: String): Offset { val s = Sq.parse(name); val f = Sq.file(s); val r = Sq.rank(s)
                return if (orientation == PColor.WHITE) Offset((f + .5f) * sq, (7 - r + .5f) * sq) else Offset((7 - f + .5f) * sq, (r + .5f) * sq) }
            if (drag) { val a = c(from); val b = c(to); down(a); for (i in 1..20) { advanceEventTime(16); moveTo(a + (b - a) * (i / 20f)) }; advanceEventTime(16); up() }
            else { click(c(from)); advanceEventTime(400); click(c(to)) }
        }
        compose.waitForIdle()
        return got
    }

    private val whiteEp = Rules.playAll(START_FEN, listOf("e2e4", "a7a6", "e4e5", "d7d5").map(Mv::fromUci))!!
    private val blackEp = Rules.playAll(START_FEN, listOf("a2a3", "d7d5", "a3a4", "d5d4", "e2e4").map(Mv::fromUci))!!

    @Test fun checkmateBanner() {
        compose.setContent { ChessBoard("6k1/5ppp/8/8/8/8/5PPP/1q4K1 w - - 0 1", Modifier.size(400.dp).testTag("b")) }
        compose.onNodeWithText("Checkmate — Black wins").assertExists()
        compose.onNodeWithTag("b").captureRoboImage("build/screens/board_checkmate.png")
    }

    @Test fun whiteTap() { assertThat(run(whiteEp, "e5", "d6", PColor.WHITE, false)).isEqualTo(Mv.fromUci("e5d6")) }
    @Test fun whiteDrag() { assertThat(run(whiteEp, "e5", "d6", PColor.WHITE, true)).isEqualTo(Mv.fromUci("e5d6")) }
    @Test fun blackTap() { assertThat(run(blackEp, "d4", "e3", PColor.BLACK, false)).isEqualTo(Mv.fromUci("d4e3")) }
    @Test fun blackDrag() { assertThat(run(blackEp, "d4", "e3", PColor.BLACK, true)).isEqualTo(Mv.fromUci("d4e3")) }
    @Test fun normalMoveDrag() { assertThat(run(whiteEp, "e5", "e6", PColor.WHITE, true)).isEqualTo(Mv.fromUci("e5e6")) }
    @Test fun normalMoveTap() { assertThat(run(whiteEp, "e5", "e6", PColor.WHITE, false)).isEqualTo(Mv.fromUci("e5e6")) }
}
