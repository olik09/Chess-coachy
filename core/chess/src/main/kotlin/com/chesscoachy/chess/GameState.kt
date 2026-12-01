package com.chesscoachy.chess

import com.github.bhlangonijr.chesslib.Board

data class PlayedMove(
    val mv: Mv,
    val san: String,
    val fenBefore: String,
    val fenAfter: String,
    val mover: PColor,
    val captured: PKind?,
)

/** Mutable game with history, built on chesslib so repetition/50-move draws are tracked. */
class GameState(val startFen: String = START_FEN) {
    private val board = Board().apply { loadFromFen(startFen) }
    private val _history = mutableListOf<PlayedMove>()
    val history: List<PlayedMove> get() = _history

    val fen: String get() = board.fen
    val sideToMove: PColor get() = Rules.sideToMove(fen)
    val pos: Pos get() = Pos.fromFen(fen)
    val lastMove: PlayedMove? get() = _history.lastOrNull()
    val ply: Int get() = _history.size

    fun legalMoves(): List<Mv> = board.legalMoves().map(Rules::fromChesslib)
    fun legalMovesFrom(sq: Int): List<Mv> = legalMoves().filter { it.from == sq }

    fun play(mv: Mv): PlayedMove? {
        val before = board.fen
        val cm = Rules.toChesslib(mv, board.sideToMove)
        if (!board.legalMoves().contains(cm)) return null
        val san = Rules.san(before, mv)
        val pos = Pos.fromFen(before)
        val mover = pos.sideToMove
        val captured = pos[mv.to]?.kind ?: if (pos[mv.from]?.kind == PKind.PAWN && Sq.file(mv.from) != Sq.file(mv.to)) PKind.PAWN else null
        board.doMove(cm)
        val rec = PlayedMove(mv, san, before, board.fen, mover, captured)
        _history += rec
        return rec
    }

    fun playUci(uci: String) = play(Mv.fromUci(uci))
    fun playSan(san: String) = Rules.parseSan(fen, san)?.let { play(it) }

    fun undo(): PlayedMove? {
        if (_history.isEmpty()) return null
        board.undoMove()
        return _history.removeAt(_history.size - 1)
    }

    val status: GameStatus
        get() = when {
            board.isMated -> GameStatus.CHECKMATE
            board.isStaleMate -> GameStatus.STALEMATE
            board.isInsufficientMaterial -> GameStatus.DRAW_MATERIAL
            board.isRepetition(3) -> GameStatus.DRAW_REPETITION
            board.halfMoveCounter >= 100 -> GameStatus.DRAW_FIFTY
            else -> GameStatus.ONGOING
        }

    fun isCheck(): Boolean = board.isKingAttacked

    fun sanMoves(): List<String> = _history.map { it.san }

    fun pgn(headers: Map<String, String> = emptyMap(), result: String = "*"): String {
        val sb = StringBuilder()
        headers.forEach { (k, v) -> sb.append("[$k \"$v\"]\n") }
        if (startFen != START_FEN) sb.append("[SetUp \"1\"]\n[FEN \"$startFen\"]\n")
        sb.append("[Result \"$result\"]\n\n")
        val startPos = Pos.fromFen(startFen)
        var moveNo = startPos.fullmove
        var white = startPos.sideToMove == PColor.WHITE
        _history.forEachIndexed { i, m ->
            if (white) sb.append("$moveNo. ") else if (i == 0) sb.append("$moveNo... ")
            sb.append(m.san).append(' ')
            if (!white) moveNo++
            white = !white
        }
        sb.append(result)
        return sb.toString()
    }
}
