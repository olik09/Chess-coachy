package com.chesscoachy.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [SrsCard::class, Attempt::class, GameRecord::class, WoodpeckerResult::class, RatingPoint::class],
    version = 1,
    exportSchema = true,
)
abstract class CoachyDatabase : RoomDatabase() {
    abstract fun srs(): SrsDao
    abstract fun attempts(): AttemptDao
    abstract fun games(): GameDao
    abstract fun woodpecker(): WoodpeckerDao
    abstract fun ratings(): RatingDao
}
