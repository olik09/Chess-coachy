package com.chesscoachy.engine

import com.chesscoachy.chess.EvalMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** One principal variation. Scores are from the side to move's point of view (UCI convention). */
data class PvLine(val multipv: Int, val depth: Int, val cp: Int?, val mate: Int?, val pv: List<String>) {
    /** Comparable centipawn score: mates mapped to ±(10000 - plies). */
    val score: Int get() = mate?.let { EvalMath.mateToCp(it) } ?: cp ?: 0
    val move: String? get() = pv.firstOrNull()
    val display: String get() = EvalMath.formatCp(cp, mate)
}

data class Analysis(val fen: String, val lines: List<PvLine>, val bestMove: String?) {
    val best: PvLine? get() = lines.firstOrNull()
    /** Score of the best line from White's perspective. */
    fun whiteScore(): Int {
        val s = best?.score ?: 0
        return if (fen.split(" ").getOrNull(1) == "b") -s else s
    }
    /** Gap between best and second-best line, in cp. Large gap = "only move" position. */
    val onlyMoveGap: Int get() = if (lines.size < 2) 0 else (lines[0].score - lines[1].score).coerceAtMost(2000)
}

/**
 * Minimal, robust UCI client. Not thread-safe by itself: always go through [EngineScheduler].
 */
class UciEngine(private val transport: EngineTransport) {
    @Volatile private var searching = false
    private var currentMultiPv = 1

    suspend fun handshake(threads: Int = 2, hashMb: Int = 32) = withContext(Dispatchers.IO) {
        transport.send("uci")
        waitFor("uciok", 15_000)
        transport.send("setoption name Threads value $threads")
        transport.send("setoption name Hash value $hashMb")
        transport.send("setoption name MultiPV value 1")
        isReady()
    }

    suspend fun isReady() = withContext(Dispatchers.IO) {
        transport.send("isready")
        waitFor("readyok", 60_000)
    }

    suspend fun newGame() = withContext(Dispatchers.IO) {
        transport.send("ucinewgame")
        isReady()
    }

    fun setOption(name: String, value: String) = transport.send("setoption name $name value $value")

    /** Interrupts a running search; the pending [analyze] call then returns early with what it has. */
    fun requestStop() { if (searching) transport.send("stop") }

    suspend fun analyze(
        fen: String,
        depth: Int? = null,
        movetimeMs: Int? = null,
        nodes: Long? = null,
        multiPv: Int = 1,
        searchMoves: List<String> = emptyList(),
        /** Called after every completed search depth: live analysis for the UI. */
        onUpdate: ((Analysis) -> Unit)? = null,
    ): Analysis = withContext(Dispatchers.IO) {
        if (multiPv != currentMultiPv) {
            transport.send("setoption name MultiPV value $multiPv")
            currentMultiPv = multiPv
        }
        transport.send("position fen $fen")
        val go = buildString {
            append("go")
            depth?.let { append(" depth $it") }
            movetimeMs?.let { append(" movetime $it") }
            nodes?.let { append(" nodes $it") }
            if (depth == null && movetimeMs == null && nodes == null) append(" depth 12")
            // Battery guard: no search may run longer than this, whatever depth was asked for.
            if (movetimeMs == null) append(" movetime $MAX_SEARCH_MS")
            if (searchMoves.isNotEmpty()) append(" searchmoves ").append(searchMoves.joinToString(" "))
        }
        val lines = HashMap<Int, PvLine>()
        var best: String? = null
        val choices = if (searchMoves.isNotEmpty()) searchMoves.size else runCatching { com.chesscoachy.chess.Rules.legalMoves(fen).size }.getOrDefault(multiPv)
        val lastPv = minOf(multiPv, choices).coerceAtLeast(1)
        searching = true
        transport.send(go)
        var stopSent = false
        try {
            while (true) {
                if (!stopSent && !coroutineContext.isActiveSafe()) {
                    withContext(NonCancellable) { transport.send("stop") }
                    stopSent = true
                }
                val line = transport.readLine(250) ?: continue
                if (line.startsWith("bestmove")) {
                    best = line.split(" ").getOrNull(1)?.takeIf { it != "(none)" }
                    break
                }
                if (line.startsWith("info") && line.contains(" pv ") && !line.contains("bound")) {
                    parseInfo(line)?.let {
                        lines[it.multipv] = it
                        // Fewer legal moves than MultiPV (e.g. in check): the last line Stockfish can send.
                        if (onUpdate != null && it.multipv == lastPv) onUpdate(Analysis(fen, lines.values.sortedBy { l -> l.multipv }, null))
                    }
                }
            }
        } finally {
            searching = false
        }
        coroutineContext.ensureActive()
        Analysis(fen, lines.values.sortedBy { it.multipv }, best)
    }

    private fun kotlin.coroutines.CoroutineContext.isActiveSafe(): Boolean =
        this[kotlinx.coroutines.Job]?.isActive ?: true

    private fun waitFor(token: String, timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val line = transport.readLine(200) ?: continue
            if (line.startsWith(token)) return
        }
        error("Engine did not answer '$token' within ${timeoutMs}ms")
    }

    companion object {
        /** Battery guard on the phone; the offline bank builder lifts it. */
        @Volatile @JvmStatic var MAX_SEARCH_MS = 4000
        fun parseInfo(line: String): PvLine? {
            val t = line.split(" ")
            var depth = 0; var multipv = 1; var cp: Int? = null; var mate: Int? = null
            var i = 0
            var pv: List<String> = emptyList()
            while (i < t.size) {
                when (t[i]) {
                    "depth" -> depth = t.getOrNull(i + 1)?.toIntOrNull() ?: 0
                    "multipv" -> multipv = t.getOrNull(i + 1)?.toIntOrNull() ?: 1
                    "score" -> {
                        when (t.getOrNull(i + 1)) {
                            "cp" -> cp = t.getOrNull(i + 2)?.toIntOrNull()
                            "mate" -> mate = t.getOrNull(i + 2)?.toIntOrNull()
                        }
                    }
                    "pv" -> { pv = t.subList(i + 1, t.size); i = t.size }
                }
                i++
            }
            if (pv.isEmpty()) return null
            return PvLine(multipv, depth, cp, mate, pv)
        }
    }
}
