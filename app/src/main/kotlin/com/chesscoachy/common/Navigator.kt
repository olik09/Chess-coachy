package com.chesscoachy.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.ui.theme.Coach

/** Quality of a played move, shown as a coloured symbol in the move list. */
enum class MoveTag(val symbol: String, val color: Color, val label: String) {
    BEST("!", Coach.Good, "Best"),
    GOOD("", Color(0xFFB4BAC6), "Good"),
    INACCURACY("?!", Coach.Tense, "Inaccuracy"),
    MISTAKE("?", Coach.Loose, "Mistake"),
    BLUNDER("??", Coach.Bad, "Blunder"),
}

/** One step of a replayable line. Index 0 is the start position (no move). */
data class LinePos(
    val fen: String,
    val lastMove: Mv? = null,
    val san: String? = null,
    val label: String = "Start",
    val tag: MoveTag? = null,
    val mover: PColor? = null,
)

object Lines {
    fun build(startFen: String, moves: List<Mv>, tag: (Int) -> MoveTag? = { null }): List<LinePos> {
        val out = mutableListOf(LinePos(startFen))
        var fen = startFen
        var moveNo = Pos.fromFen(startFen).fullmove
        moves.forEachIndexed { i, mv ->
            val side = Rules.sideToMove(fen)
            val san = runCatching { Rules.san(fen, mv) }.getOrDefault(mv.uci)
            val next = Rules.play(fen, mv) ?: return out
            val label = if (side == PColor.WHITE) "$moveNo. $san" else "$moveNo… $san"
            if (side == PColor.BLACK) moveNo++
            out += LinePos(next, mv, san, label, tag(i), side)
            fen = next
        }
        return out
    }
}

/** ⏮ ◀ position ▶ ⏭ — step through any line (games, puzzle solutions, engine lines). */
@Composable
fun NavigatorBar(index: Int, positions: List<LinePos>, onIndex: (Int) -> Unit, modifier: Modifier = Modifier) {
    val last = positions.lastIndex
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalIconButton(onClick = { onIndex(0) }, enabled = index > 0) { Icon(Icons.Filled.FirstPage, "Start") }
        FilledTonalIconButton(onClick = { onIndex(index - 1) }, enabled = index > 0) { Icon(Icons.Filled.ChevronLeft, "Back") }
        val p = positions.getOrNull(index)
        Text(
            (p?.label ?: "") + (p?.tag?.symbol ?: ""),
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
            color = p?.tag?.color ?: MaterialTheme.colorScheme.onSurface,
        )
        FilledTonalIconButton(onClick = { onIndex(index + 1) }, enabled = index < last) { Icon(Icons.Filled.ChevronRight, "Forward") }
        FilledTonalIconButton(onClick = { onIndex(last) }, enabled = index < last) { Icon(Icons.Filled.LastPage, "End") }
    }
}

/** Tappable move list; mistakes are coloured so you can jump straight to them. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun MoveList(positions: List<LinePos>, index: Int, onIndex: (Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        positions.forEachIndexed { i, p ->
            if (i == 0) return@forEachIndexed
            val selected = i == index
            val tagColor = p.tag?.takeIf { it != MoveTag.GOOD }?.color
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = when {
                    selected -> MaterialTheme.colorScheme.primary
                    tagColor != null -> tagColor.copy(alpha = 0.22f)
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onIndex(i) },
            ) {
                Text(
                    p.label + (p.tag?.symbol ?: ""),
                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) Color(0xFF0E1014) else tagColor ?: MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
