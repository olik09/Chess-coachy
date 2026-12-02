#!/usr/bin/env python3
"""Curates engine-verified THREAT positions from the Lichess puzzle DB (CC0).
Keeps defensive-move puzzles where the opponent's last move was QUIET (not a capture or
promotion), created a real threat (their best forcing move beats their best quiet move by
>= 1.5 pawns, or mates; measured in the same 'you skipped' position), the threat comes from
the moved piece or a line it opened, and your best move neutralises it.
usage: build_threat_positions.py lichess_db_puzzle.csv.zst stockfish out.json [count]"""
import csv, io, json, sys, zstandard, chess, chess.engine
src, sf, out_path = sys.argv[1], sys.argv[2], sys.argv[3]
target = int(sys.argv[4]) if len(sys.argv) > 4 else 300
eng = chess.engine.SimpleEngine.popen_uci(sf); eng.configure({"Threads": 4, "Hash": 256})
D, MATE = 18, 10000
def cp(i, pov): return i["score"].pov(pov).score(mate_score=MATE)
def between(a, b, s):
    fa, ra, fb, rb = chess.square_file(a), chess.square_rank(a), chess.square_file(b), chess.square_rank(b)
    df, dr = fb - fa, rb - ra
    if not (df == 0 or dr == 0 or abs(df) == abs(dr)): return False
    n = max(abs(df), abs(dr)); sf_, sr = (df > 0) - (df < 0), (dr > 0) - (dr < 0)
    return any(chess.square(fa + sf_ * i, ra + sr * i) == s for i in range(1, n))
out = []
with open(src, "rb") as f:
    r = csv.DictReader(io.TextIOWrapper(zstandard.ZstdDecompressor().stream_reader(f), encoding="utf-8"))
    for row in r:
        th = row["Themes"].split(); rating = int(row["Rating"])
        if "defensiveMove" not in th or rating > 1700 or int(row["Popularity"]) < 80 or int(row["NbPlays"]) < 500: continue
        b = chess.Board(row["FEN"]); mv = row["Moves"].split(); last = chess.Move.from_uci(mv[0])
        if b.is_capture(last) or last.promotion: continue
        b.push(last); me = b.turn
        if b.is_check(): continue
        nb = b.copy(); nb.push(chess.Move.null())
        if not nb.is_valid(): continue
        forcing = [m for m in nb.legal_moves if nb.is_capture(m) or nb.gives_check(m)]
        quiet = [m for m in nb.legal_moves if m not in forcing]
        if not forcing or not quiet: continue
        fi = eng.analyse(nb, chess.engine.Limit(depth=D), root_moves=forcing)
        qi = eng.analyse(nb, chess.engine.Limit(depth=D), root_moves=quiet)
        fs, qs = cp(fi, not me), cp(qi, not me)
        if fs - qs < 250: continue  # clear margin; mate-anyway positions are not a threat lesson
        if not (fs >= MATE - 100 or nb.is_capture(fi['pv'][0])): continue  # a bare check is not a lesson
        tm = fi["pv"][0]
        if not (tm.from_square == last.to_square or between(tm.from_square, tm.to_square, last.from_square)): continue
        bi = eng.analyse(b, chess.engine.Limit(depth=D)); best = bi["pv"][0]
        if cp(bi, me) < -300: continue  # already lost: not a defence lesson
        ab = b.copy(); ab.push(best)
        if tm in ab.legal_moves:
            s_after = cp(eng.analyse(ab, chess.engine.Limit(depth=D), root_moves=[tm]), not me)
            if s_after > fs - 150 and s_after < MATE - 100: continue
        out.append({"id": row["PuzzleId"], "fen": row["FEN"], "moves": mv, "rating": rating, "themes": th,
                    "threat": tm.uci(), "gain": min(fs - qs, 5000), "best": best.uci()})
        if len(out) % 25 == 0: print(len(out), flush=True)
        if len(out) >= target: break
json.dump(out, open(out_path, "w"), separators=(",", ":"))
print("done", len(out)); eng.quit()
