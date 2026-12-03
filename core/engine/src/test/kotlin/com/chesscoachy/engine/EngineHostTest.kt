package com.chesscoachy.engine

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.START_FEN
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Runs the Kotlin engine stack against a host Stockfish binary when STOCKFISH_BIN is set
 * (skipped otherwise). Exercises UCI parsing, MultiPV, threat probes and the human bot.
 */
class EngineHostTest {
    private val bin = System.getenv("STOCKFISH_BIN")?.let(::File)

    private fun scheduler(): EngineScheduler {
        assumeTrue(bin != null && bin.exists())
        val engine = UciEngine(ProcessTransport(bin!!))
        runBlocking { engine.handshake(threads = 1, hashMb = 16) }
        return EngineScheduler { engine }
    }

    @Test fun parsesInfoLine() {
        val l = UciEngine.parseInfo("info depth 12 seldepth 18 multipv 2 score cp -34 nodes 1000 nps 1 pv e7e5 g1f3")!!
        assertThat(l.multipv).isEqualTo(2)
        assertThat(l.cp).isEqualTo(-34)
        assertThat(l.pv).containsExactly("e7e5", "g1f3").inOrder()
        assertThat(UciEngine.parseInfo("info depth 3 score mate -2 pv a1a2")!!.score).isLessThan(-9000)
    }

    @Test fun liveUpdatesWhenFewerMovesThanMultiPv() = runBlocking {
        val s = scheduler()
        // White is in check with a single legal reply (Rf1): MultiPV 3 still streams it.
        val fen = "7k/8/8/8/8/8/5RPP/r5K1 w - - 0 1"
        val updates = mutableListOf<Analysis>()
        val a = s.run { it.analyze(fen, depth = 10, multiPv = 3) { u -> updates += u } }
        assertThat(com.chesscoachy.chess.Rules.legalMoves(fen)).isNotEmpty()
        assertThat(updates).isNotEmpty()
        assertThat(a.lines).isNotEmpty()
    }

    @Test fun multiPvAnalysis() = runBlocking {
        val s = scheduler()
        val a = s.analyze(START_FEN, depth = 10, multiPv = 3)
        assertThat(a.lines).hasSize(3)
        assertThat(a.bestMove).isNotNull()
    }

    /** User report: after Qxh5?? White has NO threat (Black wins with ...Rxg2+); Kh1 must never be a "threat". */
    @Test fun quietMoveIsNeverAThreat() = runBlocking {
        val s = scheduler()
        val t = ThreatProbe(s).probe("5rk1/ppp2qp1/2npp1r1/2b1p2Q/4P3/3P3P/PPPN1PPN/R4RK1 b - - 0 1", depth = 13)
        assertThat(t).isNotNull()
        assertThat(t!!.isReal).isFalse()
        // Scholar's mate threat is real: Qxf7#.
        val t2 = ThreatProbe(s).probe("r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR b KQkq - 3 3", depth = 11)
        assertThat(t2!!.isReal).isTrue()
        assertThat(t2.san).isEqualTo("Qxf7#")
    }

    @Test fun botPlaysLegalMoves() = runBlocking {
        val s = scheduler()
        for (profile in listOf(HumanBot.ROSTER.first(), HumanBot.ROSTER.last())) {
            val bot = HumanBot(s, profile, Random(42))
            var fen = START_FEN
            val history = mutableListOf<String>()
            repeat(12) { i ->
                val d = bot.decide(fen, history, 180_000, 3_000, i / 2 + 1)
                assertThat(Rules.isLegal(fen, d.move)).isTrue()
                history += Rules.san(fen, d.move)
                fen = Rules.play(fen, d.move)!!
            }
        }
    }

    @Test fun nullMoveFenIsAnalyzable() = runBlocking {
        val s = scheduler()
        val nf = Rules.nullMoveFen(START_FEN)!!
        val a = s.analyze(nf, depth = 6)
        assertThat(Rules.isLegal(nf, Mv.fromUci(a.bestMove!!))).isTrue()
    }
}
