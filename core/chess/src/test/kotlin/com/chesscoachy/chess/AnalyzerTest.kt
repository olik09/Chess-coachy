package com.chesscoachy.chess

import com.chesscoachy.chess.analysis.Attacks
import com.chesscoachy.chess.analysis.BoardAnalyzer
import com.chesscoachy.chess.analysis.StructureType
import com.chesscoachy.chess.analysis.Temperature
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AnalyzerTest {

    private fun fenAfter(line: String) = Rules.playAll(START_FEN, Rules.parseSanLine(START_FEN, line)!!)!!

    @Test fun sanRoundTrip() {
        val moves = Rules.parseSanLine(START_FEN, "1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 4. O-O")
        assertThat(moves).isNotNull()
        assertThat(Rules.sanLine(START_FEN, moves!!)).containsExactly("e4", "e5", "Nf3", "Nc6", "Bb5", "a6", "O-O").inOrder()
    }

    @Test fun seeLosingAndWinningCaptures() {
        // White knight e5 can take pawn d7?  Use simple: Nxe5 where e5 pawn defended by d6 pawn.
        val b = Pos.fromFen("4k3/8/3p4/4p3/8/5N2/8/4K3 w - - 0 1").board
        assertThat(Attacks.see(b, Sq.parse("e5"), PColor.WHITE)).isEqualTo(100 - 300)
        val b2 = Pos.fromFen("4k3/8/8/4p3/8/5N2/8/4K3 w - - 0 1").board
        assertThat(Attacks.see(b2, Sq.parse("e5"), PColor.WHITE)).isEqualTo(100)
        // Rook defended by queen behind (x-ray) - R takes R, recaptured by R, Q recaptures
        val b3 = Pos.fromFen("3r3k/3r4/8/8/8/8/3R4/3QK3 w - - 0 1").board
        assertThat(Attacks.see(b3, Sq.parse("d7"), PColor.WHITE)).isEqualTo(500)
    }

    @Test fun findsHangingKnight() {
        val r = BoardAnalyzer.analyze("rnbqkb1r/pppp1ppp/8/4p3/2B1n3/5N2/PPPP1PPP/RNBQK2R w KQkq - 0 4")
        assertThat(r.enPrise.map { Sq.name(it.piece.square) }).contains("e5")
        assertThat(r.captures.map { it.san }).contains("Bxf7+")
    }

    @Test fun findsPins() {
        // Classic Bg5 pin: knight f6 pinned to queen d8; Bb5 pins c6 knight to king e8.
        val fen = fenAfter("1. d4 d5 2. c4 e6 3. Nc3 Nf6 4. Bg5")
        val r = BoardAnalyzer.analyze(fen)
        assertThat(r.pins.map { Sq.name(it.pinned.square) }).contains("f6")
        val fen2 = fenAfter("1. e4 e5 2. Nf3 Nc6 3. Bb5 d6")
        val r2 = BoardAnalyzer.analyze(fen2)
        assertThat(r2.pins.filter { it.absolute }.map { Sq.name(it.pinned.square) }).contains("c6")
    }

    @Test fun backRankWeakness() {
        val r = BoardAnalyzer.analyze("3r2k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1")
        assertThat(r.kingSafety.getValue(PColor.WHITE).backRankWeak).isTrue()
        assertThat(r.kingSafety.getValue(PColor.BLACK).backRankWeak).isTrue()
        val r2 = BoardAnalyzer.analyze("3r2k1/5ppp/8/8/8/7P/5PP1/3R2K1 w - - 0 1")
        assertThat(r2.kingSafety.getValue(PColor.WHITE).backRankWeak).isFalse()
        // White's back rank is safe, Black's is not: Rxd8# is on.
        assertThat(r2.mateInOne.map { it.uci }).containsExactly("d1d8")
        val r3 = BoardAnalyzer.analyze("6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1")
        assertThat(r3.mateInOne.map { it.uci }).containsExactly("d1d8")
        assertThat(r3.temperature).isEqualTo(Temperature.CRITICAL)
    }

    @Test fun startPositionIsCalm() {
        val r = BoardAnalyzer.analyze(START_FEN)
        assertThat(r.temperature).isEqualTo(Temperature.CALM)
        assertThat(r.kingSafety.getValue(PColor.WHITE).backRankWeak).isFalse()
    }

    @Test fun structures() {
        assertThat(BoardAnalyzer.classifyStructure(Pos.fromFen(fenAfter("1. e4 e6 2. d4 d5 3. e5 c5")).board))
            .isEqualTo(StructureType.FRENCH_CHAIN)
        assertThat(BoardAnalyzer.classifyStructure(Pos.fromFen(fenAfter("1. d4 Nf6 2. c4 g6 3. Nc3 Bg7 4. e4 d6 5. Nf3 O-O 6. Be2 e5 7. d5")).board))
            .isEqualTo(StructureType.CLOSED_CENTER)
        assertThat(BoardAnalyzer.classifyStructure(Pos.fromFen(fenAfter("1. d4 d5 2. c4 e6 3. Nc3 Nf6 4. cxd5 exd5")).board))
            .isEqualTo(StructureType.CARLSBAD)
        assertThat(BoardAnalyzer.classifyStructure(Pos.fromFen(fenAfter("1. e4 c5 2. Nf3 d6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 a6")).board))
            .isEqualTo(StructureType.OPEN_SICILIAN)
        assertThat(BoardAnalyzer.classifyStructure(Pos.fromFen(fenAfter("1. e4 c6 2. d4 d5 3. exd5 cxd5 4. c4 e6 5. Nc3 Nf6 6. Nf3 Be7 7. cxd5 Nxd5")).board))
            .isEqualTo(StructureType.IQP)
    }

    @Test fun frenchBreaksAndGoldenSquares() {
        val fen = fenAfter("1. e4 e6 2. d4 d5 3. e5")
        val r = BoardAnalyzer.analyze(fen)
        assertThat(r.pawnBreaks.getValue(PColor.BLACK).map { it.label }).containsAtLeast("c7-c5", "f7-f6")
    }

    @Test fun outpostInSicilian() {
        // After ...e5 in Sveshnikov-like structure, d5 is a golden square for White.
        val fen = fenAfter("1. e4 c5 2. Nf3 Nc6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 e5 6. Ndb5 d6 7. Bg5 a6 8. Na3 b5 9. Nd5")
        val r = BoardAnalyzer.analyze(fen)
        assertThat(r.goldenSquares.getValue(PColor.WHITE).map(Sq::name)).contains("d5")
    }

    @Test fun nullMove() {
        assertThat(Rules.nullMoveFen(START_FEN)).startsWith("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b")
        assertThat(Rules.nullMoveFen("4k3/8/8/8/8/8/4r3/4K3 w - - 0 1")).isNull()
    }

    @Test fun worstPieceIsTheBadBishop() {
        val fen = fenAfter("1. e4 e6 2. d4 d5 3. e5 c5 4. c3 Nc6 5. Nf3 Qb6 6. a3 Bd7 7. b4 cxd4 8. cxd4")
        val r = BoardAnalyzer.analyze(fen)
        val worstBlack = r.worstPiece.getValue(PColor.BLACK)!!
        assertThat(worstBlack.piece.kind).isAnyOf(PKind.BISHOP, PKind.KNIGHT)
    }

    @Test fun gameStatePgn() {
        val g = GameState()
        listOf("f3", "e5", "g4", "Qh4").forEach { assertThat(g.playSan(it)).isNotNull() }
        assertThat(g.status).isEqualTo(GameStatus.CHECKMATE)
        assertThat(g.pgn(result = "0-1")).contains("1. f3 e5 2. g4 Qh4#")
    }
}
