package com.chesscoachy.chess.analysis

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Piece
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq
import kotlin.math.abs

/**
 * Deterministic "what a strong player notices in 3 seconds" analysis of any FEN.
 * Everything here is pure Kotlin and unit-tested; the engine only refines it.
 */
object BoardAnalyzer {

    fun analyze(fen: String): PositionReport {
        val pos = Pos.fromFen(fen)
        val b = pos.board
        val side = pos.sideToMove

        val loose = findLoose(b)
        val enPrise = findEnPrise(b)
        val pins = findPins(b)
        val overloaded = findOverloaded(b)
        val files = fileInfo(b)
        val kingSafety = PColor.entries.associateWith { kingSafety(pos, it, files) }
        val golden = PColor.entries.associateWith { goldenSquares(b, it) }
        val holes = PColor.entries.associateWith { holes(b, it) }
        val weakColor = PColor.entries.associateWith { weakColorComplex(b, it, holes.getValue(it)) }
        val legal = Rules.legalMoves(fen)
        val breaks = PColor.entries.associateWith { pawnBreaks(b, it, if (it == side) legal else null) }
        val pawnFeatures = PColor.entries.associateWith { pawnFeatures(b, it) }
        val structure = classifyStructure(b)
        val activity = activity(pos, files)
        val worst = PColor.entries.associateWith { c -> activity.filter { it.piece.color == c }.minByOrNull { it.score } }
        val cct = candidates(fen, pos, legal)
        val inCheck = Rules.isCheck(fen)

        val report = PositionReport(
            fen = fen,
            sideToMove = side,
            inCheck = inCheck,
            materialBalance = pos.material(PColor.WHITE) - pos.material(PColor.BLACK),
            loose = loose,
            enPrise = enPrise,
            pins = pins,
            overloaded = overloaded,
            files = files,
            kingSafety = kingSafety,
            goldenSquares = golden,
            holes = holes,
            weakColorComplex = weakColor,
            pawnBreaks = breaks,
            pawnFeatures = pawnFeatures,
            structure = structure,
            activity = activity,
            worstPiece = worst,
            checks = cct.checks,
            captures = cct.captures,
            threats = cct.threats,
            mateInOne = cct.mates,
            temperature = Temperature.CALM,
            temperatureReasons = emptyList(),
        )
        val (temp, reasons) = temperature(report)
        return report.copy(temperature = temp, temperatureReasons = reasons)
    }

    // ---------------------------------------------------------------- tactics

    private fun tag(b: Array<Piece?>, sq: Int) = b[sq]!!.let { PieceTag(sq, it.color, it.kind) }

    fun findLoose(b: Array<Piece?>): List<PieceTag> = (0..63).mapNotNull { s ->
        val p = b[s] ?: return@mapNotNull null
        if (p.kind == PKind.KING) return@mapNotNull null
        val defended = Attacks.isAttacked(b, s, p.color)
        if (defended) return@mapNotNull null
        // Pawns only matter when something is actually hitting them.
        if (p.kind == PKind.PAWN && !Attacks.isAttacked(b, s, p.color.opposite)) return@mapNotNull null
        tag(b, s)
    }

    fun findEnPrise(b: Array<Piece?>): List<EnPrise> = (0..63).mapNotNull { s ->
        val p = b[s] ?: return@mapNotNull null
        if (p.kind == PKind.KING) return@mapNotNull null
        val gain = Attacks.see(b, s, p.color.opposite)
        if (gain <= 0) return@mapNotNull null
        EnPrise(tag(b, s), gain, Attacks.attackers(b, s, p.color.opposite), Attacks.attackers(b, s, p.color))
    }.sortedByDescending { it.gain }

