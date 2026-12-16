package com.xihe.daylens

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xihe.daylens.data.DayLensDatabase
import com.xihe.daylens.data.TaskEntity
import com.xihe.daylens.data.chronological
import com.xihe.daylens.data.TaskDraft
import com.xihe.daylens.data.TaskSentenceParser
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TaskInput(
    val sourceText: String = "",
    val referenceDay: LocalDate? = null,
    val drafts: List<TaskDraft> = emptyList(),
    val recognizing: Boolean = false,
)

/** 本地原型状态；模型抽取与服务端确认接入后由 Repository 替代对应实现。 */
class DayLensViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = DayLensDatabase.get(application).taskDao()
    private val preferences = application.getSharedPreferences("local-preferences", Context.MODE_PRIVATE)

    private val _tasks = MutableStateFlow<List<TaskEntity>>(emptyList())
    val tasks: StateFlow<List<TaskEntity>> = _tasks.asStateFlow()

    private val _input = MutableStateFlow(TaskInput())
    val input = _input.asStateFlow()

    private val _sharedImportVersion = MutableStateFlow(0)
    val sharedImportVersion: StateFlow<Int> = _sharedImportVersion.asStateFlow()

    private val _preferenceText = MutableStateFlow(preferences.getString("food-preference", "") ?: "")
    val preferenceText: StateFlow<String> = _preferenceText.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _savingDraft = MutableStateFlow(false)
    val savingDraft: StateFlow<Boolean> = _savingDraft.asStateFlow()

    init {
        viewModelScope.launch {
            dao.observeAll().collect { rows ->
                _tasks.value = withContext(Dispatchers.Default) { rows.chronological() }
            }
        }
    }

    private var recognition: Job? = null

    fun setSentence(text: String, referenceDay: LocalDate? = _input.value.referenceDay) {
        if (!_savingDraft.value) recognize(text, referenceDay)
    }

    fun importSharedText(value: String) {
        recognize(value, null)
        _sharedImportVersion.value += 1
    }

    private fun recognize(source: String, referenceDay: LocalDate?) {
        recognition?.cancel()
        val request = TaskInput(source, referenceDay, recognizing = source.isNotBlank())
        _input.value = request
        if (!request.recognizing) return
        recognition = viewModelScope.launch {
            delay(250)
            val zone = ZoneId.systemDefault()
            val rows = withContext(Dispatchers.Default) {
                TaskSentenceParser.parse(source, referenceDay ?: LocalDate.now(zone), zone)
            }
            _input.value = request.copy(drafts = rows, recognizing = false)
        }
    }

    fun updateDraft(index: Int, draft: TaskDraft) {
        val input = _input.value
        if (_savingDraft.value || index !in input.drafts.indices) return
        val rows = input.drafts.toMutableList()
        rows[index] = draft
        _input.value = input.copy(drafts = rows)
    }

    fun confirmDraft(onSaved: () -> Unit) {
        val input = _input.value
        if (_savingDraft.value || input.recognizing) return
        val selected = input.drafts.filter { it.selected }
        if (selected.isEmpty() || selected.any { it.title.isBlank() }) {
            _message.value = "请勾选待办并补全事项"
            return
        }
        val now = System.currentTimeMillis()
        val tasks = selected.mapIndexed { index, draft ->
            TaskEntity(
                id = UUID.randomUUID().toString(),
                title = draft.title.trim(),
                detail = draft.detail.trim(),
                sourceText = draft.sourceText,
                referenceTime = input.referenceDay?.toString().orEmpty(),
                scheduledAt = draft.scheduledAt,
                createdAt = now + index,
                location = draft.location.trim().ifEmpty { null },
                timeHint = draft.timeHint.ifEmpty { null },
            )
        }
        _savingDraft.value = true
        viewModelScope.launch {
            try {
                dao.insert(tasks)
                if (_input.value === input) {
                    _input.value = TaskInput()
                    _message.value = "已保存 ${tasks.size} 条待办"
                    onSaved()
                }
            } catch (error: android.database.SQLException) {
                _message.value = "保存失败，草稿已保留，请重试"
            } finally {
                _savingDraft.value = false
            }
        }
    }

    fun setDone(task: TaskEntity, done: Boolean) {
        viewModelScope.launch {
            runCatching { dao.setDone(task.id, done) }
                .onFailure { _message.value = "更新失败，请重试" }
        }
    }

    fun reschedule(task: TaskEntity, time: Long?) {
        viewModelScope.launch {
            runCatching { dao.reschedule(task.id, time) }
                .onFailure { _message.value = "修改时间失败，请重试" }
        }
    }

    fun deleteTask(task: TaskEntity) {
        viewModelScope.launch {
            runCatching { dao.delete(task) }
                .onFailure { _message.value = "删除失败，请重试" }
        }
    }

    fun setPreference(value: String) { _preferenceText.value = value }

    fun savePreference() {
        if (preferences.edit().putString("food-preference", _preferenceText.value.trim()).commit()) {
            _message.value = "偏好已保存在本机"
        } else {
            _message.value = "偏好保存失败"
        }
    }

    fun dismissMessage() { _message.value = null }
}
