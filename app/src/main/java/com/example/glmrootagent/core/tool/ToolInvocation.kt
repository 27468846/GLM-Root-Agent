package com.example.glmrootagent.core.tool

import org.json.JSONObject

/**
 * 模型发出的工具调用。兼容三种写法：
 * 1. {"tool":"shell","args":{...}}          —— 当前约定
 * 2. {"action":"list","path":"/sdcard"}     —— 旧版文件动作
 * 3. {"tool":"shell","command":"ls"}        —— args 摊平在顶层
 */
data class ToolInvocation(
    val name: String,
    val args: JSONObject
) {
    val key: String get() = "$name|${args.toString()}"

    fun string(key: String): String? =
        args.optString(key).takeIf { it.isNotBlank() && it != "null" }

    fun int(key: String, fallback: Int): Int =
        if (args.has(key) && !args.isNull(key)) args.optInt(key, fallback) else fallback

    fun bool(key: String, fallback: Boolean = false): Boolean =
        if (args.has(key) && !args.isNull(key)) args.optBoolean(key, fallback) else fallback
}

object ToolInvocationParser {

    fun parse(text: String): ToolInvocation? {
        for (raw in extractJsonObjects(text).asReversed()) {
            val call = parseObject(raw) ?: continue
            if (ToolRegistry.byName(call.name) != null) return call
        }
        return null
    }

    fun stripToolBlocks(text: String): String {
        var out = text
        for (raw in extractJsonObjects(text).asReversed()) {
            val call = parseObject(raw) ?: continue
            if (ToolRegistry.byName(call.name) == null) continue
            out = out.replace(raw, "")
        }
        out = out.replace(Regex("```(?:json)?\\s*```", RegexOption.IGNORE_CASE), "")
        out = out.replace(Regex("\\n{3,}"), "\n\n")
        return out.trim()
    }

    private fun parseObject(raw: String): ToolInvocation? {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val name = json.optString("tool").ifBlank { json.optString("action") }
            .trim().lowercase()
        if (name.isBlank()) return null

        val nested = json.optJSONObject("args") ?: json.optJSONObject("arguments")
        val args = if (nested != null) {
            JSONObject(nested.toString())
        } else {
            JSONObject().also { copy ->
                json.keys().forEach { key ->
                    if (key == "tool" || key == "action") return@forEach
                    copy.put(key, json.get(key))
                }
            }
        }
        return ToolInvocation(name, args)
    }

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