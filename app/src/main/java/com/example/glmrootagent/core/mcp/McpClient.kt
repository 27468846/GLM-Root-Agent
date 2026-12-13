package com.example.glmrootagent.core.mcp

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * MCP 客户端（HTTP 传输，JSON-RPC 2.0）。
 *
 * 只做三件事：initialize 握手、tools/list 拿目录、tools/call 执行。
 * 响应可能是 application/json，也可能是 text/event-stream（SSE），两种都解析。
 * 服务器回 Mcp-Session-Id 时后续请求带上，否则不带。
 */
class McpClient(private val config: McpServerConfig) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private var sessionId: String? = null
    private val ids = AtomicInteger(1)

    class RpcException(message: String) : Exception(message)

    suspend fun initialize(): String = withContext(Dispatchers.IO) {
        val result = call(
            "initialize",
            JSONObject().apply {
                put("protocolVersion", "2025-06-18")
                put("capabilities", JSONObject())
                put("clientInfo", JSONObject().apply {
                    put("name", "GLM Root Agent")
                    put("version", "0.5.0")
                })
            }
        )
        // 握手完成的通知，服务器不返回内容
        notify("notifications/initialized", JSONObject())
        result.optJSONObject("serverInfo")?.optString("name").orEmpty()
            .ifBlank { config.name }
    }

    suspend fun listTools(): List<McpTool> = withContext(Dispatchers.IO) {
        val result = call("tools/list", JSONObject())
        val tools = result.optJSONArray("tools") ?: JSONArray()
        (0 until tools.length()).mapNotNull { index ->
            val tool = tools.optJSONObject(index) ?: return@mapNotNull null
            val name = tool.optString("name")
            if (name.isBlank()) return@mapNotNull null
            McpTool(
                serverId = config.id,
                serverName = config.name,
                name = name,
                description = tool.optString("description").lineSequence().firstOrNull().orEmpty().take(160),
                inputSchema = tool.optJSONObject("inputSchema") ?: JSONObject()
            )
        }
    }

    /** 返回 (ok, 文本结果)。 */
    suspend fun callTool(tool: String, args: JSONObject): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val result = call(
            "tools/call",
            JSONObject().apply {
                put("name", tool)
                put("arguments", args)
            }
        )
        val isError = result.optBoolean("isError", false)
        val content = result.optJSONArray("content")
        val text = buildString {
            if (content != null) {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i) ?: continue
                    when (part.optString("type")) {
                        "text" -> append(part.optString("text")).append('\n')
                        "image" -> append("[图片 ").append(part.optString("mimeType", "image")).append("]").append('\n')
                        "resource" -> append("[资源 ").append(part.optString("uri")).append("]").append('\n')
                        else -> {
                            val raw = part.toString()
                            if (raw.isNotBlank()) append(raw).append('\n')
                        }
                    }
                }
            }
            if (isEmpty()) append(result.optString("structuredContent", result.toString()))
        }.trim()
        isError to text
    }

    // ---------------- JSON-RPC ----------------

    private fun call(method: String, params: JSONObject): JSONObject {
        val id = ids.getAndIncrement()
        val body = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }
        val payload = post(body.toString())
        val json = parsePayload(payload, id)
        json.optJSONObject("error")?.let { error ->
            throw RpcException(error.optString("message").ifBlank { "MCP 返回错误" })
        }
        return json.optJSONObject("result") ?: JSONObject()
    }

    private fun notify(method: String, params: JSONObject) {
        runCatching {
            val body = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("method", method)
                put("params", params)
            }
            post(body.toString())
        }
    }

    private fun post(payload: String): String {
        val builder = Request.Builder()
            .url(config.url)
            .header("Accept", "application/json, text/event-stream")
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON))
        sessionId?.let { builder.header("Mcp-Session-Id", it) }
        if (config.token.isNotBlank()) {
            builder.header("Authorization", "Bearer ${config.token}")
        }
        http.newCall(builder.build()).execute().use { response ->
            response.header("Mcp-Session-Id")?.let { sessionId = it }
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw RpcException("HTTP ${response.code}：${text.take(200)}")
            }
            return text
        }
    }

    /** JSON 直接解析；SSE 取最后一条 data 里的对象；批量数组取带 id 的那条。 */
    private fun parsePayload(payload: String, id: Int): JSONObject {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) throw RpcException("MCP 返回空响应")
        if (trimmed.startsWith("{")) {
            val json = runCatching { JSONObject(trimmed) }.getOrElse { throw RpcException("响应不是 JSON") }
            if (json.has("result") || json.has("error")) return json
            // 有些服务器会先发 notification，再发真正的响应
            return pickById(json, id)
        }
        if (trimmed.startsWith("[")) {
            val array = runCatching { JSONArray(trimmed) }.getOrNull() ?: throw RpcException("响应不是 JSON 数组")
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                if (item.optInt("id", -1) == id) return item
            }
            throw RpcException("SSE 响应里没有 id=$id 的结果")
        }
        var last: JSONObject? = null
        trimmed.lineSequence().forEach { line ->
            if (line.startsWith("data:")) {
                val data = line.removePrefix("data:").trim()
                if (data.startsWith("{")) {
                    runCatching { JSONObject(data) }.getOrNull()?.let { json ->
                        if (json.optInt("id", -1) == id || json.has("result") || json.has("error")) last = json
                    }
                }
            }
        }
        return last ?: throw RpcException("SSE 里没有可解析的结果")
    }

    private fun pickById(json: JSONObject, id: Int): JSONObject {
        if (json.optInt("id", -1) == id) return json
        throw RpcException("响应 id 不匹配")
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}