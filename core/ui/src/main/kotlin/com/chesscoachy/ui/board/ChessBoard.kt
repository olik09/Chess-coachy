package com.chesscoachy.ui.board

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Piece
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq
import com.chesscoachy.ui.R
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun rememberPiecePainters(): Map<Piece, Painter> {
    val map = HashMap<Piece, Painter>()
    map[Piece(PColor.WHITE, PKind.KING)] = painterResource(R.drawable.piece_wk)
    map[Piece(PColor.WHITE, PKind.QUEEN)] = painterResource(R.drawable.piece_wq)
    map[Piece(PColor.WHITE, PKind.ROOK)] = painterResource(R.drawable.piece_wr)
    map[Piece(PColor.WHITE, PKind.BISHOP)] = painterResource(R.drawable.piece_wb)
    map[Piece(PColor.WHITE, PKind.KNIGHT)] = painterResource(R.drawable.piece_wn)
    map[Piece(PColor.WHITE, PKind.PAWN)] = painterResource(R.drawable.piece_wp)
    map[Piece(PColor.BLACK, PKind.KING)] = painterResource(R.drawable.piece_bk)
    map[Piece(PColor.BLACK, PKind.QUEEN)] = painterResource(R.drawable.piece_bq)
    map[Piece(PColor.BLACK, PKind.ROOK)] = painterResource(R.drawable.piece_br)
    map[Piece(PColor.BLACK, PKind.BISHOP)] = painterResource(R.drawable.piece_bb)
    map[Piece(PColor.BLACK, PKind.KNIGHT)] = painterResource(R.drawable.piece_bn)
    map[Piece(PColor.BLACK, PKind.PAWN)] = painterResource(R.drawable.piece_bp)
    return map
}

/**
 * Interactive board: tap-tap or drag to move, legal-move dots, promotion picker,
 * multi-colour arrows, square marks, heatmap and labels. In "tap mode" ([onSquareTap] != null)
 * every tap is reported as a square instead of moving pieces (used by quizzes).
 */
