package com.chesscoachy.data.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore("coachy_settings")

enum class LlmProviderType { NONE, GEMINI, OPENAI }

data class CoachSettings(
    val rating: Int = 1000,
    val targetRating: Int = 2000,
    val scanSeconds: Int = 5,
    val coachHintsInGames: Boolean = true,
    val haptics: Boolean = true,
    val llmProvider: LlmProviderType = LlmProviderType.NONE,
    val llmModel: String = "",
    val hasApiKey: Boolean = false,
    val onboarded: Boolean = false,
    val boardTheme: Int = 0,
)

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private object K {
        val rating = intPreferencesKey("rating")
        val target = intPreferencesKey("target")
        val scan = intPreferencesKey("scan_seconds")
        val hints = booleanPreferencesKey("hints")
        val haptics = booleanPreferencesKey("haptics")
        val llm = stringPreferencesKey("llm")
        val model = stringPreferencesKey("llm_model")
        val key = stringPreferencesKey("llm_key_enc")
        val onboarded = booleanPreferencesKey("onboarded")
        val theme = intPreferencesKey("board_theme")
    }

    val settings: Flow<CoachSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): CoachSettings = settings.first()

    private fun Preferences.toSettings() = CoachSettings(
        rating = this[K.rating] ?: 1000,
        targetRating = this[K.target] ?: 2000,
        scanSeconds = this[K.scan] ?: 5,
        coachHintsInGames = this[K.hints] ?: true,
        haptics = this[K.haptics] ?: true,
        llmProvider = runCatching { LlmProviderType.valueOf(this[K.llm] ?: "NONE") }.getOrDefault(LlmProviderType.NONE),
        llmModel = this[K.model] ?: "",
        hasApiKey = !this[K.key].isNullOrEmpty(),
        onboarded = this[K.onboarded] ?: false,
        boardTheme = this[K.theme] ?: 0,
    )

    suspend fun setRating(r: Int) = context.dataStore.edit { it[K.rating] = r.coerceIn(400, 3000) }
    suspend fun setTarget(r: Int) = context.dataStore.edit { it[K.target] = r }
    suspend fun setScanSeconds(s: Int) = context.dataStore.edit { it[K.scan] = s.coerceIn(2, 10) }
    suspend fun setHints(b: Boolean) = context.dataStore.edit { it[K.hints] = b }
    suspend fun setHaptics(b: Boolean) = context.dataStore.edit { it[K.haptics] = b }
    suspend fun setOnboarded() = context.dataStore.edit { it[K.onboarded] = true }
    suspend fun setBoardTheme(t: Int) = context.dataStore.edit { it[K.theme] = t }
    suspend fun setLlm(provider: LlmProviderType, model: String) = context.dataStore.edit {
        it[K.llm] = provider.name; it[K.model] = model
    }

    suspend fun setApiKey(key: String?) = context.dataStore.edit {
        if (key.isNullOrBlank()) it.remove(K.key) else it[K.key] = encrypt(key.trim())
    }

    suspend fun apiKey(): String? = context.dataStore.data.first()[K.key]?.let { runCatching { decrypt(it) }.getOrNull() }

    // --- Android Keystore AES-GCM so the API key never sits in plain text on disk.
    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val out = c.iv + c.doFinal(plain.toByteArray())
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(enc: String): String {
        val raw = Base64.decode(enc, Base64.NO_WRAP)
        val iv = raw.copyOfRange(0, 12)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv)) }
        return String(c.doFinal(raw.copyOfRange(12, raw.size)))
    }

    private companion object { const val ALIAS = "coachy_llm_key" }
}
