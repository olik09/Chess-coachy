package com.chesscoachy

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Rules
import com.chesscoachy.coach.MoveExplainer
import com.chesscoachy.engine.EngineScheduler
import com.chesscoachy.engine.ProcessTransport
import com.chesscoachy.engine.ThreatProbe
import com.chesscoachy.engine.UciEngine
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Positions users reported, checked with a real Stockfish (STOCKFISH_BIN). */
class UserReportsTest {
    private fun scheduler(): EngineScheduler {
        val bin = System.getenv("STOCKFISH_BIN")?.let(::File)
        assumeTrue(bin != null && bin.exists())
        val e = UciEngine(ProcessTransport(bin!!))
        runBlocking { e.handshake(threads = 2, hashMb = 32) }
        return EngineScheduler { e }
    }

    /** "Black has a real threat" — no: …Bxh6 is met by Nxh6. But WHITE has mate in 2 (Bxg7+ Rxg7 Qxg7#). */
    @Test fun scanNoThreatButMateInTwo() = runBlocking {
        val s = scheduler()
        val fen = "r1bq2rk/1p1n1pbn/p2p3B/2pPpN2/2P1P1Q1/2NB4/PP3PPP/R5K1 w - - 0 1"
        val t = ThreatProbe(s).probe(fen, depth = 14)!!
        assertThat(t.isReal).isFalse()
        val a = s.analyze(fen, depth = 16, multiPv = 2)
        assertThat(a.best!!.mate).isEqualTo(2)
        assertThat(a.best!!.pv.first()).isEqualTo("h6g7")
        val nullFen = Rules.nullMoveFen(fen)!!
        val story = MoveExplainer.narrate(nullFen, Rules.parseSanLine(nullFen, t.line.joinToString(" "))!!.take(4), theirs = true)
        val mine = MoveExplainer.narrate(fen, a.best!!.pv.map(Mv::fromUci))
        println(story); println(mine)
        assertThat(story).contains("Bxh6")
        assertThat(mine).contains("CHECKMATE")
    }
}
