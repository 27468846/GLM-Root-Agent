package com.example.glmrootagent.core.settings

import android.content.Context
import com.example.glmrootagent.core.glm.ChatMessage
import com.example.glmrootagent.ui.BubblePhase
import com.example.glmrootagent.ui.ChatBubble
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 会话落盘：把气泡和模型上下文一起写进 filesDir，
 * 进程被杀、切后台、断网重进都能接着看之前的聊天。
 * 采用临时文件 + rename，避免写到一半被杀导致文件损坏。
 */
class ConversationStore(context: Context) {

    private val file = File(context.filesDir, "conversation.json")
    private val tmpFile = File(context.filesDir, "conversation.tmp")

    data class Snapshot(
        val bubbles: List<ChatBubble> = emptyList(),
        val history: List<ChatMessage> = emptyList()
    )

    fun load(): Snapshot {
        if (!file.exists()) return Snapshot()
        return runCatching {
            val root = JSONObject(file.readText())
            Snapshot(
                bubbles = parseBubbles(root.optJSONArray("bubbles")),
                history = parseHistory(root.optJSONArray("history"))
            )
        }.getOrElse { Snapshot() }
    }

    fun save(snapshot: Snapshot) {
        runCatching {
            val root = JSONObject()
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
            tmpFile.writeText(root.toString())
            if (file.exists()) file.delete()
            tmpFile.renameTo(file)
        }
    }

    fun clear() {
        runCatching {
            if (file.exists()) file.delete()
            if (tmpFile.exists()) tmpFile.delete()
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
            val content = obj.optString("content")
            ChatMessage(role = obj.optString("role"), content = content)
        }
    }
}
