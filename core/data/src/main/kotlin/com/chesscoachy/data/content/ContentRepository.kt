package com.chesscoachy.data.content

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContentRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private val cache = HashMap<String, Any>()

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> load(name: String, parse: (String) -> T): T = mutex.withLock {
        cache[name] as T? ?: withContext(Dispatchers.IO) {
            val text = context.assets.open("content/$name").bufferedReader().use { it.readText() }
            parse(text).also { cache[name] = it }
        }
    }

    suspend fun woodpeckerSets(): List<WoodpeckerSet> = load("woodpecker.json") { json.decodeFromString(it) }
    suspend fun scanPositions(): List<Puzzle> = load("scan_positions.json") { json.decodeFromString(it) }
    suspend fun funnelPositions(): List<Puzzle> = load("funnel_positions.json") { json.decodeFromString(it) }
    suspend fun dailyPool(): List<Puzzle> = load("daily_pool.json") { json.decodeFromString(it) }
    suspend fun structures(): List<StructureLesson> = load("structures.json") { json.decodeFromString(it) }
    suspend fun quietPositions(): List<QuietPosition> = load("quiet_positions.json") { json.decodeFromString(it) }
    suspend fun threatPositions(): List<ThreatPosition> = load("threat_positions.json") { json.decodeFromString(it) }
    /** Raw text of an optional content file, or null if it isn't shipped. */
    suspend fun text(name: String): String? = runCatching { load(name) { it } }.getOrNull()
    suspend fun traps(): List<Trap> = load("traps.json") { json.decodeFromString(it) }
}
