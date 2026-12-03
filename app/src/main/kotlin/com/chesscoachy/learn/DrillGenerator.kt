package com.chesscoachy.learn

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.PColor
import com.chesscoachy.chess.PKind
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.Sq
import com.chesscoachy.chess.analysis.Attacks
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.chess.analysis.Temperature
import com.chesscoachy.common.Hint
import com.chesscoachy.common.PuzzleHints
import com.chesscoachy.data.content.ContentRepository
import com.chesscoachy.data.content.Puzzle
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.engine.EngineScheduler
import com.chesscoachy.engine.ThreatProbe
import com.chesscoachy.ui.board.Arrow
import com.chesscoachy.ui.board.BoardOverlay
import com.chesscoachy.ui.board.MarkStyle
import com.chesscoachy.ui.board.SquareMark
import com.chesscoachy.ui.theme.Coach
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

enum class QType { TAP_ALL, TAP_ONE, CHOICE, FIND_MOVES, PLAY_LINE }

/** One practice question with everything needed to teach it. */
data class DrillQ(
    val type: QType,
    val fen: String,
    val orientation: PColor,
    val lastMove: Mv?,
    val prompt: String,
    val tip: String,
    val hints: List<Hint>,
    val explanation: String,
    val explainOverlay: BoardOverlay,
    val blindspot: Blindspot,
    val preOverlay: BoardOverlay = BoardOverlay.EMPTY,
    val squares: Set<Int> = emptySet(),
    val options: List<String> = emptyList(),
    val correct: Int = -1,
    val moves: Set<Mv> = emptySet(),
    /** FIND_MOVES: true = find all of [moves], false = any one of them. */
    val needAll: Boolean = true,
    val solution: List<Mv> = emptyList(),
    val puzzle: Puzzle? = null,
)

