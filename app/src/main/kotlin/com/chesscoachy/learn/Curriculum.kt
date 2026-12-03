package com.chesscoachy.learn

import com.chesscoachy.data.repo.Module
import com.chesscoachy.nav.Routes

/** Practice drills that the app can generate (with exact answers) from real game positions. */
enum class DrillKind {
    VISION, COUNT, LOOSE, HANGING, THREAT, BLUNDER_CHECK, CHECKS, WINNING_CAPTURE,
    MATE_IN_1, FORK, PIN_SKEWER, DISCOVERED, MATE_PATTERNS, WORST_PIECE, PAWN_BREAK, GOLDEN, TEMPERATURE,
}

/** What to draw on a teaching card's board (computed live by the analyzer). */
enum class CardOverlay { NONE, ATTACKS, ATTACKERS_DEFENDERS, LOOSE, EN_PRISE, CHECKS, CAPTURES, PINS, GOLDEN, BREAKS, WORST, KING, ARROWS, TEMPERATURE }

data class TeachCard(
    val title: String,
    val text: String,
    /** SAN moves from the start position, or null when [fen] is given. */
    val line: String? = null,
    val fen: String? = null,
    val overlay: CardOverlay = CardOverlay.NONE,
    /** Square the overlay focuses on (ATTACKS / ATTACKERS_DEFENDERS). */
    val focus: String? = null,
    /** Explicit arrows "e2e4" for ARROWS; dashed if prefixed with "~". */
    val arrows: List<String> = emptyList(),
    /** Squares to ring (always drawn). */
    val rings: List<String> = emptyList(),
    /**
     * Worked example: a real, engine-verified puzzle with one of these Lichess themes is shown
     * and stepped through move by move with a full explanation.
     */
    val example: List<String> = emptyList(),
)

data class Lesson(
    val id: String,
    val title: String,
    val radar: String,
    val goal: String,
    val cards: List<TeachCard>,
    val drill: DrillKind? = null,
    val drillCount: Int = 8,
    /** Lessons that are practised in a full module instead of a drill. */
    val moduleRoute: String? = null,
    val moduleLabel: String? = null,
    val module: Module? = null,
    val moduleReps: Int = 0,
)

data class Stage(val number: Int, val title: String, val subtitle: String, val lessons: List<Lesson>)

/**
 * The coaching curriculum, in the order an International Master would teach a 1000-rated
 * blitz player: first SEE the board, then stop losing material, then win it with forcing moves,
 * then patterns, then plans, then speed under a real clock.
 */
object Curriculum {
    const val PASS_PERCENT = 75

