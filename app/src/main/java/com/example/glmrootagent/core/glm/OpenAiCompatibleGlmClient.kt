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

class OpenAiCompatibleGlmClient(
    private val config: GlmConfig
) : GlmClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    override fun chat(
        messages: List<ChatMessage>,
        tools: List<AgentToolDefinition>
    ): Flow<GlmStreamResult> = callbackFlow {
        val payload = JSONObject().apply {
            put("model", config.model)
            put("stream", true)
            put("temperature", config.temperature.toDouble())
            put("max_tokens", config.maxTokens)
            put("messages", JSONArray().apply {
                messages.forEach { message ->
                    put(buildMessage(message))
                }
            })
            if (tools.isNotEmpty()) {
                put("tools", JSONArray().apply {
                    tools.forEach { tool ->
                        put(JSONObject().apply {
                            put("type", "function")
                            put("function", JSONObject().apply {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", JSONObject(tool.parametersJsonSchema))
                            })
                        })
                    }
                })
            }
        }

        val request = Request.Builder()
            .url("${config.baseUrl.trimEnd('/')}/chat/completions")
            .addHeader("Authorization", "Bearer ${config.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val call = client.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                trySend(GlmStreamResult.Error(e.message ?: "Network error"))
                close()
            }

            override fun onResponse(call: Call, response: okhttp3.Response) {
                var doneSent = false
                try {
                    if (!response.isSuccessful) {
                        val errBody = response.body?.string().orEmpty()
                        val detail = runCatching {
                            JSONObject(errBody).optJSONObject("error")?.optString("message")
                        }.getOrNull()
                        val msg = if (!detail.isNullOrBlank()) "HTTP ${response.code}: $detail"
                        else "HTTP ${response.code}"
                        trySend(GlmStreamResult.Error(msg))
                        doneSent = true
                        return
                    }
                    response.body?.byteStream()?.bufferedReader()?.use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            if (line.startsWith("data:")) {
                                val data = line.removePrefix("data:").trim()
                                if (data == "[DONE]") {
                                    if (!doneSent) {
                                        trySend(GlmStreamResult.Done("stop"))
                                        doneSent = true
                                    }
                                } else {
                                    handleChunk(data) { trySend(it) }
                                }
                            }
                            line = reader.readLine()
                        }
                    }
                    // 服务端没发 [DONE] 就断开连接时，也视为正常结束
                    if (!doneSent) {
                        trySend(GlmStreamResult.Done("eof"))
                        doneSent = true
                    }
                } catch (e: Throwable) {
                    // 断网、socket 被掐、响应被截断：把已收到的内容保留，报中断
                    if (!doneSent) {
                        trySend(
                            GlmStreamResult.Error(
                                "连接中断：${e.message ?: e.javaClass.simpleName}"
                            )
                        )
                    }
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
            val choices = json.optJSONArray("choices") ?: return@runCatching
            val choice = choices.optJSONObject(0) ?: return@runCatching
            val delta = choice.optJSONObject("delta")
            delta?.optString("content")?.takeIf { it.isNotEmpty() }?.let {
                emit(GlmStreamResult.TextDelta(it))
            }
            delta?.optJSONArray("tool_calls")?.let { calls ->
                for (i in 0 until calls.length()) {
                    val item = calls.getJSONObject(i)
                    val function = item.getJSONObject("function")
                    emit(
                        GlmStreamResult.ToolCallReady(
                            ToolCall(
                                id = item.optString("id", "call_$i"),
                                name = function.getString("name"),
                                arguments = function.optString("arguments", "{}")
                            )
                        )
                    )
                }
            }
        }
    }

    private fun buildMessage(message: ChatMessage): JSONObject {
        val obj = JSONObject().apply { put("role", message.role) }
        val images = message.attachments.filter { it.isImage && it.bytes != null }
        if (images.isEmpty()) {
            obj.put("content", message.content)
            return obj
        }
        // 多模态：文本 + 图片 data URL（OpenAI 兼容 image_url 块）
        val parts = JSONArray()
        if (message.content.isNotBlank()) {
            parts.put(JSONObject().apply {
                put("type", "text")
                put("text", message.content)
            })
        }
        images.forEach { att ->
            val base64 = Base64.encodeToString(att.bytes, Base64.NO_WRAP)
            val dataUrl = "data:${att.mime};base64,$base64"
            parts.put(JSONObject().apply {
                put("type", "image_url")
                put("image_url", JSONObject().put("url", dataUrl))
            })
        }
        obj.put("content", parts)
        return obj
    }
}
