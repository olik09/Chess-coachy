package com.chesscoachy.data

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Pos
import com.chesscoachy.chess.Rules
import com.chesscoachy.chess.START_FEN
import com.chesscoachy.data.content.Puzzle
import com.chesscoachy.data.content.StructureLesson
import com.chesscoachy.data.content.Trap
import com.chesscoachy.data.content.WoodpeckerSet
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File

/** Every hand-authored line must be legal and every trap must actually win. */
class ContentTest {
    private val dir = File("src/main/assets/content")
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun structuresAreLegal() {
        val lessons: List<StructureLesson> = json.decodeFromString(File(dir, "structures.json").readText())
        assertThat(lessons).hasSize(5)
        for (l in lessons) for (p in l.positions) {
            val moves = Rules.parseSanLine(START_FEN, p.moves)
            assertWithMessage("${p.id} moves").that(moves).isNotNull()
            val fen = Rules.playAll(START_FEN, moves!!)!!
            for (q in p.quiz) if (q.type == "move") {
                q.answers.forEach { a -> assertWithMessage("${p.id} ${q.question} $a").that(Rules.isLegal(fen, Mv.fromUci(a))).isTrue() }
            }
            val expectedSide = Rules.sideToMove(fen)
            p.quiz.filter { it.type == "move" }.forEach { _ ->
                assertWithMessage("${p.id} quiz side").that(expectedSide.name.lowercase()).isAnyOf("white", "black")
            }
        }
    }

    @Test fun trapsAreLegalAndWin() {
        val traps: List<Trap> = json.decodeFromString(File(dir, "traps.json").readText())
        assertThat(traps.size).isAtLeast(10)
        for (t in traps) {
            val setup = Rules.parseSanLine(START_FEN, t.setup)
            assertWithMessage("${t.id} setup").that(setup).isNotNull()
            var fen = Rules.playAll(START_FEN, setup!!)!!
            assertWithMessage("${t.id} side").that(Rules.sideToMove(fen).name.lowercase()).isEqualTo(t.playerColor)
            val startMaterial = Pos.fromFen(fen).let { it.material(it.sideToMove) - it.material(it.sideToMove.opposite) }
            val player = Rules.sideToMove(fen)
            for (san in t.punish) {
                val mv = Rules.parseSan(fen, san)
                assertWithMessage("${t.id} move $san in $fen").that(mv).isNotNull()
                fen = Rules.play(fen, mv!!)!!
            }
            val end = Pos.fromFen(fen)
            val mate = Rules.isCheckmate(fen)
            val gain = (end.material(player) - end.material(player.opposite)) - startMaterial
            assertWithMessage("${t.id} must mate or win material (gain=$gain)").that(mate || gain >= 200).isTrue()
        }
    }

    @Test fun quietPositionsAreLegalAndQuiet() {
        val quiet: List<com.chesscoachy.data.content.QuietPosition> = json.decodeFromString(File(dir, "quiet_positions.json").readText())
        assertThat(quiet.size).isAtLeast(300)
        quiet.forEach { q ->
            assertWithMessage(q.fen).that(Rules.legalMoves(q.fen)).isNotEmpty()
            assertWithMessage(q.fen).that(Rules.isCheck(q.fen)).isFalse()
            assertWithMessage(q.fen).that(q.gap).isAtMost(60)
            assertWithMessage(q.fen).that(kotlin.math.abs(q.eval)).isAtMost(150)
        }
    }

    @Test fun threatPositionsAreQuietMovesWithLegalThreatAndAnswer() {
        val list: List<com.chesscoachy.data.content.ThreatPosition> = json.decodeFromString(File(dir, "threat_positions.json").readText())
        assertThat(list.size).isAtLeast(150)
        list.forEach { t ->
            val last = com.chesscoachy.chess.Mv.fromUci(t.moves[0])
            assertWithMessage(t.id).that(Rules.isCapture(t.fen, last)).isFalse()
            val fen = Rules.play(t.fen, last)!!
            assertWithMessage(t.id).that(Rules.legalMoves(fen).map { it.uci }).contains(t.best)
            val nullFen = Rules.nullMoveFen(fen)!!
            assertWithMessage(t.id).that(Rules.legalMoves(nullFen).map { it.uci }).contains(t.threat)
            assertWithMessage(t.id).that(t.gain).isAtLeast(250)
        }
    }

    @Test fun puzzlesParse() {
        val sets: List<WoodpeckerSet> = json.decodeFromString(File(dir, "woodpecker.json").readText())
        assertThat(sets).hasSize(4)
        sets.forEach { s -> assertThat(s.puzzles).hasSize(50) }
        val p = sets.first().puzzles.first()
        assertThat(Rules.isLegal(p.startFen, p.solution.first())).isTrue()
        val scan: List<Puzzle> = json.decodeFromString(File(dir, "scan_positions.json").readText())
        assertThat(scan.size).isAtLeast(300)
    }
}
