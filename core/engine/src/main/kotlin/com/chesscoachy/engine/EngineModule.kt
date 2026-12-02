package com.chesscoachy.engine

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Singleton

/** Starts the in-process Stockfish once, after copying the NNUE nets out of the APK assets. */
class AndroidEngineFactory(private val context: Context) {
    private var engine: UciEngine? = null

    suspend fun get(): UciEngine = engine ?: withContext(Dispatchers.IO) {
        val dir = context.filesDir
        NETS.forEach { name ->
            val target = File(dir, name)
            if (!target.exists() || target.length() < 1_000_000) {
                val tmp = File(dir, "$name.tmp")
                context.assets.open(name).use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 16) } }
                tmp.renameTo(target)
            }
        }
        NativeStockfish.nativeStart(dir.absolutePath)
        val cores = Runtime.getRuntime().availableProcessors()
        UciEngine(NativeStockfish).also {
            // 2 threads max: phone big cores throttle and heat up fast; drills only need depth ~13.
            it.handshake(threads = (cores / 4).coerceIn(1, 2), hashMb = 32)
            engine = it
        }
    }

    companion object {
        val NETS = listOf("nn-1c0000000000.nnue", "nn-37f18f62d772.nnue")
    }
}

@Module
@InstallIn(SingletonComponent::class)
object EngineModule {
    @Provides @Singleton
    fun factory(@ApplicationContext context: Context) = AndroidEngineFactory(context)

    @Provides @Singleton
    fun scheduler(factory: AndroidEngineFactory) = EngineScheduler { factory.get() }

    @Provides @Singleton
    fun threatProbe(scheduler: EngineScheduler) = ThreatProbe(scheduler)
}
