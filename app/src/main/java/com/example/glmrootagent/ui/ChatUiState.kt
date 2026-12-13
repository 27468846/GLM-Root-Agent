package com.example.glmrootagent.ui

import com.example.glmrootagent.core.agent.AgentToolCall
import com.example.glmrootagent.core.file.FileNode
import com.example.glmrootagent.core.file.PatchPreview
import com.example.glmrootagent.core.glm.MessageAttachment
import com.example.glmrootagent.core.root.RootStatus
import com.example.glmrootagent.core.settings.SessionStore

data class TaskStep(
    val id: String,
    val title: String,
    val state: StepState = StepState.Pending
)

enum class StepState { Pending, Active, Done, Failed }

data class PendingApproval(
    val tool: String,
    val reason: String,
    val detail: String
)

data class ChatUiState(
    val messages: List<ChatBubble> = emptyList(),
    val sessions: List<SessionStore.SessionMeta> = emptyList(),
    val currentSessionId: String = "",
    val queuedCount: Int = 0,
    val toast: String? = null,
    val approval: PendingApproval? = null,
    val contextTokens: Int = 0,
    val input: String = "",
    val sending: Boolean = false,
    val rootStatus: RootStatus? = null,
    val files: List<FileNode> = emptyList(),
    val pendingPatch: PatchPreview? = null,
    val pendingTool: AgentToolCall? = null,
    val error: String? = null,
    val pendingAttachments: List<MessageAttachment> = emptyList(),
    val steps: List<TaskStep> = emptyList(),
    val engineLabel: String = "本地离线"
)

data class ChatBubble(
    val id: String,
    val role: String,
    val text: String,
    val toolLabel: String? = null,
    val attachmentNames: List<String> = emptyList(),
    val phase: BubblePhase = BubblePhase.Answer,
    /** 用户发送的图片，存的是 App 私有目录里的绝对路径，用于缩略图和点开查看。 */
    val imagePaths: List<String> = emptyList()
)

enum class BubblePhase { Answer, Thinking, Action, Result }

data class DirectoryUiState(
    val roots: List<String> = emptyList(),
    val files: List<FileNode> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

data class SettingsUiState(
    val baseUrl: String = "https://open.bigmodel.cn/api/paas/v4/",
    val apiKey: String = "",
    val model: String = "glm-5-turbo",
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val saveSuccess: Boolean = false
)

val DEFAULT_SYSTEM_PROMPT = """
你是一个运行在安卓手机上的本地 Agent，说话简洁、直接给结论。
你能通过工具真正操作这台手机：读写文件、执行 shell（有 Root 时以 root 身份）、查设备信息、
管应用、开系统设置、设闹钟、读写剪贴板、维护长期记忆和技能。
动作由 App 代你执行，执行结果会真实回传。拿不到的内容就如实说明，不要编造。
""".trimIndent()
