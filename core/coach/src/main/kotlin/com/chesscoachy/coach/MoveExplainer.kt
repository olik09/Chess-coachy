package com.chesscoachy.coach

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Piece
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq
import com.chesscoachy.chess.analysis.Attacks

/**
 * Explains a line move by move, like a coach annotating a puzzle: what each move does and WHY it
 * works. Every sentence is derived from board facts (attacks, checks, legal moves, material), never
 * guessed, so it can't teach a wrong idea. The line itself comes from verified content (Lichess
 * puzzles, engine-checked) — this only puts the logic into words.
 */
object MoveExplainer {
    data class Step(val ply: Int, val label: String, val san: String, val mover: PColor, val text: String)

    private val points = mapOf(PKind.PAWN to 1, PKind.KNIGHT to 3, PKind.BISHOP to 3, PKind.ROOK to 5, PKind.QUEEN to 9, PKind.KING to 0)
    private fun pts(k: PKind) = points.getValue(k)
    private fun name(p: Piece, sq: Int) = "${p.kind.label} on ${Sq.name(sq)}"

    fun explainLine(startFen: String, moves: List<Mv>, solver: PColor = Rules.sideToMove(startFen)): List<Step> {
        val out = mutableListOf<Step>()
        var fen = startFen
        var moveNo = Pos.fromFen(startFen).fullmove
        var prevGaveCheck = false
        var prevSacrifice: Int? = null
        for ((i, mv) in moves.withIndex()) {
            val after = Rules.play(fen, mv) ?: break
            val side = Rules.sideToMove(fen)
            val san = Rules.san(fen, mv)
            val label = if (side == PColor.WHITE) "$moveNo. $san" else "$moveNo… $san"
            val text = if (side == solver) attackerMove(fen, after, mv) else defenderMove(fen, after, mv, prevGaveCheck, prevSacrifice)
            out += Step(i, label, san, side, text)
            prevGaveCheck = Rules.isCheck(after)
            prevSacrifice = if (side == solver && isSacrifice(fen, after, mv)) mv.to else null
            if (side == PColor.BLACK) moveNo++
            fen = after
        }
        return out
    }

    /** Full annotated text: one paragraph per move plus the result. */
    /**
     * Full annotated text. [theirs] = true tells the story from the OPPONENT's side (their threat):
     * "you"/"they" are swapped so the reader stays "you".
     */
    fun narrate(startFen: String, moves: List<Mv>, solver: PColor = Rules.sideToMove(startFen), theirs: Boolean = false, verifiedWin: Boolean = false): String {
        val steps = explainLine(startFen, moves, solver)
        val text = (steps.map { "${if (it.mover == solver) "▶" else "   ↳"} ${it.label} — ${it.text}" } + summary(startFen, moves, solver, verifiedWin)).joinToString("\n")
        return if (theirs) swapPerson(text) else text
    }

    /**
     * Their threat (or why there is none), explained: "imagine it were their move" and the engine
     * line move by move, told from your side.
     */
    fun threatStory(fen: String, t: com.chesscoachy.engine.Threat): String {
        val them = Rules.sideToMove(fen).opposite.label
        val nullFen = Rules.nullMoveFen(fen) ?: return t.san
        val moves = Rules.parseSanLine(nullFen, t.line.joinToString(" ")) ?: listOf(t.move)
        val story = narrate(nullFen, moves.take(4), theirs = true)
        val forcing = Rules.isCapture(nullFen, t.move) || Rules.givesCheck(nullFen, t.move)
        return if (t.isReal) "If you ignore it, $them plays ${t.san} next move — ${t.severity.lowercase()}:\n$story"
        else if (!forcing) "Imagine it were $them's move: none of their captures or checks wins anything — their best move would be a quiet one (${t.san}). " +
            "A real threat wins material (1.5+ pawns) or mates — so you don't need to defend; use your move."
        else "Imagine it were $them's move: their most dangerous try is ${t.san}, and it doesn't work:\n$story\n" +
            "Stockfish: that's only ${"%.1f".format(t.gain.coerceAtLeast(0) / 100.0)} pawns better for them than a normal move. A real threat wins material (1.5+ pawns) or mates — so you don't need to defend; use your move."
    }