    fun findPins(b: Array<Piece?>): List<Pin> {
        val pins = mutableListOf<Pin>()
        for (s in 0..63) {
            val behind = b[s] ?: continue
            if (behind.kind != PKind.KING && behind.kind != PKind.QUEEN && behind.kind != PKind.ROOK) continue
            for ((df, dr) in Attacks.ORTHO + Attacks.DIAG) {
                val diagonal = df != 0 && dr != 0
                var f = Sq.file(s) + df
                var r = Sq.rank(s) + dr
                var candidate: Int? = null
                while (Sq.onBoard(f, r)) {
                    val t = Sq.of(f, r)
                    val p = b[t]
                    if (p != null) {
                        if (candidate == null) {
                            if (p.color != behind.color || p.kind == PKind.KING) break
                            candidate = t
                        } else {
                            if (p.color == behind.color) break
                            val slides = p.kind == PKind.QUEEN ||
                                (diagonal && p.kind == PKind.BISHOP) || (!diagonal && p.kind == PKind.ROOK)
                            if (!slides) break
                            val absolute = behind.kind == PKind.KING
                            val pinned = b[candidate]!!
                            val meaningful = absolute || (behind.value > p.value && behind.value > pinned.value)
                            if (meaningful) pins += Pin(tag(b, candidate), tag(b, t), tag(b, s), absolute)
                            break
                        }
                    }
                    f += df; r += dr
                }
            }
        }
        return pins
    }

    fun findOverloaded(b: Array<Piece?>): List<Overload> {
        val result = mutableListOf<Overload>()
        for (color in PColor.entries) {
            val duties = mutableMapOf<Int, MutableList<Int>>()
            for (s in 0..63) {
                val p = b[s] ?: continue
                if (p.color != color || p.kind == PKind.KING) continue
                if (!Attacks.isAttacked(b, s, color.opposite)) continue
                val defenders = Attacks.attackers(b, s, color)
                if (defenders.size == 1) duties.getOrPut(defenders[0]) { mutableListOf() } += s
            }
            duties.filter { it.value.size >= 2 && b[it.key]!!.kind != PKind.KING }
                .forEach { (d, list) -> result += Overload(tag(b, d), list) }
        }
        return result
    }

    // ---------------------------------------------------------------- structure

    fun fileInfo(b: Array<Piece?>): List<FileInfo> = (0..7).map { f ->
        var wp = 0; var bp = 0; var wh = 0; var bh = 0
        for (r in 0..7) {
            val p = b[Sq.of(f, r)] ?: continue
            when {
                p.kind == PKind.PAWN && p.color == PColor.WHITE -> wp++
                p.kind == PKind.PAWN -> bp++
                (p.kind == PKind.ROOK || p.kind == PKind.QUEEN) && p.color == PColor.WHITE -> wh++
                p.kind == PKind.ROOK || p.kind == PKind.QUEEN -> bh++
            }
        }
        val state = when {
            wp == 0 && bp == 0 -> FileState.OPEN
            wp == 0 -> FileState.HALF_OPEN_WHITE
            bp == 0 -> FileState.HALF_OPEN_BLACK
            else -> FileState.CLOSED
        }
        FileInfo(f, state, wh, bh)
    }

