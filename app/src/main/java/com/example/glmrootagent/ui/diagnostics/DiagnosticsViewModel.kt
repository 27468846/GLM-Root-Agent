package com.example.glmrootagent.ui.diagnostics

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.glmrootagent.core.mcp.McpManager
import com.example.glmrootagent.core.settings.SettingsStore
import com.example.glmrootagent.core.tool.ShellRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DiagnosticsViewModel(app: Application) : AndroidViewModel(app) {

    enum class Level { OK, WARN, FAIL, RUNNING }

    data class Check(
        val title: String,
        val detail: String,
        val level: Level,
        val actionLabel: String? = null
    )

    data class UiState(
        val checks: List<Check> = emptyList(),
        val running: Boolean = false
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun runChecks() {
        if (_state.value.running) return
        val context = getApplication<Application>()
        val settings = SettingsStore(context)
        _state.value = UiState(
            running = true,
            checks = listOf(
                Check("Root", "检测中…", Level.RUNNING),
                Check("存储权限", "检测中…", Level.RUNNING),
                Check("通知权限", "检测中…", Level.RUNNING),
                Check("网络", "检测中…", Level.RUNNING),
                Check("模型配置", "检测中…", Level.RUNNING),
                Check("MCP", "检测中…", Level.RUNNING),
                Check("shell", "检测中…", Level.RUNNING)
            )
        )
        viewModelScope.launch {
            val root = withContext(Dispatchers.IO) {
                val result = ShellRunner.run("id -u", asRoot = true, timeoutSeconds = 6)
                val uid = result.output.trim().lines().lastOrNull()?.trim()
                result.ok && uid == "0"
            }
            val storage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                    PackageManager.PERMISSION_GRANTED
            }
            val notify = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
            val online = runCatching {
                val manager = context.getSystemService(ConnectivityManager::class.java)
                val network = manager.activeNetwork ?: return@runCatching false
                val caps = manager.getNetworkCapabilities(network) ?: return@runCatching false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }.getOrDefault(false)
            val modelReady = settings.runMode == "local" || (
                settings.cloudBaseUrl.isNotBlank() &&
                    settings.cloudApiKey.isNotBlank() &&
                    settings.cloudModel.isNotBlank()
                )
            val mcpServers = McpManager.servers().filter { it.enabled }
            val mcpTools = McpManager.cachedTools()
            val shellOk = withContext(Dispatchers.IO) {
                ShellRunner.run("echo ok", asRoot = false, timeoutSeconds = 5).ok
            }

            val checks = listOf(
                Check(
                    "Root",
                    if (root) "已获得 root（su 可用）" else "没有 root，涉及系统的工具会不可用",
                    if (root) Level.OK else Level.WARN,
                    actionLabel = if (root) null else "去终端确认"
                ),
                Check(
                    "存储权限",
                    if (storage) "已授予所有文件访问权限" else "只能读 App 私有目录，/sdcard 需要授权",
                    if (storage) Level.OK else Level.WARN
                ),
                Check(
                    "通知权限",
                    if (notify) "定时任务结果可以弹通知" else "定时任务仍会跑，但结果只在 App 里",
                    if (notify) Level.OK else Level.WARN
                ),
                Check(
                    "网络",
                    if (online) "当前有可用网络" else "当前离线，云端模型与 MCP 都会失败",
                    if (online) Level.OK else Level.FAIL
                ),
                Check(
                    "模型配置",
                    when {
                        settings.runMode == "local" ->
                            "本地模式，但本地推理引擎尚未集成，实际不可用"
                        modelReady -> "云端 ${settings.cloudProtocol} · ${settings.cloudModel}"
                        else -> "云端地址 / 密钥 / 模型名有缺项"
                    },
                    if (settings.runMode == "local") Level.FAIL else if (modelReady) Level.OK else Level.FAIL
                ),
                Check(
                    "MCP",
                    when {
                        mcpServers.isEmpty() -> "没有启用 MCP 服务器（可选）"
                        mcpTools.isEmpty() -> "已配置 ${mcpServers.size} 台，但工具目录为空，去刷新一次"
                        else -> "已接入 ${mcpServers.size} 台，共 ${mcpTools.size} 个工具"
                    },
                    if (mcpServers.isEmpty()) Level.OK else if (mcpTools.isEmpty()) Level.WARN else Level.OK
                ),
                Check(
                    "shell",
                    if (shellOk) "普通 shell 可用" else "连 sh 都起不来，设备策略可能限制",
                    if (shellOk) Level.OK else Level.FAIL
                )
            )
            _state.value = UiState(checks = checks, running = false)
        }
    }
}