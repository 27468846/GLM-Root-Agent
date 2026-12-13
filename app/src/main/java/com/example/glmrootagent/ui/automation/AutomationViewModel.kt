package com.example.glmrootagent.ui.automation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.glmrootagent.core.schedule.HeadlessAgent
import com.example.glmrootagent.core.schedule.Schedule
import com.example.glmrootagent.core.schedule.ScheduleScheduler
import com.example.glmrootagent.core.schedule.ScheduleStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AutomationViewModel(app: Application) : AndroidViewModel(app) {

    data class UiState(
        val items: List<Schedule> = emptyList(),
        val editing: Schedule? = null,
        val running: Set<String> = emptySet(),
        val toast: String? = null
    )

    private val store = ScheduleStore(app)
    private val _state = MutableStateFlow(UiState(items = store.all()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun refresh() {
        _state.value = _state.value.copy(items = store.all())
    }

    fun edit(schedule: Schedule?) {
        _state.value = _state.value.copy(editing = schedule)
    }

    fun save(schedule: Schedule) {
        if (schedule.title.isBlank() || schedule.prompt.isBlank()) {
            _state.value = _state.value.copy(toast = "标题和内容都要填")
            return
        }
        val saved = store.upsert(schedule.copy(enabled = true))
        ScheduleScheduler.schedule(getApplication(), saved)
        _state.value = _state.value.copy(editing = null, items = store.all(), toast = "已保存，明天 ${clock(saved)} 生效")
    }

    fun toggle(schedule: Schedule) {
        val next = store.upsert(schedule.copy(enabled = !schedule.enabled))
        if (next.enabled) ScheduleScheduler.schedule(getApplication(), next)
        else ScheduleScheduler.cancel(getApplication(), next.id)
        _state.value = _state.value.copy(items = store.all())
    }

    fun delete(id: String) {
        ScheduleScheduler.cancel(getApplication(), id)
        store.remove(id)
        _state.value = _state.value.copy(items = store.all(), toast = "已删除")
    }

    fun runNow(schedule: Schedule) {
        if (schedule.id in _state.value.running) return
        _state.value = _state.value.copy(running = _state.value.running + schedule.id)
        viewModelScope.launch {
            val result = HeadlessAgent.run(getApplication(), schedule.prompt)
            val ok = result.isSuccess
            val text = result.getOrElse { it.message ?: "运行失败" }
            store.markRun(schedule.id, ok, text)
            _state.value = _state.value.copy(
                running = _state.value.running - schedule.id,
                items = store.all(),
                toast = if (ok) "跑完了，结果已写回任务" else "运行失败：$text"
            )
        }
    }

    fun consumeToast() {
        _state.value = _state.value.copy(toast = null)
    }

    companion object {
        fun clock(schedule: Schedule): String =
            "%02d:%02d".format(schedule.hour, schedule.minute)
    }
}