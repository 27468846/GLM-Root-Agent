package com.example.glmrootagent.ui.files

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FileBrowserViewModel(app: Application) : AndroidViewModel(app) {

    data class Entry(
        val name: String,
        val path: String,
        val isDir: Boolean,
        val size: Long,
        val modified: Long
    )

    data class UiState(
        val path: String = "",
        val entries: List<Entry> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
        val editingPath: String? = null,
        val editingText: String = "",
        val sort: Sort = Sort.NAME,
        val showHidden: Boolean = false,
        val query: String = "",
        val searching: Boolean = false,
        val preview: Preview? = null,
        val prompt: Prompt? = null,
        val confirmDelete: String? = null,
        val confirmUnzip: String? = null,
        val toast: String? = null
    )

    enum class PromptKind { NEW_FILE, NEW_FOLDER }

    enum class Sort(val label: String) { NAME("名称"), TIME("时间"), SIZE("大小") }

    data class Prompt(val kind: PromptKind, val value: String = "")

    data class Preview(val path: String, val bitmap: Bitmap, val width: Int, val height: Int)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val fallbackRoot = File(app.filesDir, "workspace").apply { mkdirs() }

    init {
        val start = listOf(File("/sdcard"), fallbackRoot)
            .firstOrNull { it.exists() && it.canRead() } ?: fallbackRoot
        open(start.absolutePath)
    }

    /** .zip 先问一句再解，避免点错就在原地铺一堆文件。 */
    fun askUnzip(path: String) {
        _state.value = _state.value.copy(confirmUnzip = path)
    }

    fun dismissUnzip() {
        _state.value = _state.value.copy(confirmUnzip = null)
    }

    fun confirmUnzipNow() {
        val archive = _state.value.confirmUnzip ?: return
        _state.value = _state.value.copy(confirmUnzip = null, toast = "正在解压…")
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { unzip(File(archive)) }
            _state.value = _state.value.copy(toast = result)
            loadEntries(_state.value.path)
        }
    }

    private fun unzip(archive: File): String {
        if (!archive.isFile) return "文件不存在"
        val target = File(archive.parentFile, archive.name.removeSuffix(".zip").removeSuffix(".ZIP"))
        val created = target.exists() || target.mkdirs()
        if (!created) return "建不了目标目录：${target.absolutePath}"
        val targetPath = target.canonicalPath + File.separator
        var files = 0
        var bytes = 0L
        return runCatching {
            java.util.zip.ZipInputStream(archive.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val out = File(target, entry.name)
                    if (!out.canonicalPath.startsWith(targetPath)) {
                        return "压缩包里有越界路径（${entry.name}），已停止"
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().buffered().use { stream ->
                            bytes += zip.copyTo(stream)
                        }
                        files++
                    }
                    zip.closeEntry()
                    if (files > 5000) return "条目超过 5000 个，已停止"
                }
            }
            "已解压 $files 个文件（${sizeText(bytes)}）到 ${target.name}/"
        }.getOrElse { "解压失败：${it.message ?: "压缩包损坏或没有写权限"}" }
    }

    fun open(path: String) {
        _state.value = _state.value.copy(loading = true, error = null, path = path)
        viewModelScope.launch { loadEntries(path) }
    }

    internal suspend fun loadEntries(path: String) {
        val dir = File(path)
        if (!dir.exists()) {
            _state.value = _state.value.copy(loading = false, entries = emptyList(), error = "目录不存在：$path")
            return
        }
        if (!dir.isDirectory) {
            _state.value = _state.value.copy(loading = false, error = "$path 不是目录")
            return
        }
        val showHidden = _state.value.showHidden
        val list = withContext(Dispatchers.IO) {
            dir.listFiles()?.filter { showHidden || !it.name.startsWith(".") }?.map { file ->
                Entry(
                    name = file.name,
                    path = file.absolutePath,
                    isDir = file.isDirectory,
                    size = if (file.isFile) file.length() else 0L,
                    modified = file.lastModified()
                )
            } ?: emptyList()
        }
        val sorted = sortEntries(list, _state.value.sort)
        val readable = dir.canRead()
        _state.value = _state.value.copy(
            loading = false,
            entries = sorted,
            path = dir.absolutePath,
            error = if (!readable && sorted.isEmpty()) "没有权限读取该目录（root 目录请在终端里操作）" else null
        )
    }

    fun setSort(sort: Sort) {
        _state.value = _state.value.copy(sort = sort)
        if (_state.value.query.isBlank()) open(_state.value.path)
        else _state.value = _state.value.copy(entries = sortEntries(_state.value.entries, sort))
    }

    fun toggleHidden() {
        _state.value = _state.value.copy(showHidden = !_state.value.showHidden)
        open(_state.value.path)
    }

    fun setQuery(value: String) {
        _state.value = _state.value.copy(query = value)
        if (value.isBlank()) {
            open(_state.value.path)
            return
        }
        _state.value = _state.value.copy(searching = true)
        viewModelScope.launch {
            val root = File(_state.value.path)
            val keyword = value.trim().lowercase()
            val hits = withContext(Dispatchers.IO) {
                val out = ArrayList<Entry>()
                fun walk(dir: File, depth: Int) {
                    if (depth > 6 || out.size >= 200) return
                    val children = runCatching { dir.listFiles() }.getOrNull() ?: return
                    for (child in children) {
                        if (out.size >= 200) return
                        if (child.name.lowercase().contains(keyword)) {
                            out.add(
                                Entry(
                                    name = child.absolutePath.removePrefix(root.absolutePath).removePrefix("/"),
                                    path = child.absolutePath,
                                    isDir = child.isDirectory,
                                    size = if (child.isFile) child.length() else 0L,
                                    modified = child.lastModified()
                                )
                            )
                        }
                        if (child.isDirectory) walk(child, depth + 1)
                    }
                }
                walk(root, 0)
                out
            }
            _state.value = _state.value.copy(searching = false, entries = hits)
        }
    }

    fun up() {
        val parent = File(_state.value.path).parentFile ?: return
        open(parent.absolutePath)
    }

    fun refresh() = open(_state.value.path)

    fun openPreview(entry: Entry) {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(entry.path, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeFile(entry.path, options)
                        ?: error("无法解码图片")
                }
            }
            decoded.fold(
                onSuccess = { bitmap ->
                    _state.value = _state.value.copy(
                        loading = false,
                        preview = Preview(entry.path, bitmap, bitmap.width, bitmap.height)
                    )
                },
                onFailure = { _state.value = _state.value.copy(loading = false, toast = "预览失败：${it.message}") }
            )
        }
    }

    fun closePreview() {
        _state.value = _state.value.copy(preview = null)
    }

    fun startEdit(entry: Entry) {
        _state.value = _state.value.copy(loading = true)
        viewModelScope.launch { loadText(entry) }
    }

    internal suspend fun loadText(entry: Entry) {
        val file = File(entry.path)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (file.length() > 2L * 1024 * 1024) {
                    return@runCatching Result.failure<String>(IllegalStateException("文件超过 2MB，不支持编辑"))
                }
                val bytes = file.readBytes()
                if (bytes.any { it == 0.toByte() }) {
                    return@runCatching Result.failure<String>(IllegalStateException("这是二进制文件，不能当文本编辑"))
                }
                Result.success(String(bytes, Charsets.UTF_8))
            }.getOrElse { Result.failure(it) }
        }
        result.fold(
            onSuccess = { text ->
                _state.value = _state.value.copy(
                    loading = false,
                    editingPath = entry.path,
                    editingText = text
                )
            },
            onFailure = { error ->
                _state.value = _state.value.copy(loading = false, error = error.message)
            }
        )
    }

    fun updateEditing(text: String) {
        _state.value = _state.value.copy(editingText = text)
    }

    fun cancelEdit() {
        _state.value = _state.value.copy(editingPath = null, editingText = "")
    }

    fun saveEdit() {
        val path = _state.value.editingPath ?: return
        val text = _state.value.editingText
        viewModelScope.launch { writeText(path, text) }
    }

    internal suspend fun writeText(path: String, text: String) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (file.exists()) {
                    val backup = File(file.parentFile, file.name + ".bak")
                    file.copyTo(backup, overwrite = true)
                }
                file.parentFile?.mkdirs()
                file.writeText(text)
                file.length()
            }
        }
        result.fold(
            onSuccess = { length ->
                _state.value = _state.value.copy(
                    editingPath = null,
                    editingText = "",
                    toast = "已保存（${length} 字节，原文件备份为 .bak）"
                )
                loadEntries(_state.value.path)
            },
            onFailure = { _state.value = _state.value.copy(toast = "保存失败：${it.message}") }
        )
    }

    fun askPrompt(kind: PromptKind) {
        _state.value = _state.value.copy(prompt = Prompt(kind))
    }

    fun updatePrompt(value: String) {
        _state.value.prompt?.let { _state.value = _state.value.copy(prompt = it.copy(value = value)) }
    }

    fun dismissPrompt() {
        _state.value = _state.value.copy(prompt = null)
    }

    fun submitPrompt() {
        val prompt = _state.value.prompt ?: return
        val name = prompt.value.trim()
        if (name.isEmpty() || name.contains('/')) {
            _state.value = _state.value.copy(toast = "名字不能为空，也不能带 /")
            return
        }
        val target = File(_state.value.path, name)
        val ok = if (prompt.kind == PromptKind.NEW_FOLDER) {
            target.mkdirs() || target.exists()
        } else {
            runCatching { target.createNewFile() }.getOrDefault(false)
        }
        _state.value = _state.value.copy(
            prompt = null,
            toast = if (ok) "已创建 $name" else "创建失败，可能已存在或没有权限"
        )
        refresh()
    }

    fun askDelete(path: String) {
        _state.value = _state.value.copy(confirmDelete = path)
    }

    fun dismissDelete() {
        _state.value = _state.value.copy(confirmDelete = null)
    }

    fun confirmDeleteNow() {
        val path = _state.value.confirmDelete ?: return
        val ok = runCatching { File(path).delete() }.getOrDefault(false)
        _state.value = _state.value.copy(
            confirmDelete = null,
            toast = if (ok) "已删除" else "删除失败（可能没有权限）"
        )
        refresh()
    }

    fun consumeToast() {
        _state.value = _state.value.copy(toast = null)
    }

    private fun sortEntries(entries: List<Entry>, sort: Sort): List<Entry> = when (sort) {
        Sort.NAME -> entries.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() }))
        Sort.TIME -> entries.sortedWith(compareByDescending<Entry> { it.modified }.thenBy { it.name.lowercase() })
            .sortedWith(compareBy { !it.isDir })
        Sort.SIZE -> entries.sortedWith(compareByDescending<Entry> { it.size }.thenBy { it.name.lowercase() })
            .sortedWith(compareBy { !it.isDir })
    }

    companion object {
        fun sizeText(size: Long): String = when {
            size >= 1024L * 1024L -> "%.1f MB".format(size / 1024.0 / 1024.0)
            size >= 1024L -> "%.1f KB".format(size / 1024.0)
            else -> "$size B"
        }

        fun timeText(millis: Long): String =
            if (millis <= 0) "-" else SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
    }
}