    private val personSwap = mapOf("you" to "they", "they" to "you", "You" to "They", "They" to "You", "your" to "their", "their" to "your", "Your" to "Their", "Their" to "Your")
    private fun swapPerson(t: String) = Regex("\\b(you|they|You|They|your|their|Your|Their)\\b").replace(t) { personSwap.getValue(it.value) }

    /** [verifiedWin]: the line is known to win (verified puzzle / engine), so we may say so. */
    fun summary(startFen: String, moves: List<Mv>, solver: PColor = Rules.sideToMove(startFen), verifiedWin: Boolean = false): String {
        val end = Rules.playAll(startFen, moves) ?: return ""
        if (Rules.isCheckmate(end)) return "Result: checkmate."
        val before = balance(Pos.fromFen(startFen), solver)
        val after = balance(Pos.fromFen(end), solver)
        val d = after - before
        return when {
            d >= 1 -> "Result: you come out ${d} point${if (d > 1) "s" else ""} of material ahead (${wonText(startFen, end, solver)})."
            d == 0 -> if (verifiedWin) "Result: material is level, but your position is now winning (engine-verified)." else "Result: material is level — nothing is won in this line."
            else -> "Result: you gave ${-d} point${if (d < -1) "s" else ""} of material" + if (verifiedWin) " for a winning attack (engine-verified)." else "."
        }
    }

    private fun balance(p: Pos, me: PColor): Int =
        p.pieces(me).sumOf { pts(p[it]!!.kind) } - p.pieces(me.opposite).sumOf { pts(p[it]!!.kind) }

    private fun wonText(startFen: String, end: String, me: PColor): String {
        val a = Pos.fromFen(startFen); val b = Pos.fromFen(end)
        fun count(p: Pos, c: PColor) = PKind.entries.filter { it != PKind.KING }.associateWith { k -> p.pieces(c, k).size }
        val lostThem = count(a, me.opposite).mapValues { (k, n) -> n - count(b, me.opposite).getValue(k) }.filter { it.value > 0 }
        val diffMe = count(a, me).mapValues { (k, n) -> n - count(b, me).getValue(k) }
        val lostMe = diffMe.filter { it.value > 0 }
        val gainedMe = diffMe.filter { it.value < 0 }.mapValues { -it.value }
        fun list(m: Map<PKind, Int>) = m.entries.sortedByDescending { pts(it.key) }.joinToString(" and ") { (k, n) -> if (n == 1) "a ${k.label}" else "$n ${k.label}s" }
        val parts = mutableListOf<String>()
        if (lostThem.isNotEmpty()) parts += "you won ${list(lostThem)}"
        if (gainedMe.isNotEmpty()) parts += "you promoted to ${list(gainedMe)}"
        val lostReal = lostMe.mapValues { (k, n) -> if (k == PKind.PAWN) n - gainedMe.values.sum() else n }.filter { it.value > 0 }
        if (lostReal.isNotEmpty()) parts += "you gave ${list(lostReal)}"
        return parts.joinToString(", ")
    }

    /** True when the moved piece can now be taken at a loss for us (static exchange). */
    private fun isSacrifice(fenBefore: String, after: String, mv: Mv): Boolean {
        val b = Pos.fromFen(after).board
        val p = b[mv.to] ?: return false
        if (p.kind == PKind.KING) return false
        val before = Pos.fromFen(fenBefore)
        val took = before[mv.to]?.kind?.value ?: if (before[mv.from]?.kind == PKind.PAWN && Sq.file(mv.from) != Sq.file(mv.to)) PKind.PAWN.value else 0
        // A trade (they win back what we took) is not a sacrifice; giving more than we took is.
        return Attacks.see(b, mv.to, p.color.opposite) > took + 50
    }

