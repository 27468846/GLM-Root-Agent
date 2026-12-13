package com.example.glmrootagent.core.glm

import android.util.Base64
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Anthropic Messages API（Claude 官方与兼容端点），流式/非流式都支持。 */
class AnthropicClient(private val config: GlmConfig) : GlmClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        // 只用 HTTP/1.1：部分中转与移动网络代理对 HTTP/2 处理有 bug，会直接 RST 连接。
        .protocols(listOf(Protocol.HTTP_1_1))
        .build()

    override fun chat(
        messages: List<ChatMessage>,
        tools: List<AgentToolDefinition>
    ): Flow<GlmStreamResult> =
        if (config.stream) chatStream(messages, tools) else chatOnce(messages, tools)

    // ---------------- 非流式 ----------------

    private fun chatOnce(
        messages: List<ChatMessage>,
        tools: List<AgentToolDefinition>
    ): Flow<GlmStreamResult> = callbackFlow {
        val call = client.newCall(buildRequest(buildPayload(messages, stream = false)))
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                trySend(GlmStreamResult.Error(e.message ?: e.javaClass.simpleName))
                close()
            }

            override fun onResponse(call: Call, response: okhttp3.Response) {
                try {
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        trySend(GlmStreamResult.Error(describeError(response.code, body)))
                        return
                    }
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    val text = buildString {
                        val blocks = json?.optJSONArray("content")
                        if (blocks != null) {
                            for (i in 0 until blocks.length()) {
                                val block = blocks.optJSONObject(i) ?: continue
                                if (block.optString("type") == "text") append(block.optString("text"))
                            }
                        }
                    }
                    if (text.isBlank()) {
                        trySend(GlmStreamResult.Error("Anthropic 返回了空回复：\n${body.take(500)}"))
                    } else {
                        trySend(GlmStreamResult.TextDelta(text))
                        trySend(GlmStreamResult.Done(json?.optString("stop_reason").orEmpty().ifBlank { "stop" }))
                    }
                } catch (e: Throwable) {
                    trySend(GlmStreamResult.Error("读取响应失败：${e.message ?: e.javaClass.simpleName}"))
                } finally {
                    response.close()
                    close()
                }
            }
        })
        awaitClose { call.cancel() }
    }

    // ---------------- 流式 ----------------

    private fun chatStream(
        messages: List<ChatMessage>,
        tools: List<AgentToolDefinition>
    ): Flow<GlmStreamResult> = callbackFlow {
        val call = client.newCall(buildRequest(buildPayload(messages, stream = true)))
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
                        trySend(GlmStreamResult.Error(describeError(response.code, body)))
                        done = true
                        return
                    }
                    response.body?.byteStream()?.bufferedReader()?.use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            if (line.startsWith("data:")) {
                                val data = line.removePrefix("data:").trim()
                                if (data.isNotEmpty() && data != "[DONE]") {
                                    when (val parsed = parseEvent(data)) {
                                        is GlmStreamResult.TextDelta -> trySend(parsed)
                                        is GlmStreamResult.Error -> {
                                            trySend(parsed); done = true
                                        }
                                        is GlmStreamResult.Done -> {
                                            trySend(parsed); done = true
                                        }
                                        else -> Unit
                                    }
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

    // ---------------- 组装 ----------------

    private fun buildPayload(messages: List<ChatMessage>, stream: Boolean): JSONObject {
        val system = messages.filter { it.role == "system" }
            .joinToString("\n\n") { it.content }
            .trim()
        return JSONObject().apply {
            put("model", config.model)
            put("max_tokens", if (config.maxTokens > 0) config.maxTokens else 8192)
            put("temperature", config.temperature.toDouble())
            put("stream", stream)
            if (system.isNotBlank()) put("system", system)
            put("messages", buildTurns(messages))
        }
    }

    private fun buildRequest(payload: JSONObject): Request =
        Request.Builder()
            .url(ProviderUrls.chatUrl(ApiProtocol.ANTHROPIC, config.baseUrl, config.model))
            .addHeader("x-api-key", config.apiKey.trim().removePrefix("Bearer ").trim())
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

    private fun describeError(code: Int, body: String): String {
        val detail = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()
        return if (detail.isNullOrBlank()) "HTTP $code：${body.take(300)}" else "HTTP $code：$detail"
    }

    private fun parseEvent(data: String): GlmStreamResult? = runCatching {
        val json = JSONObject(data)
        when (json.optString("type")) {
            "content_block_delta" -> {
                val text = json.optJSONObject("delta")?.optString("text").orEmpty()
                if (text.isNotEmpty()) GlmStreamResult.TextDelta(text) else null
            }
            "message_stop" -> GlmStreamResult.Done("stop")
            "error" -> GlmStreamResult.Error(
                json.optJSONObject("error")?.optString("message").orEmpty().ifBlank { "Anthropic 返回错误" }
            )
            else -> null
        }
    }.getOrNull()

    /** 合并连续同角色消息，图片转 base64 块。 */
    private fun buildTurns(messages: List<ChatMessage>): JSONArray {
        data class Turn(val role: String, val blocks: MutableList<JSONObject>)

        val turns = mutableListOf<Turn>()
        messages.filter { it.role != "system" }.forEach { message ->
            val role = if (message.role == "assistant") "assistant" else "user"
            val blocks = mutableListOf<JSONObject>()
            val images = message.attachments.filter { it.isImage && it.bytes != null }
            if (message.content.isNotBlank()) {
                blocks.add(JSONObject().put("type", "text").put("text", message.content))
            }
            images.forEach { att ->
                blocks.add(
                    JSONObject()
                        .put("type", "image")
                        .put(
                            "source",
                            JSONObject()
                                .put("type", "base64")
                                .put("media_type", att.mime)
                                .put("data", Base64.encodeToString(att.bytes, Base64.NO_WRAP))
                        )
                )
            }
            if (blocks.isEmpty()) return@forEach
            val last = turns.lastOrNull()
            if (last != null && last.role == role) last.blocks.addAll(blocks)
            else turns.add(Turn(role, blocks))
        }

        return JSONArray().apply {
            turns.forEach { turn ->
                put(
                    JSONObject()
                        .put("role", turn.role)
                        .put("content", JSONArray().apply { turn.blocks.forEach { put(it) } })
                )
            }
        }
    }
}