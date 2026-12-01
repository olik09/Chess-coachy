package com.chesscoachy.tournament

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.chesscoachy.common.Pill
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.data.repo.TrainingRepository
import com.chesscoachy.data.settings.SettingsRepository
import com.chesscoachy.engine.HumanBot
import com.chesscoachy.engine.Personality
import com.chesscoachy.ui.theme.Coach
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

@HiltViewModel
class LobbyViewModel @Inject constructor(
    val arenaManager: ArenaManager,
    private val settings: SettingsRepository,
    repo: TrainingRepository,
) : ViewModel() {
    val games = repo.recentGames().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val settingsState = settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun newArena() = viewModelScope.launch { arenaManager.create(settings.current().rating) }
}

private fun Personality.color() = when (this) {
    Personality.AGGRESSIVE -> Coach.Threat
    Personality.POSITIONAL -> Coach.Calm
    Personality.GAMBITEER -> Coach.Tense
}

@Composable
fun LobbyScreen(onBack: () -> Unit, onPlay: (String, String, Int) -> Unit, onAudit: (Long) -> Unit, vm: LobbyViewModel = hiltViewModel()) {
    val arena by vm.arenaManager.arena.collectAsStateWithLifecycle()
    val games by vm.games.collectAsStateWithLifecycle()
    val st by vm.settingsState.collectAsStateWithLifecycle()
    var color by remember { mutableStateOf("random") }
    ScreenScaffold("5+3 Tournament", onBack, subtitle = "Your rating ${st?.rating ?: ""} · coach alerts ${if (st?.coachHintsInGames != false) "ON" else "OFF"}") { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text("Arena: 5 rounds of 5+3", style = MaterialTheme.typography.titleMedium)
                    val a = arena
                    if (a == null) {
                        Text("Bots from just below to just above your rating, alternating colours — like a real weekend open.", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = vm::newArena, modifier = Modifier.padding(top = 8.dp)) { Text("Start arena") }
                    } else {
                        a.rounds.forEachIndexed { i, r ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                Text("R${i + 1}  ${r.bot.label} · you ${r.color}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                when {
                                    r.score != null -> {
                                        Pill(when (r.score) { 1.0 -> "WIN"; 0.5 -> "DRAW"; else -> "LOSS" }, if (r.score >= 1.0) Coach.Good else if (r.score > 0) Coach.Tense else Coach.Bad)
                                        r.gameId?.let { id -> TextButton(onClick = { onAudit(id) }) { Text("Audit") } }
                                    }
                                    i == a.nextIndex -> Button(onClick = { onPlay(r.bot.id, r.color, i) }) { Text("Play") }
                                }
                            }
                        }
                        Text("Score ${a.points}/${a.played}${a.performance()?.let { " · performance $it" } ?: ""}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                        if (a.finished) OutlinedButton(onClick = { vm.arenaManager.clear() }) { Text("Close arena") }
                    }
                }
            }
            item {
                Text("Single game", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("white", "random", "black").forEach { c -> FilterChip(selected = color == c, onClick = { color = c }, label = { Text(c.replaceFirstChar { it.uppercase() }) }) }
                }
            }
            items(HumanBot.ROSTER) { bot ->
                SectionCard(onClick = { onPlay(bot.id, color, -1) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(bot.label, style = MaterialTheme.typography.titleMedium)
                            Text(bot.personality.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill(bot.personality.title, bot.personality.color())
                    }
                }
            }
            if (games.isNotEmpty()) {
                item { Text("Recent games", style = MaterialTheme.typography.titleLarge) }
                items(games.take(15)) { g ->
                    SectionCard(onClick = { onAudit(g.id) }) {
                        Text("${g.result} vs ${g.botName} (${g.botElo}) · you ${g.userColor}", style = MaterialTheme.typography.titleSmall)
                        Text("${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(g.playedAt))} · ${g.endedBy}${g.accuracy?.let { " · accuracy ${it.toInt()}%" } ?: " · tap to audit"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
