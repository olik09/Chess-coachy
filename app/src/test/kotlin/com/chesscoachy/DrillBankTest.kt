package com.chesscoachy

import com.chesscoachy.chess.Rules
import com.chesscoachy.learn.DrillBank
import com.chesscoachy.learn.DrillBank.toDrill
import com.chesscoachy.learn.QType
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/** The shipped, independently verified drill bank must load and cover every engine-judged drill. */
class DrillBankTest {
    private val file = listOf("../core/data/src/main/assets/content/drill_bank.json", "core/data/src/main/assets/content/drill_bank.json")
        .map(::File).first { it.exists() }

    @Test fun everyEngineKindIsCoveredAndValid() {
        val entries = DrillBank.parse(file.readText())
        val byKind = entries.groupBy { it.kind }
        DrillBank.KINDS.forEach { k -> assertWithMessage("bank questions for $k").that(byKind[k.name].orEmpty().size).isAtLeast(15) }
        entries.forEach { e ->
            val q = e.toDrill()
            assertWithMessage(e.prompt).that(Rules.legalMoves(q.fen)).isNotEmpty()
            when (q.type) {
                QType.TAP_ONE, QType.TAP_ALL -> assertThat(q.squares).isNotEmpty()
                QType.CHOICE -> assertThat(q.correct).isIn(q.options.indices)
                QType.FIND_MOVES -> q.moves.forEach { assertWithMessage(e.prompt).that(Rules.isLegal(q.fen, it)).isTrue() }
                QType.PLAY_LINE -> Unit
            }
        }
    }
}
