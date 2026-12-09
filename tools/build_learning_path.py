#!/usr/bin/env python3
"""Builds the verified positions for the 36-lesson Learning Path (assets/content/learning_path.json).

Sources
  * Tactical lessons: Lichess puzzles (CC0) filtered by theme AND by a concrete board predicate
    (e.g. "the forking move is a knight move", "the mating square is guarded by a bishop/knight").
  * Positional lessons: real game positions (the Lichess puzzle start positions) where Stockfish's
    best move IS the concept (castling, a knight to an outpost, a rook to the 7th, a pawn break...).
  * Lucena / Philidor: generated rook endings, kept only when Stockfish confirms the plan.

Verification (every player move of every item)
  depth 16 MultiPV 5: the stored move must be within 30 cp of the best (or mate when the best mates);
  every move that good is stored as an accepted alternative; positions where more than 4 moves are
  that good, or where the 5th line is still that good, are dropped (ambiguous).
  depth 20 re-check: the stored move must still be within 30 cp of the best.
usage: build_learning_path.py lichess_db_puzzle.csv.zst stockfish out.json [max_rows]"""
import csv, io, json, random, sys, zstandard, chess, chess.engine

SRC, SF, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
MAX_ROWS = int(sys.argv[4]) if len(sys.argv) > 4 else 3_000_000
WANT = 12                     # 1 hook + 2 guided + up to 9 challenges
MATE = 10000
eng = chess.engine.SimpleEngine.popen_uci(SF, timeout=60)
eng.configure({"Threads": 4, "Hash": 256})
random.seed(7)

VAL = {chess.PAWN: 1, chess.KNIGHT: 3, chess.BISHOP: 3, chess.ROOK: 5, chess.QUEEN: 9, chess.KING: 0}
def mat(b, c): return sum(VAL[p.piece_type] for p in b.piece_map().values() if p.color == c)
def only(b, types): return all(p.piece_type in types for p in b.piece_map().values())
def sc(info, pov): return info["score"].pov(pov).score(mate_score=MATE)
def is_dev(b, m):
    p = b.piece_at(m.from_square)
    home = 0 if b.turn else 7
    if p.piece_type in (chess.KNIGHT, chess.BISHOP) and chess.square_rank(m.from_square) == home: return True
    return p.piece_type == chess.PAWN and chess.square_file(m.from_square) in (2, 3, 4) and not b.is_capture(m)
def attacks_queen_after(b, m):
    a = b.copy(); a.push(m)
    q = a.pieces(chess.QUEEN, a.turn)
    return any(sq in a.attacks(m.to_square) for sq in q)
def enemy_pawn_attackers_possible(b, sq, me):
    f, r = chess.square_file(sq), chess.square_rank(sq)
    for s in b.pieces(chess.PAWN, not me):
        fs, rs = chess.square_file(s), chess.square_rank(s)
        if abs(fs - f) == 1 and ((rs > r) if me else (rs < r)): return True
    return False
def outpost(b, sq, me):
    rel = chess.square_rank(sq) if me else 7 - chess.square_rank(sq)
    if not 3 <= rel <= 5: return False
    if not any(b.piece_at(a) == chess.Piece(chess.PAWN, me) for a in b.attackers(me, sq)): return False
    return not enemy_pawn_attackers_possible(b, sq, me)
def pawn_break(b, m):
    if b.piece_type_at(m.from_square) != chess.PAWN or b.is_capture(m) or m.promotion: return None
    a = b.copy(); a.push(m)
    hits = [t for t in a.attacks(m.to_square) if a.piece_at(t) == chess.Piece(chess.PAWN, not b.turn)]
    return hits or None
def chain_base(b, sq, color):
    """Pawn on sq is the base of a chain: no own pawn defends it, and it defends an own pawn."""
    defenders = [a for a in b.attackers(color, sq) if b.piece_type_at(a) == chess.PAWN]
    defends = [t for t in b.attacks(sq) if b.piece_at(t) == chess.Piece(chess.PAWN, color)]
    return not defenders and bool(defends)
