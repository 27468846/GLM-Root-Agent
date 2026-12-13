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
import com.example.glmrootagent.core.net.NetTrace
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * OpenAI 兼容协议（GLM / DeepSeek / 中转站 / llama.cpp server 都走这里）。
 *
 * 两条路径：
 * - stream = false：一次 POST 拿完整 JSON，最稳，默认走这条；
 * - stream = true：SSE 打字机效果。中转接口常有「收到 stream 就断连」的毛病，
 *   所以这里还会看 Content-Type：服务端如果其实返回了 application/json，就直接按完整回复解析，
 *   不会干等 event-stream 直到超时。
 */
class OpenAiCompatibleGlmClient(
    private val config: GlmConfig
) : GlmClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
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
        val request = buildRequest(messages, tools, stream = false)
            .newBuilder()
            .header("Accept", "application/json")
            .build()
        val call = client.newCall(request)

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                NetTrace.record("非流式请求失败：${e.javaClass.simpleName} ${e.message.orEmpty()}")
                trySend(GlmStreamResult.Error(e.message ?: e.javaClass.simpleName))
                close()
            }

            override fun onResponse(call: Call, response: okhttp3.Response) {
                try {
                    val body = response.body?.string().orEmpty()
                    NetTrace.record(
                        "非流式响应 HTTP ${response.code} · ${response.header("Content-Type").orEmpty()} · ${body.length} 字节" +
                            if (response.isSuccessful) "" else " · ${NetTrace.snippet(body)}"
                    )
                    if (!response.isSuccessful) {
                        trySend(GlmStreamResult.Error(describeError(response.code, body)))
                        return
                    }
                    val emitted = parseFullBody(body) { trySend(it) }
                    if (!emitted) {
                        trySend(
                            GlmStreamResult.Error(
                                "服务端返回了 200，但没有可识别的内容：\n" + body.take(600)
                            )
                        )
                    } else {
                        trySend(GlmStreamResult.Done("stop"))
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
        val request = buildRequest(messages, tools, stream = true)
            .newBuilder()
            .header("Accept", "text/event-stream")
            .build()
        val call = client.newCall(request)

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                NetTrace.record("流式请求失败：${e.javaClass.simpleName} ${e.message.orEmpty()}")
                trySend(GlmStreamResult.Error(e.message ?: e.javaClass.simpleName))
                close()
            }

            override fun onResponse(call: Call, response: okhttp3.Response) {
                val ct = response.header("Content-Type").orEmpty()
                NetTrace.record("流式响应 HTTP ${response.code} · $ct")
                var doneSent = false
                try {
                    if (!response.isSuccessful) {
                        val errBody = response.body?.string().orEmpty()
                        trySend(GlmStreamResult.Error(describeError(response.code, errBody)))
                        doneSent = true
                        return
                    }
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    // 服务端没按 SSE 返回（有的中转直接忽略 stream），整段读完当一次回复
                    if (contentType.contains("application/json")) {
                        val body = response.body?.string().orEmpty()
                        val emitted = parseFullBody(body) { trySend(it) }
                        if (!emitted) {
                            trySend(
                                GlmStreamResult.Error(
                                    "服务端返回了 JSON，但没有可识别的内容：\n" + body.take(600)
                                )
                            )
                        } else {
                            trySend(GlmStreamResult.Done("json"))
                        }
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
                                } else if (data.isNotEmpty()) {
                                    handleChunk(data) { trySend(it) }
                                }
                            } else if (line.startsWith("{") && line.endsWith("}")) {
                                // 少数服务端不带 data: 前缀，直接吐 JSON 行
                                handleChunk(line) { trySend(it) }
                            }
                            line = reader.readLine()
                        }
                    }
                    if (!doneSent) {
                        trySend(GlmStreamResult.Done("eof"))
                        doneSent = true
                    }
                } catch (e: Throwable) {
                    if (!doneSent) {
                        trySend(GlmStreamResult.Error("连接中断：${e.message ?: e.javaClass.simpleName}"))
                    }
                } finally {
                    response.close()
                    close()
                }
            }
        })

        awaitClose { call.cancel() }
    }

    // ---------------- 组装 ----------------

    private fun buildRequest(
        messages: List<ChatMessage>,
        tools: List<AgentToolDefinition>,
        stream: Boolean
    ): Request {
        val payload = JSONObject().apply {
            put("model", config.model)
            put("stream", stream)
            put("temperature", config.temperature.toDouble())
            if (config.maxTokens > 0) put("max_tokens", config.maxTokens)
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
        return Request.Builder()
            .url("${config.baseUrl.trimEnd('/')}/chat/completions")
            .addHeader("Authorization", "Bearer ${config.apiKey}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
    }

    private fun describeError(code: Int, body: String): String {
        val detail = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
                ?: JSONObject(body).optString("message")
        }.getOrNull()
        return if (!detail.isNullOrBlank()) "HTTP $code: $detail"
        else "HTTP $code: ${body.take(300)}"
    }

    /** 把「完整回复」解析成若干事件；返回是否解析出了内容或工具调用。 */
    private fun parseFullBody(body: String, emit: (GlmStreamResult) -> Unit): Boolean {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return false
        val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: return false
        val message = choice.optJSONObject("message")
        var emitted = false
        message?.optString("content")?.takeIf { it.isNotEmpty() }?.let {
            emit(GlmStreamResult.TextDelta(it))
            emitted = true
        }
        message?.optJSONArray("tool_calls")?.let { calls ->
            for (i in 0 until calls.length()) {
                val item = calls.optJSONObject(i) ?: continue
                val function = item.optJSONObject("function") ?: continue
                emit(
                    GlmStreamResult.ToolCallReady(
                        ToolCall(
                            id = item.optString("id", "call_$i"),
                            name = function.optString("name"),
                            arguments = function.optString("arguments", "{}")
                        )
                    )
                )
                emitted = true
            }
        }
        return emitted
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