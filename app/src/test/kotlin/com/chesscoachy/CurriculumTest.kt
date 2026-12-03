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

    @Test fun everyWorkedExampleHasVerifiedPuzzles() {
        val dir = listOf("../core/data/src/main/assets/content", "core/data/src/main/assets/content").map(::File).first { it.exists() }
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val pool = json.decodeFromString<List<com.chesscoachy.data.content.WoodpeckerSet>>(File(dir, "woodpecker.json").readText()).flatMap { it.puzzles } +
            json.decodeFromString<List<com.chesscoachy.data.content.Puzzle>>(File(dir, "daily_pool.json").readText())
        for (l in Curriculum.lessons) for (c in l.cards.filter { it.example.isNotEmpty() }) {
            val n = pool.count { p -> p.themes.any { it in c.example } && p.moves.size in 2..6 && p.rating <= 1600 }
            assertWithMessage("${l.id}/${c.title} example pool").that(n).isAtLeast(3)
        }
    }

    /** Regressions from user reports, judged by the live engine. */
    @Test fun userReportedPositions() = runBlocking {
        assumeTrue(File(System.getenv("STOCKFISH_BIN") ?: "").exists())
        val sq = com.chesscoachy.chess.Sq::parse
        // 1) dxe5?? allowed Qxd1+ Rxd1 Rxd1#: the e5 bishop is poisoned.
        val a = generator.judgeTarget("r2r2k1/pb3p1p/1p2pnBB/3qb3/3P4/6R1/PP3PPP/R2Q2K1 w - - 0 1", sq("e5"))
        assertThat(a.verdict).isEqualTo(DrillGenerator.TargetVerdict.POISONED)
        // 2) The f5 bishop is winnable — with the QUEEN (Qxf5 also hits f6), not the bishop.
        val b = generator.judgeTarget("3r1rk1/ppq2pp1/5b1p/3p1b2/8/2PB1Q2/PP3PPP/R3R1K1 w - - 0 1", sq("f5"))
        assertThat(b.verdict).isEqualTo(DrillGenerator.TargetVerdict.WIN)
        assertThat(b.bestCapture?.uci).isEqualTo("f3f5")
        // 3) dxe5 wins the knight: ...Qxd2 is met by Bxd2.
        val c = generator.judgeTarget("r4rk1/ppb2p1p/3qp1p1/4n1Bn/1PBP4/P4P2/3QNPRP/R6K w - - 0 1", sq("e5"))
        assertThat(c.verdict).isEqualTo(DrillGenerator.TargetVerdict.WIN)
        assertThat(c.bestCapture?.uci).isEqualTo("d4e5")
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
