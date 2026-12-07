package com.xihe.daylens

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xihe.daylens.data.DayLensDatabase
import com.xihe.daylens.data.TaskEntity
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 本地原型状态；模型抽取与服务端确认接入后由 Repository 替代对应实现。 */
class DayLensViewModel(application: Application) : AndroidViewModel(application) {
    private val dao = DayLensDatabase.get(application).taskDao()
    private val preferences = application.getSharedPreferences("local-preferences", Context.MODE_PRIVATE)

    private val _tasks = MutableStateFlow<List<TaskEntity>>(emptyList())
    val tasks: StateFlow<List<TaskEntity>> = _tasks.asStateFlow()

    private val _sourceText = MutableStateFlow("")
    val sourceText: StateFlow<String> = _sourceText.asStateFlow()

    private val _sharedImportVersion = MutableStateFlow(0)
    val sharedImportVersion: StateFlow<Int> = _sharedImportVersion.asStateFlow()

    private val _draftTitle = MutableStateFlow("")
    val draftTitle: StateFlow<String> = _draftTitle.asStateFlow()

    private val _draftDetail = MutableStateFlow("")
    val draftDetail: StateFlow<String> = _draftDetail.asStateFlow()

    private val _referenceTime = MutableStateFlow("")
    val referenceTime: StateFlow<String> = _referenceTime.asStateFlow()

    private val _preferenceText = MutableStateFlow(preferences.getString("food-preference", "") ?: "")
    val preferenceText: StateFlow<String> = _preferenceText.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _savingDraft = MutableStateFlow(false)
    val savingDraft: StateFlow<Boolean> = _savingDraft.asStateFlow()

    init {
        viewModelScope.launch { dao.observeAll().collect { _tasks.value = it } }
    }

    fun setSourceText(value: String) { _sourceText.value = value }
    fun importSharedText(value: String) {
        _sourceText.value = value
        _sharedImportVersion.value += 1
    }
    fun setDraftTitle(value: String) { _draftTitle.value = value }
    fun setDraftDetail(value: String) { _draftDetail.value = value }
    fun setReferenceTime(value: String) { _referenceTime.value = value }

    fun prepareDraft(): Boolean {
        val source = _sourceText.value.trim()
        if (source.isEmpty()) {
            _message.value = "请先输入需要整理的内容"
            return false
        }
        _draftTitle.value = source.lineSequence().first().take(60)
        _draftDetail.value = ""
        _referenceTime.value = ""
        _message.value = "已创建手动草稿，请核对并填写内容"
        return true
    }

    fun confirmDraft(onSaved: () -> Unit) {
        if (_savingDraft.value) return
        val title = _draftTitle.value.trim()
        if (title.isEmpty()) {
            _message.value = "请填写事项标题"
            return
        }
        val task = TaskEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            detail = _draftDetail.value.trim(),
            sourceText = _sourceText.value.trim(),
            referenceTime = _referenceTime.value.trim(),
        )
        _savingDraft.value = true
        viewModelScope.launch {
            runCatching { dao.insert(task) }
                .onSuccess {
                    _sourceText.value = ""
                    _draftTitle.value = ""
                    _draftDetail.value = ""
                    _referenceTime.value = ""
                    _message.value = "待办已保存在本机"
                    onSaved()
