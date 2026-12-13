package com.example.glmrootagent.ui.chat

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.glmrootagent.core.agent.ContextWindow
import com.example.glmrootagent.core.glm.ApiProtocol
import com.example.glmrootagent.core.glm.AttachmentDigest
import com.example.glmrootagent.core.glm.ChatMessage
import com.example.glmrootagent.core.glm.GlmConfig
import com.example.glmrootagent.core.glm.GlmStreamResult
import com.example.glmrootagent.core.glm.LlmClientFactory
import com.example.glmrootagent.core.glm.MessageAttachment
import com.example.glmrootagent.core.local.LocalModelConfig
import com.example.glmrootagent.core.local.PlaceholderLocalEngine
import com.example.glmrootagent.core.memory.AgentMemoryStore
import com.example.glmrootagent.core.root.SukiSuRootHelper
import com.example.glmrootagent.core.settings.SessionStore
import com.example.glmrootagent.core.net.NetTrace
import com.example.glmrootagent.core.settings.SettingsStore
import com.example.glmrootagent.core.skill.SkillRepository
import com.example.glmrootagent.core.usage.UsageStore
import com.example.glmrootagent.core.tool.AgentToolExecutor
import com.example.glmrootagent.core.glm.ErrorHints
import com.example.glmrootagent.core.tool.ApprovalPolicy
import com.example.glmrootagent.core.tool.ApprovalRequest
import com.example.glmrootagent.core.tool.ToolInvocation
import com.example.glmrootagent.core.tool.ToolInvocationParser
import com.example.glmrootagent.core.tool.ToolRegistry
import com.example.glmrootagent.ui.BubblePhase
import com.example.glmrootagent.ui.ChatBubble
import com.example.glmrootagent.ui.ChatUiState
import com.example.glmrootagent.ui.StepState
import com.example.glmrootagent.ui.TaskStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * 发送模式，对齐 dsh-go 的 send mode：
 * 空闲时任何模式都是立即发送；运行中 STEER 会在下一步插进上下文，QUEUE 等本轮结束后自动发。
 */
enum class SendMode { AUTO, STEER, QUEUE }

class ChatViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = SettingsStore(app)
    private val sessions = SessionStore(app)
    private val rootHelper = SukiSuRootHelper()
    private val localEngine = PlaceholderLocalEngine()
    private val memory = AgentMemoryStore(app)
    private val skills = SkillRepository(app).also { it.ensureSeeded() }
    private val toolExecutor = AgentToolExecutor(app, memory, skills)
    private val usage = UsageStore(app)
    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val history = mutableListOf<ChatMessage>()
    private var currentSessionId: String = ""
    private var lastPersistAt = 0L

    private var runJob: Job? = null
    /** 插话：下一轮模型调用前注入。 */
    private val steerQueue = ArrayDeque<String>()
    /** 排队：本轮彻底结束后自动发送。 */
    private val queuedMessages = ArrayDeque<QueuedInput>()

    /** 审批闸门：循环挂起等用户点确认。 */
    private var approvalGate: CompletableDeferred<Boolean>? = null

    private data class QueuedInput(
        val text: String,
        val attachments: List<MessageAttachment>
    )

    private companion object {
        const val MAX_ATTACHMENT_BYTES = 40L * 1024L * 1024L
        const val MAX_TOOL_ROUNDS = 8

        const val STEP_UNDERSTAND = 0
        const val STEP_CONTEXT = 1
        const val STEP_MODEL = 2
        const val STEP_TOOL = 3
        const val STEP_DONE = 4
    }

    init {
        restoreSession(null)
        refreshRootStatus()
        refreshEngineLabel()
    }

    // ---------------- 会话 ----------------

    fun restoreSession(id: String?) {
        val target = id ?: sessions.ensureCurrent()
        currentSessionId = target
        val snapshot = sessions.load(target)
        history.clear()
        history.addAll(snapshot.history)
        steerQueue.clear()
        queuedMessages.clear()
        _uiState.value = _uiState.value.copy(
            messages = snapshot.bubbles,
            sessions = sessions.list(),
            currentSessionId = target,
            queuedCount = 0,
            steps = emptyList(),
            error = null,
            sending = false
        )
    }

    fun switchSession(id: String) {
        if (_uiState.value.sending) {
            toast("正在生成，先停止再切换会话")
            return
        }
        sessions.setCurrent(id)
        restoreSession(id)
    }

    fun newSession() {
        if (_uiState.value.sending) {
            toast("正在生成，先停止再新建会话")
            return
        }
        val id = sessions.create("新对话")
        restoreSession(id)
    }

    fun deleteSession(id: String) {
        if (_uiState.value.sending && id == currentSessionId) {
            toast("正在生成，先停止再删除")
            return
        }
        sessions.delete(id)
        if (id == currentSessionId) restoreSession(null)
        else _uiState.value = _uiState.value.copy(sessions = sessions.list())
    }

    fun renameSession(id: String, title: String) {
        val clean = title.trim().take(40)
        if (clean.isBlank()) return
        sessions.rename(id, clean)
        _uiState.value = _uiState.value.copy(sessions = sessions.list())
    }

    fun searchSessions(keyword: String) {
        val result = if (keyword.isBlank()) sessions.list() else sessions.search(keyword)
        _uiState.value = _uiState.value.copy(sessions = result)
    }

    fun exportCurrentSession(): String = sessions.exportMarkdown(currentSessionId)

    /** 把本机全部对话导出成一份 Markdown，用于备份/迁移。 */
    fun exportAllSessions(): String = sessions.exportAllMarkdown()

    fun clearConversation() {
        if (_uiState.value.sending) return
        history.clear()
        sessions.save(currentSessionId, SessionStore.Snapshot())
        runCatching {
            File(getApplication<Application>().filesDir, "attachments")
                .listFiles()?.forEach { it.delete() }
        }
        _uiState.value = _uiState.value.copy(
            messages = emptyList(),
            steps = emptyList(),
            error = null,
            sessions = sessions.list()
        )
    }

    // ---------------- 状态 ----------------

    fun refreshEngineLabel() {
        val label = if (settings.isCloudMode) {
            val model = settings.cloudModel.ifBlank { "未选模型" }
            val protocol = ApiProtocol.fromKey(settings.cloudProtocol).label
            "云端 · $protocol · $model"
        } else {
            "本地离线"
        }
        _uiState.value = _uiState.value.copy(engineLabel = label)
    }

    fun updateInput(value: String) {
        _uiState.value = _uiState.value.copy(input = value)
    }

    fun refreshRootStatus() {
        viewModelScope.launch {
            val status = rootHelper.status()
            _uiState.value = _uiState.value.copy(rootStatus = status)
        }
    }

    fun consumeToast() {
        _uiState.value = _uiState.value.copy(toast = null)
    }

    private fun toast(message: String) {
        _uiState.value = _uiState.value.copy(toast = message)
    }

    // ---------------- 附件 ----------------

    fun addAttachment(uri: Uri, displayName: String, mime: String) {
        viewModelScope.launch {
            val att = withContext(Dispatchers.IO) {
                runCatching {
                    val context = getApplication<Application>()
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArrayOutputStream()
                        val chunk = ByteArray(8192)
                        var read = input.read(chunk)
                        while (read > 0 && buffer.size() < MAX_ATTACHMENT_BYTES) {
                            buffer.write(chunk, 0, read)
                            read = input.read(chunk)
                        }
                        buffer.toByteArray()
                    }
                    val resolvedMime = resolveMime(context, uri, displayName, mime)
                    val localPath = if (bytes != null && resolvedMime.startsWith("image/")) {
                        runCatching {
                            val dir = File(context.filesDir, "attachments").apply { mkdirs() }
                            val target = File(dir, "${UUID.randomUUID()}.img")
                            target.writeBytes(bytes)
                            target.absolutePath
                        }.getOrNull()
                    } else null
                    MessageAttachment(
                        uri = uri.toString(),
                        displayName = displayName,
                        mime = resolvedMime,
                        bytes = bytes,
                        sizeBytes = bytes?.size?.toLong() ?: 0L,
                        localPath = localPath
                    )
                }.getOrNull()
            }
            if (att != null) {
                _uiState.value = _uiState.value.copy(
                    pendingAttachments = _uiState.value.pendingAttachments + att
                )
            }
        }
    }

    fun removeAttachment(index: Int) {
        val list = _uiState.value.pendingAttachments.toMutableList()
        list.removeAt(index)
        _uiState.value = _uiState.value.copy(pendingAttachments = list)
    }

    private fun resolveMime(
        context: Application,
        uri: Uri,
        displayName: String,
        fallback: String
    ): String {
        val fromResolver = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!fromResolver.isNullOrBlank() && fromResolver != "application/octet-stream") {
            return fromResolver
        }
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val byExt = when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "heic", "heif" -> "image/heic"
            else -> null
        }
        return byExt ?: fromResolver ?: fallback.ifBlank { "application/octet-stream" }
    }

    // ---------------- 发送 ----------------

    fun sendMessage(mode: SendMode = SendMode.AUTO) {
        val raw = _uiState.value.input.trim()
        if (raw.startsWith("/") && handleCommand(raw)) {
            _uiState.value = _uiState.value.copy(input = "")
            return
        }
        val text = raw
        val attachments = _uiState.value.pendingAttachments
        if (text.isEmpty() && attachments.isEmpty()) return

        val sending = _uiState.value.sending
        if (sending && mode == SendMode.QUEUE) {
            queuedMessages.addLast(QueuedInput(text, attachments))
            _uiState.value = _uiState.value.copy(
                input = "",
                pendingAttachments = emptyList(),
                queuedCount = queuedMessages.size
            )
            addBubble(
                ChatBubble(
                    id = UUID.randomUUID().toString(),
                    role = "assistant",
                    text = "已排队：${text.take(60)}" + if (text.length > 60) "…" else "",
                    phase = BubblePhase.Action
                )
            )
            return
        }
        if (sending) {
            if (text.isBlank()) {
                toast("插话只支持文字")
                return
            }
            steerQueue.addLast(text)
            _uiState.value = _uiState.value.copy(input = "", pendingAttachments = emptyList())
            addBubble(
                ChatBubble(
                    id = UUID.randomUUID().toString(),
                    role = "user",
                    text = "（插话）$text",
                    phase = BubblePhase.Answer
                )
            )
            return
        }

        if (settings.isCloudMode) {
            val missing = when {
                settings.cloudBaseUrl.isBlank() -> "请先在设置里填写接口地址"
                settings.cloudApiKey.isBlank() -> "请先在设置里填写 API Key"
                settings.cloudModel.isBlank() -> "请先在设置里选择或填写模型 ID"
                else -> null
            }
            if (missing != null) {
                _uiState.value = _uiState.value.copy(error = missing, input = "")
                return
            }
        } else if (settings.localLlmPath.isBlank()) {
            _uiState.value = _uiState.value.copy(
                error = "请先在设置里选择 GGUF 本地模型文件",
                input = ""
            )
            return
        }

        dispatchUserTurn(text, attachments)
    }

    /** 本地斜杠命令，不进模型。 */
    private fun handleCommand(raw: String): Boolean {
        val parts = raw.drop(1).trim().split(Regex("\\s+"), limit = 2)
        val name = parts.firstOrNull().orEmpty().lowercase()
        val arg = parts.getOrNull(1).orEmpty()
        when (name) {
            "new" -> { newSession(); return true }
            "clear" -> { clearConversation(); return true }
            "stop" -> { stopGeneration(); return true }
            "regen", "retry" -> { regenerate(); return true }
            "export" -> {
                val markdown = exportCurrentSession()
                val file = runCatching {
                    val dir = java.io.File(getApplication<Application>().getExternalFilesDir(null), "exports")
                        .apply { mkdirs() }
                    val target = java.io.File(dir, "chat-${System.currentTimeMillis()}.md")
                    target.writeText(markdown)
                    target
                }.getOrNull()
                toast(if (file != null) "已导出到 ${file.absolutePath}" else "导出失败")
                return true
            }
            "mem" -> {
                if (arg.isBlank()) toast("当前记忆 ${memory.read().length} 字")
                else { memory.append(arg); toast("已写入记忆") }
                return true
            }
            "skill" -> {
                if (arg.isBlank()) toast("技能：${skills.list().size} 个")
                else {
                    val found = skills.list().firstOrNull { it.name.contains(arg, true) }
                    toast(if (found == null) "没找到技能 $arg" else "技能 ${found.name}")
                }
                return true
            }
            "help" -> {
                addBubble(
                    ChatBubble(
                        id = UUID.randomUUID().toString(),
                        role = "assistant",
                        text = "本地命令：\n/new 新建会话\n/clear 清空当前\n/stop 停止生成\n" +
                            "/regen 重新生成\n/export 导出 Markdown\n/mem [内容] 查看或追加记忆\n" +
                            "/skill [关键词] 查看技能\n/help 本帮助",
                        phase = BubblePhase.Answer
                    )
                )
                return true
            }
            else -> return false
        }
    }

    /** 把一条用户输入正式送进模型，并启动 Agent 循环。 */
    private fun dispatchUserTurn(text: String, attachments: List<MessageAttachment>) {
        val userBubble = ChatBubble(
            id = UUID.randomUUID().toString(),
            role = "user",
            text = text,
            attachmentNames = attachments.map { it.displayName },
            imagePaths = attachments.filter { it.isImage }.mapNotNull { it.localPath }
        )
        val digests = attachments.mapIndexedNotNull { index, att ->
            if (att.isImage) null else AttachmentDigest.describe(index + 1, att)
        }
        val enrichedText = buildString {
            append(text)
            if (digests.isNotEmpty()) {
                append("\n\n【用户随消息附带以下文件，内容已读取】\n")
                digests.forEach { appendLine(it.trimEnd()) }
            } else if (attachments.any { !it.isImage }) {
                append("\n\n【提示：附件读取失败，只有文件名可用】")
            }
        }
        history.add(ChatMessage("user", enrichedText, attachments))

        val steps = listOf(
            TaskStep(UUID.randomUUID().toString(), "理解需求", StepState.Active),
            TaskStep(UUID.randomUUID().toString(), "准备上下文与附件", StepState.Pending),
            TaskStep(UUID.randomUUID().toString(), "调用模型生成回复", StepState.Pending),
            TaskStep(UUID.randomUUID().toString(), "执行工具调用", StepState.Pending),
            TaskStep(UUID.randomUUID().toString(), "整理结果", StepState.Pending)
        )
        _uiState.value = _uiState.value.copy(
            messages = _uiState.value.messages + userBubble,
            input = "",
            sending = true,
            error = null,
            pendingAttachments = emptyList(),
            steps = steps
        )
        persist(force = true)

        runJob = viewModelScope.launch { runAgentLoop() }
    }

    /** 停止本轮生成；已产出的内容保留。 */
    fun stopGeneration() {
        if (!_uiState.value.sending) return
        runJob?.cancel()
        runJob = null
        _uiState.value = _uiState.value.copy(
            sending = false,
            error = "已停止",
            steps = _uiState.value.steps.map {
                if (it.state == StepState.Active) it.copy(state = StepState.Failed) else it
            }
        )
        persist(force = true)
    }

    /** 重新生成：丢掉最后一条助手回复，再跑一次。 */
    fun regenerate() {
        if (_uiState.value.sending) return
        val bubbles = _uiState.value.messages.toMutableList()
        while (bubbles.isNotEmpty() && bubbles.last().role == "assistant") {
            bubbles.removeAt(bubbles.lastIndex)
        }
        if (bubbles.isEmpty()) {
            toast("没有可重新生成的内容")
            return
        }
        while (history.isNotEmpty() && history.last().role == "assistant") {
            history.removeAt(history.lastIndex)
        }
        _uiState.value = _uiState.value.copy(messages = bubbles, error = null, sending = true)
        persist(force = true)
        runJob = viewModelScope.launch { runAgentLoop() }
    }

    // ---------------- Agent 循环 ----------------

    private suspend fun runAgentLoop() {
        try {
            markStep(STEP_UNDERSTAND, StepState.Done)
            markStep(STEP_CONTEXT, StepState.Active)
            var lastActionKey: String? = null

            for (round in 0 until MAX_TOOL_ROUNDS) {
                val forceAnswer = round == MAX_TOOL_ROUNDS - 1
                drainSteering()
                compactIfNeeded()
                val assistantId = UUID.randomUUID().toString()
                val buffer = StringBuilder()
                markStep(STEP_CONTEXT, StepState.Done)
                markStep(STEP_MODEL, StepState.Active)

                val outcome = streamOnce(assistantId, buffer, forceAnswer)
                if (!outcome) return

                val reply = buffer.toString()
                if (reply.isNotBlank()) {
                    history.add(ChatMessage("assistant", reply))
                }

                val action = if (forceAnswer) null else ToolInvocationParser.parse(reply)
                if (action == null) {
                    finishTask()
                    return
                }

                markStep(STEP_MODEL, StepState.Done)
                markStep(STEP_TOOL, StepState.Active)

                if (action.key == lastActionKey) {
                    val note = "【提示】动作 ${action.name} 刚刚已经执行过，结果在上下文里。" +
                        "不要重复同一个调用，请直接给出结论；确实还需要别的工具再换一个。"
                    history.add(ChatMessage("user", note))
                    addBubble(
                        ChatBubble(
                            id = UUID.randomUUID().toString(),
                            role = "assistant",
                            text = "跳过重复调用：${action.name}",
                            phase = BubblePhase.Action
                        )
                    )
                    persist(force = true)
                } else {
                    val request = ApprovalPolicy.check(action)
                    if (request != null && !awaitApproval(request)) {
                        history.add(
                            ChatMessage(
                                "user",
                                "【用户拒绝】$action.name 未执行：${request.reason}\n" +
                                    "不要重试同一动作，换一种安全做法，或直接告诉用户你放弃了这一步。"
                            )
                        )
                        addBubble(
                            ChatBubble(
                                id = UUID.randomUUID().toString(),
                                role = "assistant",
                                text = "已取消：${request.detail.take(120)}",
                                phase = BubblePhase.Action
                            )
                        )
                        persist(force = true)
                        markStep(STEP_TOOL, StepState.Done)
                        markStep(STEP_MODEL, StepState.Active)
                        continue
                    }
                    executeAction(action)
                    lastActionKey = action.key
                }

                markStep(STEP_TOOL, StepState.Done)
                markStep(STEP_MODEL, StepState.Active)
            }

            finishTask(errorMessage = "工具调用轮数用尽，已停止")
        } catch (cancel: CancellationException) {
            persist(force = true)
            throw cancel
        } finally {
            runJob = null
        }
    }

    /** 把插话塞进上下文，作为本轮内的用户补充。 */
    private fun drainSteering() {
        while (steerQueue.isNotEmpty()) {
            val text = steerQueue.removeFirst()
            history.add(
                ChatMessage(
                    "user",
                    "【用户插话，优先级高于原任务】$text\n如果它改变了目标，就以它为准；不要反问，直接执行。"
                )
            )
        }
    }

    private fun finishTask(errorMessage: String? = null) {
        markStep(STEP_MODEL, StepState.Done)
        markStep(STEP_TOOL, StepState.Done)
        markStep(STEP_DONE, StepState.Done)
        _uiState.value = _uiState.value.copy(sending = false, error = errorMessage)
        persist(force = true)

        val next = queuedMessages.removeFirstOrNull()
        if (next != null) {
            _uiState.value = _uiState.value.copy(queuedCount = queuedMessages.size)
            dispatchUserTurn(next.text, next.attachments)
        }
    }

    /** 把一段流灌进气泡，返回错误文本（null 表示这段没有出错）。 */
    private suspend fun pump(
        stream: Flow<GlmStreamResult>,
        assistantId: String,
        buffer: StringBuilder,
        startedAt: Long = System.currentTimeMillis(),
        streamed: Boolean = settings.streamEnabled
    ): String? {
        var errorMessage: String? = null
        var firstAt = 0L
        try {
            stream.collect { result ->
                when (result) {
                    is GlmStreamResult.TextDelta -> {
                        if (firstAt == 0L) {
                            firstAt = System.currentTimeMillis()
                            NetTrace.record("首字 ${firstAt - startedAt}ms · ${settings.cloudModel} · 流式=$streamed")
                        }
                        buffer.append(result.text)
                        replaceAssistant(assistantId, visibleText(buffer), BubblePhase.Thinking)
                        persist(force = false)
                    }
                    is GlmStreamResult.ToolCallReady -> {
                        replaceAssistant(
                            assistantId,
                            visibleText(buffer) + "\n[工具调用: ${result.call.name}]",
                            BubblePhase.Action
                        )
                        persist(force = false)
                    }
                    is GlmStreamResult.Done -> Unit
                    is GlmStreamResult.Error -> errorMessage = ErrorHints.explain(result.message)
                }
            }
        } catch (cancel: CancellationException) {
            if (buffer.isNotBlank()) {
                history.add(ChatMessage("assistant", "$buffer\n[本段回复被用户停止]"))
                replaceAssistant(assistantId, visibleText(buffer), BubblePhase.Result)
            }
            throw cancel
        } catch (e: Throwable) {
            errorMessage = ErrorHints.explain(e)
        }
        val cost = System.currentTimeMillis() - startedAt
        NetTrace.record(
            (if (errorMessage == null) "完成" else "失败") + " 总耗时 ${cost}ms · ${buffer.length}字 · ${settings.cloudModel}"
        )
        return errorMessage
    }

    private suspend fun streamOnce(
        assistantId: String,
        buffer: StringBuilder,
        forceAnswer: Boolean = false
    ): Boolean {
        val systemContent = buildString {
            append(settings.systemPrompt)
            append("\n\n")
            append(ToolRegistry.instructions(toolExecutor.hasRoot()))
            val memo = memory.promptBlock()
            if (memo.isNotBlank()) {
                append("\n\n")
                append(memo)
            }
            val skillIndex = skills.promptIndex()
            if (skillIndex.isNotBlank()) {
                append("\n\n")
                append(skillIndex)
            }
            if (forceAnswer) {
                append("\n\n【最后一步】现在不要再输出任何 JSON 工具请求，直接基于已经拿到的工具结果给出最终回答。")
            }
        }
        val requestMessages = listOf(ChatMessage("system", systemContent)) + history
        val startedAt = System.currentTimeMillis()
        val promptChars = requestMessages.joinToString("") { it.content }.length
        NetTrace.record(
            "请求 ${settings.cloudModel} · 流式=${settings.streamEnabled} · 提示 ${promptChars}字 · ${requestMessages.size}条"
        )
        val stream: Flow<GlmStreamResult> = if (settings.isCloudMode) {
            LlmClientFactory.create(
                ApiProtocol.fromKey(settings.cloudProtocol),
                GlmConfig(
                    baseUrl = settings.cloudBaseUrl,
                    apiKey = settings.cloudApiKey,
                    model = settings.cloudModel,
                    systemPrompt = settings.systemPrompt,
                    temperature = settings.temperature,
                    maxTokens = settings.maxTokens,
                    stream = settings.streamEnabled
                )
            ).chat(requestMessages, emptyList())
        } else {
            localEngine.load(
                LocalModelConfig(
                    llmGgufPath = settings.localLlmPath,
                    mmprojPath = settings.localMmprojPath
                )
            )
            localEngine.generate(requestMessages)
        }

        var errorMessage = pump(stream, assistantId, buffer, startedAt, settings.streamEnabled)

        // 流式没有被服务端支持（很多中转收到 stream 就断连）时，自动用非流式重试一次。
        // 只在「一个字都没收到」时重试，避免把已经显示了一半的回复推翻重来。
        if (errorMessage != null && buffer.isEmpty() && settings.isCloudMode && settings.streamEnabled) {
            val retry = LlmClientFactory.create(
                ApiProtocol.fromKey(settings.cloudProtocol),
                GlmConfig(
                    baseUrl = settings.cloudBaseUrl,
                    apiKey = settings.cloudApiKey,
                    model = settings.cloudModel,
                    systemPrompt = settings.systemPrompt,
                    temperature = settings.temperature,
                    maxTokens = settings.maxTokens,
                    stream = false
                )
            ).chat(requestMessages, emptyList())
            errorMessage = pump(retry, assistantId, buffer, startedAt, false)
        }

        // 断流续写：已经出了一半内容才断，就带着半截回复让对方接着写，别让用户重发
        if (errorMessage != null && buffer.isNotBlank() && settings.isCloudMode) {
            NetTrace.record("断流续写 · ${settings.cloudModel} · 已有 ${buffer.length} 字")
            val contMessages = requestMessages +
                ChatMessage("assistant", buffer.toString()) +
                ChatMessage(
                    "user",
                    "（上一段回复在传输中被截断。请紧接上文继续输出，不要重复已经写过的内容，不要重新调用工具，也不要解释发生了什么。）"
                )
            val retry = LlmClientFactory.create(
                ApiProtocol.fromKey(settings.cloudProtocol),
                GlmConfig(
                    baseUrl = settings.cloudBaseUrl,
                    apiKey = settings.cloudApiKey,
                    model = settings.cloudModel,
                    systemPrompt = settings.systemPrompt,
                    temperature = settings.temperature,
                    maxTokens = settings.maxTokens,
                    stream = false
                )
            ).chat(contMessages, emptyList())
            errorMessage = pump(retry, assistantId, buffer, startedAt, false)
        }

        // 502/503 是对方后端暂时不可用，隔两秒自动再试一次，别让用户手动重发
        if (errorMessage != null && buffer.isEmpty() && settings.isCloudMode &&
            (errorMessage.contains("HTTP 503") || errorMessage.contains("HTTP 502")) &&
            !errorMessage.contains("排队", ignoreCase = false) &&
            !errorMessage.contains("Overloaded", ignoreCase = true) &&
            !errorMessage.contains("queue max_wait", ignoreCase = true)
        ) {
            delay(2000)
            val retry = LlmClientFactory.create(
                ApiProtocol.fromKey(settings.cloudProtocol),
                GlmConfig(
                    baseUrl = settings.cloudBaseUrl,
                    apiKey = settings.cloudApiKey,
                    model = settings.cloudModel,
                    systemPrompt = settings.systemPrompt,
                    temperature = settings.temperature,
                    maxTokens = settings.maxTokens,
                    stream = false
                )
            ).chat(requestMessages, emptyList())
            errorMessage = pump(retry, assistantId, buffer, startedAt, false)
        }

        recordUsage(startedAt, promptChars, buffer.toString(), errorMessage == null && buffer.isNotBlank())
        val err = errorMessage
        if (err != null) {
            finishInterrupted(assistantId, buffer, err)
            return false
        }
        if (buffer.isBlank()) {
            finishInterrupted(assistantId, buffer, "模型没有返回任何内容")
            return false
        }
        replaceAssistant(assistantId, visibleText(buffer).ifBlank { "（本轮只发起了工具调用）" }, BubblePhase.Result)
        persist(force = true)
        return true
    }

    private fun recordUsage(startedAt: Long, promptChars: Int, completion: String, ok: Boolean) {
        runCatching {
            val protocol = if (settings.isCloudMode) settings.cloudProtocol else "local"
            val model = if (settings.isCloudMode) settings.cloudModel else (settings.localLlmPath.substringAfterLast('/'))
            usage.append(
                UsageStore.Record(
                    at = System.currentTimeMillis(),
                    kind = "chat",
                    model = model,
                    protocol = protocol,
                    promptTokens = usage.estimateTokensFromChars(promptChars),
                    completionTokens = usage.estimateTokens(completion),
                    millis = System.currentTimeMillis() - startedAt,
                    ok = ok,
                    estimated = true
                )
            )
        }
    }

    private fun visibleText(buffer: StringBuilder): String {
        val stripped = ToolInvocationParser.stripToolBlocks(buffer.toString())
        return stripped.ifBlank { if (buffer.isNotEmpty()) "…" else "" }
    }

    private suspend fun executeAction(action: ToolInvocation) {
        val brief = describeInvocation(action)
        val actionBubbleId = addBubble(
            ChatBubble(
                id = UUID.randomUUID().toString(),
                role = "assistant",
                text = "执行 $brief",
                phase = BubblePhase.Action
            )
        )

        val result = if (action.name == "subagent") runSubAgents(action) else toolExecutor.execute(action)
        val preview = result.detail.lineSequence().take(8).joinToString("\n").take(500)
        replaceBubble(
            actionBubbleId,
            ChatBubble(
                id = actionBubbleId,
                role = "assistant",
                text = "执行 $brief\n→ ${result.summary}" +
                    if (preview.isNotBlank()) "\n\n$preview" else "",
                phase = BubblePhase.Action
            )
        )

        val resultText = if (result.ok) result.detail else "执行失败：${result.detail}"
        history.add(
            ChatMessage(
                "user",
                "【工具执行结果】tool=${action.name}\n$resultText\n\n" +
                    "请基于以上真实结果回答用户。还需要别的动作就再发一个 JSON 块；" +
                    "信息够了就直接给结论，不要再输出 JSON。"
            )
        )
        persist(force = true)
    }

    private fun describeInvocation(action: ToolInvocation): String = when (action.name) {
        "shell" -> "shell · ${action.string("command") ?: ""}".take(90)
        "list", "read", "stat", "find" -> "${action.name} · ${action.string("path") ?: ""}"
        "app_launch", "app_stop", "app_enable", "app_info" -> "${action.name} · ${action.string("package") ?: ""}"
        "skill_read" -> "skill_read · ${action.string("name") ?: ""}"
        "subagent" -> "subagent · 并行 ${subTaskList(action).size} 个子任务"
        "fetch_url" -> "fetch_url · ${action.string("url") ?: ""}".take(90)
        else -> action.name
    }

    // ---------------- 审批 ----------------

    /** 挂起当前循环，等用户在界面上点「允许」或「拒绝」；超时视为拒绝。 */
    private suspend fun awaitApproval(request: ApprovalRequest): Boolean {
        val gate = CompletableDeferred<Boolean>()
        approvalGate = gate
        _uiState.value = _uiState.value.copy(
            approval = com.example.glmrootagent.ui.PendingApproval(
                tool = request.tool,
                reason = request.reason,
                detail = request.detail
            )
        )
        val approved = try {
            withTimeoutOrNull(180_000L) { gate.await() } ?: false
        } finally {
            approvalGate = null
            _uiState.value = _uiState.value.copy(approval = null)
        }
        return approved
    }

    fun resolveApproval(approved: Boolean) {
        approvalGate?.complete(approved)
    }

    // ---------------- 上下文压缩 ----------------

    private suspend fun compactIfNeeded() {
        val tokens = ContextWindow.estimate(history)
        _uiState.value = _uiState.value.copy(contextTokens = tokens)
        if (!ContextWindow.shouldCompact(tokens) || history.size < 12) return

        val keep = history.takeLast(8)
        val older = history.dropLast(8)
        if (older.none { it.role == "user" || it.role == "assistant" }) return

        val transcript = buildString {
            older.forEach { msg ->
                append(if (msg.role == "user") "用户：" else "助手：")
                append(msg.content.take(3000))
                appendLine()
            }
        }
        val existing = history.firstOrNull { it.content.startsWith("【更早对话的压缩摘要】") }
            ?.content
        val summary = complete(
            system = ContextWindow.summaryInstruction(existing),
            messages = listOf(ChatMessage("user", transcript.take(24000)))
        )
        if (summary.isBlank()) return

        history.clear()
        history.add(
            ChatMessage(
                "user",
                "【更早对话的压缩摘要，供你继续工作，不要向用户复述】\n" + summary.take(6000)
            )
        )
        history.add(ChatMessage("assistant", "收到，我会基于这份摘要继续。"))
        history.addAll(keep)
        addBubble(
            ChatBubble(
                id = UUID.randomUUID().toString(),
                role = "assistant",
                text = "上下文较长，已压缩为摘要（保留最近 8 条）",
                phase = BubblePhase.Action
            )
        )
        _uiState.value = _uiState.value.copy(contextTokens = ContextWindow.estimate(history))
        persist(force = true)
    }

    /** 一次性（非流式）取完整回复，用于压缩与内部判断。 */
    private suspend fun complete(system: String, messages: List<ChatMessage>): String =
        withContext(Dispatchers.IO) {
            if (!settings.isCloudMode) return@withContext ""
            val buffer = StringBuilder()
            runCatching {
                LlmClientFactory.create(
                    ApiProtocol.fromKey(settings.cloudProtocol),
                    GlmConfig(
                        baseUrl = settings.cloudBaseUrl,
                        apiKey = settings.cloudApiKey,
                        model = settings.cloudModel,
                        systemPrompt = system,
                        temperature = 0.2f,
                        maxTokens = 2048,
                        stream = false
                    )
                ).chat(listOf(ChatMessage("system", system)) + messages, emptyList())
                    .collect { chunk ->
                        when (chunk) {
                            is GlmStreamResult.TextDelta -> buffer.append(chunk.text)
                            else -> Unit
                        }
                    }
            }
            buffer.toString().trim()
        }

    // ---------------- 子 Agent ----------------

    /** 子 Agent 只能用只读工具，避免并发改文件互相踩。 */
    private val readOnlyToolNames = setOf(
        "list", "read", "stat", "find", "device_info", "app_list", "app_info",
        "skill_list", "skill_read", "memory_read", "fetch_url"
    )

    private fun subTaskList(action: ToolInvocation): List<String> {
        val tasks = mutableListOf<String>()
        action.args.optJSONArray("tasks")?.let { arr ->
            for (i in 0 until arr.length()) tasks.add(arr.optString(i))
        }
        action.string("task")?.let { tasks.add(it) }
        return tasks.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(3)
    }

    private suspend fun runSubAgents(action: ToolInvocation): AgentToolExecutor.ToolResult {
        val tasks = subTaskList(action)
        if (tasks.isEmpty()) {
            return AgentToolExecutor.ToolResult(false, "缺少子任务", "subagent 需要 task 或 tasks。")
        }
        val results = coroutineScope {
            tasks.map { task ->
                async(Dispatchers.IO) { task to runSingleSubAgent(task) }
            }.awaitAll()
        }
        val detail = results.joinToString("\n\n") { (task, output) ->
            "【子任务】$task\n【结果】$output"
        }
        return AgentToolExecutor.ToolResult(
            true,
            "并行完成 ${tasks.size} 个子任务",
            detail.take(12000)
        )
    }

    private suspend fun runSingleSubAgent(task: String): String {
        val protocol = ApiProtocol.fromKey(settings.cloudProtocol)
        val config = GlmConfig(
            baseUrl = settings.cloudBaseUrl,
            apiKey = settings.cloudApiKey,
            model = settings.cloudModel,
            systemPrompt = settings.systemPrompt,
            temperature = settings.temperature,
            maxTokens = settings.maxTokens,
            stream = false
        )
        val system = buildString {
            append(settings.systemPrompt)
            append("\n\n你是子 Agent，只负责下面这一件事，不要反问用户，也不要提及自己是子 Agent。")
            append("\n\n")
            append(ToolRegistry.instructions(false))
            append("\n\n你只能使用只读工具；拿到足够信息立刻给结论，不要输出多余 JSON。")
        }
        val history = mutableListOf(ChatMessage("user", task))

        repeat(4) {
            val buffer = StringBuilder()
            var error: String? = null
            LlmClientFactory.create(protocol, config)
                .chat(listOf(ChatMessage("system", system)) + history, emptyList())
                .collect { chunk ->
                    when (chunk) {
                        is GlmStreamResult.TextDelta -> buffer.append(chunk.text)
                        is GlmStreamResult.Error -> error = ErrorHints.explain(chunk.message)
                        else -> Unit
                    }
                }
            error?.let { return "子任务失败：$it" }
            val reply = buffer.toString()
            if (reply.isBlank()) return "（没有产出）"
            history.add(ChatMessage("assistant", reply))

            val call = ToolInvocationParser.parse(reply) ?: return ToolInvocationParser
                .stripToolBlocks(reply).ifBlank { reply }

            if (call.name !in readOnlyToolNames) {
                history.add(
                    ChatMessage(
                        "user",
                        "子 Agent 只能使用只读工具，${call.name} 不被允许。换只读方式，或直接给结论。"
                    )
                )
                return@repeat
            }
            val result = toolExecutor.execute(call)
            history.add(
                ChatMessage(
                    "user",
                    "【工具执行结果】tool=${call.name}\n${result.detail.take(6000)}\n\n请继续；信息够了就给结论。"
                )
            )
        }

        val last = history.lastOrNull { it.role == "assistant" }?.content.orEmpty()
        return ToolInvocationParser.stripToolBlocks(last).ifBlank { "（达到轮数上限，未给出结论）" }
    }

    // ---------------- 收尾与持久化 ----------------

    /** 流异常终止时收尾：把已生成的部分存进气泡和历史，标记为中断。 */
    private fun finishInterrupted(
        assistantId: String,
        assistantText: StringBuilder,
        reason: String
    ) {
        val partial = assistantText.toString()
        // 错误原因单独放在 error 字段里由界面红字展示，气泡不再重复一遍
        val shown = partial.ifBlank { "（未收到回复）" }
        if (partial.isNotBlank()) {
            history.add(ChatMessage("assistant", "$partial\n[本段回复因故中断，可能不完整]"))
        }
        replaceAssistant(assistantId, shown, BubblePhase.Result)
        _uiState.value = _uiState.value.copy(
            sending = false,
            error = reason,
            steps = _uiState.value.steps.map {
                if (it.state == StepState.Active) it.copy(state = StepState.Failed) else it
            }
        )
        persist(force = true)
    }

    private fun addBubble(bubble: ChatBubble): String {
        _uiState.value = _uiState.value.copy(messages = _uiState.value.messages + bubble)
        return bubble.id
    }

    private fun replaceBubble(id: String, bubble: ChatBubble) {
        _uiState.value = _uiState.value.copy(
            messages = _uiState.value.messages.map { if (it.id == id) bubble else it }
        )
    }

    private fun persist(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPersistAt < 400L) return
        lastPersistAt = now
        val title = autoTitle()
        sessions.save(
            currentSessionId,
            SessionStore.Snapshot(
                bubbles = _uiState.value.messages,
                history = history.map { ChatMessage(it.role, it.content) }
            ),
            title
        )
        if (force) {
            _uiState.value = _uiState.value.copy(sessions = sessions.list())
        }
    }

    /** 第一条用户消息自动成为会话标题，已经有了就不动。 */
    private fun autoTitle(): String? {
        val meta = sessions.list().firstOrNull { it.id == currentSessionId } ?: return null
        if (meta.title.isNotBlank() && meta.title != "新对话" && meta.title != "未命名对话") {
            return meta.title
        }
        val firstUser = _uiState.value.messages.firstOrNull { it.role == "user" }?.text ?: return null
        return firstUser.replace(Regex("\\s+"), " ").trim().take(18).ifBlank { "新对话" }
    }

    private fun markStep(index: Int, state: StepState) {
        val steps = _uiState.value.steps.toMutableList()
        if (index in steps.indices) {
            steps[index] = steps[index].copy(state = state)
            _uiState.value = _uiState.value.copy(steps = steps)
        }
    }

    private fun replaceAssistant(id: String, text: String, phase: BubblePhase) {
        val current = _uiState.value.messages
        val replaced = if (current.any { it.id == id }) {
            current.map { if (it.id == id) it.copy(text = text, phase = phase) else it }
        } else {
            current + ChatBubble(id, "assistant", text, phase = phase)
        }
        _uiState.value = _uiState.value.copy(messages = replaced)
    }
}
