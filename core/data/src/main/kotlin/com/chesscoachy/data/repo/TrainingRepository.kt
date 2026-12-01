package com.chesscoachy.data.repo

import com.chesscoachy.data.db.Attempt
import com.chesscoachy.data.db.CoachyDatabase
import com.chesscoachy.data.db.GameRecord
import com.chesscoachy.data.db.RatingPoint
import com.chesscoachy.data.db.SrsCard
import com.chesscoachy.data.db.WoodpeckerResult
import com.chesscoachy.data.settings.SettingsRepository
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.data.srs.Sm2
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow
import kotlin.math.roundToInt

enum class Module(val title: String) {
    SCAN("3-Second Scan"), FUNNEL("Thought Funnel"), STRUCTURE("Structure Lab"), TRAP("Trap Drills"),
    WOODPECKER("Woodpecker"), TOURNAMENT("Tournament"), REVIEW("Blindspot Review"), DAILY("Daily Puzzles"),
    LEARN("Learning Path"),
}

/** Single entry point for recording training results, SRS scheduling and the rating estimate. */
@Singleton
class TrainingRepository @Inject constructor(
    private val db: CoachyDatabase,
    private val settings: SettingsRepository,
) {
    private fun now() = System.currentTimeMillis()

    val dueCount get() = db.srs().dueCount(now())
    fun blindspotCounts() = db.srs().blindspotCounts(now())
    fun moduleStats(sinceDays: Int = 30) = db.attempts().stats(now() - sinceDays * Sm2.DAY_MS)
    fun activeDays(sinceDays: Int = 30) = db.attempts().activeDays(now() - sinceDays * Sm2.DAY_MS)
    fun ratingHistory() = db.ratings().all()
    fun recentGames() = db.games().recent()
    fun attemptCount(module: Module) = db.attempts().count(module.name)

    suspend fun record(module: Module, itemId: String, correct: Boolean, timeMs: Long, blindspot: Blindspot? = null, detail: String = "") {
        db.attempts().insert(Attempt(module = module.name, itemId = itemId, correct = correct, timeMs = timeMs, blindspot = blindspot?.name, at = now(), detail = detail))
    }

    /** Adds (or re-arms) a card for a position the player got wrong. */
    suspend fun addMistake(
        id: String, blindspot: Blindspot, fen: String, solution: List<String>, prompt: String,
        explanation: String, source: Module,
    ) {
        val existing = db.srs().get(id)
        val card = existing?.let { Sm2.review(it, 1, now()) } ?: SrsCard(
            id = id, blindspot = blindspot.name, fen = fen, solution = solution.joinToString(" "),
            prompt = prompt, explanation = explanation, source = source.name, dueAt = now() + Sm2.RELEARN_MS, createdAt = now(),
        )
        db.srs().upsert(card)
    }

    suspend fun dueCards(limit: Int = 30): List<SrsCard> = db.srs().due(now(), limit)
    suspend fun cardsFor(blindspot: Blindspot) = db.srs().byBlindspot(blindspot.name)

    suspend fun review(card: SrsCard, quality: Int) {
        db.srs().upsert(Sm2.review(card, quality, now()))
        db.attempts().insert(Attempt(module = Module.REVIEW.name, itemId = card.id, correct = quality >= 3, timeMs = 0, blindspot = card.blindspot, at = now()))
    }

    suspend fun woodpeckerCycle(setId: String, cycle: Int) = db.woodpecker().cycle(setId, cycle)
    suspend fun woodpeckerMaxCycle(setId: String) = db.woodpecker().maxCycle(setId)
    fun woodpeckerAll(setId: String) = db.woodpecker().all(setId)
    suspend fun woodpeckerResult(r: WoodpeckerResult) = db.woodpecker().put(r)
    suspend fun woodpeckerReset(setId: String) = db.woodpecker().reset(setId)

    suspend fun saveGame(g: GameRecord): Long = db.games().insert(g)
    suspend fun setAudit(id: Long, json: String, accuracy: Double?) = db.games().setAudit(id, json, accuracy)
    suspend fun game(id: Long) = db.games().get(id)

    /**
     * Elo-style update of the training rating from a result against an opponent/puzzle of
     * [opponentRating]. K is higher early on so the estimate converges quickly.
     */
    suspend fun updateRating(opponentRating: Int, score: Double, source: String, kFactor: Double = 24.0): Int {
        val current = settings.current().rating
        val expected = 1.0 / (1.0 + 10.0.pow((opponentRating - current) / 400.0))
        val newRating = (current + kFactor * (score - expected)).roundToInt()
        settings.setRating(newRating)
        db.ratings().insert(RatingPoint(at = now(), rating = newRating, source = source))
        return newRating
    }

    /** Where the player loses the most points recently: drives the daily plan. */
    suspend fun topBlindspots(days: Int = 14): List<Pair<Blindspot, Int>> =
        db.attempts().misses(now() - days * Sm2.DAY_MS)
            .mapNotNull { runCatching { Blindspot.valueOf(it) }.getOrNull() }
            .groupingBy { it }.eachCount().toList().sortedByDescending { it.second }
}
