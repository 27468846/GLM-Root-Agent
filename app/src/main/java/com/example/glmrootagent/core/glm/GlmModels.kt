package com.example.glmrootagent.core.glm

data class GlmConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val systemPrompt: String,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 8192,
    /** true 走 SSE 流式；false 一次拿完整回复。中转接口经常不支持流式，所以默认关。 */
    val stream: Boolean = false
)

/** 一条待发送的消息附件。uri 由 SAF 选择器返回；type 用于判断图片还是文件。 */
data class MessageAttachment(
    val uri: String,
    val displayName: String,
    val mime: String,
    val bytes: ByteArray? = null,
    val sizeBytes: Long = 0L,
    /** 图片会复制一份到 App 私有目录，用于聊天里的缩略图预览。 */
    val localPath: String? = null
) {
    val isImage: Boolean get() = mime.startsWith("image/")
}

data class ChatMessage(
    val role: String,
    val content: String,
    val attachments: List<MessageAttachment> = emptyList(),
    val toolCalls: List<ToolCall>? = null
)

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String
)

sealed class GlmStreamResult {
    data class TextDelta(val text: String) : GlmStreamResult()
    data class ToolCallReady(val call: ToolCall) : GlmStreamResult()
    data class Done(val finishReason: String?) : GlmStreamResult()
    data class Error(val message: String) : GlmStreamResult()
}