    fun kingSafety(pos: Pos, color: PColor, files: List<FileInfo>): KingSafety {
        val b = pos.board
        val k = pos.king(color)
        val kf = Sq.file(k)
        val kRel = Sq.relRank(k, color)
        val enemy = color.opposite
        val fwd = color.forward

        var shelter = 0
        val openNear = mutableListOf<Int>()
        for (f in (kf - 1)..(kf + 1)) {
            if (f !in 0..7) continue
            var has = false
            for (step in 1..2) {
                val r = Sq.rank(k) + fwd * step
                if (r !in 0..7) continue
                val p = b[Sq.of(f, r)]
                if (p != null && p.color == color && p.kind == PKind.PAWN) has = true
            }
            if (has) shelter++
            val ownPawnOnFile = (0..7).any { r -> b[Sq.of(f, r)].let { it != null && it.color == color && it.kind == PKind.PAWN } }
            if (!ownPawnOnFile) openNear += f
        }

        val zone = mutableSetOf<Int>()
        Attacks.KING.forEach { (df, dr) -> if (Sq.onBoard(kf + df, Sq.rank(k) + dr)) zone += Sq.of(kf + df, Sq.rank(k) + dr) }
        zone += k
        for (f in (kf - 1)..(kf + 1)) {
            val r = Sq.rank(k) + 2 * fwd
            if (Sq.onBoard(f, r)) zone += Sq.of(f, r)
        }
        val zoneAttackers = (0..63).count { s ->
            val p = b[s]
            p != null && p.color == enemy && p.kind != PKind.PAWN && p.kind != PKind.KING &&
                Attacks.from(b, s, p).any { it in zone }
        }

        val enemyMap = Attacks.attackMap(b, enemy)
        val escape = Attacks.KING.count { (df, dr) ->
            val f = kf + df; val r = Sq.rank(k) + dr
            if (!Sq.onBoard(f, r)) return@count false
            val t = Sq.of(f, r)
            val occ = b[t]
            (occ == null || occ.color == enemy) && enemyMap[t] == 0
        }

        val enemyHasHeavy = pos.pieces(enemy).any { b[it]!!.kind == PKind.ROOK || b[it]!!.kind == PKind.QUEEN }
        val luft = (kf - 1..kf + 1).any { f ->
            val r = Sq.rank(k) + fwd
            if (!Sq.onBoard(f, r)) return@any false
            val t = Sq.of(f, r)
            val occ = b[t]
            (occ == null || occ.color == enemy) && enemyMap[t] == 0
        }
        // Only a real weakness once the back rank has emptied: minors/queen still at home block checks.
        val homeBlockers = (0..7).count { f ->
            val p = b[Sq.of(f, Sq.rank(k))]
            p != null && p.color == color && p.kind in setOf(PKind.KNIGHT, PKind.BISHOP, PKind.QUEEN)
        }
        val backRankWeak = kRel == 0 && !luft && enemyHasHeavy && homeBlockers <= 1

        val castled = kRel == 0 && kf in listOf(0, 1, 2, 6, 7)
        val queensOn = pos.pieces(enemy, PKind.QUEEN).isNotEmpty()
        val enemyHeavyOnOpen = openNear.count { f ->
            val info = files[f]
            if (color == PColor.WHITE) info.heavyPiecesBlack > 0 else info.heavyPiecesWhite > 0
        }
        var danger = (3 - shelter) * 12 + openNear.size * 8 + enemyHeavyOnOpen * 12 + zoneAttackers * 12
        if (escape == 0) danger += 8
        if (backRankWeak) danger += 15
        if (!castled && pos.fullmove > 10 && queensOn && kRel <= 1) danger += 15
        if (!queensOn) danger /= 2
        if (pos.pieces(enemy).size <= 4) danger /= 2

        return KingSafety(color, k, shelter, openNear, zoneAttackers, escape, backRankWeak, castled, danger.coerceIn(0, 100))
    }

    /** Can an enemy pawn ever attack [s]? */
    private fun pawnCanEverAttack(b: Array<Piece?>, s: Int, pawnColor: PColor): Boolean {
        val f = Sq.file(s)
        val target = Sq.relRank(s, pawnColor)
        for (af in listOf(f - 1, f + 1)) {
            if (af !in 0..7) continue
            for (r in 0..7) {
                val sq = Sq.of(af, r)
                val p = b[sq] ?: continue
                if (p.color == pawnColor && p.kind == PKind.PAWN && Sq.relRank(sq, pawnColor) < target) return true
            }
        }
        return false
    }

    fun goldenSquares(b: Array<Piece?>, color: PColor): List<Int> {
        val enemy = color.opposite
        val ownPawnAttacks = Attacks.pawnAttackMap(b, color)
        return (0..63).filter { s ->
            val rel = Sq.relRank(s, color)
            val f = Sq.file(s)
            rel in 3..5 && f in 1..6 &&
                b[s]?.kind != PKind.PAWN &&
                ownPawnAttacks[s] && !pawnCanEverAttack(b, s, enemy)
        }.sortedBy { abs(Sq.file(it) * 2 - 7) }
    }

    fun holes(b: Array<Piece?>, color: PColor): List<Int> = (0..63).filter { s ->
        val rel = Sq.relRank(s, color)
        val f = Sq.file(s)
        rel in 2..4 && f in 1..6 &&
            b[s].let { it == null || it.kind != PKind.PAWN } &&
            !pawnCanEverAttack(b, s, color)
    }

    fun weakColorComplex(b: Array<Piece?>, color: PColor, holes: List<Int>): Boolean? {
        val light = holes.count { Sq.isLight(it) }
        val dark = holes.size - light
        val bishops = (0..63).filter { b[it]?.let { p -> p.color == color && p.kind == PKind.BISHOP } ?: false }
        val hasLight = bishops.any { Sq.isLight(it) }
        val hasDark = bishops.any { !Sq.isLight(it) }
        return when {
            light >= 3 && light >= dark + 2 && !hasLight -> true
            dark >= 3 && dark >= light + 2 && !hasDark -> false
            else -> null
        }
    }

