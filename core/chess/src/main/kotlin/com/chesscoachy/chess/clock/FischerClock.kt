package com.chesscoachy.chess.clock

import com.chesscoachy.chess.PColor

/**
 * Fischer-increment chess clock. Time is derived from timestamps (never from tick counting),
 * so it cannot drift no matter how often the UI redraws.
 */
class FischerClock(
    val initialMs: Long = 5 * 60_000L,
    val incrementMs: Long = 3_000L,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val remaining = mutableMapOf(PColor.WHITE to initialMs, PColor.BLACK to initialMs)
    var running: PColor? = null
        private set
    private var turnStartedAt = 0L
    private var paused = false
    private var pausedElapsed = 0L

    /** Milliseconds each completed move took, in order (both colours interleaved). */
    val moveTimes = mutableListOf<Long>()
    /** Remaining time of the mover after each move (increment included). */
    val clockAfter = mutableListOf<Long>()

    fun start(side: PColor) {
        running = side
        turnStartedAt = now()
        paused = false
        pausedElapsed = 0
    }

    /** Time the side to move has used on the current move so far. */
    fun currentThinkMs(): Long = when {
        running == null -> 0
        paused -> pausedElapsed
        else -> now() - turnStartedAt
    }

    fun remaining(side: PColor): Long {
        val base = remaining.getValue(side)
        return if (side == running) (base - currentThinkMs()).coerceAtLeast(0) else base
    }

    fun flagged(): PColor? = running?.takeIf { remaining(it) <= 0 }

    /** The side to move completes its move: charge the time, add the increment, switch. */
    fun press(): Long {
        val side = running ?: return 0
        val spent = currentThinkMs()
        val left = (remaining.getValue(side) - spent).coerceAtLeast(0)
        remaining[side] = if (left > 0) left + incrementMs else 0
        moveTimes += spent
        clockAfter += remaining.getValue(side)
        start(side.opposite)
        return spent
    }

    fun pause() {
        if (running == null || paused) return
        pausedElapsed = now() - turnStartedAt
        paused = true
    }

    fun resume() {
        if (!paused) return
        turnStartedAt = now() - pausedElapsed
        paused = false
    }

    fun stop() {
        running?.let { remaining[it] = remaining(it) }
        running = null
    }

    companion object {
        fun format(ms: Long): String {
            val clamped = ms.coerceAtLeast(0)
            val totalSec = clamped / 1000
            val m = totalSec / 60
            val s = totalSec % 60
            return if (clamped < 20_000) String.format(java.util.Locale.US, "%d.%d", s, (clamped % 1000) / 100)
            else String.format(java.util.Locale.US, "%d:%02d", m, s)
        }
    }
}
