package com.chesscoachy.ui.board

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.chesscoachy.chess.Mv

@Immutable
data class Arrow(val from: Int, val to: Int, val color: Color, val label: String? = null, val dashed: Boolean = false)

enum class MarkStyle { FILL, RING, DOT, CORNER }

@Immutable
data class SquareMark(val square: Int, val color: Color, val style: MarkStyle = MarkStyle.FILL)

@Immutable
data class BoardOverlay(
    val arrows: List<Arrow> = emptyList(),
    val marks: List<SquareMark> = emptyList(),
    /** Heat per square in -1..1 (negative = opponent control, positive = yours). */
    val heat: Map<Int, Float> = emptyMap(),
    val labels: Map<Int, String> = emptyMap(),
) {
    operator fun plus(o: BoardOverlay) = BoardOverlay(arrows + o.arrows, marks + o.marks, heat + o.heat, labels + o.labels)

    companion object {
        val EMPTY = BoardOverlay()
        fun arrow(mv: Mv, color: Color, label: String? = null) = BoardOverlay(arrows = listOf(Arrow(mv.from, mv.to, color, label)))
    }
}

@Immutable
data class BoardTheme(val name: String, val light: Color, val dark: Color, val lastMove: Color, val selected: Color)

object BoardThemes {
    val Forest = BoardTheme("Forest", Color(0xFFE9EDCC), Color(0xFF6F8F5A), Color(0x66F6F669), Color(0x8844AAFF))
    val Ocean = BoardTheme("Ocean", Color(0xFFDEE3E6), Color(0xFF7896B0), Color(0x66F6F669), Color(0x8844AAFF))
    val Walnut = BoardTheme("Walnut", Color(0xFFF0D9B5), Color(0xFFB58863), Color(0x66CDD26A), Color(0x8844AAFF))
    val Night = BoardTheme("Night", Color(0xFF9EA7B3), Color(0xFF4A5568), Color(0x66F6F669), Color(0x8844AAFF))
    val all = listOf(Forest, Ocean, Walnut, Night)
}
