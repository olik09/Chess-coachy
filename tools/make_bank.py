#!/usr/bin/env python3
"""Independent STRICT verification of drill-bank candidates (python-chess + Stockfish, deeper than
the generator). Writes only the questions that pass to the app's drill_bank.json.
usage: make_bank.py candidates.jsonl stockfish depth out.json [report.txt]

Rules (all from the side to move's point of view, depth D):
  PAWN_BREAK     answer push in Stockfish's top 3 and within 30 cp of best; no OTHER pawn's break also
                 that good (else the question is ambiguous); position not tactical.
  WORST_PIECE    best move of the answer piece in the top 3 and within 20 cp of best; quiet position.
  HANGING        'win it': best capture >= best non-capture + 150. 'poisoned': every capture <= other - 150.
  WINNING_CAPTURE  best capture >= other + 150; every accepted capture within 30 cp of it; no
                 non-accepted move within 30 cp of it (else a correct answer would be marked wrong).
  BLUNDER_CHECK  'safe' move within 30 cp of best; 'blunder' loses >= 200.
  THREAT         tap: their best forcing move beats their best quiet move by >= 150 (or mates), it is the
                 tapped move, and the recommended answer neutralises it. yes/no: yes >= 200, no <= 100.
  TEMPERATURE    Critical needs gap >= 150 / mate / big threat / check; Calm needs gap < 100 and no
                 real threat; Tense must not be an only-move position (gap < 150)."""
import json, sys, collections, chess, chess.engine
src, sf, D, out = sys.argv[1], sys.argv[2], int(sys.argv[3]), sys.argv[4]
rep = open(sys.argv[5], "w") if len(sys.argv) > 5 else sys.stderr
eng = chess.engine.SimpleEngine.popen_uci(sf); eng.configure({"Threads": 3, "Hash": 256})
MATE = 10000
def sc(i, pov): return i["score"].pov(pov).score(mate_score=MATE)
def lim(): return chess.engine.Limit(depth=D)
def top(b, n): return eng.analyse(b, lim(), multipv=n)
def mscore(b, m): return sc(eng.analyse(b, lim(), root_moves=[m]), b.turn)
def mset(b, ms): return sc(eng.analyse(b, lim(), root_moves=ms), b.turn) if ms else -MATE
def S(n): return chess.parse_square(n)

def breaks(b, me):
    out = []
    for m in b.legal_moves:
        if b.piece_type_at(m.from_square) != chess.PAWN or b.is_capture(m) or m.promotion: continue
        a = b.copy(); a.push(m)
        if any(a.piece_at(t) == chess.Piece(chess.PAWN, not me) for t in a.attacks(m.to_square)): out.append(m)
    return out

def threat_gain(b, me):
    nb = b.copy(); nb.push(chess.Move.null())
    forcing = [m for m in nb.legal_moves if nb.is_capture(m) or nb.gives_check(m)]
    quiet = [m for m in nb.legal_moves if m not in forcing]
    if not forcing: return None, -MATE, -MATE, nb
    fi = eng.analyse(nb, lim(), root_moves=forcing)
    fs = sc(fi, not me); qs = mset(nb, quiet) if quiet else -MATE
    return fi["pv"][0], fs, qs, nb

