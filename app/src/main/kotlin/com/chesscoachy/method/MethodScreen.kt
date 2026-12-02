package com.chesscoachy.method

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chesscoachy.chess.analysis.Temperature
import com.chesscoachy.coach.RadarKey
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.common.SectionCard
import com.chesscoachy.common.TemperatureChip

private val habits = mapOf(
    RadarKey.REPLY to listOf(
        "Look at the piece that just moved: what does it attack now?",
        "Look BEHIND it: which line did it open (discovered attacks)?",
        "Ask the magic question: \"What is their threat — what do they want to play NEXT if I ignore it?\"",
    ),
    RadarKey.ALARMS to listOf(
        "LPDO — Loose Pieces Drop Off. Find every undefended piece, yours and theirs.",
        "Kings: does each king have luft? How many attackers vs defenders?",
        "Pins and overloaded defenders: a piece doing two jobs does neither.",
    ),
    RadarKey.DIRECT to listOf(
        "Checks, Captures, Threats — for you first, then for them.",
        "Examine the forcing move even when it looks crazy. Especially then.",
        "A loose piece + a check = a fork waiting to happen.",
    ),
    RadarKey.ACTIVATE to listOf(
        "Nothing forcing? Then it's a planning move: don't waste time calculating.",
        "Improve your WORST piece first. Knights want golden squares (green).",
        "Play the pawn break your structure asks for (yellow arrows).",
    ),
    RadarKey.RECHECK to listOf(
        "Before you let go: picture the board after your move.",
        "List THEIR checks and captures in that picture. 2 seconds.",
        "If one of them wins material, choose another candidate.",
    ),
)

@Composable
fun MethodScreen(onBack: () -> Unit) {
    ScreenScaffold("The Method", onBack, subtitle = "RADAR + Thermometer") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionCard(color = MaterialTheme.colorScheme.primaryContainer) {
                Text("Why you're stuck below 1400", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Club players start every move with \"what can I do?\" and spend the same time on every move. " +
                        "2000-rated players start with \"what changed and what do THEY want?\", run a fixed scan, and spend time only where the position is hot. " +
                        "That is a trainable algorithm, not talent. This app drills it until it runs in 3 seconds.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text("RADAR — five sweeps, always in this order", style = MaterialTheme.typography.titleLarge)
            RadarKey.entries.forEach { key ->
                val c = Color(key.color)
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
                            Text(key.letter, fontWeight = FontWeight.Black, color = Color(0xFF0E1014), style = MaterialTheme.typography.titleLarge)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(key.title, style = MaterialTheme.typography.titleMedium, color = c)
                            Text(key.question, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.size(6.dp))
                    habits.getValue(key).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                }
            }
            Text("The Thermometer — how long may I think?", style = MaterialTheme.typography.titleLarge)
            SectionCard {
                Temperature.entries.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        TemperatureChip(t)
                        Spacer(Modifier.width(10.dp))
                        Text(t.budgetHint, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        when (t) {
                            Temperature.CALM -> "No pieces in contact, no threats, no checks that do anything. Play the plan move FAST and bank the increment."
                            Temperature.TENSE -> "Pieces touch, pins exist, there are checks or captures available. Full RADAR, compare 2 candidates."
                            Temperature.CRITICAL -> "Something hangs, a king is under fire, a big tactic exists, or only ONE move holds. This is where games are decided: spend the time you banked."
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text("The 5+3 time plan", style = MaterialTheme.typography.titleLarge)
            SectionCard {
                listOf(
                    "You get 300 s + 3 s per move. A 40-move game ≈ 420 s ≈ 10 s per move on average.",
                    "Moves 1–10: known structure, Gear 1. Target: under 30 s total.",
                    "Moves 11–30: Calm moves 3 s, Tense moves 8 s. Save 2–3 Critical moves of 20–30 s.",
                    "Recaptures and only-moves: under 3 s. Every time. Spending 25 s on a recapture is the #1 blitz leak.",
                    "Keep ≥ 60 s at move 30. Under 20 s: Gear 1 only — safe moves, no new adventures, live on the increment.",
                    "When the Thermometer jumps (eval swing, sudden threat), STOP and use your increment: that's a turning point.",
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp)) }
            }
            Text("How each module trains the system", style = MaterialTheme.typography.titleLarge)
            SectionCard {
                listOf(
                    "3-Second Scan → R + A + D on arrival, from memory, in seconds.",
                    "Thought Funnel → Reply (threat), Direct (candidates) and Recheck (refute your own move).",
                    "Structure Lab → Activate: plans, golden squares and pawn breaks without memorising lines.",
                    "Trap drills → punish common opening mistakes in under 5 s.",
                    "Woodpecker → Direct-step reflexes: the same 50 patterns, faster each cycle.",
                    "Tournament + Thought Audit → the Thermometer under real clock pressure.",
                    "Blindspot Review → your personal leaks, scheduled by spaced repetition.",
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp)) }
            }
            SectionCard(color = MaterialTheme.colorScheme.secondaryContainer) {
                Text("Make it yours", style = MaterialTheme.typography.titleMedium)
                Text(
                    "RADAR is scaffolding. At first you'll say each letter in your head. After a few hundred reps the sweep becomes a single glance, " +
                        "and the Thermometer moves your clock to the moves that matter. The Review module watches which letter you skip most and prescribes accordingly.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
