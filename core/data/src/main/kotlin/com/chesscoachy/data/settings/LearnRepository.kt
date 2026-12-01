package com.chesscoachy.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.learnStore by preferencesDataStore("coachy_learn")

data class LearnProgress(
    val completed: Set<String> = emptySet(),
    val best: Map<String, Int> = emptyMap(),
    val unlockAll: Boolean = false,
)

/** Which Learning Path lessons are passed, and the best drill score (%) for each. */
@Singleton
class LearnRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val completedKey = stringSetPreferencesKey("completed")
    private val unlockKey = booleanPreferencesKey("unlock_all")

    val progress: Flow<LearnProgress> = context.learnStore.data.map { p ->
        LearnProgress(
            completed = p[completedKey] ?: emptySet(),
            best = p.asMap().filterKeys { it.name.startsWith("best_") }.map { (k, v) -> k.name.removePrefix("best_") to (v as Int) }.toMap(),
            unlockAll = p[unlockKey] ?: false,
        )
    }

    suspend fun recordScore(lessonId: String, percent: Int, passed: Boolean) = context.learnStore.edit { p ->
        val key = intPreferencesKey("best_$lessonId")
        if ((p[key] ?: 0) < percent) p[key] = percent
        if (passed) p[completedKey] = (p[completedKey] ?: emptySet()) + lessonId
    }

    suspend fun markDone(lessonId: String) = context.learnStore.edit { p -> p[completedKey] = (p[completedKey] ?: emptySet()) + lessonId }

    suspend fun setUnlockAll(b: Boolean) = context.learnStore.edit { it[unlockKey] = b }
}
