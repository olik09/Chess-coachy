package com.chesscoachy.chess.analysis

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Sq

/** How much thinking a position deserves. The core of the 5+3 time budget. */
enum class Temperature(val label: String, val budgetHint: String) {
    CALM("Calm", "Gear 1 · 2–4 s: improve your worst piece and move on"),
    TENSE("Tense", "Gear 2 · 5–10 s: full RADAR sweep, compare 2 candidates"),
    CRITICAL("Critical", "Gear 3 · 15–30 s: forcing moves, calculate, use your increment"),
}

data class PieceTag(val square: Int, val color: PColor, val kind: PKind) {
    val label: String get() = "${kind.label} on ${Sq.name(square)}"
}

/** A piece that the opponent can win material from via an exchange sequence. */
data class EnPrise(val piece: PieceTag, val gain: Int, val attackers: List<Int>, val defenders: List<Int>)

data class Pin(
    val pinned: PieceTag,
    val pinner: PieceTag,
    val behind: PieceTag,
    val absolute: Boolean,
) {
    val label: String get() = "${pinned.label} is pinned to the ${behind.kind.label} by the ${pinner.kind.label} on ${Sq.name(pinner.square)}"
}

data class Overload(val defender: PieceTag, val duties: List<Int>) {
    val label: String get() = "${defender.label} alone guards ${duties.joinToString { Sq.name(it) }}"
}

enum class FileState { OPEN, HALF_OPEN_WHITE, HALF_OPEN_BLACK, CLOSED }

data class FileInfo(val file: Int, val state: FileState, val heavyPiecesWhite: Int, val heavyPiecesBlack: Int) {
    /** Half-open for [color] = color has no pawn on it but the opponent does. */
    fun usefulFor(color: PColor) = state == FileState.OPEN ||
        (color == PColor.WHITE && state == FileState.HALF_OPEN_WHITE) ||
        (color == PColor.BLACK && state == FileState.HALF_OPEN_BLACK)
}

data class KingSafety(
    val color: PColor,
    val kingSquare: Int,
    val shelterPawns: Int,
    val openFilesNearKing: List<Int>,
    val attackersInZone: Int,
    val escapeSquares: Int,
    val backRankWeak: Boolean,
    val castled: Boolean,
    /** 0 = rock solid ... 100 = on fire. */
    val danger: Int,
)

data class PawnBreak(val mv: Mv, val color: PColor, val hits: List<Int>, val note: String) {
    val label: String get() = "${Sq.name(mv.from)}-${Sq.name(mv.to)}"
}

data class PawnFeatures(
    val isolated: List<Int>,
    val doubled: List<Int>,
    val passed: List<Int>,
    val backward: List<Int>,
)

data class PieceActivity(val piece: PieceTag, val mobility: Int, val score: Double, val reasons: List<String>)

enum class StructureType(val title: String) {
    CARLSBAD("Carlsbad"),
    IQP("Isolated Queen's Pawn"),
    CLOSED_CENTER("King's Indian / Closed Center"),
    OPEN_SICILIAN("Open Sicilian"),
    FRENCH_CHAIN("French / Caro-Kann Chain"),
}

enum class CandidateKind { CHECK, CAPTURE, THREAT, QUIET }

data class Candidate(val mv: Mv, val san: String, val kinds: Set<CandidateKind>, val note: String, val see: Int = 0)

data class PositionReport(
    val fen: String,
    val sideToMove: PColor,
    val inCheck: Boolean,
    val materialBalance: Int,
    /** Undefended pieces (LPDO: loose pieces drop off), both colours. Kings excluded. */
    val loose: List<PieceTag>,
    /** Pieces that can be won right now by the side NOT owning them. */
    val enPrise: List<EnPrise>,
    val pins: List<Pin>,
    val overloaded: List<Overload>,
    val files: List<FileInfo>,
    val kingSafety: Map<PColor, KingSafety>,
    /** Ideal outposts per colour: enemy can never hit them with a pawn. */
    val goldenSquares: Map<PColor, List<Int>>,
    /** Permanent holes in each colour's camp. */
    val holes: Map<PColor, List<Int>>,
    /** If a colour's holes cluster on one square colour and it lacks that bishop: true = light. */
    val weakColorComplex: Map<PColor, Boolean?>,
    val pawnBreaks: Map<PColor, List<PawnBreak>>,
    val pawnFeatures: Map<PColor, PawnFeatures>,
    val structure: StructureType?,
    val activity: List<PieceActivity>,
    val worstPiece: Map<PColor, PieceActivity?>,
    val checks: List<Candidate>,
    val captures: List<Candidate>,
    val threats: List<Candidate>,
    val mateInOne: List<Mv>,
    val temperature: Temperature,
    val temperatureReasons: List<String>,
) {
    fun looseOf(color: PColor) = loose.filter { it.color == color }

    /**
     * Loose pieces that matter for teaching: excludes pawns, and pieces still on their starting
     * square that nothing attacks (an undeveloped corner rook is technically loose, but noise).
     */
    val practicalLoose: List<PieceTag>
        get() {
            val attacked = enPrise.map { it.piece.square }.toSet()
            return loose.filter { t ->
                t.kind != PKind.PAWN && !(isHomeSquare(t) && t.square !in attacked && !isAttackedBy(t))
            }
        }

    private fun isAttackedBy(t: PieceTag): Boolean {
        val b = com.chesscoachy.chess.Pos.fromFen(fen).board
        return Attacks.isAttacked(b, t.square, t.color.opposite)
    }

    private fun isHomeSquare(t: PieceTag): Boolean {
        val back = if (t.color == PColor.WHITE) 0 else 7
        if (Sq.rank(t.square) != back) return false
        val f = Sq.file(t.square)
        return when (t.kind) {
            PKind.ROOK -> f == 0 || f == 7
            PKind.KNIGHT -> f == 1 || f == 6
            PKind.BISHOP -> f == 2 || f == 5
            PKind.QUEEN -> f == 3
            else -> false
        }
    }
    fun enPriseOf(color: PColor) = enPrise.filter { it.piece.color == color }
    val forcingMoves: List<Candidate> get() = (checks + captures + threats).distinctBy { it.mv }
}