    fun pawnBreaks(b: Array<Piece?>, color: PColor, legal: List<Mv>?): List<PawnBreak> {
        val out = mutableListOf<PawnBreak>()
        val enemy = color.opposite
        for (s in 0..63) {
            val p = b[s] ?: continue
            if (p.color != color || p.kind != PKind.PAWN) continue
            val targets = mutableListOf<Int>()
            val one = s + 8 * color.forward
            if (one in 0..63 && b[one] == null) {
                targets += one
                val two = s + 16 * color.forward
                if (Sq.relRank(s, color) == 1 && two in 0..63 && b[two] == null) targets += two
            }
            for (t in targets) {
                if (Sq.relRank(t, color) == 7) continue
                val mv = Mv(s, t)
                if (legal != null && mv !in legal) continue
                val after = b.copyOf(); after[t] = p; after[s] = null
                val hits = Attacks.from(after, t, p).filter { after[it]?.let { q -> q.color == enemy && q.kind == PKind.PAWN } ?: false }
                val challengedBy = Attacks.attackers(after, t, enemy).filter { after[it]!!.kind == PKind.PAWN }
                if (hits.isEmpty() && challengedBy.isEmpty()) continue
                val all = (hits + challengedBy).distinct()
                val note = when {
                    hits.size >= 2 -> "forks two pawns"
                    hits.isNotEmpty() -> "strikes the pawn on ${Sq.name(hits[0])}"
                    else -> "offers a trade to open the ${Sq.fileName(Sq.file(s))}-file"
                }
                out += PawnBreak(mv, color, all, note)
            }
        }
        // Central breaks first: they change the character of the position the most.
        return out.sortedBy { abs(Sq.file(it.mv.from) * 2 - 7) }
    }

    fun pawnFeatures(b: Array<Piece?>, color: PColor): PawnFeatures {
        val pawns = (0..63).filter { b[it]?.let { p -> p.color == color && p.kind == PKind.PAWN } ?: false }
        val enemyPawns = (0..63).filter { b[it]?.let { p -> p.color != color && p.kind == PKind.PAWN } ?: false }
        val byFile = pawns.groupBy { Sq.file(it) }
        val isolated = pawns.filter { s -> byFile[Sq.file(s) - 1].isNullOrEmpty() && byFile[Sq.file(s) + 1].isNullOrEmpty() }
        val doubled = pawns.filter { (byFile[Sq.file(it)]?.size ?: 0) > 1 }
        val passed = pawns.filter { s ->
            enemyPawns.none { e -> abs(Sq.file(e) - Sq.file(s)) <= 1 && Sq.relRank(e, color) > Sq.relRank(s, color) }
        }
        val enemyPawnAttacks = Attacks.pawnAttackMap(b, color.opposite)
        val backward = pawns.filter { s ->
            val rel = Sq.relRank(s, color)
            val support = pawns.any { o -> abs(Sq.file(o) - Sq.file(s)) == 1 && Sq.relRank(o, color) <= rel }
            val front = s + 8 * color.forward
            !support && front in 0..63 && enemyPawnAttacks[front] && s !in isolated
        }
        return PawnFeatures(isolated, doubled, passed, backward)
    }

