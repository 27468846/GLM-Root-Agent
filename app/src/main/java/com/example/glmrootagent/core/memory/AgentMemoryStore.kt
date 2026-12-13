package com.example.glmrootagent.core.memory

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 长期记忆，对应 Eta 的 MEMORY.md 方案：
 * 一个纯文本文件，App 每次请求都把它拼进系统提示词，
 * 模型也能通过 memory_* 工具自己维护。
 */
class AgentMemoryStore(context: Context) {

    private val dir = File(context.filesDir, "memory").apply { mkdirs() }
    private val file = File(dir, "MEMORY.md")

    fun read(): String = runCatching { file.readText() }.getOrDefault("").trim()

    fun write(content: String) {
        dir.mkdirs()
        file.writeText(content.trim().take(MAX_CHARS) + "\n")
    }

    fun append(content: String) {
        dir.mkdirs()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val line = "- [$stamp] ${content.trim()}"
        val current = read()
        val merged = if (current.isBlank()) line else "$current\n$line"
        file.writeText(merged.take(MAX_CHARS) + "\n")
    }

    fun promptBlock(): String {
        val text = read()
        if (text.isBlank()) return ""
        return "【长期记忆】以下是用户长期交代过、需要一直记住的事：\n${text.take(3000)}"
    }

    companion object {
        private const val MAX_CHARS = 20_000
    }
}