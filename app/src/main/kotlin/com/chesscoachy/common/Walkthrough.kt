package com.chesscoachy.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Rules
import com.chesscoachy.coach.MoveExplainer
import com.chesscoachy.ui.theme.Coach

/**
 * "Why it works": the solution annotated move by move (MoveExplainer). The step that is on the
 * board right now is highlighted; tapping a step jumps the replay there.
 */
@Composable
fun WhyItWorks(startFen: String, solution: List<Mv>, current: Int?, progressive: Boolean = false, onStep: ((Int) -> Unit)? = null) {
    val solver = remember(startFen) { Rules.sideToMove(startFen) }
    val steps = remember(startFen, solution) { runCatching { MoveExplainer.explainLine(startFen, solution, solver) }.getOrDefault(emptyList()) }
    val summary = remember(startFen, solution) { runCatching { MoveExplainer.summary(startFen, solution, solver, verifiedWin = true) }.getOrDefault("") }
    if (steps.isEmpty()) return
    SectionCard {
        Text("🧠 Why it works — move by move", style = MaterialTheme.typography.titleMedium)
        val shown = if (progressive) (current ?: -1) + 1 else steps.size
        if (shown == 0) Text("Press ▶ to play the first move and see why it works.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        steps.take(shown).forEachIndexed { i, st ->
            val mine = st.mover == solver
            val now = i == current
            Text(
                (if (mine) "▶ " else "    ↳ ") + st.label + " — " + st.text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (now) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    now -> Coach.Golden
                    mine -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).let { m -> if (onStep != null) m.clickable { onStep(i) } else m },
            )
        }
        if (summary.isNotBlank() && shown >= steps.size) Text(summary, style = MaterialTheme.typography.titleSmall, color = Coach.Good, modifier = Modifier.padding(top = 8.dp))
        Text("Tap a move to see it on the board.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}
