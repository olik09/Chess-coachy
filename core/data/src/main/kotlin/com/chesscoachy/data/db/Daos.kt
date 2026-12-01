package com.chesscoachy.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class BlindspotCount(val blindspot: String, val total: Int, val due: Int)
data class ModuleStat(val module: String, val attempts: Int, val correct: Int, val avgMs: Double)

@Dao
interface SrsDao {
    @Upsert suspend fun upsert(card: SrsCard)
    @Query("SELECT * FROM srs_cards WHERE id = :id") suspend fun get(id: String): SrsCard?
    @Query("SELECT * FROM srs_cards WHERE dueAt <= :now ORDER BY dueAt LIMIT :limit") suspend fun due(now: Long, limit: Int = 50): List<SrsCard>
    @Query("SELECT * FROM srs_cards WHERE blindspot = :blindspot ORDER BY dueAt LIMIT :limit") suspend fun byBlindspot(blindspot: String, limit: Int = 50): List<SrsCard>
    @Query("SELECT COUNT(*) FROM srs_cards WHERE dueAt <= :now") fun dueCount(now: Long): Flow<Int>
    @Query("SELECT blindspot, COUNT(*) AS total, SUM(CASE WHEN dueAt <= :now THEN 1 ELSE 0 END) AS due FROM srs_cards GROUP BY blindspot ORDER BY total DESC")
    fun blindspotCounts(now: Long): Flow<List<BlindspotCount>>
    @Query("DELETE FROM srs_cards WHERE id = :id") suspend fun delete(id: String)
}

@Dao
interface AttemptDao {
    @Insert suspend fun insert(a: Attempt)
    @Query("SELECT module, COUNT(*) AS attempts, SUM(correct) AS correct, AVG(timeMs) AS avgMs FROM attempts WHERE at >= :since GROUP BY module")
    fun stats(since: Long): Flow<List<ModuleStat>>
    @Query("SELECT * FROM attempts WHERE module = :module ORDER BY at DESC LIMIT :limit") suspend fun recent(module: String, limit: Int = 100): List<Attempt>
    @Query("SELECT blindspot FROM attempts WHERE correct = 0 AND blindspot IS NOT NULL AND at >= :since") suspend fun misses(since: Long): List<String>
    @Query("SELECT COUNT(*) FROM attempts WHERE module = :module") fun count(module: String): Flow<Int>
    @Query("SELECT COUNT(DISTINCT (at / 86400000)) FROM attempts WHERE at >= :since") fun activeDays(since: Long): Flow<Int>
}

@Dao
interface GameDao {
    @Insert suspend fun insert(g: GameRecord): Long
    @Query("UPDATE games SET auditJson = :audit, accuracy = :accuracy WHERE id = :id") suspend fun setAudit(id: Long, audit: String, accuracy: Double?)
    @Query("SELECT * FROM games WHERE id = :id") suspend fun get(id: Long): GameRecord?
    @Query("SELECT * FROM games ORDER BY playedAt DESC LIMIT :limit") fun recent(limit: Int = 50): Flow<List<GameRecord>>
}

@Dao
interface WoodpeckerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(r: WoodpeckerResult)
    @Query("SELECT * FROM woodpecker_results WHERE setId = :setId AND cycle = :cycle") suspend fun cycle(setId: String, cycle: Int): List<WoodpeckerResult>
    @Query("SELECT * FROM woodpecker_results WHERE setId = :setId") fun all(setId: String): Flow<List<WoodpeckerResult>>
    @Query("SELECT COALESCE(MAX(cycle), 1) FROM woodpecker_results WHERE setId = :setId") suspend fun maxCycle(setId: String): Int
    @Query("DELETE FROM woodpecker_results WHERE setId = :setId") suspend fun reset(setId: String)
}

@Dao
interface RatingDao {
    @Insert suspend fun insert(p: RatingPoint)
    @Query("SELECT * FROM rating_points ORDER BY at") fun all(): Flow<List<RatingPoint>>
    @Query("SELECT * FROM rating_points ORDER BY at DESC LIMIT 1") suspend fun latest(): RatingPoint?
}