    fun classifyStructure(b: Array<Piece?>): StructureType? {
        fun has(color: PColor, name: String) = b[Sq.parse(name)]?.let { it.color == color && it.kind == PKind.PAWN } ?: false
        fun fileHasPawn(color: PColor, file: Char) = (0..7).any { r -> b[Sq.of(file - 'a', r)]?.let { it.color == color && it.kind == PKind.PAWN } ?: false }
        val W = PColor.WHITE; val B = PColor.BLACK
        return when {
            has(W, "e5") && has(W, "d4") && has(B, "d5") && (has(B, "e6") || has(B, "c6")) -> StructureType.FRENCH_CHAIN
            has(B, "e4") && has(B, "d5") && has(W, "d4") && (has(W, "e3") || has(W, "c3")) -> StructureType.FRENCH_CHAIN
            has(W, "d5") && has(W, "e4") && has(B, "d6") && has(B, "e5") -> StructureType.CLOSED_CENTER
            has(W, "d4") && !fileHasPawn(W, 'c') && has(B, "d5") && (has(B, "c6") || has(B, "c7")) && !fileHasPawn(B, 'e') -> StructureType.CARLSBAD
            has(B, "d5") && !fileHasPawn(B, 'c') && has(W, "d4") && (has(W, "c3") || has(W, "c2")) && !fileHasPawn(W, 'e') -> StructureType.CARLSBAD
            (fileHasPawn(W, 'd') && !fileHasPawn(W, 'c') && !fileHasPawn(W, 'e') && !fileHasPawn(B, 'd')) ||
                (fileHasPawn(B, 'd') && !fileHasPawn(B, 'c') && !fileHasPawn(B, 'e') && !fileHasPawn(W, 'd')) -> StructureType.IQP
            fileHasPawn(W, 'e') && !fileHasPawn(W, 'd') && fileHasPawn(W, 'c') &&
                !fileHasPawn(B, 'c') && fileHasPawn(B, 'd') && fileHasPawn(B, 'e') -> StructureType.OPEN_SICILIAN
            else -> null
        }
    }

    // ---------------------------------------------------------------- activity

    private val maxMobility = mapOf(PKind.KNIGHT to 8, PKind.BISHOP to 13, PKind.ROOK to 14, PKind.QUEEN to 27)

    fun activity(pos: Pos, files: List<FileInfo>): List<PieceActivity> {
        val b = pos.board
        val out = mutableListOf<PieceActivity>()
        val pawnAtk = PColor.entries.associateWith { Attacks.pawnAttackMap(b, it) }
        for (s in 0..63) {
            val p = b[s] ?: continue
            val max = maxMobility[p.kind] ?: continue
            val enemyPawnAtk = pawnAtk.getValue(p.color.opposite)
            val mob = Attacks.from(b, s, p).count { t ->
                val occ = b[t]
                (occ == null || occ.color != p.color) && !enemyPawnAtk[t]
            }
            var score = mob.toDouble() / max
            val reasons = mutableListOf<String>()
            val rel = Sq.relRank(s, p.color)
            if (p.kind == PKind.KNIGHT && (Sq.file(s) == 0 || Sq.file(s) == 7)) { score -= 0.15; reasons += "knight on the rim" }
            if ((p.kind == PKind.KNIGHT || p.kind == PKind.BISHOP) && rel == 0 && pos.fullmove > 8) { score -= 0.25; reasons += "still undeveloped" }
            if (p.kind == PKind.BISHOP) {
                val light = Sq.isLight(s)
                val own = pos.pieces(p.color, PKind.PAWN)
                val same = own.count { Sq.isLight(it) == light }
                if (same >= 4 && same * 2 >= own.size + 1) { score -= 0.2; reasons += "bad bishop: own pawns on its colour" }
            }
            if (p.kind == PKind.ROOK) {
                if (files[Sq.file(s)].usefulFor(p.color)) { score += 0.2; reasons += "on an open file" }
                else if (rel != 6) { score -= 0.1; reasons += "behind its own pawn" }
                if (rel == 6) { score += 0.15; reasons += "on the 7th rank" }
            }
            if (p.kind == PKind.KNIGHT && rel in 3..5 && !pawnCanEverAttackPublic(b, s, p.color.opposite)) {
                score += 0.25; reasons += "monster on an outpost"
            }
            if (mob <= 1) reasons += "almost no safe squares"
            out += PieceActivity(PieceTag(s, p.color, p.kind), mob, score, reasons)
        }
        return out
    }

    private fun pawnCanEverAttackPublic(b: Array<Piece?>, s: Int, pawnColor: PColor) = pawnCanEverAttack(b, s, pawnColor)

    // ---------------------------------------------------------------- candidates (CCT)

    private data class Cct(val checks: List<Candidate>, val captures: List<Candidate>, val threats: List<Candidate>, val mates: List<Mv>)

