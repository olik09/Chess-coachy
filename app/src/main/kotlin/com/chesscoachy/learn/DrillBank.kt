package com.chesscoachy.learn

import androidx.compose.ui.graphics.Color
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.common.Hint
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.MarkStyle
import com.chesscoachy.ui.board.SquareMark
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The verified drill bank (assets/content/drill_bank.json).
 *
 * Every question whose answer depends on Stockfish's judgement is generated OFFLINE by the real
 * [DrillGenerator] at depth 20 (DrillBankBuilder test), then re-checked by an independent program
 * (tools/audit_drills.py --strict: python-chess + Stockfish at depth 22+). Only questions that both
 * agree on are shipped. On the phone those kinds are served from here: no live engine judgement,
 * so a drill can never disagree with a deep Stockfish search — and drills cost no battery.
 */
object DrillBank {
    val KINDS = setOf(
        DrillKind.HANGING, DrillKind.THREAT, DrillKind.BLUNDER_CHECK, DrillKind.WINNING_CAPTURE,
        DrillKind.WORST_PIECE, DrillKind.PAWN_BREAK, DrillKind.TEMPERATURE,
    )

    val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    @Serializable data class ArrowDto(val from: Int, val to: Int, val color: Long, val dashed: Boolean = false)
    @Serializable data class MarkDto(val square: Int, val color: Long, val style: String)
    @Serializable data class OverlayDto(
        val arrows: List<ArrowDto> = emptyList(), val marks: List<MarkDto> = emptyList(),
        val labels: Map<Int, String> = emptyMap(),
    )
    @Serializable data class HintDto(val text: String, val overlay: OverlayDto = OverlayDto())

    @Serializable
    data class Entry(
        val kind: String, val type: String, val fen: String, val orientation: String, val lastMove: String? = null,
        val prompt: String, val tip: String, val hints: List<HintDto>, val explanation: String,
        val explainOverlay: OverlayDto, val blindspot: String, val preOverlay: OverlayDto = OverlayDto(),
        val squares: List<Int> = emptyList(), val options: List<String> = emptyList(), val correct: Int = -1,
        val moves: List<String> = emptyList(), val needAll: Boolean = true,
    )

    private fun Color.packed(): Long = value.toLong()
    private fun unpack(v: Long) = Color(v.toULong())

    fun BoardOverlay.dto() = OverlayDto(
        arrows.map { ArrowDto(it.from, it.to, it.color.packed(), it.dashed) },
        marks.map { MarkDto(it.square, it.color.packed(), it.style.name) },
        labels,
    )
    fun OverlayDto.overlay() = BoardOverlay(
        arrows = arrows.map { Arrow(it.from, it.to, unpack(it.color), dashed = it.dashed) },
        marks = marks.map { SquareMark(it.square, unpack(it.color), MarkStyle.valueOf(it.style)) },
        labels = labels,
    )

    fun toEntry(kind: DrillKind, q: DrillQ) = Entry(
        kind.name, q.type.name, q.fen, q.orientation.name, q.lastMove?.uci, q.prompt, q.tip,
        q.hints.map { HintDto(it.text, it.overlay.dto()) }, q.explanation, q.explainOverlay.dto(), q.blindspot.name,
        q.preOverlay.dto(), q.squares.sorted(), q.options, q.correct, q.moves.map { it.uci }.sorted(), q.needAll,
    )

    fun Entry.toDrill() = DrillQ(
        QType.valueOf(type), fen, PColor.valueOf(orientation), lastMove?.let(Mv::fromUci), prompt, tip,
        hints.map { Hint(it.text, it.overlay.overlay()) }, explanation, explainOverlay.overlay(), Blindspot.valueOf(blindspot),
        preOverlay.overlay(), squares.toSet(), options, correct, moves.map(Mv::fromUci).toSet(), needAll,
    )

    fun parse(text: String): List<Entry> = json.decodeFromString(text)
}
