package com.chesscoachy.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.learnStore by preferencesDataStore("coachy_learn")

data class LearnProgress(
    /** Completed lesson ids. */
    val completed: Set<String> = emptySet(),
    /** Best star rating (1–3) per lesson. */
    val stars: Map<String, Int> = emptyMap(),
    /** Best accuracy (%) per lesson. */
    val best: Map<String, Int> = emptyMap(),
    /** The lesson the user is working on (last opened, not necessarily completed). */
    val current: String? = null,
    /** Unlock every lesson (experienced players). */
    val unlockAll: Boolean = false,
    /** Tiers the user chose to skip ahead to. */
    val unlockedTiers: Set<Int> = emptySet(),
    /** Optional per-drill blitz timer (Tiers 3–4). */
    val blitzTimer: Boolean = false,
)

/** Learning Path progress: completion, stars, accuracy, the current lesson and unlock options. */
@Singleton
class LearnRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val completedKey = stringSetPreferencesKey("path_completed")
    private val currentKey = stringPreferencesKey("path_current")
    private val unlockKey = booleanPreferencesKey("unlock_all")
    private val tiersKey = stringSetPreferencesKey("unlocked_tiers")
    private val blitzKey = booleanPreferencesKey("blitz_timer")

    val progress: Flow<LearnProgress> = context.learnStore.data.map { p ->
        val m = p.asMap()
        LearnProgress(
            completed = p[completedKey] ?: emptySet(),
            stars = m.filterKeys { it.name.startsWith("stars_") }.map { (k, v) -> k.name.removePrefix("stars_") to (v as Int) }.toMap(),
            best = m.filterKeys { it.name.startsWith("acc_") }.map { (k, v) -> k.name.removePrefix("acc_") to (v as Int) }.toMap(),
            current = p[currentKey],
            unlockAll = p[unlockKey] ?: false,
            unlockedTiers = (p[tiersKey] ?: emptySet()).mapNotNull { it.toIntOrNull() }.toSet(),
            blitzTimer = p[blitzKey] ?: false,
        )
    }

    /** Lesson finished: keeps the best stars / accuracy and marks it completed. */
    suspend fun complete(lessonId: String, stars: Int, accuracy: Int) = context.learnStore.edit { p ->
        val sk = intPreferencesKey("stars_$lessonId")
        val ak = intPreferencesKey("acc_$lessonId")
        if ((p[sk] ?: 0) < stars) p[sk] = stars.coerceIn(1, 3)
        if ((p[ak] ?: 0) < accuracy) p[ak] = accuracy
        p[completedKey] = (p[completedKey] ?: emptySet()) + lessonId
    }

    suspend fun setCurrent(lessonId: String) = context.learnStore.edit { it[currentKey] = lessonId }
    suspend fun setUnlockAll(b: Boolean) = context.learnStore.edit { it[unlockKey] = b }
    suspend fun unlockTier(tier: Int) = context.learnStore.edit { it[tiersKey] = (it[tiersKey] ?: emptySet()) + tier.toString() }
    suspend fun setBlitzTimer(b: Boolean) = context.learnStore.edit { it[blitzKey] = b }
}
