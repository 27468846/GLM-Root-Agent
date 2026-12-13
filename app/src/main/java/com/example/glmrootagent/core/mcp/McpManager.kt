package com.example.glmrootagent.core.mcp

import android.content.Context
import com.example.glmrootagent.core.tool.ToolCategory
import com.example.glmrootagent.core.tool.ToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * MCP 服务器的本地管理：配置落盘、工具目录缓存、调用转发。
 * 工具目录缓存到磁盘，App 冷启动时不用等网络就能把工具名拼进提示词。
 */
object McpManager {

    private const val PREFS = "mcp_servers"
    private const val KEY_SERVERS = "servers"
    private const val KEY_TOOLS = "tools"

    private var prefs: android.content.SharedPreferences? = null

    @Volatile
    private var cached: List<McpTool> = emptyList()

    fun init(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        cached = parseTools(store.getString(KEY_TOOLS, "").orEmpty())
    }

    // ---------------- 配置 ----------------

    fun servers(): List<McpServerConfig> {
        val raw = prefs?.getString(KEY_SERVERS, "").orEmpty()
        return McpServerConfig.listFromJson(raw)
    }

    fun saveServers(list: List<McpServerConfig>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        prefs?.edit()?.putString(KEY_SERVERS, array.toString())?.apply()
        cached = cached.filter { tool -> list.any { it.id == tool.serverId && it.enabled } }
        persistTools(cached)
    }

    fun upsert(config: McpServerConfig): McpServerConfig {
        val id = config.id.ifBlank { UUID.randomUUID().toString().take(8) }
        val next = servers().toMutableList()
        val index = next.indexOfFirst { it.id == id }
        val value = config.copy(id = id)
        if (index >= 0) next[index] = value else next.add(value)
        saveServers(next)
        return value
    }

    fun remove(id: String) {
        saveServers(servers().filterNot { it.id == id })
    }

    fun setEnabled(id: String, enabled: Boolean) {
        saveServers(servers().map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    // ---------------- 工具目录 ----------------

    fun cachedTools(): List<McpTool> = cached

    fun toolSpecs(): List<ToolSpec> = cached.map { tool ->
        ToolSpec(
            name = tool.qualifiedName,
            summary = "[${tool.serverName}] ${tool.description.ifBlank { tool.name }}",
            params = tool.signature(),
            category = ToolCategory.MCP
        )
    }

    data class RefreshReport(
        val server: String,
        val ok: Boolean,
        val toolCount: Int,
        val message: String
    )

    suspend fun refresh(): List<RefreshReport> = withContext(Dispatchers.IO) {
        val targets = servers().filter { it.enabled && it.url.isNotBlank() }
        if (targets.isEmpty()) {
            cached = emptyList()
            persistTools(emptyList())
            return@withContext emptyList()
        }
        val collected = mutableListOf<McpTool>()
        val reports = mutableListOf<RefreshReport>()
        for (server in targets) {
            val client = McpClient(server)
            runCatching {
                client.initialize()
                client.listTools()
            }.fold(
                onSuccess = { tools ->
                    collected += tools
                    reports += RefreshReport(server.name, true, tools.size, "已连接，${tools.size} 个工具")
                },
                onFailure = { error ->
                    reports += RefreshReport(server.name, false, 0, error.message ?: "连接失败")
                }
            )
        }
        cached = collected
        persistTools(collected)
        reports
    }

    /** 调一个 MCP 工具；argsJson 是模型给的参数对象原文。 */
    suspend fun callTool(qualifiedName: String, argsJson: String): Pair<Boolean, String> {
        val tool = cached.firstOrNull { it.qualifiedName == qualifiedName }
            ?: return false to "没有找到 MCP 工具：$qualifiedName（先在「技能 → MCP」里刷新工具目录）"
        val server = servers().firstOrNull { it.id == tool.serverId }
            ?: return false to "MCP 服务器 ${tool.serverName} 已被删除"
        if (!server.enabled) return false to "MCP 服务器 ${server.name} 已停用"
        val args = runCatching { JSONObject(argsJson.ifBlank { "{}" }) }
            .getOrElse { return false to "参数不是合法 JSON 对象" }
        return withContext(Dispatchers.IO) {
            val client = McpClient(server)
            runCatching {
                client.initialize()
                client.callTool(tool.name, args)
            }.getOrElse { error ->
                false to "调用 ${server.name}/${tool.name} 失败：${error.message}"
            }
        }
    }

    /** 只探测连通性，不改缓存。 */
    suspend fun test(server: McpServerConfig): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        runCatching {
            val client = McpClient(server)
            val name = client.initialize()
            val tools = client.listTools()
            true to "已连接 $name，暴露 ${tools.size} 个工具"
        }.getOrElse { error ->
            false to (error.message ?: "连接失败")
        }
    }

    private fun persistTools(tools: List<McpTool>) {
        val array = JSONArray()
        tools.forEach { tool ->
            array.put(
                JSONObject().apply {
                    put("serverId", tool.serverId)
                    put("serverName", tool.serverName)
                    put("name", tool.name)
                    put("description", tool.description)
                    put("schema", tool.inputSchema)
                }
            )
        }
        prefs?.edit()?.putString(KEY_TOOLS, array.toString())?.apply()
    }

    private fun parseTools(raw: String): List<McpTool> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val name = item.optString("name")
                if (name.isBlank()) return@mapNotNull null
                McpTool(
                    serverId = item.optString("serverId"),
                    serverName = item.optString("serverName"),
                    name = name,
                    description = item.optString("description"),
                    inputSchema = item.optJSONObject("schema") ?: JSONObject()
                )
            }
        }.getOrDefault(emptyList())
    }
}