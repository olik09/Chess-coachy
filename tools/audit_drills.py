#!/usr/bin/env python3
"""Independent audit of generated drill questions with python-chess + Stockfish.
   usage: audit_drills.py drills.jsonl /path/to/stockfish > report.txt"""
import json, sys, collections, chess, chess.engine

items = [json.loads(l) for l in open(sys.argv[1])]
eng = chess.engine.SimpleEngine.popen_uci(sys.argv[2])
eng.configure({"Threads": 4, "Hash": 256})
D = int(sys.argv[3]) if len(sys.argv) > 3 else 16
MATE = 10000

def sc(info, pov):  # centipawns from pov
    return info["score"].pov(pov).score(mate_score=MATE)

def top(b, n=3):
    return eng.analyse(b, chess.engine.Limit(depth=D), multipv=n)

def move_score(b, m):
    return sc(eng.analyse(b, chess.engine.Limit(depth=D), root_moves=[m]), b.turn)

def S(sq): return chess.parse_square(sq)
HOME = {chess.ROOK: {0, 7}, chess.KNIGHT: {1, 6}, chess.BISHOP: {2, 5}, chess.QUEEN: {3}}

stats = collections.defaultdict(lambda: [0, 0])  # kind -> [checked, bad]
notes = collections.defaultdict(list)

def bad(kind, msg, it):
    stats[kind][1] += 1
    notes[kind].append(f"{msg} | {it['fen']} | {it.get('prompt','')[:90]}")