def isolated_d(b, color):
    ps = b.pieces(chess.PAWN, color)
    files = {chess.square_file(s) for s in ps}
    return 3 in files and 2 not in files and 4 not in files
def file_open(b, f):
    return not any(chess.square_file(s) == f for s in b.pieces(chess.PAWN, chess.WHITE) | b.pieces(chess.PAWN, chess.BLACK))
def middlegame(b): return bool(b.pieces(chess.QUEEN, True) | b.pieces(chess.QUEEN, False)) and mat(b, True) + mat(b, False) >= 40

# ---------------------------------------------------------------- lesson specs
# Lichess lessons: (themes-any, rating range, predicate(board_at_start, solution_moves, themes))
def first(b, sol): return sol[0]
def L01(b, s, t): return len(s) <= 3 and (b.is_capture(s[0]) or b.gives_check(s[0])) and not ("mateIn1" in t)
def L02(b, s, t): return b.is_capture(s[0]) and len(s) <= 3
def L03(b, s, t): return len(s) == 1
def L04(b, s, t):
    for i in range(0, len(s), 2):
        bb = b.copy()
        for m in s[:i]: bb.push(m)
        if bb.piece_type_at(s[i].from_square) == chess.KNIGHT:
            a = bb.copy(); a.push(s[i])
            tg = [x for x in a.attacks(s[i].to_square) if a.piece_at(x) and a.piece_at(x).color != bb.turn and a.piece_type_at(x) in (chess.KING, chess.QUEEN, chess.ROOK)]
            if len(tg) >= 2: return True
    return False
def L12(b, s, t):
    if len(s) < 2: return False
    a = b.copy(); a.push(s[0])
    rep = s[1]; pc = a.piece_at(rep.from_square)
    guarded = [x for x in a.attacks(rep.from_square) if a.piece_at(x) and a.piece_at(x).color == pc.color and a.piece_type_at(x) != chess.PAWN]
    return len(guarded) >= 2
def L14(b, s, t):
    bb = b.copy()
    for m in s[:-1]: bb.push(m)
    last = s[-1]
    if bb.piece_type_at(last.from_square) != chess.QUEEN: return False
    a = bb.copy(); a.push(last)
    if not a.is_checkmate(): return False
    return any(a.piece_type_at(x) in (chess.BISHOP, chess.KNIGHT) for x in a.attackers(not a.turn, last.to_square))
def L16(b, s, t): return only(b, {chess.KING, chess.PAWN}) and b.piece_type_at(s[0].from_square) == chess.KING
def L17(b, s, t): return b.piece_type_at(s[0].from_square) == chess.PAWN and len(b.pieces(chess.QUEEN, True) | b.pieces(chess.QUEEN, False)) == 0
def L18(b, s, t): return only(b, {chess.KING, chess.PAWN, chess.ROOK}) and b.piece_type_at(s[0].from_square) == chess.ROOK
def L27(b, s, t): return not b.is_capture(s[0]) and not b.gives_check(s[0])
def L28(b, s, t): return not b.is_capture(s[0]) and not b.gives_check(s[0]) and len(s) <= 3
def L30(b, s, t): return len(s) >= 3
def L33(b, s, t): return 1 <= mat(b, b.turn) - mat(b, not b.turn) <= 2 and not (b.pieces(chess.QUEEN, True) | b.pieces(chess.QUEEN, False))
def L34(b, s, t): return len(s) <= 3
def L35(b, s, t): return len(s) <= 3
def L36(b, s, t): return mat(b, b.turn) - mat(b, not b.turn) <= -2
def anyp(b, s, t): return True

