package com.chesscoachy.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A position the player got wrong, scheduled for spaced repetition. */
@Entity(tableName = "srs_cards", indices = [Index("dueAt"), Index("blindspot")])
data class SrsCard(
    @PrimaryKey val id: String,
    val blindspot: String,
    /** Position the player must solve (player to move). */
    val fen: String,
    /** Solution in UCI, player moves and forced replies alternating. */
    val solution: String,
    val prompt: String,
    val explanation: String = "",
    val source: String,
    val ease: Double = 2.5,
    val intervalDays: Int = 0,
    val repetitions: Int = 0,
    val lapses: Int = 0,
    val dueAt: Long,
    val lastReviewedAt: Long? = null,
    val lastGrade: Int? = null,
    val createdAt: Long,
)

@Entity(tableName = "attempts", indices = [Index("module"), Index("at")])
data class Attempt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val module: String,
    val itemId: String,
    val correct: Boolean,
    val timeMs: Long,
    val blindspot: String? = null,
    val at: Long,
    val detail: String = "",
)

@Entity(tableName = "games", indices = [Index("playedAt")])
data class GameRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pgn: String,
    /** Space-separated UCI moves from the initial position (exact replay for audits). */
    val uciMoves: String,
    val result: String,
    val userColor: String,
    val botId: String,
    val botName: String,
    val botElo: Int,
    /** Comma-separated milliseconds spent per ply (both sides). */
    val moveTimesMs: String,
    /** Comma-separated clock remaining after each ply. */
    val clockAfterMs: String,
    val endedBy: String,
    val accuracy: Double? = null,
    val auditJson: String? = null,
    val playedAt: Long,
    val tournamentId: Long? = null,
)

@Entity(tableName = "woodpecker_results", primaryKeys = ["setId", "puzzleId", "cycle"])
data class WoodpeckerResult(
    val setId: String,
    val puzzleId: String,
    val cycle: Int,
    val correct: Boolean,
    val timeMs: Long,
    val at: Long,
)

@Entity(tableName = "rating_points", indices = [Index("at")])
data class RatingPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val rating: Int,
    val source: String,
)
