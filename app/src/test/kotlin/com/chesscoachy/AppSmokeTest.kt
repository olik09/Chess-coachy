package com.chesscoachy

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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

    @Before fun setUp() {
        assumeTrue(File(System.getenv("STOCKFISH_BIN") ?: "").exists())
        hilt.inject()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(File(out, "$name.png").path)
    }

    private fun waitText(text: String, timeout: Long = 60_000) =
        compose.waitUntil(timeout) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun click(text: String) {
        waitText(text)
        compose.onAllNodesWithText(text, substring = true).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun back() { compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }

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

        scrollTo("3-Second Scan"); click("3-Second Scan")
        waitText("MEMORISE"); shot("03_scan_show")
        waitText("QUESTION", 90_000); shot("04_scan_quiz")
        back()

        scrollTo("Thought Funnel"); click("Thought Funnel")
        waitText("Opponent's intent", 90_000); shot("05_funnel_threat")
        click("No real threat"); waitText("Next: candidates", 90_000); shot("06_funnel_verdict")
        back()

        scrollTo("Structure Lab"); click("Structure Lab"); waitText("Carlsbad"); shot("07_structures")
        click("Carlsbad"); waitText("QUIZ"); shot("08_structure_lesson"); back()
        scrollTo("Trap & Punishment"); click("Trap & Punishment"); waitText("Légal"); click("Légal"); waitText("They played"); shot("09_trap"); back(); back(); back()

        scrollTo("Woodpecker"); click("Woodpecker"); waitText("Core Tactics I"); shot("10_woodpecker")
        click("Core Tactics I"); waitText("to move", 30_000); Thread.sleep(800); shot("11_woodpecker_run"); back(); back()

        scrollTo("5+3 Tournament"); click("5+3 Tournament"); waitText("Arena"); shot("12_lobby")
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
