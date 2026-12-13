package com.example.glmrootagent.core.glm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ProbeResult(
    val ok: Boolean,
    val millis: Long,
    val message: String
)

/**
 * 连通性探测：真的发一次最小请求（8 token），把延迟和原文错误摆出来。
 * 构建机连不上境外的模型端点，所以这一步只能在手机上做；做出来了就不用猜「是网络还是 Key」。
 */
object ConnectionProbe {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun probe(protocol: ApiProtocol, config: GlmConfig): ProbeResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        runCatching {
            val request = when (protocol) {
                ApiProtocol.ANTHROPIC -> anthropicRequest(config)
                ApiProtocol.GEMINI -> geminiRequest(config)
                ApiProtocol.OPENAI_CHAT -> openAiRequest(config)
            }
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val elapsed = System.currentTimeMillis() - started
                if (!response.isSuccessful) {
                    return@use ProbeResult(
                        false,
                        elapsed,
                        "HTTP ${response.code}\n${snippet(body)}"
                    )
                }
                val text = extractText(protocol, body)
                ProbeResult(
                    true,
                    elapsed,
                    "通了（${elapsed}ms）\n模型回复：${text.ifBlank { "（空回复，但请求成功）" }}"
                )
            }
        }.getOrElse { error ->
            ProbeResult(false, System.currentTimeMillis() - started, ErrorHints.explain(error))
        }
    }

    private fun openAiRequest(config: GlmConfig): Request {
        val payload = JSONObject()
            .put("model", config.model)
            .put("stream", false)
            .put("max_tokens", 16)
            .put("temperature", 0.toDouble())
            .put(
                "messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", "ping，只回 ok"))
            )
        return Request.Builder()
            .url("${config.baseUrl.trimEnd('/')}/chat/completions")
            .header("Authorization", "Bearer ${config.apiKey}")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
    }

    private fun anthropicRequest(config: GlmConfig): Request {
        val payload = JSONObject()
            .put("model", config.model)
            .put("max_tokens", 16)
            .put(
                "messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", "ping，只回 ok"))
            )
        return Request.Builder()
            .url(ProviderUrls.chatUrl(ApiProtocol.ANTHROPIC, config.baseUrl, config.model))
            .header("x-api-key", config.apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
    }

    private fun geminiRequest(config: GlmConfig): Request {
        val payload = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", "ping，只回 ok"))
                    )
                )
            )
        val base = ProviderUrls.normalize(config.baseUrl)
        val prefix = if (base.contains("/v1beta") || base.contains("/v1")) base else "$base/v1beta"
        return Request.Builder()
            .url("$prefix/models/${config.model}:generateContent")
            .header("x-goog-api-key", config.apiKey)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
    }

    private fun extractText(protocol: ApiProtocol, body: String): String {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return ""
        return when (protocol) {
            ApiProtocol.OPENAI_CHAT -> json.optJSONArray("choices")
                ?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()

            ApiProtocol.ANTHROPIC -> json.optJSONArray("content")
                ?.optJSONObject(0)?.optString("text").orEmpty()

            ApiProtocol.GEMINI -> json.optJSONArray("candidates")
                ?.optJSONObject(0)?.optJSONObject("content")
                ?.optJSONArray("parts")?.optJSONObject(0)?.optString("text").orEmpty()
        }
    }

    private fun snippet(body: String): String {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return "（空响应体）"
        return trimmed.take(400)
    }
}