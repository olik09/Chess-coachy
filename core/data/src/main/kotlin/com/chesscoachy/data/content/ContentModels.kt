package com.chesscoachy.data.content

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Rules
import kotlinx.serialization.Serializable

/**
 * Lichess puzzle convention: [fen] is the position BEFORE the opponent's move, [moves][0] is that
 * move, then the solution alternates player / opponent (UCI).
 */
@Serializable
data class Puzzle(val id: String, val fen: String, val moves: List<String>, val rating: Int, val themes: List<String>) {
    /** Position the player actually has to solve. */
    val startFen: String get() = Rules.play(fen, Mv.fromUci(moves[0])) ?: fen
    val setupMove: Mv get() = Mv.fromUci(moves[0])
    /** Solution from [startFen]: player, reply, player, ... */
    val solution: List<Mv> get() = moves.drop(1).map(Mv::fromUci)
    val playerMoves: Int get() = (moves.size) / 2
}

@Serializable
data class WoodpeckerSet(val id: String, val title: String, val description: String, val puzzles: List<Puzzle>)

@Serializable
data class BreakArrow(val from: String, val to: String, val color: String, val note: String = "")

@Serializable
data class StructureQuiz(
    val question: String,
    /** "square" = tap one of [answers]; "move" = play one of [answers] (UCI). */
    val type: String,
    val answers: List<String>,
    val explanation: String,
)

@Serializable
data class StructurePosition(
    val id: String,
    val title: String,
    /** SAN moves from the initial position. */
    val moves: String,
    /** "white"/"black": whose plans the lesson focuses on (board orientation). */
    val perspective: String,
    val goldenWhite: List<String> = emptyList(),
    val goldenBlack: List<String> = emptyList(),
    val breaks: List<BreakArrow> = emptyList(),
    val plans: List<String> = emptyList(),
    val quiz: List<StructureQuiz> = emptyList(),
)

@Serializable
data class StructureLesson(
    val id: String,
    val type: String,
    val title: String,
    val tagline: String,
    val summary: String,
    val whitePlans: List<String>,
    val blackPlans: List<String>,
    val keyRules: List<String>,
    val openings: List<String>,
    val positions: List<StructurePosition>,
)

/**
 * An amateur mistake and its punishment. [setup] is the SAN line from the start including the
 * opponent's mistake; [punish] alternates player move / forced reply in SAN.
 */
@Serializable
data class Trap(
    val id: String,
    val name: String,
    val opening: String,
    val playerColor: String,
    val setup: String,
    val mistake: String,
    val punish: List<String>,
    val idea: String,
    val principle: String,
)

/** Engine-verified quiet middlegame position (no single forced move, balanced eval). */
@Serializable
data class QuietPosition(val fen: String, val eval: Int, val gap: Int)

/**
 * Engine-verified threat position (tools/build_threat_positions.py): Lichess puzzle whose
 * setup move (moves[0]) quietly created a real threat [threat]; [best] neutralises it.
 */
@Serializable
data class ThreatPosition(
    val id: String, val fen: String, val moves: List<String>, val rating: Int, val themes: List<String>,
    val threat: String, val gain: Int, val best: String,
)