LICHESS = {
    "l01": ({"hangingPiece", "short", "oneMove"}, (850, 1150), L01),
    "l02": ({"hangingPiece"}, (850, 1200), L02),
    "l03": ({"mateIn1", "backRankMate"}, (850, 1200), L03),
    "l04": ({"fork"}, (900, 1250), L04),
    "l05": ({"pin"}, (900, 1250), anyp),
    "l06": ({"skewer", "discoveredAttack"}, (900, 1250), anyp),
    "l10": ({"capturingDefender"}, (1100, 1450), anyp),
    "l11": ({"deflection", "attraction"}, (1100, 1450), anyp),
    "l12": ({"deflection"}, (1100, 1500), L12),
    "l13": ({"backRankMate"}, (1100, 1550), lambda b, s, t: len(s) >= 3),
    "l14": ({"mateIn2", "mateIn3"}, (1100, 1550), L14),
    "l15": ({"smotheredMate", "arabianMate", "anastasiaMate"}, (1000, 1700), anyp),
    "l16": ({"pawnEndgame"}, (1100, 1550), L16),
    "l17": ({"advancedPawn", "promotion"}, (1100, 1550), L17),
    "l18": ({"rookEndgame"}, (1100, 1550), L18),
    "l25": ({"advantage"}, (1350, 1700), lambda b, s, t: "middlegame" in t),
    "l26": ({"intermezzo"}, (1350, 1750), anyp),
    "l27": ({"quietMove"}, (1350, 1750), L27),
    "l28": ({"defensiveMove"}, (1600, 2000), L28),
    "l30": ({"sacrifice"}, (1600, 2000), L30),
    "l32": ({"knightEndgame", "bishopEndgame"}, (1600, 2000), anyp),
    "l34": ({"defensiveMove"}, (1600, 2000), L34),
    "l35": ({"short", "oneMove"}, (1600, 2000), L35),
    "l36": ({"defensiveMove", "sacrifice", "advantage", "crushing", "equality"}, (1600, 2000), L36),
}

# Engine (positional) lessons: concept(board) -> set of moves that express the idea (cheap);
# Stockfish's best move must be one of them.
def C07(b):
    if not (3 <= b.fullmove_number <= 10) or b.is_check(): return set()
    return {m for m in b.legal_moves if is_dev(b, m) and not b.is_capture(m)}
def C08(b):
    if b.fullmove_number > 16 or b.is_check(): return set()
    return {m for m in b.legal_moves if b.is_castling(m)}
def C09(b):
    if b.fullmove_number > 12 or b.is_check(): return set()
    qs = b.pieces(chess.QUEEN, not b.turn)
    if not qs or (chess.D8 if b.turn else chess.D1) in qs: return set()
    return {m for m in b.legal_moves if not b.is_capture(m) and b.piece_type_at(m.from_square) in (chess.PAWN, chess.KNIGHT, chess.BISHOP) and attacks_queen_after(b, m)}
def C19(b):
    if not middlegame(b): return set()
    out = set()
    for m in b.legal_moves:
        h = pawn_break(b, m)
        if h and any(chain_base(b, x, not b.turn) for x in h): out.add(m)
    return out
def C20(b):
    if not middlegame(b): return set()
    me = b.turn; out = set()
    if isolated_d(b, not me):
        for s in b.pieces(chess.PAWN, not me):
            if chess.square_file(s) == 3:
                block = s - 8 if me else s + 8   # the square in front of their pawn (from their side)
                out |= {m for m in b.legal_moves if m.to_square == block and b.piece_type_at(m.from_square) in (chess.KNIGHT, chess.BISHOP) and not b.is_capture(m)}
    if isolated_d(b, me):
        out |= {m for m in b.legal_moves if b.piece_type_at(m.from_square) == chess.PAWN and chess.square_file(m.from_square) == 3 and not b.is_capture(m)}
    return out
def C21(b):
    if not middlegame(b): return set()
    return {m for m in b.legal_moves if pawn_break(b, m)}
