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

    @Test fun multiPvAnalysis() = runBlocking {
        val s = scheduler()
        val a = s.analyze(START_FEN, depth = 10, multiPv = 3)
        assertThat(a.lines).hasSize(3)
        assertThat(a.bestMove).isNotNull()
    }

    @Test fun findsMateThreat() = runBlocking {
        val s = scheduler()
        // Black threatens ...Qxh2# (queen h4 + bishop d6 battery); White to move.
        val fen = "r1b1k1nr/pppp1ppp/2n5/8/2B4q/2N3b1/PPPP2PP/R1BQK2R w KQkq - 0 1"
        val threat = ThreatProbe(s).probe("rnb1k1nr/pppp1ppp/3b4/4p3/4P2q/2N2N2/PPPP1PPP/R1BQKB1R w KQkq - 0 1")
        assertThat(threat).isNotNull()
        // Passing lets Black take on f2 / h2 or similar; the threat must be judged real.
        assertThat(threat!!.isReal).isTrue()
        assertThat(fen).isNotEmpty()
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
