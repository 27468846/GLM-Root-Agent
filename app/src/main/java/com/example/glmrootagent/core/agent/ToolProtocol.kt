package com.example.glmrootagent.core.agent

import org.json.JSONObject

/**
 * 从模型回复里抽取「工具动作」。
 * 约定：模型要访问文件时，输出一个 JSON 对象，例如
 * {"action":"list","path":"/storage/emulated/0/Download"}
 * 允许包在代码块里，也允许直接裸写。
 */
data class FileAction(
    val action: String,
    val path: String,
    val query: String? = null,
    val content: String? = null,
    val append: Boolean = false,
    val find: String? = null,
    val replace: String? = null,
    val replaceAll: Boolean = true
) {
    /** 用于判断模型是否在重复同一个动作。 */
    val key: String get() = "$action|$path|${query.orEmpty()}"
}

object ToolProtocol {

    /**
     * 始终拼在系统提示词后面，保证无论用户怎么改自己的提示词，
     * 模型都知道「要文件信息就吐一个 JSON 块」这个约定。
     */
    val instructions: String = """
【文件工具协议】
你可以真实读取手机文件，但动作由 App 执行，你只负责发出请求。

需要目录内容、文件内容或文件信息时，只输出一个 JSON 代码块并立即停止，例如：
```json
{"action":"list","path":"/storage/emulated/0/Download"}
```

可用 action：
- list：列出目录内容，path 为目录绝对路径
- read：读取文本文件，path 为文件绝对路径
- stat：查看文件或目录信息
- find：按文件名关键词搜索，path 为搜索起点，另给 "query"

规则：
1. 一次只输出一个 JSON 块；输出后必须停下，等 App 回传真实结果。
2. 路径必须写绝对路径，不确定就先 list 上一级目录。
3. 收到「工具执行结果」后，基于真实结果继续回答，禁止再编造目录内容。
4. 如果结果里显示「目录为空」或「未找到」，说明已经查过了，直接给结论，不要再重复同一个路径。
5. 不需要文件信息时直接正常回答，不要附带 JSON。
6. 当前只做读取和分析，不写文件、不删除、不改系统文件。
""".trimIndent()

    private val supported = setOf("list", "ls", "read", "cat", "stat", "info", "find", "search")

    fun parse(text: String): FileAction? {
        for (raw in extractJsonObjects(text).asReversed()) {
            val action = parseObject(raw) ?: continue
            return action
        }
        return null
    }

    /** 把回复里那些「其实是工具请求」的 JSON 去掉，只留下给人看的文字。 */
    fun stripToolBlocks(text: String): String {
        var out = text
        for (raw in extractJsonObjects(text).asReversed()) {
            if (parseObject(raw) == null) continue
            out = out.replace(raw, "")
        }
        out = out.replace(Regex("```(?:json)?\\s*```", RegexOption.IGNORE_CASE), "")
        out = out.replace(Regex("\\n{3,}"), "\n\n")
        return out.trim()
    }

    private fun parseObject(raw: String): FileAction? {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val name = json.optString("action").ifBlank { json.optString("tool") }
            .trim().lowercase()
        val path = json.optString("path").ifBlank {
            json.optString("target").ifBlank { json.optString("dir") }
        }.trim()
        if (name !in supported || path.isBlank()) return null
        val query = json.optString("query").ifBlank {
            json.optString("keyword").ifBlank { json.optString("pattern") }
        }.trim().ifBlank { null }
        return FileAction(name, path, query)
    }

    /** 扫描文本中所有配对完整的 JSON 对象（忽略字符串内的括号）。 */
    private fun extractJsonObjects(text: String): List<String> {
        val result = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            if (text[i] != '{') {
                i++
                continue
            }
            var depth = 0
            var inString = false
            var escaped = false
            var end = -1
            var j = i
            while (j < text.length) {
                val c = text[j]
                when {
                    escaped -> escaped = false
                    c == '\\' && inString -> escaped = true
                    c == '"' -> inString = !inString
                    !inString && c == '{' -> depth++
                    !inString && c == '}' -> {
                        depth--
                        if (depth == 0) {
                            end = j
                            break
                        }
                    }
                }
                j++
            }
            if (end > i) {
                result.add(text.substring(i, end + 1))
                i = end + 1
            } else {
                i++
            }
        }
        return result
    }
}
