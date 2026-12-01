package com.chesscoachy.engine

import com.chesscoachy.chess.Mv
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Runs the real JNI bridge (host build) exactly like the phone does, multi-threaded. */
class JniBridgeTest {
    @Test fun phoneLikeEngine() = runBlocking {
        val dir = System.getenv("SF_JNI_DIR")
        assumeTrue(dir != null)
        NativeStockfish.nativeStart(dir!!)
        val engine = UciEngine(NativeStockfish)
        engine.handshake(threads = 4, hashMb = 64)
        val s = EngineScheduler { engine }
        val cases = listOf(
            "3r1rk1/ppq2pp1/5b1p/3p1b2/8/2PB1Q2/PP3PPP/R3R1K1 w - - 0 1" to "d3f5",
            "r4rk1/ppb2p1p/3qp1p1/4n1Bn/1PBP4/P4P2/3QNPRP/R6K w - - 0 1" to "d4e5",
        )
        for ((fen, cap) in cases) {
            val best = s.analyze(fen, depth = 13)
            val forced = s.run { it.analyze(fen, depth = 13, searchMoves = listOf(cap)) }
            println("FEN $fen\n  best ${best.bestMove} ${best.best?.score} pv ${best.best?.pv?.take(4)}\n  forced $cap -> ${forced.best?.score} pv ${forced.best?.pv?.take(4)}")
            // Sanity: the phone-path engine must find the real best moves.
            org.junit.Assert.assertEquals(if (cap == "d3f5") "f3f5" else "d4e5", best.bestMove)
            org.junit.Assert.assertTrue((best.best?.score ?: 0) > 300)
        }
    }
}
