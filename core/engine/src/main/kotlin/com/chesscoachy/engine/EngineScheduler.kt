package com.chesscoachy.engine

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class EnginePriority { BACKGROUND, COACH, BOT_MOVE }

/**
 * Stockfish keeps global state, so there is exactly one engine per process. Every caller goes
 * through here: requests are serialised, and a higher-priority request interrupts a running
 * lower-priority search (which then returns its best-so-far result).
 */
class EngineScheduler(private val engineProvider: suspend () -> UciEngine) {
    private val mutex = Mutex()
    @Volatile private var running: EnginePriority? = null
    @Volatile private var engine: UciEngine? = null

    private val active = kotlinx.coroutines.flow.MutableStateFlow(true)

    /** App went to the background: stop the running search and hold new ones (saves battery). */
    fun pause() { active.value = false; engine?.requestStop() }
    fun resume() { active.value = true }

    suspend fun <T> run(priority: EnginePriority = EnginePriority.COACH, block: suspend (UciEngine) -> T): T {
        active.first { it }
        val current = running
        if (current != null && current < priority) engine?.requestStop()
        return mutex.withLock {
            val e = engine ?: engineProvider().also { engine = it }
            running = priority
            try { block(e) } finally { running = null }
        }
    }

    suspend fun analyze(fen: String, depth: Int? = null, movetimeMs: Int? = null, multiPv: Int = 1, priority: EnginePriority = EnginePriority.COACH) =
        run(priority) { it.analyze(fen, depth = depth, movetimeMs = movetimeMs, multiPv = multiPv) }
}
