package com.chesscoachy.coach

/**
 * RADAR — the thinking protocol this app teaches. Five sweeps, always in this order:
 *
 *  R · Reply     — What does their last move want? What do they threaten to play next?
 *  A · Alarms    — Loose pieces and king danger, for BOTH sides.
 *  D · Direct    — My checks, captures and threats (then theirs).
 *  A · Activate  — Nothing forcing? Worst piece, pawn break, golden square.
 *  R · Recheck   — Before releasing the piece: their checks & captures after my move.
 *
 * Plus the THERMOMETER, which decides how long the sweep may take in 5+3:
 * Calm = Gear 1 (2–4 s), Tense = Gear 2 (5–10 s), Critical = Gear 3 (15–30 s).
 */
enum class RadarKey(val letter: String, val title: String, val question: String, val color: Long) {
    REPLY("R", "Reply", "What does their last move want? What are they threatening to play next?", 0xFFFF5A5F),
    ALARMS("A", "Alarms", "Which pieces are loose? Whose king is weaker? Check both sides.", 0xFFFF9F43),
    DIRECT("D", "Direct", "List my checks, captures and threats. Do any of them work?", 0xFF4EA8FF),
    ACTIVATE("A", "Activate", "No forcing move? Improve the worst piece or play the right pawn break.", 0xFF3DDC84),
    RECHECK("R", "Recheck", "After my move: what are their checks and captures? Did I leave anything hanging?", 0xFFB388FF),
}

enum class HighlightKind { THREAT, LOOSE, KING, FORCING, GOLDEN, BREAK, WORST, BEST, PLAYED, REFUTATION }

data class Highlight(
    val kind: HighlightKind,
    val from: Int? = null,
    val to: Int? = null,
    val square: Int? = null,
    val label: String? = null,
)

data class RadarStep(val key: RadarKey, val findings: List<String>, val highlights: List<Highlight>) {
    val clear: Boolean get() = findings.isEmpty()
}

data class RadarScan(
    val steps: List<RadarStep>,
    val temperature: com.chesscoachy.chess.analysis.Temperature,
    val temperatureReasons: List<String>,
    val headline: String,
)
