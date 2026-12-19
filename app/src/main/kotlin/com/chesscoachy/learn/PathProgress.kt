package com.chesscoachy.learn

import com.chesscoachy.data.settings.LearnProgress

enum class NodeState { COMPLETED, CURRENT, UNLOCKED, LOCKED }

/** Pure Learning Path rules: unlocking, the lesson to resume, stars. Unit-tested in CurriculumTest. */
object PathProgress {
    /** A lesson unlocks when the previous one is completed (or via "unlock all" / tier skip-ahead). */
    fun isUnlocked(id: String, p: LearnProgress): Boolean {
        val i = Curriculum.lessons.indexOfFirst { it.id == id }
        if (i < 0) return false
        if (i == 0 || p.unlockAll || id in p.completed) return true
        if (Curriculum.tierOf(id).number in p.unlockedTiers) return true
        return Curriculum.lessons[i - 1].id in p.completed
    }

    /** Where "Continue" goes: the remembered lesson if still open, else the first unlocked, unfinished one. */
    fun resume(p: LearnProgress): PathLesson {
        p.current?.let { id -> Curriculum.lesson(id)?.takeIf { it.id !in p.completed && isUnlocked(it.id, p) }?.let { return it } }
        return Curriculum.lessons.firstOrNull { it.id !in p.completed && isUnlocked(it.id, p) }
            ?: Curriculum.lessons.firstOrNull { it.id !in p.completed }
            ?: Curriculum.lessons.last()
    }

    fun state(id: String, p: LearnProgress): NodeState = when {
        id in p.completed -> NodeState.COMPLETED
        resume(p).id == id -> NodeState.CURRENT
        isUnlocked(id, p) -> NodeState.UNLOCKED
        else -> NodeState.LOCKED
    }

    fun unitProgress(u: PathUnit, p: LearnProgress) = u.lessons.count { it.id in p.completed } / u.lessons.size.toFloat()
    fun tierProgress(t: Tier, p: LearnProgress) = t.lessons.count { it.id in p.completed } / t.lessons.size.toFloat()
    fun starsIn(t: Tier, p: LearnProgress) = t.lessons.sumOf { p.stars[it.id] ?: 0 }

    /**
     * Challenge score: 1.0 = solved first try without hints; 0.5 = solved after mistakes or hints;
     * 0 = solution shown or time ran out.
     */
    fun challengeScore(solved: Boolean, mistakes: Int, hints: Int, solutionShown: Boolean): Double = when {
        !solved || solutionShown -> 0.0
        mistakes == 0 && hints == 0 -> 1.0
        else -> 0.5
    }

    /** 3 stars ≥ 90 %, 2 stars ≥ 60 %, otherwise 1 star (finishing always earns one). */
    fun stars(accuracy: Double): Int = when {
        accuracy >= 0.9 -> 3
        accuracy >= 0.6 -> 2
        else -> 1
    }
}
