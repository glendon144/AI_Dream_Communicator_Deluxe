package com.gross.aidreamcommunicator.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Kotlin port of PiKit/modules/ai_interface.py AIInterface.
 * Uses OkHttp (already in app/build.gradle.kts) for an OpenAI-compatible endpoint.
 * Defaults to Baseten env vars, mirrors DEFAULT_BASE_URL/MODEL/TIMEOUT.
 */
class AiClient(
    private val apiKey: String? = null,
    private val baseUrl: String = System.getenv("BASETEN_BASE_URL") ?: "https://inference.baseten.co/v1",
    private val model: String = System.getenv("BASETEN_MODEL") ?: "openai/gpt-oss-120b",
    private val timeoutSec: Double = (System.getenv("OPENAI_API_TIMEOUT")?.toDoubleOrNull() ?: 60.0),
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(timeoutSec.toLong(), TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(timeoutSec.toLong(), TimeUnit.SECONDS)
        .build()
) {
    private val resolvedKey: String? = apiKey ?: System.getenv("BASETEN_API_KEY")
    val hasApiKey: Boolean get() = !resolvedKey.isNullOrBlank()

    fun getConfig(): Map<String, Any> = mapOf(
        "base_url" to baseUrl,
        "model" to model,
        "timeout" to timeoutSec,
        "provider" to "baseten-openai-compatible",
        "has_api_key" to hasApiKey
    )

    private fun buildChatBody(messages: List<Map<String, String>>, maxTokens: Int, temperature: Double, topP: Double): JSONObject {
        val body = JSONObject()
        body.put("model", model)
        val arr = JSONArray()
        for (m in messages) {
            val o = JSONObject()
            o.put("role", m["role"])
            o.put("content", m["content"])
            arr.put(o)
        }
        body.put("messages", arr)
        body.put("max_tokens", maxTokens)
        body.put("temperature", temperature)
        body.put("top_p", topP)
        return body
    }

    suspend fun chat(
        messages: List<Map<String, String>>,
        modelOverride: String? = null,
        maxTokens: Int = 1000,
        temperature: Double = 1.0,
        topP: Double = 1.0
    ): String = withContext(Dispatchers.IO) {
        if (!hasApiKey) throw IllegalStateException("BASETEN_API_KEY not set")
        val bodyJson = buildChatBody(messages, maxTokens, temperature, topP)
        if (modelOverride != null) bodyJson.put("model", modelOverride)
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/chat/completions")
            .header("Authorization", "Bearer $resolvedKey")
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()
        var lastErr: Exception? = null
        var delayMs = 800L
        repeat(3) { attempt ->
            try {
                client.newCall(req).execute().use { resp ->
                    val txt = resp.body?.string() ?: ""
                    if (!resp.isSuccessful) throw RuntimeException("AI HTTP ${resp.code}: $txt")
                    val json = JSONObject(txt)
                    val choices = json.optJSONArray("choices") ?: return@withContext ""
                    if (choices.length() == 0) return@withContext ""
                    val first = choices.getJSONObject(0)
                    val msg = first.optJSONObject("message")
                    return@withContext msg?.optString("content", "") ?: first.optString("text", "")
                }
            } catch (e: Exception) {
                lastErr = e
                if (attempt < 2) Thread.sleep(delayMs).also { delayMs *= 2 }
            }
        }
        throw lastErr ?: RuntimeException("AI chat failed")
    }

    suspend fun query(prompt: String, system: String? = null, stream: Boolean = false, maxTokens: Int = 1000): String {
        val messages = mutableListOf<Map<String, String>>()
        if (system != null) messages.add(mapOf("role" to "system", "content" to system))
        messages.add(mapOf("role" to "user", "content" to prompt))
        return chat(messages, maxTokens = maxTokens)
    }

    // Blocking wrapper for legacy calls (matches ai_interface AIInterface.query positional args)
    fun queryBlocking(prompt: String, system: String? = null): String {
        // Used only in tests; delegates to runBlocking-like via execute
        val messages = mutableListOf<Map<String, String>>()
        if (system != null) messages.add(mapOf("role" to "system", "content" to system))
        messages.add(mapOf("role" to "user", "content" to prompt))
        val bodyJson = buildChatBody(messages, 1000, 1.0, 1.0)
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/chat/completions")
            .header("Authorization", "Bearer $resolvedKey")
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            val txt = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw RuntimeException("AI HTTP ${resp.code}: $txt")
            val json = JSONObject(txt)
            val choices = json.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            return choices.getJSONObject(0).optJSONObject("message")?.optString("content", "") ?: ""
        }
    }

    // Streaming stub: returns Sequence<String> via SSE polling (simplified, uses OkHttp streaming)
    // For now, delegates to non-streaming; real SSE can be added later without API change.
    suspend fun stream(messages: List<Map<String, String>>, maxTokens: Int = 1000): Sequence<String> {
        val full = chat(messages, maxTokens = maxTokens)
        return sequenceOf(full)
    }
}