def C22(b):
    if not middlegame(b): return set()
    me = b.turn; out = set()
    pawns = b.pieces(chess.PAWN, me)
    for s in b.pieces(chess.BISHOP, me):
        light = (chess.square_file(s) + chess.square_rank(s)) % 2 == 1
        same = sum(1 for p in pawns if ((chess.square_file(p) + chess.square_rank(p)) % 2 == 1) == light)
        if same >= 4 and same * 2 >= len(pawns) + 1:
            mob = len([t for t in b.attacks(s) if not b.piece_at(t) or b.piece_at(t).color != me])
            for m in b.legal_moves:
                if m.from_square == s and not b.is_capture(m):
                    a = b.copy(); a.push(m)
                    if len([t for t in a.attacks(m.to_square) if not a.piece_at(t) or a.piece_at(t).color != me]) > mob: out.add(m)
    return out
def C23(b):
    if not middlegame(b): return set()
    return {m for m in b.legal_moves if b.piece_type_at(m.from_square) == chess.KNIGHT and not b.is_capture(m) and outpost(b, m.to_square, b.turn)}
def C24(b):
    if not middlegame(b): return set()
    seventh = 6 if b.turn else 1
    return {m for m in b.legal_moves if b.piece_type_at(m.from_square) == chess.ROOK and not b.is_capture(m) and (
        (file_open(b, chess.square_file(m.to_square)) and not file_open(b, chess.square_file(m.from_square))) or
        (chess.square_rank(m.to_square) == seventh and chess.square_rank(m.from_square) != seventh))}
def C29(b):
    if not middlegame(b): return set()
    wk, bk = b.king(True), b.king(False)
    fw, fb = chess.square_file(wk), chess.square_file(bk)
    if not ((fw <= 2 and fb >= 5) or (fw >= 5 and fb <= 2)): return set()
    if chess.square_rank(wk) != 0 or chess.square_rank(bk) != 7: return set()
    ek = fb if b.turn else fw
    return {m for m in b.legal_moves if b.piece_type_at(m.from_square) == chess.PAWN and not b.is_capture(m) and abs(chess.square_file(m.from_square) - ek) <= 2}

def C33(b):
    # Real endgames where the side to move is already a pawn up (converting, not winning material).
    if b.pieces(chess.QUEEN, True) | b.pieces(chess.QUEEN, False) or b.is_check(): return set()
    if mat(b, b.turn) - mat(b, not b.turn) != 1 or mat(b, True) + mat(b, False) > 30: return set()
    return set(b.legal_moves)

ENGINE = {"l33": C33, "l07": C07, "l08": C08, "l09": C09, "l19": C19, "l20": C20, "l21": C21, "l22": C22, "l23": C23, "l24": C24, "l29": C29}

# ---------------------------------------------------------------- verification
def accepted(b, depth):
    """Moves within 30 cp of the best (or mating when the best mates). None if ambiguous."""
    ls = eng.analyse(b, chess.engine.Limit(depth=depth), multipv=5)
    best = sc(ls[0], b.turn)
    good = []
    for l in ls:
        s = sc(l, b.turn)
        if (best >= MATE - 200 and s >= MATE - 200) or best - s <= 30: good.append(l["pv"][0])
    if len(good) > 4 or (len(ls) == 5 and len(good) == 5): return None, best, ls
    return good, best, ls

def verify(start, sol, positional=False):
    """Returns per-player-ply alternatives, or None if the line isn't clean."""
    b = chess.Board(start); alts = []
    for i, m in enumerate(sol):
        if m not in b.legal_moves: return None
        if i % 2 == 0:
            good, best, ls = accepted(b, 16)
            if good is None or m not in good: return None
            if not positional and len(ls) > len(good):
                # a tactic must stand out: the best non-accepted move is clearly worse
                nxt = sc(ls[len(good)], b.turn)
                if best < MATE - 200 and best - nxt < 80: return None
            deep = eng.analyse(b, chess.engine.Limit(depth=20), multipv=2)
            dbest = sc(deep[0], b.turn)
            dm = dbest if deep[0]["pv"][0] == m else sc(eng.analyse(b, chess.engine.Limit(depth=20), root_moves=[m]), b.turn)
            if not ((dbest >= MATE - 200 and dm >= MATE - 200) or dbest - dm <= 30): return None
            alts.append(sorted(x.uci() for x in good))
        b.push(m)
    return alts

