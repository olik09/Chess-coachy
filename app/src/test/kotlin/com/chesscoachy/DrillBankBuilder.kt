package com.chesscoachy

import com.chesscoachy.engine.UciEngine
import com.chesscoachy.learn.DrillBank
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

/**
 * Builds candidates for the verified drill bank with the REAL generator at depth 20 (no time cap).
 * BANK_OUT=file.jsonl BANK_PER=n [BANK_KINDS=A,B] STOCKFISH_BIN=... ; then filter them with
 * tools/audit_drills.py --strict and write assets/content/drill_bank.json (tools/make_bank.py).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [35])
class DrillBankBuilder {
    @get:Rule val hilt = HiltAndroidRule(this)
    @javax.inject.Inject lateinit var generator: DrillGenerator

    @Before fun setUp() {
        assumeTrue(System.getenv("BANK_OUT") != null && File(System.getenv("STOCKFISH_BIN") ?: "").exists())
        hilt.inject()
    }

    @Test fun build() = runBlocking {
        UciEngine.MAX_SEARCH_MS = 600_000
        generator.depth = System.getenv("BANK_DEPTH")?.toInt() ?: 20
        generator.useBank = false
        val per = System.getenv("BANK_PER")!!.toInt()
        val only = System.getenv("BANK_KINDS")?.split(",")?.toSet()
        val out = File(System.getenv("BANK_OUT")!!).apply { parentFile?.mkdirs() }
        val seen = HashSet<String>()
        for (kind in DrillBank.KINDS.filter { only == null || it.name in only }) {
            var made = 0; var tries = 0
            while (made < per && tries < per * 40) {
                tries++
                val q = runCatching { generator.make(kind, listOf(900, 1100, 1300, 1500).random()) }.getOrNull() ?: continue
                if (!seen.add(kind.name + q.fen + q.prompt)) continue
                val e = DrillBank.toEntry(kind, q)
                val line = buildJsonObject {
                    put("kind", kind.name); put("type", q.type.name); put("fen", q.fen); put("prompt", q.prompt)
                    put("squares", JsonArray(q.squares.map { JsonPrimitive(com.chesscoachy.chess.Sq.name(it)) }))
                    put("moves", JsonArray(q.moves.map { JsonPrimitive(it.uci) }))
                    put("solution", JsonArray(q.solution.map { JsonPrimitive(it.uci) }))
                    put("options", JsonArray(q.options.map { JsonPrimitive(it) })); put("correct", q.correct)
                    put("explanation", q.explanation)
                    put("entry", DrillBank.json.encodeToJsonElement(DrillBank.Entry.serializer(), e))
                }
                out.appendText(line.toString() + "\n")
                made++
                System.err.println("BANK ${kind.name} $made/$per (tries $tries)")
            }
        }
    }
}