    private fun attackerMove(fen: String, after: String, mv: Mv): String = attackerFacts(fen, after, mv).joinToString(" ")

    /** The facts about a move, most basic first ("Knight to c7.", "Check: …", "FORK: …"). */
    fun attackerFacts(fen: String, after: String, mv: Mv): List<String> {
        val before = Pos.fromFen(fen); val pos = Pos.fromFen(after)
        val me = before.sideToMove; val them = me.opposite
        val piece = pos[mv.to]!!  // after promotion this is the new piece
        val mover = before[mv.from]!!
        val facts = mutableListOf<String>()

        // What the move does
        val victim = before[mv.to] ?: if (mover.kind == PKind.PAWN && Sq.file(mv.from) != Sq.file(mv.to)) Piece(them, PKind.PAWN) else null
        facts += when {
            mover.kind == PKind.KING && kotlin.math.abs(Sq.file(mv.to) - Sq.file(mv.from)) == 2 -> "Castles: the king goes to safety and the rook joins the game."
            victim != null -> "Takes the ${victim.kind.label} on ${Sq.name(mv.to)}."
            else -> "${mover.kind.label.replaceFirstChar { it.uppercase() }} to ${Sq.name(mv.to)}."
        }
        mv.promo?.let { facts += "The pawn promotes to a ${it.label}!" }

        if (Rules.isCheck(fen)) facts += when {
            mover.kind == PKind.KING -> "It gets the king out of check."
            victim != null -> "It captures the checking piece."
            else -> "It blocks the check."
        } else if (victim == null && mover.kind != PKind.PAWN && mover.kind != PKind.KING && Attacks.see(before.board, mv.from, them) > 0 &&
            Attacks.see(pos.board, mv.to, them) <= 0) facts += "It moves your attacked ${mover.kind.label} to a safe square."

        // Checks and mate
        val kSq = pos.king(them)
        val checkers = Attacks.attackers(pos.board, kSq, me)
        if (Rules.isCheckmate(after)) {
            facts += "CHECKMATE: the king is attacked, every escape square is covered, and the check can't be blocked or captured."
            return facts
        }
        when {
            checkers.size >= 2 -> facts += "DOUBLE CHECK — two pieces give check at once, so only a king move can answer it."
            checkers.size == 1 && checkers[0] != mv.to -> facts += "DISCOVERED CHECK: moving the ${mover.kind.label} unmasked your ${pos[checkers[0]]!!.kind.label} on ${Sq.name(checkers[0])}."
            checkers.size == 1 -> facts += "Check: they must answer it before doing anything else."
        }

        // Targets of the moved piece: king, more valuable pieces, or undefended pieces.
        val targets = Attacks.from(pos.board, mv.to, piece).filter { t ->
            val p = pos[t] ?: return@filter false
            p.color == them && p.kind != PKind.PAWN &&
                (p.kind == PKind.KING || pts(p.kind) > pts(piece.kind) || Attacks.attackers(pos.board, t, them).isEmpty())
        }
        if (targets.size >= 2) {
            facts += "FORK: the ${piece.kind.label} attacks " + targets.joinToString(" and ") { if (pos[it]!!.kind == PKind.KING) "the king" else "the ${name(pos[it]!!, it)}" } +
                " at the same time — they can't save everything."
        } else if (targets.size == 1 && pos[targets[0]]!!.kind != PKind.KING) {
            val t = targets[0]
            val why = if (Attacks.attackers(pos.board, t, them).isEmpty()) "undefended" else "worth more than your ${piece.kind.label}"
            facts += "It attacks the ${name(pos[t]!!, t)}, which is $why."
        }

        // Discovered attacks by other pieces whose line was opened.
        val before2 = before.board
        for (s in pos.pieces(me)) {
            if (s == mv.to) continue
            val p = pos[s]!!
            if (!Attacks.isSlider(p.kind)) continue
            val newly = Attacks.from(pos.board, s, p).toSet() - Attacks.from(before2, s, p).toSet()
            val hit = newly.firstOrNull { t -> pos[t]?.let { it.color == them && it.kind != PKind.PAWN && it.kind != PKind.KING && (pts(it.kind) >= 5 || Attacks.attackers(pos.board, t, them).isEmpty()) } == true }
            if (hit != null && checkers.none { it == s }) facts += "DISCOVERED ATTACK: moving the ${mover.kind.label} opened the line for your ${p.kind.label} on ${Sq.name(s)} — it now hits the ${name(pos[hit]!!, hit)}."
        }

        // New pin created by the moved piece (a slider).
        if (Attacks.isSlider(piece.kind)) {
            for ((df, dr) in Attacks.directions(piece.kind)) {
                var f = Sq.file(mv.to) + df; var r = Sq.rank(mv.to) + dr
                var first: Int? = null
                while (f in 0..7 && r in 0..7) {
                    val s = Sq.of(f, r); val p = pos[s]
                    if (p != null) {
                        if (p.color != them) break
                        if (first == null) first = s
                        else {
                            val front = pos[first]!!
                            if (front.kind != PKind.KING && front.kind != PKind.PAWN && (p.kind == PKind.KING || (pts(p.kind) >= 5 && pts(p.kind) > pts(front.kind)))) {
                                facts += if (p.kind == PKind.KING) "PIN: the ${name(front, first)} can't move at all — the king is behind it."
                                else "PIN: if the ${name(front, first)} moves, you take the ${p.kind.label} behind it."
                            }
                            break
                        }
                    }
                    f += df; r += dr
                }
            }
        }

        // Removing the defender
        if (victim != null && before[mv.to] != null) {
            val defended = Attacks.from(before2, mv.to, before[mv.to]!!).filter { t -> before[t]?.let { it.color == them && it.kind != PKind.KING } == true }
            val nowLoose = defended.filter { t -> pos[t] != null && Attacks.isAttacked(pos.board, t, me) && Attacks.attackers(pos.board, t, them).isEmpty() }
            if (nowLoose.isNotEmpty()) facts += "REMOVING THE DEFENDER: that piece was protecting the ${name(pos[nowLoose[0]]!!, nowLoose[0])}, which is now hanging."
        }

        // Sacrifice
        if (isSacrifice(fen, after, mv)) facts += "This is a SACRIFICE: they can take the ${piece.kind.label}, but see what follows."
        return facts
    }

