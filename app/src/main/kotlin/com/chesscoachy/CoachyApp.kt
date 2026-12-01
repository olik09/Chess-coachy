package com.chesscoachy

import android.app.Application
import com.chesscoachy.engine.EngineScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class CoachyApp : Application() {
    @Inject lateinit var scheduler: EngineScheduler

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Warm the engine up (copies the NNUE nets on first launch) so the first drill is instant.
        appScope.launch { runCatching { scheduler.run { it.isReady() } } }
    }
}
