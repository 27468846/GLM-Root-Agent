package com.example.glmrootagent.core.glm

/** 按协议选客户端。调用方只关心 protocol + 配置，不关心具体实现。 */
object LlmClientFactory {
    fun create(protocol: ApiProtocol, config: GlmConfig): GlmClient = when (protocol) {
        ApiProtocol.OPENAI_CHAT -> OpenAiCompatibleGlmClient(config)
        ApiProtocol.ANTHROPIC -> AnthropicClient(config)
        ApiProtocol.GEMINI -> GeminiClient(config)
    }
}
