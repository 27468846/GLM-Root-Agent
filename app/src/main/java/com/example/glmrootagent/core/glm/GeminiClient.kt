package com.example.glmrootagent.core.glm

import android.util.Base64
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Gemini 原生 generateContent 协议（streamGenerateContent + alt=sse）。 */
class GeminiClient(private val config: GlmConfig) : GlmClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    override fun chat(
        messages: List<ChatMessage>,
        tools: List<AgentToolDefinition>
    ): Flow<GlmStreamResult> = callbackFlow {
        val system = messages.filter { it.role == "system" }
            .joinToString("\n\n") { it.content }
            .trim()

        val payload = JSONObject().apply {
            if (system.isNotBlank()) {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            }
            put("contents", buildContents(messages))
            put(
                "generationConfig",
                JSONObject()
                    .put("maxOutputTokens", config.maxTokens)
                    .put("temperature", config.temperature.toDouble())
            )
        }

        val request = Request.Builder()
            .url(ProviderUrls.chatUrl(ApiProtocol.GEMINI, config.baseUrl, config.model))
            .addHeader("x-goog-api-key", config.apiKey.trim().removePrefix("Bearer ").trim())
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val call = client.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                trySend(GlmStreamResult.Error(e.message ?: "网络错误"))
                close()
            }

            override fun onResponse(call: Call, response: okhttp3.Response) {
                var done = false
                try {
                    if (!response.isSuccessful) {
                        val body = response.body?.string().orEmpty()
                        val detail = runCatching {
                            JSONObject(body).optJSONObject("error")?.optString("message")
                        }.getOrNull()
                        trySend(
                            GlmStreamResult.Error(
                                if (detail.isNullOrBlank()) "HTTP ${response.code}" else "HTTP ${response.code}：$detail"
                            )
                        )
                        done = true
                        return
                    }
                    response.body?.byteStream()?.bufferedReader()?.use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            if (line.startsWith("data:")) {
                                val data = line.removePrefix("data:").trim()
                                if (data.isNotEmpty() && data != "[DONE]") {
                                    handleChunk(data) { trySend(it) }
                                }
                            }
                            line = reader.readLine()
                        }
                    }
                    if (!done) {
                        trySend(GlmStreamResult.Done("eof"))
                        done = true
                    }
                } catch (e: Throwable) {
                    if (!done) trySend(GlmStreamResult.Error("连接中断：${e.message ?: e.javaClass.simpleName}"))
                } finally {
                    response.close()
                    close()
                }
            }
        })

        awaitClose { call.cancel() }
    }

    private fun handleChunk(data: String, emit: (GlmStreamResult) -> Unit) {
        runCatching {
            val json = JSONObject(data)
            json.optJSONObject("promptFeedback")?.let { feedback ->
                val reason = feedback.optString("blockReason")
                if (reason.isNotBlank()) {
                    emit(GlmStreamResult.Error("请求被 Gemini 拦截：$reason"))
                }
            }
            val candidates = json.optJSONArray("candidates") ?: return@runCatching
            val candidate = candidates.optJSONObject(0) ?: return@runCatching
            val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val text = parts.optJSONObject(i)?.optString("text").orEmpty()
                    if (text.isNotEmpty()) emit(GlmStreamResult.TextDelta(text))
                }
            }
            val finish = candidate.optString("finishReason")
            if (finish.isNotBlank() && finish != "FINISH_REASON_UNSPECIFIED") {
                emit(GlmStreamResult.Done(finish))
            }
        }
    }

    private fun buildContents(messages: List<ChatMessage>): JSONArray {
        data class Turn(val role: String, val parts: MutableList<JSONObject>)

        val turns = mutableListOf<Turn>()
        messages.filter { it.role != "system" }.forEach { message ->
            val role = if (message.role == "assistant") "model" else "user"
            val parts = mutableListOf<JSONObject>()
            if (message.content.isNotBlank()) parts.add(JSONObject().put("text", message.content))
            message.attachments.filter { it.isImage && it.bytes != null }.forEach { att ->
                parts.add(
                    JSONObject().put(
                        "inlineData",
                        JSONObject()
                            .put("mimeType", att.mime)
                            .put("data", Base64.encodeToString(att.bytes, Base64.NO_WRAP))
                    )
                )
            }
            if (parts.isEmpty()) return@forEach
            val last = turns.lastOrNull()
            if (last != null && last.role == role) last.parts.addAll(parts)
            else turns.add(Turn(role, parts))
        }

        return JSONArray().apply {
            turns.forEach { turn ->
                put(
                    JSONObject()
                        .put("role", turn.role)
                        .put("parts", JSONArray().apply { turn.parts.forEach { put(it) } })
                )
            }
        }
    }
}