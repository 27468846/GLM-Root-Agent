package com.example.glmrootagent.core.tool

import java.util.concurrent.TimeUnit

/** 统一的命令执行口子：有 Root 走 su，没有就走普通 shell。 */
object ShellRunner {

    data class Result(
        val ok: Boolean,
        val output: String,
        val exitCode: Int
    )

    private const val MAX_CHARS = 16_000

    fun run(command: String, asRoot: Boolean, timeoutSeconds: Int = 20): Result {
        val argv = if (asRoot) listOf("su", "-c", command) else listOf("sh", "-c", command)
        return runCatching {
            val process = ProcessBuilder(argv)
                .redirectErrorStream(true)
                .start()

            val buffer = StringBuilder()
            val reader = Thread {
                runCatching {
                    process.inputStream.bufferedReader().forEachLine { line ->
                        if (buffer.length < MAX_CHARS) buffer.appendLine(line)
                    }
                }
            }.apply { isDaemon = true; start() }

            val finished = process.waitFor(timeoutSeconds.toLong(), TimeUnit.SECONDS)
            if (!finished) {
                runCatching { process.destroyForcibly() }
                reader.join(800)
                return Result(
                    false,
                    buffer.toString().take(MAX_CHARS) + "\n[命令超时，已终止]",
                    -1
                )
            }
            reader.join(1200)
            val code = runCatching { process.exitValue() }.getOrDefault(-1)
            val text = buffer.toString().trim().ifBlank { "（命令没有输出）" }
            Result(code == 0, text, code)
        }.getOrElse {
            Result(false, "命令执行失败：${it.message ?: it.javaClass.simpleName}", -1)
        }
    }
}