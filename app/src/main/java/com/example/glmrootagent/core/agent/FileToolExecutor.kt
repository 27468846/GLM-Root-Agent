package com.example.glmrootagent.core.agent

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 真正动手的那一层：执行模型给出的文件动作。
 * 优先用 App 自己的文件权限（MANAGE_EXTERNAL_STORAGE / 已授权目录），
 * 读不到时回落到 su（手机已 root）。
 * 只实现只读动作，写操作仍不开放。
 */
class FileToolExecutor(private val context: Context) {

    data class ToolResult(
        val ok: Boolean,
        val summary: String,
        val detail: String
    )

    private val blockedPrefixes = listOf("/proc", "/sys", "/dev")

    suspend fun execute(action: FileAction): ToolResult = withContext(Dispatchers.IO) {
        val path = action.path.trim()
        if (blockedPrefixes.any { path.startsWith(it) }) {
            return@withContext ToolResult(false, "该路径受系统保护", "路径 $path 在禁止访问范围内。")
        }
        when (action.action) {
            "list", "ls" -> listDir(path)
            "read", "cat" -> readText(path)
            "stat", "info" -> stat(path)
            "find", "search" -> find(path, action.query)
            else -> ToolResult(false, "不支持的动作", "未知 action: ${action.action}")
        }
    }

    private fun listDir(path: String): ToolResult {
        val dir = File(path)
        if (dir.exists() && dir.isFile) return stat(path)

        val entries = if (dir.exists() && dir.isDirectory) dir.listFiles() else null
        if (entries != null) {
            if (entries.isEmpty()) {
                return ToolResult(
                    true,
                    "目录为空",
                    "目录 $path 存在，但里面没有任何文件或子目录。"
                )
            }
            return formatEntries(path, entries)
        }

        // App 自己没有权限读到，回落到 su
        val su = runSu("ls -al --time-style=long-iso '${quote(path)}' 2>&1")
        if (su.isNullOrBlank()) {
            return ToolResult(false, "无法访问", "路径 $path 不存在，或 su 也读不到它。")
        }
        val denied = su.contains("Permission denied") || su.contains("No such file")
        val meaningful = su.lines().filter { line ->
            line.isNotBlank() &&
                !line.startsWith("total ") &&
                !line.contains("Permission denied") &&
                !line.startsWith("ls:") &&
                !Regex("\\s\\.\\.?$").containsMatchIn(line)
        }
        if (meaningful.isEmpty()) {
            return if (denied) {
                ToolResult(false, "没有权限", "读取 $path 被系统拒绝：\n${su.take(2000)}")
            } else {
                ToolResult(true, "目录为空", "目录 $path 存在，但没有列出任何条目（空目录）。")
            }
        }
        val text = buildString {
            appendLine("目录：$path（经 su 读取）")
            appendLine("共 ${meaningful.size} 条")
            meaningful.take(120).forEach { appendLine(it) }
        }
        return ToolResult(true, "列出 ${meaningful.size} 项", text)
    }

    private fun formatEntries(path: String, entries: Array<File>): ToolResult {
        val sorted = entries.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        val shown = sorted.take(120)
        val text = buildString {
            appendLine("目录：$path")
            appendLine("共 ${sorted.size} 项" + if (sorted.size > shown.size) "，显示前 ${shown.size} 项" else "")
            shown.forEach { entry ->
                val type = if (entry.isDirectory) "目录" else "文件"
                val size = if (entry.isFile) " ${humanSize(entry.length())}" else ""
                val mtime = formatTime(entry.lastModified())
                appendLine("- ${entry.name}  [$type$size]  $mtime")
            }
        }
        return ToolResult(true, "列出 ${sorted.size} 项", text)
    }

