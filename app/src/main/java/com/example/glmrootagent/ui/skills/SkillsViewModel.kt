package com.example.glmrootagent.ui.skills

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.glmrootagent.core.skill.SkillInfo
import com.example.glmrootagent.core.skill.SkillRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class SkillsViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SkillRepository(app)

    data class UiState(
        val skills: List<SkillInfo> = emptyList(),
        val current: SkillInfo? = null,
        val draft: String = "",
        val dirty: Boolean = false,
        val newDialog: Boolean = false,
        val newName: String = "",
        val importDialog: Boolean = false,
        val importUrl: String = "",
        val busy: Boolean = false,
        val toast: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        repo.ensureSeeded()
        refresh()
    }

    fun toggle(skill: SkillInfo) {
        repo.setEnabled(skill.name, !skill.enabled)
        refresh()
        _state.value = _state.value.copy(
            toast = if (skill.enabled) "已停用 ${skill.name}，对话时不再提示它" else "已启用 ${skill.name}"
        )
    }

    fun refresh() {
        _state.value = _state.value.copy(skills = repo.list())
    }

    fun open(skill: SkillInfo) {
        _state.value = _state.value.copy(
            current = skill,
            draft = repo.body(skill.file),
            dirty = false
        )
    }

    fun closeEditor() {
        _state.value = _state.value.copy(current = null, draft = "", dirty = false)
    }

    fun updateDraft(text: String) {
        _state.value = _state.value.copy(draft = text, dirty = true)
    }

    fun saveCurrent() {
        val skill = _state.value.current ?: return
        repo.update(skill.file, _state.value.draft)
            .onSuccess {
                _state.value = _state.value.copy(dirty = false, toast = "已保存")
                refresh()
            }
            .onFailure { _state.value = _state.value.copy(toast = "保存失败：${it.message}") }
    }

    fun deleteCurrent() {
        val skill = _state.value.current ?: return
        val ok = repo.delete(skill.file)
        _state.value = _state.value.copy(
            current = null,
            draft = "",
            dirty = false,
            toast = if (ok) "已删除 ${skill.name}" else "删除失败"
        )
        refresh()
    }

    fun showNewDialog(show: Boolean) {
        _state.value = _state.value.copy(newDialog = show, newName = "")
    }

    fun updateNewName(name: String) {
        _state.value = _state.value.copy(newName = name)
    }

    fun createNew() {
        val name = _state.value.newName.trim()
        if (name.isEmpty()) {
            _state.value = _state.value.copy(toast = "先取名")
            return
        }
        repo.saveAs(name, repo.template(name))
            .onSuccess { file ->
                _state.value = _state.value.copy(newDialog = false, newName = "")
                refresh()
                repo.list().firstOrNull { it.file.absolutePath == file.absolutePath }?.let { open(it) }
            }
            .onFailure { _state.value = _state.value.copy(toast = "创建失败：${it.message}") }
    }

    fun showImportDialog(show: Boolean) {
        _state.value = _state.value.copy(importDialog = show, importUrl = "")
    }

    fun updateImportUrl(url: String) {
        _state.value = _state.value.copy(importUrl = url)
    }

    fun importFromUrl() {
        val url = _state.value.importUrl.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            _state.value = _state.value.copy(toast = "需要 http/https 链接")
            return
        }
        _state.value = _state.value.copy(busy = true)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { fetch(url) }
            result.fold(
                onSuccess = { text ->
                    repo.importText("", text)
                        .onSuccess { file ->
                            _state.value = _state.value.copy(
                                busy = false,
                                importDialog = false,
                                importUrl = "",
                                toast = "已导入 ${file.nameWithoutExtension}"
                            )
                            refresh()
                        }
                        .onFailure { error ->
                            _state.value = _state.value.copy(busy = false, toast = "导入失败：${error.message}")
                        }
                },
                onFailure = { error ->
                    _state.value = _state.value.copy(busy = false, toast = "下载失败：${error.message}")
                }
            )
        }
    }

    private fun fetch(url: String): Result<String> = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "GLMRootAgent")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) error("HTTP $code")
            val bytes = connection.inputStream.use { it.readBytes() }
            if (bytes.size > 512 * 1024) error("文件超过 512KB，不像技能文件")
            String(bytes, Charsets.UTF_8)
        } finally {
            connection.disconnect()
        }
    }

    fun consumeToast() {
        _state.value = _state.value.copy(toast = null)
    }
}