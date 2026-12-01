package com.chesscoachy.data.srs

import com.chesscoachy.data.db.SrsCard
import kotlin.math.roundToInt

/** SuperMemo-2 with chess-specific grading (speed matters in 5+3). */
object Sm2 {
    const val DAY_MS = 24L * 60 * 60 * 1000
    const val RELEARN_MS = 10L * 60 * 1000

    /**
     * 5 = correct and fast (≤ half target), 4 = correct within target, 3 = correct but slow,
     * 2 = wrong but found on 2nd try, 1 = wrong, 0 = gave up / timed out.
     */
    fun grade(correct: Boolean, timeMs: Long, targetMs: Long, secondTry: Boolean = false, gaveUp: Boolean = false): Int = when {
        gaveUp -> 0
        !correct -> if (secondTry) 2 else 1
        timeMs <= targetMs / 2 -> 5
        timeMs <= targetMs -> 4
        else -> 3
    }

    fun review(card: SrsCard, quality: Int, now: Long): SrsCard {
        val q = quality.coerceIn(0, 5)
        val ease = (card.ease + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02))).coerceAtLeast(1.3)
        return if (q < 3) {
            card.copy(
                ease = ease,
                repetitions = 0,
                intervalDays = 0,
                lapses = card.lapses + 1,
                dueAt = now + RELEARN_MS,
                lastReviewedAt = now,
                lastGrade = q,
            )
        } else {
            val reps = card.repetitions + 1
            val interval = when (reps) {
                1 -> 1
                2 -> 4
                else -> (card.intervalDays.coerceAtLeast(1) * ease).roundToInt()
            }
            card.copy(
                ease = ease,
                repetitions = reps,
                intervalDays = interval,
                dueAt = now + interval * DAY_MS,
                lastReviewedAt = now,
                lastGrade = q,
            )
        }
    }
}
