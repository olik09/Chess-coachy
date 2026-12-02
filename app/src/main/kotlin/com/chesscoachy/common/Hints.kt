package com.chesscoachy.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.MarkStyle
import com.chesscoachy.ui.board.SquareMark
import com.chesscoachy.ui.theme.Coach

/** A single rung of the hint ladder. Later hints give away more. */
data class Hint(val text: String, val overlay: BoardOverlay = BoardOverlay.EMPTY)

/** Merges the overlays of all revealed hints. */
fun List<Hint>.overlayUpTo(revealed: Int): BoardOverlay =
    take(revealed).fold(BoardOverlay.EMPTY) { acc, h -> acc + h.overlay }

/** "How to find it" tip (always visible) + progressive hints. */
@Composable
fun HintLadder(
    hints: List<Hint>,
    revealed: Int,
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
    tip: String? = null,
    enabled: Boolean = true,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (tip != null) {
            Surface(shape = RoundedCornerShape(12.dp), color = Coach.Forcing.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text("📘 How to find it", style = MaterialTheme.typography.labelLarge, color = Coach.Forcing, fontWeight = FontWeight.Bold)
                    Text(tip, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        hints.take(revealed).forEachIndexed { i, h ->
            Surface(shape = RoundedCornerShape(12.dp), color = Coach.Tense.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                Text("💡 Hint ${i + 1}: ${h.text}", Modifier.padding(10.dp), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFFE6A8))
            }
        }
        if (enabled && revealed < hints.size) {
            Row {
                OutlinedButton(onClick = onReveal) {
                    Text(if (revealed == 0) "💡 Need a hint? (${hints.size} ${if (hints.size == 1) "level" else "levels"})" else "💡 Next hint (${revealed + 1}/${hints.size})")
                }
            }
        }
    }
}

/** Builds a 3-step coaching hint ladder for "find the move" positions. */
object PuzzleHints {
    private val themeTips = mapOf(
        "fork" to "Look for a square where ONE of your pieces attacks TWO targets at once (king, queen, rook or a loose piece).",
        "pin" to "A piece in front of a more valuable one (or the king) cannot move safely. Attack the pinned piece or pile up on it.",
        "skewer" to "Attack a valuable piece that has a less valuable one behind it on the same line: when it moves, take the one behind.",
        "discoveredAttack" to "Move one piece out of the way to uncover an attack by the piece behind it. Even better if the moving piece also threatens something.",
        "doubleCheck" to "A double check can only be answered by moving the king. Find a move that checks with two pieces at once.",
        "deflection" to "One of their pieces is doing an important job (defending a square or piece). Force it away.",
        "attraction" to "Lure their king or queen onto a bad square with a sacrifice, then strike.",
        "hangingPiece" to "Something is simply unprotected. Check every enemy piece: who defends it?",
        "trappedPiece" to "One of their pieces has no safe squares left. Attack it.",
        "backRankMate" to "Their king is stuck behind its own pawns. A rook or queen on the back rank may be mate.",
        "smotheredMate" to "The king is surrounded by its own pieces: a knight check can be mate.",
        "mateIn1" to "Look at every check. Mate = check + no escape square + no block + no capture.",
        "mateIn2" to "Forcing first: a check or a sacrifice that leaves the king with only one reply, then mate.",
        "defensiveMove" to "R · Reply first! They have a strong threat. Find the move that stops it (and maybe creates your own).",
        "quietMove" to "No check or capture works. Find a quiet move that creates a threat they can't meet.",
        "promotion" to "A pawn is close to queening. Push it, or clear the path for it.",
        "advancedPawn" to "Your advanced pawn is a monster. How can it reach the last rank?",
        "intermezzo" to "Before recapturing, is there an even stronger in-between move (a check or threat)?",
        "zugzwang" to "Any move they make worsens their position. Find the waiting move.",
    )

    fun forMove(fen: String, mv: Mv, themes: List<String> = emptyList()): List<Hint> {
        val report = runCatching { BoardAnalyzer.analyze(fen) }.getOrNull()
        val after = Rules.play(fen, mv)
        val isMate = after != null && Rules.isCheckmate(after)
        val isCheck = Rules.givesCheck(fen, mv)
        val isCapture = Rules.isCapture(fen, mv)
        val piece = com.chesscoachy.chess.Pos.fromFen(fen)[mv.from]
        val themeTip = themes.firstNotNullOfOrNull { themeTips[it] }
        val first = when {
            isMate -> "There is a MATE. D · Direct: go through every check (you have ${report?.checks?.size ?: "some"}) and ask which one leaves the king no way out."
            isCheck -> "D · Start with CHECKS. You have ${report?.checks?.size ?: "a few"} check(s); one of them is the key. ${themeTip ?: ""}".trim()
            isCapture -> "D · Look at CAPTURES. Which enemy piece is undefended, or attacked more times than it's defended? ${themeTip ?: ""}".trim()
            themeTip != null -> themeTip
            else -> "No check or capture: look for the move that creates the biggest THREAT (a double attack, or a threat they can't parry)."
        }
        val pieceName = piece?.kind?.label ?: "piece"
        val second = Hint(
            "Your $pieceName on ${com.chesscoachy.chess.Sq.name(mv.from)} is the hero. Where can it go that hurts them most?",
            BoardOverlay(marks = listOf(SquareMark(mv.from, Coach.Golden, MarkStyle.RING))),
        )
        val third = Hint(
            "Play ${runCatching { Rules.san(fen, mv) }.getOrDefault(mv.uci)}" + if (piece?.kind == PKind.KING) "." else ". After you play it, ask WHY it works.",
            BoardOverlay(arrows = listOf(Arrow(mv.from, mv.to, Coach.Golden))),
        )
        return listOf(Hint(first), second, third)
    }
}