def item(start, sol, alts, rating, src, pre=None, last=None):
    return {"start": start, "pre": pre, "last": last, "sol": [m.uci() for m in sol], "alts": alts, "r": rating, "src": src}

import os
ONLY = set(filter(None, os.environ.get("ONLY", "").split(",")))
if ONLY:
    LICHESS = {k: v for k, v in LICHESS.items() if k in ONLY}
    ENGINE = {k: v for k, v in ENGINE.items() if k in ONLY}
result = {k: [] for k in list(LICHESS) + list(ENGINE) + (["l31"] if not ONLY or "l31" in ONLY else [])}
cands = {k: [] for k in LICHESS}
eng_cands = {k: [] for k in ENGINE}

print("scanning Lichess…", flush=True)
with open(SRC, "rb") as f:
    r = csv.DictReader(io.TextIOWrapper(zstandard.ZstdDecompressor().stream_reader(f), encoding="utf-8"))
    for n, row in enumerate(r):
        if n >= MAX_ROWS: break
        if all(len(c) >= 40 for c in cands.values()) and all(len(c) >= 600 for c in eng_cands.values()): break
        if int(row["Popularity"]) < 80 or int(row["NbPlays"]) < 300: continue
        th = set(row["Themes"].split()); rt = int(row["Rating"])
        mv = [chess.Move.from_uci(u) for u in row["Moves"].split()]
        pre = chess.Board(row["FEN"])
        # positional candidates come from the (real-game) position BEFORE the blunder
        for k, C in ENGINE.items():
            if len(eng_cands[k]) < 600 and not pre.is_check():
                cs = C(pre)
                if cs: eng_cands[k].append((row["FEN"], cs, row["PuzzleId"]))
        if len(mv) > 7: continue
        b = pre.copy(); b.push(mv[0]); sol = mv[1:]
        for k, (themes, (lo, hi), P) in LICHESS.items():
            if len(cands[k]) >= 40 or not (lo <= rt <= hi) or not (th & themes): continue
            try:
                if P(b, sol, th): cands[k].append((row, b.fen(), sol))
            except Exception: pass
        if n % 200000 == 0: print(n, {k: len(v) for k, v in cands.items()}, {k: len(v) for k, v in eng_cands.items()}, flush=True)

print("verifying Lichess lessons…", flush=True)
for k, lst in cands.items():
    lst.sort(key=lambda c: (len(c[2]), int(c[0]["Rating"])))   # short & easy first (hook / guided)
    for row, start, sol in lst:
        if len(result[k]) >= WANT: break
        alts = verify(start, sol)
        if alts is None: continue
        mv0 = row["Moves"].split()[0]
        result[k].append(item(start, sol, alts, int(row["Rating"]), "lichess:" + row["PuzzleId"], pre=row["FEN"], last=mv0))
    print(k, len(result[k]), flush=True)

print("engine (positional) lessons…", flush=True)
for k, lst in eng_cands.items():
    random.shuffle(lst)
    for fen, concept, pid in lst:
        if len(result[k]) >= WANT: break
        b = chess.Board(fen)
        quick = eng.analyse(b, chess.engine.Limit(depth=11))
        lo, hi = (80, 400) if k == "l33" else (-250, 250)
        if quick["pv"][0] not in concept or not (lo <= sc(quick, b.turn) <= hi): continue
        good, best, ls = accepted(b, 16)
        if not good or ls[0]["pv"][0] not in concept or not (lo <= best <= hi): continue
        mv = ls[0]["pv"][0]
        alts = verify(fen, [mv], positional=True)
        if alts is None: continue
        result[k].append(item(fen, [mv], alts, 0, "engine:" + pid))
    print(k, len(result[k]), flush=True)

