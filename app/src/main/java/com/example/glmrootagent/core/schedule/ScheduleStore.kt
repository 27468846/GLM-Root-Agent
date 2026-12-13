package com.example.glmrootagent.core.schedule

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 一条定时任务：每天固定时间跑一次 prompt，结果写通知和 lastResult。 */
data class Schedule(
    val id: String = UUID.randomUUID().toString().take(8),
    val title: String,
    val prompt: String,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true,
    val lastRunAt: Long = 0L,
    val lastOk: Boolean = false,
    val lastResult: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("prompt", prompt)
        put("hour", hour)
        put("minute", minute)
        put("enabled", enabled)
        put("lastRunAt", lastRunAt)
        put("lastOk", lastOk)
        put("lastResult", lastResult)
    }

    companion object {
        fun fromJson(json: JSONObject): Schedule = Schedule(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString().take(8) },
            title = json.optString("title"),
            prompt = json.optString("prompt"),
            hour = json.optInt("hour", 8).coerceIn(0, 23),
            minute = json.optInt("minute", 0).coerceIn(0, 59),
            enabled = json.optBoolean("enabled", true),
            lastRunAt = json.optLong("lastRunAt"),
            lastOk = json.optBoolean("lastOk"),
            lastResult = json.optString("lastResult")
        )
    }
}

class ScheduleStore(context: Context) {

    private val file = File(context.filesDir, "schedules.json")

    fun all(): List<Schedule> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(file.readText())
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { Schedule.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<Schedule>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        runCatching { file.writeText(array.toString()) }
    }

    fun upsert(schedule: Schedule): Schedule {
        val next = all().toMutableList()
        val index = next.indexOfFirst { it.id == schedule.id }
        if (index >= 0) next[index] = schedule else next.add(schedule)
        save(next)
        return schedule
    }

    fun remove(id: String) {
        save(all().filterNot { it.id == id })
    }

    fun byId(id: String): Schedule? = all().firstOrNull { it.id == id }

    fun markRun(id: String, ok: Boolean, text: String) {
        val next = all().map {
            if (it.id == id) it.copy(lastRunAt = System.currentTimeMillis(), lastOk = ok, lastResult = text.take(4000))
            else it
        }
        save(next)
    }
}