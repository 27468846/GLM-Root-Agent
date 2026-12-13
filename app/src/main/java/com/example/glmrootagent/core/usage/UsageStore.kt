package com.example.glmrootagent.core.usage

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 本地用量账本。一条记录一行 JSONL，不依赖任何服务端。
 *
 * token 数优先用模型返回的真实 usage；没有就按字符数估算（中文约 1.6 字/token，
 * 英文约 4 字符/token），页面上会标明「估算」。
 */
class UsageStore(context: Context) {

    data class Record(
        val at: Long,
        val kind: String,
        val model: String,
        val protocol: String,
        val promptTokens: Int,
        val completionTokens: Int,
        val millis: Long,
        val ok: Boolean,
        val estimated: Boolean
    )

    data class DayStat(
        val day: String,
        val requests: Int,
        val failed: Int,
        val promptTokens: Int,
        val completionTokens: Int,
        val millis: Long
    ) {
        val tokens: Int get() = promptTokens + completionTokens
    }

    data class ModelStat(
        val model: String,
        val requests: Int,
        val tokens: Int
    )

    private val file = File(context.filesDir, "usage.jsonl")

    fun append(record: Record) {
        runCatching {
            file.appendText(record.toJson().toString() + "\n")
            trimIfNeeded()
        }
    }

    fun all(): List<Record> {
        if (!file.exists()) return emptyList()
        return runCatching {
            file.readLines().mapNotNull { line ->
                if (line.isBlank()) null else runCatching { parse(JSONObject(line)) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    fun clear() {
        runCatching { file.delete() }
    }

    fun lastDays(days: Int): List<DayStat> {
        val records = all()
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val today = Calendar.getInstance()
        val buckets = LinkedHashMap<String, MutableList<Record>>()
        for (offset in days - 1 downTo 0) {
            val cal = today.clone() as Calendar
            cal.add(Calendar.DAY_OF_YEAR, -offset)
            buckets[format.format(cal.time)] = mutableListOf()
        }
        records.forEach { record ->
            val key = format.format(Date(record.at))
            buckets[key]?.add(record)
        }
        return buckets.map { (day, list) ->
            DayStat(
                day = day,
                requests = list.size,
                failed = list.count { !it.ok },
                promptTokens = list.sumOf { it.promptTokens },
                completionTokens = list.sumOf { it.completionTokens },
                millis = list.sumOf { it.millis }
            )
        }
    }

    fun byModel(limit: Int = 8): List<ModelStat> =
        all()
            .groupBy { it.model.ifBlank { "（未记录）" } }
            .map { (model, list) ->
                ModelStat(
                    model = model,
                    requests = list.size,
                    tokens = list.sumOf { it.promptTokens + it.completionTokens }
                )
            }
            .sortedByDescending { it.requests }
            .take(limit)

    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        var cjk = 0
        var other = 0
        text.forEach { ch ->
            if (ch.code in 0x4E00..0x9FFF || ch.code in 0x3040..0x30FF) cjk++ else other++
        }
        return (cjk / 1.6 + other / 4.0).toInt().coerceAtLeast(1)
    }

    /** 只有字符数时按 3.2 字符/token 粗估，避免为了估算构造大字符串。 */
    fun estimateTokensFromChars(chars: Int): Int = (chars / 3.2).toInt().coerceAtLeast(1)

    private fun trimIfNeeded() {
        if (file.length() < 512 * 1024) return
        val keep = file.readLines().takeLast(3000)
        file.writeText(keep.joinToString("\n", postfix = "\n"))
    }

    private fun Record.toJson(): JSONObject = JSONObject().apply {
        put("at", at)
        put("kind", kind)
        put("model", model)
        put("protocol", protocol)
        put("pt", promptTokens)
        put("ct", completionTokens)
        put("ms", millis)
        put("ok", ok)
        put("est", estimated)
    }

    private fun parse(json: JSONObject): Record = Record(
        at = json.optLong("at"),
        kind = json.optString("kind"),
        model = json.optString("model"),
        protocol = json.optString("protocol"),
        promptTokens = json.optInt("pt"),
        completionTokens = json.optInt("ct"),
        millis = json.optLong("ms"),
        ok = json.optBoolean("ok", true),
        estimated = json.optBoolean("est", true)
    )
}