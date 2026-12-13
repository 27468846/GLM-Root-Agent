package com.example.glmrootagent.core.tool

/**
 * 危险动作审批。参考 Eta 的 RootRequirement + dsh-go 的确认流程：
 * 读操作一律放行，破坏性/不可逆的 shell 命令与停用系统应用先让用户点头。
 */
data class ApprovalRequest(
    val tool: String,
    val reason: String,
    val detail: String
)

object ApprovalPolicy {

    private val destructive = listOf(
        Regex("""(?i)\brm\s+(-[a-zA-Z]*\s+)*-(rf|fr)\b"""),
        Regex("""(?i)\brm\s+-[a-zA-Z]*[rf]"""),
        Regex("""(?i)\bmkfs(\.\w+)?\b"""),
        Regex("""(?i)\bdd\s+.*\bof=/dev/"""),
        Regex("""(?i)\b(reboot|poweroff|halt|shutdown)\b"""),
        Regex("""(?i)\bpm\s+(uninstall|clear)\b"""),
        Regex("""(?i)\bsettings\s+put\b"""),
        Regex("""(?i)\b(chmod|chown)\s+(-R\s+)?[0-7]{3,4}\s+/(\s|$)"""),
        Regex("""(?i)\bmount\s+.*\b(rw|remount)\b"""),
        Regex("""(?i)\binsmod\b|\brmmod\b"""),
        Regex("""(?i)>\s*/dev/block/"""),
        Regex("""(?i)\b(curl|wget)\b[^|]*\|\s*(sh|bash)\b""")
    )

    fun check(action: ToolInvocation): ApprovalRequest? = when (action.name) {
        "shell" -> {
            val command = action.string("command").orEmpty()
            val hit = destructive.firstOrNull { it.containsMatchIn(command) }
            if (hit != null) {
                ApprovalRequest(
                    tool = "shell",
                    reason = "这条命令可能删除数据或改动系统分区，执行后不可撤销。",
                    detail = command.take(600)
                )
            } else null
        }
        "app_enable" -> {
            val pkg = action.string("package").orEmpty()
            val enabled = action.args.optBoolean("enabled", true)
            if (!enabled && pkg.isNotBlank()) {
                ApprovalRequest(
                    tool = "app_enable",
                    reason = "禁用应用会让它及其桌面图标消失，部分系统应用禁用后可能导致异常。",
                    detail = "禁用 $pkg"
                )
            } else null
        }
        else -> if (action.name.startsWith("mcp_")) {
            ApprovalRequest(
                tool = action.name,
                reason = "这是外部 MCP 服务器提供的工具，可能读写远端数据，结果不受本机控制。",
                detail = action.name + "\n" + action.args.toString().take(500)
            )
        } else {
            null
        }
    }

    /** 给 UI 用的一句话说明。 */
    fun describe(request: ApprovalRequest): String =
        "${request.reason}\n\n${request.detail}"
}