print("rook endings (Lucena / Philidor)…", flush=True)
if "l31" not in result: gen_rooks = False
else: gen_rooks = True
def put(d):
    b = chess.Board(None)
    for sq, p in d.items(): b.set_piece_at(sq, p)
    return b
W, B = chess.WHITE, chess.BLACK
P = lambda t, c: chess.Piece(t, c)
gen = []
for f in range(1, 7):
    for side in (1, -1):
        cut = f + side; bkf = f + 2 * side
        if not (0 <= bkf <= 7): continue
        for brf in range(8):
            if abs(brf - f) < 3: continue
            # Lucena: white king on the queening square, pawn on the 7th, black king cut off
            d = {chess.square(f, 7): P(chess.KING, W), chess.square(f, 6): P(chess.PAWN, W), chess.square(cut, 0): P(chess.ROOK, W),
                 chess.square(bkf, 6): P(chess.KING, B), chess.square(brf, 1): P(chess.ROOK, B)}
            b = put(d); b.turn = W
            if b.is_valid(): gen.append(("lucena", b))
            # Philidor: black king in front of the pawn, white pawn + king on the 5th, black to move
            for wrf in range(8):
                if wrf in (f, f + side): continue
                d = {chess.square(f, 7): P(chess.KING, B), chess.square(f, 4): P(chess.PAWN, W), chess.square(f + side, 4): P(chess.KING, W),
                     chess.square(wrf, 6): P(chess.ROOK, W), chess.square(brf, 7 if abs(brf - f) > 1 else 0): P(chess.ROOK, B)}
                b = put(d); b.turn = B
                if b.is_valid(): gen.append(("philidor", b))
random.shuffle(gen)
if not gen_rooks: gen = []
kinds = {"lucena": 0, "philidor": 0}
for kind, b in gen:
    if len(result["l31"]) >= WANT or kinds[kind] >= WANT // 2 + 1: continue
    if kind == "lucena":
        ls = eng.analyse(b, chess.engine.Limit(depth=18), multipv=5)
        best = sc(ls[0], b.turn); mv = ls[0]["pv"][0]
        if b.piece_type_at(mv.from_square) != chess.ROOK or best < 500: continue
        alts = verify(b.fen(), [mv], positional=True)
        if alts is None: continue
    else:
        # Philidor: several moves hold the draw. The lesson move is the rook to the 6th rank; it must
        # hold (within 30 cp of the best, |eval| <= 60) while a passive rook move loses (>= 3 pawns).
        ls = eng.analyse(b, chess.engine.Limit(depth=18), multipv=10)
        best = sc(ls[0], b.turn)
        if abs(best) > 60: continue
        good = [l["pv"][0] for l in ls if best - sc(l, b.turn) <= 30]
        sixth = [m for m in good if b.piece_type_at(m.from_square) == chess.ROOK and chess.square_rank(m.to_square) == 5]
        if not sixth or len(good) > 8: continue
        passive = [m for m in b.legal_moves if b.piece_type_at(m.from_square) == chess.ROOK and chess.square_rank(m.to_square) == 7]
        if not any(sc(eng.analyse(b, chess.engine.Limit(depth=16), root_moves=[m]), b.turn) <= -300 for m in passive[:6]): continue
        mv = sixth[0]
        deep = eng.analyse(b, chess.engine.Limit(depth=20), root_moves=[mv])
        if abs(sc(deep, b.turn)) > 60: continue
        alts = [sorted(m.uci() for m in good)]
    result["l31"].append(item(b.fen(), [mv], alts, 0, "generated:" + kind)); kinds[kind] += 1
if gen_rooks: print("l31", len(result["l31"]), kinds, flush=True)

if ONLY and os.path.exists(OUT):
    merged = json.load(open(OUT)); merged.update(result); result = merged
json.dump(result, open(OUT, "w"), separators=(",", ":"))
print("done", {k: len(v) for k, v in result.items()}, flush=True)
eng.quit()