    private fun candidates(fen: String, pos: Pos, legal: List<Mv>): Cct {
        val b = pos.board
        val side = pos.sideToMove
        val enemy = side.opposite
        val checks = mutableListOf<Candidate>()
        val captures = mutableListOf<Candidate>()
        val threats = mutableListOf<Candidate>()
        val mates = mutableListOf<Mv>()
        val enPriseBefore = (0..63).filter { s -> b[s]?.let { it.color == enemy && it.kind != PKind.KING } == true && Attacks.see(b, s, side) > 0 }.toSet()

        for (mv in legal) {
            val after = Rules.play(fen, mv) ?: continue
            val ab = Pos.fromFen(after).board
            val moved = ab[mv.to] ?: continue
            val san = Rules.san(fen, mv)
            val kinds = mutableSetOf<CandidateKind>()
            val notes = mutableListOf<String>()
            val isCheck = Rules.isCheck(after)
            if (isCheck) {
                kinds += CandidateKind.CHECK
                if (Rules.isCheckmate(after)) { mates += mv; notes += "checkmate" }
            }
            val victim = b[mv.to] ?: if (b[mv.from]?.kind == PKind.PAWN && Sq.file(mv.from) != Sq.file(mv.to)) Piece(enemy, PKind.PAWN) else null
            val recapture = Attacks.see(ab, mv.to, enemy).coerceAtLeast(0)
            var net = 0
            if (victim != null) {
                kinds += CandidateKind.CAPTURE
                net = victim.value - recapture
                notes += if (net >= 0) "wins/trades material (${net / 100}+)" else "loses material in the exchange"
            }
            val newTargets = (0..63).filter { s ->
                val p = ab[s]
                p != null && p.color == enemy && p.kind != PKind.KING && s !in enPriseBefore && Attacks.see(ab, s, side) > 0
            }
            // Includes discovered attacks: anything newly winnable after the move.
            val threatTargets = newTargets
            if (threatTargets.isNotEmpty() && victim == null) {
                kinds += CandidateKind.THREAT
                notes += "attacks " + threatTargets.joinToString { "${ab[it]!!.kind.label} ${Sq.name(it)}" }
            }
            if (threatTargets.size >= 2 || (isCheck && threatTargets.isNotEmpty())) notes += "fork / double attack"
            if (recapture > 0 && victim == null) notes += "but the ${moved.kind.label} can be taken"
            val cand = Candidate(mv, san, kinds.ifEmpty { setOf(CandidateKind.QUIET) }, notes.joinToString("; "), net)
            if (CandidateKind.CHECK in kinds) checks += cand
            if (CandidateKind.CAPTURE in kinds) captures += cand
            if (CandidateKind.THREAT in kinds) threats += cand
        }
        return Cct(
            checks.sortedByDescending { if (it.mv in mates) 1 else 0 },
            captures.sortedByDescending { it.see },
            threats.sortedByDescending { it.note.contains("fork") },
            mates,
        )
    }

    // ---------------------------------------------------------------- temperature

    private fun temperature(r: PositionReport): Pair<Temperature, List<String>> {
        val critical = mutableListOf<String>()
        val tense = mutableListOf<String>()
        val side = r.sideToMove
        if (r.inCheck) critical += "You are in check"
        if (r.mateInOne.isNotEmpty()) critical += "Mate in one is on the board"
        r.enPrise.filter { it.gain >= 200 }.forEach {
            critical += if (it.piece.color == side) "Your ${it.piece.label} is attacked and under-defended" else "Their ${it.piece.label} is en prise"
        }
        if (r.threats.any { it.note.contains("fork") }) critical += "A fork / double attack is available"
        r.kingSafety.values.filter { it.danger >= 60 }.forEach { critical += "${it.color.label} king is under fire" }
        r.kingSafety.values.filter { it.backRankWeak }.forEach { tense += "${it.color.label} back rank has no luft" }
        if (r.enPrise.any { it.gain in 1..199 }) tense += "A pawn is en prise"
        if (r.pins.isNotEmpty()) tense += "Pins on the board"
        if (r.captures.isNotEmpty()) tense += "Pieces are in contact"
        if (r.checks.isNotEmpty()) tense += "You have checks"
        if (r.overloaded.isNotEmpty()) tense += "An overloaded defender"
        return when {
            critical.isNotEmpty() -> Temperature.CRITICAL to critical
            tense.isNotEmpty() -> Temperature.TENSE to tense
            else -> Temperature.CALM to listOf("No contact, no threats: it's a planning move")
        }
    }
}
