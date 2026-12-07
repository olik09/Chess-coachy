package com.chesscoachy.learn

import com.chesscoachy.chess.Mv
import com.chesscoachy.data.content.ContentRepository
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One verified position. [sol] alternates player / opponent moves (UCI) from [start];
 * [alts] lists, per player move, every move Stockfish rates as good as the stored one.
 */
@Serializable
data class PathItem(
    val start: String,
    val pre: String? = null,
    val last: String? = null,
    val sol: List<String>,
    val alts: List<List<String>>,
    @SerialName("r") val rating: Int = 0,
    val src: String = "",
) {
    val solution: List<Mv> get() = sol.map(Mv::fromUci)
    val lastMove: Mv? get() = last?.let(Mv::fromUci)
    /** Every move accepted for the player's [playerMove]-th move (0-based). */
    fun accepted(playerMove: Int): Set<Mv> = (alts.getOrNull(playerMove).orEmpty() + listOfNotNull(sol.getOrNull(playerMove * 2))).map(Mv::fromUci).toSet()
}

/** Role of each item in the lesson loop: [0] concept hook, [1] guided walkthrough, rest = challenges. */
data class LessonPositions(val hook: PathItem, val guided: PathItem, val challenges: List<PathItem>)

@Singleton
class LessonContent @Inject constructor(private val content: ContentRepository) {
    private var cache: Map<String, List<PathItem>>? = null

    suspend fun all(): Map<String, List<PathItem>> = cache ?: parse(content.text("learning_path.json") ?: "{}").also { cache = it }

    suspend fun positions(lessonId: String, challenges: Int, seed: Long = System.nanoTime()): LessonPositions? = all()[lessonId]?.let { pick(it, challenges, seed) }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): Map<String, List<PathItem>> = json.decodeFromString(text)

        fun pick(items: List<PathItem>, challenges: Int, seed: Long): LessonPositions? {
            if (items.size < 3) return null
            val pool = items.drop(2).shuffled(java.util.Random(seed))
            return LessonPositions(items[0], items[1], pool.take(challenges))
        }
    }
}