for it in items:
    k = it["kind"]
    if k == "CARD": continue
    b = chess.Board(it["fen"]); me = b.turn
    stats[k][0] += 1
    try:
        if k == "VISION":
            tg = {S(s) for s in it["squares"]}
            if not any(set(b.attacks(sq)) == tg for sq, p in b.piece_map().items() if p.color == me):
                bad(k, "no piece attacks exactly that set", it)
        elif k == "COUNT":
            import re
            m = re.search(r"on ([a-h][1-8]) is attacked (\d+)× .* defended (\d+)×", it["explanation"])
            sq = S(m.group(1)); p = b.piece_at(sq)
            a = len(b.attackers(not p.color, sq)); d = len(b.attackers(p.color, sq))
            if (a, d) != (int(m.group(2)), int(m.group(3))): bad(k, f"counts app={m.group(2)}/{m.group(3)} real={a}/{d}", it)
            ans = it["options"][it["correct"]]
            want = a if "ATTACKED" in it["prompt"] else d
            exp = str(want) if want < 3 or ans != "3+" else "3+"
            if "ATTACKED" in it["prompt"]: exp = {1: "1", 2: "2"}.get(want, "3+")
            else: exp = {0: "0", 1: "1", 2: "2"}.get(want, "3+")
            if ans != exp: bad(k, f"answer {ans} expected {exp}", it)
        elif k == "LOOSE":
            got = {S(s) for s in it["squares"]}
            for sq in got:
                p = b.piece_at(sq)
                if b.attackers(p.color, sq): bad(k, f"{chess.square_name(sq)} is defended", it)
            for sq, p in b.piece_map().items():
                if p.piece_type in (chess.PAWN, chess.KING) or sq in got: continue
                if b.attackers(p.color, sq): continue
                home = chess.square_rank(sq) == (0 if p.color else 7) and chess.square_file(sq) in HOME.get(p.piece_type, set())
                if home and not b.attackers(not p.color, sq): continue
                bad(k, f"missed loose {chess.square_name(sq)}", it)
        elif k == "CHECKS":
            real = {m.uci() for m in b.legal_moves if b.gives_check(m)}
            if real != set(it["moves"]): bad(k, f"checks app={sorted(it['moves'])} real={sorted(real)}", it)
        elif k in ("HANGING", "WINNING_CAPTURE", "BLUNDER_CHECK"):
            def target_scores(sq):
                caps = [m for m in b.legal_moves if m.to_square == sq]
                others = [m for m in b.legal_moves if m.to_square != sq]
                cs = {m: move_score(b, m) for m in caps}
                other = sc(eng.analyse(b, chess.engine.Limit(depth=D), root_moves=others), me) if others else -MATE
                return cs, other
            if it["type"] == "CHOICE" and "LOOKS free" in it["prompt"]:
                san = it["prompt"].split("Should you play ")[1].rstrip("?")
                cs, other = target_scores(b.parse_san(san).to_square)
                if not max(cs.values()) <= other - 120: bad(k, f"'poisoned' but best capture {max(cs.values())} vs not taking {other}", it)
            elif k == "HANGING":
                cs, other = target_scores(S(it["squares"][0]))
                if not max(cs.values()) >= other + 120: bad(k, f"'winnable' but best capture {max(cs.values())} vs not taking {other}", it)
            elif k == "WINNING_CAPTURE":
                sq = chess.Move.from_uci(it["moves"][0]).to_square
                cs, other = target_scores(sq)
                bc = max(cs.values())
                if bc < other + 120: bad(k, f"capture {bc} not better than not taking {other}", it)
                for u in it["moves"]:
                    if bc - cs[chess.Move.from_uci(u)] > 80: bad(k, f"accepted {u} is {bc - cs[chess.Move.from_uci(u)]} worse than best capture", it)
            else:
                best = sc(top(b, 1)[0], me)
                san = it["prompt"].split("Candidate move: ")[1].split(" (")[0]
                s = move_score(b, b.parse_san(san))
                safe = it["correct"] == 0
                if safe and best - s > 80: bad(k, f"'safe' {san} loses {best - s}", it)
                if not safe and best - s < 150: bad(k, f"'blunder' {san} loses only {best - s}", it)
        elif k == "THREAT":
            nb = b.copy(); nb.push(chess.Move.null())
            forcing = [m for m in nb.legal_moves if nb.is_capture(m) or nb.gives_check(m)]
            quiet = [m for m in nb.legal_moves if m not in forcing]
            fi = eng.analyse(nb, chess.engine.Limit(depth=D), root_moves=forcing) if forcing else None
            qi = eng.analyse(nb, chess.engine.Limit(depth=D), root_moves=quiet) if quiet else None
            fs = sc(fi, not me) if fi else -MATE; qs = sc(qi, not me) if qi else -MATE
            real = fi is not None and (fs >= MATE - 100 or fs - qs >= 150)
            if it["type"] == "CHOICE":
                said_real = it["correct"] == 0
                # allow a small grey zone around the 1.5-pawn line (depth differences)
                if said_real != real and abs((fs - qs) - 150) > 60: bad(k, f"yes/no says {said_real}, independent gain {fs - qs}", it)
            else:
                if not real: bad(k, f"'threat' not real: forcing {fs} vs quiet {qs}", it)
                elif not (chess.square_name(fi["pv"][0].from_square) in it["squares"] or chess.square_name(fi["pv"][0].to_square) in it["squares"]):
                    bad(k, f"threat move differs: engine {nb.san(fi['pv'][0])} vs {it['squares']}", it)
                # the recommended answer must actually neutralise the threat
                best_mv = top(b, 1)[0]["pv"][0]
                ab = b.copy(); ab.push(best_mv)
                tm = fi["pv"][0]
                if tm in ab.legal_moves:
                    s_after = move_score(ab, tm)  # their POV
                    if s_after > fs - 150 and s_after < MATE - 100: bad(k, f"best answer {b.san(best_mv)} doesn't neutralise {nb.san(tm)} ({s_after} vs {fs})", it)
        elif k in ("MATE_IN_1", "FORK", "PIN_SKEWER", "DISCOVERED", "MATE_PATTERNS"):
            sol = [chess.Move.from_uci(u) for u in it["solution"]]
            pb = b.copy()
            for i, m in enumerate(sol):
                if i % 2 == 0:
                    ls = top(pb, 2)
                    s_sol = move_score(pb, m)
                    best = sc(ls[0], pb.turn)
                    if best - s_sol > 50 and not (s_sol >= MATE - 100): bad(k, f"ply {i}: solution {pb.san(m)} {s_sol} vs best {best} ({pb.san(ls[0]['pv'][0])})", it)
                    alts = [li for li in ls if li["pv"][0] != m and sc(li, pb.turn) >= min(s_sol - 60, 400) and sc(li, pb.turn) >= 200]
                    if alts: notes[k + "_ALT"].append(f"ply {i}: also good {pb.san(alts[0]['pv'][0])} ({sc(alts[0], pb.turn)}) vs {pb.san(m)} ({s_sol}) | {it['fen']}")
                pb.push(m)
        elif k in ("WORST_PIECE", "PAWN_BREAK", "GOLDEN", "TEMPERATURE"):
            ls = top(b, 2)
            s1 = sc(ls[0], me); s2 = sc(ls[1], me) if len(ls) > 1 else s1
            gap = s1 - s2
            tactical = gap >= 150 or abs(s1) >= 400
            if k == "TEMPERATURE":
                ans = it["options"][it["correct"]]
                if ans == "Calm" and gap >= 150: bad(k, f"Calm but only-move gap {gap}", it)
                if ans == "Critical" and gap < 40 and abs(s1) < 200: bad(k, f"Critical but gap {gap}, eval {s1}", it)
                notes["TEMP_DIST"].append(ans)
            else:
                if k == "GOLDEN":
                    for sq in it["squares"]:
                        q = S(sq); f, r = chess.square_file(q), chess.square_rank(q)
                        rel = r if me else 7 - r
                        own_pawn_guard = any(b.piece_at(a) == chess.Piece(chess.PAWN, me) for a in b.attackers(me, q))
                        enemy_can = any(
                            b.piece_at(s2) == chess.Piece(chess.PAWN, not me) and abs(chess.square_file(s2) - f) == 1
                            and ((chess.square_rank(s2) > r) if me else (chess.square_rank(s2) < r))
                            for s2 in chess.SQUARES)
                        if not (3 <= rel <= 5 and own_pawn_guard and not enemy_can): bad(k + "_GEOMETRY", f"{sq} isn't a golden square", it)
                if tactical: bad(k, f"plan question in a tactical position (gap {gap}, eval {s1}; best {b.san(ls[0]['pv'][0])})", it)
                if k == "PAWN_BREAK":
                    for sq in it["squares"]:
                        pushes = [m for m in b.legal_moves if m.from_square == S(sq) and b.piece_at(S(sq)).piece_type == chess.PAWN]
                        best_push = max(move_score(b, m) for m in pushes) if pushes else -MATE
                        if s1 - best_push > 150: bad(k + "_LOSES", f"break from {sq} loses {s1 - best_push}", it)
    except Exception as e:
        bad(k, f"audit error {e}", it)

print("=== DRILL AUDIT (depth %d) ===" % D)
for k, (n, nb) in sorted(stats.items()):
    print(f"{k:16} checked {n:3}  problems {nb:3}  ({100*nb//max(n,1)}%)")
for k, ns in notes.items():
    if k == "TEMP_DIST":
        print("Temperature answer distribution:", collections.Counter(ns)); continue
    print(f"\n--- {k} ({len(ns)})")
    for n in ns[:8]: print("  ", n)

print("\n=== LESSON CARDS ===")
for it in items:
    if it["kind"] != "CARD": continue
    b = chess.Board(it["fen"])
    if b.is_game_over(): print(f"[{it['lesson']}] {it['title']}: game over"); continue
    ls = top(b, 3)
    print(f"[{it['lesson']}] {it['title']} — {'W' if b.turn else 'B'} to move: " + ", ".join(f"{b.san(l['pv'][0])} {l['score'].pov(b.turn)}" for l in ls) + (f" | arrows {it['arrows']}" if it['arrows'] else ""))
eng.quit()
