package com.example.glmrootagent.core.agent

import com.example.glmrootagent.core.glm.ApiProtocol

/**
 * 内置 OpenAI 兼容厂商预设。
 * key 用于持久化选择；baseUrl 不应带 /chat/completions；
 * defaultModel 仅作占位提示，实际以控制台开通的模型/接入点为准。
 */
data class ProviderPreset(
    val key: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val keyFormatHint: String,
    val protocol: ApiProtocol = ApiProtocol.OPENAI_CHAT
)

object ProviderCatalog {

    val presets: List<ProviderPreset> = listOf(
        ProviderPreset(
            key = "glm",
            label = "智谱 GLM",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4/",
            defaultModel = "glm-5.3-flash",
            keyFormatHint = "格式为「ID.后缀」一整串，中间有英文点"
        ),
        ProviderPreset(
            key = "deepseek",
            label = "DeepSeek",
            baseUrl = "https://api.deepseek.com",
            defaultModel = "deepseek-flash",
            keyFormatHint = "DeepSeek 控制台创建的 Secret Key"
        ),
        ProviderPreset(
            key = "kimi",
            label = "Kimi（月之暗面）",
            baseUrl = "https://api.moonshot.cn/v1",
            defaultModel = "moonshot-v1-8k",
            keyFormatHint = "Moonshot 控制台创建的 API Key"
        ),
        ProviderPreset(
            key = "qwen",
            label = "通义千问（阿里云百炼）",
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            defaultModel = "qwen-plus",
            keyFormatHint = "百炼控制台创建的 API-KEY"
        ),
        ProviderPreset(
            key = "doubao",
            label = "豆包（火山方舟）",
            baseUrl = "https://ark.cn-beijing.volces.com/api/v3",
            defaultModel = "ep-xxxxxx",
            keyFormatHint = "方舟 API Key；模型填接入点 ID（ep- 开头）或开通的模型名"
        ),
        ProviderPreset(
            key = "openai",
            label = "GPT（OpenAI）",
            baseUrl = "https://api.openai.com/v1",
            defaultModel = "gpt-4o-mini",
            keyFormatHint = "OpenAI 控制台 Secret Key"
        ),
        ProviderPreset(
            key = "gemini",
            label = "Gemini（Google）",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai/",
            defaultModel = "gemini-1.5-flash",
            keyFormatHint = "Google AI Studio API Key"
        ),
        ProviderPreset(
            key = "anthropic",
            label = "Claude（Anthropic 原生）",
            baseUrl = "https://api.anthropic.com",
            defaultModel = "claude-sonnet-4-5",
            keyFormatHint = "Anthropic 控制台 API Key，sk-ant- 开头",
            protocol = ApiProtocol.ANTHROPIC
        ),
        ProviderPreset(
            key = "gemini-native",
            label = "Gemini（原生协议）",
            baseUrl = "https://generativelanguage.googleapis.com",
            defaultModel = "gemini-2.5-flash",
            keyFormatHint = "Google AI Studio 的 API Key，AIza 开头",
            protocol = ApiProtocol.GEMINI
        ),
        ProviderPreset(
            key = "nvidia",
            label = "NVIDIA NIM（build.nvidia.com）",
            baseUrl = "https://integrate.api.nvidia.com/v1",
            defaultModel = "meta/llama-3.3-70b-instruct",
            keyFormatHint = "build.nvidia.com 生成的 nvapi- 开头 Key；模型名带斜杠，如 meta/llama-3.3-70b-instruct"
        ),
        ProviderPreset(
            key = "custom",
            label = "自定义（OpenAI 兼容接口）",
            baseUrl = "",
            defaultModel = "",
            keyFormatHint = "自行填写兼容端点、Key 和模型名"
        )
    )

    fun byKey(key: String?): ProviderPreset =
        presets.firstOrNull { it.key == key } ?: presets.first()
}
