package com.example.glmrootagent.core.tool

/**
 * 工具声明。参考 Eta 的 AgentToolRequirements：每个工具登记自己的
 * 名称、参数、所属域和 Root 依赖，模型目录与执行边界共用同一份事实。
 *
 * params 写成紧凑签名（"path:string, max_bytes?:int"），
 * 拼进系统提示词比整段 JSON Schema 省很多 token。
 */
data class ToolSpec(
    val name: String,
    val summary: String,
    val params: String,
    val category: ToolCategory,
    val requiresRoot: Boolean = false,
    val examples: List<String> = emptyList()
)

enum class ToolCategory(val label: String) {
    FILE("文件"),
    SHELL("终端"),
    DEVICE("设备"),
    APP("应用"),
    SYSTEM("系统设置"),
    MEMORY("记忆"),
    SKILL("技能"),
    MCP("MCP")
}

object ToolRegistry {

    /** 外部（MCP）注册进来的工具，运行期可变。 */
    @Volatile
    var dynamicProvider: () -> List<ToolSpec> = { emptyList() }

    fun dynamicSpecs(): List<ToolSpec> = runCatching { dynamicProvider() }.getOrDefault(emptyList())

    val specs: List<ToolSpec> = listOf(
        // ---------- 文件 ----------
        ToolSpec("list", "列出目录内容", "path:string", ToolCategory.FILE,
            examples = listOf("""{"tool":"list","args":{"path":"/sdcard/Download"}}""")),
        ToolSpec("read", "读取文本文件", "path:string", ToolCategory.FILE,
            examples = listOf("""{"tool":"read","args":{"path":"/sdcard/a.txt"}}""")),
        ToolSpec("stat", "查看文件或目录信息", "path:string", ToolCategory.FILE),
        ToolSpec("find", "按文件名关键词搜索", "path:string, query:string", ToolCategory.FILE,
            examples = listOf("""{"tool":"find","args":{"path":"/sdcard","query":"log"}}""")),
        ToolSpec("write", "写入文本文件（覆盖或追加，原文件自动备份 .bak.时间戳）",
            "path:string, content:string, append?:boolean", ToolCategory.FILE,
            examples = listOf("""{"tool":"write","args":{"path":"/sdcard/note.md","content":"# 标题"}}""")),
        ToolSpec("patch", "按原文片段精确替换文件内容（自动备份，默认替换全部命中）",
            "path:string, find:string, replace:string, all?:boolean", ToolCategory.FILE),

        // ---------- 终端 ----------
        ToolSpec(
            "shell", "执行 shell 命令（有 Root 时以 root 身份执行）", "command:string, timeout_s?:int",
            ToolCategory.SHELL,
            examples = listOf("""{"tool":"shell","args":{"command":"getprop ro.product.model"}}""")
        ),

        // ---------- 设备 ----------
        ToolSpec("device_info", "查看机型、系统、电量、内存、存储、Root 状态", "", ToolCategory.DEVICE),
        ToolSpec("screenshot", "截屏并返回图片路径（需要 Root）", "", ToolCategory.DEVICE, requiresRoot = true),
        ToolSpec("clipboard_get", "读取剪贴板", "", ToolCategory.DEVICE),
        ToolSpec("clipboard_set", "写入剪贴板", "text:string", ToolCategory.DEVICE),
        ToolSpec("volume_set", "设置音量", "level:int(0-100), stream?:string(music/ring/alarm)", ToolCategory.DEVICE),
        ToolSpec("media_control", "媒体播放控制", "action:string(play/pause/next/prev)", ToolCategory.DEVICE),
        ToolSpec("wifi_set", "开关 Wi-Fi（需要 Root）", "enabled:boolean", ToolCategory.SYSTEM, requiresRoot = true),
        ToolSpec("bluetooth_set", "开关蓝牙（需要 Root）", "enabled:boolean", ToolCategory.SYSTEM, requiresRoot = true),

        // ---------- 应用 ----------
        ToolSpec("app_list", "列出已安装应用", "filter?:string, system?:boolean", ToolCategory.APP),
        ToolSpec("app_launch", "启动应用", "package:string", ToolCategory.APP,
            examples = listOf("""{"tool":"app_launch","args":{"package":"com.android.settings"}}""")),
        ToolSpec("app_stop", "强制停止应用（需要 Root）", "package:string", ToolCategory.APP, requiresRoot = true),
        ToolSpec("app_enable", "启用/禁用应用（需要 Root）", "package:string, enabled:boolean", ToolCategory.APP,
            requiresRoot = true),
        ToolSpec("app_info", "查看应用详情（版本、签名、权限、安装时间）", "package:string", ToolCategory.APP),

        // ---------- 系统设置 ----------
        ToolSpec("set_alarm", "新建闹钟", "hour:int, minute:int, label?:string", ToolCategory.SYSTEM),
        ToolSpec("set_timer", "新建倒计时", "seconds:int, label?:string", ToolCategory.SYSTEM),
        ToolSpec("open_settings", "打开系统设置页", "page:string(wifi/bluetooth/app/battery/display/sound/location/notification/developer/storage)", ToolCategory.SYSTEM),

        // ---------- 网络 ----------
        ToolSpec(
            "fetch_url", "抓取网页正文（HTML 会转成纯文本）", "url:string, max_chars?:int",
            ToolCategory.SHELL,
            examples = listOf("""{"tool":"fetch_url","args":{"url":"https://example.com"}}""")
        ),
        ToolSpec("open_uri", "用系统浏览器/对应应用打开链接", "uri:string", ToolCategory.SYSTEM),

        // ---------- 编排 ----------
        ToolSpec(
            "subagent", "把互不依赖的子任务并行派给多个子 Agent（各自独立上下文，只读）",
            "task:string 或 tasks:[string]",
            ToolCategory.SYSTEM,
            examples = listOf("""{"tool":"subagent","args":{"tasks":["查 A 目录的日志","查 B 目录的配置"]}}""")
        ),

        // ---------- 记忆 ----------
        ToolSpec("memory_read", "读取长期记忆", "", ToolCategory.MEMORY),
        ToolSpec("memory_write", "覆盖写入长期记忆", "content:string", ToolCategory.MEMORY),
        ToolSpec("memory_append", "追加一条长期记忆", "content:string", ToolCategory.MEMORY),

        // ---------- 技能 ----------
        ToolSpec("skill_list", "列出可用技能", "", ToolCategory.SKILL),
        ToolSpec("skill_read", "读取技能说明", "name:string", ToolCategory.SKILL)
    )

