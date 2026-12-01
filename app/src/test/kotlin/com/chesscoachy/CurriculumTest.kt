package com.chesscoachy

import com.chesscoachy.learn.CardBoards
import com.chesscoachy.learn.CardOverlay
import com.chesscoachy.learn.Curriculum
import com.chesscoachy.learn.DrillGenerator
import com.chesscoachy.learn.DrillKind
import com.chesscoachy.learn.QType
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.inject.Inject

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [35])
class CurriculumTest {
    @get:Rule val hilt = HiltAndroidRule(this)
    @Inject lateinit var generator: DrillGenerator

    @Before fun setUp() = hilt.inject()

    @Test fun everyCardBuildsAMeaningfulBoard() {
        assertThat(Curriculum.lessons.map { it.id }.toSet()).hasSize(Curriculum.lessons.size)
        for (l in Curriculum.lessons) for (c in l.cards) {
            if (c.line == null && c.fen == null) continue
            val b = CardBoards.build(c)
            assertWithMessage("${l.id}/${c.title} builds").that(b).isNotNull()
            if (c.overlay in setOf(CardOverlay.LOOSE, CardOverlay.CHECKS, CardOverlay.CAPTURES, CardOverlay.PINS, CardOverlay.GOLDEN, CardOverlay.BREAKS, CardOverlay.EN_PRISE, CardOverlay.ATTACKS, CardOverlay.ATTACKERS_DEFENDERS, CardOverlay.WORST)) {
                val ov = b!!.overlay
                assertWithMessage("${l.id}/${c.title} overlay non-empty (${b.caption})").that(ov.arrows.size + ov.marks.size).isGreaterThan(0)
            }
            println("${l.id} · ${c.title}: ${b?.caption}")
        }
    }

    /** Regression: a user found dxe5?? marked "correct" (it allows Qxd1+ Rxd1 Rxd1#). */
    @Test fun poisonedCaptureIsDetected() = runBlocking {
        assumeTrue(File(System.getenv("STOCKFISH_BIN") ?: "").exists())
        val fen = "r2r2k1/pb3p1p/1p2pnBB/3qb3/3P4/6R1/PP3PPP/R2Q2K1 w - - 0 1"
        val best = generator.best(fen)
        assertThat(best.bestMove).isEqualTo("g6e4")
        val verdict = generator.judgeCapture(fen, com.chesscoachy.chess.Mv.fromUci("d4e5"), best.best!!.score)
        assertThat(verdict).isEqualTo(DrillGenerator.CaptureVerdict.POISONED)
    }

    @Test fun everyDrillGeneratesAnswerableQuestions() = runBlocking {
        val needsEngine = setOf(DrillKind.THREAT, DrillKind.BLUNDER_CHECK)
        val hasEngine = File(System.getenv("STOCKFISH_BIN") ?: "").exists()
        for (kind in DrillKind.entries) {
            if (kind in needsEngine && !hasEngine) continue
            repeat(if (kind in setOf(DrillKind.HANGING, DrillKind.WINNING_CAPTURE, DrillKind.BLUNDER_CHECK)) 8 else 3) {
                val q = generator.next(kind, 1000)
                val answerable = when (q.type) {
                    QType.TAP_ALL, QType.TAP_ONE -> q.squares.isNotEmpty()
                    QType.CHOICE -> q.correct in q.options.indices
                    QType.FIND_MOVES -> q.moves.isNotEmpty()
                    QType.PLAY_LINE -> q.solution.isNotEmpty()
                }
                assertWithMessage("$kind answerable").that(answerable).isTrue()
                assertWithMessage("$kind has tip").that(q.tip).isNotEmpty()
                assertWithMessage("$kind has explanation").that(q.explanation).isNotEmpty()
                assertWithMessage("$kind has hints").that(q.hints).isNotEmpty()
                println("$kind → ${q.type}: ${q.prompt} | ${q.explanation.take(100)}")
            }
        }
        assumeTrue(hasEngine)
    }
}
