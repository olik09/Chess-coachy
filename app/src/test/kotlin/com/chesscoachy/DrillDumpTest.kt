package com.chesscoachy

import com.chesscoachy.learn.CardBoards
import com.chesscoachy.learn.Curriculum
import com.chesscoachy.learn.DrillGenerator
import com.chesscoachy.learn.DrillKind
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.inject.Inject

/** Dumps generated drill questions + lesson cards to JSON for independent Stockfish auditing. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [35])
class DrillDumpTest {
    @get:Rule val hilt = HiltAndroidRule(this)
    @Inject lateinit var generator: DrillGenerator

    @Before fun setUp() {
        assumeTrue(System.getenv("DRILL_DUMP") != null && File(System.getenv("STOCKFISH_BIN") ?: "").exists())
        hilt.inject()
    }

    @Test fun dump() = runBlocking {
        val per = System.getenv("DRILL_DUMP")!!.toInt()
        val out = File(System.getenv("DRILL_OUT") ?: "build/drills.jsonl").apply { parentFile?.mkdirs() }.bufferedWriter()
        val only = System.getenv("DRILL_KINDS")?.split(",")?.toSet()
        for (kind in DrillKind.entries.filter { only == null || it.name in only }) repeat(per) { i ->
            val s0 = CountingTransport.searches; val b0 = CountingTransport.busyNs
            val q = generator.next(kind, listOf(900, 1100, 1300).random())
            System.err.println("COST ${kind.name} searches=${CountingTransport.searches - s0} busyMs=${(CountingTransport.busyNs - b0) / 1_000_000}")
            out.write(buildJsonObject {
                put("kind", kind.name); put("type", q.type.name); put("fen", q.fen); put("prompt", q.prompt)
                put("squares", JsonArray(q.squares.map { JsonPrimitive(com.chesscoachy.chess.Sq.name(it)) }))
                put("moves", JsonArray(q.moves.map { JsonPrimitive(it.uci) }))
                put("solution", JsonArray(q.solution.map { JsonPrimitive(it.uci) }))
                put("options", JsonArray(q.options.map { JsonPrimitive(it) })); put("correct", q.correct)
                put("explanation", q.explanation)
            }.toString()); out.newLine()
        }
        for (l in Curriculum.lessons) for (c in l.cards) {
            val b = CardBoards.build(c) ?: continue
            out.write(buildJsonObject {
                put("kind", "CARD"); put("lesson", l.id); put("title", c.title); put("fen", b.fen); put("text", c.text)
                put("caption", b.caption ?: ""); put("arrows", JsonArray(c.arrows.map { JsonPrimitive(it) }))
            }.toString()); out.newLine()
        }
        out.close()
    }
}
