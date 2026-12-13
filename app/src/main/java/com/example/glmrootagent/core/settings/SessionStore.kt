package com.example.glmrootagent.core.settings

import android.content.Context
import com.example.glmrootagent.core.glm.ChatMessage
import com.example.glmrootagent.ui.BubblePhase
import com.example.glmrootagent.ui.ChatBubble
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 多会话存储。一个会话一个 JSON 文件，另有一份索引记录顺序和当前会话。
 *
 * 写入策略：先写 .tmp 再 rename，进程被杀也不会留下半个文件；
 * 索引与正文分开写，索引损坏时能靠目录里的文件重建。
 */
class SessionStore(context: Context) {

    data class SessionMeta(
        val id: String,
        val title: String,
        val updatedAt: Long,
        val messageCount: Int
    )

    data class Snapshot(
        val bubbles: List<ChatBubble> = emptyList(),
        val history: List<ChatMessage> = emptyList()
    )

    private val root = File(context.filesDir, "sessions").apply { mkdirs() }
    private val indexFile = File(root, "index.json")

    init {
        migrateLegacy(context)
    }

    // ---------------- 索引 ----------------

    /** 标题或正文命中关键词。 */
    fun search(keyword: String): List<SessionMeta> {
        val q = keyword.trim()
        if (q.isBlank()) return list()
        val needle = q.lowercase()
        return list().filter { meta ->
            meta.title.lowercase().contains(needle) || runCatching {
                fileFor(meta.id).readText().lowercase().contains(needle)
            }.getOrDefault(false)
        }
    }

    private fun fileFor(id: String): File = File(root, "$id.json")

    fun list(): List<SessionMeta> {
        val ids = root.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json") && it.name != "index.json" }
            ?.map { it.nameWithoutExtension }
            .orEmpty()

        val titles = readIndex()
        return ids.mapNotNull { id ->
            val file = File(root, "$id.json")
            val rootJson = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return@mapNotNull null
            val messages = rootJson.optJSONArray("history")?.length() ?: 0
            SessionMeta(
                id = id,
                title = titles[id] ?: rootJson.optString("title").ifBlank { "未命名对话" },
                updatedAt = file.lastModified(),
                messageCount = messages
            )
        }.sortedByDescending { it.updatedAt }
    }

    fun create(title: String = "新对话"): String {
        val id = UUID.randomUUID().toString()
        save(id, Snapshot(), title)
        setCurrent(id)
        return id
    }

    fun rename(id: String, title: String) {
        val file = File(root, "$id.json")
        if (!file.exists()) return
        runCatching {
            val json = JSONObject(file.readText()).put("title", title)
            writeAtomic(file, json.toString())
        }
        updateIndexTitle(id, title)
    }

    fun delete(id: String) {
        runCatching { File(root, "$id.json").delete() }
        val current = currentId()
        if (current == id) {
            val next = list().firstOrNull()?.id
            if (next != null) setCurrent(next) else clearCurrent()
        }
    }

    // ---------------- 当前会话 ----------------

    fun currentId(): String? = readIndexFile().optString("current").ifBlank { null }

    fun setCurrent(id: String) {
        runCatching {
            val json = readIndexFile().put("current", id)
            writeAtomic(indexFile, json.toString())
        }
    }

    private fun clearCurrent() {
        runCatching {
            val json = readIndexFile()
            json.remove("current")
            writeAtomic(indexFile, json.toString())
        }
    }

    /** 首次进入或当前会话被删时，保证至少有一个会话可用。 */
    fun ensureCurrent(): String {
        val current = currentId()
        if (current != null && File(root, "$current.json").exists()) return current
        val existing = list().firstOrNull()
        if (existing != null) {
            setCurrent(existing.id)
            return existing.id
        }
        return create("新对话")
    }

    // ---------------- 正文 ----------------

    fun load(id: String): Snapshot {
        val file = File(root, "$id.json")
        if (!file.exists()) return Snapshot()
        return runCatching {
            val json = JSONObject(file.readText())
            Snapshot(
                bubbles = parseBubbles(json.optJSONArray("bubbles")),
                history = parseHistory(json.optJSONArray("history"))
            )
        }.getOrElse { Snapshot() }
    }

