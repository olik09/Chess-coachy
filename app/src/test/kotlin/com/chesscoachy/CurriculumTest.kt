package com.chesscoachy

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Rules
import com.chesscoachy.coach.LessonCoach
import com.chesscoachy.data.settings.LearnProgress
import com.chesscoachy.learn.Curriculum
import com.chesscoachy.learn.LessonContent
import com.chesscoachy.learn.NodeState
import com.chesscoachy.learn.PathItem
import com.chesscoachy.learn.PathProgress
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

    // ------------------------------------------------------------------ structure

    @Test fun pathHas4Tiers12Units36Lessons() {
        assertThat(Curriculum.tiers).hasSize(4)
        assertThat(Curriculum.units).hasSize(12)
        assertThat(Curriculum.lessons).hasSize(36)
        assertThat(Curriculum.lessons.map { it.number }).isEqualTo((1..36).toList())
        assertThat(Curriculum.lessons.map { it.id }.toSet()).hasSize(36)
        Curriculum.tiers.forEach { assertThat(it.units).hasSize(3) }
        Curriculum.units.forEach { assertThat(it.lessons).hasSize(3) }
        // Pacing: Tiers 1–2 untimed, Tiers 3–4 offer a 15–30 s blitz timer
        assertThat(Curriculum.tiers.take(2).all { !it.timed }).isTrue()
        Curriculum.tiers.drop(2).forEach { assertThat(it.blitzTimerSeconds).isIn(15..30) }
        Curriculum.tiers.forEach { assertThat(Curriculum.challengeCount(it.number)).isIn(3..5) }
    }

    @Test fun lessonCopyIsShortAndComplete() {
        for (l in Curriculum.lessons) {
            for ((name, text) in listOf("hook" to l.hook, "task" to l.task, "nudge" to l.nudge, "takeaway" to l.takeaway)) {
                assertWithMessage("${l.id} $name").that(text.trim()).isNotEmpty()
                assertWithMessage("${l.id} $name is punchy").that(text.length).isAtMost(200)
            }
            assertWithMessage("${l.id} hook ≤ 2 sentences").that(Regex("[.!?](\\s|$)").findAll(l.hook).count()).isAtMost(2)
        }
    }

    @Test fun everyLessonTeachesBeforeItTests() {
        for (l in Curriculum.lessons) {
            val t = com.chesscoachy.learn.LessonTheory.of(l.id)
            assertWithMessage("${l.id} has teaching pages").that(t).isNotNull()
            assertWithMessage("${l.id} idea").that(t!!.idea.length).isAtLeast(120)
            assertWithMessage("${l.id} how-to-spot steps").that(t.spot.size).isAtLeast(3)
            assertWithMessage("${l.id} common mistakes").that(t.mistakes.size).isAtLeast(2)
        }
    }

    // ------------------------------------------------------------------ content

    private val content: Map<String, List<PathItem>> by lazy {
        val f = listOf("../core/data/src/main/assets/content/learning_path.json", "core/data/src/main/assets/content/learning_path.json").map(::File).first { it.exists() }
        LessonContent.parse(f.readText())
    }

    @Test fun everyLessonHasVerifiedLegalPositions() {
        for (l in Curriculum.lessons) {
            val items = content[l.id].orEmpty()
            val tier = Curriculum.tierOf(l.id).number
            assertWithMessage("${l.id} positions (hook + guided + challenges)").that(items.size).isAtLeast(2 + Curriculum.challengeCount(tier))
            items.forEachIndexed { n, it ->
                val tag = "${l.id}#$n ${it.src}"
                assertWithMessage("$tag start FEN is legal").that(Rules.legalMoves(it.start)).isNotEmpty()
                if (it.pre != null && it.last != null) assertWithMessage("$tag setup move leads to start").that(Rules.play(it.pre!!, Mv.fromUci(it.last!!))?.split(" ")?.take(3)).isEqualTo(it.start.split(" ").take(3))
                assertWithMessage("$tag has a solution").that(it.sol).isNotEmpty()
                assertWithMessage("$tag alternatives per player move").that(it.alts).hasSize((it.sol.size + 1) / 2)
                var fen = it.start
                it.solution.forEachIndexed { i, mv ->
                    assertWithMessage("$tag move $i ${mv.uci} legal").that(Rules.isLegal(fen, mv)).isTrue()
                    if (i % 2 == 0) {
                        val acc = it.accepted(i / 2)
                        assertWithMessage("$tag accepted moves contain the solution").that(acc).contains(mv)
                        acc.forEach { a -> assertWithMessage("$tag alt ${a.uci} legal").that(Rules.isLegal(fen, a)).isTrue() }
                        // Coach feedback is never empty
                        assertWithMessage("$tag why").that(LessonCoach.why(fen, mv)).isNotEmpty()
                        assertWithMessage("$tag instruction").that(LessonCoach.instruction(fen, mv)).isNotEmpty()
                    }
                    fen = Rules.play(fen, mv)!!
                }
            }
        }
    }

    @Test fun wrongMoveFeedbackExplainsTheRefutation() {
        // Back-rank: Kh1?? walks into Rd1#.
        val fen = "3r2k1/5ppp/8/8/8/8/5PPP/4R1K1 w - - 0 1"
        val text = LessonCoach.whyWrong(fen, Mv.fromUci("g1h1"), listOf(Mv.fromUci("d8d1"), Mv.fromUci("e1d1")), 1.5)
        assertThat(text).isNotEmpty()
        // Hanging: Nc3-b5?? is taken by the pawn.
        val f2 = "4k3/8/2p5/8/8/2N5/8/4K3 w - - 0 1"
        val t2 = LessonCoach.whyWrong(f2, Mv.fromUci("c3b5"), listOf(Mv.fromUci("c6b5")), 3.0)
        assertThat(t2).contains("takes your knight")
    }

    // ------------------------------------------------------------------ progress rules

    @Test fun lessonsUnlockInOrder() {
        val ids = Curriculum.lessons.map { it.id }
        val fresh = LearnProgress()
        assertThat(PathProgress.isUnlocked(ids[0], fresh)).isTrue()
        assertThat(PathProgress.isUnlocked(ids[1], fresh)).isFalse()
        assertThat(PathProgress.resume(fresh).id).isEqualTo(ids[0])
        assertThat(PathProgress.state(ids[0], fresh)).isEqualTo(NodeState.CURRENT)
        assertThat(PathProgress.state(ids[1], fresh)).isEqualTo(NodeState.LOCKED)

        val one = LearnProgress(completed = setOf(ids[0]), stars = mapOf(ids[0] to 2))
        assertThat(PathProgress.isUnlocked(ids[1], one)).isTrue()
        assertThat(PathProgress.isUnlocked(ids[2], one)).isFalse()
        assertThat(PathProgress.resume(one).id).isEqualTo(ids[1])
        assertThat(PathProgress.state(ids[0], one)).isEqualTo(NodeState.COMPLETED)

        // The remembered current lesson wins while it's open and unfinished
        val cur = one.copy(current = ids[0])
        assertThat(PathProgress.resume(cur).id).isEqualTo(ids[1])   // ids[0] is completed → next
        // Skip ahead: unlocking Tier 3 opens its first lesson
        val t3 = Curriculum.tiers[2].lessons.first().id
        assertThat(PathProgress.isUnlocked(t3, fresh)).isFalse()
        assertThat(PathProgress.isUnlocked(t3, fresh.copy(unlockedTiers = setOf(3)))).isTrue()
        assertThat(PathProgress.isUnlocked(ids.last(), fresh.copy(unlockAll = true))).isTrue()
        // Progress bars
        assertThat(PathProgress.unitProgress(Curriculum.units[0], one)).isWithin(1e-6f).of(1 / 3f)
        assertThat(PathProgress.starsIn(Curriculum.tiers[0], one)).isEqualTo(2)
    }

    @Test fun resumeAlwaysPointsAtTheFirstUnfinishedLesson() {
        val ids = Curriculum.lessons.map { it.id }
        // Every lesson is a bite-sized 2–4 minutes, so "Continue" always shows a sensible time.
        Curriculum.lessons.forEach { assertWithMessage("${it.id} minutes").that(it.minutes).isIn(2..4) }
        // Lessons 1–3 done → resume at 4, with its minutes
        val p = LearnProgress(completed = ids.take(3).toSet())
        assertThat(PathProgress.resume(p).id).isEqualTo(ids[3])
        assertThat(PathProgress.resume(p).minutes).isIn(2..4)
        // Unlock-all with a gap (1 and 3 done, 2 not): the first unfinished lesson wins
        val gap = LearnProgress(completed = setOf(ids[0], ids[2]), unlockAll = true)
        assertThat(PathProgress.resume(gap).id).isEqualTo(ids[1])
        // A remembered current lesson that is still locked is ignored
        val lockedCurrent = LearnProgress(current = ids[10])
        assertThat(PathProgress.resume(lockedCurrent).id).isEqualTo(ids[0])
        // …but an unlocked, unfinished current lesson is resumed
        val opened = LearnProgress(completed = ids.take(5).toSet(), current = ids[5])
        assertThat(PathProgress.resume(opened).id).isEqualTo(ids[5])
        // Everything done → the last lesson (no crash, nothing out of range)
        assertThat(PathProgress.resume(LearnProgress(completed = ids.toSet())).id).isEqualTo(ids.last())
    }

    @Test fun analysisRouteStaysBounded() {
        val moves = List(500) { com.chesscoachy.chess.Mv.fromUci("e2e4") }
        val route = com.chesscoachy.nav.Routes.analysis(com.chesscoachy.chess.START_FEN, moves)
        assertThat(route.substringAfter("?moves=").split(",")).hasSize(com.chesscoachy.nav.Routes.MAX_ANALYSIS_MOVES)
    }

    @Test fun starsFollowAccuracy() {
        assertThat(PathProgress.challengeScore(solved = true, mistakes = 0, hints = 0, solutionShown = false)).isEqualTo(1.0)
        assertThat(PathProgress.challengeScore(solved = true, mistakes = 1, hints = 0, solutionShown = false)).isEqualTo(0.5)
        assertThat(PathProgress.challengeScore(solved = true, mistakes = 0, hints = 2, solutionShown = false)).isEqualTo(0.5)
        assertThat(PathProgress.challengeScore(solved = true, mistakes = 3, hints = 0, solutionShown = true)).isEqualTo(0.0)
        assertThat(PathProgress.stars(1.0)).isEqualTo(3)
        assertThat(PathProgress.stars(0.9)).isEqualTo(3)
        assertThat(PathProgress.stars(listOf(1.0, 0.5, 0.5).average())).isEqualTo(2)
        assertThat(PathProgress.stars(0.2)).isEqualTo(1)
    }

    @Test fun lessonPicksHookGuidedAndChallenges() {
        val items = content.getValue("l04")
        val a = LessonContent.pick(items, 3, seed = 1)!!
        assertThat(a.hook).isEqualTo(items[0])
        assertThat(a.guided).isEqualTo(items[1])
        assertThat(a.challenges).hasSize(3)
        assertThat(a.challenges).containsNoneOf(items[0], items[1])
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
