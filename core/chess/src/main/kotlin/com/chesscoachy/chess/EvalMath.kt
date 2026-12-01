package com.chesscoachy.chess

import kotlin.math.exp

object EvalMath {
    /** Lichess win-probability model, 0..100 for the side whose perspective cp is in. */
    fun winPercent(cp: Int): Double = 50 + 50 * (2 / (1 + exp(-0.00368208 * cp)) - 1)

    /** Converts a mate score into a large centipawn equivalent for comparisons. */
    fun mateToCp(mateIn: Int): Int = if (mateIn > 0) 10000 - mateIn * 10 else -10000 - mateIn * 10

    fun formatCp(cp: Int?, mate: Int?): String = when {
        mate != null -> if (mate > 0) "#$mate" else "#-${-mate}"
        cp == null -> "?"
        else -> (if (cp >= 0) "+" else "") + String.format(java.util.Locale.US, "%.1f", cp / 100.0)
    }

    /** Classic accuracy curve from win% loss (lichess). */
    fun moveAccuracy(winBefore: Double, winAfter: Double): Double {
        val diff = (winBefore - winAfter).coerceAtLeast(0.0)
        return (103.1668 * exp(-0.04354 * diff) - 3.1669).coerceIn(0.0, 100.0)
    }
}