    fun save(id: String, snapshot: Snapshot, title: String? = null) {
        runCatching {
            val existing = runCatching {
                JSONObject(File(root, "$id.json").readText())
            }.getOrNull() ?: JSONObject()
            val json = JSONObject()
                .put("title", title ?: existing.optString("title").ifBlank { "新对话" })
                .put("updatedAt", System.currentTimeMillis())
                .put("bubbles", JSONArray().apply {
                    snapshot.bubbles.forEach { bubble ->
                        put(JSONObject().apply {
                            put("id", bubble.id)
                            put("role", bubble.role)
                            put("text", bubble.text)
                            put("phase", bubble.phase.name)
                            put("attachmentNames", JSONArray().apply {
                                bubble.attachmentNames.forEach { name -> put(name) }
                            })
                            put("imagePaths", JSONArray().apply {
                                bubble.imagePaths.forEach { path -> put(path) }
                            })
                        })
                    }
                })
                .put("history", JSONArray().apply {
                    snapshot.history.forEach { message ->
                        put(JSONObject().apply {
                            put("role", message.role)
                            put("content", message.content)
                        })
                    }
                })
            writeAtomic(File(root, "$id.json"), json.toString())
        }
    }

    /** 生成 Markdown，用于系统分享。 */
    fun exportMarkdown(id: String): String {
        val meta = list().firstOrNull { it.id == id }
        val snapshot = load(id)
        return buildString {
            appendLine("# ${meta?.title ?: "对话"}")
            appendLine()
            snapshot.bubbles.forEach { bubble ->
                val who = if (bubble.role == "user") "我" else "Agent"
                appendLine("**$who**：")
                appendLine()
                appendLine(bubble.text.ifBlank { "（空）" })
                appendLine()
            }
            appendLine("---")
            appendLine("导出自 GLM Root Agent")
        }
    }

    /** 全部对话拼成一份 Markdown，按更新时间倒序。 */
    fun exportAllMarkdown(): String {
        val metas = list()
        if (metas.isEmpty()) return "# GLM Root Agent 对话备份\n\n（还没有对话）"
        return metas.joinToString("\n\n") { exportMarkdown(it.id) }
    }

    // ---------------- 内部 ----------------

    private fun writeAtomic(file: File, content: String) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(content)
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            file.writeText(content)
            tmp.delete()
        }
    }

    private fun readIndexFile(): JSONObject =
        runCatching { JSONObject(indexFile.readText()) }.getOrDefault(JSONObject())

    private fun readIndex(): Map<String, String> {
        val json = readIndexFile().optJSONObject("titles") ?: return emptyMap()
        return json.keys().asSequence().associateWith { json.optString(it) }
    }

    private fun updateIndexTitle(id: String, title: String) {
        runCatching {
            val json = readIndexFile()
            val titles = json.optJSONObject("titles") ?: JSONObject()
            titles.put(id, title)
            json.put("titles", titles)
            writeAtomic(indexFile, json.toString())
        }
    }

    /** 把旧的单文件会话搬进新结构，只做一次。 */
    private fun migrateLegacy(context: Context) {
        val legacy = File(context.filesDir, "conversation.json")
        if (!legacy.exists() || indexFile.exists()) return
        runCatching {
            val old = JSONObject(legacy.readText())
            val bubbles = JSONArray()
            old.optJSONArray("bubbles")?.let { source ->
                for (i in 0 until source.length()) bubbles.put(source.opt(i))
            }
            val history = JSONArray()
            old.optJSONArray("history")?.let { source ->
                for (i in 0 until source.length()) history.put(source.opt(i))
            }
            if (bubbles.length() == 0) return@runCatching
            val id = UUID.randomUUID().toString()
            val json = JSONObject()
                .put("title", "迁移的对话")
                .put("updatedAt", System.currentTimeMillis())
                .put("bubbles", bubbles)
                .put("history", history)
            writeAtomic(File(root, "$id.json"), json.toString())
            val index = JSONObject()
                .put("current", id)
                .put("titles", JSONObject().put(id, "迁移的对话"))
            writeAtomic(indexFile, index.toString())
        }
    }

    private fun parseBubbles(array: JSONArray?): List<ChatBubble> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val text = obj.optString("text")
            val hasNames = (obj.optJSONArray("attachmentNames")?.length() ?: 0) > 0
            val hasImages = (obj.optJSONArray("imagePaths")?.length() ?: 0) > 0
            if (text.isBlank() && !hasNames && !hasImages) null
            else ChatBubble(
                id = obj.optString("id"),
                role = obj.optString("role", "assistant"),
                text = text,
                phase = runCatching {
                    BubblePhase.valueOf(obj.optString("phase", BubblePhase.Answer.name))
                }.getOrDefault(BubblePhase.Answer),
                attachmentNames = buildList {
                    obj.optJSONArray("attachmentNames")?.let { names ->
                        for (k in 0 until names.length()) add(names.optString(k))
                    }
                },
                imagePaths = buildList {
                    obj.optJSONArray("imagePaths")?.let { paths ->
                        for (k in 0 until paths.length()) add(paths.optString(k))
                    }
                }
            )
        }
    }

    private fun parseHistory(array: JSONArray?): List<ChatMessage> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            ChatMessage(role = obj.optString("role"), content = obj.optString("content"))
        }
    }
}