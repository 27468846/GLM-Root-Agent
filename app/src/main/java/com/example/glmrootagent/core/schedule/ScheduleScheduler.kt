package com.example.glmrootagent.core.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.glmrootagent.core.settings.SettingsStore
import com.example.glmrootagent.core.glm.ApiProtocol
import com.example.glmrootagent.core.glm.ChatMessage
import com.example.glmrootagent.core.glm.GlmConfig
import com.example.glmrootagent.core.glm.GlmStreamResult
import com.example.glmrootagent.core.glm.LlmClientFactory
import com.example.glmrootagent.core.memory.AgentMemoryStore
import com.example.glmrootagent.core.skill.SkillRepository
import com.example.glmrootagent.core.usage.UsageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * 定时任务调度。用 AlarmManager 的 setAndAllowWhileIdle：
 * 不申请精确闹钟权限，允许系统在 Doze 下推迟几分钟，够日常用。
 */
object ScheduleScheduler {

    const val ACTION_TICK = "com.example.glmrootagent.SCHEDULE_TICK"
    const val EXTRA_ID = "schedule_id"

    fun schedule(context: Context, schedule: Schedule) {
        if (!schedule.enabled) {
            cancel(context, schedule.id)
            return
        }
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = nextTriggerMillis(schedule.hour, schedule.minute)
        runCatching {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context, schedule))
        }
    }

    fun cancel(context: Context, id: String) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { manager.cancel(pendingIntent(context, Schedule(id = id, title = "", prompt = "", hour = 0, minute = 0))) }
    }

    fun rescheduleAll(context: Context) {
        val store = ScheduleStore(context)
        store.all().forEach { schedule(context, it) }
    }

    fun nextTriggerMillis(hour: Int, minute: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis + 5_000) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }

    private fun pendingIntent(context: Context, schedule: Schedule): PendingIntent {
        val intent = Intent(context, ScheduleReceiver::class.java).apply {
            action = ACTION_TICK
            putExtra(EXTRA_ID, schedule.id)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, schedule.id.hashCode(), intent, flags)
    }
}

/**
 * 无人值守的一次生成：不带工具、不带历史，只把系统提示词、记忆、技能目录拼上。
 * 结果写回任务记录并发通知，失败也照实写。
 */
object HeadlessAgent {

    suspend fun run(context: Context, prompt: String): Result<String> = withContext(Dispatchers.IO) {
        val settings = SettingsStore(context)
        if (!settings.isCloudMode) {
            return@withContext Result.failure(IllegalStateException("当前是本地模式，但本地推理引擎尚未集成，定时任务需要云端接口"))
        }
        if (settings.cloudBaseUrl.isBlank() || settings.cloudApiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("云端接口地址或密钥为空，先在设置里填好"))
        }
        val memory = AgentMemoryStore(context).promptBlock()
        val skills = SkillRepository(context).promptIndex()
        val system = buildString {
            append(settings.systemPrompt)
            if (memory.isNotBlank()) append("\n\n").append(memory)
            if (skills.isNotBlank()) append("\n\n").append(skills)
            append("\n\n【定时任务】这是后台自动运行的一轮，没有用户在场。直接给出可读结果，不要反问，不要输出工具 JSON。")
        }
        val messages = listOf(
            ChatMessage("system", system),
            ChatMessage("user", prompt)
        )
        val client = LlmClientFactory.create(
            ApiProtocol.fromKey(settings.cloudProtocol),
            GlmConfig(
                baseUrl = settings.cloudBaseUrl,
                apiKey = settings.cloudApiKey,
                model = settings.cloudModel,
                systemPrompt = settings.systemPrompt,
                temperature = settings.temperature,
                maxTokens = settings.maxTokens
            )
        )
        val started = System.currentTimeMillis()
        var text = StringBuilder()
        var error: String? = null
        val results = runCatching { client.chat(messages, emptyList()).toList() }
            .getOrElse { listOf(GlmStreamResult.Error(it.message ?: "请求失败")) }
        results.forEach { result ->
            when (result) {
                is GlmStreamResult.TextDelta -> text.append(result.text)
                is GlmStreamResult.Error -> error = result.message
                else -> Unit
            }
        }
        val usage = UsageStore(context)
        usage.append(
            UsageStore.Record(
                at = System.currentTimeMillis(),
                kind = "schedule",
                model = settings.cloudModel,
                protocol = settings.cloudProtocol,
                promptTokens = usage.estimateTokens(messages.joinToString("") { it.content }),
                completionTokens = usage.estimateTokens(text.toString()),
                millis = System.currentTimeMillis() - started,
                ok = error == null && text.isNotBlank(),
                estimated = true
            )
        )
        val err = error
        if (err != null) Result.failure(IllegalStateException(err))
        else if (text.isBlank()) Result.failure(IllegalStateException("模型没有返回内容"))
        else Result.success(text.toString().trim())
    }
}