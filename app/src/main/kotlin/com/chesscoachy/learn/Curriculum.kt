package com.chesscoachy.learn

/**
 * The Learning Path: 4 tiers · 12 units · 36 bite-sized lessons (900 → 2000, built for 5+3 blitz).
 * Every lesson is the same 4-step loop on a live board: concept hook → guided move → 3–5 challenges
 * → summary. Positions come from assets/content/learning_path.json (tools/build_learning_path.py):
 * Lichess puzzles and real-game positions, each verified by Stockfish at two depths.
 */
data class Tier(val number: Int, val title: String, val elo: String, val blitzTimerSeconds: Int?, val units: List<PathUnit>) {
    val lessons: List<PathLesson> get() = units.flatMap { it.lessons }
    /** Tiers 1–2 are untimed (accuracy first); Tiers 3–4 offer the optional blitz timer. */
    val timed: Boolean get() = blitzTimerSeconds != null
}

data class PathUnit(val number: Int, val title: String, val icon: String, val lessons: List<PathLesson>)

data class PathLesson(
    val id: String,
    val number: Int,
    val title: String,
    /** Concept hook: 1–2 short sentences shown with the idea drawn on the board. */
    val hook: String,
    /** What each challenge asks ("find the fork"). */
    val task: String,
    /** Hint 1: a conceptual nudge (no squares given away). */
    val nudge: String,
    /** One-sentence takeaway on the summary screen. */
    val takeaway: String,
    val minutes: Int = 3,
)

private fun l(n: Int, title: String, hook: String, task: String, nudge: String, takeaway: String) =
    PathLesson("l%02d".format(n), n, title, hook, task, nudge, takeaway)

object Curriculum {
    /** Challenges per lesson, by tier (3–5). */
    fun challengeCount(tier: Int) = when (tier) { 1 -> 3; 2 -> 4; else -> 5 }

