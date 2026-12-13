package com.example.glmrootagent

import android.app.Application
import com.example.glmrootagent.core.net.NetTrace
import com.example.glmrootagent.core.settings.SettingsStore
import com.example.glmrootagent.core.mcp.McpManager
import com.example.glmrootagent.core.schedule.ScheduleNotifier
import com.example.glmrootagent.core.schedule.ScheduleScheduler
import com.example.glmrootagent.core.tool.ToolRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GlmApp : Application() {

    override fun onCreate() {
        NetTrace.attach(this)
        super.onCreate()
        SettingsStore(this).migrateStreamDefault()
        McpManager.init(this)
        ToolRegistry.dynamicProvider = { McpManager.toolSpecs() }
        ScheduleNotifier.ensureChannel(this)
        ScheduleScheduler.rescheduleAll(this)

        // 有启用中的 MCP 服务器但工具目录是空的（比如刚升级/换机），静默补一次
        if (McpManager.servers().any { it.enabled } && McpManager.cachedTools().isEmpty()) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching { McpManager.refresh() }
            }
        }
    }
}