package com.chesscoachy

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.hasScrollAction
import com.github.takahirom.roborazzi.captureRoboImage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * End-to-end smoke test of the real app (Hilt graph, Room, assets, navigation, view models)
 * with the host Stockfish standing in for the JNI engine. Writes screenshots for visual QA.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppSmokeTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    private val out = File("build/screens").apply { mkdirs() }

    @javax.inject.Inject lateinit var repo: com.chesscoachy.data.repo.TrainingRepository
    @javax.inject.Inject lateinit var learnRepo: com.chesscoachy.data.settings.LearnRepository

    @Before fun setUp() {
        assumeTrue(File(System.getenv("STOCKFISH_BIN") ?: "").exists())
        hilt.inject()
        // A finished game where the player (Black) blunders into Scholar's mate, for the replay.
        kotlinx.coroutines.runBlocking {
            repo.saveGame(
                com.chesscoachy.data.db.GameRecord(
                    pgn = "1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7# 1-0", uciMoves = "e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7",
                    result = "1-0", userColor = "black", botId = "rex", botName = "Rex", botElo = 1000,
                    moveTimesMs = "1000,2000,1500,3000,1000,4000,500", clockAfterMs = "302000,301000,303500,300000,305000,299000,307000",
                    endedBy = "checkmate", playedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(File(out, "$name.png").path)
    }

    private fun waitText(text: String, timeout: Long = 60_000) = runCatching {
        compose.waitUntil(timeout) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }.onFailure { runCatching { shot("FAIL_waiting_for_${text.filter(Char::isLetterOrDigit)}") }; throw it }.getOrThrow()

    private fun click(text: String) {
        waitText(text)
        val node = compose.onAllNodesWithText(text, substring = true).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    private fun back() { compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }

    private fun playOnBoard(mv: com.chesscoachy.chess.Mv, orientation: com.chesscoachy.chess.PColor) {
        compose.onNodeWithTag("lessonBoard").performTouchInput {
            val sq = width / 8f
            fun c(s: Int): androidx.compose.ui.geometry.Offset {
                val f = com.chesscoachy.chess.Sq.file(s); val r = com.chesscoachy.chess.Sq.rank(s)
                return if (orientation == com.chesscoachy.chess.PColor.WHITE) androidx.compose.ui.geometry.Offset((f + .5f) * sq, (7 - r + .5f) * sq)
                else androidx.compose.ui.geometry.Offset((7 - f + .5f) * sq, (r + .5f) * sq)
            }
            click(c(mv.from)); advanceEventTime(400); click(c(mv.to))
        }
        compose.waitForIdle()
    }

    private fun nextUntil(text: String) {
        repeat(12) {
            if (compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return
            click("Next ▶")
        }
        waitText(text)
    }

    private fun scrollTo(text: String) {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text, substring = true))
    }

    @Test fun walkThroughEveryModule() {
        compose.waitForIdle()
        Thread.sleep(2000)
        compose.waitForIdle()
        shot("00_start")
        println("TREE:\n" + compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 6))
        waitText("Today's prescription")
        shot("01_home")

        click("R·A·D·A·R"); waitText("five sweeps"); shot("02_method"); back()

        // Learning Path: tiers / units / nodes
        click("Learning Path"); waitText("TIER 1"); Thread.sleep(500); shot("02a_path")
        back()

        // Lesson 1 from the Home hero card: hook → guided (hints, wrong move, right move) → challenge
        val items = com.chesscoachy.learn.LessonContent.parse(
            listOf("../core/data/src/main/assets/content/learning_path.json", "core/data/src/main/assets/content/learning_path.json").map(::File).first { it.exists() }.readText(),
        ).getValue("l01")
        click("Start Lesson"); waitText("Before every move, scan", 30_000); Thread.sleep(600); shot("02b_lesson_hook")
        click("Next ▶"); waitText("HOW TO SPOT IT"); shot("02b2_lesson_spot")
        click("Next ▶"); waitText("COMMON MISTAKES"); shot("02b3_lesson_mistakes")
        click("Next ▶"); waitText("WORKED EXAMPLE"); shot("02b4_lesson_example_start")
        click("Show solution ▶"); compose.mainClock.advanceTimeBy(400); shot("02b5_lesson_example_move1")
        repeat(8) { if (compose.onAllNodesWithText("Next move ▶").fetchSemanticsNodes().isNotEmpty()) click("Next move ▶") }
        waitText("Try it yourself"); waitText("Check it yourself"); shot("02b6_lesson_example_done")
        click("Try it yourself"); Thread.sleep(600); shot("02c_lesson_guided")
        val g = items[1]
        val side = com.chesscoachy.chess.Rules.sideToMove(g.start)
        val wrongMove = com.chesscoachy.chess.Rules.legalMoves(g.start).first { it !in g.accepted(0) }
        playOnBoard(wrongMove, side)
        compose.waitUntil(60_000) { compose.onAllNodesWithText("Try again", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("02d_lesson_wrong")
        // The wrong move is shown, explained, then taken back: wait until the board is playable again.
        compose.waitUntil(20_000) { compose.onAllNodes(hasText("Hint") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        click("Hint"); click("Hint"); click("Hint"); shot("02e_lesson_hint_arrow")
        for (i in g.sol.indices step 2) {
            playOnBoard(g.solution[i], side)
            if (i + 2 < g.sol.size) { compose.mainClock.advanceTimeBy(1500); waitText("They reply", 10_000) }
        }
        waitText("Continue", 10_000); Thread.sleep(400); shot("02f_lesson_guided_solved")
        // "Check it yourself" opens the ORIGINAL position with the solution loaded (step forward with ▶)
        click("Check it yourself with Stockfish"); waitText("Stockfish's top lines", 30_000)
        waitText("Start"); Thread.sleep(500); shot("02f2_lesson_check_with_stockfish")
        back()
        click("Continue"); waitText("Challenge 1", 10_000); Thread.sleep(500); shot("02g_lesson_challenge")
        back()

        scrollTo("Analysis board"); click("Analysis board"); waitText("Stockfish's top lines"); waitText("Eval +", 60_000); Thread.sleep(3000); shot("02g_analysis")
        click("What do they threaten"); compose.waitUntil(60_000) { listOf("Imagine it were", "If you ignore it").any { t -> compose.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() } }; shot("02h_analysis_threat"); back()

        scrollTo("3-Second Scan"); click("3-Second Scan")
        waitText("QUESTION", 90_000); shot("03_scan_learn")
        click("Need a hint"); shot("04_scan_hint")
        click("Blind (from memory)"); waitText("MEMORISE", 60_000); shot("04b_scan_blind")
        back()

        scrollTo("Thought Funnel"); click("Thought Funnel")
        compose.waitUntil(90_000) { listOf("Opponent's intent", "Candidates (CCT").any { t -> compose.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() } }
        if (compose.onAllNodesWithText("Opponent's intent", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            // (A position where you're in check skips straight to candidates.)
            shot("05_funnel_threat"); click("No real threat"); waitText("Next: candidates", 90_000); shot("06_funnel_verdict")
        }
        back()

        scrollTo("Structure Lab"); click("Structure Lab"); waitText("Carlsbad"); shot("07_structures")
        click("Carlsbad"); waitText("QUIZ"); shot("08_structure_lesson"); back()
        scrollTo("Trap & Punishment"); click("Trap & Punishment"); waitText("Légal"); click("Légal"); waitText("They played"); shot("09_trap"); back(); back(); back()

        scrollTo("Woodpecker"); click("Woodpecker"); waitText("Core Tactics I"); shot("10_woodpecker")
        click("Core Tactics I"); waitText("to move", 30_000); Thread.sleep(800); shot("11_woodpecker_run"); back(); back()

        scrollTo("5+3 Tournament"); click("5+3 Tournament"); waitText("Arena"); shot("12_lobby")
        scrollTo("checkmate"); click("checkmate"); waitText("Replay your game", 180_000); shot("12a_replay_start")
        click("Next mistake"); shot("12b_replay_mistake")
        back(); scrollTo("Start arena")
        click("Start arena"); waitText("R1"); shot("13_arena")
        click("Play"); waitText("You", 30_000); Thread.sleep(4000); shot("14_game"); back(); compose.waitForIdle(); shot("15_resign_dialog")
        compose.onAllNodesWithText("Resign").onLast().performClick(); waitText("Thought Audit", 30_000); shot("16_game_over")
        compose.waitUntil(30_000) { compose.onAllNodes(hasText("Thought Audit") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(hasText("Thought Audit") and isEnabled()).onFirst().performClick()
        waitText("Clock vs. Thermometer", 180_000); shot("17_audit"); back(); back()

        scrollTo("Daily Puzzles"); click("Daily Puzzles"); waitText("to move", 30_000); Thread.sleep(800); shot("18_daily"); back()
        scrollTo("Blindspot Review"); click("Blindspot Review"); waitText("due"); shot("19_review"); back()
        scrollTo("Progress"); click("Progress"); waitText("Training rating"); shot("20_progress"); back()
    }
}