    val tiers: List<Tier> = listOf(
        Tier(1, "Blunder-Free Foundations", "900–1100", null, listOf(
            PathUnit(1, "Board Vision & Blunder Check", "👁", listOf(
                l(1, "The 3-Second CCT Scan", "Before every move, scan Checks, Captures and Threats — in that order. Forcing moves come first because they limit the reply.",
                    "Run the CCT scan and play the forcing move that wins.", "List every check, then every capture. Which one wins something?", "Checks, captures, threats — every move, in 3 seconds."),
                l(2, "Spotting Loose & Undefended Pieces", "A piece nobody defends is a free target. Loose pieces drop off.",
                    "Find the undefended piece and win it.", "Look for an enemy piece that has no defender.", "Before you move, glance for undefended pieces — theirs and yours."),
                l(3, "Back-Rank & Mate-in-1 Radar", "A king boxed in by its own pawns can be mated on the back rank. Always check every check for mate.",
                    "Deliver checkmate in one move.", "For each check: can the king escape, block or capture?", "Every check is a mate candidate — check them all."),
            )),
            PathUnit(2, "Core 1–2 Move Tactics", "⚔", listOf(
                l(4, "Knight Forks & Royal Forks", "A knight can attack two pieces at once — and nothing can block it. Royal forks hit the king and queen.",
                    "Find the knight fork.", "Find two valuable targets a knight's jump away from the same square.", "Targets first, then the square that hits both."),
                l(5, "Absolute vs. Relative Pins", "A pinned piece can't move without exposing something bigger. Pinned to the king, it can't move at all.",
                    "Use the pin to win material.", "Which enemy piece stands in front of a bigger one on the same line?", "Attack a pinned piece again — it can't run away."),
                l(6, "Skewers & Discovered Attacks", "A skewer hits the big piece first and wins the one behind it. A discovered attack unleashes the piece behind the one that moves.",
                    "Find the skewer or discovered attack.", "Look along lines: two enemy pieces in a row, or your piece hiding behind your own.", "Lines are weapons: look through pieces, not just at them."),
            )),
            PathUnit(3, "Opening Survival", "♞", listOf(
                l(7, "Center Control & Rapid Development", "Fight for the centre and bring a new piece out every move. Time is the opening's currency.",
                    "Play the developing move Stockfish wants.", "Which piece is still at home? Which central pawn can move?", "One move, one new piece — and the centre first."),
                l(8, "King Safety & When to Castle", "An uncastled king in an open centre is a target. Castle early unless something urgent comes first.",
                    "Make the move that brings your king to safety.", "Is your king still in the centre with lines opening?", "Castle before the centre opens."),
                l(9, "Punishing Premature Queen & Flank Attacks", "An early queen can be chased with tempo: develop a piece and attack it at the same time.",
                    "Develop with tempo against the queen.", "Which developing move also attacks their queen?", "Develop with tempo — make their queen run."),
            )),
        )),
        Tier(2, "Tactical Pattern Recognition", "1100–1350", null, listOf(
            PathUnit(4, "Forcing Sequences", "⚡", listOf(
                l(10, "Removing the Defender", "If a piece is defended only once, capture or chase away its defender — then take it.",
                    "Remove the defender and win material.", "What is defending the piece you want? Can you take that defender?", "Count defenders — then remove one."),
                l(11, "Deflection & Decoy", "Drag a defender away from its job, or lure a piece onto a fatal square.",
                    "Deflect or decoy to win.", "Which enemy piece has an important job? Can you force it away?", "A forcing move can pull a piece where it doesn't want to be."),
                l(12, "Overloaded Pieces", "A piece guarding two things at once can only do one job. Hit one, then take the other.",
                    "Exploit the overloaded defender.", "Find the enemy piece that guards two things at once.", "One defender, two jobs = one of them falls."),
            )),
            PathUnit(5, "Mating Nets", "♛", listOf(
                l(13, "Back-Rank Combinations", "Remove or deflect the back-rank guard, then mate on the 8th rank.",
                    "Break the back rank and mate.", "Who defends their back rank? Can you remove or overload it?", "No luft, no defence: watch every back rank."),
                l(14, "Queen + Bishop / Knight Batteries", "A queen supported by a bishop or knight next to the king delivers mate the king can't capture.",
                    "Set up the supported queen mate.", "Which square next to their king can your queen reach with support?", "Queen + support next to the king = mate."),
                l(15, "Classic Mates (Smothered, Arabian, Anastasia's)", "Learn the pictures: a knight mating a smothered king, rook + knight in the corner, knight + rook on the edge.",
                    "Find the classic mate.", "Which picture is this? Count the king's escape squares.", "Recognise the picture, then check the moves."),
            )),
            PathUnit(6, "Essential Endgames", "♔", listOf(
                l(16, "King Activity & Opposition", "In pawn endings the king is a fighter. Take the opposition to force the enemy king back.",
                    "Find the king move that wins.", "Bring the king forward — and face the enemy king with one square between.", "Kings fight in the endgame; the opposition decides pawn endings."),
                l(17, "Creating & Pushing Passed Pawns", "A passed pawn has no enemy pawns in its way. Push it while the enemy king is far away.",
                    "Create or push the passed pawn.", "Which pawn can run to promotion? Count the squares.", "Passed pawns must be pushed."),
                l(18, "Basic Rook Endgames (Cutting Off the King)", "Use your rook to cut the enemy king off along a file or rank — and keep your rook active.",
                    "Find the strong rook move.", "Can your rook take squares away from their king?", "Active rook, cut-off king."),
            )),
        )),
        Tier(3, "Positional & Structural Thinking", "1350–1600", 30, listOf(
            PathUnit(7, "Pawn Structures & Plans", "♟", listOf(
                l(19, "Attacking Pawn Chains (Base vs. Head)", "Attack a pawn chain at its base — the pawn that defends all the others.",
                    "Hit the base of the chain.", "Which enemy pawn is the base of their chain?", "Strike the base, not the head."),
                l(20, "Playing With & Against an Isolated Queen's Pawn", "Against the IQP, blockade the square in front of it. With the IQP, use its space and push it at the right moment.",
                    "Play the IQP plan.", "Is the isolated d-pawn yours or theirs? Blockade it or use it.", "Blockade the IQP — or push it when your pieces are ready."),
                l(21, "Minority Attacks & Pawn Breaks", "A pawn break opens lines for your pieces. Push it when your pieces are ready behind it.",
                    "Play the pawn break.", "Which pawn can step forward to attack an enemy pawn?", "Pawn breaks open the game for the side that's ready."),
            )),
            PathUnit(8, "Piece Activity", "♝", listOf(
                l(22, "Good Bishop vs. Bad Bishop", "A bishop blocked by its own pawns is bad. Bring it outside the pawn chain where it has scope.",
                    "Activate the bad bishop.", "Which bishop is stuck behind its own pawns? Where would it see more?", "Bad bishop? Put it outside the chain."),
                l(23, "Planting Knights on Outposts", "An outpost is a square no enemy pawn can attack, guarded by your pawn. A knight there dominates.",
                    "Plant the knight on the outpost.", "Find a square in their half that your pawn protects and their pawns can't hit.", "Knights love outposts."),
                l(24, "Dominating Open Files & the 7th Rank", "Rooks belong on open files — and on the 7th rank, where the enemy pawns live.",
                    "Activate the rook.", "Which file has no pawns? Can your rook reach the 7th rank?", "Rooks: open files first, then the 7th."),
            )),
            PathUnit(9, "Calculation & Candidate Moves", "🧠", listOf(
                l(25, "Building a 3-Candidate Move Shortlist", "Don't play the first move you see. List 3 candidates — forcing ones first — and compare.",
                    "Shortlist 3 candidates, then play the best.", "Checks? Captures? Threats? Write down three before you choose.", "Three candidates, then choose."),
                l(26, "Zwischenzug (In-Between Moves)", "Before recapturing, look for a stronger move first — a check or a bigger threat.",
                    "Find the in-between move.", "Do you have to recapture right now? Is there a check first?", "Before the 'obvious' recapture, look for something stronger."),
                l(27, "Finding Quiet Moves Inside Tactics", "Sometimes the winning move isn't a check or capture — it's a quiet move that leaves them no defence.",
                    "Find the quiet killer move.", "No check or capture works? Look for a quiet move that creates two threats.", "The strongest move is sometimes quiet."),
            )),
        )),
        Tier(4, "Practical Mastery & 5+3 Blitz", "1600–2000", 20, listOf(
            PathUnit(10, "Dynamic Imbalances", "⚖", listOf(
                l(28, "Prophylaxis (Stopping the Opponent's Plan First)", "Ask what they want to do — then stop it before it happens.",
                    "Stop their idea before it starts.", "Imagine it's their move: what would they love to play?", "Prophylaxis: kill their plan first."),
                l(29, "Opposite-Side Castling Pawn Storms", "With kings on opposite wings, it's a race. Throw your pawns at their king — speed beats safety.",
                    "Launch the pawn storm.", "Which pawns are aimed at their king?", "Opposite castling = race: attack first."),
                l(30, "Positional & Exchange Sacrifices", "Give material to open their king or win the initiative — when the follow-up is concrete.",
                    "Find the sacrifice that works.", "Which sacrifice opens their king or leaves them no time?", "Sacrifice for a concrete follow-up, not for hope."),
            )),
            PathUnit(11, "Practical Endgames", "♜", listOf(
                l(31, "Lucena & Philidor Rook Positions", "Lucena wins by building a bridge with your rook; Philidor draws by keeping the rook on the 6th rank.",
                    "Play the textbook rook move.", "Winning side: build a bridge. Defending side: rook to the 6th rank.", "Lucena = bridge; Philidor = 6th rank, then checks from behind."),
                l(32, "Minor Piece Endgames (Knight vs. Bishop)", "Knights love closed positions and outposts; bishops love open boards and pawns on both wings.",
                    "Find the winning minor-piece move.", "Which piece is better here — and how does it use that?", "Know which minor piece fits the pawns."),
                l(33, "Converting a 1-Pawn Advantage Cleanly", "Up a pawn: trade pieces, not pawns — and activate your king.",
                    "Convert the extra pawn.", "Can you trade pieces or create a passed pawn safely?", "Trade pieces, keep pawns, activate the king."),
            )),
            PathUnit(12, "Rapid Decision-Making (5+3)", "⏱", listOf(
                l(34, "Fast Threat Scanning Under Clock Pressure", "Under pressure, the first question is still: what do they threaten?",
                    "Find their threat and stop it — fast.", "What did their last move attack?", "Threat scan first — even with 10 seconds left."),
                l(35, "Practical Moves vs. Perfection (Avoiding Time Trouble)", "In blitz, a good move now beats a perfect move too late.",
                    "Find a strong move quickly.", "Forcing moves first — take the first one that clearly works.", "Good and fast beats perfect and flagged."),
                l(36, "Creating Counterplay & Swindles When Worse", "When you're worse, make threats. Active moves set problems a lost position never does.",
                    "Find the counterplay.", "Which forcing move makes their life hardest?", "Worse? Create threats, never resign in your head."),
            )),
        )),
    )

    val units: List<PathUnit> = tiers.flatMap { it.units }
    val lessons: List<PathLesson> = tiers.flatMap { it.lessons }

    fun lesson(id: String) = lessons.firstOrNull { it.id == id }
    fun tierOf(id: String) = tiers.first { t -> t.lessons.any { it.id == id } }
    fun unitOf(id: String) = units.first { u -> u.lessons.any { it.id == id } }
    fun next(id: String) = lessons.getOrNull(lessons.indexOfFirst { it.id == id } + 1)
}
