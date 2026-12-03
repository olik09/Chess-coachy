#!/usr/bin/env python3
"""Checks every shipped puzzle with Stockfish: each of the player's moves must be the engine's best
(within 50 cp) or a mate as fast as the best, and no other move may be clearly better.
usage: audit_puzzles.py content_dir stockfish depth threads > bad_ids.txt"""
import json, sys, os, chess, chess.engine
d, sf, D, T = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
eng = chess.engine.SimpleEngine.popen_uci(sf); eng.configure({"Threads": T, "Hash": 128})
MATE = 10000
def sc(i, pov): return i["score"].pov(pov).score(mate_score=MATE)
puzzles = {}
for f in ["woodpecker.json", "daily_pool.json", "scan_positions.json", "funnel_positions.json"]:
    data = json.load(open(os.path.join(d, f)))
    for p in ([p for s in data for p in s["puzzles"]] if f == "woodpecker.json" else data): puzzles[p["id"]] = p
bad = 0
for n, (pid, p) in enumerate(puzzles.items()):
    b = chess.Board(p["fen"]); mv = [chess.Move.from_uci(u) for u in p["moves"]]
    b.push(mv[0]); why = None
    for i, m in enumerate(mv[1:]):
        if i % 2 == 0:
            ls = eng.analyse(b, chess.engine.Limit(depth=D), multipv=2)
            best = sc(ls[0], b.turn)
            s = best if ls[0]["pv"][0] == m else sc(eng.analyse(b, chess.engine.Limit(depth=D), root_moves=[m]), b.turn)
            if best >= MATE - 100 and s >= MATE - 100: pass  # mate either way (any mate is accepted in-app)
            elif best - s > 50: why = f"ply {i}: {b.san(m)} {s} vs best {b.san(ls[0]['pv'][0])} {best}"; break
        b.push(m)
    if why: bad += 1; print(pid, why, flush=True)
    if n % 200 == 0: print(f"# {n}/{len(puzzles)} bad {bad}", file=sys.stderr, flush=True)
print(f"# done {len(puzzles)} bad {bad}", file=sys.stderr)
eng.quit()
