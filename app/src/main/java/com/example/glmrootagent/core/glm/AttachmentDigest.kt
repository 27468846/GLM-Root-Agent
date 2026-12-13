package com.example.glmrootagent.core.glm

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * 把用户附件的可读信息整理成一段文字，交给模型当作上下文。
 * 图片走 image_url 通道，这里只处理非图片文件：
 * - 文本类文件直接抽取内容（截断）
 * - zip/apk 列出内部结构和关键文件
 * - 其他二进制给出类型、大小与文件头
 */
object AttachmentDigest {

    private const val MAX_TEXT_CHARS = 12000
    private const val MAX_ENTRY_LINES = 60

    private val textExtensions = setOf(
        "txt", "md", "markdown", "log", "json", "xml", "yaml", "yml", "ini", "cfg", "conf",
        "properties", "gradle", "kt", "kts", "java", "py", "sh", "bash", "js", "ts", "tsx",
        "html", "htm", "css", "csv", "tsv", "sql", "toml", "rs", "go", "c", "h", "cpp", "hpp",
        "m", "mm", "swift", "smali", "pro", "gitignore", "env"
    )

    private val zipExtensions = setOf("apk", "zip", "jar", "aab", "xapk", "apks")

    fun describe(index: Int, attachment: MessageAttachment): String? {
        val bytes = attachment.bytes ?: return null
        val name = attachment.displayName
        val ext = name.substringAfterLast('.', "").lowercase()
        val sizeText = humanSize(bytes.size.toLong())

        return when {
            ext in textExtensions || isProbablyText(bytes) -> buildString {
                appendLine("【附件 $index】$name（文本文件，$sizeText）")
                val text = String(bytes, Charsets.UTF_8)
                appendLine("内容：")
                appendLine(if (text.length > MAX_TEXT_CHARS) text.take(MAX_TEXT_CHARS) + "\n…（已截断）" else text)
            }

            ext in zipExtensions || looksLikeZip(bytes) -> buildString {
                appendLine("【附件 $index】$name（压缩包/APK，$sizeText）")
                appendLine(zipSummary(bytes))
            }

            looksLikeElf(bytes) -> buildString {
                appendLine("【附件 $index】$name（ELF 二进制/so 或可执行文件，$sizeText）")
                appendLine("文件头：${hexHead(bytes)}")
                appendLine("说明：二进制文件无法直接读取源码，只能分析结构与字符串。")
            }

            else -> buildString {
                appendLine("【附件 $index】$name（二进制文件，$sizeText）")
                appendLine("文件头：${hexHead(bytes)}")
                appendLine("说明：非文本内容，不能直接读取正文。")
            }
        }
    }

    private fun isProbablyText(bytes: ByteArray): Boolean {
        val sample = bytes.copyOf(minOf(bytes.size, 512))
        if (sample.isEmpty()) return true
        var control = 0
        sample.forEach { b ->
            val v = b.toInt() and 0xFF
            if (v == 0) return false
            if (v < 0x09 || (v in 0x0E..0x1F)) control++
        }
        return control <= sample.size / 10
    }

    private fun looksLikeZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    private fun looksLikeElf(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x7F.toByte() &&
            bytes[1] == 'E'.code.toByte() && bytes[2] == 'L'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()

    private fun hexHead(bytes: ByteArray, count: Int = 16): String =
        bytes.copyOf(minOf(bytes.size, count)).joinToString(" ") {
            "%02X".format(it.toInt() and 0xFF)
        }

    private fun zipSummary(bytes: ByteArray): String {
        val names = mutableListOf<Pair<String, Long>>()
        var total = 0
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null && total < 4000) {
                    total++
                    if (names.size < MAX_ENTRY_LINES) {
                        names.add(entry.name to entry.size)
                    }
                    entry = zip.nextEntry
                }
            }
        }

        if (names.isEmpty()) return "无法读取包内结构，可能是加密或非标准压缩包。"

        val dexCount = names.count { it.first.endsWith(".dex") }
        val libs = names.filter { it.first.startsWith("lib/") }
            .map { it.first.removePrefix("lib/").substringBefore('/') }
            .distinct()
        val hasManifest = names.any { it.first == "AndroidManifest.xml" }

        return buildString {
            appendLine("条目总数：约 $total")
            if (hasManifest) appendLine("包含 AndroidManifest.xml（这是安卓应用包）")
            if (dexCount > 0) appendLine("dex 数量：$dexCount")
            if (libs.isNotEmpty()) appendLine("原生库架构：${libs.joinToString("、")}")
            appendLine("前 $MAX_ENTRY_LINES 个条目：")
            names.forEach { (n, s) ->
                appendLine("- $n" + if (s > 0) "（${humanSize(s)}）" else "")
            }
            if (total > MAX_ENTRY_LINES) appendLine("…其余 $total 项未列出")
        }
    }

    private fun humanSize(size: Long): String = when {
        size >= 1024L * 1024L -> "%.1f MB".format(size / 1024.0 / 1024.0)
        size >= 1024L -> "%.1f KB".format(size / 1024.0)
        else -> "$size B"
    }
}