    fun byName(name: String): ToolSpec? =
        specs.firstOrNull { it.name == name } ?: dynamicSpecs().firstOrNull { it.name == name }

    /** 拼在系统提示词后面的工具目录 + 调用约定。 */
    fun instructions(rootAvailable: Boolean): String = buildString {
        appendLine("【工具协议】")
        appendLine("你能真实操作这台手机，但动作由 App 执行。需要做事时，只输出一个 JSON 对象并立即停止，App 会回传真实结果。")
        appendLine("格式：{\"tool\":\"工具名\",\"args\":{参数}}")
        appendLine("一次只发一个；收到「工具执行结果」后基于真实结果继续，禁止编造结果。")
        appendLine()
        appendLine("可用工具：")
        specs.forEach { spec ->
            val rootTag = if (spec.requiresRoot && !rootAvailable) "（当前无 Root，不可用）" else ""
            val paramText = if (spec.params.isBlank()) "无参数" else spec.params
            appendLine("- ${spec.name}：${spec.summary}$rootTag；$paramText")
        }
        val external = dynamicSpecs()
        if (external.isNotEmpty()) {
            appendLine()
            appendLine("外部 MCP 工具（由用户接入的服务器提供，结果真实但可能受网络限制）：")
            external.forEach { spec ->
                val paramText = if (spec.params.isBlank()) "无参数" else spec.params
                appendLine("- ${spec.name}：${spec.summary}；$paramText")
            }
        }
        appendLine()
        appendLine("示例：")
        specs.flatMap { it.examples }.take(4).forEach { appendLine(it) }
        appendLine()
        appendLine("规则：")
        appendLine("1. 路径写绝对路径；不确定就先 list 上一级。")
        appendLine("   改文件用 patch（先 read 拿到原文再精确替换），新建/整体重写用 write；两者都会自动备份。")
        appendLine("2. 破坏性操作（禁用应用、改系统开关）先说明后果再执行。")
        appendLine("3. 不需要动手时直接正常回答，不要附带 JSON。")
        appendLine("5. 正文只写一两句人话说明你打算做什么；命令、路径、参数一律放进 JSON，不要在正文里重复，也不要输出 <tool_call> 之类的标签。")
        appendLine("4. 工具报错就如实说明，换一条路或请用户确认，不要重复同一个失败调用。")
    }.trimEnd()
}