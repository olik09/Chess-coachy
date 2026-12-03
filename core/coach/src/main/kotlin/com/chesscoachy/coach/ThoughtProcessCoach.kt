package com.chesscoachy.coach

import com.chesscoachy.chess.EvalMath
import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.chess.analysis.CandidateKind
import com.chesscoachy.chess.analysis.PositionReport
import com.chesscoachy.chess.analysis.Temperature
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.engine.Analysis
import com.chesscoachy.engine.Threat

/** Facts about a mistake, collected from analyzer + engine, used for feedback and SRS. */
data class MoveDiagnosis(
    val blindspot: Blindspot,
    val playedSan: String,
    val bestSan: String,
    val evalLossCp: Int,
    val winPctLoss: Double,
    val sawText: String,
    val strongPlayerAsks: List<String>,
    val explanation: String,
    val refutationSan: String?,
)

/**
 * Deterministic coach: turns analyzer + engine facts into the RADAR thought process,
 * in plain English. No LLM needed; the LLM layer may only rephrase these facts.
 */
object ThoughtProcessCoach {

    fun pieceName(kind: PKind) = kind.label

    // ------------------------------------------------------------------ RADAR scan

    fun radar(report: PositionReport, threat: Threat?, analysis: Analysis? = null): RadarScan {
        val me = report.sideToMove
        val them = me.opposite
        val steps = mutableListOf<RadarStep>()

        // R · Reply
        run {
            val f = mutableListOf<String>()
            val h = mutableListOf<Highlight>()
            if (report.inCheck) f += "You are in check: every legal reply is forced. Find all three ways out (move, block, capture)."
            if (threat != null) {
                if (threat.isReal) {
                    f += "Their threat. " + runCatching { MoveExplainer.threatStory(report.fen, threat) }.getOrDefault("${threat.san} — ${threat.severity.lowercase()}.")
                    h += Highlight(HighlightKind.THREAT, from = threat.move.from, to = threat.move.to, label = "!")
                } else {
                    f += "No serious threat. " + runCatching { MoveExplainer.threatStory(report.fen, threat) }.getOrDefault("Their best try ${threat.san} gains little.")
                }
            }
            report.enPriseOf(me).forEach {
                f += "Your ${it.piece.label} is en prise (trades on its square lose ${it.gain / 100} pawn${if (it.gain >= 200) "s" else ""})."
                h += Highlight(HighlightKind.THREAT, square = it.piece.square)
            }
            steps += RadarStep(RadarKey.REPLY, f, h)
        }

        // A · Alarms
        run {
            val f = mutableListOf<String>()
            val h = mutableListOf<Highlight>()
            val myLoose = report.practicalLoose.filter { it.color == me }
            val theirLoose = report.practicalLoose.filter { it.color == them }
            if (myLoose.isNotEmpty()) f += "Your loose pieces: ${myLoose.joinToString { it.label }}."
            if (theirLoose.isNotEmpty()) f += "Their loose pieces: ${theirLoose.joinToString { it.label }} — targets for forks and double attacks."
            (myLoose + theirLoose).forEach { h += Highlight(HighlightKind.LOOSE, square = it.square) }
            report.pins.forEach { p ->
                f += p.label + if (p.absolute) " (absolute pin)." else "."
                h += Highlight(HighlightKind.KING, from = p.pinner.square, to = p.behind.square)
            }
            report.overloaded.forEach { f += it.label + ": overloaded."; h += Highlight(HighlightKind.LOOSE, square = it.defender.square, label = "×2") }
            for (c in PColor.entries) {
                val ks = report.kingSafety.getValue(c)
                val owner = if (c == me) "Your" else "Their"
                if (ks.backRankWeak) { f += "$owner back rank is weak: no luft."; h += Highlight(HighlightKind.KING, square = ks.kingSquare) }
                if (ks.danger >= 45) { f += "$owner king is in danger (${ks.danger}/100): ${ks.attackersInZone} attacker(s) near it, ${3 - ks.shelterPawns} missing shelter pawn(s)."; h += Highlight(HighlightKind.KING, square = ks.kingSquare) }
            }
            steps += RadarStep(RadarKey.ALARMS, f, h)
        }

        // D · Direct
        run {
            val f = mutableListOf<String>()
            val h = mutableListOf<Highlight>()
            if (report.mateInOne.isNotEmpty()) {
                val m = report.mateInOne.first()
                f += "Mate in one: ${Rules.san(report.fen, m)}!"
                h += Highlight(HighlightKind.FORCING, from = m.from, to = m.to, label = "#")
            }
            val goodCaptures = report.captures.filter { it.see > 0 }
            val forks = report.threats.filter { it.note.contains("fork") }
            if (report.checks.isNotEmpty()) f += "Checks: ${report.checks.take(4).joinToString { it.san }}${if (report.checks.size > 4) "…" else ""}."
            if (goodCaptures.isNotEmpty()) f += "Captures that win on the square: ${goodCaptures.take(3).joinToString { "${it.san} (+${it.see / 100})" }} — before taking, Recheck what each capture uncovers."
            if (forks.isNotEmpty()) f += "Double attacks: ${forks.take(3).joinToString { it.san }}."
            else if (report.threats.isNotEmpty()) f += "Threat-making moves: ${report.threats.take(3).joinToString { it.san }}."
            (report.checks.take(3) + goodCaptures.take(3) + forks.take(2)).distinctBy { it.mv }.forEach {
                h += Highlight(HighlightKind.FORCING, from = it.mv.from, to = it.mv.to)
            }
            if (f.isEmpty()) f += "No forcing moves that work. That's information too: it's a planning move."
            steps += RadarStep(RadarKey.DIRECT, f, h)
        }

        // A · Activate
        run {
            val f = mutableListOf<String>()
            val h = mutableListOf<Highlight>()
            report.worstPiece[me]?.let { w ->
                f += "Your worst piece: ${w.piece.label}${if (w.reasons.isNotEmpty()) " (${w.reasons.joinToString()})" else ""}. Improve it."
                h += Highlight(HighlightKind.WORST, square = w.piece.square)
            }
            val golden = report.goldenSquares.getValue(me).take(3)
            if (golden.isNotEmpty()) {
                f += "Golden squares for your pieces: ${golden.joinToString { Sq.name(it) }} — no enemy pawn can ever chase you away."
                golden.forEach { h += Highlight(HighlightKind.GOLDEN, square = it) }
            }
            report.pawnBreaks.getValue(me).take(2).forEach { b ->
                f += "Pawn break ${b.label}: ${b.note}."
                h += Highlight(HighlightKind.BREAK, from = b.mv.from, to = b.mv.to)
            }
            report.structure?.let { f += "Structure: ${it.title}. Play the plans of this structure (see Structure Lab)." }
            steps += RadarStep(RadarKey.ACTIVATE, f, h)
        }

        // R · Recheck (static reminder; the dynamic check happens after a move is chosen)
        steps += RadarStep(
            RadarKey.RECHECK,
            listOf("Before you release the piece: list their checks and captures in the new position."),
            emptyList(),
        )

        val temp = refineTemperature(report, analysis, threat)
        val headline = when {
            report.mateInOne.isNotEmpty() -> "Mate on the board — look at checks first."
            threat?.isReal == true -> "Their threat comes first: ${threat.san}."
            report.enPriseOf(them).any { it.gain >= 200 } -> "Their ${report.enPriseOf(them).first().piece.label} looks free — count, then Recheck what taking it uncovers."
            temp.first == Temperature.CALM -> "Calm position: improve your worst piece and save time."
            else -> "${temp.first.label}: ${temp.second.firstOrNull() ?: ""}"
        }
        return RadarScan(steps, temp.first, temp.second, headline)
    }

