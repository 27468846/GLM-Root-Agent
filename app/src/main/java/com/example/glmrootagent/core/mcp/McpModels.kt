package com.example.glmrootagent.core.mcp

import org.json.JSONArray
import org.json.JSONObject

/** 用户配置的一台 MCP 服务器（HTTP 传输）。 */
data class McpServerConfig(
    val id: String,
    val name: String,
    val url: String,
    val token: String = "",
    val enabled: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("url", url)
        put("token", token)
        put("enabled", enabled)
    }

    companion object {
        fun fromJson(json: JSONObject): McpServerConfig = McpServerConfig(
            id = json.optString("id"),
            name = json.optString("name").ifBlank { json.optString("url") },
            url = json.optString("url"),
            token = json.optString("token"),
            enabled = json.optBoolean("enabled", true)
        )

        fun listFromJson(text: String): List<McpServerConfig> = runCatching {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }
}

/** 服务器暴露出来的一个工具。qualifiedName 是给模型看的名字。 */
data class McpTool(
    val serverId: String,
    val serverName: String,
    val name: String,
    val description: String,
    val inputSchema: JSONObject
) {
    val qualifiedName: String
        get() = "mcp_" + slug(serverName) + "_" + slug(name)

    /** 压成一行参数签名，拼进提示词比整段 schema 省 token。 */
    fun signature(): String {
        val props = inputSchema.optJSONObject("properties") ?: return ""
        val required = inputSchema.optJSONArray("required") ?: JSONArray()
        val requiredNames = (0 until required.length()).map { required.optString(it) }.toSet()
        val parts = mutableListOf<String>()
        val keys = props.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val type = props.optJSONObject(key)?.optString("type").orEmpty().ifBlank { "string" }
            parts.add(if (key in requiredNames) "$key:$type" else "$key?:$type")
        }
        return parts.joinToString(", ")
    }

    private fun slug(raw: String): String {
        val cleaned = raw.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        return cleaned.ifBlank { "tool" }
    }
}