package com.chesscoachy

import com.chesscoachy.engine.EngineModule
import com.chesscoachy.engine.EngineScheduler
import com.chesscoachy.engine.ProcessTransport
import com.chesscoachy.engine.ThreatProbe
import com.chesscoachy.engine.UciEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import javax.inject.Singleton

/** Replaces the JNI engine with a host Stockfish process (STOCKFISH_BIN) for JVM tests. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [EngineModule::class])
object TestEngineModule {
    @Provides @Singleton
    fun scheduler(): EngineScheduler {
        var engine: UciEngine? = null
        return EngineScheduler {
            engine ?: UciEngine(CountingTransport(ProcessTransport(File(System.getenv("STOCKFISH_BIN")!!)))).also {
                it.handshake(threads = System.getenv("ENGINE_THREADS")?.toInt() ?: 2, hashMb = 128)
                engine = it
            }
        }
    }

    @Provides @Singleton
    fun threatProbe(s: EngineScheduler) = ThreatProbe(s)
}

/** Counts searches and engine-busy time (go → bestmove) so tests can measure engine cost. */
class CountingTransport(private val inner: com.chesscoachy.engine.EngineTransport) : com.chesscoachy.engine.EngineTransport by inner {
    override fun send(cmd: String) { if (cmd.startsWith("go")) { searches++; started = System.nanoTime() }; inner.send(cmd) }
    override fun readLine(timeoutMs: Int): String? = inner.readLine(timeoutMs).also {
        if (it != null && it.startsWith("bestmove")) busyNs += System.nanoTime() - started
    }
    companion object { @Volatile var searches = 0; @Volatile var busyNs = 0L; private var started = 0L }
}
