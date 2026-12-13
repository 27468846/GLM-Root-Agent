package com.example.glmrootagent.core.agent

import com.example.glmrootagent.core.glm.ChatMessage

/**
 * 粗略的上下文预算。没有 tokenizer 可用，按中英混排约 1.7 字符/token 估算，
 * 只用来触发压缩和给用户一个体感数字，不参与计费。
 */
object ContextWindow {

    const val DEFAULT_BUDGET = 24_000

    fun estimateText(text: String): Int = (text.length / 1.7).toInt() + 4

    fun estimate(messages: List<ChatMessage>): Int =
        messages.sumOf { estimateText(it.content) + 8 }

    fun shouldCompact(tokens: Int, budget: Int = DEFAULT_BUDGET): Boolean = tokens > budget

    /** 压缩提示词：保留任务目标、已确认事实、未完成事项、用户偏好。 */
    fun summaryInstruction(existingSummary: String?): String = buildString {
        append("把下面的对话压缩成一份继续工作所需的最小上下文。")
        append("必须保留：用户目标与约束、已经查证的事实（路径、包名、命令输出结论）、")
        append("已做过的失败尝试、尚未完成的步骤、用户的表达偏好。")
        append("删掉寒暄、重复解释和冗长的原始输出。用紧凑条目，不超过 800 字。")
        if (!existingSummary.isNullOrBlank()) {
            append("\n\n已经有一份旧摘要，请把新内容合并进去，不要丢旧结论：\n")
            append(existingSummary.take(4000))
        }
    }
}