@Singleton
class DrillGenerator @Inject constructor(
    private val content: ContentRepository,
    private val scheduler: EngineScheduler,
    private val threatProbe: ThreatProbe,
) {
    private var positions: List<Puzzle> = emptyList()
    private var allPuzzles: List<Puzzle> = emptyList()
    /** Quiet-ish positions from real opening lines (prefixes of book lines and structures). */
    private var openingFens: List<String> = emptyList()
    /** Engine-verified quiet middlegames: the only source for plan questions. */
    private var quietFens: List<String> = emptyList()

    /** Search depth for every engine judgement. The offline bank builder raises it to 20. */
    internal var depth = 13
    /** Depth for explanation lines only (the verdicts themselves use [depth]). */
    private val textDepth get() = minOf(depth, 14)

    /** Runs [block] at a shallow depth: a cheap pre-filter before the deep, deciding search. */
    private suspend fun <T> shallow(block: suspend () -> T): T {
        val d = depth; depth = minOf(d, 12)
        try { return block() } finally { depth = d }
    }

    private suspend fun load() {
        if (positions.isNotEmpty()) return
        positions = content.scanPositions() + content.funnelPositions()
        quietFens = runCatching { content.quietPositions().map { it.fen } }.getOrDefault(emptyList())
        allPuzzles = content.dailyPool() + content.woodpeckerSets().flatMap { it.puzzles } + content.funnelPositions() + content.scanPositions()
        val lines = com.chesscoachy.engine.OpeningBook.allLines + content.structures().flatMap { l -> l.positions.map { it.moves } }
        openingFens = lines.flatMap { line ->
            val moves = Rules.parseSanLine(com.chesscoachy.chess.START_FEN, line) ?: return@flatMap emptyList()
            (4..moves.size).mapNotNull { n -> Rules.playAll(com.chesscoachy.chess.START_FEN, moves.take(n)) }
        }.distinct()
    }

    private var bank: Map<String, List<DrillBank.Entry>>? = null
    private val recent = ArrayDeque<String>()
    /** Set by the offline bank builder so it generates fresh questions instead of reading the bank. */
    internal var useBank = true

    private suspend fun bankFor(kind: DrillKind): List<DrillBank.Entry> {
        if (bank == null) bank = runCatching { content.text("drill_bank.json")?.let(DrillBank::parse) }.getOrNull().orEmpty().groupBy { it.kind }
        return bank!![kind.name].orEmpty()
    }

    suspend fun next(kind: DrillKind, rating: Int): DrillQ = withContext(Dispatchers.Default) {
        if (useBank && kind in DrillBank.KINDS) {
            val pool = bankFor(kind)
            if (pool.isNotEmpty()) {
                val e = pool.filter { (it.fen + it.prompt) !in recent }.ifEmpty { pool }.random()
                recent.addLast(e.fen + e.prompt); while (recent.size > 40) recent.removeFirst()
                return@withContext with(DrillBank) { e.toDrill() }
            }
        }
        load()
        repeat(60) {
            runCatching { make(kind, rating) }.getOrNull()?.let { return@withContext it }
        }
        // Fallback that always exists: a board-vision question.
        var q: DrillQ? = null
        while (q == null) q = runCatching { make(DrillKind.VISION, rating) }.getOrNull()
        q
    }

    private fun pickPosition(): Puzzle = positions.random()

    /** Engine score (cp, side-to-move POV) of the best move, plus its line. */
    internal suspend fun best(fen: String) = scheduler.analyze(fen, depth = depth)

    /** Engine score for [fen]'s side to move after being forced to play [mv]. */
    private suspend fun scoreOf(fen: String, mv: Mv): Int? =
        runCatching { scheduler.run { it.analyze(fen, depth = depth, searchMoves = listOf(mv.uci)) }.best?.score }.getOrNull()

    /** Opponent's best line after [mv], in SAN starting with [mv]. */
    private suspend fun lineAfter(fen: String, mv: Mv, plies: Int = 4): String {
        val after = Rules.play(fen, mv) ?: return ""
        val pv = runCatching { scheduler.analyze(after, depth = textDepth).best?.pv }.getOrNull().orEmpty().take(plies).map(Mv::fromUci)
        return Rules.sanLine(fen, listOf(mv) + pv).joinToString(" ")
    }

    /**
     * Engine verdict on an enemy piece that "looks free" by counting. Compares like with like:
     * the best way to CAPTURE it versus the best move that does NOT capture it.
     *  WIN      — the best capture is ≥ 1.5 pawns better than any other move (take it!)
     *  POISONED — every capture is ≥ 1.5 pawns WORSE than not capturing (leave it!)
     * Anything in between is ambiguous and never used for teaching.
     */
    internal enum class TargetVerdict { WIN, POISONED }

    internal data class TargetJudgement(
        val verdict: TargetVerdict?,
        val bestCapture: Mv?,
        val bestCaptureScore: Int,
        val bestOtherScore: Int,
        val captureScores: Map<Mv, Int>,
    )

    internal suspend fun judgeTarget(fen: String, square: Int): TargetJudgement {
        val legal = Rules.legalMoves(fen)
        val caps = legal.filter { it.to == square }
        val others = legal.filter { it.to != square }
        val capScores = caps.associateWith { scoreOf(fen, it) ?: -99999 }
        val bestCap = capScores.maxByOrNull { it.value }
        val other = if (others.isEmpty()) -99999 else runCatching {
            scheduler.run { e -> e.analyze(fen, depth = depth, searchMoves = others.map { it.uci }) }.best?.score
        }.getOrNull() ?: return TargetJudgement(null, null, 0, 0, capScores)
        val bc = bestCap?.value ?: -99999
        val verdict = when {
            bestCap != null && bc >= other + 150 -> TargetVerdict.WIN
            bestCap != null && bc <= other - 150 -> TargetVerdict.POISONED
            else -> null
        }
        return TargetJudgement(verdict, bestCap?.key, bc, other, capScores)
    }

    /**
     * The Recheck spelled out: after [mv], what are THEIR captures and checks, and what
     * happens after each (engine line)? Answers "but then they take my queen!" directly.
     */
    private suspend fun recheck(fen: String, mv: Mv): String {
        val after = Rules.play(fen, mv) ?: return ""
        val replies = Rules.legalMoves(after).filter { Rules.isCapture(after, it) || Rules.givesCheck(after, it) }
        if (replies.isEmpty()) return "After ${Rules.san(fen, mv)} they have no captures or checks."
        val scored = shallow { replies.map { r -> r to (scoreOf(after, r) ?: -99999) } }.sortedByDescending { it.second }.take(2)
        val parts = mutableListOf<String>()
        for ((r, _) in scored) {
            val afterR = Rules.play(after, r) ?: continue
            val cont = runCatching { scheduler.analyze(afterR, depth = textDepth).best?.pv }.getOrNull().orEmpty().take(2).map(Mv::fromUci)
            parts += Rules.sanLine(after, listOf(r) + cont).joinToString(" ")
        }
        return "Recheck — their forcing replies after ${Rules.san(fen, mv)}: " + parts.joinToString("; ") + "."
    }

    private suspend fun poisonedQ(fen: String, me: PColor, last: Mv?, capture: Mv, bestSan: String?): DrillQ {
        val pos = Pos.fromFen(fen)
        val victim = pos[capture.to]
        val san = Rules.san(fen, capture)
        val (ov, counting) = Explain.attackersDefenders(fen, capture.to)
        val refutation = lineAfter(fen, capture)
        return DrillQ(
            QType.CHOICE, fen, me, last,
            "Their ${victim?.kind?.label ?: "piece"} on ${Sq.name(capture.to)} LOOKS free. Should you play $san?",
            "Counting attackers and defenders is step one. Step two (Recheck): what does your capture UNCOVER? Which lines open, which of your pieces stop defending something, and what are THEIR checks afterwards?",
            listOf(
                Hint("Imagine $san played. Which file, rank or diagonal did your capturing piece just leave?"),
                Hint("Look at their checks after $san — especially along the line your piece used to block."),
            ),
            "Poisoned! $counting But every way of taking it is worse than not taking it (engine-checked). Refutation: $refutation. Find what your capture changed — a line it opened, a piece it stopped defending, or a check it allowed. " +
                (bestSan?.let { "The strong move was $it. " } ?: "") + "Never take 'free' material without the Recheck.",
            ov, Blindspot.NO_BLUNDER_CHECK,
            preOverlay = BoardOverlay(arrows = listOf(Arrow(capture.from, capture.to, Coach.Forcing))),
            options = listOf("Yes, take it", "No — it's poisoned"), correct = 1,
        )
    }

    private fun themed(themes: Set<String>, rating: Int, maxMoves: Int = 6): Puzzle? {
        val pool = allPuzzles.filter { p -> p.themes.any { it in themes } && p.moves.size <= maxMoves }
        val near = pool.filter { it.rating in (rating - 350)..(rating + 250) }
        return (near.ifEmpty { pool }).randomOrNull()
    }

    internal suspend fun make(kind: DrillKind, rating: Int): DrillQ? {
        load()
        val p = pickPosition()
        // Plan questions only make sense when there is no tactic: use quiet positions for them.
        val planKind = kind in setOf(DrillKind.WORST_PIECE, DrillKind.PAWN_BREAK, DrillKind.GOLDEN)
        val fen = if (planKind) (quietFens.randomOrNull() ?: return null) else p.startFen
        val me = Rules.sideToMove(fen)
        val them = me.opposite
        val pos = Pos.fromFen(fen)
        val last = if (planKind) null else p.setupMove
        return when (kind) {
            DrillKind.VISION -> {
                val candidates = pos.pieces(me).filter { pos[it]!!.kind in setOf(PKind.KNIGHT, PKind.BISHOP, PKind.ROOK, PKind.QUEEN) }
                    .filter { Attacks.from(pos.board, it).size in 3..11 }
                val sq = candidates.randomOrNull() ?: return null
                val piece = pos[sq]!!
                val targets = Attacks.from(pos.board, sq).toSet()
                val (ov, txt) = Explain.attacks(fen, sq)
                val rule = when (piece.kind) {
                    PKind.KNIGHT -> "Knights jump in an L (2+1) and ignore pieces in between."
                    PKind.BISHOP -> "Bishops slide diagonally until they hit a piece; that square counts too."
                    PKind.ROOK -> "Rooks slide along ranks and files until they hit a piece; that square counts too."
                    else -> "The queen slides like a rook AND a bishop: 8 directions, each until it hits a piece."
                }
                DrillQ(
                    QType.TAP_ALL, fen, me, last,
                    "Tap EVERY square the ringed ${piece.kind.label} attacks (${targets.size} squares, including squares with pieces on them).",
                    rule, listOf(
                        Hint("Go one direction at a time. ${rule}"),
                        Hint("Here are half of them.", BoardOverlay(marks = targets.shuffled().take(targets.size / 2).map { SquareMark(it, Coach.Forcing, MarkStyle.DOT) })),
                    ),
                    txt, ov, Blindspot.LOOSE_PIECES,
                    preOverlay = BoardOverlay(marks = listOf(SquareMark(sq, Coach.Golden, MarkStyle.RING))),
                    squares = targets,
                )
            }
            DrillKind.COUNT -> {
                val targets = (0..63).filter { s -> pos[s]?.let { it.kind != PKind.KING && it.kind != PKind.PAWN } == true && Attacks.isAttacked(pos.board, s, pos[s]!!.color.opposite) }
                val sq = targets.randomOrNull() ?: return null
                val piece = pos[sq]!!
                val att = Attacks.attackers(pos.board, sq, piece.color.opposite).size
                val def = Attacks.attackers(pos.board, sq, piece.color).size
                val see = Attacks.see(pos.board, sq, piece.color.opposite)
                val (ov, txt) = Explain.attackersDefenders(fen, sq)
                val ring = BoardOverlay(marks = listOf(SquareMark(sq, Coach.Tense, MarkStyle.RING)))
                val tip = "Trace every line INTO the ringed square: diagonals (bishops, queen, pawns), straight lines (rooks, queen), L-jumps (knights), and the king next to it."
                when ((0..1).random()) {
                    0 -> DrillQ(QType.CHOICE, fen, me, last, "How many times is the ringed ${piece.color.label} ${piece.kind.label} ATTACKED by the enemy?", tip,
                        listOf(Hint("Count only ${piece.color.opposite.label} pieces. Start with the knights, then the long-range pieces, then pawns.")),
                        txt, ov, Blindspot.LOOSE_PIECES, preOverlay = ring, options = listOf("1", "2", "3+"), correct = (att - 1).coerceIn(0, 2))
                    1 -> DrillQ(QType.CHOICE, fen, me, last, "How many times is the ringed ${piece.color.label} ${piece.kind.label} DEFENDED by its own pieces?", tip,
                        listOf(Hint("Count only ${piece.color.label} pieces that could recapture on that square.")),
                        txt, ov, Blindspot.LOOSE_PIECES, preOverlay = ring, options = listOf("0", "1", "2", "3+"), correct = def.coerceAtMost(3))
                    else -> DrillQ(QType.CHOICE, fen, me, last, "Can the ringed ${piece.color.label} ${piece.kind.label} be WON by capturing it?", tip,
                        listOf(Hint("Compare: number of attackers vs defenders, and is any attacker cheaper than the piece?")),
                        txt, ov, Blindspot.LOOSE_PIECES, preOverlay = ring, options = listOf("Yes, it can be won", "No, it's safe"), correct = if (see > 0) 0 else 1)
                }
            }
            DrillKind.LOOSE -> {
                val r = BoardAnalyzer.analyze(fen)
                val loose = r.practicalLoose
                if (loose.isEmpty() || loose.size > 4) return null
                val w = loose.count { it.color == PColor.WHITE }
                DrillQ(
                    QType.TAP_ALL, fen, me, last,
                    "Tap EVERY undefended piece on the board — both colours, not pawns, not kings (${loose.size}).",
                    "For each piece ask: 'If it were captured, could its own side take back?' If not, it is loose.",
                    listOf(
                        Hint("$w white and ${loose.size - w} black."),
                        Hint("One of them is ringed.", BoardOverlay(marks = listOf(SquareMark(loose.random().square, Coach.Loose, MarkStyle.RING)))),
                    ),
                    "Loose: " + loose.joinToString { "${it.color.label} ${it.label}" } + ". Loose pieces are the targets of forks and double attacks — LPDO!",
                    BoardOverlay(marks = loose.map { SquareMark(it.square, Coach.Loose, MarkStyle.RING) }),
                    Blindspot.LOOSE_PIECES, squares = loose.map { it.square }.toSet(),
                )
            }
            DrillKind.HANGING -> {
                val r = BoardAnalyzer.analyze(fen)
                val t = r.enPriseOf(them).filter { it.gain >= 200 }.firstOrNull() ?: return null
                if (depth > 13 && shallow { judgeTarget(fen, t.piece.square) }.verdict == null) return null
                val j = judgeTarget(fen, t.piece.square)
                val bestRoot = runCatching { best(fen) }.getOrNull()
                val bestSan = bestRoot?.bestMove?.let { runCatching { Rules.san(fen, Mv.fromUci(it)) }.getOrNull() }
                when (j.verdict) {
                    TargetVerdict.POISONED -> if (Math.random() < 0.35) poisonedQ(fen, me, last, j.captureScores.maxBy { it.value }.key, bestSan) else null
                    TargetVerdict.WIN -> {
                        val cap = j.bestCapture!!
                        val (ov, txt) = Explain.attackersDefenders(fen, t.piece.square)
                        val capSan = Rules.san(fen, cap)
                        val worse = j.captureScores.filter { it.key != cap && j.bestCaptureScore - it.value >= 150 }.keys
                        val pieceNote = if (worse.isNotEmpty()) " Take it with the RIGHT piece: $capSan! (" + worse.joinToString { Rules.san(fen, it) } + "? wins less — " +
                            "always ask which capture keeps the most pressure.)" else ""
                        DrillQ(
                            QType.TAP_ONE, fen, me, last,
                            "One of ${them.label}'s pieces can be captured at a profit (you come out ahead even after they recapture). Tap that piece.",
                            "Check their pieces one by one: is it attacked by you? Is it defended? Is your attacker cheaper than it? Then Recheck: does taking it open anything for them?",
                            listOf(
                                Hint("Look at your ${t.attackers.mapNotNull { pos[it]?.kind?.label }.distinct().joinToString(" / ")} — what does it attack?"),
                                Hint("Your attacker is ringed.", BoardOverlay(marks = t.attackers.map { SquareMark(it, Coach.Forcing, MarkStyle.RING) })),
                            ),
                            "$txt Stockfish: $capSan scores ${"%+.1f".format(j.bestCaptureScore / 100.0)}, the best move that doesn't take it only ${"%+.1f".format(j.bestOtherScore / 100.0)}.$pieceNote ${recheck(fen, cap)}",
                            ov + BoardOverlay(arrows = listOf(Arrow(cap.from, cap.to, Coach.Good)) + worse.map { Arrow(it.from, it.to, Coach.Bad, dashed = true) }),
                            Blindspot.LOOSE_PIECES, squares = setOf(t.piece.square),
                        )
                    }
                    null -> null
                }
            }
            DrillKind.THREAT -> threatQuestion(rating)
            DrillKind.BLUNDER_CHECK -> {
                val legal = Rules.legalMoves(fen)
                val before = BoardAnalyzer.analyze(fen)
                val beforeSquares = before.enPriseOf(me).map { it.piece.square }.toSet()
                val blunders = legal.filter { mv ->
                    if (Rules.isCapture(fen, mv) || Rules.givesCheck(fen, mv)) return@filter false
                    val after = Rules.play(fen, mv) ?: return@filter false
                    BoardAnalyzer.findEnPrise(Pos.fromFen(after).board).any { it.piece.color == me && it.gain >= 250 && it.piece.square !in beforeSquares }
                }
                val a = runCatching { best(fen) }.getOrNull() ?: return null
                val bestScore = a.best?.score ?: return null
                // A "blunder" must really lose ≥ 2 pawns per the engine (not just look en prise).
                val realBlunder = if (blunders.isNotEmpty() && Math.random() < 0.5) {
                    blunders.shuffled().take(3).firstOrNull { m -> scoreOf(fen, m)?.let { bestScore - it >= 200 } == true }
                } else null
                val unsafe = realBlunder != null
                val mv = realBlunder ?: Mv.fromUci(a.bestMove ?: return null)
                val after = Rules.play(fen, mv) ?: return null
                val san = Rules.san(fen, mv)
                val victim = BoardAnalyzer.findEnPrise(Pos.fromFen(after).board).filter { it.piece.color == me }.maxByOrNull { it.gain }
                val explainOv = if (unsafe && victim != null) BoardOverlay(
                    arrows = victim.attackers.map { Arrow(it, victim.piece.square, Coach.Bad) } + Arrow(mv.from, mv.to, Coach.Forcing),
                    marks = listOf(SquareMark(victim.piece.square, Coach.Bad, MarkStyle.RING)),
                ) else BoardOverlay(arrows = listOf(Arrow(mv.from, mv.to, Coach.Good)))
                DrillQ(
                    QType.CHOICE, fen, me, last,
                    "Candidate move: $san (arrow). Do the RECHECK — after it, can ${them.label} win material with a capture or check?",
                    "Picture the board after $san. Then list every capture and check ${them.label} would have. Does any of them win material?",
                    listOf(Hint("After $san, look at the square the piece lands on AND the squares it stopped defending.")),
                    if (unsafe) "Blunder: ${lineAfter(fen, mv)}" + (victim?.let { " — ${them.label} wins your ${it.piece.label}." } ?: ".")
                    else "Safe: this is the engine's choice; after $san none of their checks or captures wins material.",
                    explainOv, Blindspot.NO_BLUNDER_CHECK,
                    preOverlay = BoardOverlay(arrows = listOf(Arrow(mv.from, mv.to, Coach.Forcing))),
                    options = listOf("Safe — nothing is lost", "Blunder — it loses material"), correct = if (unsafe) 1 else 0,
                )
            }
            DrillKind.CHECKS -> {
                val r = BoardAnalyzer.analyze(fen)
                if (r.checks.size !in 2..5) return null
                val kinds = r.checks.mapNotNull { pos[it.mv.from]?.kind?.label }.distinct()
                DrillQ(
                    QType.FIND_MOVES, fen, me, last,
                    "Find ALL ${r.checks.size} checks. Play each one on the board (it won't be executed).",
                    "Go piece by piece: queen, rooks, bishops, knights, pawns. Which can reach a square that attacks the enemy king? Even bad checks count.",
                    listOf(
                        Hint("Checks come from your ${kinds.joinToString(" and ")}."),
                        Hint("One of them is shown.", BoardOverlay(arrows = listOf(r.checks.random().mv.let { Arrow(it.from, it.to, Coach.Forcing) }))),
                    ),
                    "All checks: " + r.checks.joinToString { it.san } + (if (r.mateInOne.isNotEmpty()) ". One of them is MATE!" else ".") + " Listing them all takes 3 seconds once it's a habit.",
                    BoardOverlay(arrows = r.checks.map { Arrow(it.mv.from, it.mv.to, Coach.Forcing) }),
                    Blindspot.MISSED_FORCING, moves = r.checks.map { it.mv }.toSet(),
                )
            }
            DrillKind.WINNING_CAPTURE -> {
                val r = BoardAnalyzer.analyze(fen)
                val targets = r.captures.filter { it.see >= 200 }.map { it.mv.to }.distinct().take(2)
                if (targets.isEmpty()) return null
                if (depth > 13 && targets.none { shallow { judgeTarget(fen, it) }.verdict != null }) return null
                val judged = targets.map { it to judgeTarget(fen, it) }
                val win = judged.firstOrNull { it.second.verdict == TargetVerdict.WIN }
                if (win == null) {
                    val poisoned = judged.firstOrNull { it.second.verdict == TargetVerdict.POISONED } ?: return null
                    if (Math.random() >= 0.35) return null
                    val bestSan = runCatching { best(fen).bestMove?.let { Rules.san(fen, Mv.fromUci(it)) } }.getOrNull()
                    return poisonedQ(fen, me, last, poisoned.second.captureScores.maxBy { it.value }.key, bestSan)
                }
                val j = win.second
                // Accept every capture of that piece that is (nearly) as good as the best one.
                val good = j.captureScores.filter { j.bestCaptureScore - it.value <= 25 }.keys
                val worse = j.captureScores.filter { j.bestCaptureScore - it.value > 150 }.keys
                val cap = j.bestCapture!!
                DrillQ(
                    QType.FIND_MOVES, fen, me, last,
                    "Play the capture that WINS material (make the move on the board).",
                    "For each capture, count: what you take minus what you lose if they take back. Choose the capturing piece carefully. Then Recheck: what can they capture or check afterwards?",
                    listOf(
                        Hint("The target is their ${pos[win.first]?.kind?.label ?: "piece"}."),
                        Hint("The target is ringed.", BoardOverlay(marks = listOf(SquareMark(win.first, Coach.Bad, MarkStyle.RING)))),
                    ),
                    "Stockfish: ${good.joinToString { Rules.san(fen, it) }} wins (${"%+.1f".format(j.bestCaptureScore / 100.0)} vs ${"%+.1f".format(j.bestOtherScore / 100.0)} without taking). " +
                        (if (worse.isNotEmpty()) "Taking with the wrong piece (" + worse.joinToString { Rules.san(fen, it) } + "?) wins much less. " else "") + recheck(fen, cap),
                    BoardOverlay(arrows = good.map { Arrow(it.from, it.to, Coach.Good) } + worse.map { Arrow(it.from, it.to, Coach.Bad, dashed = true) }),
                    Blindspot.LOOSE_PIECES, moves = good.toSet(), needAll = false,
                )
            }
            DrillKind.MATE_IN_1 -> puzzleQ(themed(setOf("mateIn1"), rating, 2) ?: return null, "Checkmate in ONE move.",
                "Look at every check. Mate = check + no escape squares + no block + no capture.", Blindspot.KING_SAFETY)
            DrillKind.FORK -> puzzleQ(themed(setOf("fork"), rating) ?: return null, "Find the FORK.",
                "Find two targets (king, queen, rooks, loose pieces), then the square that attacks both.", Blindspot.MISSED_FORCING)
            DrillKind.PIN_SKEWER -> puzzleQ(themed(setOf("pin", "skewer"), rating) ?: return null, "Use the PIN or SKEWER.",
                "Look along lines (files, ranks, diagonals) for two enemy pieces in a row, especially king or queen.", Blindspot.MISSED_FORCING)
            DrillKind.DISCOVERED -> puzzleQ(themed(setOf("discoveredAttack", "doubleCheck"), rating) ?: return null, "Find the DISCOVERED attack.",
                "Find your long-range piece aimed at a target with one of your own pieces in the way. Move that piece with a threat.", Blindspot.MISSED_FORCING)
            DrillKind.MATE_PATTERNS -> puzzleQ(themed(setOf("mateIn2", "backRankMate", "smotheredMate", "arabianMate", "hookMate", "anastasiaMate"), rating) ?: return null,
                "Deliver MATE.", "Checks first. Which check leaves the king with only one reply — and then mate?", Blindspot.KING_SAFETY)
            DrillKind.WORST_PIECE -> {
                val r = BoardAnalyzer.analyze(fen)
                val mine = r.activity.filter { it.piece.color == me }.sortedBy { it.score }
                if (mine.size < 3) return null
                val worst2 = mine.take(2).map { it.piece.square }.toSet()
                if (depth > 13) {  // cheap shallow pre-filter before the deep search
                    val quick = runCatching { scheduler.analyze(fen, depth = 11) }.getOrNull()?.best?.move?.let(Mv::fromUci) ?: return null
                    if (quick.from !in worst2) return null
                }
                val top3 = runCatching { scheduler.analyze(fen, depth = depth, multiPv = 3) }.getOrNull() ?: return null
                val bestMv = top3.best?.move?.let(Mv::fromUci) ?: return null
                // Only ask when Stockfish's best move is a QUIET move of one of the two least active
                // pieces that really gives it more squares: then "worst piece" and "best move" agree.
                val ans = mine.take(2).firstOrNull { it.piece.square == bestMv.from } ?: return null
                if (Rules.isCapture(fen, bestMv) || Rules.givesCheck(fen, bestMv)) return null
                if (top3.lines.size >= 2 && top3.onlyMoveGap >= 100) return null
                val afterMob = Rules.play(fen, bestMv)?.let { af ->
                    BoardAnalyzer.analyze(af).activity.firstOrNull { it.piece.square == bestMv.to }?.mobility
                } ?: return null
                if (afterMob <= ans.mobility) return null
                val bestSan = Rules.san(fen, bestMv)
                val tops = top3.lines.mapNotNull { l -> l.move?.let { "${Rules.san(fen, Mv.fromUci(it))} (${"%+.1f".format(l.score / 100.0)})" } }
                DrillQ(
                    QType.TAP_ONE, fen, me, last,
                    "Which of your pieces is WORST placed and should move first? Tap it (knights, bishops, rooks, queen).",
                    "Count each piece's safe squares. Typical culprits: knight on the rim, bishop blocked by its own pawns, undeveloped piece, rook behind its own pawn.",
                    listOf(
                        Hint("It has only ${ans.mobility} safe square(s)."),
                        Hint("It is your ${ans.piece.kind.label}."),
                    ),
                    "Your ${ans.piece.label} is the worst piece (${ans.mobility} safe squares${if (ans.reasons.isNotEmpty()) ", " + ans.reasons.joinToString() else ""}). " +
                        "Stockfish's best move is $bestSan — it improves exactly that piece (${ans.mobility} → $afterMob safe squares). Top moves (your view): ${tops.joinToString()}. " +
                        "In quiet positions the plan is simple: find your worst piece and give it a better square.",
                    BoardOverlay(marks = listOf(SquareMark(ans.piece.square, Coach.Worst, MarkStyle.CORNER)), arrows = listOf(Arrow(bestMv.from, bestMv.to, Coach.Good))),
                    Blindspot.PASSIVE_PLAN, squares = setOf(ans.piece.square),
                )
            }
            DrillKind.PAWN_BREAK -> {
                val r = BoardAnalyzer.analyze(fen)
                val br = r.pawnBreaks.getValue(me)
                if (br.isEmpty() || br.size > 4) return null
                if (depth > 13) {  // cheap shallow pre-filter before the deep search
                    val quick = runCatching { scheduler.analyze(fen, depth = 11, multiPv = 3) }.getOrNull() ?: return null
                    if (quick.lines.none { l -> br.any { it.mv.uci == l.move } }) return null
                }
                val top3 = runCatching { scheduler.analyze(fen, depth = depth, multiPv = 3) }.getOrNull() ?: return null
                val bestScore = top3.best?.score ?: return null
                val topMoves = top3.lines.mapNotNull { it.move?.let(Mv::fromUci) }
                val judged = br.map { it to (scoreOf(fen, it.mv) ?: return null) }
                val good = judged.filter { (b, sc) -> b.mv in topMoves && bestScore - sc <= 25 }.map { it.first }
                val bad = judged.filter { bestScore - it.second >= 150 }
                // Every break must be clearly good or clearly bad — no grey zone, no ambiguity.
                if (good.isEmpty() || good.size + bad.size != judged.size) return null
                if (good.map { it.mv.from }.toSet().size != good.size) return null
                val tops = top3.lines.mapNotNull { l -> l.move?.let { "${Rules.san(fen, Mv.fromUci(it))} (${"%+.1f".format(l.score / 100.0)})" } }
                DrillQ(
                    QType.TAP_ONE, fen, me, last,
                    "PAWN BREAK: one of your pawns should step forward to attack an enemy pawn. Tap the pawn Stockfish would push.",
                    "A pawn break is a pawn push (not a capture) that attacks an enemy pawn and opens lines. Find your pawns that can do it, then Recheck: is the push safe?",
                    listOf(
                        Hint("Possible breaks: ${br.joinToString { it.label }}. Only ${if (good.size == 1) "one is" else "${good.size} are"} good."),
                        Hint("Look on the ${Sq.fileName(Sq.file(good.first().mv.from))}-file."),
                    ),
                    good.joinToString("\n") { "${it.label}: ${it.note}. It is one of Stockfish's top moves." } +
                        (if (bad.isNotEmpty()) "\nAvoid: " + bad.joinToString { "${it.first.label} (loses ${"%.1f".format((bestScore - it.second) / 100.0)} pawns)" } + "." else "") +
                        "\nStockfish's top moves (your view): ${tops.joinToString()}." +
                        "\nBreaks open lines for your rooks and bishops.",
                    BoardOverlay(arrows = good.map { Arrow(it.mv.from, it.mv.to, Coach.Break) } + bad.map { Arrow(it.first.mv.from, it.first.mv.to, Coach.Bad, dashed = true) }),
                    Blindspot.PASSIVE_PLAN, squares = good.map { it.mv.from }.toSet(),
                )
            }
            DrillKind.GOLDEN -> {
                val r = BoardAnalyzer.analyze(fen)
                val g = r.goldenSquares.getValue(me)
                if (g.isEmpty()) return null
                DrillQ(
                    QType.TAP_ONE, fen, me, last,
                    "Tap a GOLDEN square for your pieces (enemy half, protected by your pawn, never attackable by their pawns).",
                    "Look in the enemy half for squares your pawns protect. Then check: can any enemy pawn ever attack it?",
                    listOf(Hint("Look on the ${Sq.fileName(Sq.file(g.first()))}-file.")),
                    "Golden squares: " + g.joinToString { Sq.name(it) } + ". A knight there can never be chased away by a pawn.",
                    BoardOverlay(marks = g.map { SquareMark(it, Coach.Golden, MarkStyle.FILL) }),
                    Blindspot.PASSIVE_PLAN, squares = g.toSet(),
                )
            }
            DrillKind.TEMPERATURE -> {
                // Pick the answer first (balanced), then find a position whose ENGINE-checked
                // temperature matches: Stockfish's MultiPV gap and a null-move threat probe decide.
                val want = Temperature.entries.random()
                val pool = if (want == Temperature.CRITICAL) positions.shuffled().take(6).map { it.startFen to it.setupMove }
                    else (quietFens.shuffled().take(5) + openingFens.shuffled().take(3)).map { it to null }
                for ((tf, tl) in pool) {
                    val rep = BoardAnalyzer.analyze(tf)
                    if (want != Temperature.CRITICAL && rep.temperature == Temperature.CRITICAL) continue
                    if (depth > 13) {
                        val qa = runCatching { scheduler.analyze(tf, depth = 11, multiPv = 2) }.getOrNull() ?: continue
                        if (com.chesscoachy.coach.ThoughtProcessCoach.refineTemperature(rep, qa, null).first != want && want != Temperature.CRITICAL) continue
                    }
                    val a = runCatching { scheduler.analyze(tf, depth = depth, multiPv = 2) }.getOrNull() ?: continue
                    val th = runCatching { threatProbe.probe(tf, depth = depth - 2) }.getOrNull()
                    if (a.lines.size >= 2 && (a.onlyMoveGap in 100..200 || a.onlyMoveGap in 30..70)) continue
                    if (th != null && th.mateIn == null && th.gain in 180..320) continue
                    val (temp, reasons) = com.chesscoachy.coach.ThoughtProcessCoach.refineTemperature(rep, a, th)
                    if (temp != want) continue
                    val side = Rules.sideToMove(tf)
                    return DrillQ(
                        QType.CHOICE, tf, side, tl,
                        "Thermometer: how much thinking does this position deserve for ${side.label}?",
                        "CALM = nothing touches, no threats. TENSE = pieces in contact, pins, checks — but several moves are fine. CRITICAL = one move matters much more than the others: a tactic, a big threat, or an only-move.",
                        listOf(Hint("Run R and D: is there a real threat against you? Is there a forcing move that wins?")),
                        "${temp.label.uppercase()}: " + reasons.joinToString("; ") + ". " + temp.budgetHint +
                            " (Engine: best ${a.best?.move?.let { Rules.san(tf, Mv.fromUci(it)) } ?: "?"}, next best ${a.onlyMoveGap / 100.0} pawns worse.)",
                        BoardOverlay(arrows = listOfNotNull(th?.takeIf { it.isReal }?.let { Arrow(it.move.from, it.move.to, Coach.Threat, dashed = true) },
                            a.best?.move?.let { Mv.fromUci(it) }?.let { Arrow(it.from, it.to, Coach.Good) })),
                        Blindspot.TIME_SINK, options = Temperature.entries.map { it.label }, correct = temp.ordinal,
                    )
                }
                null
            }
        }
    }

    /** True when [sq] lies strictly between [a] and [b] on one rank, file or diagonal. */
    private fun between(a: Int, b: Int, sq: Int): Boolean {
        val df = Sq.file(b) - Sq.file(a); val dr = Sq.rank(b) - Sq.rank(a)
        if (!(df == 0 || dr == 0 || kotlin.math.abs(df) == kotlin.math.abs(dr))) return false
        val n = maxOf(kotlin.math.abs(df), kotlin.math.abs(dr))
        val sf = Integer.signum(df); val sr = Integer.signum(dr)
        return (1 until n).any { Sq.of(Sq.file(a) + sf * it, Sq.rank(a) + sr * it) == sq }
    }

    /**
     * "What do they want?" Built only from positions where YOU must react (Lichess defensive
     * puzzles) or quiet positions — never from positions where you have a winning shot.
     * A threat is real only per [ThreatProbe] (forcing move clearly better than quiet moves).
     */
    private suspend fun threatQuestion(rating: Int): DrillQ? {
        val curated = runCatching { content.threatPositions() }.getOrDefault(emptyList())
        val pick = curated.filter { it.rating in (rating - 400)..(rating + 300) }.ifEmpty { curated }.randomOrNull() ?: return null
        val before = pick.fen
        val last = Mv.fromUci(pick.moves[0])
        val fen = Rules.play(before, last) ?: return null
        val me = Rules.sideToMove(fen); val them = me.opposite
        val lastSan = Rules.san(before, last)
        val nullFen = Rules.nullMoveFen(fen) ?: return null
        val tm = Mv.fromUci(pick.threat)
        val tSan = Rules.san(nullFen, tm)
        val target = com.chesscoachy.engine.ThreatProbe.describe(nullFen, tm)
        val line = runCatching { scheduler.run { it.analyze(nullFen, depth = textDepth, searchMoves = listOf(tm.uci)) }.best?.pv }.getOrNull()
            .orEmpty().take(4).map(Mv::fromUci).let { Rules.sanLine(nullFen, it) }.joinToString(" ")
        val best = Mv.fromUci(pick.best)
        val bestSan = Rules.san(fen, best)
        val severity = if (pick.gain >= 5000) "It leads to mate or a crushing material win" else if (pick.gain >= 300) "It wins a piece or more" else "It wins material"

        if (Math.random() < 0.3) {
            // Yes/No, balanced: "yes" from this curated threat, "no" from an engine-checked quiet position.
            if (Math.random() < 0.5) {
                val t = com.chesscoachy.engine.Threat(tm, tSan, pick.gain, null, line.split(" "), target)
                return yesNoThreat(fen, me, last, lastSan, t, pick.best)
            }
            val q = quietFens.randomOrNull() ?: return null
            val t = runCatching { threatProbe.probe(q, depth = depth + 1) }.getOrNull() ?: return null
            if (t.isReal || borderline(t)) return null
            return yesNoThreat(q, Rules.sideToMove(q), null, null, t)
        }
        return DrillQ(
            QType.TAP_ONE, fen, me, last,
            "${them.label} just played $lastSan. What does it THREATEN to do next move? Tap the square their piece would move to (or the attacking piece).",
            "Look at the piece that just moved (yellow squares): what does it attack now that it didn't before? Did it open a line for another piece behind it? A threat is a capture, a check or a mate they could play next move.",
            listOf(
                Hint(if (tm.from == last.to) "The threat comes from the piece that just moved." else "The piece that moved opened a line for another of their pieces."),
                Hint("The attacking piece is ringed.", BoardOverlay(marks = listOf(SquareMark(tm.from, Coach.Threat, MarkStyle.RING)))),
            ),
            "Threat: $tSan — it $target. $severity. Line if you ignore it: $line. " +
                "Your best answer is $bestSan — it deals with the threat. (Stockfish-verified at depth 18.)",
            BoardOverlay(arrows = listOf(Arrow(tm.from, tm.to, Coach.Threat), Arrow(best.from, best.to, Coach.Good))),
            Blindspot.IGNORED_THREAT, squares = setOf(tm.from, tm.to),
        )
    }

    /** Too close to the 1.5-pawn line to be a fair yes/no question. */
    private fun borderline(t: com.chesscoachy.engine.Threat): Boolean =
        !((t.mateIn ?: 0) > 0) && t.gain in 81..219

    private fun yesNoThreat(fen: String, me: PColor, last: Mv?, lastSan: String?, t: com.chesscoachy.engine.Threat, bestUci: String? = null): DrillQ {
        val them = me.opposite
        val bestSan = bestUci?.let { runCatching { Rules.san(fen, Mv.fromUci(it)) }.getOrNull() }
        return DrillQ(
            QType.CHOICE, fen, me, last,
            (lastSan?.let { "${them.label} just played $it. " } ?: "${them.label} has just moved. ") + "Do they threaten anything REAL next move (win material or mate)?",
            "A real threat is a capture, check or mate that wins something. Check what their pieces attack: is any of your pieces attacked more times than defended, or attacked by something cheaper? Is your king exposed?",
            listOf(Hint("Count attackers and defenders on each of your pieces that they attack.")),
            if (t.isReal) "Yes: ${t.san} — it ${t.target}. ${t.severity}. Line: ${t.line.joinToString(" ")}." + (bestSan?.let { " Best answer: $it." } ?: "")
            else "No real threat: none of their captures or checks wins anything (Stockfish: their best try, ${t.san}, is no better than a quiet move). Don't waste a move defending — play your own plan.",
            BoardOverlay(arrows = listOf(Arrow(t.move.from, t.move.to, if (t.isReal) Coach.Threat else Coach.Calm, dashed = !t.isReal))),
            Blindspot.IGNORED_THREAT, options = listOf("Yes, a real threat", "No real threat"), correct = if (t.isReal) 0 else 1,
        )
    }

    private val friendly = mapOf(
        "fork" to "fork", "pin" to "pin", "skewer" to "skewer", "discoveredAttack" to "discovered attack", "doubleCheck" to "double check",
        "deflection" to "deflection", "attraction" to "attraction", "hangingPiece" to "hanging piece", "backRankMate" to "back-rank mate",
        "smotheredMate" to "smothered mate", "mateIn1" to "mate in 1", "mateIn2" to "mate in 2", "sacrifice" to "sacrifice",
        "trappedPiece" to "trapped piece", "intermezzo" to "in-between move", "xRayAttack" to "x-ray",
    )

    private fun puzzleQ(p: Puzzle, prompt: String, tip: String, bs: Blindspot): DrillQ {
        val fen = p.startFen
        val themes = p.themes.mapNotNull { friendly[it] }.distinct()
        return DrillQ(
            QType.PLAY_LINE, fen, Rules.sideToMove(fen), p.setupMove,
            "$prompt (${Rules.sideToMove(fen).label} to move${if (themes.isNotEmpty()) " · themes: " + themes.joinToString() else ""})", tip,
            PuzzleHints.forMove(fen, p.solution.first(), p.themes),
            (if (themes.isNotEmpty()) "Key idea: ${themes.joinToString()}.\n" else "") +
                com.chesscoachy.coach.MoveExplainer.narrate(fen, p.solution, verifiedWin = true) + "\nUse ◀ ▶ to replay it.",
            BoardOverlay(arrows = listOf(Arrow(p.solution.first().from, p.solution.first().to, Coach.Good))),
            bs, solution = p.solution, puzzle = p,
        )
    }
}
