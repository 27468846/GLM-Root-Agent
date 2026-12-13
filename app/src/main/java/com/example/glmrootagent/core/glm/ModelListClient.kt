package com.example.glmrootagent.core.glm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 通过 OpenAI 兼容的 GET /models 接口拉取账号可用模型列表。
 * 兼容三种常见返回：
 * 1. {"data":[{"id":"glm-5.3-flash"...}]}
 * 2. {"models":[{"name":"..."}]}
 * 3. 根节点直接是数组 ["a","b"]
 */
class ModelListClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    suspend fun fetchModels(
        baseUrl: String,
        apiKey: String,
        protocol: ApiProtocol = ApiProtocol.OPENAI_CHAT
    ): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = ProviderUrls.modelsUrl(protocol, buildModelsUrl(baseUrl, protocol))
                val key = apiKey.trim().removePrefix("Bearer ").trim()
                val builder = Request.Builder()
                    .url(url)
                    .addHeader("Accept", "application/json")
                    .get()
                when (protocol) {
                    ApiProtocol.ANTHROPIC -> {
                        builder.addHeader("x-api-key", key)
                        builder.addHeader("anthropic-version", "2023-06-01")
                    }
                    ApiProtocol.GEMINI -> builder.addHeader("x-goog-api-key", key)
                    ApiProtocol.OPENAI_CHAT -> builder.addHeader("Authorization", "Bearer $key")
                }
                val request = builder.build()

                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IllegalStateException(errorMessage(response.code, body))
                    }
                    parseModels(body)
                }
            }
        }

    /** 兼容用户把完整端点粘进来的情况：去掉 /chat/completions 或 /messages 后缀。 */
    private fun buildModelsUrl(baseUrl: String, protocol: ApiProtocol): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        require(trimmed.startsWith("http")) { "接口地址需要以 http:// 或 https:// 开头" }
        return when (protocol) {
            ApiProtocol.OPENAI_CHAT -> trimmed.removeSuffix("/chat/completions")
            ApiProtocol.ANTHROPIC -> trimmed.removeSuffix("/messages")
            ApiProtocol.GEMINI -> trimmed
        }
    }

    private fun errorMessage(code: Int, body: String): String {
        val detail = runCatching {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message")
                ?: json.optString("message")
        }.getOrNull()
        return if (detail.isNullOrBlank()) "HTTP $code" else "HTTP $code：$detail"
    }

    private fun parseModels(body: String): List<String> {
        val text = body.trim()
        if (text.isEmpty()) throw IllegalStateException("接口返回为空")

        val ids = mutableListOf<String>()

        if (textStartsWithArray(text)) {
            val arr = JSONArray(text)
            collectFromArray(arr, ids)
        } else {
            val root = JSONObject(text)
            val data = root.optJSONArray("data")
                ?: root.optJSONArray("models")
                ?: root.optJSONArray("items")
            if (data != null) {
                collectFromArray(data, ids)
            } else {
                root.optString("id").takeIf { it.isNotBlank() }?.let { ids.add(it) }
            }
        }

        val cleaned = ids
            .map { it.trim().removePrefix("models/") }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()

        if (cleaned.isEmpty()) throw IllegalStateException("接口可访问，但没有解析到模型 ID")
        return cleaned
    }

    private fun collectFromArray(arr: JSONArray, out: MutableList<String>) {
        for (i in 0 until arr.length()) {
            val item = arr.opt(i)
            when (item) {
                is String -> out.add(item)
                is JSONObject -> {
                    val id = item.optString("id").ifBlank {
                        item.optString("name").ifBlank {
                            item.optJSONArray("supportedGenerationMethods")?.let { item.optString("name") } ?: ""
                        }
                    }
                    if (id.isNotBlank()) out.add(id)
                }
            }
        }
    }

    private fun textStartsWithArray(text: String): Boolean = text.firstOrNull() == '['
}
