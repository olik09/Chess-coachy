package com.chesscoachy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.chesscoachy.nav.CoachyNavHost
import com.chesscoachy.ui.theme.CoachyTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @javax.inject.Inject lateinit var scheduler: com.chesscoachy.engine.EngineScheduler

    override fun onStart() { super.onStart(); scheduler.resume() }
    override fun onStop() { scheduler.pause(); super.onStop() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CoachyTheme { CoachyNavHost() } }
    }
}
