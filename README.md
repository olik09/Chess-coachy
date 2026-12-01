# Coachy: think like a 2000, play like it in 5+3

A native Android chess trainer (Kotlin + Jetpack Compose) that takes a 900–1100 blitz player
toward 1900–2000 by training **how to think**, not what to memorise. Fully offline: Stockfish 17.1
runs in-process.

## The method: RADAR + Thermometer

Every drill trains the same five-sweep scan, always in this order:

| | Sweep | Question |
|---|---|---|
| **R** | Reply | What does their last move want? If I passed, what would they play? |
| **A** | Alarms | Loose pieces and king danger, for both sides |
| **D** | Direct | My checks, captures and threats (then theirs) |
| **A** | Activate | Nothing forcing? Worst piece, pawn break, golden square |
| **R** | Recheck | Before releasing the piece: their checks and captures after my move |

The **Thermometer** decides how long the sweep may take in 5+3: Calm = Gear 1 (2–4 s),
Tense = Gear 2 (5–10 s), Critical = Gear 3 (15–30 s). A position counts as Critical when
something hangs, a king is under fire, a big tactic exists, or only one move holds (a large gap
between Stockfish's first and second MultiPV lines).

## Learning Path (start here)

22 lessons in 6 stages, in the order a coach would teach them. Each lesson has teaching cards with
annotated example boards, then a practice drill built from real game positions (pass 75% to unlock
the next lesson):

1. **See the board.** How pieces attack · counting attackers and defenders · loose pieces (LPDO)
2. **Stop losing material.** What can be taken · what do they want (threats) · the blunder-check
3. **Forcing moves.** Find every check · captures that win · mate in one and the back rank
4. **Tactical patterns.** Forks · pins and skewers · discovered attacks · mating patterns
5. **Plans without memorisation.** Worst piece · pawn breaks and golden squares · opening principles and traps
6. **Think fast.** Thermometer · guided RADAR scan · blind 3-second scan · Thought Funnel · Woodpecker · 5+3 tournaments

Every question has a "How to find it" tip, a hint ladder (where to look → which piece → the answer),
and a "why" explanation drawn on the board. Puzzle solutions and whole games can be replayed with ◀ ▶.
The Thought Audit colour-codes your mistakes (?! ? ??) and can jump straight to the next one.

## Modules

1. **3-Second Scan.** The position is shown for a few seconds, then the pieces disappear and you answer
   rapid-fire questions (threat, loose piece, worst piece, pawn break, checks, temperature) by tapping
   the empty board. The reveal then shows a 2000-rated player's RADAR overlays.
2. **Thought Funnel.** Find the opponent's threat (verified by a Stockfish null-move search), then pick
   2–3 candidates (you get a nudge if you skip the forcing moves). Next, play the opponent's best reply
   against each candidate, then make your decision. Mistakes are diagnosed into blindspots.
3. **Structure Lab.** Five structures (Carlsbad, IQP, KID/closed centre, Open Sicilian, French/Caro chains)
   with golden squares, pawn-break arrows, plans and quizzes. **Trap & Punishment** covers ten common blitz traps,
   each punished in under 5 s per move, including a speed run. Every punishing move is Stockfish's top move.
4. **5+3 Tournament.** Fischer clock, 11 human-like bots from 1000 to 2000 Elo (Attacker, Grinder and
   Trickster personalities, plus a gambit book), and a 5-round arena with a performance rating. Live alerts
   cover the Thermometer, turning points, 25 s spent on a routine move, and dropping under 30 s.
   The **Thought Audit** after each game shows the three turning points ("what you saw vs. what a 2000 asks"),
   time spent against temperature, and accuracy.
5. **Woodpecker.** Four sets of 50 patterns (core tactics I and II, mates, endgames) solved in cycles,
   with the target time per puzzle dropping 30 s → 20 → 12 → 8 → 5 → 3 s.

Plus **Blindspot Review**, which uses SM-2 spaced repetition. Every miss is tagged with the RADAR step that
failed and comes back for review, and the home screen's daily plan targets your top blindspot. There are
also **Daily rated puzzles** and an optional **LLM coach** (Gemini or OpenAI key, encrypted with the
Android Keystore). The LLM only rephrases facts the engine has already verified.

## Architecture

| Module | Role |
|---|---|
| `:core:chess` | Pure JVM: chesslib wrapper, `BoardAnalyzer` (SEE, pins, overloads, king safety, holes/golden squares, pawn breaks, structures, piece activity, CCT, temperature), Fischer clock |
| `:core:engine` | Stockfish 17.1 built with CMake/NDK; JNI bridge connecting the UCI loop to line queues; `UciEngine`, priority `EngineScheduler`, `ThreatProbe` (null-move), `HumanBot` |
| `:core:data` | Room (SRS cards, attempts, games, Woodpecker results, rating), SM-2, blindspot taxonomy, DataStore settings, JSON training content |
| `:core:coach` | `ThoughtProcessCoach` (RADAR scan, mistake diagnosis), `PuzzleSession`, optional LLM |
| `:core:ui` | Compose chessboard (tap/drag, arrows, marks, heatmap, labels, promotion), clocks, theme |
| `:app` | Navigation, Hilt, all screens and view models |

## Build

Requirements: JDK 17+, Android SDK 36, NDK 28.2.13676358, CMake 3.22.1.

```
./gradlew :app:assembleRelease      # APK in app/build/outputs/apk/release/
```

The NNUE networks (about 78 MB) are downloaded automatically by `:core:engine:fetchNnue` and shipped
as assets, so the app works offline.

Tests:
```
./gradlew :core:chess:test :core:data:testDebugUnitTest :core:coach:testDebugUnitTest
# Engine + full-app walkthrough (Robolectric, screenshots in app/build/screens) need a host Stockfish:
STOCKFISH_BIN=/path/to/stockfish ./gradlew :core:engine:testDebugUnitTest :app:testDebugUnitTest
```

Training content is rebuilt with `tools/build_puzzle_content.py <lichess_db_puzzle.csv.zst>`.

## Licences

Coachy is GPLv3 because it bundles Stockfish (GPLv3). Puzzles come from the Lichess puzzle database (CC0).
Pieces are the cburnett set (GPLv2+). chesslib is Apache 2.0.