    private fun defenderMove(fen: String, after: String, mv: Mv, wasCheck: Boolean, sacrificeSquare: Int?): String {
        val before = Pos.fromFen(fen)
        val p = before[mv.from]!!
        val victim = before[mv.to]
        val legal = Rules.legalMoves(fen).size
        val facts = mutableListOf<String>()
        when {
            wasCheck && legal == 1 -> facts += "Forced: it's the only legal move."
            wasCheck -> facts += "They must get out of check" + if (p.kind == PKind.KING) " — the king steps away." else "."
            legal == 1 -> facts += "Forced: it's the only legal move."
        }
        when {
            victim != null && mv.to == sacrificeSquare -> facts += "They accept the sacrifice and take the ${victim.kind.label}."
            victim != null -> facts += "They take the ${victim.kind.label} on ${Sq.name(mv.to)}."
            !wasCheck && Attacks.isAttacked(before.board, mv.from, before.sideToMove.opposite) && p.kind != PKind.PAWN ->
                facts += "They move the attacked ${p.kind.label} out of danger."
        }
        if (Rules.isCheck(after)) facts += "Check!"
        if (facts.isEmpty() || facts.all { it == "Check!" }) facts.add(0, "Their best reply (Stockfish's choice).")
        return facts.joinToString(" ")
    }
}
