#!/usr/bin/env python3
"""
Builds the puzzle-based training sets from the Lichess puzzle database (CC0).
  python3 tools/build_puzzle_content.py /path/to/lichess_db_puzzle.csv.zst
Writes JSON into core/data/src/main/assets/content/.
Puzzle format (Lichess convention): `fen` is BEFORE the opponent's move; moves[0] is the
opponent's move, then the solution alternates player / opponent.
"""
import csv, io, json, random, sys, os
import zstandard

random.seed(2026)
SRC = sys.argv[1]
OUT = os.path.join(os.path.dirname(__file__), "..", "core", "data", "src", "main", "assets", "content")
os.makedirs(OUT, exist_ok=True)

def rows():
    with open(SRC, "rb") as f:
        r = io.TextIOWrapper(zstandard.ZstdDecompressor().stream_reader(f), encoding="utf-8")
        for row in csv.DictReader(r):
            try:
                if int(row["RatingDeviation"]) > 85 or int(row["Popularity"]) < 85 or int(row["NbPlays"]) < 1500:
                    continue
            except ValueError:
                continue
            yield row

def P(row):
    return {"id": row["PuzzleId"], "fen": row["FEN"], "moves": row["Moves"].split(), "rating": int(row["Rating"]),
            "themes": row["Themes"].split()}

TACTIC_THEMES = ["fork", "pin", "skewer", "discoveredAttack", "doubleCheck", "deflection", "attraction",
                 "hangingPiece", "trappedPiece", "interference", "xRayAttack", "capturingDefender", "intermezzo", "clearance"]
MATE_THEMES = ["backRankMate", "smotheredMate", "arabianMate", "hookMate", "anastasiaMate", "bodenMate",
               "doubleBishopMate", "dovetailMate", "mateIn1", "mateIn2", "mateIn3"]
END_THEMES = ["rookEndgame", "pawnEndgame", "queenEndgame", "bishopEndgame", "knightEndgame", "zugzwang", "promotion", "advancedPawn"]

buckets = {k: [] for k in ["tac1", "tac2", "mate", "end", "scan", "funnel", "defense", "opening"]}
CAP = 4000
for row in rows():
    th = set(row["Themes"].split())
    rating = int(row["Rating"])
    n = len(row["Moves"].split())
    if "middlegame" in th and 1000 <= rating <= 1900 and len(buckets["scan"]) < CAP and n >= 4:
        buckets["scan"].append(P(row))
    if "middlegame" in th and 1100 <= rating <= 2000 and ("advantage" in th or "crushing" in th) and n >= 4 and len(buckets["funnel"]) < CAP:
        buckets["funnel"].append(P(row))
    if "defensiveMove" in th and 1000 <= rating <= 1900 and len(buckets["defense"]) < CAP:
        buckets["defense"].append(P(row))
    if "opening" in th and 900 <= rating <= 1700 and len(buckets["opening"]) < CAP:
        buckets["opening"].append(P(row))
    tt = th.intersection(TACTIC_THEMES)
    if tt and n <= 6 and "mate" not in th:
        if 900 <= rating < 1450 and len(buckets["tac1"]) < CAP: buckets["tac1"].append(P(row))
        elif 1450 <= rating <= 1950 and len(buckets["tac2"]) < CAP: buckets["tac2"].append(P(row))
    if th.intersection(MATE_THEMES) and "mate" in th and 900 <= rating <= 1800 and n <= 6 and len(buckets["mate"]) < CAP:
        buckets["mate"].append(P(row))
    if th.intersection(END_THEMES) and "endgame" in th and 1000 <= rating <= 1850 and n <= 8 and len(buckets["end"]) < CAP:
        buckets["end"].append(P(row))
    if all(len(v) >= CAP for v in buckets.values()):
        break

def balanced(pool, themes, k):
    """Pick k puzzles spreading evenly across the given themes, sorted by rating."""
    chosen, seen = [], set()
    random.shuffle(pool)
    by = {t: [p for p in pool if t in p["themes"]] for t in themes}
    i = 0
    while len(chosen) < k and any(by.values()):
        t = themes[i % len(themes)]; i += 1
        while by.get(t):
            p = by[t].pop()
            if p["id"] not in seen:
                seen.add(p["id"]); chosen.append(p); break
    for p in pool:
        if len(chosen) >= k: break
        if p["id"] not in seen: seen.add(p["id"]); chosen.append(p)
    return sorted(chosen, key=lambda p: p["rating"])

def take(pool, k):
    random.shuffle(pool)
    return sorted(pool[:k], key=lambda p: p["rating"])

sets = [
    {"id": "core1", "title": "Core Tactics I", "description": "Forks, pins, skewers, discovered attacks, loose pieces. 1000–1450.",
     "puzzles": balanced(buckets["tac1"], TACTIC_THEMES, 50)},
    {"id": "core2", "title": "Core Tactics II", "description": "The same patterns, deeper and better disguised. 1450–1950.",
     "puzzles": balanced(buckets["tac2"], TACTIC_THEMES, 50)},
    {"id": "mates", "title": "Mating Patterns", "description": "Back rank, smothered, Arabian, hook, Anastasia, Boden and friends.",
     "puzzles": balanced(buckets["mate"], MATE_THEMES, 50)},
    {"id": "endgames", "title": "Endgame Reflexes", "description": "Rook & pawn endings, promotion races, zugzwang.",
     "puzzles": balanced(buckets["end"], END_THEMES, 50)},
]
json.dump(sets, open(os.path.join(OUT, "woodpecker.json"), "w"), separators=(",", ":"))
json.dump(take(buckets["scan"], 400), open(os.path.join(OUT, "scan_positions.json"), "w"), separators=(",", ":"))
json.dump(take(buckets["funnel"], 300) + take(buckets["defense"], 100), open(os.path.join(OUT, "funnel_positions.json"), "w"), separators=(",", ":"))
json.dump(take(buckets["tac1"] + buckets["tac2"] + buckets["mate"] + buckets["defense"], 600), open(os.path.join(OUT, "daily_pool.json"), "w"), separators=(",", ":"))
print({k: len(v) for k, v in buckets.items()})
