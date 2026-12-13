package com.example.glmrootagent.core.net

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 最近 30 条网络事件，内存 + 落盘各一份。
 * 真机上连不通的时候，用户只要点「复制网络诊断」，就能把状态码、Content-Type、耗时带回来，
 * 不用靠猜。这里绝不记录 API Key 和请求正文。
 */
object NetTrace {

    private const val MAX = 30
    private val events = ArrayDeque<String>(MAX)
    private var logFile: File? = null

    fun attach(context: Context) {
        if (logFile == null) {
            logFile = File(context.filesDir, "logs").apply { mkdirs() }.resolve("net.log")
        }
    }

    /** 响应体只留一小段，够看错误原因就行，避免把整段正文写进日志。 */
    fun snippet(body: String, max: Int = 240): String =
        body.replace(Regex("\\s+"), " ").trim().take(max)

    fun record(event: String) {
        val stamp = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val line = "$stamp  $event"
        synchronized(events) {
            events.addLast(line)
            while (events.size > MAX) events.removeFirst()
        }
        runCatching {
            val file = logFile ?: return@runCatching
            if (file.length() > 64 * 1024) file.writeText("")
            file.appendText(line + "\n")
        }
    }

    fun dump(): String = synchronized(events) {
        if (events.isEmpty()) "（还没有网络事件）" else events.joinToString("\n")
    }

    fun clear() = synchronized(events) { events.clear() }
}