    /**
     * Engine-aware temperature. The static analyzer is a first guess; the engine decides:
     *  - one move clearly better than the rest (gap ≥ 1.5), a mate, or a big threat → CRITICAL
     *  - several moves about equally good (gap ≤ 0.5) → at most TENSE, even if something "hangs"
     */
    fun refineTemperature(report: PositionReport, analysis: Analysis?, threat: Threat? = null): Pair<Temperature, List<String>> {
        if (report.inCheck || report.mateInOne.isNotEmpty()) return Temperature.CRITICAL to report.temperatureReasons
        val reasons = mutableListOf<String>()
        val gap = analysis?.takeIf { it.lines.size >= 2 }?.onlyMoveGap
        val mate = analysis?.best?.mate?.let { it > 0 } == true
        val bigThreat = threat != null && (threat.mateIn?.let { it > 0 } == true || threat.gain >= 250)
        if (mate) reasons += "There is a forced mate"
        if (gap != null && gap >= 150) reasons += "Only one move keeps the balance (the next best is ${gap / 100.0} pawns worse)"
        if (bigThreat) reasons += "They threaten ${threat!!.san} (${threat.severity.lowercase()})"
        return when {
            reasons.isNotEmpty() -> Temperature.CRITICAL to (reasons + report.temperatureReasons)
            gap != null && gap <= 50 && report.temperature == Temperature.CRITICAL ->
                Temperature.TENSE to (listOf("Several moves are about equally good (engine)") + report.temperatureReasons.filter { !it.contains("fork") })
            else -> report.temperature to report.temperatureReasons
        }
    }

    // ------------------------------------------------------------------ mistakes

