package com.chesscoachy.engine

import kotlin.random.Random

/**
 * Tiny SAN opening book. The Trickster plays the traps/gambits amateurs meet in 5+3 blitz;
 * everybody else gets mainstream variety for the first moves so games don't repeat.
 */
object OpeningBook {
    private val mainstream = listOf(
        "e4 e5 Nf3 Nc6 Bb5 a6 Ba4 Nf6 O-O",
        "e4 e5 Nf3 Nc6 Bc4 Bc5 c3 Nf6 d3",
        "e4 e5 Nf3 Nc6 d4 exd4 Nxd4 Nf6 Nxc6",
        "e4 c5 Nf3 d6 d4 cxd4 Nxd4 Nf6 Nc3 a6",
        "e4 c5 Nf3 Nc6 d4 cxd4 Nxd4 g6 Nc3 Bg7",
        "e4 e6 d4 d5 e5 c5 c3 Nc6 Nf3",
        "e4 e6 d4 d5 Nc3 Nf6 Bg5 Be7",
        "e4 c6 d4 d5 e5 Bf5 Nf3 e6",
        "e4 c6 d4 d5 exd5 cxd5 c4 Nf6 Nc3 e6",
        "d4 d5 c4 e6 Nc3 Nf6 cxd5 exd5 Bg5 Be7",
        "d4 d5 c4 c6 Nf3 Nf6 Nc3 dxc4",
        "d4 Nf6 c4 g6 Nc3 Bg7 e4 d6 Nf3 O-O Be2 e5",
        "d4 d5 Bf4 Nf6 e3 c5 c3 Nc6",
        "c4 e5 Nc3 Nf6 g3 d5 cxd5 Nxd5",
        "Nf3 d5 g3 Nf6 Bg2 c6 O-O Bg4",
        "d4 Nf6 c4 e6 Nf3 d5 Nc3 c5 cxd5 cxd4",
    )
    private val gambits = listOf(
        "e4 e5 Nf3 Nf6 Nxe5 Nc6",                 // Stafford gambit
        "e4 e5 Nf3 Nc6 Bc4 Nd4",                  // Blackburne–Shilling trap
        "e4 e5 Nf3 Nc6 Bc4 Bc5 b4",               // Evans gambit
        "e4 e5 d4 exd4 c3 dxc3 Bc4",              // Danish gambit
        "e4 c5 d4 cxd4 c3 dxc3 Nxc3",             // Smith–Morra
        "e4 e5 f4 exf4 Nf3 g5 Bc4",               // King's gambit
        "d4 Nf6 c4 e5 dxe5 Ng4",                  // Budapest gambit
        "d4 d5 c4 e5 dxe5 d4",                    // Albin counter-gambit
        "e4 e5 Nf3 Nc6 Bc4 Nf6 Ng5 d5 exd5 Nxd5 Nxf7", // Fried liver
        "d4 e5 dxe5 Nc6 Nf3 Qe7",                 // Englund gambit trap
        "e4 e5 Nf3 d6 Bc4 Bg4 Nc3 g6 Nxe5",       // Légal trap
        "e4 d5 exd5 Qxd5 Nc3 Qa5",
    )

    /** All book lines (SAN, space separated) — also used to generate calm/tense teaching positions. */
    val allLines: List<String> get() = mainstream + gambits

    /** Returns the next SAN move from a book line consistent with [history], or null. */
    fun pick(history: List<String>, personality: Personality, random: Random): String? {
        val book = if (personality == Personality.GAMBITEER) gambits + mainstream.take(4) else mainstream
        val clean = history.map { it.replace("+", "").replace("#", "") }
        val candidates = book.map { it.split(" ") }
            .filter { line -> line.size > clean.size && line.take(clean.size) == clean }
            .map { it[clean.size] }
        if (candidates.isEmpty()) return null
        return candidates.random(random)
    }
}