    private fun readText(path: String): ToolResult {
        val file = File(path)
        if (!file.exists() || file.isDirectory) {
            val su = runSu("cat '${quote(path)}' | head -c 8000")
            return if (su != null && su.isNotBlank()) {
                ToolResult(true, "读取 ${su.length} 字符", "文件内容（前 8000 字符）：\n$su")
            } else {
                ToolResult(false, "读取失败", "$path 不存在、是目录或不可读")
            }
        }
        if (file.length() > 8L * 1024 * 1024) {
            return ToolResult(false, "文件过大", "$path 大小 ${humanSize(file.length())}，超过 8MB 不做全文读取。")
        }
        val bytes = runCatching { file.readBytes() }.getOrNull()
        if (bytes == null) {
            val su = runSu("cat '${quote(path)}' | head -c 8000")
            return if (su != null) ToolResult(true, "读取 ${su.length} 字符", "文件内容：\n$su")
            else ToolResult(false, "读取失败", "无权限读取 $path")
        }
        if (looksBinary(bytes)) {
            return ToolResult(
                true,
                "二进制文件",
                "$path 是二进制（${humanSize(bytes.size.toLong())}），不能直接当文本读；如需分析结构请说明。"
            )
        }
        val content = String(bytes, Charsets.UTF_8)
        val shown = if (content.length > 8000) content.take(8000) + "\n…（已截断）" else content
        return ToolResult(true, "读取 ${content.length} 字符", "文件内容：\n$shown")
    }

    private fun stat(path: String): ToolResult {
        val file = File(path)
        if (!file.exists()) {
            val su = runSu("stat -c '%n | %s bytes | %F | %y | %a' '${quote(path)}'")
            return if (su != null && su.isNotBlank()) {
                ToolResult(true, "stat 结果", su)
            } else {
                ToolResult(false, "路径不存在", "$path 不存在")
            }
        }
        val text = buildString {
            appendLine("路径：${file.absolutePath}")
            appendLine("类型：${if (file.isDirectory) "目录" else "文件"}")
            appendLine("大小：${if (file.isDirectory) "-" else humanSize(file.length())}")
            appendLine("修改时间：${formatTime(file.lastModified())}")
            appendLine("可读：${file.canRead()}  可写：${file.canWrite()}")
            appendLine("子项数：${file.listFiles()?.size ?: 0}")
        }
        return ToolResult(true, "文件信息", text)
    }

    private fun find(root: String, query: String?): ToolResult {
        if (query.isNullOrBlank()) {
            return ToolResult(false, "缺少关键词", "find 需要 query（文件名关键词）。")
        }
        val dir = File(root)
        if (!dir.exists()) {
            val su = runSu("find '${quote(root)}' -iname '*$query*' 2>/dev/null | head -100")
            return if (su != null && su.isNotBlank()) {
                ToolResult(true, "找到 ${su.lineSequence().count()} 项", su)
            } else {
                ToolResult(false, "未找到", "在 $root 下没有匹配 $query 的条目")
            }
        }
        val hits = mutableListOf<File>()
        dir.walkTopDown()
            .onEnter { it.absolutePath.count { c -> c == '/' } - root.count { c -> c == '/' } <= 5 }
            .forEach { f ->
                if (hits.size < 100 && f.name.contains(query, ignoreCase = true)) hits.add(f)
            }
        if (hits.isEmpty()) return ToolResult(false, "未找到", "在 $root 下没有匹配 $query 的条目")
        val text = hits.joinToString("\n") { "- ${it.absolutePath}  ${if (it.isDirectory) "[目录]" else humanSize(it.length())}" }
        return ToolResult(true, "找到 ${hits.size} 项", text)
    }

    private fun runSu(command: String): String? {
        return runCatching {
            val process = ProcessBuilder("su", "-c", command).start()
            val out = BufferedReader(InputStreamReader(process.inputStream)).readText()
            val err = BufferedReader(InputStreamReader(process.errorStream)).readText()
            val code = process.waitFor()
            if (code == 0) out.ifBlank { null } else out.ifBlank { err.ifBlank { null } }
        }.getOrNull()
    }

    private fun quote(path: String): String = path.replace("'", "'\\''")

    private fun looksBinary(bytes: ByteArray): Boolean {
        val sample = bytes.copyOf(minOf(bytes.size, 512))
        var control = 0
        sample.forEach { b ->
            val v = b.toInt() and 0xFF
            if (v == 0) return true
            if (v < 0x09 || (v in 0x0E..0x1F)) control++
        }
        return control > sample.size / 10
    }

    private fun humanSize(size: Long): String = when {
        size >= 1024L * 1024L -> "%.1f MB".format(size / 1024.0 / 1024.0)
        size >= 1024L -> "%.1f KB".format(size / 1024.0)
        else -> "$size B"
    }

    private fun formatTime(millis: Long): String =
        if (millis <= 0) "-" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}