    /**
     * Classifies a played move against the engine's best move into a [Blindspot] and writes
     * "what you saw vs what a 2000 asks here".
     */
    fun diagnose(
        fenBefore: String,
        played: Mv,
        before: Analysis,
        afterPlayed: Analysis,
        threatBefore: Threat?,
        clockMs: Long? = null,
        thinkMs: Long? = null,
    ): MoveDiagnosis {
        val report = BoardAnalyzer.analyze(fenBefore)
        val me = report.sideToMove
        val fenAfter = Rules.play(fenBefore, played) ?: fenBefore
        val after = BoardAnalyzer.analyze(fenAfter)
        val best = before.best?.move?.let(Mv::fromUci) ?: played
        val bestSan = Rules.san(fenBefore, best)
        val playedSan = Rules.san(fenBefore, played)
        val bestScore = before.best?.score ?: 0
        val playedScore = -(afterPlayed.best?.score ?: 0)
        val loss = (bestScore - playedScore).coerceAtLeast(0)
        val winLoss = EvalMath.winPercent(bestScore) - EvalMath.winPercent(playedScore)
        val refutation = afterPlayed.best?.move?.let(Mv::fromUci)
        val refSan = refutation?.let { Rules.san(fenAfter, it) }
        val bestCand = (report.checks + report.captures + report.threats).firstOrNull { it.mv == best }
        val bestIsForcing = bestCand != null
        val playedIsForcing = (report.checks + report.captures + report.threats).any { it.mv == played }
        val myHangingAfter = after.enPriseOf(me).filter { it.gain >= 200 }
        val refCapturesHanging = refutation != null && myHangingAfter.any { it.piece.square == refutation.to }
        val wasLooseBefore = refutation != null && report.enPriseOf(me).any { it.piece.square == refutation.to }
        val refGivesCheck = refutation != null && Rules.givesCheck(fenAfter, refutation)

        val blindspot = when {
            clockMs != null && clockMs < 20_000 -> Blindspot.TIME_TROUBLE
            threatBefore?.isReal == true && refutation == threatBefore.move -> Blindspot.IGNORED_THREAT
            report.mateInOne.isNotEmpty() && played !in report.mateInOne -> Blindspot.MISSED_FORCING
            refGivesCheck && after.kingSafety.getValue(me).backRankWeak -> Blindspot.BACK_RANK
            refCapturesHanging && wasLooseBefore -> Blindspot.LOOSE_PIECES
            refCapturesHanging -> Blindspot.NO_BLUNDER_CHECK
            report.enPriseOf(me.opposite).any { it.piece.square == best.to } && Rules.isCapture(fenBefore, best) -> Blindspot.LOOSE_PIECES
            refGivesCheck && after.kingSafety.getValue(me).danger >= 45 -> Blindspot.KING_SAFETY
            bestIsForcing && !playedIsForcing -> Blindspot.MISSED_FORCING
            refutation != null && (Rules.isCapture(fenAfter, refutation) || refGivesCheck) -> Blindspot.NO_BLUNDER_CHECK
            report.temperature == Temperature.CALM -> Blindspot.PASSIVE_PLAN
            else -> Blindspot.CALCULATION
        }

        val saw = buildString {
            append("You played $playedSan")
            thinkMs?.let { append(" after ${it / 1000}s") }
            append(". ")
            if (refSan != null) append("It allows $refSan.")
        }
        val asks = mutableListOf<String>()
        when (blindspot) {
            Blindspot.IGNORED_THREAT -> asks += "R · Reply: \"What is their threat — what do they play next if I ignore it?\" → ${threatBefore?.san} (${threatBefore?.severity?.lowercase()})."
            Blindspot.LOOSE_PIECES -> asks += "A · Alarms: \"Which pieces have no defender?\" → count defenders before every move."
            Blindspot.BACK_RANK -> asks += "A · Alarms: \"Does my king have luft?\" → a back-rank check was coming."
            Blindspot.KING_SAFETY -> asks += "A · Alarms: \"How many attackers vs defenders around my king?\""
            Blindspot.MISSED_FORCING -> asks += "D · Direct: \"What are ALL my checks, captures and threats?\" → $bestSan was one of them."
            Blindspot.NO_BLUNDER_CHECK -> asks += "R · Recheck: \"After $playedSan, what are their checks and captures?\" → $refSan."
            Blindspot.PASSIVE_PLAN -> asks += "A · Activate: \"Which is my worst piece / which pawn break?\""
            Blindspot.TIME_TROUBLE -> asks += "Clock: \"Did I bank time on the calm moves earlier?\" With <20 s, play safe Gear-1 moves only."
            Blindspot.TIME_SINK -> asks += "Clock: \"Is this a routine move?\" Recaptures and book moves take under 3 s."
            else -> asks += "D · Direct: \"What is their best forcing reply at the end of my line?\""
        }
        val temp = report.temperature
        asks += "Thermometer: this position was ${temp.label.uppercase()} → ${temp.budgetHint}."

        val explanation = buildString {
            append("Best was $bestSan")
            bestCand?.note?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
            append(". ")
            append(blindspot.fix)
        }
        return MoveDiagnosis(blindspot, playedSan, bestSan, loss, winLoss, saw, asks, explanation, refSan)
    }

    /** Is this a "routine" move that should take Gear-1 time (recapture / early book / only move)? */
    fun isRoutine(fenBefore: String, played: Mv, previousMoveTo: Int?, ply: Int, legalCount: Int): Boolean {
        val recapture = previousMoveTo != null && played.to == previousMoveTo && Rules.isCapture(fenBefore, played)
        return recapture || legalCount == 1 || ply < 12
    }

    fun candidateKindLabel(kinds: Set<CandidateKind>): String = when {
        CandidateKind.CHECK in kinds -> "Check"
        CandidateKind.CAPTURE in kinds -> "Capture"
        CandidateKind.THREAT in kinds -> "Threat"
        else -> "Quiet"
    }
}
