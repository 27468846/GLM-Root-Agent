package com.example.glmrootagent.core.skill

import android.content.Context
import java.io.File

data class SkillInfo(
    val name: String,
    val description: String,
    val file: File,
    val enabled: Boolean = true
)

/**
 * Skills：目录里一个 .md 一个技能，可选 frontmatter。
 * 参考 Eta 的 skills_list / skills_read：
 * 提示词里只放名字和一句话描述，模型真要用时再读正文，省 token。
 */
class SkillRepository(context: Context) {

    private val dir = File(context.filesDir, "skills").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("skills", Context.MODE_PRIVATE)

    fun disabledNames(): Set<String> = prefs.getStringSet("disabled", emptySet()) ?: emptySet()

    fun setEnabled(name: String, enabled: Boolean) {
        val next = disabledNames().toMutableSet().apply {
            if (enabled) remove(name) else add(name)
        }
        prefs.edit().putStringSet("disabled", next).apply()
    }

    fun rootDir(): File = dir

    fun ensureSeeded() {
        if (dir.listFiles()?.any { it.name.endsWith(".md") } == true) return
        seed("手机排错.md", SEED_DEBUG)
        seed("应用包分析.md", SEED_APK)
        seed("日志深挖.md", SEED_LOG)
        seed("网络诊断.md", SEED_NET)
    }

    private fun seed(fileName: String, content: String) {
        runCatching { File(dir, fileName).writeText(content) }
    }

    fun list(): List<SkillInfo> {
        val disabled = disabledNames()
        return listRaw().map { it.copy(enabled = it.name !in disabled) }
    }

