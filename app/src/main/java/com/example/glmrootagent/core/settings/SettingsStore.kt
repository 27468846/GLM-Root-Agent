package com.example.glmrootagent.core.settings

import android.content.Context
import com.example.glmrootagent.ui.DEFAULT_SYSTEM_PROMPT

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("glm_root_agent_settings", Context.MODE_PRIVATE)

    var systemPrompt: String
        get() = prefs.getString("system_prompt", DEFAULT_SYSTEM_PROMPT) ?: DEFAULT_SYSTEM_PROMPT
        set(value) = prefs.edit().putString("system_prompt", value).apply()

    /** 运行模式：cloud = 云端 OpenAI 兼容接口；local = 手机本地 GGUF。 */
    var runMode: String
        get() = prefs.getString("run_mode", MODE_LOCAL) ?: MODE_LOCAL
        set(value) = prefs.edit().putString("run_mode", value).apply()

    /** 接入协议：openai / anthropic / gemini，见 ApiProtocol。 */
    var cloudProtocol: String
        get() = prefs.getString("cloud_protocol", "openai").orEmpty()
        set(value) = prefs.edit().putString("cloud_protocol", value).apply()

    var cloudBaseUrl: String
        get() = prefs.getString("cloud_base_url", "").orEmpty()
        set(value) = prefs.edit().putString("cloud_base_url", value.trim()).apply()

    var cloudApiKey: String
        get() = prefs.getString("cloud_api_key", "").orEmpty()
        set(value) = prefs.edit().putString("cloud_api_key", value.trim()).apply()

    var cloudModel: String
        get() = prefs.getString("cloud_model", "").orEmpty()
        set(value) = prefs.edit().putString("cloud_model", value.trim()).apply()

    /** 采样温度，0 更稳定，1 更发散。 */
    var temperature: Float
        get() = prefs.getFloat("temperature", 0.7f)
        set(value) = prefs.edit().putFloat("temperature", value.coerceIn(0f, 2f)).apply()

    /** 单次回复上限 token。 */
    var maxTokens: Int
        get() = prefs.getInt("max_tokens", 8192)
        set(value) = prefs.edit().putInt("max_tokens", value.coerceIn(256, 65536)).apply()

    /** 流式输出。默认关：部分中转接口收到 stream=true 会直接断连。 */
    var streamEnabled: Boolean
        get() = prefs.getBoolean("stream_enabled", false)
        set(value) = prefs.edit().putBoolean("stream_enabled", value).apply()

    var localLlmPath: String
        get() = prefs.getString("local_llm_path", "").orEmpty()
        set(value) = prefs.edit().putString("local_llm_path", value.trim()).apply()

    var localMmprojPath: String
        get() = prefs.getString("local_mmproj_path", "").orEmpty()
        set(value) = prefs.edit().putString("local_mmproj_path", value.trim()).apply()

    val isCloudMode: Boolean get() = runMode == MODE_CLOUD

    companion object {
        const val MODE_CLOUD = "cloud"
        const val MODE_LOCAL = "local"
    }
}