def check(it):
    k = it["kind"]; b = chess.Board(it["fen"]); me = b.turn
    if k in ("PAWN_BREAK", "WORST_PIECE"):
        ls = top(b, 3); best = sc(ls[0], me); tops = [l["pv"][0] for l in ls]
        if abs(best) >= 300 or (len(ls) > 1 and best - sc(ls[1], me) >= 150): return "tactical position"
        if k == "PAWN_BREAK":
            good = set()
            for m in breaks(b, me):
                if m in tops and best - mscore(b, m) <= 30: good.add(chess.square_name(m.from_square))
            if not good: return "no break is in Stockfish's top 3 within 0.3"
            if good != set(it["squares"]): return f"answer {it['squares']} but good breaks {sorted(good)}"
        else:
            sq = S(it["squares"][0])
            mine = [m for m in tops if m.from_square == sq]
            if not mine or best - sc(next(l for l in ls if l["pv"][0] == mine[0]), me) > 20: return f"engine's top moves {[b.san(m) for m in tops]} don't improve {it['squares'][0]}"
            if b.is_capture(mine[0]) or b.gives_check(mine[0]): return "improving move is a capture/check"
        return None
    if k in ("HANGING", "WINNING_CAPTURE"):
        if it["type"] == "CHOICE":  # poisoned
            san = it["prompt"].split("Should you play ")[1].rstrip("?")
            sq = b.parse_san(san).to_square
        elif k == "HANGING": sq = S(it["squares"][0])
        else: sq = chess.Move.from_uci(it["moves"][0]).to_square
        caps = [m for m in b.legal_moves if m.to_square == sq]
        cs = {m: mscore(b, m) for m in caps}
        other = mset(b, [m for m in b.legal_moves if m.to_square != sq])
        bc = max(cs.values())
        if it["type"] == "CHOICE":
            return None if bc <= other - 150 else f"'poisoned' but capture {bc} vs other {other}"
        if bc < other + 150: return f"capture {bc} not >= other {other} + 150"
        if k == "WINNING_CAPTURE":
            acc = {chess.Move.from_uci(u) for u in it["moves"]}
            for m in acc:
                if bc - cs[m] > 30: return f"accepted {b.san(m)} is {bc - cs[m]} worse"
            for m, v in cs.items():
                if m not in acc and bc - v <= 30: return f"{b.san(m)} also wins but isn't accepted"
        return None
    if k == "BLUNDER_CHECK":
        best = sc(top(b, 1)[0], me)
        san = it["prompt"].split("Candidate move: ")[1].split(" (")[0]
        s = mscore(b, b.parse_san(san))
        if it["correct"] == 0 and best - s > 30: return f"'safe' {san} loses {best - s}"
        if it["correct"] == 1 and best - s < 200: return f"'blunder' {san} loses only {best - s}"
        return None
    if k == "THREAT":
        tm, fs, qs, nb = threat_gain(b, me)
        gain = MATE if fs >= MATE - 100 and qs < MATE - 100 else fs - qs
        if it["type"] == "CHOICE":
            yes = it["correct"] == 0
            if yes and gain < 200: return f"'yes' but gain {gain}"
            if not yes and gain > 100: return f"'no' but gain {gain}"
            return None
        if gain < 150: return f"threat not real (gain {gain})"
        if not (chess.square_name(tm.from_square) in it["squares"] or chess.square_name(tm.to_square) in it["squares"]):
            return f"engine threat {nb.san(tm)} differs from {it['squares']}"
        best_mv = top(b, 1)[0]["pv"][0]
        ab = b.copy(); ab.push(best_mv)
        if tm in ab.legal_moves:
            s_after = mscore(ab, tm)
            if s_after > fs - 150 and s_after < MATE - 100: return f"best answer {b.san(best_mv)} doesn't stop {nb.san(tm)}"
        return None
    if k == "TEMPERATURE":
        ls = top(b, 2); s1 = sc(ls[0], me); gap = s1 - sc(ls[1], me) if len(ls) > 1 else 0
        tm, fs, qs, _ = (None, 0, 0, None) if b.is_check() else threat_gain(b, me)
        tgain = fs - qs if tm else 0
        ans = it["options"][it["correct"]]
        critical = b.is_check() or gap >= 150 or s1 >= MATE - 100 or tgain >= 250
        if ans == "Critical" and not critical: return f"Critical but gap {gap}, threat {tgain}"
        if ans == "Calm" and (gap >= 100 or tgain >= 150): return f"Calm but gap {gap}, threat {tgain}"
        if ans == "Tense" and (gap >= 150 or s1 >= MATE - 100): return f"Tense but only-move gap {gap}"
        return None
    return "unknown kind"

stats = collections.Counter(); kept = []
for line in open(src):
    it = json.loads(line); k = it["kind"]
    try: why = check(it)
    except Exception as e: why = f"audit error {e}"
    stats[(k, why is None)] += 1
    if why: print(f"REJECT {k}: {why} | {it['fen']}", file=rep, flush=True)
    else: kept.append(it["entry"])
json.dump(kept, open(out, "w"), separators=(",", ":"), ensure_ascii=False)
for k in sorted({k for k, _ in stats}): print(f"{k:16} kept {stats[(k, True)]:3}  rejected {stats[(k, False)]:3}", file=rep)
eng.quit()