    val stages: List<Stage> = listOf(
        Stage(
            1, "See the board", "Before you can think, you must see. These three skills are the base of everything.",
            listOf(
                Lesson(
                    "vision", "How pieces see the board", "Foundation",
                    "Instantly know every square a piece attacks.",
                    listOf(
                        TeachCard("Why this matters", "Every tactic, every blunder, every threat is about which squares pieces attack. Strong players don't 'calculate' this: they SEE it, like reading words. We train that reading now.", fen = "4k3/8/8/8/4N3/8/8/4K3 w - - 0 1", overlay = CardOverlay.ATTACKS, focus = "e4"),
                        TeachCard("The knight", "A knight jumps in an L: two squares in one direction, one to the side. It jumps OVER pieces. In the centre it attacks 8 squares; on the edge only 2–4 ('a knight on the rim is dim').", fen = "4k3/8/8/8/8/8/8/N3K3 w - - 0 1", overlay = CardOverlay.ATTACKS, focus = "a1"),
                        TeachCard("Bishops, rooks, queens", "Long-range pieces slide until they hit something. The square of the piece they hit is ALSO attacked (that's a capture or a defence). Trace each line to its end.", fen = "4k3/8/8/2p5/8/4B3/8/4K3 w - - 0 1", overlay = CardOverlay.ATTACKS, focus = "e3"),
                        TeachCard("Pawns attack diagonally", "Pawns move straight but capture diagonally forward. A pawn attacks the two squares diagonally in front of it — and never the square straight ahead.", fen = "4k3/8/8/3p4/4P3/8/8/4K3 w - - 0 1", overlay = CardOverlay.ATTACKS, focus = "e4"),
                    ),
                    drill = DrillKind.VISION,
                ),
                Lesson(
                    "count", "Count attackers and defenders", "Foundation",
                    "Know in seconds whether a piece is safe.",
                    listOf(
                        TeachCard("The counting rule", "For any piece, count how many enemy pieces ATTACK it and how many of its own pieces DEFEND it. Red arrows = attackers, green arrows = defenders.", fen = "4k3/8/4p3/3n4/2B5/4N3/8/4K3 w - - 0 1", overlay = CardOverlay.ATTACKERS_DEFENDERS, focus = "d5"),
                        TeachCard("More attackers = it falls", "The knight on d5 is attacked twice (bishop + knight) and defended once (pawn). White takes, Black recaptures, White takes again and wins material. More attackers than defenders usually means the piece can be won.", fen = "4k3/8/4p3/3n4/2B5/4N3/8/4K3 w - - 0 1", overlay = CardOverlay.ATTACKERS_DEFENDERS, focus = "d5"),
                        TeachCard("But value matters too", "This knight is attacked once and defended once — 'equal', yet it's lost: the attacker is a 1-point pawn, the victim a 3-point knight. dxe5 fxe5 wins 2 points. When the attacker is cheaper than the victim, the defence doesn't help.", fen = "r3k3/pp4pp/5p2/4n3/3P4/8/PP3PPP/R3K3 w - - 0 1", overlay = CardOverlay.ATTACKERS_DEFENDERS, focus = "e5"),
                    ),
                    drill = DrillKind.COUNT,
                ),
                Lesson(
                    "loose", "Loose pieces drop off", "A · Alarms",
                    "Spot every undefended piece, yours and theirs, at a glance.",
                    listOf(
                        TeachCard("LPDO", "'Loose Pieces Drop Off' (John Nunn). A loose piece is one that NO piece of its own colour defends. It is not lost yet — but it is the target of every fork, double attack and discovered attack. Orange rings = loose pieces.", line = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Nf6 4. Ng5", overlay = CardOverlay.LOOSE),
                        TeachCard("Why it matters: double attacks", "Black's rook on d7 is loose — nothing defends it. 47.Qe8+! checks the king AND attacks the rook: after the king moves, Qxd7 wins it. Most tactics at 1000–1600 are exactly this: a loose piece plus a check or second attack. (Real game, engine-verified.)", fen = "6k1/3r3p/1p4p1/4Q1K1/5PP1/4P3/7q/8 w - - 0 47", overlay = CardOverlay.ARROWS, arrows = listOf("e5e8", "~e8d7", "~e8g8"), rings = listOf("d7")),
                        TeachCard("The habit", "Every move, sweep the board once: which of MY pieces are loose? Which of THEIRS? If yours are loose, defend or move them before the opponent finds a fork. (Undeveloped pieces on their home squares are ignored here — they're rarely the target yet.)", line = "1. e4 e5 2. Nf3 d6 3. Bc4 Bg4 4. Nc3 g6", overlay = CardOverlay.LOOSE),
                    ),
                    drill = DrillKind.LOOSE,
                ),
            ),
        ),
        Stage(
            2, "Stop losing material", "At 1000–1400 most games are lost by simply leaving things hanging. Fix that first and you gain 200 points.",
            listOf(
                Lesson(
                    "hanging", "What can be taken?", "A · Alarms",
                    "Find the enemy piece you can win — and notice when yours can be won.",
                    listOf(
                        TeachCard("En prise", "A piece is 'en prise' when the opponent can win material by capturing it: undefended and attacked, attacked more often than defended, or attacked by something cheaper. Red rings = pieces that are en prise by counting. Counting is only step one — the last card shows why.", line = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. Nxe5", overlay = CardOverlay.EN_PRISE),
                        TeachCard("The exchange count", "To check a capture: list the captures on that square in order, cheapest piece first, for both sides. Add up what you win and lose. If the total is positive, take it.", fen = "4k3/8/4p3/3n4/2B5/4N3/8/4K3 w - - 0 1", overlay = CardOverlay.ATTACKERS_DEFENDERS, focus = "d5"),
                        TeachCard("Poisoned pieces", "Counting is not enough. Here the bishop on e5 is attacked by the d4 pawn and defended only by the queen — it looks free. But 1.dxe5?? opens the d-file: 1…Qxd1+ 2.Rxd1 Rxd1# (White's king has no luft). After counting, ALWAYS ask: what does my capture uncover? (The winner here is 1.Be4+!, a discovered check that wins the queen.)", fen = "r2r2k1/pb3p1p/1p2pnBB/3qb3/3P4/6R1/PP3PPP/R2Q2K1 w - - 0 1", overlay = CardOverlay.ARROWS, arrows = listOf("~d4e5", "~d5d1", "~d8d1", "g6e4"), rings = listOf("e5", "g1")),
                    ),
                    drill = DrillKind.HANGING,
                ),
                Lesson(
                    "threat", "What do they want?", "R · Reply",
                    "Before every move, find your opponent's threat.",
                    listOf(
                        TeachCard("The most important question in chess", "'What is my opponent threatening to play NEXT if I ignore their move?' This single question prevents most blunders. (A trick to answer it: imagine skipping your turn — what would they love to play?) Start from THEIR last move: what does that piece attack now? What line did it open?", line = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Nf6 4. Ng5", overlay = CardOverlay.ARROWS, arrows = listOf("g5f7", "~c4f7"), rings = listOf("f7")),
                        TeachCard("Read the example", "White's last move Ng5 attacks f7 together with the bishop on c4. f7 is defended only by the king. If Black ignores it, Nxf7 forks queen and rook. Black must defend f7 or counter-attack (…d5!).", line = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Nf6 4. Ng5", overlay = CardOverlay.ARROWS, arrows = listOf("g5f7", "~f7d8", "~f7h8")),
                        TeachCard("What counts as a threat", "A threat is something they can do NEXT move that wins: a capture that wins material, a check that wins something, or mate. A quiet move (like a king step) is not a threat. And if none of their captures or checks wins anything, there is NO threat — don't waste your move defending; play your own plan. Here Black's 3…a6 makes a REAL threat: …axb5 next move would win White's bishop, so White must react (Ba4 or Bxc6).", line = "1. e4 e5 2. Nf3 Nc6 3. Bb5 a6", overlay = CardOverlay.ARROWS, arrows = listOf("~a6b5"), rings = listOf("b5")),
                        TeachCard("Scholar's mate is just a threat", "Qh5 + Bc4 both hit f7: Qxf7 would be mate. Asking 'what do they want?' makes this trap impossible to fall for.", line = "1. e4 e5 2. Bc4 Nc6 3. Qh5", overlay = CardOverlay.ARROWS, arrows = listOf("h5f7", "~c4f7"), rings = listOf("f7")),
                    ),
                    drill = DrillKind.THREAT, drillCount = 6,
                ),
                Lesson(
                    "blundercheck", "The blunder-check", "R · Recheck",
                    "Two seconds before every move that save whole games.",
                    listOf(
                        TeachCard("The ritual", "You've chosen a move. Before you touch the piece: imagine the board AFTER your move. Now list THEIR checks and captures. If any of them wins material, your move is a blunder. Choose another.", line = "1. e4 e5 2. Nf3 f6", overlay = CardOverlay.ARROWS, arrows = listOf("f3e5"), rings = listOf("e5")),
                        TeachCard("What usually goes wrong", "Most blunders: (1) the piece you moved is now attacked and undefended, (2) the piece you moved WAS defending something, (3) you opened a line to your king. Here Black played …f6 (opening the e8–h5 diagonal), then took the knight: now Qh5+ wins. The recheck catches all three.", line = "1. e4 e5 2. Nf3 f6 3. Nxe5 fxe5 4. Qh5+", overlay = CardOverlay.ARROWS, arrows = listOf("~h5e8", "~h5e5")),
                    ),
                    drill = DrillKind.BLUNDER_CHECK, drillCount = 8,
                ),
            ),
        ),
        Stage(
            3, "Forcing moves", "Checks, captures, threats (CCT). Forcing moves limit the opponent's replies — that's why you look at them FIRST.",
            listOf(
                Lesson(
                    "checks", "Find every check", "D · Direct",
                    "See all your checks automatically — even the 'silly' ones.",
                    listOf(
                        TeachCard("Why every check?", "A check forces a reply. Many winning combinations start with a check that looks silly at first. Strong players list ALL checks every move, then throw away the bad ones. Blue arrows = every check here.", fen = "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4", overlay = CardOverlay.CHECKS),
                        TeachCard("Method", "Go piece by piece: queen, rooks, bishops, knights, pawns. For each, ask: can it reach a square that attacks the king? Don't judge yet — just list.", line = "1. e4 e5 2. Nf3 d6 3. Bc4 h6 4. Nc3 Bg4", overlay = CardOverlay.CHECKS),
                    ),
                    drill = DrillKind.CHECKS,
                ),
                Lesson(
                    "captures", "Captures that win", "D · Direct",
                    "Take only what's really free — and never miss it.",
                    listOf(
                        TeachCard("Good and bad captures", "A capture wins when what you take is worth more than what you lose afterwards. Pawn = 1, knight/bishop = 3, rook = 5, queen = 9. White just grabbed e5 with the knight — but it's loose. Black to move: blue arrows = captures that really win.", line = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. Nxe5", overlay = CardOverlay.CAPTURES),
                        TeachCard("Capture with the cheapest piece", "d5 is attacked by your pawn and knight, defended by one pawn. exd5! exd5 Nxd5 wins a pawn. Nxd5? exd5 exd5 would give a knight for two pawns. Cheapest piece first!", fen = "r3k3/pp3ppp/4p3/3p4/4P3/2N5/PP3PPP/R3K3 w - - 0 1", overlay = CardOverlay.ATTACKERS_DEFENDERS, focus = "d5"),
                    ),
                    drill = DrillKind.WINNING_CAPTURE,
                ),
                Lesson(
                    "mate1", "Mate in one and the back rank", "D · Direct",
                    "Never miss a mate in one — and never get mated on the back rank.",
                    listOf(
                        TeachCard("What is mate?", "Check, AND the king can't move to a safe square, AND the check can't be blocked, AND the checking piece can't be captured. Check all four.", fen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1", overlay = CardOverlay.CHECKS),
                        TeachCard("Back-rank mate", "The black king is stuck behind its own pawns. Rd8 is mate. The cure: make 'luft' (h6 or g6) when the position is calm, so your king can breathe.", fen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1", overlay = CardOverlay.KING),
                    ),
                    drill = DrillKind.MATE_IN_1,
                ),
            ),
        ),
        Stage(
            4, "Tactical patterns", "Tactics are patterns. Each lesson teaches one pattern until you recognise it on sight.",
            listOf(
                Lesson(
                    "fork", "Forks", "D · Direct",
                    "One piece attacks two targets.",
                    listOf(
                        TeachCard("The fork", "A fork is one piece attacking two (or more) targets at once. The opponent can only save one. Knights are the best forkers because they jump. Here 36.Nb6+! checks the king on d7 and hits the rook on c8: after the king moves, Nxc8. (Real game, engine-verified.)", fen = "2r5/3k1p2/p1p3p1/P2N2np/2R5/1P4K1/6P1/8 w - - 0 36", overlay = CardOverlay.ARROWS, arrows = listOf("d5b6", "~b6d7", "~b6c8")),
                        TeachCard("Pawn forks", "A pawn attacking two pieces is the cheapest fork of all. 45.d5+! attacks the king on e6 and the knight on c6 — the king must move and dxc6 wins the knight. (Real game, engine-verified.)", fen = "8/1P6/2npk3/6K1/3PP3/8/8/8 w - - 3 45", overlay = CardOverlay.ARROWS, arrows = listOf("d4d5", "~d5c6", "~d5e6")),
                        TeachCard("How to find forks", "1) Find two targets: the king, the queen, rooks, or LOOSE pieces — here the king on e8 and the rook on a8. 2) Ask: which square attacks both? c7! 3) Can one of my pieces get there safely, ideally with check? The knight on b5 can: Nc7+ and Nxa8 next.", fen = "r3k3/pp3ppp/8/1N6/8/8/PPP2PPP/4K3 w - - 0 1", overlay = CardOverlay.ARROWS, arrows = listOf("b5c7", "~c7e8", "~c7a8"), rings = listOf("a8", "e8")),
                    ),
                    drill = DrillKind.FORK, drillCount = 8,
                ),
                Lesson(
                    "pins", "Pins and skewers", "D · Direct",
                    "Attack along a line through two pieces.",
                    listOf(
                        TeachCard("The pin", "The knight on f6 cannot move without exposing the queen behind it: it is PINNED. A pinned piece is a bad defender — attack it again (e4-e5!) and it may fall.", line = "1. d4 d5 2. c4 e6 3. Nc3 Nf6 4. Bg5", overlay = CardOverlay.PINS),
                        TeachCard("The skewer", "A skewer is a reversed pin: the MORE valuable piece is in front. Re1+ attacks the king; when it steps away, the rook takes the queen behind it.", fen = "4q3/8/8/4k3/8/8/8/R5K1 w - - 0 1", overlay = CardOverlay.ARROWS, arrows = listOf("a1e1", "~e1e8")),
                    ),
                    drill = DrillKind.PIN_SKEWER, drillCount = 8,
                ),
                Lesson(
                    "discovered", "Discovered attacks", "D · Direct",
                    "Move one piece to unleash another.",
                    listOf(
                        TeachCard("Two threats with one move", "The rook on e1 looks at the black queen, but its own knight is in the way. Nd6+! checks the king AND uncovers the rook's attack on the queen. Black can't deal with both. (Nf6+ works too — any knight check does the job.)", fen = "4k3/4q3/8/2P5/4N3/8/8/4R1K1 w - - 0 1", overlay = CardOverlay.ARROWS, arrows = listOf("e4d6", "~e1e7")),
                        TeachCard("How to spot them", "Look for YOUR long-range piece (bishop, rook, queen) aiming at an enemy piece with one of your own pieces in between. Moving that piece with a threat creates two attacks.", fen = "4k3/4q3/8/2P5/4N3/8/8/4R1K1 w - - 0 1", overlay = CardOverlay.ARROWS, arrows = listOf("~e1e7"), rings = listOf("e4")),
                    ),
                    drill = DrillKind.DISCOVERED, drillCount = 8,
                ),
                Lesson(
                    "matepatterns", "Mating patterns", "D · Direct",
                    "Back rank, smothered, Arabian, two-move mates.",
                    listOf(
                        TeachCard("Smothered mate", "The king is surrounded by its own pieces; a knight check is mate. Nf7#.", fen = "6rk/6pp/8/6N1/8/8/8/6K1 w - - 0 1", overlay = CardOverlay.ARROWS, arrows = listOf("g5f7")),
                        TeachCard("Mate in two", "Two-move mates start with a forcing move that leaves only one reply. Black to move: 1…Qxe1+! (a queen sacrifice) 2.Rxe1 forced, and 2…Rxe1# — White's king is stuck behind its own pawns. Look for checks first, even ones that 'lose' the queen.", fen = "4rr1k/6pp/8/8/4R1Q1/5P2/3q2PP/4R2K b - - 2 37", overlay = CardOverlay.ARROWS, arrows = listOf("d2e1", "~e8e1")),
                    ),
                    drill = DrillKind.MATE_PATTERNS, drillCount = 8,
                ),
            ),
        ),
        Stage(
            5, "Plans without memorisation", "When there are no tactics, a 2000 still knows what to do: improve the worst piece and play the pawn break the structure asks for.",
            listOf(
                Lesson(
                    "worst", "Improve your worst piece", "A · Activate",
                    "The simplest plan in chess.",
                    listOf(
                        TeachCard("Find the worst piece", "Count each piece's safe squares. Typical worst pieces: a knight on the rim, a bishop blocked by its own pawns, an undeveloped piece, a rook behind closed pawns. Purple frame = worst piece.", line = "1. e4 e6 2. d4 d5 3. e5 c5 4. c3 Nc6 5. Nf3", overlay = CardOverlay.WORST),
                        TeachCard("Then improve it", "Ask: where would this piece be happiest? Usually a central square, an open file, or a 'golden square' (next lesson). Getting it there IS the plan. Here Black's c8 bishop is locked in by its own pawns: a typical plan is …Bd7–e8–h5 to get it outside the pawn chain (or trade it with …b6 and …Ba6).", line = "1. e4 e6 2. d4 d5 3. e5 c5 4. c3 Nc6 5. Nf3", overlay = CardOverlay.WORST, arrows = listOf("c8d7", "~d7e8", "~e8h5")),
                    ),
                    drill = DrillKind.WORST_PIECE,
                ),
                Lesson(
                    "breaks", "Pawn breaks and golden squares", "A · Activate",
                    "Let the pawns tell you the plan.",
                    listOf(
                        TeachCard("Pawn breaks", "A pawn break is a pawn move that hits an enemy pawn to open lines. In the French, Black breaks with …c5 (hitting the base d4) and …f6 (hitting the head e5). Yellow arrows = breaks.", line = "1. e4 e6 2. d4 d5 3. e5", overlay = CardOverlay.BREAKS),
                        TeachCard("Golden squares", "A golden square is in the enemy half, protected by your pawn, and can NEVER be attacked by an enemy pawn. A knight there is a monster. Green = White's golden squares: after …e5 and …b5, no black pawn can ever attack d5. White's whole plan is Nd5 (and Bxf6 to help).", line = "1. e4 c5 2. Nf3 Nc6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 e5 6. Ndb5 d6 7. Bg5 a6 8. Na3 b5", overlay = CardOverlay.GOLDEN),
                    ),
                    drill = DrillKind.PAWN_BREAK,
                    moduleRoute = Routes.STRUCTURES, moduleLabel = "Then study the 5 structures in the Structure Lab",
                ),
                Lesson(
                    "opening", "Opening principles and traps", "Opening",
                    "Develop, take the centre, castle — and punish those who don't.",
                    listOf(
                        TeachCard("Three rules beat memorisation", "1) Put pawns in the centre (e4/d4). 2) Develop knights and bishops toward the centre before moving any piece twice. 3) Castle early. Every 'trap' punishes someone who broke one of these rules.", line = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Bc5 4. O-O Nf6 5. d3 d6"),
                        TeachCard("Punishing", "When an opponent grabs a pawn, moves the queen early or ignores development, look for checks and attacks on loose pieces: their pieces are undeveloped and their king is in the middle. Here 2…f6? weakened the king: Nxe5! fxe5 Qh5+ and the queen will fork king and rook from e5.", line = "1. e4 e5 2. Nf3 f6 3. Nxe5 fxe5 4. Qh5+", overlay = CardOverlay.ARROWS, arrows = listOf("~h5e8", "~h5e5")),
                    ),
                    moduleRoute = Routes.TRAPS, moduleLabel = "Trap & Punishment drills", module = Module.TRAP, moduleReps = 10,
                ),
            ),
        ),
        Stage(
            6, "Think fast: the full system", "Now combine everything into RADAR, run it against the clock, and play real 5+3 games.",
            listOf(
                Lesson(
                    "thermo", "The Thermometer", "Clock",
                    "Know how much time a position deserves.",
                    listOf(
                        TeachCard("Calm", "No pieces touching, no threats, no useful checks — like this locked King's Indian centre. Spend 2–4 seconds: improve a piece (here Nd3 or …f5 by plan) and bank your increment.", line = "1. d4 Nf6 2. c4 g6 3. Nc3 Bg7 4. e4 d6 5. Nf3 O-O 6. Be2 e5 7. O-O Nc6 8. d5 Ne7 9. Ne1 Nd7", overlay = CardOverlay.TEMPERATURE),
                        TeachCard("Tense", "Pieces are in contact, pins exist, there are checks or captures. Here Black's knight attacks e4. Spend 5–10 seconds: full RADAR and compare two candidates (O-O, d3, Qe2, Nc3…).", line = "1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 4. Ba4 Nf6", overlay = CardOverlay.TEMPERATURE),
                        TeachCard("Critical", "Something hangs, a king is under fire, a tactic exists or only one move holds. Spend 15–30 seconds — this is where games are decided.", line = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Nf6 4. Ng5", overlay = CardOverlay.TEMPERATURE),
                    ),
                    drill = DrillKind.TEMPERATURE,
                ),
                Lesson(
                    "guided", "Guided RADAR scan", "R·A·D·A·R",
                    "Run the full scan step by step with the board visible.",
                    listOf(
                        TeachCard("Put it together", "You now know every step: R (their threat), A (loose pieces and kings), D (checks, captures, threats), A (worst piece, breaks), R (recheck). The Scan trainer in LEARN mode keeps the board visible and coaches each question.", line = "1. e4 e5 2. Nf3 Nc6 3. Bc4 Nf6 4. Ng5", overlay = CardOverlay.LOOSE),
                    ),
                    moduleRoute = Routes.scan("learn"), moduleLabel = "3-Second Scan · Learn mode", module = Module.SCAN, moduleReps = 20,
                ),
                Lesson(
                    "blind", "The 3-second scan", "R·A·D·A·R",
                    "Read a position in one glance, from memory.",
                    listOf(TeachCard("Speed", "Now the board disappears after a few seconds and you answer from memory. This builds the 'one glance' vision 2000-rated players have. If it's too hard, increase the viewing time in Settings.")),
                    moduleRoute = Routes.scan("blind"), moduleLabel = "3-Second Scan · Blind mode", module = Module.SCAN, moduleReps = 60,
                ),
                Lesson(
                    "funnel", "Compare candidates", "D + R",
                    "Stop guessing: test 2–3 moves and refute your own ideas.",
                    listOf(TeachCard("The Thought Funnel", "1) Find their threat. 2) Choose 2–3 candidate moves, forcing ones first. 3) For each, find their BEST reply. 4) Pick the candidate that survives. This is how strong players avoid 'hope chess'.")),
                    moduleRoute = Routes.FUNNEL, moduleLabel = "Thought Funnel", module = Module.FUNNEL, moduleReps = 30,
                ),
                Lesson(
                    "woodpecker", "Pattern speed", "D · Direct",
                    "Turn patterns into reflexes.",
                    listOf(TeachCard("Woodpecker", "Solve the same 50 puzzles again and again, faster each cycle (30 s → 3 s). Speed comes from recognition, not from calculation.")),
                    moduleRoute = Routes.WOODPECKER, moduleLabel = "Woodpecker sets", module = Module.WOODPECKER, moduleReps = 50,
                ),
                Lesson(
                    "tournament", "Play 5+3 and audit", "Everything",
                    "Use it all with a real clock — then learn from your 3 turning points.",
                    listOf(TeachCard("Play and review", "Play 5+3 against bots at your level with coach alerts on. After each game, open the Thought Audit, step through your moves with ◀ ▶ and study the three turning points. Your mistakes go straight to Blindspot Review.")),
                    moduleRoute = Routes.LOBBY, moduleLabel = "5+3 Tournament", module = Module.TOURNAMENT, moduleReps = 10,
                ),
            ),
        ),
    )

    val lessons: List<Lesson> = stages.flatMap { it.lessons }.map { l ->
        val extra = LessonDepth.extra[l.id].orEmpty()
        if (extra.isEmpty()) l else l.copy(cards = l.cards + extra)
    }

    fun lesson(id: String) = lessons.firstOrNull { it.id == id }
    fun stageOf(id: String) = stages.first { s -> s.lessons.any { it.id == id } }.let { st -> st.copy(lessons = st.lessons.map { l -> lesson(l.id) ?: l }) }
}

