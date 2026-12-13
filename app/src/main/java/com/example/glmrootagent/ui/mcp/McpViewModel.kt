package com.example.glmrootagent.ui.mcp

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.glmrootagent.core.mcp.McpManager
import com.example.glmrootagent.core.mcp.McpServerConfig
import com.example.glmrootagent.core.mcp.McpTool
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class McpViewModel(app: Application) : AndroidViewModel(app) {

    data class UiState(
        val servers: List<McpServerConfig> = McpManager.servers(),
        val tools: List<McpTool> = McpManager.cachedTools(),
        val editing: McpServerConfig? = null,
        val busy: Boolean = false,
        val toast: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun refreshState() {
        _state.value = _state.value.copy(servers = McpManager.servers(), tools = McpManager.cachedTools())
    }

    fun edit(server: McpServerConfig?) {
        _state.value = _state.value.copy(editing = server)
    }

    fun save(server: McpServerConfig) {
        if (server.url.isBlank()) {
            _state.value = _state.value.copy(toast = "地址不能为空")
            return
        }
        McpManager.upsert(server)
        _state.value = _state.value.copy(editing = null, servers = McpManager.servers(), toast = "已保存，正在刷新工具…")
        refreshTools()
    }

    fun remove(id: String) {
        McpManager.remove(id)
        _state.value = _state.value.copy(servers = McpManager.servers(), tools = McpManager.cachedTools(), toast = "已删除")
    }

    fun toggle(server: McpServerConfig) {
        McpManager.setEnabled(server.id, !server.enabled)
        refreshState()
        refreshTools()
    }

    fun refreshTools() {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true)
        viewModelScope.launch {
            val reports = McpManager.refresh()
            val summary = if (reports.isEmpty()) {
                "没有启用的服务器"
            } else {
                reports.joinToString("\n") { "${if (it.ok) "✅" else "⚠️"} ${it.server}：${it.message}" }
            }
            _state.value = _state.value.copy(
                busy = false,
                servers = McpManager.servers(),
                tools = McpManager.cachedTools(),
                toast = summary
            )
        }
    }

    fun test(server: McpServerConfig) {
        viewModelScope.launch {
            val (ok, message) = McpManager.test(server)
            _state.value = _state.value.copy(toast = (if (ok) "✅ " else "⚠️ ") + server.name + "：" + message)
        }
    }

    fun consumeToast() {
        _state.value = _state.value.copy(toast = null)
    }
}