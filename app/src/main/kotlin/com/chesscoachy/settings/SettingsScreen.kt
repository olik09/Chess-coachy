package com.chesscoachy.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.data.settings.CoachSettings
import com.chesscoachy.data.settings.LlmProviderType
import com.chesscoachy.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(private val repo: SettingsRepository, private val learn: com.chesscoachy.data.settings.LearnRepository) : ViewModel() {
    val learnState = learn.progress.stateIn(viewModelScope, SharingStarted.Eagerly, com.chesscoachy.data.settings.LearnProgress())
    fun unlockAll(b: Boolean) = viewModelScope.launch { learn.setUnlockAll(b) }
    val state = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, CoachSettings())
    fun rating(r: Int) = viewModelScope.launch { repo.setRating(r) }
    fun target(r: Int) = viewModelScope.launch { repo.setTarget(r) }
    fun scan(s: Int) = viewModelScope.launch { repo.setScanSeconds(s) }
    fun hints(b: Boolean) = viewModelScope.launch { repo.setHints(b) }
    fun llm(p: LlmProviderType, model: String) = viewModelScope.launch { repo.setLlm(p, model) }
    fun key(k: String?) = viewModelScope.launch { repo.setApiKey(k) }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val learn by vm.learnState.collectAsStateWithLifecycle()
    var keyText by remember { mutableStateOf("") }
    var model by remember(s.llmModel) { mutableStateOf(s.llmModel) }
    ScreenScaffold("Settings", onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard {
                Text("Training rating: ${s.rating}", style = MaterialTheme.typography.titleMedium)
                Text("Set it to your Chess.com blitz rating to start; it then updates from games and puzzles.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(value = s.rating.toFloat(), onValueChange = { vm.rating(it.toInt() / 10 * 10) }, valueRange = 600f..2400f)
                Text("Goal: ${s.targetRating}", style = MaterialTheme.typography.titleMedium)
                Slider(value = s.targetRating.toFloat(), onValueChange = { vm.target(it.toInt() / 50 * 50) }, valueRange = 1200f..2400f)
            }
            SectionCard {
                Text("3-Second Scan: show position for ${s.scanSeconds} s", style = MaterialTheme.typography.titleMedium)
                Slider(value = s.scanSeconds.toFloat(), onValueChange = { vm.scan(it.toInt()) }, valueRange = 2f..10f, steps = 7)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Coach alerts during games", style = MaterialTheme.typography.titleMedium)
                        Text("Thermometer, time-budget and turning-point warnings. Turn off for 'real tournament' conditions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = s.coachHintsInGames, onCheckedChange = vm::hints)
                }
            }
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Unlock the whole Learning Path", style = MaterialTheme.typography.titleMedium)
                        Text("Lessons normally unlock in order. Turn on only if you already master the early skills.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = learn.unlockAll, onCheckedChange = vm::unlockAll)
                }
            }
            SectionCard {
                Text("AI coach (optional)", style = MaterialTheme.typography.titleMedium)
                Text("Everything works offline. If you add a Gemini or OpenAI key, a 'Coach, explain' button rephrases the engine-verified facts in natural language. The key is encrypted with the Android Keystore.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LlmProviderType.entries.forEach { p -> FilterChip(selected = s.llmProvider == p, onClick = { vm.llm(p, model) }, label = { Text(p.name.lowercase().replaceFirstChar { it.uppercase() }) }) }
                }
                if (s.llmProvider != LlmProviderType.NONE) {
                    OutlinedTextField(model, { model = it }, label = { Text(if (s.llmProvider == LlmProviderType.GEMINI) "Model (default gemini-2.5-flash)" else "Model (default gpt-4o-mini)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(keyText, { keyText = it }, label = { Text(if (s.hasApiKey) "API key saved — enter to replace" else "API key") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.llm(s.llmProvider, model); if (keyText.isNotBlank()) vm.key(keyText); keyText = "" }) { Text("Save") }
                        if (s.hasApiKey) Button(onClick = { vm.key(null) }) { Text("Remove key") }
                    }
                }
            }
            SectionCard {
                Text("About", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Engine: Stockfish 17.1 (GPLv3), bundled offline. Puzzles: Lichess puzzle database (CC0). Pieces: cburnett set (GPLv2+). " +
                        "Rules: chesslib (Apache 2.0). Coachy is free software under the GPLv3.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
