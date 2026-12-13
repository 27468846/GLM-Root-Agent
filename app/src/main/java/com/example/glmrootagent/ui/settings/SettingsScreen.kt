package com.example.glmrootagent.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.glmrootagent.core.agent.ProviderCatalog
import com.example.glmrootagent.core.glm.ApiProtocol
import com.example.glmrootagent.core.backup.DataBackup
import com.example.glmrootagent.core.glm.ConnectionProbe
import com.example.glmrootagent.core.glm.GlmConfig
import com.example.glmrootagent.core.glm.ModelListClient
import com.example.glmrootagent.core.net.NetTrace
import com.example.glmrootagent.core.memory.AgentMemoryStore
import com.example.glmrootagent.core.root.SukiSuRootHelper
import com.example.glmrootagent.core.settings.SettingsStore
import com.example.glmrootagent.core.skill.SkillRepository
import com.example.glmrootagent.ui.Accent
import com.example.glmrootagent.ui.BgElevated
import com.example.glmrootagent.ui.BorderSoft
import com.example.glmrootagent.ui.Danger
import com.example.glmrootagent.ui.Success
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(store: SettingsStore, onBack: () -> Unit = {}) {
    var runMode by remember { mutableStateOf(store.runMode) }
    var baseUrl by remember { mutableStateOf(store.cloudBaseUrl) }
    var protocolKey by remember { mutableStateOf(store.cloudProtocol) }
    var apiKey by remember { mutableStateOf(store.cloudApiKey) }
    var model by remember { mutableStateOf(store.cloudModel) }
    var keyVisible by remember { mutableStateOf(false) }

    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var fetching by remember { mutableStateOf(false) }
    var fetchMessage by remember { mutableStateOf<String?>(null) }
    var fetchFailed by remember { mutableStateOf(false) }

    var probing by remember { mutableStateOf(false) }
    var probeMessage by remember { mutableStateOf<String?>(null) }
    var probeOk by remember { mutableStateOf(false) }
    var sweepRunning by remember { mutableStateOf(false) }
    var sweepResults by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    var localLlm by remember { mutableStateOf(store.localLlmPath) }
    var localMmproj by remember { mutableStateOf(store.localMmprojPath) }
    var systemPrompt by remember { mutableStateOf(store.systemPrompt) }
    var temperature by remember { mutableStateOf(store.temperature) }
    var maxTokensText by remember { mutableStateOf(store.maxTokens.toString()) }
    var streamEnabled by remember { mutableStateOf(store.streamEnabled) }
    var saved by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val modelListClient = remember { ModelListClient() }

    val pickLlm = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { localLlm = it.toString(); saved = false }
    }
    val pickMmproj = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { localMmproj = it.toString(); saved = false }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 24.sp,
                modifier = Modifier
                    .clickable { onBack() }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "设置",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(18.dp))

        Text("运行模式", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "云端模式走 OpenAI 兼容接口，任何厂商都能用；本地模式完全离线，用手机上的 GGUF 模型。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModePill("云端 API", runMode == SettingsStore.MODE_CLOUD, Modifier.weight(1f)) {
                runMode = SettingsStore.MODE_CLOUD
                saved = false
            }
            ModePill("本地离线", runMode == SettingsStore.MODE_LOCAL, Modifier.weight(1f)) {
                runMode = SettingsStore.MODE_LOCAL
                saved = false
            }
        }

        Spacer(Modifier.height(20.dp))

        if (runMode == SettingsStore.MODE_CLOUD) {
            Text("接口与凭据", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "先选厂商带出接口地址，或直接填自己的兼容端点；然后填 Key，点「获取模型列表」让 App 自动拉取可用模型。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(10.dp))
            ProviderCatalog.presets.chunked(4).forEachIndexed { rowIndex, rowPresets ->
                if (rowIndex > 0) Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowPresets.forEach { preset ->
                        PresetChip(shortLabel(preset.key), Modifier.weight(1f)) {
                            baseUrl = preset.baseUrl
                            protocolKey = preset.protocol.key
                            if (preset.defaultModel.isNotBlank() &&
                                !preset.defaultModel.startsWith("ep-") &&
                                model.isBlank()
                            ) {
                                model = preset.defaultModel
                            }
                            fetchMessage = null
                            saved = false
                        }
                    }
                    repeat(4 - rowPresets.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "接入协议",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ApiProtocol.entries.forEach { proto ->
                    ModePill(
                        proto.label,
                        protocolKey == proto.key,
                        Modifier.weight(1f)
                    ) {
                        protocolKey = proto.key
                        fetchMessage = null
                        saved = false
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                ApiProtocol.fromKey(protocolKey).hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(12.dp))
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val ver = androidx.compose.runtime.remember(ctx) {
                runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()
            }
            Text("GLM Root Agent ${ver}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text("常用线路", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    Triple("NVIDIA", "https://integrate.api.nvidia.com/v1", "z-ai/glm-5.3-flash"),
                    Triple("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat")
                ).forEach { (name, url, modelName) ->
                    OutlinedButton(onClick = {
                        baseUrl = url
                        model = modelName
                        saved = false
                        fetchMessage = null
                    }) { Text(name, fontSize = 12.sp) }
                }
                listOf(
                    Triple("智谱", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash"),
                    Triple("硅基", "https://api.siliconflow.cn/v1", "Qwen/Qwen3-8B")
                ).forEach { (name, url, modelName) ->
                    OutlinedButton(onClick = {
                        baseUrl = url
                        model = modelName
                        saved = false
                        fetchMessage = null
                    }) { Text(name, fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it; fetchMessage = null; saved = false },
                label = { Text("接口地址 Base URL") },
                placeholder = { Text("https://open.bigmodel.cn/api/paas/v4") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it; saved = false },
                label = { Text("API Key") },
                placeholder = { Text("填控制台创建的完整 Key") },
                singleLine = true,
                visualTransformation = if (keyVisible) VisualTransformation.None
                else PasswordVisualTransformation(),
                trailingIcon = {
                    Text(
                        if (keyVisible) "隐藏" else "显示",
                        color = Accent,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clickable { keyVisible = !keyVisible }
                            .padding(8.dp)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )

            val hint = ProviderCatalog.presets.firstOrNull {
                it.baseUrl.isNotBlank() && it.baseUrl.trimEnd('/') == baseUrl.trimEnd('/')
            }?.keyFormatHint
            if (hint != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        if (baseUrl.isBlank()) {
                            fetchFailed = true
                            fetchMessage = "请先填写接口地址"
                            return@OutlinedButton
                        }
                        if (apiKey.isBlank()) {
                            fetchFailed = true
                            fetchMessage = "请先填写 API Key"
                            return@OutlinedButton
                        }
                        fetching = true
                        fetchFailed = false
                        fetchMessage = null
                        scope.launch {
                            modelListClient.fetchModels(
                                baseUrl,
                                apiKey,
                                ApiProtocol.fromKey(protocolKey)
                            )
                                .onSuccess { list ->
                                    models = list
                                    fetchFailed = false
                                    fetchMessage = "已拉取 ${list.size} 个模型，点一个选中"
                                    if (model.isBlank() && list.size == 1) model = list.first()
                                }
                                .onFailure { e ->
                                    models = emptyList()
                                    fetchFailed = true
                                    fetchMessage = e.message ?: "获取失败"
                                }
                            fetching = false
                        }
                    },
                    enabled = !fetching
                ) {
                    Text(if (fetching) "获取中…" else "获取模型列表")
                }
                Spacer(Modifier.width(10.dp))
                if (fetching) {
                    CircularProgressIndicator(Modifier.width(16.dp), strokeWidth = 2.dp)
                }
                Spacer(Modifier.width(10.dp))
                fetchMessage?.let {
                    Text(
                        it,
                        color = if (fetchFailed) Danger else Success,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        if (baseUrl.isBlank() || model.isBlank()) {
                            probeOk = false
                            probeMessage = "先填接口地址和模型名"
                            return@OutlinedButton
                        }
                        probing = true
                        probeMessage = null
                        scope.launch {
                            val result = ConnectionProbe.probe(
                                ApiProtocol.fromKey(protocolKey),
                                GlmConfig(
                                    baseUrl = baseUrl,
                                    apiKey = apiKey,
                                    model = model,
                                    systemPrompt = "",
                                    temperature = temperature,
                                    maxTokens = maxTokensText.toIntOrNull() ?: 1024
                                )
                            )
                            probeOk = result.ok
                            probeMessage = result.message
                            probing = false
                        }
                    },
                    enabled = !probing
                ) {
                    Text(if (probing) "测试中…" else "测一次对话")
                }
                if (probing) {
                    Spacer(Modifier.width(10.dp))
                    CircularProgressIndicator(Modifier.width(16.dp), strokeWidth = 2.dp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    val version = runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    }.getOrNull() ?: "?"
                    val host = runCatching { java.net.URI(baseUrl).host }.getOrNull() ?: baseUrl
                    val text = buildString {
                        appendLine("GLM Root Agent v$version")
                        appendLine("协议：${ApiProtocol.fromKey(protocolKey).label}　流式：${if (streamEnabled) "开" else "关"}")
                        appendLine("主机：$host　模型：${model.ifBlank { "（空）" }}")
                        appendLine("────────")
                        appendLine(NetTrace.dump())
                    }
                    val manager = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    manager.setPrimaryClip(android.content.ClipData.newPlainText("diag", text))
                    probeOk = true
                    probeMessage = "诊断信息已复制（不含 API Key），可以直接发给我"
                }) { Text("复制网络诊断") }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = { NetTrace.clear(); probeMessage = "已清空网络事件" }) {
                    Text("清空记录")
                }
            }
            if (models.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    enabled = !sweepRunning,
                    onClick = {
                        sweepRunning = true
                        sweepResults = emptyList()
                        scope.launch {
                            val targets = models.take(6)
                            val out = mutableListOf<Pair<String, String>>()
                            targets.forEach { target ->
                                val result = ConnectionProbe.probe(
                                    ApiProtocol.fromKey(protocolKey),
                                    GlmConfig(
                                        baseUrl = baseUrl,
                                        apiKey = apiKey,
                                        model = target,
                                        systemPrompt = "",
                                        temperature = 0f,
                                        maxTokens = 16
                                    )
                                )
                                val brief = if (result.ok) "通 ${result.millis}ms"
                                else result.message.lineSequence().firstOrNull().orEmpty().take(60)
                                out += target to brief
                                sweepResults = out.toList()
                            }
                            sweepRunning = false
                        }
                    }
                ) { Text(if (sweepRunning) "逐个测试中…" else "逐个测前 6 个模型") }
                if (sweepResults.isNotEmpty()) {
                    sweepResults.forEach { (name, state) ->
                        Text(
                            "· $name → $state",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (state.startsWith("通")) Success else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 1.dp)
                        )
                    }
                }
            }

            probeMessage?.let {
                Text(
                    it,
                    color = if (probeOk) Success else Danger,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (models.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .border(1.dp, BorderSoft, RoundedCornerShape(12.dp))
                        .verticalScroll(rememberScrollState())
                ) {
                    models.forEachIndexed { index, item ->
                        val selected = item == model
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (selected) Accent.copy(alpha = 0.16f) else BgElevated)
                                .clickable { model = item; saved = false }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                item,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Icon(Icons.Filled.Check, contentDescription = null,
                                    tint = Accent, modifier = Modifier.width(16.dp))
                            }
                        }
                        if (index != models.lastIndex) {
                            HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = model,
                onValueChange = { model = it; saved = false },
                label = { Text("当前模型 ID") },
                placeholder = { Text("从上面列表选择，或手动填写") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text("本地模型", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "模型不打包进 APK，需先下载到手机。视觉模型还要选 mmproj 投影器文件。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = localLlm,
                onValueChange = { localLlm = it; saved = false },
                label = { Text("LLM GGUF 路径 / URI") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { pickLlm.launch(arrayOf("*/*")) }) {
                Text("选择语言模型 GGUF")
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = localMmproj,
                onValueChange = { localMmproj = it; saved = false },
                label = { Text("视觉投影器 mmproj（可选）") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { pickMmproj.launch(arrayOf("*/*")) }) {
                Text("选择 mmproj 文件")
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "原生推理库还没集成，本地模式目前只能验证文件是否就位，不能离线生成回复。" +
                    "想现在就用本地模型：在 Termux 里跑 llama.cpp 的 llama-server -m model.gguf --port 8080，" +
                    "然后把「云端 API → OpenAI 兼容」的地址填成 http://127.0.0.1:8080/v1，模型名随便填，这条路径是真实可用的。",
                style = MaterialTheme.typography.bodySmall,
                color = Danger
            )
        }

        Spacer(Modifier.height(24.dp))
        AgentCapabilityPanel(context = androidx.compose.ui.platform.LocalContext.current)

        Spacer(Modifier.height(20.dp))
        MemoryAndSkillPanel(context = androidx.compose.ui.platform.LocalContext.current)

        Spacer(Modifier.height(20.dp))
        BackupPanel(context = androidx.compose.ui.platform.LocalContext.current)

        Spacer(Modifier.height(20.dp))
        Text("通用", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = systemPrompt,
            onValueChange = { systemPrompt = it; saved = false },
            label = { Text("系统提示词") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = temperature.toString(),
                onValueChange = {
                    it.toFloatOrNull()?.let { v -> temperature = v.coerceIn(0f, 2f) }
                    saved = false
                },
                label = { Text("温度") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = maxTokensText,
                onValueChange = { maxTokensText = it.filter { c -> c.isDigit() }.take(6); saved = false },
                label = { Text("最大 token") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "温度 0 更稳定、1 更发散；最大 token 决定单条回复长度上限。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("流式输出", fontSize = 13.sp)
                Text(
                    "打开是打字机效果；部分中转接口收到 stream 会直接断连，出问题就关掉。默认关。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            androidx.compose.material3.Switch(
                checked = streamEnabled,
                onCheckedChange = { streamEnabled = it; saved = false }
            )
        }

        Spacer(Modifier.height(18.dp))
        Button(onClick = {
            store.runMode = runMode
            store.cloudBaseUrl = baseUrl
            store.cloudProtocol = protocolKey
            store.cloudApiKey = apiKey
            store.cloudModel = model
            store.localLlmPath = localLlm
            store.localMmprojPath = localMmproj
            store.systemPrompt = systemPrompt
            store.temperature = temperature
            store.streamEnabled = streamEnabled
            maxTokensText.toIntOrNull()?.let { store.maxTokens = it }
            saved = true
        }) {
            Text(if (saved) "已保存" else "保存设置")
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ModePill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .border(1.dp, if (selected) Accent else BorderSoft, RoundedCornerShape(12.dp))
            .background(if (selected) Accent.copy(alpha = 0.18f) else BgElevated, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) Accent else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 14.sp
        )
    }
}

@Composable
private fun PresetChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .border(1.dp, BorderSoft, RoundedCornerShape(10.dp))
            .background(BgElevated, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
            maxLines = 1)
    }
}

private fun shortLabel(key: String): String = when (key) {
    "glm" -> "GLM"
    "deepseek" -> "DeepSeek"
    "kimi" -> "Kimi"
    "qwen" -> "通义"
    "doubao" -> "豆包"
    "openai" -> "GPT"
    "gemini" -> "Gemini"
    "nvidia" -> "NVIDIA"
    "anthropic" -> "Claude"
    "gemini-native" -> "Gemini原生"
    else -> "自定义"
}


@Composable
private fun AgentCapabilityPanel(context: android.content.Context) {
    var rootOk by remember { mutableStateOf<Boolean?>(null) }
    var rootDetail by remember { mutableStateOf("检测中…") }
    var skillCount by remember { mutableStateOf(0) }
    var memoryChars by remember { mutableStateOf(0) }
    var reloadToken by remember { mutableStateOf(0) }

    LaunchedEffect(reloadToken) {
        val snapshot = withContext(Dispatchers.IO) {
            val status = runCatching { SukiSuRootHelper().status() }.getOrNull()
            val skills = SkillRepository(context).let { repo ->
                repo.ensureSeeded()
                repo.list()
            }
            val memo = AgentMemoryStore(context).read()
            Triple(status, skills.size, memo.length)
        }
        rootOk = snapshot.first?.let { it.available && it.uidZero }
        rootDetail = snapshot.first?.detail.orEmpty().ifBlank { "未检测到 su" }
        skillCount = snapshot.second
        memoryChars = snapshot.third
    }

    Text("Agent 能力", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(6.dp))
    Text(
        "工具内核：文件、shell、设备、应用、系统设置、记忆、技能。有 Root 时 shell 以 root 执行。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(10.dp))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSoft, RoundedCornerShape(12.dp))
            .background(BgElevated, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when (rootOk) {
                    true -> "Root：可用"
                    false -> "Root：不可用"
                    null -> "Root：检测中…"
                },
                color = when (rootOk) {
                    true -> Success
                    false -> Danger
                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                "刷新",
                color = Accent,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickable { reloadToken += 1 }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(rootDetail.take(120), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = BorderSoft, thickness = 0.5.dp)
        Spacer(Modifier.height(8.dp))
        Text("技能：$skillCount 个", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            "技能是 /data/data/com.example.glmrootagent/files/skills 下的 .md 文件，模型按需读取。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp
        )

        Spacer(Modifier.height(8.dp))
        Text("长期记忆：$memoryChars 字", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            "每次对话都会拼进系统提示词，模型可用 memory_append 自己记。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp
        )
    }
}


@Composable
private fun BackupPanel(context: android.content.Context) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf(true) }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    var busy by remember { mutableStateOf(false) }

    val createdAt = remember {
        java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
    }
    val createBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { DataBackup.export(context, uri) }
            ok = result.ok
            message = result.message
            busy = false
        }
    }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestore = uri
    }

    Text("数据备份", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(6.dp))
    Text(
        "对话、技能、模板、记忆、定时任务、用量账本打成一个 zip。不含设置与 API Key。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
            enabled = !busy,
            onClick = { createBackup.launch("glm-agent-backup-$createdAt.zip") }
        ) { Text(if (busy) "处理中…" else "备份到文件") }
        OutlinedButton(
            enabled = !busy,
            onClick = { pickBackup.launch(arrayOf("application/zip", "application/octet-stream")) }
        ) { Text("从备份恢复") }
    }
    message?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, fontSize = 12.sp, color = if (ok) Success else Danger)
    }

    pendingRestore?.let { uri ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("从备份恢复？", fontSize = 15.sp) },
            text = {
                Text(
                    "会用备份里的数据覆盖同名对话、技能、模板、记忆、定时任务。" +
                        "覆盖前旧数据会另存到 backup_before_restore_时间戳/。",
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    busy = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { DataBackup.import(context, uri) }
                        ok = result.ok
                        message = result.message
                        busy = false
                    }
                }) { Text("恢复", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun MemoryAndSkillPanel(context: android.content.Context) {
    val memoryStore = remember { AgentMemoryStore(context) }
    val skillRepo = remember { SkillRepository(context) }
    var memoryText by remember { mutableStateOf(memoryStore.read()) }
    var skills by remember { mutableStateOf(skillRepo.list()) }
    var hint by remember { mutableStateOf<String?>(null) }

    val importSkill = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull() ?: "imported.md"
        val body = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (body.isNullOrBlank()) {
            hint = "读取失败"
            return@rememberLauncherForActivityResult
        }
        val target = java.io.File(
            java.io.File(context.filesDir, "skills").apply { mkdirs() },
            name.replace(Regex("[^A-Za-z0-9._\\-]"), "_").take(40)
                .let { if (it.endsWith(".md")) it else "$it.md" }
        )
        target.writeText(body)
        skills = skillRepo.list()
        hint = "已导入 ${target.name}"
    }

    Text("记忆与技能", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(6.dp))
    Text(
        "记忆会拼进每次请求的系统提示词，模型也能自己写。技能是 .md 文件，可按需导入。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(10.dp))

    OutlinedTextField(
        value = memoryText,
        onValueChange = { memoryText = it },
        label = { Text("MEMORY.md 正文") },
        minLines = 5,
        maxLines = 10,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = {
            memoryStore.write(memoryText)
            hint = "记忆已保存（${memoryText.length} 字）"
        }) { Text("保存记忆") }
        OutlinedButton(onClick = { memoryText = memoryStore.read(); hint = "已重新载入" }) {
            Text("重新载入")
        }
    }

    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("已安装技能：${skills.size} 个", fontSize = 13.sp, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { importSkill.launch(arrayOf("text/*", "application/octet-stream")) }) {
            Text("导入 .md")
        }
    }
    skills.take(6).forEach { skill ->
        Text(
            "· ${skill.name}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 2.dp)
        )
    }
    hint?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, fontSize = 12.sp, color = Accent)
    }
}
