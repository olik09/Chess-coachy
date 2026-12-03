package com.chesscoachy.learn

/**
 * The deeper half of every lesson: the method step by step, the mistakes club players actually
 * make, and a worked example (a real engine-verified puzzle, explained move by move).
 * Appended after each lesson's introductory cards. Only general, always-true chess knowledge here;
 * every concrete position comes from verified puzzle content.
 */
object LessonDepth {
    val extra: Map<String, List<TeachCard>> = mapOf(
        "vision" to listOf(
            TeachCard("Why vision comes first",
                "Every tactic is one simple fact: a piece attacks something. Forks, pins, mates — all of them. If you need even two seconds to see what a bishop on c4 attacks, you can't calculate three moves deep, because each imagined move changes those lines. Strong players don't 'calculate more'; they SEE faster, so their calculation is cheap."),
            TeachCard("The ray-tracing method",
                "For a long-range piece, trace one direction at a time with your eyes until you hit something:\n" +
                    "1. Rook: up, down, left, right (4 rays).\n2. Bishop: the 4 diagonals.\n3. Queen: all 8.\n" +
                    "4. The first piece you hit is attacked (if it's theirs) or defended (if it's yours). Stop there.\n" +
                    "Knights: picture the 8 'L' squares; a knight on a light square always attacks dark squares, and vice versa."),
            TeachCard("Common mistakes",
                "• Forgetting backward moves: bishops and knights attack behind them too — most missed tactics are retreats.\n" +
                    "• Pawns: a pawn attacks the two squares diagonally in front, never the square straight ahead.\n" +
                    "• The long diagonals (a1–h8, h1–a8) cross the whole board; a bishop on b2 can hit h8.\n" +
                    "• The king attacks too: all 8 squares around it."),
        ),
        "count" to listOf(
            TeachCard("The full safety rule",
                "A piece is SAFE when both are true:\n1. It has at least as many defenders as attackers, AND\n2. No attacker is worth less than it.\n" +
                    "Rule 2 matters most: a knight attacked by a pawn is in trouble even with three defenders, because pawn takes knight, you take back, and you've lost 3 points for 1.\n" +
                    "Captures happen cheapest-first: each side recaptures with its least valuable piece."),
            TeachCard("Hidden attackers and fake defenders",
                "• Batteries count double: a queen behind a rook on the same file both attack the square (the queen joins after the rook takes).\n" +
                    "• A PINNED piece is a fake defender: if it recaptures, it exposes the king (illegal) or something big behind it.\n" +
                    "• The king can only recapture if the square isn't attacked by anything else.\n" +
                    "• An OVERLOADED defender guards two things at once — it can only take back on one of them."),
        ),
        "loose" to listOf(
            TeachCard("LPDO — Loose Pieces Drop Off",
                "Grandmaster John Nunn's rule: undefended pieces are where tactics happen. Almost every fork and double attack hits at least one piece that nobody defends. So the habit is simple: after every move — yours and theirs — glance for undefended pieces on BOTH sides. Yours need a guard or a better square; theirs are targets for a double attack."),
            TeachCard("Common mistakes",
                "• Only checking your own pieces: their loose pieces are your chances.\n" +
                    "• Thinking 'defended once' is safe forever: one more attacker and it falls (see the counting lesson).\n" +
                    "• Leaving a piece loose 'for one move' in a tense position: that's exactly when the fork appears."),
            TeachCard("Worked example", "A real game position: a piece was left undefended and it gets won.", example = listOf("hangingPiece")),
        ),
        "hanging" to listOf(
            TeachCard("The capture checklist",
                "Before taking anything, run four quick steps:\n1. LIST every enemy piece your pieces attack.\n2. COUNT attackers vs defenders on each one.\n" +
                    "3. CHEAPEST attacker first: if your attacker is worth less than the target, the capture usually wins.\n" +
                    "4. RECHECK: imagine the capture made. What are THEIR checks and captures now? Did your capturing piece stop defending something, or open a line?"),
            TeachCard("Common mistakes",
                "• Poisoned pieces: the capture loses to a check, a fork, or a back-rank mate.\n" +
                    "• Taking with the wrong piece: often only one of two captures wins.\n" +
                    "• In-between moves (zwischenzug): before recapturing, they play a check or a bigger threat first. Always ask 'do they have to take back right away?'"),
            TeachCard("Worked example", "Spot what's hanging — then see how the capture works out.", example = listOf("hangingPiece", "trappedPiece")),
        ),
        "threat" to listOf(
            TeachCard("How to find their threat in 3 steps",
                "1. Look at the piece they JUST moved: what does it attack now that it didn't before?\n" +
                    "2. Look BEHIND it: did the move open a line for a bishop, rook or queen?\n" +
                    "3. Imagine it were their move again: list their checks and captures. Does one of them win material or mate?\n" +
                    "If the answer to 3 is no, there is no real threat — play your own plan."),
            TeachCard("Common mistakes",
                "• Defending against fake threats: if their capture loses material, it isn't a threat. Don't waste a tempo.\n" +
                    "• Passive defence: often the best answer is a counter-threat or a check, not a retreat.\n" +
                    "• Only looking at the last move: a threat can come from a piece that moved earlier and was waiting."),
            TeachCard("Worked example", "Here the right move is a defensive one — see why the obvious moves fail.", example = listOf("defensiveMove")),
        ),
        "blundercheck" to listOf(
            TeachCard("The three Recheck questions",
                "With your move chosen but NOT played, ask:\n1. After it, what are ALL their checks?\n2. What are ALL their captures?\n3. What did my moving piece stop defending (squares, pieces, the back rank)?\n" +
                    "If any answer wins material or mates, find another move. This takes 3–5 seconds and removes most blunders in blitz."),
            TeachCard("Common mistakes",
                "• Moving a defender away: the piece you moved was the only guard of something.\n• Forgetting the back rank: no escape square for your king.\n" +
                    "• Leaving a piece loose after the move, ready to be forked.\n• Skipping the check when 'the move is obvious' — that's exactly when blunders happen."),
        ),
        "checks" to listOf(
            TeachCard("Why checks come first",
                "A check limits their reply to a few moves: move the king, block, or capture the checker. Fewer replies means you can calculate the line to the end. That's why strong players look at EVERY check first — even ones that look silly. Many winning combinations start with a check that 'loses' a piece."),
            TeachCard("Worked example", "A short forcing line that starts with checks.", example = listOf("mateIn2", "exposedKing")),
        ),
        "captures" to listOf(
            TeachCard("Order of operations",
                "After checks, look at captures — they also force a reply (usually a recapture). For each capture: what do you win, what do you lose when they take back, and is the recapture really forced? Prefer captures that come WITH a threat (capture + attack something else), because they leave the opponent no time."),
            TeachCard("Removing the defender",
                "Sometimes the capture itself doesn't win — it removes the piece that defended something else. Ask: 'what was that piece guarding?' If you take the guard, the piece it guarded is now hanging.",
                example = listOf("capturingDefender", "hangingPiece")),
        ),
        "mate1" to listOf(
            TeachCard("How to check for mate",
                "For each check, ask three questions:\n1. Can the king MOVE to a safe square?\n2. Can the check be BLOCKED?\n3. Can the checking piece be CAPTURED?\n" +
                    "If all three are 'no', it's mate. Typical mating nets: the king's own pawns block its escape (back rank), or your pieces cover the squares around it."),
            TeachCard("Worked example", "Find the mate — then step through to see why the king has no escape.", example = listOf("mateIn1")),
        ),
        "fork" to listOf(
            TeachCard("How to find forks",
                "1. Pick TARGETS: the king, the queen, rooks, and any loose piece.\n2. Find squares that attack two targets at once.\n3. Can one of your pieces reach that square safely (or with check, so it doesn't matter)?\n" +
                    "Knight trick: a knight on a light square attacks only dark squares. Two targets on the same colour can be forked from a square of the other colour."),
            TeachCard("Common mistakes",
                "• Only looking for knight forks: queens, pawns, even kings fork too.\n• Forgetting the fork can be set up by a sacrifice that drags a piece onto the fork square.\n" +
                    "• Allowing forks: when two of your pieces stand a knight's jump apart from one square, ask if their knight can land there."),
            TeachCard("Worked example", "A real fork from a game. Find the square that hits two targets.", example = listOf("fork")),
        ),
        "pins" to listOf(
            TeachCard("Pins, skewers and how to use them",
                "PIN: the front piece is worth LESS than the one behind it. If the king is behind (absolute pin), the front piece can't move at all; otherwise moving it loses the bigger piece.\n" +
                    "SKEWER: the reverse — the bigger piece is in front; it moves away and you take the piece behind.\n" +
                    "Exploit a pin: attack the pinned piece again (often with a pawn), because it can't run away. And remember: a pinned piece doesn't really defend."),
            TeachCard("Worked example", "A pin from a real game — watch how the pinned piece is attacked.", example = listOf("pin", "skewer")),
        ),
        "discovered" to listOf(
            TeachCard("Why discovered attacks are so strong",
                "Two pieces attack at once: the one that moves AND the one behind it. If the hidden piece gives check, the moving piece can go anywhere — even take a defended queen — because the opponent must answer the check first. A double check (both pieces give check) can only be answered by a king move."),
            TeachCard("Worked example", "One move, two attackers.", example = listOf("discoveredAttack", "discoveredCheck", "doubleCheck")),
        ),
        "matepatterns" to listOf(
            TeachCard("The patterns to know by heart",
                "• Back rank: a rook or queen mates on the 8th/1st rank; the king is trapped by its own pawns.\n" +
                    "• Smothered: a knight mates a king surrounded by its own pieces (often after a queen sacrifice).\n" +
                    "• Arabian: rook and knight together in the corner.\n• Anastasia: knight plus rook or queen on the edge file.\n" +
                    "Learn them as pictures — in a game you recognise the picture, then check the moves."),
            TeachCard("Worked example: back rank", "The classic weakness: no escape square for the king.", example = listOf("backRankMate")),
            TeachCard("Worked example: mate in two", "First a forcing move, then mate.", example = listOf("mateIn2")),
        ),
        "worst" to listOf(
            TeachCard("How to judge a piece",
                "Ask three questions about each of your pieces:\n1. How many SAFE squares can it go to?\n2. Does it attack anything or control important squares (centre, enemy king area)?\n3. Is it doing an important job (defending)?\n" +
                    "The piece with the fewest squares and no job is your worst piece. Find it a square where it does more — that's a plan."),
            TeachCard("Common mistakes",
                "• Moving your best piece again and again while others sleep.\n• 'Improving' a piece that was defending something — check what it guards first.\n" +
                    "• Forgetting the rooks: a rook behind its own pawns does nothing; put it on an open or half-open file."),
        ),
        "breaks" to listOf(
            TeachCard("When and where to break",
                "A pawn break opens lines. Open lines help the side whose pieces are READY: rooks on the file that opens, bishops on the diagonal.\n" +
                    "Where: attack the enemy pawn chain at its BASE (the pawn that defends the others).\n" +
                    "When: after your pieces are behind the break — not before. Then Recheck: does the push lose a pawn or open your own king?"),
            TeachCard("Golden squares (outposts)",
                "A square in the enemy half, protected by your pawn, that no enemy pawn can ever attack. A knight there is often as strong as a rook: it can't be chased away and it hits the enemy position. Create them by fixing enemy pawns; occupy them with knights first."),
        ),
        "opening" to listOf(
            TeachCard("Common opening mistakes at club level",
                "• Bringing the queen out early: it gets chased and you lose time.\n• Moving the same piece twice before all pieces are out.\n" +
                    "• Too many pawn moves: each pawn move is a move a piece didn't develop.\n• Not castling: the king in the centre is the target of most early tactics.\n" +
                    "• Grabbing pawns while behind in development."),
            TeachCard("Worked example", "An opening position where a principle was broken and punished.", example = listOf("opening")),
        ),
        "thermo" to listOf(
            TeachCard("Your 5+3 time budget",
                "With 5 minutes plus 3 seconds per move:\n• CALM positions: 2–5 seconds. Make a good, safe move and bank time.\n" +
                    "• TENSE: 8–15 seconds. Run RADAR and compare two candidates.\n• CRITICAL: 20–40 seconds. This is where games are decided; use the time you saved.\n" +
                    "Most blitz losses at club level come from spending time evenly — too long on easy moves, too little on the critical one."),
        ),
    )
}
