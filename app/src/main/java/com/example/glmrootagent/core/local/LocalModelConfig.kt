package com.example.glmrootagent.core.local

/**
 * 本地模型配置。模型 GGUF 与视觉投影器不打包进 APK，
 * 由用户下载后放到 App 私有目录或公共目录，在这里填写路径。
 *
 * 当前阶段：只落地配置、状态和引擎抽象；真正的 llama.cpp / MNN 推理 so
 * 需要在集成原生引擎后才能加载模型。
 */
data class LocalModelConfig(
    val llmGgufPath: String = "",
    val mmprojPath: String = "",
    val contextSize: Int = 4096,
    val threadCount: Int = 4,
    val gpuLayerCount: Int = 0,
    val temperature: Float = 0.7f
)

sealed class LocalModelState {
    object Idle : LocalModelState()
    object NotConfigured : LocalModelState()
    object Loading : LocalModelState()
    object Ready : LocalModelState()
    data class Error(val message: String) : LocalModelState()
}

/** 候选档位，供设置页展示；体积/内存依据各模型官方说明。 */
data class LocalModelPreset(
    val key: String,
    val label: String,
    val description: String,
    val downloadHint: String
)

object LocalModelCatalog {
    val presets = listOf(
        LocalModelPreset(
            key = "minicpm-v-4.6",
            label = "MiniCPM-V 4.6（1.3B · 视觉）",
            description = "约 1.6GB 下载，6GB 内存可跑；支持图片问答，速度优先",
            downloadHint = "需 LLM GGUF + mmproj-model-f16.gguf 两个文件"
        ),
        LocalModelPreset(
            key = "minicpm-v-4.0",
            label = "MiniCPM-V 4.0（4.1B · 视觉）",
            description = "约 2.9GB，质量更好但设备内存偏紧",
            downloadHint = "需 LLM GGUF + mmproj-model-f16.gguf 两个文件"
        ),
        LocalModelPreset(
            key = "text-only",
            label = "纯文字 GGUF（无视觉）",
            description = "仅文字对话，体积更小；图片不会被识别",
            downloadHint = "单个 LLM GGUF 即可"
        )
    )
}
