package com.example.glmrootagent.ui.terminal

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import com.example.glmrootagent.core.terminal.ShellSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class TerminalViewModel(app: Application) : AndroidViewModel(app) {

    data class UiState(
        val lines: List<ShellSession.Line> = emptyList(),
        val input: String = "",
        val history: List<String> = emptyList(),
        val rootMode: Boolean = false,
        val busy: Boolean = false,
        val snippets: List<String> = emptyList(),
        val toast: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val workDir = File(app.filesDir, "terminal").apply { mkdirs() }
    private val prefs = app.getSharedPreferences("terminal", Context.MODE_PRIVATE)

    private val session = ShellSession(workDir) { line -> append(line) }

    init {
        val saved = prefs.getString("history", "").orEmpty()
            .lineSequence().filter { it.isNotBlank() }.toList().takeLast(100)
        val snippets = prefs.getString("snippets", "").orEmpty()
            .lineSequence().filter { it.isNotBlank() }.toList().takeLast(12)
        _state.value = _state.value.copy(history = saved, snippets = snippets)
        session.start(asRoot = false)
        append(ShellSession.Line("提示：普通 shell 以 App 身份运行；需要改系统再切 root 模式。", ShellSession.Kind.SYSTEM))
        append(ShellSession.Line("输入 help 看可用示例命令。", ShellSession.Kind.SYSTEM))
    }

    private fun append(line: ShellSession.Line) {
        _state.value = _state.value.copy(
            lines = (_state.value.lines + line).takeLast(MAX_LINES),
            busy = session.isBusy
        )
    }

    fun updateInput(value: String) {
        _state.value = _state.value.copy(input = value)
    }

    fun send() {
        val raw = _state.value.input
        if (raw.isBlank()) return
        val command = raw.trim()
        if (command == "help") {
            _state.value = _state.value.copy(
                input = "",
                history = (_state.value.history + command).takeLast(100)
            )
            HELP.forEach { append(ShellSession.Line(it, ShellSession.Kind.SYSTEM)) }
            return
        }
        if (command == "clear" || command == "cls") {
            _state.value = _state.value.copy(input = "", lines = emptyList())
            return
        }
        val ok = session.submit(command)
        val history = if (ok) (_state.value.history + command).takeLast(100) else _state.value.history
        prefs.edit().putString("history", history.joinToString("\n")).apply()
        _state.value = _state.value.copy(input = "", history = history)
    }

    fun useHistory(offsetFromEnd: Int) {
        val history = _state.value.history
        if (history.isEmpty()) return
        val index = (history.size - 1 - offsetFromEnd).coerceIn(0, history.lastIndex)
        _state.value = _state.value.copy(input = history[index])
    }

    fun addSnippet() {
        val command = _state.value.input.trim()
        if (command.isEmpty()) {
            _state.value = _state.value.copy(toast = "输入框是空的")
            return
        }
        val next = (_state.value.snippets + command).distinct().takeLast(12)
        prefs.edit().putString("snippets", next.joinToString("\n")).apply()
        _state.value = _state.value.copy(snippets = next, toast = "已收藏片段")
    }

    fun removeSnippet(command: String) {
        val next = _state.value.snippets - command
        prefs.edit().putString("snippets", next.joinToString("\n")).apply()
        _state.value = _state.value.copy(snippets = next, toast = "已移除片段")
    }

    fun restart(asRoot: Boolean) {
        session.start(asRoot)
        _state.value = _state.value.copy(rootMode = asRoot)
    }

    fun runQuick(command: String) {
        _state.value = _state.value.copy(input = command)
        send()
    }

    fun interrupt() {
        session.interrupt()
        _state.value = _state.value.copy(busy = false)
    }

    fun clear() {
        _state.value = _state.value.copy(lines = emptyList())
    }

    fun consumeToast() {
        _state.value = _state.value.copy(toast = null)
    }

    override fun onCleared() {
        session.close()
        super.onCleared()
    }

    private companion object {
        const val MAX_LINES = 800

        val HELP = listOf(
            "常用：",
            "  pwd / ls -la / cd /sdcard",
            "  df -h                      查看分区",
            "  dumpsys battery            电池状态",
            "  dumpsys meminfo <包名>     内存占用",
            "  logcat -d -t 200           最近日志",
            "  pm list packages | grep xx 查包名",
            "  getprop ro.product.model   机型",
            "  clear                      清屏",
            "切 root 模式后可以直接读写 /data 等目录。"
        )
    }
}