@Composable
fun ChessBoard(
    fen: String,
    modifier: Modifier = Modifier,
    orientation: PColor = PColor.WHITE,
    interactive: Boolean = true,
    movableColor: PColor? = null,
    lastMove: Mv? = null,
    overlay: BoardOverlay = BoardOverlay.EMPTY,
    piecesAlpha: Float = 1f,
    hidePieces: Boolean = false,
    theme: BoardTheme = BoardThemes.Classic,
    showCoordinates: Boolean = true,
    /** Shows a "Checkmate" / "Stalemate" banner when the game is over in [fen]. */
    showResult: Boolean = true,
    onSquareTap: ((Int) -> Unit)? = null,
    /** ✓ / ✗ move-feedback badge on a square. */
    badge: MoveBadge? = null,
    /** Slide the last-moved piece into place when the position changes. */
    animate: Boolean = true,
    onMove: (Mv) -> Unit = {},
) {
    val pos = remember(fen) { Pos.fromFen(fen) }
    val legal = remember(fen) { runCatching { Rules.legalMoves(fen) }.getOrDefault(emptyList()) }
    val inCheck = remember(fen) { runCatching { Rules.isCheck(fen) }.getOrDefault(false) }
    val painters = rememberPiecePainters()
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val canMove = movableColor ?: pos.sideToMove

    var selected by remember(fen) { mutableStateOf<Int?>(null) }
    var dragFrom by remember(fen) { mutableStateOf<Int?>(null) }
    var dragPos by remember(fen) { mutableStateOf(Offset.Zero) }
    var promotion by remember(fen) { mutableStateOf<Pair<Int, Int>?>(null) }
    val currentOnMove by rememberUpdatedState(onMove)
    val slide = remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(fen) {
        val lm = lastMove
        if (animate && lm != null && pos[lm.to] != null && dragFrom == null) {
            slide.snapTo(0f)
            slide.animateTo(1f, androidx.compose.animation.core.tween(180))
        } else slide.snapTo(1f)
    }
    val currentOnTap by rememberUpdatedState(onSquareTap)

    fun submit(from: Int, to: Int): Boolean {
        val options = legal.filter { it.from == from && it.to == to }
        if (options.isEmpty()) return false
        if (options.any { it.promo != null }) {
            promotion = from to to
        } else {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            currentOnMove(options.first())
        }
        selected = null
        return true
    }

    fun ownPiece(sq: Int) = pos[sq]?.color == canMove

    BoxWithConstraints(modifier.aspectRatio(1f)) {
        val sizePx = constraints.maxWidth.toFloat()
        val sq = sizePx / 8f

        fun squareAt(o: Offset): Int? {
            val fx = (o.x / sq).toInt()
            val fy = (o.y / sq).toInt()
            if (fx !in 0..7 || fy !in 0..7) return null
            return if (orientation == PColor.WHITE) Sq.of(fx, 7 - fy) else Sq.of(7 - fx, fy)
        }

        fun topLeft(s: Int): Offset {
            val f = Sq.file(s); val r = Sq.rank(s)
            return if (orientation == PColor.WHITE) Offset(f * sq, (7 - r) * sq) else Offset((7 - f) * sq, r * sq)
        }

        fun center(s: Int) = topLeft(s) + Offset(sq / 2, sq / 2)

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(fen, interactive, onSquareTap != null, orientation) {
                    detectTapGestures { o ->
                        val s = squareAt(o) ?: return@detectTapGestures
                        val tap = currentOnTap
                        if (tap != null) { tap(s); return@detectTapGestures }
                        if (!interactive) return@detectTapGestures
                        val sel = selected
                        when {
                            sel != null && sel != s && submit(sel, s) -> Unit
                            ownPiece(s) -> selected = if (sel == s) null else s
                            else -> selected = null
                        }
                    }
                }
                .pointerInput(fen, interactive, onSquareTap != null, orientation) {
                    if (!interactive || onSquareTap != null) return@pointerInput
                    detectDragGestures(
                        onDragStart = { o ->
                            val s = squareAt(o)
                            if (s != null && ownPiece(s)) { dragFrom = s; selected = s; dragPos = o }
                        },
                        onDrag = { change, amount -> if (dragFrom != null) { dragPos += amount; change.consume() } },
                        onDragEnd = {
                            val from = dragFrom
                            val to = squareAt(dragPos)
                            dragFrom = null
                            if (from != null && to != null && to != from) submit(from, to)
                        },
                        onDragCancel = { dragFrom = null },
                    )
                },
        ) {
            val sqSize = Size(sq, sq)
            // Squares
            for (s in 0..63) {
                val light = Sq.isLight(s)
                drawRect(if (light) theme.light else theme.dark, topLeft(s), sqSize)
            }
            // Heat
            overlay.heat.forEach { (s, v) ->
                val c = if (v >= 0) Color(0xFF3DDC84) else Color(0xFFFF5A5F)
                drawRect(c.copy(alpha = (kotlin.math.abs(v) * 0.55f).coerceIn(0f, 0.55f)), topLeft(s), sqSize)
            }
            lastMove?.let { m ->
                drawRect(theme.lastMove, topLeft(m.from), sqSize)
                drawRect(theme.lastMove, topLeft(m.to), sqSize)
            }
            overlay.marks.filter { it.style == MarkStyle.FILL }.forEach { drawRect(it.color.copy(alpha = 0.45f), topLeft(it.square), sqSize) }
            selected?.let { drawRect(theme.selected, topLeft(it), sqSize) }
            if (inCheck && !hidePieces) {
                val k = pos.king(pos.sideToMove)
                drawCircle(Color(0xCCFF3B30), radius = sq * 0.48f, center = center(k))
            }
            // Coordinates
            if (showCoordinates) {
                for (i in 0..7) {
                    val fileSq = if (orientation == PColor.WHITE) Sq.of(i, 0) else Sq.of(7 - i, 7)
                    val rankSq = if (orientation == PColor.WHITE) Sq.of(0, 7 - i) else Sq.of(7, i)
                    val fc = if (Sq.isLight(fileSq)) theme.dark else theme.light
                    val rc = if (Sq.isLight(rankSq)) theme.dark else theme.light
                    val style = TextStyle(fontSize = (sq * 0.16f / density).sp, fontWeight = FontWeight.Bold)
                    drawText(measurer, Sq.fileName(Sq.file(fileSq)), topLeft(fileSq) + Offset(sq * 0.80f, sq * 0.74f), style.copy(color = fc))
                    drawText(measurer, "${Sq.rank(rankSq) + 1}", topLeft(rankSq) + Offset(sq * 0.05f, sq * 0.02f), style.copy(color = rc))
                }
            }
            // Pieces
            if (!hidePieces) {
                val sliding = lastMove?.takeIf { slide.value < 1f }
                for (s in 0..63) {
                    val p = pos[s] ?: continue
                    if (s == dragFrom || s == sliding?.to) continue
                    val painter = painters[p] ?: continue
                    val tl = topLeft(s)
                    translate(tl.x, tl.y) { with(painter) { draw(sqSize, alpha = piecesAlpha) } }
                }
                if (sliding != null) pos[sliding.to]?.let { p ->
                    painters[p]?.let { painter ->
                        val a = topLeft(sliding.from); val b = topLeft(sliding.to); val v = slide.value
                        translate(a.x + (b.x - a.x) * v, a.y + (b.y - a.y) * v) { with(painter) { draw(sqSize, alpha = piecesAlpha) } }
                    }
                }
            }
            // Move feedback badge (✓ / ✗) in the destination square's top-right corner
            if (badge != null && slide.value >= 1f) {
                val tl = topLeft(badge.square)
                val c = Offset(tl.x + sq * 0.82f, tl.y + sq * 0.18f)
                val r = sq * 0.17f
                drawCircle(Color.White, r * 1.12f, c)
                drawCircle(if (badge.good) Color(0xFF81B64C) else Color(0xFFFA412D), r, c)
                val w = sq * 0.045f
                if (badge.good) {
                    drawLine(Color.White, Offset(c.x - r * 0.45f, c.y + r * 0.02f), Offset(c.x - r * 0.1f, c.y + r * 0.38f), w, StrokeCap.Round)
                    drawLine(Color.White, Offset(c.x - r * 0.1f, c.y + r * 0.38f), Offset(c.x + r * 0.5f, c.y - r * 0.35f), w, StrokeCap.Round)
                } else {
                    drawLine(Color.White, Offset(c.x - r * 0.4f, c.y - r * 0.4f), Offset(c.x + r * 0.4f, c.y + r * 0.4f), w, StrokeCap.Round)
                    drawLine(Color.White, Offset(c.x + r * 0.4f, c.y - r * 0.4f), Offset(c.x - r * 0.4f, c.y + r * 0.4f), w, StrokeCap.Round)
                }
            }
            // Legal dots
            val sel = selected
            if (sel != null && interactive && onSquareTap == null) {
                legal.filter { it.from == sel }.map { it.to }.distinct().forEach { t ->
                    if (pos[t] != null) drawCircle(Color(0x55000000), sq * 0.46f, center(t), style = Stroke(sq * 0.08f))
                    else drawCircle(Color(0x55000000), sq * 0.15f, center(t))
                }
            }
            // Marks: rings, dots, corners
            overlay.marks.forEach { m ->
                when (m.style) {
                    MarkStyle.RING -> drawCircle(m.color, sq * 0.44f, center(m.square), style = Stroke(sq * 0.08f))
                    MarkStyle.DOT -> drawCircle(m.color, sq * 0.13f, center(m.square))
                    MarkStyle.CORNER -> {
                        val tl = topLeft(m.square)
                        drawRoundRect(m.color, tl + Offset(sq * 0.04f, sq * 0.04f), Size(sq * 0.92f, sq * 0.92f), CornerRadius(sq * 0.12f), style = Stroke(sq * 0.06f))
                    }
                    MarkStyle.FILL -> Unit
                }
            }
            // Arrows
            overlay.arrows.forEach { a -> drawArrow(center(a.from), center(a.to), a.color, sq, a.dashed) }
            // Labels
            overlay.labels.forEach { (s, text) ->
                val style = TextStyle(fontSize = (sq * 0.22f / density).sp, fontWeight = FontWeight.Black, color = Color.White)
                val tl = topLeft(s)
                drawRoundRect(Color(0xCC111111), tl + Offset(sq * 0.52f, sq * 0.02f), Size(sq * 0.46f, sq * 0.32f), CornerRadius(sq * 0.08f))
                drawText(measurer, text, tl + Offset(sq * 0.58f, sq * 0.02f), style)
            }
            // Dragged piece on top
            val df = dragFrom
            if (df != null) {
                pos[df]?.let { p ->
                    painters[p]?.let { painter ->
                        translate(dragPos.x - sq * 0.6f, dragPos.y - sq * 0.9f) { with(painter) { draw(Size(sq * 1.2f, sq * 1.2f)) } }
                    }
                }
            }
        }

        val result = remember(fen) { if (showResult && !hidePieces) Rules.gameOver(fen) else null }
        if (result != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(14.dp), color = Color(0xE6111111)) {
                    Text(
                        result, color = if (result.startsWith("Checkmate")) Color(0xFFFF6B6B) else Color.White,
                        fontWeight = FontWeight.Black, fontSize = 22.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
        }

        promotion?.let { (from, to) ->
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(PKind.QUEEN, PKind.ROOK, PKind.BISHOP, PKind.KNIGHT).forEach { k ->
                            val painter = painters.getValue(Piece(canMove, k))
                            Canvas(
                                Modifier.size(64.dp).clickable {
                                    promotion = null
                                    currentOnMove(Mv(from, to, k))
                                },
                            ) { with(painter) { draw(size) } }
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawArrow(start: Offset, end: Offset, color: Color, sq: Float, dashed: Boolean) {
    val angle = atan2(end.y - start.y, end.x - start.x)
    val head = sq * 0.38f
    val width = sq * 0.16f
    val shaftEnd = Offset(end.x - cos(angle) * head * 0.8f, end.y - sin(angle) * head * 0.8f)
    val s = Offset(start.x + cos(angle) * sq * 0.18f, start.y + sin(angle) * sq * 0.18f)
    val c = color.copy(alpha = 0.85f)
    drawLine(
        c, s, shaftEnd, strokeWidth = width, cap = StrokeCap.Round,
        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(sq * 0.2f, sq * 0.15f)) else null,
    )
    val path = Path().apply {
        moveTo(end.x, end.y)
        lineTo(end.x - cos(angle - 0.5f) * head, end.y - sin(angle - 0.5f) * head)
        lineTo(end.x - cos(angle + 0.5f) * head, end.y - sin(angle + 0.5f) * head)
        close()
    }
    drawPath(path, c)
}

/** Small static board for lists and previews. */
@Composable
fun MiniBoard(fen: String, modifier: Modifier = Modifier, orientation: PColor = PColor.WHITE, overlay: BoardOverlay = BoardOverlay.EMPTY) {
    ChessBoard(fen, modifier.fillMaxWidth(), orientation = orientation, interactive = false, overlay = overlay, showCoordinates = false)
}
