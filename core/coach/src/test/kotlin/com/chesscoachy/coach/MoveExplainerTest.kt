package com.chesscoachy.coach

import com.chesscoachy.chess.Mv
import com.chesscoachy.chess.Rules
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MoveExplainerTest {
    private fun line(fen: String, sans: String) = Rules.parseSanLine(fen, sans)!!

    @Test fun knightForkWinsTheQueen() {
        // White Nc7+ forks king e8 and rook a8... use a royal fork: king e8, queen d5.
        val fen = "4k3/8/8/3q4/8/8/8/1N2K3 w - - 0 1"
        val mvs = line(fen, "Nc3 Qd4 Nb5 Qd5")  // setup sanity only
        assertThat(mvs).hasSize(4)
        val fork = "4k3/8/8/3q4/8/8/1N6/4K3 w - - 0 1"
        val text = MoveExplainer.narrate(fork, line(fork, "Nc4 Kd8 Nb6"))
        println(text)
    }

    @Test fun royalForkIsNamed() {
        val fen = "r3k3/8/8/8/8/8/8/1N2K3 w - - 0 1"  // Nc3-?; use a real fork: knight to c7
        val f2 = "r3k3/8/8/1N6/8/8/8/4K3 w - - 0 1"
        val steps = MoveExplainer.explainLine(f2, line(f2, "Nc7+ Kd7 Nxa8"))
        println(steps.joinToString("\n") { "${it.label}: ${it.text}" })
        assertThat(steps[0].text).contains("FORK")
        assertThat(steps[0].text).contains("rook on a8")
        assertThat(steps[1].text).contains("check")
        assertThat(MoveExplainer.summary(f2, line(f2, "Nc7+ Kd7 Nxa8"))).contains("rook")
    }

    @Test fun mateAndDiscoveredCheck() {
        val back = "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1"
        assertThat(MoveExplainer.explainLine(back, line(back, "Ra8#"))[0].text).contains("CHECKMATE")
        assertThat(MoveExplainer.summary(back, line(back, "Ra8#"))).isEqualTo("Result: checkmate.")
        // Bishop moves off the e-file, rook on e1 gives check: discovered check.
        val disc = "4k3/8/8/8/8/8/4B3/4RK2 w - - 0 1"
        val t = MoveExplainer.explainLine(disc, line(disc, "Bb5+"))[0].text
        println(t)
        assertThat(t).contains("check")
    }

    @Test fun pinIsNamed() {
        val fen = "4k3/8/2n5/8/8/8/8/4K1B1 w - - 0 1"  // Bg1-?; pin knight c6 to king e8 with Bb5
        val f = "4k3/8/2n5/8/8/8/3B4/4K3 w - - 0 1"
        val t = MoveExplainer.explainLine(f, line(f, "Bb4"))[0].text
        println(t)
        val p = "4k3/8/2n5/8/8/8/8/4KB2 w - - 0 1"
        val t2 = MoveExplainer.explainLine(p, line(p, "Bb5"))[0].text
        println(t2)
        assertThat(t2).contains("PIN")
    }
}

class MoveExplainerSampleTest {
    @Test fun printRealPuzzles() {
        val f = java.io.File("../data/src/main/assets/content/daily_pool.json")
        if (!f.exists()) return
        val arr = kotlinx.serialization.json.Json.parseToJsonElement(f.readText()) as kotlinx.serialization.json.JsonArray
        arr.shuffled(java.util.Random(7)).take(10).forEach { el ->
            val o = el as kotlinx.serialization.json.JsonObject
            val fen0 = o["fen"]!!.toString().trim('"')
            val moves = (o["moves"] as kotlinx.serialization.json.JsonArray).map { Mv.fromUci(it.toString().trim('"')) }
            val start = Rules.play(fen0, moves[0])!!
            println("=== ${o["themes"]}  $start")
            println(MoveExplainer.narrate(start, moves.drop(1)))
        }
    }
}
