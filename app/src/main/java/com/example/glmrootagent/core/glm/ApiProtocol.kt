package com.example.glmrootagent.core.glm

/**
 * 模型接入协议。对应 Eta 的 ApiProtocol，只保留手机端真正用得上的三种：
 * OpenAI 兼容（覆盖绝大多数中转与国产模型）、Anthropic Messages、Gemini 原生。
 */
enum class ApiProtocol(val key: String, val label: String, val hint: String) {
    OPENAI_CHAT(
        "openai",
        "OpenAI 兼容",
        "POST /chat/completions，绝大多数服务商用这个"
    ),
    ANTHROPIC(
        "anthropic",
        "Anthropic",
        "POST /v1/messages，Claude 官方与兼容端点"
    ),
    GEMINI(
        "gemini",
        "Gemini 原生",
        "POST /v1beta/models/{model}:streamGenerateContent"
    );

    companion object {
        fun fromKey(key: String?): ApiProtocol =
            entries.firstOrNull { it.key == key } ?: OPENAI_CHAT

        fun detect(baseUrl: String): ApiProtocol {
            val url = baseUrl.lowercase()
            return when {
                url.contains("anthropic") -> ANTHROPIC
                url.contains("generativelanguage.googleapis.com") && !url.contains("openai") -> GEMINI
                else -> OPENAI_CHAT
            }
        }
    }
}

object ProviderUrls {

    fun normalize(baseUrl: String): String = baseUrl.trim().trimEnd('/')

    fun chatUrl(protocol: ApiProtocol, baseUrl: String, model: String): String {
        val base = normalize(baseUrl)
        return when (protocol) {
            ApiProtocol.OPENAI_CHAT -> "$base/chat/completions"
            ApiProtocol.ANTHROPIC ->
                if (base.endsWith("/v1")) "$base/messages" else "$base/v1/messages"
            ApiProtocol.GEMINI -> {
                val prefix = if (base.contains("/v1beta") || base.contains("/v1")) base else "$base/v1beta"
                "$prefix/models/$model:streamGenerateContent?alt=sse"
            }
        }
    }

    fun modelsUrl(protocol: ApiProtocol, baseUrl: String): String {
        val base = normalize(baseUrl)
        return when (protocol) {
            ApiProtocol.OPENAI_CHAT -> "$base/models"
            ApiProtocol.ANTHROPIC ->
                if (base.endsWith("/v1")) "$base/models" else "$base/v1/models"
            ApiProtocol.GEMINI -> {
                val prefix = if (base.contains("/v1beta") || base.contains("/v1")) base else "$base/v1beta"
                "$prefix/models"
            }
        }
    }
}