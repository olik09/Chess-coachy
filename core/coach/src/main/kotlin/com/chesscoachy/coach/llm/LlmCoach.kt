package com.chesscoachy.coach.llm

import com.chesscoachy.data.settings.LlmProviderType
import com.chesscoachy.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Optional natural-language layer. It only REPHRASES facts computed by BoardAnalyzer and
 * Stockfish (passed in [facts]); it is told never to invent moves or evaluations.
 */
@Singleton
class LlmCoach @Inject constructor(private val settings: SettingsRepository) {
    private val client = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun available(): Boolean {
        val s = settings.current()
        return s.llmProvider != LlmProviderType.NONE && s.hasApiKey
    }

    suspend fun explain(facts: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val s = settings.current()
            val key = settings.apiKey() ?: error("No API key set")
            val prompt = PROMPT + "\n\nFACTS (verified by engine):\n" + facts
            when (s.llmProvider) {
                LlmProviderType.GEMINI -> gemini(key, s.llmModel.ifBlank { "gemini-2.5-flash" }, prompt)
                LlmProviderType.OPENAI -> openAi(key, s.llmModel.ifBlank { "gpt-4o-mini" }, prompt)
                LlmProviderType.NONE -> error("LLM disabled")
            }
        }
    }

    private fun gemini(key: String, model: String, prompt: String): String {
        val body = buildJsonObject {
            put("contents", buildJsonArray { add(buildJsonObject { put("parts", buildJsonArray { add(buildJsonObject { put("text", prompt) }) }) }) })
        }
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .header("x-goog-api-key", key)
            .post(body.toString().toRequestBody(JSON))
            .build()
        client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) error("Gemini error ${r.code}: ${text.take(200)}")
            val root = json.parseToJsonElement(text).jsonObject
            return root["candidates"]!!.jsonArray[0].jsonObject["content"]!!.jsonObject["parts"]!!.jsonArray
                .joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }.trim()
        }
    }

    private fun openAi(key: String, model: String, prompt: String): String {
        val body = JsonObject(
            mapOf(
                "model" to JsonPrimitive(model),
                "messages" to JsonArray(listOf(JsonObject(mapOf("role" to JsonPrimitive("user"), "content" to JsonPrimitive(prompt))))),
            ),
        )
        val req = Request.Builder()
            .url("https://api.openai.com/v1/chat/completions")
            .header("Authorization", "Bearer $key")
            .post(body.toString().toRequestBody(JSON))
            .build()
        client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) error("OpenAI error ${r.code}: ${text.take(200)}")
            val root = json.parseToJsonElement(text).jsonObject
            return root["choices"]!!.jsonArray[0].jsonObject["message"]!!.jsonObject["content"]!!.jsonPrimitive.content.trim()
        }
    }

    private companion object {
        val JSON = "application/json".toMediaType()
        const val PROMPT = """You are a chess coach (International Master) training a 1000-1600 blitz player.
Explain the position using ONLY the facts below. Never invent moves, variations or evaluations that
are not in the facts. Use the RADAR method vocabulary (Reply, Alarms, Direct, Activate, Recheck) and the
thermometer (Calm / Tense / Critical). Be concrete, encouraging and short: at most 110 words, plain text."""
    }
}
