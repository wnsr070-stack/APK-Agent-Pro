package com.example.agent

import com.example.domain.model.AiProviderConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ProviderCallResult(
    val success: Boolean,
    val content: String,
    val usedFallback: Boolean = false,
    val httpCode: Int = 0,
    val latencyMs: Long = 0L
)

/**
 * Real OkHttp client supporting user-configured OpenAI-compatible AI endpoints.
 * Supports test connection, model routing, fallback endpoint, and free-model headers.
 */
class AiProviderClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun isValidHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://", ignoreCase = true)
    }

    suspend fun testConnection(
        endpointUrl: String,
        apiKey: String?,
        modelName: String
    ): ProviderCallResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (!isValidHttpsUrl(endpointUrl)) {
            return@withContext ProviderCallResult(
                false,
                "Endpoint must start with https:// (cleartext HTTP blocked for security)."
            )
        }
        val normalizedUrl = normalizeChatEndpoint(endpointUrl)
        val bodyJson = JSONObject().apply {
            if (modelName.isNotBlank()) put("model", modelName.trim())
            put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ping")))
            put("max_tokens", 8)
        }
        val reqBuilder = Request.Builder()
            .url(normalizedUrl)
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
        if (!apiKey.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
        }
        return@withContext runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val elapsed = System.currentTimeMillis() - start
                if (resp.isSuccessful) {
                    ProviderCallResult(true, "Connected successfully (HTTP ${resp.code}, ${elapsed}ms)", httpCode = resp.code, latencyMs = elapsed)
                } else {
                    val snippet = resp.body?.string()?.take(200).orEmpty()
                    ProviderCallResult(false, "HTTP ${resp.code}: $snippet", httpCode = resp.code, latencyMs = elapsed)
                }
            }
        }.getOrElse {
            ProviderCallResult(false, "Connection failed: ${it.localizedMessage}", latencyMs = System.currentTimeMillis() - start)
        }
    }

    suspend fun sendChatCompletion(
        config: AiProviderConfig,
        apiKey: String?,
        systemPrompt: String,
        userPrompt: String,
        conversationHistory: List<Pair<String, String>> = emptyList()
    ): ProviderCallResult = withContext(Dispatchers.IO) {
        if (config.endpointUrl.isBlank()) {
            return@withContext ProviderCallResult(false, "No AI provider endpoint configured.")
        }
        val primary = executeChat(config.endpointUrl, apiKey, config.modelName, config.freeModelMode, systemPrompt, userPrompt, conversationHistory)
        if (primary.success || config.fallbackEndpointUrl.isBlank()) {
            return@withContext primary
        }
        val fallback = executeChat(config.fallbackEndpointUrl, apiKey, config.modelName, config.freeModelMode, systemPrompt, userPrompt, conversationHistory)
        return@withContext fallback.copy(usedFallback = true)
    }

    private fun executeChat(
        endpoint: String,
        apiKey: String?,
        model: String,
        freeModelMode: Boolean,
        systemPrompt: String,
        userPrompt: String,
        conversationHistory: List<Pair<String, String>>
    ): ProviderCallResult {
        if (!isValidHttpsUrl(endpoint)) {
            return ProviderCallResult(false, "Endpoint must use HTTPS.")
        }
        val start = System.currentTimeMillis()
        val resolvedModel = if (freeModelMode && model.isNotBlank() && !model.endsWith(":free")) {
            "$model:free"
        } else model

        val payload = JSONObject().apply {
            if (resolvedModel.isNotBlank()) put("model", resolvedModel)
            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", systemPrompt))
            conversationHistory.takeLast(12).forEach { (role, content) ->
                if ((role == "user" || role == "assistant") && content.isNotBlank()) {
                    messages.put(JSONObject().put("role", role).put("content", content.take(3000)))
                }
            }
            messages.put(JSONObject().put("role", "user").put("content", userPrompt))
            put("messages", messages)
            put("max_tokens", 700)
        }
        val reqBuilder = Request.Builder()
            .url(normalizeChatEndpoint(endpoint))
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (!apiKey.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
        }
        return runCatching {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val elapsed = System.currentTimeMillis() - start
                if (!resp.isSuccessful) {
                    return@use ProviderCallResult(false, "HTTP ${resp.code}: ${raw.take(240)}", httpCode = resp.code, latencyMs = elapsed)
                }
                val parsed = runCatching {
                    JSONObject(raw)
                        .getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")
                }.getOrDefault(raw.take(600))
                ProviderCallResult(true, parsed, httpCode = resp.code, latencyMs = elapsed)
            }
        }.getOrElse {
            ProviderCallResult(false, "Network error: ${it.localizedMessage}", latencyMs = System.currentTimeMillis() - start)
        }
    }

    private fun normalizeChatEndpoint(url: String): String {
        val trimmed = url.trim().trimEnd('/')
        return when {
            trimmed.endsWith("/chat/completions") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/chat/completions"
            else -> "$trimmed/v1/chat/completions"
        }
    }
}
