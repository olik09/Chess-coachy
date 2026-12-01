package com.chesscoachy.data.srs

/**
 * Mental blindspots, organised around the RADAR thinking protocol so every mistake maps to
 * the exact step of the scan the player skipped.
 */
enum class Blindspot(val radarStep: String, val title: String, val fix: String) {
    IGNORED_THREAT("R · Reply", "Ignored the opponent's threat", "Before anything else ask: what does their last move want?"),
    LOOSE_PIECES("A · Alarms", "Loose pieces", "Count defenders on every piece. Loose pieces drop off."),
    BACK_RANK("A · Alarms", "Back-rank blindness", "No luft + enemy heavy piece = mate pattern. Check the back rank every time rooks are on open files."),
    KING_SAFETY("A · Alarms", "King danger", "Count attackers vs defenders around both kings before every quiet move."),
    MISSED_FORCING("D · Direct", "Missed a forcing move", "List every check, capture and threat for you first — and for them."),
    PASSIVE_PLAN("A · Activate", "Passive / planless move", "In calm positions improve your worst piece or prepare the right pawn break."),
    NO_BLUNDER_CHECK("R · Recheck", "No blunder-check", "Before you let go of the piece: what are their checks and captures now?"),
    CALCULATION("D · Direct", "Calculation error", "Visualise to the end of the line and look for the opponent's best (forcing) reply."),
    OPENING_TRAP("Opening", "Opening trap / principle", "Development, centre, king safety. Punish greedy moves with tempo."),
    ENDGAME_TECHNIQUE("Endgame", "Endgame technique", "Activate the king, push passed pawns, know Lucena & Philidor."),
    TIME_TROUBLE("Clock", "Time-trouble blunder", "Bank time on calm moves so you have it for critical ones."),
    TIME_SINK("Clock", "Over-thinking a routine move", "Recaptures and book moves are Gear 1: under 3 seconds."),
    ;

    companion object {
        /** Maps Lichess puzzle themes to the blindspot they train. */
        fun fromThemes(themes: List<String>): Blindspot {
            val t = themes.toSet()
            return when {
                "backRankMate" in t -> BACK_RANK
                "hangingPiece" in t || "trappedPiece" in t -> LOOSE_PIECES
                "defensiveMove" in t -> IGNORED_THREAT
                t.any { it in setOf("rookEndgame", "pawnEndgame", "queenEndgame", "bishopEndgame", "knightEndgame", "zugzwang") } -> ENDGAME_TECHNIQUE
                t.any { it.startsWith("mateIn") || it in setOf("kingsideAttack", "queensideAttack", "smotheredMate", "arabianMate", "anastasiaMate", "hookMate", "doubleBishopMate", "dovetailMate", "bodenMate") } -> KING_SAFETY
                t.any { it in setOf("fork", "pin", "skewer", "discoveredAttack", "doubleCheck", "deflection", "attraction", "interference", "xRayAttack", "clearance", "sacrifice", "capturingDefender", "intermezzo") } -> MISSED_FORCING
                "quietMove" in t -> PASSIVE_PLAN
                "opening" in t -> OPENING_TRAP
                "endgame" in t -> ENDGAME_TECHNIQUE
                else -> CALCULATION
            }
        }
    }
}
