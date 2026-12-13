package com.example.glmrootagent.core.terminal

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * 一个常驻的交互式 shell。参考 dsh-go 的终端形态，但不接 PTY：
 * 用 ProcessBuilder 起 sh/su，stdin 写命令，stdout 按行回调。
 *
 * 没有 tty 就没有提示符，所以每条命令后面自动追加一个哨兵 echo，
 * 读到哨兵就说明这条命令执行完了，可以据此判断「空闲 / 忙」。
 */
class ShellSession(
    private val workDir: File,
    private val onLine: (Line) -> Unit
) {

    data class Line(val text: String, val kind: Kind)

    enum class Kind { INPUT, OUTPUT, SYSTEM, ERROR }

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: Thread? = null

    @Volatile
    private var busy = false

    val isRunning: Boolean get() = process?.isAlive == true
    val isBusy: Boolean get() = busy

    fun start(asRoot: Boolean): Boolean {
        close()
        return runCatching {
            val builder = if (asRoot) {
                ProcessBuilder("su")
            } else {
                ProcessBuilder("sh")
            }
            builder.directory(workDir)
            builder.environment()["TERM"] = "xterm-256color"
            builder.environment()["PS1"] = ""
            builder.redirectErrorStream(true)
            val proc = builder.start()
            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
            onLine(Line(if (asRoot) "root shell 已启动" else "shell 已启动（普通用户）", Kind.SYSTEM))

            reader = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { input ->
                        var current = StringBuilder()
                        var line = input.readLine()
                        while (line != null) {
                            val clean = ANSI.replace(line, "")
                            if (clean.startsWith(SENTINEL_PREFIX)) {
                                busy = false
                                val code = clean.removePrefix(SENTINEL_PREFIX).trim()
                                if (current.isNotEmpty()) {
                                    onLine(Line(current.toString().trimEnd(), Kind.OUTPUT))
                                    current = StringBuilder()
                                }
                                onLine(Line("— 完成 exit=$code —", Kind.SYSTEM))
                            } else {
                                // 合并连续输出，避免刷屏成上千行
                                if (current.length > 400) {
                                    onLine(Line(current.toString().trimEnd(), Kind.OUTPUT))
                                    current = StringBuilder()
                                }
                                if (current.isNotEmpty()) current.append('\n')
                                current.append(clean)
                            }
                            line = input.readLine()
                        }
                    }
                }.onFailure {
                    onLine(Line("读取输出中断：${it.message}", Kind.ERROR))
                }
                val exit = runCatching { process?.exitValue() }.getOrDefault(-1)
                onLine(Line("shell 已退出（exit=$exit）", Kind.SYSTEM))
                busy = false
            }.apply {
                isDaemon = true
                name = "agent-shell-reader"
                start()
            }
            true
        }.getOrElse {
            onLine(Line("启动 shell 失败：${it.message}", Kind.ERROR))
            false
        }
    }

    /** 写一条命令，并追加哨兵；返回是否写入成功。 */
    fun submit(command: String): Boolean {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return false
        if (!isRunning) {
            onLine(Line("shell 不在运行，请先点「重启」", Kind.ERROR))
            return false
        }
        return runCatching {
            onLine(Line(trimmed, Kind.INPUT))
            busy = true
            val tag = "${SENTINEL_PREFIX}\$?"
            val payload = buildString {
                append(trimmed)
                append('\n')
                append("echo \"$tag\"")
                append('\n')
            }
            writer?.write(payload)
            writer?.flush()
            true
        }.getOrElse {
            busy = false
            onLine(Line("写入失败：${it.message}", Kind.ERROR))
            false
        }
    }

    fun interrupt() {
        runCatching { process?.destroy() }
        busy = false
        onLine(Line("已终止当前 shell", Kind.SYSTEM))
    }

    fun close() {
        busy = false
        runCatching { writer?.close() }
        runCatching { process?.destroy() }
        reader?.interrupt()
        writer = null
        process = null
        reader = null
    }

    companion object {
        private const val SENTINEL_PREFIX = "__AGENT_DONE__"
        private val ANSI = Regex("\\u001B\\[[0-9;?]*[ -/]*[@-~]")
    }
}