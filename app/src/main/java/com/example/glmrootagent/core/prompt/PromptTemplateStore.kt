package com.example.glmrootagent.core.prompt

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class PromptTemplate(
    val id: String,
    val title: String,
    val category: String,
    val body: String,
    val updatedAt: Long = 0L
)

/**
 * 提示词模板：把「反复要打的一整段话」存下来，用的时候复制走。
 * 存一个 JSON 文件，先写 .tmp 再 rename，进程被杀不会留下半个文件。
 */
class PromptTemplateStore(context: Context) {

    private val file = File(context.filesDir, "prompts.json")

    fun list(): List<PromptTemplate> {
        if (!file.exists()) {
            ensureSeeded()
            return list()
        }
        val text = runCatching { file.readText() }.getOrNull().orEmpty()
        val array = runCatching { JSONArray(text.ifBlank { "[]" }) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            PromptTemplate(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                title = obj.optString("title").ifBlank { "未命名" },
                category = obj.optString("category").ifBlank { "通用" },
                body = obj.optString("body"),
                updatedAt = obj.optLong("updatedAt")
            )
        }
    }

    fun save(template: PromptTemplate): PromptTemplate {
        val current = list().toMutableList()
        val id = template.id.ifBlank { UUID.randomUUID().toString() }
        val record = template.copy(id = id, updatedAt = System.currentTimeMillis())
        val index = current.indexOfFirst { it.id == id }
        if (index >= 0) current[index] = record else current.add(0, record)
        persist(current)
        return record
    }

    fun delete(id: String) {
        persist(list().filterNot { it.id == id })
    }

    private fun persist(items: List<PromptTemplate>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("category", item.category)
                    .put("body", item.body)
                    .put("updatedAt", item.updatedAt)
            )
        }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        runCatching {
            tmp.writeText(array.toString(2))
            if (!tmp.renameTo(file)) {
                file.writeText(array.toString(2))
                tmp.delete()
            }
        }
    }

    fun ensureSeeded() {
        if (file.exists()) return
        persist(SEEDS.mapIndexed { index, seed ->
            PromptTemplate(
                id = "seed-$index",
                title = seed.first,
                category = seed.second,
                body = seed.third,
                updatedAt = System.currentTimeMillis()
            )
        })
    }

    companion object {
        private val SEEDS = listOf(
            Triple(
                "崩溃日志定位",
                "排错",
                "帮我定位这个崩溃。先按下面顺序做，不要跳步：\n" +
                    "1. 读 /data/tombstones 或 /sdcard 下最近的日志，找到第一个 FATAL EXCEPTION；\n" +
                    "2. 说明异常类型、出错线程、最内层业务栈帧；\n" +
                    "3. 给出「能证明根因」的最小证据（相关代码/配置/系统版本差异）；\n" +
                    "4. 给修复方案和一个验证方法。\n" +
                    "证据不足就明说缺什么，不要猜。"
            ),
            Triple(
                "APK 体检",
                "逆向",
                "分析这个 APK，输出：包名、版本、签名摘要、minSdk/targetSdk、权限清单里真正敏感的项、" +
                    "是否含 native 库及其架构、是否加固/壳、入口 Activity、" +
                    "以及 3 条最值得注意的风险点。只写能验证的结论。"
            ),
            Triple(
                "文件批量改名",
                "文件",
                "在 /sdcard/Download 下把文件名里的空格替换成下划线，并去掉重复的 \"(1)\" 后缀。" +
                    "先 list 出将要改名的文件清单和改名后的名字，等我确认再动手。"
            ),
            Triple(
                "每日设备巡检",
                "自动化",
                "做一次设备巡检并给结论：root 状态、存储剩余、内存占用最高的 5 个进程、" +
                    "电池温度与健康、最近 24 小时崩溃过的应用、异常耗电嫌疑。用表格列出，最后给 3 条建议。"
            ),
            Triple(
                "写一个开机脚本",
                "脚本",
                "写一个 /data/adb/service.d/10-boot.sh，开机后做三件事：设置 IO 调度、清理 /data/local/tmp、" +
                    "把开机时间写入日志。要求：set -euo pipefail、幂等、失败不阻塞开机、每步都有 log。写完告诉我怎么验证生效。"
            ),
            Triple(
                "解释一段代码",
                "通用",
                "读这个文件，按「它做什么 → 关键数据结构 → 调用链 → 边界与失败路径」四段解释，" +
                    "不要逐行翻译，不要复述我已知的内容。最后指出 2 个最容易踩的坑。"
            )
        )
    }
}

fun formatPromptTime(millis: Long): String =
    if (millis <= 0) "" else SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))