#!/usr/bin/env python3
"""Generates engine-verified QUIET middlegame positions for plan drills (worst piece, pawn
breaks, golden squares, thermometer). Starts from real opening lines, extends them with
near-best Stockfish moves, keeps positions where no single move is forced and the eval is
balanced.  usage: build_quiet_positions.py /path/to/stockfish out.json [count]"""
import json, random, re, sys, os, chess, chess.engine
random.seed(11)
root = os.path.join(os.path.dirname(__file__), "..")
book = open(os.path.join(root, "core/engine/src/main/kotlin/com/chesscoachy/engine/OpeningBook.kt")).read()
lines = re.findall(r'"((?:[A-Za-z0-9+#=-]+ ){3,}[A-Za-z0-9+#=-]+)"', book)
lines += [p["moves"] for l in json.load(open(os.path.join(root, "core/data/src/main/assets/content/structures.json"))) for p in l["positions"]]
lines += [
    "e4 e5 Nf3 Nc6 Bb5 a6 Ba4 Nf6 O-O Be7 Re1 b5 Bb3 d6 c3 O-O h3",
    "d4 Nf6 c4 e6 Nc3 Bb4 e3 O-O Bd3 d5 Nf3 c5 O-O",
    "e4 c6 d4 d5 Nc3 dxe4 Nxe4 Bf5 Ng3 Bg6 h4 h6 Nf3 Nd7",
    "d4 d5 c4 c6 Nf3 Nf6 e3 Bf5 Nc3 e6 Nh4 Bg6",
    "e4 e5 Nf3 Nc6 d4 exd4 Nxd4 Bc5 Be3 Qf6 c3 Nge7",
    "c4 e5 Nc3 Nf6 Nf3 Nc6 g3 d5 cxd5 Nxd5 Bg2 Nb6 O-O Be7",
    "e4 d6 d4 Nf6 Nc3 g6 Be3 Bg7 Qd2 c6 f3 b5",
    "d4 Nf6 Bf4 d5 e3 e6 Nf3 c5 c3 Nc6 Nbd2 Bd6 Bg3 O-O Bd3",
]
out_path = sys.argv[2]; target = int(sys.argv[3]) if len(sys.argv) > 3 else 500
eng = chess.engine.SimpleEngine.popen_uci(sys.argv[1]); eng.configure({"Threads": 4, "Hash": 128})
def cp(i, pov): return i["score"].pov(pov).score(mate_score=10000)
out, seen = [], set()
attempts = 0
while len(out) < target and attempts < target * 6:
    attempts += 1
    b = chess.Board()
    try:
        for san in random.choice(lines).split():
            if re.match(r"^\d+\.", san): continue
            b.push_san(san)
    except Exception:
        continue
    for _ in range(random.randint(4, 22)):
        if b.is_game_over(): break
        ls = eng.analyse(b, chess.engine.Limit(depth=9), multipv=3)
        best = cp(ls[0], b.turn)
        ok = [l["pv"][0] for l in ls if best - cp(l, b.turn) <= 35]
        b.push(random.choice(ok))
    if b.is_game_over() or b.is_check() or len(b.piece_map()) < 14: continue
    key = b.board_fen() + (" w" if b.turn else " b")
    if key in seen: continue
    ls = eng.analyse(b, chess.engine.Limit(depth=14), multipv=2)
    if len(ls) < 2: continue
    s1, s2 = cp(ls[0], b.turn), cp(ls[1], b.turn)
    if s1 - s2 <= 60 and abs(s1) <= 150:
        seen.add(key)
        out.append({"fen": b.fen(), "eval": s1, "gap": s1 - s2})
        if len(out) % 50 == 0: print(len(out), "positions", flush=True)
json.dump(out, open(out_path, "w"), separators=(",", ":"))
print("done", len(out), "from", attempts, "attempts")
eng.quit()
