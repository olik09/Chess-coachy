package com.chesscoachy.learn

/**
 * The teaching pages of each lesson, shown before the worked example:
 *  1. [idea]     — what it is and why it works
 *  2. [spot]     — how to find it at the board, step by step
 *  3. [mistakes] — what club players get wrong
 * General chess knowledge only; every concrete position comes from verified content.
 */
data class Theory(val idea: String, val spot: List<String>, val mistakes: List<String>)

object LessonTheory {
    private fun t(idea: String, spot: List<String>, mistakes: List<String>) = Theory(idea, spot, mistakes)

    val byLesson: Map<String, Theory> = mapOf(
        "l01" to t(
            "Most blunders happen because a player looks at their own idea and never checks what's forcing. Checks, captures and threats limit the opponent's replies, so they're the moves you can calculate to the end. Scanning them first, every move, is the habit that separates 1500+ players from 1000s.",
            listOf("List every CHECK you have — even silly ones.", "List every CAPTURE: what you take, and what you lose if they take back.", "List every THREAT: a move that attacks something bigger or undefended.", "Play the forcing move that works; if none does, play your plan."),
            listOf("Looking only at the obvious capture and missing a check that wins more.", "Skipping the scan when you feel the position is quiet — that's when tactics hide.", "Scanning only for yourself: run CCT for the opponent too before you move."),
        ),
        "l02" to t(
            "An undefended (loose) piece can be taken for free, and it's the favourite target of forks and double attacks. Grandmaster John Nunn's rule: Loose Pieces Drop Off. If you see an enemy piece nobody protects, look for a way to attack it — often together with something else.",
            listOf("Go through their pieces one by one: is it defended at all?", "For each loose piece: which of your pieces can attack it right now?", "Count: if you take, can they take back? If not, it's free.", "Recheck: does taking it allow a check or a bigger threat against you?"),
            listOf("Taking a 'free' piece that is actually defended by a piece far away (a long diagonal or file).", "Forgetting your own loose pieces — the same rule works against you.", "Grabbing material while your king is in danger."),
        ),
        "l03" to t(
            "Checkmate ends the game, so it beats every material gain. A king stuck behind its own pawns (no 'luft') can be mated by a single rook or queen on the back rank. Many games below 1500 are lost to a mate in one that nobody looked for.",
            listOf("Find every check you have.", "For each check ask: can the king MOVE to a safe square?", "Can the check be BLOCKED? Can the checking piece be CAPTURED?", "Three 'no' answers = checkmate. Play it."),
            listOf("Seeing a strong check and playing it without checking for mate first.", "Forgetting that a piece far away may cover the escape square or capture the checker.", "Leaving your own back rank weak: give your king an escape square (h3/g3 or h6/g6) when it's safe."),
        ),
        "l04" to t(
            "A fork is one piece attacking two targets at once — the opponent can save only one. Knights are the best forkers: their jump can't be blocked, and a knight attack can't be answered by moving a piece in between. A royal fork hits the king and the queen; the king must move, and the queen falls.",
            listOf("Pick the targets: the king, the queen, rooks, and any loose piece.", "Find a square that attacks two targets at the same time.", "Check if your knight can reach that square — safely, or with check so it doesn't matter.", "Make sure the fork doesn't just lose your knight for nothing."),
            listOf("Only looking at the knight's forward jumps — forks often come from backward moves.", "Forking two pieces that defend each other (they move one and the other is protected).", "Not noticing their knight forks against your king and queen."),
        ),
        "l05" to t(
            "A pin freezes a piece in front of a more valuable one. With the king behind it (absolute pin) the piece can't move at all — it's illegal. With a queen or rook behind it (relative pin) moving it loses the bigger piece. A pinned piece is a sitting target: attack it again, often with a pawn.",
            listOf("Look along files, ranks and diagonals that go through two of their pieces.", "If the back piece is bigger (king, queen, rook), you have a pin.", "Attack the pinned piece again — it can't run away.", "Remember: a pinned piece doesn't really defend anything."),
            listOf("Counting a pinned piece as a defender (it often can't recapture).", "Pinning with a piece that can be chased away by a pawn with tempo.", "Walking your own king or queen onto the same line as one of your pieces."),
        ),
        "l06" to t(
            "A skewer is a reverse pin: the valuable piece is in front, it must move, and you take the piece behind it. A discovered attack happens when one piece moves out of the way and unmasks an attack by the piece behind it — two attacks with one move. If the unmasked piece gives check, the moving piece can go anywhere, even take a defended queen.",
            listOf("Look for two enemy pieces on one line (skewer) — biggest piece in front.", "Look for your own piece standing between your rook/bishop/queen and an enemy target (discovery).", "Move the front piece WITH a threat of its own: check, capture or attack.", "They can't answer both attacks."),
            listOf("Moving the front piece to a quiet square — the discovery is wasted without a second threat.", "Missing discovered checks against your own king.", "Skewering pieces that can simply be defended after the big one moves."),
        ),
        "l07" to t(
            "The opening is a race to get your pieces working. Pawns in the centre (e4, d4 / e5, d5) give your pieces space; knights and bishops brought out quickly control the centre and prepare castling. Every move that doesn't develop or fight for the centre is a move your opponent gets for free.",
            listOf("Put a pawn in the centre (e/d-pawn) on move one.", "Bring out knights first, usually toward the centre (Nf3, Nc3).", "Develop bishops to active diagonals.", "Castle, then connect your rooks."),
            listOf("Moving the same piece twice before the others are out.", "Pushing many flank pawns (a, b, g, h) early.", "Bringing the queen out early where it gets chased with tempo."),
        ),
        "l08" to t(
            "A king in the centre is in danger as soon as the centre opens: files and diagonals point straight at it. Castling moves the king behind a wall of pawns and brings a rook toward the centre in one move. Castle early unless there is a concrete tactic to play first.",
            listOf("Ask: is my king still on e1/e8 while the centre is opening?", "Clear the pieces between king and rook (knight and bishop).", "Castle to the side with the healthier pawn wall.", "After castling, avoid pushing the pawns in front of your king without a reason."),
            listOf("Delaying castling to grab a pawn.", "Castling into an attack (where their pieces and pawns already point).", "Moving the f-pawn early, weakening the king's diagonal."),
        ),
        "l09" to t(
            "When the opponent brings the queen out early, punish it by developing with tempo: each of your developing moves also attacks the queen, so she has to move again while your pieces come out for free. Soon you're several moves ahead in development.",
            listOf("Spot their queen out early (move 2–6).", "Find a developing move that attacks it (knight or bishop, or a pawn).", "Make sure the attacking piece is safe.", "Keep developing — don't chase the queen with the same piece again and again."),
            listOf("Moving your own queen out to fight theirs.", "Chasing the queen with pawn moves that weaken your position.", "Grabbing a pawn the queen offers instead of developing."),
        ),
        "l10" to t(
            "Many pieces are defended only once. If you capture or chase away that one defender, the piece it protected is left hanging. The capture of the defender may even 'lose' material — the win comes on the next move.",
            listOf("Find the piece you'd like to win.", "Ask: what defends it? Is that defender itself attackable?", "Capture, attack or chase the defender.", "Then take the piece that was protected."),
            listOf("Taking the target first, when the defender just recaptures.", "Forgetting that the defender may have a counter-capture.", "Not checking whether a second defender exists."),
        ),
        "l11" to t(
            "Deflection forces a defender away from the square or piece it guards — usually with a capture or check it must answer. A decoy (attraction) lures a piece, often the king, onto a square where a tactic works, typically through a sacrifice.",
            listOf("Find an enemy piece with an important job (guarding a square, a piece, the back rank).", "Look for a forcing move that makes it leave that job.", "Or: is there a square where their king or queen would be forked or mated?", "Use a check or capture to drag it there."),
            listOf("Deflecting with a quiet move — the opponent ignores it.", "Not calculating what happens after the defender takes your bait.", "Missing that the defender has another way to keep its job."),
        ),
        "l12" to t(
            "An overloaded piece has two jobs at once — for example guarding a piece and the back rank. Make it do one job, and the other falls. Overload is the logic behind many combinations that look like sacrifices.",
            listOf("For each enemy defender, list what it guards.", "If one piece guards two things, attack one of them.", "When it takes or moves to defend that, the other job is abandoned.", "Collect the second target."),
            listOf("Attacking the target defended twice instead of the overloaded defender.", "Not noticing your own overloaded pieces (often the queen or a back-rank rook)."),
        ),
        "l13" to t(
            "The back-rank mate works when the king is boxed in by its own pawns and only one or two pieces defend the 8th (or 1st) rank. Remove, deflect or overload those defenders, and a rook or queen mates on the back rank.",
            listOf("Check: does their king have an escape square (luft)?", "Count the defenders of their back rank.", "Remove or deflect them — often with a sacrifice or capture.", "Deliver mate on the back rank."),
            listOf("Checking on the back rank when a defender can still capture or block.", "Ignoring your own back rank while attacking theirs."),
        ),
        "l14" to t(
            "The queen is strong enough to mate on her own — next to the king — as long as another piece protects her so the king can't capture. Typical partners: a bishop on the long diagonal, a knight near the king, or a pawn on the 6th/3rd rank.",
            listOf("Find the squares right next to their king.", "Which of them can your queen reach?", "Is that square protected by your bishop, knight or pawn?", "Check the king's other escapes — then mate."),
            listOf("Putting the queen next to the king without support — the king just takes it.", "Forgetting a defender that can capture the queen."),
        ),
        "l15" to t(
            "Classic mates are pictures to memorise. Smothered mate: a knight mates a king surrounded by its own pieces. Arabian mate: rook and knight trap the king in the corner. Anastasia's mate: knight plus rook or queen mate a king on the edge file. Recognising the picture tells you where to look.",
            listOf("Look at the king's surroundings: is it boxed in by its own pieces?", "Is it on the edge or in the corner?", "Which picture fits: smothered, Arabian, Anastasia?", "Find the checks that build that picture."),
            listOf("Calculating from scratch instead of recognising the pattern.", "Giving the king an escape square with the move before the mate."),
        ),
        "l16" to t(
            "In the endgame the king becomes a strong piece. In pawn endings it escorts pawns and attacks enemy pawns. The opposition — kings facing each other with one square between, and the other side to move — forces the enemy king to give way.",
            listOf("Bring your king toward the centre and the pawns.", "Count: whose king reaches the key squares first?", "Take the opposition when the kings meet.", "Use the moment the enemy king steps aside to advance."),
            listOf("Leaving the king passive at the edge.", "Pushing pawns before the king supports them.", "Losing the opposition by moving the king to the wrong square."),
        ),
        "l17" to t(
            "A passed pawn has no enemy pawns in front of it or on the next files. It must be stopped by pieces, which ties them down. Push it while the enemy king is far away — count the squares to promotion against the moves the king needs.",
            listOf("Look for a pawn that's already passed, or a pawn majority that can create one.", "Count: can the enemy king catch it?", "Push, using your pieces to cover the path.", "Watch for their counter-passer."),
            listOf("Keeping the passed pawn at home instead of pushing it.", "Pushing without checking if it just gets captured.", "Ignoring the opponent's passed pawn."),
        ),
        "l18" to t(
            "In rook endings an active rook wins half the battle. One key technique: use your rook to cut the enemy king off along a file or rank, so it can't reach your passed pawn. Keep the rook behind passed pawns — yours or theirs.",
            listOf("Find the file or rank that separates their king from your pawn.", "Put your rook on it to cut the king off.", "Push the pawn with your king's help.", "Keep your rook active — never passive behind its own pawn."),
            listOf("Putting the rook in front of your own passed pawn.", "Letting the enemy king walk to your pawn.", "Using the rook passively to defend pawns."),
        ),
        "l19" to t(
            "A pawn chain is a diagonal line of pawns that defend each other. The base — the last pawn, defended by no other pawn — is its weak point. Attack the base with a pawn break and the whole chain becomes shaky.",
            listOf("Find their pawn chain and its base (the pawn nobody protects).", "Which of your pawns can attack the base?", "Prepare the break with pieces behind it.", "Break when you're ready, opening lines toward that side."),
            listOf("Attacking the head of the chain (it's defended).", "Breaking before your pieces are ready."),
        ),
        "l20" to t(
            "An isolated queen's pawn (IQP) has no pawns on the next files, so it can't be defended by pawns. With it you get space and active pieces; against it you blockade the square in front of it (usually with a knight) and trade pieces to reach a good endgame.",
            listOf("Whose IQP is it?", "Against it: put a piece on the square in front of it and trade pieces.", "With it: keep pieces, attack the kingside, use the e5/c5 squares.", "Push the IQP when it opens lines for your pieces."),
            listOf("Trading pieces when you have the IQP.", "Letting the IQP advance when you're the defender."),
        ),
        "l21" to t(
            "A pawn break pushes a pawn to attack an enemy pawn, opening lines for your rooks and bishops. In a minority attack, two pawns attack three on one wing to create weaknesses. Breaks decide middlegames because they change the structure.",
            listOf("Find pawns that can step forward to touch an enemy pawn.", "Ask which files or diagonals would open.", "Are your pieces ready on those lines?", "Break — and Recheck that the push doesn't lose a pawn."),
            listOf("Pushing pawns that don't attack anything.", "Breaking while your pieces are still undeveloped."),
        ),
        "l22" to t(
            "A bishop is 'bad' when its own pawns stand on its colour and block it. A bad bishop defends but rarely attacks. Fix it by bringing it outside the pawn chain, trading it, or moving the pawns.",
            listOf("Look at each bishop: are many of its own pawns on its colour?", "Count the safe squares it can reach.", "Find a route outside the pawn chain.", "Or trade it for an active enemy piece."),
            listOf("Putting your pawns on the same colour as your only bishop.", "Trading your good bishop and keeping the bad one."),
        ),
        "l23" to t(
            "An outpost is a square in the enemy half, defended by your pawn, that no enemy pawn can ever attack. A knight there can't be chased away and dominates the position.",
            listOf("Find holes: squares their pawns can no longer attack.", "Is one protected by your pawn?", "Bring a knight there — the shortest safe route.", "Trade the enemy pieces that could take it."),
            listOf("Putting the knight on a square a pawn can still attack.", "Rushing the knight there while it can be exchanged."),
        ),
        "l24" to t(
            "Rooks need open lines. Put them on open files (no pawns) or half-open files (no own pawn). A rook on the 7th rank attacks pawns from the side and traps the enemy king.",
            listOf("Find open and half-open files.", "Put a rook (or two — doubled) on the best one.", "Look for a way to invade the 7th rank.", "Use the rook to attack pawns or the king."),
            listOf("Leaving rooks in the corner behind their own pawns.", "Putting a rook on a file that's about to be closed."),
        ),
        "l25" to t(
            "Strong players don't play the first move they see. They write a shortlist of 2–3 candidates — forcing moves first — and compare them by looking at the opponent's best reply to each. It takes a few seconds and stops 'hope chess'.",
            listOf("Run CCT: list checks, captures and threats.", "Add the best quiet improving move.", "For each candidate, find their best reply.", "Pick the candidate whose worst case is best."),
            listOf("Calculating one line deeply and missing a better first move.", "Not looking for the opponent's best reply."),
        ),
        "l26" to t(
            "A zwischenzug (in-between move) is a forcing move played instead of the 'obvious' recapture. A check or a bigger threat first changes the position — then you recapture under better conditions.",
            listOf("Before recapturing, stop: do I have a check?", "Do I have a threat bigger than the material on the board?", "Play the in-between move.", "Recapture afterwards — the piece is still hanging."),
            listOf("Recapturing automatically.", "Missing the opponent's in-between move after your capture."),
        ),
        "l27" to t(
            "Sometimes the winning move is quiet: no check, no capture, just a move that creates two threats or takes away the last defence. These are the hardest tactics because the CCT scan doesn't flag them.",
            listOf("If no forcing move works, look for a quiet move with a threat.", "Ask which squares their pieces need — and take them away.", "Look for a move that creates two threats at once.", "Verify they have no strong check in reply."),
            listOf("Giving up when no check or capture works.", "Playing a quiet move that allows a counter-check."),
        ),
        "l28" to t(
            "Prophylaxis means asking 'what does my opponent want?' and stopping it before it happens. A small defensive move can kill their whole plan and leave them with nothing to do.",
            listOf("Imagine it's their move: what would they love to play?", "Is it dangerous (a threat, a break, a strong square)?", "Find the move that stops it — ideally one that also improves your position.", "Then continue your own plan."),
            listOf("Defending against threats that don't exist.", "Playing only for your own plan and getting hit."),
        ),
        "l29" to t(
            "When kings castle on opposite sides, both sides can throw pawns at the enemy king without weakening their own. It becomes a race: the first attack to open lines usually wins.",
            listOf("Check: are the kings on opposite wings?", "Push the pawns in front of their king (g, h or a, b).", "Open files for your rooks toward their king.", "Count tempo: defend only if their attack is faster."),
            listOf("Defending passively instead of racing.", "Pushing pawns on your own king's side."),
        ),
        "l30" to t(
            "A sacrifice gives material for something concrete: opening the king, winning time, or getting a dominant piece. An exchange sacrifice gives a rook for a minor piece to destroy a key defender or structure.",
            listOf("Find the key defender of their king or position.", "Can you destroy it by giving material?", "Calculate the forcing follow-up.", "Sacrifice only if the follow-up is clear."),
            listOf("Sacrificing on hope without a follow-up.", "Forgetting the opponent can decline the sacrifice."),
        ),
        "l31" to t(
            "Two rook-ending positions every player must know. Lucena (winning): the king is in front of its pawn on the 7th; build a 'bridge' with the rook on the 4th rank to block checks. Philidor (drawing): keep your rook on the 6th rank until the pawn advances, then check from behind.",
            listOf("Lucena: cut the enemy king off with your rook first.", "Lucena: bring the rook to the 4th rank to shield your king from checks.", "Philidor: keep the rook on the 6th rank (3rd from your side).", "Philidor: when their pawn reaches the 6th, give checks from far behind."),
            listOf("Lucena: walking the king out without the bridge — the checks never stop.", "Philidor: leaving the rook passive on the back rank."),
        ),
        "l32" to t(
            "Knights are best in closed positions with fixed pawns and outposts; bishops are best in open positions with pawns on both wings. In minor-piece endings, the better piece decides the game.",
            listOf("Look at the pawns: open or closed? One wing or two?", "Decide which piece is better here.", "Improve your piece's activity.", "Create a second weakness the other piece can't defend."),
            listOf("Putting pawns on the colour of your own bishop.", "Leaving the knight passive away from the action."),
        ),
        "l33" to t(
            "An extra pawn usually wins — if you convert calmly. Trade pieces (not pawns), activate your king, and create a passed pawn. Every trade makes the extra pawn more important.",
            listOf("Trade pieces when you can, especially the active ones.", "Bring your king toward the centre.", "Create a passed pawn from your majority.", "Avoid giving the opponent counterplay."),
            listOf("Trading pawns instead of pieces.", "Rushing and allowing counterplay against your king."),
        ),
        "l34" to t(
            "In blitz, most games are lost to a threat that wasn't seen. Even with little time, the first question stays the same: what did their last move threaten? The answer takes a second and saves the game.",
            listOf("Look at their last move: what does that piece attack now?", "Did it open a line for another piece?", "If there's a real threat, deal with it first.", "Otherwise play the most useful move quickly."),
            listOf("Skipping the threat check when short of time.", "Panicking over fake threats."),
        ),
        "l35" to t(
            "In 5+3 a good move played quickly beats a perfect move that costs the game on time. Use forcing moves and simple solutions; save your time for critical positions.",
            listOf("Spend 2–5 seconds on calm positions.", "Take the first forcing move that clearly works.", "Prefer simple, safe moves to complicated ones.", "Use the 3-second increment: don't let the clock drop below 30 seconds."),
            listOf("Spending a minute on an easy move.", "Calculating long lines when a simple win exists."),
        ),
        "l36" to t(
            "When you're worse, passive defence usually loses slowly. Create problems instead: checks, threats, sacrifices, passed pawns. In blitz, opponents often go wrong under pressure.",
            listOf("Find their weakest point (king, loose piece, back rank).", "Make forcing moves that ask questions.", "Avoid trading pieces when behind in material.", "Set traps: moves where the natural reply loses."),
            listOf("Giving up mentally when worse.", "Trading down into a lost endgame."),
        ),
    )

    fun of(id: String): Theory? = byLesson[id]
}
