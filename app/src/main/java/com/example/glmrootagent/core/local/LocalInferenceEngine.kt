package com.example.glmrootagent.core.local

import com.example.glmrootagent.core.glm.ChatMessage
import com.example.glmrootagent.core.glm.GlmStreamResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * 本地推理引擎抽象。
 *
 * 第一版提供 [PlaceholderLocalEngine]：负责校验模型路径、给出明确状态，
 * 不执行真实推理。后续接入编译好的 llama.cpp / MNN JNI 后，
 * 替换 [generate] 里的实现即可，上层 ViewModel 不需要改动。
 */
interface LocalInferenceEngine {
    val state: LocalModelState
    fun load(config: LocalModelConfig)
    fun unload()
    fun generate(messages: List<ChatMessage>): Flow<GlmStreamResult>
}

class PlaceholderLocalEngine : LocalInferenceEngine {
    override var state: LocalModelState = LocalModelState.Idle
        private set

    override fun load(config: LocalModelConfig) {
        state = if (config.llmGgufPath.isBlank()) {
            LocalModelState.NotConfigured
        } else {
            // 路径存在性校验由文件服务补充；这里仅标记已加载意图。
            LocalModelState.Ready
        }
    }

    override fun unload() {
        state = LocalModelState.Idle
    }

    override fun generate(messages: List<ChatMessage>): Flow<GlmStreamResult> = flow {
        if (state !is LocalModelState.Ready) {
            emit(GlmStreamResult.Error("本地模型尚未加载：请先在设置里选择 GGUF 模型路径"))
            return@flow
        }
        emit(GlmStreamResult.Error("本地推理引擎未集成：当前包内只有配置骨架，需要编译原生推理库后才能离线生成回复"))
    }
}