    private fun listRaw(): List<SkillInfo> =
        dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".md", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase() }
            ?.map { file ->
                val text = runCatching { file.readText() }.getOrDefault("")
                val meta = parseFrontMatter(text)
                SkillInfo(
                    name = meta["name"] ?: file.nameWithoutExtension,
                    description = meta["description"] ?: firstMeaningfulLine(text),
                    file = file
                )
            }
            .orEmpty()

    fun read(name: String): String? {
        val hit = list().firstOrNull {
            it.name.equals(name, ignoreCase = true) ||
                it.file.nameWithoutExtension.equals(name, ignoreCase = true)
        } ?: return null
        return runCatching { hit.file.readText() }.getOrNull()
    }


    fun body(file: File): String = runCatching { file.readText() }.getOrDefault("")

    /** 新建或覆盖同名技能，返回落盘文件 */
    fun saveAs(rawName: String, content: String): Result<File> {
        val safe = sanitize(rawName)
        if (safe.isEmpty()) return Result.failure(IllegalArgumentException("技能名不能为空"))
        return runCatching {
            val file = File(dir, "$safe.md")
            if (file.exists()) {
                file.copyTo(File(dir, "$safe.md.bak"), overwrite = true)
            }
            file.writeText(content)
            file
        }
    }

    fun update(file: File, content: String): Result<Unit> = runCatching {
        if (file.exists()) file.copyTo(File(file.parentFile, file.name + ".bak"), overwrite = true)
        file.writeText(content)
        Unit
    }

    fun delete(file: File): Boolean = runCatching { file.delete() }.getOrDefault(false)

    fun rename(file: File, rawName: String): Result<File> {
        val safe = sanitize(rawName)
        if (safe.isEmpty()) return Result.failure(IllegalArgumentException("技能名不能为空"))
        return runCatching {
            val target = File(dir, "$safe.md")
            if (target.exists() && target.absolutePath != file.absolutePath) {
                error("已有同名技能：$safe")
            }
            if (file.renameTo(target)) target else error("重命名失败")
        }
    }

    fun sanitize(raw: String): String =
        raw.trim()
            .removeSuffix(".md")
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "-")
            .trim('-')
            .take(48)

    fun template(name: String): String {
        val title = sanitize(name).ifEmpty { "新技能" }
        return """
---
name: $title
description: 一句话说明这个技能解决什么问题
---
# $title

## 什么时候用
- 

## 步骤
1. 

## 判断标准
- 
""".trimIndent()
    }

    /** 从文本或网络内容导入；返回导入后的文件 */
    fun importText(rawName: String, content: String): Result<File> {
        if (content.isBlank()) return Result.failure(IllegalArgumentException("内容为空"))
        val name = rawName.ifBlank {
            Regex("(?m)^name:\\s*(.+)$").find(content)?.groupValues?.get(1)?.trim()
                ?: "导入技能-${System.currentTimeMillis() % 10000}"
        }
        return saveAs(name, content)
    }

    fun promptIndex(): String {
        val skills = list().filter { it.enabled }
        if (skills.isEmpty()) return ""
        return buildString {
            appendLine("【可用技能】需要时先 skill_read 读取正文再照做：")
            skills.take(30).forEach { appendLine("- ${it.name}：${it.description}") }
        }.trimEnd()
    }

    private fun parseFrontMatter(text: String): Map<String, String> {
        if (!text.startsWith("---")) return emptyMap()
        val end = text.indexOf("\n---", startIndex = 3)
        if (end < 0) return emptyMap()
        val block = text.substring(3, end)
        return block.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf(':')
                if (idx <= 0) null
                else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
            }
            .toMap()
    }

    private fun firstMeaningfulLine(text: String): String =
        text.lineSequence()
            .map { it.trim().trimStart('#').trim() }
            .firstOrNull { it.isNotBlank() && it != "---" }
            ?.take(60)
            ?: ""

    private companion object {
        val SEED_DEBUG = """
---
name: 手机排错
description: 按步骤定位耗电、卡顿、闪退、通知不响等手机问题
---
# 手机排错

1. 先摸环境：`shell getprop ro.build.version.release`、`shell getprop ro.product.model`。
2. 看崩溃：`shell logcat -d -b crash -t 300`，找 `FATAL EXCEPTION` 和包名。
3. 看异常退出：`shell dumpsys activity exit-info <包名> | head -60`。
4. 看耗电：`shell dumpsys batterystats --charged <包名> | head -80`。
5. 看内存：`shell dumpsys meminfo <包名> | head -40`。
6. 结论必须带证据：贴关键日志行，说清是权限、内存还是版本兼容问题。
""".trimIndent()

        val SEED_LOG = """
---
name: 日志深挖
description: 从 logcat 里定位崩溃、ANR、权限拒绝与厂商定制报错
---
# 日志深挖

1. 全量落盘：`shell logcat -d -v threadtime > /sdcard/logcat.txt`。
2. 只抓崩溃：`shell logcat -d -b crash -v time | tail -200`。
3. 找 ANR：`/data/anr/` 需要 root，或 `shell dumpsys activity lastanr | head -60`。
4. 权限拒绝：`shell logcat -d | grep -i "permission denial" | tail -30`。
5. 厂商定制：小米看 `MiuiBooster`、华为看 `HwSystemManager`、OPPO 看 `OplusHans`。
6. 输出格式：时间戳 + 关键字 + 一行解释，不要整段贴日志。
""".trimIndent()

        val SEED_NET = """
---
name: 网络诊断
description: 排查断流、DNS 失败、代理异常、Wi-Fi 与移动网络切换问题
---
# 网络诊断

1. 连通性：`shell ping -c 3 223.5.5.5`。
2. DNS：`shell ping -c 2 www.baidu.com`，域名不通但 IP 通就是 DNS 问题。
3. 路由：`shell ip route`、`shell ip addr show wlan0`。
4. 代理：`shell settings get global http_proxy`，非空就是全局代理。
5. 抓包前先确认：`shell dumpsys connectivity | grep -i "active network"`。
6. 结论要区分「本地网络问题 / 运营商问题 / App 自身代理配置」。
""".trimIndent()

        val SEED_APK = """
---
name: 应用包分析
description: 查安装包版本、签名、权限、so 架构与安装来源
---
# 应用包分析

1. 定位包：`shell pm list packages | grep 关键词`。
2. 基础信息：`shell dumpsys package <包名> | head -60`。
3. 签名：`shell pm dump <包名> | grep -A3 signatures`。
4. 架构：`shell pm path <包名>` 拿到 apk 路径后 `shell unzip -l <apk> | grep lib/`。
5. 安装来源：`shell pm dump <包名> | grep installerPackageName`。
6. 结论里区分「系统应用 / 用户安装 / 被禁用」，并提示改动风险。
""".trimIndent()
    }
}