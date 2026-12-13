package com.example.glmrootagent.core.backup

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 数据备份与恢复：只搬运「用户自己产出的东西」——对话、技能、模板、记忆、定时任务、用量账本。
 * 不包含设置与 API Key，避免一个备份文件泄露凭据。
 *
 * 导出：写成 zip，包含 manifest.json（版本、时间、条目数）。
 * 恢复：先解到缓存目录，逐个覆盖回 filesDir；恢复前调用方必须让用户确认，因为会覆盖同名数据。
 */
object DataBackup {

    private val dirs = listOf("sessions", "skills", "memory")
    private val files = listOf("prompts.json", "schedules.json", "usage.jsonl")

    data class Result(val ok: Boolean, val message: String)

    fun export(context: Context, uri: Uri): Result = runCatching {
        var count = 0
        context.contentResolver.openOutputStream(uri)?.use { raw ->
            ZipOutputStream(raw.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(
                    """
                    {"app":"GLM Root Agent","version":1,"exportedAt":${System.currentTimeMillis()}}
                    """.trimIndent().toByteArray()
                )
                zip.closeEntry()

                dirs.forEach { name ->
                    val dir = File(context.filesDir, name)
                    if (!dir.exists()) return@forEach
                    dir.walkTopDown().filter { it.isFile }.forEach { file ->
                        val relative = file.relativeTo(context.filesDir).path.replace(File.separatorChar, '/')
                        zip.putNextEntry(ZipEntry(relative))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        count++
                    }
                }
                files.forEach { name ->
                    val file = File(context.filesDir, name)
                    if (!file.isFile) return@forEach
                    zip.putNextEntry(ZipEntry(name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++
                }
            }
        } ?: return Result(false, "打不开目标文件，换个目录再试")
        Result(true, "已备份 $count 个文件")
    }.getOrElse { Result(false, "备份失败：${it.message ?: "读写异常"}") }

    fun import(context: Context, uri: Uri): Result = runCatching {
        val staging = File(context.cacheDir, "restore_${System.currentTimeMillis()}").apply { mkdirs() }
        var count = 0
        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) {
                        File(staging, entry.name).mkdirs()
                        continue
                    }
                    val target = File(staging, entry.name)
                    if (!target.canonicalPath.startsWith(staging.canonicalPath + File.separator)) {
                        return Result(false, "备份包里有越界路径（${entry.name}），已停止恢复")
                    }
                    target.parentFile?.mkdirs()
                    target.outputStream().buffered().use { zip.copyTo(it) }
                    count++
                    zip.closeEntry()
                }
            }
        } ?: return Result(false, "打不开这个备份文件")

        if (count == 0) return Result(false, "备份包里没有可恢复的内容")

        // 覆盖前先把旧数据挪到 backup_before_restore，出问题还能捞回来
        val safety = File(context.filesDir, "backup_before_restore_${System.currentTimeMillis()}")
        var restored = 0
        dirs.forEach { name ->
            val source = File(staging, name)
            if (!source.exists()) return@forEach
            val target = File(context.filesDir, name)
            if (target.exists()) {
                target.copyRecursively(File(safety, name), overwrite = true)
            }
            target.mkdirs()
            source.copyRecursively(target, overwrite = true)
            restored++
        }
        files.forEach { name ->
            val source = File(staging, name)
            if (!source.isFile) return@forEach
            val target = File(context.filesDir, name)
            if (target.exists()) {
                File(safety, name).parentFile?.mkdirs()
                target.copyTo(File(safety, name), overwrite = true)
            }
            source.copyTo(target, overwrite = true)
            restored++
        }
        staging.deleteRecursively()

        if (restored == 0) {
            Result(false, "没有识别到可恢复的数据（可能不是本 App 的备份）")
        } else {
            Result(
                true,
                "已恢复 $count 个文件。旧数据已备份到 ${safety.name}/。\n定时任务与技能需要重启 App 才会重新读取。"
            )
        }
    }.getOrElse { Result(false, "恢复失败：${it.message ?: "压缩包损坏"}") }
}