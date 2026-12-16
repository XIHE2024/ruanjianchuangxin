package com.xihe.daylens.ui

import android.app.DatePickerDialog
import android.net.Uri
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xihe.daylens.DayLensViewModel
import com.xihe.daylens.data.TaskDraft
import com.xihe.daylens.data.inZone
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDay = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
private val tableDay = DateTimeFormatter.ofPattern("MM/dd", Locale.CHINA)

@Composable
internal fun TaskEditorScreen(modifier: Modifier, viewModel: DayLensViewModel, onConfirmed: () -> Unit) {
    val input by viewModel.input.collectAsStateWithLifecycle()
    val saving by viewModel.savingDraft.collectAsStateWithLifecycle()
    val importVersion by viewModel.sharedImportVersion.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val selected = input.drafts.filter { it.selected }
    var image by rememberSaveable(importVersion) { mutableStateOf<String?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) image = uri.toString()
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("一句话记待办", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold)
            if (input.sourceText.isBlank()) {
                TextButton(onClick = { viewModel.setSentence(SAMPLE_TEXT) }) { Text("试试示例") }
            }
        }
        Surface(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)) {
                OutlinedTextField(
                    value = input.sourceText,
                    onValueChange = { viewModel.setSentence(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("输入或粘贴一句话") },
                    placeholder = { Text("明天下午三点在图书馆开组会") },
                    minLines = 3, maxLines = 6,
                    shape = RoundedCornerShape(12.dp),
                    enabled = !saving,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    ReferenceDate(input.referenceDay) { viewModel.setSentence(input.sourceText, it) }
                    TextButton(onClick = { imagePicker.launch("image/*") }) { Text("对照截图") }
                }
                image?.let { uri ->
                    AndroidView(
                        factory = { ImageView(it).apply { adjustViewBounds = true } },
                        update = { it.setImageURI(Uri.parse(uri)) },
                        modifier = Modifier.fillMaxWidth().height(156.dp),
                    )
                    TextButton(onClick = { image = null }) { Text("仅供对照，收起截图") }
                }
            }
        }
        if (input.drafts.isEmpty()) {
            Text(
                when {
                    input.recognizing -> "正在整理…"
                    input.sourceText.isBlank() -> "输入后自动识别时间、事项和地点。多件事可以分行写。"
                    else -> "请写下要做的事。"
                },
                style = MaterialTheme.typography.bodyMedium, color = muted,
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("识别结果", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                Text("点击行可修改", style = MaterialTheme.typography.bodySmall, color = muted)
            }
            key(input.sourceText, input.referenceDay, importVersion) {
                DraftTable(input.drafts, viewModel::updateDraft)
            }
            val note = when {
                selected.any { it.title.isBlank() } -> "请展开空白事项，补充要做的事。"
                selected.any { it.scheduledAt == null } -> "未识别到完整时间的事项将放在“未定时间”，可展开补充。"
                else -> "只保存勾选的事项。修改原句会重新识别。"
            }
            Text(note, style = MaterialTheme.typography.bodySmall, color = muted)
            Button(
                onClick = {
                    focus.clearFocus()
                    viewModel.confirmDraft(onConfirmed)
                },
                enabled = !saving && selected.isNotEmpty() && selected.all { it.title.isNotBlank() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(if (saving) "保存中…" else "确认保存 ${selected.size} 条待办") }
        }
    }
}

@Composable
private fun ReferenceDate(value: LocalDate?, onChange: (LocalDate) -> Unit) {
    val context = LocalContext.current
    val day = value ?: LocalDate.now()
    var picking by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { picking = true }) {
        Text("参考日期  ${day.format(shortDay)}")
    }
    if (picking) {
        DisposableEffect(context) {
            val dialog = DatePickerDialog(context, { _, year, month, date ->
                picking = false
                onChange(LocalDate.of(year, month + 1, date))
            }, day.year, day.monthValue - 1, day.dayOfMonth)
            dialog.setOnCancelListener { picking = false }
            dialog.show()
            onDispose { dialog.dismiss() }
        }
    }
}

@Composable
private fun DraftTable(drafts: List<TaskDraft>, onUpdate: (Int, TaskDraft) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf<Int?>(null) }
    val zone = ZoneId.systemDefault()
    // 索引始终对应原文顺序，改期触发重排时仍能编辑同一条记录。
    val rows = remember(drafts) {
        drafts.withIndex().sortedWith(compareBy({ it.value.scheduledAt == null }, { it.value.scheduledAt }))
    }
    Surface(shape = RoundedCornerShape(16.dp)) {
        Column {
            TaskTableHeader(preview = true)
            rows.forEachIndexed { position, (index, draft) ->
                key(index) {
                    val time = draft.scheduledAt?.inZone(zone)
                    val date = time?.let {
                        if (it.year == LocalDate.now(zone).year) it.format(tableDay) else "${it.year}\n${it.format(tableDay)}"
                    }
                    TaskTableRow(
                        time = if (time == null) draft.timeHint.ifBlank { "待定" } else "$date\n${time.format(clockFormat)}",
                        title = draft.title, location = draft.location, checked = draft.selected,
                        preview = true, expanded = expanded == index,
                        onCheck = { onUpdate(index, draft.copy(selected = it)) },
                        onExpand = { expanded = if (expanded == index) null else index },
                    )
                    if (expanded == index) {
                        DraftFields(draft) { onUpdate(index, it) }
                    }
                    if (position < rows.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun DraftFields(draft: TaskDraft, onChange: (TaskDraft) -> Unit) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (draft.timeHint.isNotBlank()) {
            Text("请核对时间「${draft.timeHint}」", color = MaterialTheme.colorScheme.primary)
        }
        ScheduleField(draft.scheduledAt) { onChange(draft.copy(scheduledAt = it, timeHint = "")) }
        OutlinedTextField(
            draft.title, { onChange(draft.copy(title = it)) }, label = { Text("事项") },
            modifier = Modifier.fillMaxWidth(), isError = draft.title.isBlank(),
        )
        OutlinedTextField(
            draft.location, { onChange(draft.copy(location = it)) }, label = { Text("地点") },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
        )
        OutlinedTextField(
            draft.detail, { onChange(draft.copy(detail = it)) }, label = { Text("备注") },
            modifier = Modifier.fillMaxWidth(), maxLines = 4,
        )
    }
}
