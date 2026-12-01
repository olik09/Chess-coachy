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
            engine ?: UciEngine(ProcessTransport(File(System.getenv("STOCKFISH_BIN")!!))).also {
                it.handshake(threads = 2, hashMb = 32)
                engine = it
            }
        }
    }

    @Provides @Singleton
    fun threatProbe(s: EngineScheduler) = ThreatProbe(s)
}
