package com.example.glmrootagent

import android.app.Application
import com.example.glmrootagent.core.mcp.McpManager
import com.example.glmrootagent.core.schedule.ScheduleNotifier
import com.example.glmrootagent.core.schedule.ScheduleScheduler
import com.example.glmrootagent.core.tool.ToolRegistry

class GlmApp : Application() {

    override fun onCreate() {
        super.onCreate()
        McpManager.init(this)
        ToolRegistry.dynamicProvider = { McpManager.toolSpecs() }
        ScheduleNotifier.ensureChannel(this)
        ScheduleScheduler.rescheduleAll(this)
    }
}