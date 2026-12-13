package com.example.glmrootagent.core.tool

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import com.example.glmrootagent.core.agent.FileAction
import com.example.glmrootagent.core.agent.FileToolExecutor
import com.example.glmrootagent.core.mcp.McpManager
import com.example.glmrootagent.core.memory.AgentMemoryStore
import com.example.glmrootagent.core.skill.SkillRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 真正的工具执行层。每个工具自己交代「拿什么、怎么拿、失败怎么说」，
 * 不允许编造结果：拿不到就返回错误文本，交给模型如实转述。
 */
class AgentToolExecutor(
    private val context: Context,
    private val memory: AgentMemoryStore,
    private val skills: SkillRepository
) {

    data class ToolResult(
        val ok: Boolean,
        val summary: String,
        val detail: String
    )

    private val files = FileToolExecutor(context)

    @Volatile
    private var cachedRoot: Boolean? = null

    fun hasRoot(force: Boolean = false): Boolean {
        cachedRoot?.let { if (!force) return it }
        val result = ShellRunner.run("id -u", asRoot = true, timeoutSeconds = 8)
        val granted = result.ok && result.output.trim().lines().lastOrNull()?.trim() == "0"
        cachedRoot = granted
        return granted
    }

    suspend fun execute(call: ToolInvocation): ToolResult = withContext(Dispatchers.IO) {
        when (call.name) {
            "fetch_url" -> fetchUrl(call)
            "open_uri" -> openUri(call)
            "list", "read", "stat", "find", "write", "patch" -> runFileTool(call)
            "shell" -> runShell(call)
            "device_info" -> deviceInfo()
            "screenshot" -> screenshot()
            "clipboard_get" -> readClipboard()
            "clipboard_set" -> writeClipboard(call)
            "volume_set" -> setVolume(call)
            "media_control" -> mediaControl(call)
            "wifi_set" -> toggleRadio(call, "wifi", "Wi-Fi")
            "bluetooth_set" -> toggleRadio(call, "bluetooth", "蓝牙")
            "app_list" -> listApps(call)
            "app_launch" -> launchApp(call)
            "app_stop" -> stopApp(call)
            "app_enable" -> enableApp(call)
            "app_info" -> appInfo(call)
            "set_alarm" -> setAlarm(call)
            "set_timer" -> setTimer(call)
            "open_settings" -> openSettings(call)
            "memory_read" -> ToolResult(true, "记忆 ${memory.read().length} 字", memory.read().ifBlank { "（还没有长期记忆）" })
            "memory_write" -> {
                memory.write(call.string("content").orEmpty())
                ToolResult(true, "已覆盖写入记忆", "长期记忆已更新。")
            }
            "memory_append" -> {
                val content = call.string("content")
                if (content == null) ToolResult(false, "缺少内容", "memory_append 需要 content。")
                else {
                    memory.append(content)
                    ToolResult(true, "已追加记忆", "已追加：$content")
                }
            }
            "skill_list" -> {
                val list = skills.list()
                val text = list.joinToString("\n") { "- ${it.name}：${it.description}" }
                ToolResult(true, "${list.size} 个技能", text.ifBlank { "技能目录为空" })
            }
            "skill_read" -> {
                val name = call.string("name")
                val body = name?.let { skills.read(it) }
                if (body == null) ToolResult(false, "没有这个技能", "没找到技能：${name ?: "（未指定）"}")
                else ToolResult(true, "已读取技能 $name", body.take(6000))
            }
            else -> if (call.name.startsWith("mcp_")) {
                val (ok, text) = McpManager.callTool(call.name, call.args.toString())
                ToolResult(ok, if (ok) "MCP 工具执行完成" else "MCP 调用失败", text.take(12000))
            } else {
                ToolResult(false, "未知工具", "没有名为 ${call.name} 的工具。")
            }
        }
    }

    // ---------------- 文件 ----------------

    private suspend fun runFileTool(call: ToolInvocation): ToolResult {
        val path = call.string("path")
            ?: return ToolResult(false, "缺少路径", "${call.name} 需要 path。")
        val result = files.execute(
            FileAction(
                action = call.name,
                path = path,
                query = call.string("query"),
                content = call.string("content"),
                append = call.args.optBoolean("append", false),
                find = call.string("find") ?: call.string("old"),
                replace = call.string("replace") ?: call.string("new"),
                replaceAll = call.args.optBoolean("all", true)
            )
        )
        return ToolResult(result.ok, result.summary, result.detail)
    }

    // ---------------- 终端 ----------------

    private fun runShell(call: ToolInvocation): ToolResult {
        val command = call.string("command")
            ?: return ToolResult(false, "缺少命令", "shell 需要 command。")
        val asRoot = hasRoot()
        val timeout = call.int("timeout_s", 20).coerceIn(3, 60)
        val result = ShellRunner.run(command, asRoot, timeout)
        val mode = if (asRoot) "root" else "普通用户"
        val head = "$mode · exit=${result.exitCode}"
        return ToolResult(result.ok, head, "命令：$command\n$head\n${result.output.take(12000)}")
    }

    // ---------------- 网络 ----------------

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private fun fetchUrl(call: ToolInvocation): ToolResult {
        val url = call.string("url")
            ?: return ToolResult(false, "缺少链接", "fetch_url 需要 url。")
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return ToolResult(false, "链接不合法", "只支持 http/https 链接。")
        }
        val limit = call.int("max_chars", 12000).coerceIn(1000, 60000)
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .header("Accept", "text/html,application/xhtml+xml,application/json,text/plain")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return ToolResult(false, "HTTP ${response.code}", "抓取 $url 失败：HTTP ${response.code}")
                }
                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val raw = response.body?.string().orEmpty().take(800_000)
                val text = if (contentType.contains("html")) htmlToText(raw) else raw
                val cleaned = text.replace(Regex("[ \t]+"), " ").replace(Regex("\n{3,}"), "\n\n").trim()
                if (cleaned.isBlank()) {
                    ToolResult(true, "内容为空", "页面抓到了，但没有正文（可能是纯 JS 渲染）。")
                } else {
                    val shown = cleaned.take(limit)
                    ToolResult(
                        true,
                        "抓取 ${cleaned.length} 字",
                        "来源：$url\n\n$shown" + if (cleaned.length > limit) "\n…（已截断）" else ""
                    )
                }
            }
        }.getOrElse { ToolResult(false, "抓取失败", it.message ?: "网络错误") }
    }

    private fun htmlToText(html: String): String {
        var text = html
        text = text.replace(Regex("(?is)<(script|style|noscript|svg)[^>]*>.*?</\\1>"), " ")
        text = text.replace(Regex("(?i)<br\\s*/?>"), "\n")
        text = text.replace(Regex("(?i)</(p|div|li|h[1-6]|tr)>"), "\n")
        text = text.replace(Regex("<[^>]+>"), " ")
        text = text.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
            .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        return text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }

    private fun openUri(call: ToolInvocation): ToolResult {
        val uri = call.string("uri") ?: return ToolResult(false, "缺少链接", "open_uri 需要 uri。")
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ToolResult(true, "已打开", "已在系统中打开：$uri")
        }.getOrElse { ToolResult(false, "打开失败", it.message ?: "没有应用能处理这个链接") }
    }

    // ---------------- 设备 ----------------

    private fun deviceInfo(): ToolResult {
        val battery = runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            "电量 $percent%" + if (charging) "（充电中）" else ""
        }.getOrDefault("电量未知")

        val mem = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            "内存 总 ${gb(info.totalMem)} / 可用 ${gb(info.availMem)}"
        }.getOrDefault("内存未知")

        val storage = runCatching {
            val stat = StatFs(Environment.getDataDirectory().absolutePath)
            val total = stat.blockCountLong * stat.blockSizeLong
            val free = stat.availableBlocksLong * stat.blockSizeLong
            "存储 总 ${gb(total)} / 可用 ${gb(free)}"
        }.getOrDefault("存储未知")

        val screen = runCatching {
            val metrics = context.resources.displayMetrics
            "${metrics.widthPixels}×${metrics.heightPixels} @${metrics.densityDpi}dpi"
        }.getOrDefault("-")

        val text = buildString {
            appendLine("品牌机型：${Build.MANUFACTURER} ${Build.MODEL}（${Build.DEVICE}）")
            appendLine("系统：Android ${Build.VERSION.RELEASE}（SDK ${Build.VERSION.SDK_INT}）")
            appendLine("ABI：${Build.SUPPORTED_ABIS.joinToString()} ")
            appendLine("屏幕：$screen")
            appendLine(battery)
            appendLine(mem)
            appendLine(storage)
            appendLine("Root：${if (hasRoot()) "可用" else "不可用"}")
        }
        return ToolResult(true, "设备信息", text.trimEnd())
    }

    private fun screenshot(): ToolResult {
        if (!hasRoot()) return ToolResult(false, "需要 Root", "截屏需要 Root 权限。")
        val shot = File(context.filesDir, "shots").apply { mkdirs() }
        val name = "shot_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.png"
        val target = File(shot, name)
        val result = ShellRunner.run("screencap -p '${target.absolutePath}'", asRoot = true, timeoutSeconds = 15)
        if (!result.ok || !target.exists() || target.length() == 0L) {
            return ToolResult(false, "截屏失败", result.output)
        }
        return ToolResult(true, "已截屏 ${target.length() / 1024} KB", "截图已保存：${target.absolutePath}")
    }

    private suspend fun readClipboard(): ToolResult = withContext(Dispatchers.Main) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip
            val text = if (clip == null || clip.itemCount == 0) "" else
                (0 until clip.itemCount).joinToString("\n") { clip.getItemAt(it).coerceToText(context).toString() }
            if (text.isBlank()) ToolResult(true, "剪贴板为空", "剪贴板里没有文本内容。")
            else ToolResult(true, "剪贴板 ${text.length} 字", text.take(4000))
        }.getOrElse { ToolResult(false, "读取失败", it.message ?: "无法读取剪贴板") }
    }

    private suspend fun writeClipboard(call: ToolInvocation): ToolResult = withContext(Dispatchers.Main) {
        val text = call.string("text") ?: return@withContext ToolResult(false, "缺少内容", "clipboard_set 需要 text。")
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("agent", text))
            ToolResult(true, "已写入剪贴板", "已复制 ${text.length} 字。")
        }.getOrElse { ToolResult(false, "写入失败", it.message ?: "无法写入剪贴板") }
    }

    private fun setVolume(call: ToolInvocation): ToolResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val streamName = call.string("stream")?.lowercase() ?: "music"
        val stream = when (streamName) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "notification" -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        val max = am.getStreamMaxVolume(stream)
        val level = (call.int("level", -1) * max / 100).coerceIn(0, max)
        if (call.int("level", -1) < 0) return ToolResult(false, "缺少音量", "volume_set 需要 level（0-100）。")
        return runCatching {
            am.setStreamVolume(stream, level, 0)
            ToolResult(true, "$streamName 音量 ${call.int("level", 0)}%", "已设为 $level/$max。")
        }.getOrElse { ToolResult(false, "设置失败", it.message ?: "无法调整音量") }
    }

    private fun mediaControl(call: ToolInvocation): ToolResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val key = when (call.string("action")?.lowercase()) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "play_pause", "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev", "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> return ToolResult(false, "不支持的动作", "action 只能是 play/pause/play_pause/next/prev。")
        }
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
        return ToolResult(true, "已发送媒体按键", "已执行：${call.string("action")}")
    }

    private fun toggleRadio(call: ToolInvocation, svc: String, label: String): ToolResult {
        if (!hasRoot()) return ToolResult(false, "需要 Root", "开关$label 需要 Root。")
        val enabled = call.bool("enabled", true)
        val result = ShellRunner.run("svc $svc ${if (enabled) "enable" else "disable"}", asRoot = true)
        return ToolResult(result.ok, "$label ${if (enabled) "开" else "关"}", result.output)
    }

    // ---------------- 应用 ----------------

    private fun listApps(call: ToolInvocation): ToolResult {
        val keyword = call.string("filter")?.lowercase()
        val withSystem = call.bool("system", true)
        val pm = context.packageManager
        val apps = runCatching { pm.getInstalledApplications(0) }.getOrElse {
            return ToolResult(false, "读取失败", it.message ?: "无法读取应用列表")
        }
        val filtered = apps.asSequence()
            .filter { withSystem || (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }
            .filter { app ->
                keyword == null || app.packageName.lowercase().contains(keyword) ||
                    pm.getApplicationLabel(app).toString().lowercase().contains(keyword)
            }
            .sortedBy { pm.getApplicationLabel(it).toString() }
            .toList()
        val shown = filtered.take(200)
        val text = shown.joinToString("\n") { app ->
            val system = (app.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
            "- ${pm.getApplicationLabel(app)}  ${app.packageName}${if (system) "  [系统]" else ""}"
        }
        return ToolResult(
            true,
            "匹配 ${filtered.size} 个" + if (filtered.size > shown.size) "，显示前 ${shown.size} 个" else "",
            text.ifBlank { "没有匹配的应用" }
        )
    }

    private fun launchApp(call: ToolInvocation): ToolResult {
        val pkg = call.string("package") ?: return ToolResult(false, "缺少包名", "app_launch 需要 package。")
        val pm = context.packageManager
        val intent = pm.getLaunchIntentForPackage(pkg)
            ?: return if (hasRoot()) {
                val result = ShellRunner.run("monkey -p $pkg -c android.intent.category.LAUNCHER 1", true)
                ToolResult(result.ok, if (result.ok) "已尝试启动" else "启动失败", result.output)
            } else ToolResult(false, "没有启动入口", "$pkg 没有可启动的 Activity。")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            ToolResult(true, "已启动 $pkg", "已拉起 $pkg。")
        }.getOrElse { ToolResult(false, "启动失败", it.message ?: "无法启动 $pkg") }
    }

    private fun stopApp(call: ToolInvocation): ToolResult {
        if (!hasRoot()) return ToolResult(false, "需要 Root", "强制停止应用需要 Root。")
        val pkg = call.string("package") ?: return ToolResult(false, "缺少包名", "app_stop 需要 package。")
        val result = ShellRunner.run("am force-stop $pkg", true)
        return ToolResult(result.ok, "已停止 $pkg", result.output)
    }

    private fun enableApp(call: ToolInvocation): ToolResult {
        if (!hasRoot()) return ToolResult(false, "需要 Root", "启用/禁用应用需要 Root。")
        val pkg = call.string("package") ?: return ToolResult(false, "缺少包名", "app_enable 需要 package。")
        val command = if (call.bool("enabled", true)) "pm enable $pkg" else "pm disable-user --user 0 $pkg"
        val result = ShellRunner.run(command, true)
        return ToolResult(result.ok, if (call.bool("enabled", true)) "已启用" else "已禁用", result.output)
    }

    private fun appInfo(call: ToolInvocation): ToolResult {
        val pkg = call.string("package") ?: return ToolResult(false, "缺少包名", "app_info 需要 package。")
        val pm = context.packageManager
        val info = runCatching {
            pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_PERMISSIONS)
        }.getOrNull() ?: return ToolResult(false, "未安装", "没有找到 $pkg。")
        val appInfo = info.applicationInfo
        val label = appInfo?.let { pm.getApplicationLabel(it).toString() } ?: pkg
        val perms = info.requestedPermissions?.take(20)?.joinToString("\n  ") ?: "（无）"
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(info.firstInstallTime))
        val text = buildString {
            appendLine("$label（$pkg）")
            appendLine("版本：${info.versionName}（${info.versionCode}）")
            appendLine("targetSdk：${appInfo?.targetSdkVersion}  minSdk：${info.applicationInfo?.minSdkVersion ?: "-"}".trimEnd())
            appendLine("安装时间：$time")
            appendLine("APK：${appInfo?.sourceDir}")
            appendLine("系统应用：${appInfo != null && (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0}")
            appendLine("权限（前 20 项）：\n  $perms")
        }
        return ToolResult(true, "应用信息", text.trimEnd())
    }

    // ---------------- 系统 ----------------

    private fun setAlarm(call: ToolInvocation): ToolResult {
        val hour = call.int("hour", -1)
        val minute = call.int("minute", -1)
        if (hour !in 0..23 || minute !in 0..59) {
            return ToolResult(false, "时间不合法", "set_alarm 需要 hour(0-23) 和 minute(0-59)。")
        }
        return runCatching {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                call.string("label")?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult(true, "已设置闹钟", "闹钟已设为 %02d:%02d。".format(hour, minute))
        }.getOrElse { ToolResult(false, "设置失败", it.message ?: "时钟应用拒绝了请求") }
    }

    private fun setTimer(call: ToolInvocation): ToolResult {
        val seconds = call.int("seconds", -1)
        if (seconds <= 0) return ToolResult(false, "时长不合法", "set_timer 需要正整数 seconds。")
        return runCatching {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                call.string("label")?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult(true, "已设置倒计时", "倒计时 $seconds 秒。")
        }.getOrElse { ToolResult(false, "设置失败", it.message ?: "时钟应用拒绝了请求") }
    }

    private fun openSettings(call: ToolInvocation): ToolResult {
        val action = when (call.string("page")?.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "app", "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "notification" -> "android.settings.NOTIFICATION_SETTINGS"
            "developer" -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "nfc" -> Settings.ACTION_NFC_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ToolResult(true, "已打开设置页", "已跳转：${call.string("page") ?: "设置首页"}")
        }.getOrElse { ToolResult(false, "打开失败", it.message ?: "无法打开设置页") }
    }

    private fun gb(bytes: Long): String = "%.1f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)

}