package com.xihe.daylens.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xihe.daylens.DayLensViewModel
import com.xihe.daylens.data.TaskEntity
import com.xihe.daylens.data.inZone
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val monthDay = DateTimeFormatter.ofPattern("M月d日 E", Locale.CHINA)
private val fullDay = DateTimeFormatter.ofPattern("yyyy年M月d日 E", Locale.CHINA)

private fun dateLabel(day: LocalDate?, today: LocalDate): String = when (day) {
    null -> "未定时间"
    today -> "今天  ·  ${day.format(monthDay)}"
    today.plusDays(1) -> "明天  ·  ${day.format(monthDay)}"
    else -> day.format(if (day.year == today.year) monthDay else fullDay)
}

@Composable
internal fun TasksScreen(modifier: Modifier, viewModel: DayLensViewModel, onAdd: () -> Unit) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    TaskList(modifier, tasks, onAdd, viewModel::setDone, viewModel::reschedule, viewModel::deleteTask)
}

@Composable
internal fun TaskList(
    modifier: Modifier,
    tasks: List<TaskEntity>,
    onAdd: () -> Unit,
    onDone: (TaskEntity, Boolean) -> Unit,
    onReschedule: (TaskEntity, Long?) -> Unit,
    onDelete: (TaskEntity) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val today by produceState(LocalDate.now(zone), zone) {
        while (true) {
            value = LocalDate.now(zone)
            val midnight = value.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            delay((midnight - System.currentTimeMillis()).coerceAtLeast(1000))
        }
    }
    val groups = remember(tasks, zone) { tasks.groupBy { it.scheduledAt?.inZone(zone)?.toLocalDate() } }
    val completed = tasks.count { it.done }
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp)) {
        item(key = "heading") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("待办表", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "待完成 ${tasks.size - completed}  ·  已完成 $completed",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Button(onClick = onAdd, contentPadding = PaddingValues(horizontal = 16.dp)) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("新建", modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
        if (tasks.isEmpty()) {
            item {
                Surface(Modifier.fillMaxWidth().padding(top = 24.dp), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("还没有待办", style = MaterialTheme.typography.titleMedium)
                        Text("点右上角“新建”，用一句话写下要做的事。", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        groups.forEach { (date, entries) ->
            item(key = "day-$date") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, top = 24.dp, bottom = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        dateLabel(date, today),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (date == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text("${entries.size} 项", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            itemsIndexed(entries, key = { _, task -> task.id }) { index, task ->
                val expanded = expandedId == task.id
                val first = index == 0
                val last = index == entries.lastIndex
                val shape = when {
                    first && last -> RoundedCornerShape(16.dp)
                    first -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                    last -> RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
                    else -> RectangleShape
                }
                Surface(shape = shape) {
                    Column {
                        if (first) TaskTableHeader()
                        TaskTableRow(
                            time = task.scheduledAt?.inZone(zone)?.format(clockFormat) ?: task.timeHint ?: "待定",
                            title = task.title,
                            location = task.location.orEmpty(),
                            checked = task.done,
                            expanded = expanded,
                            onExpand = { expandedId = if (expanded) null else task.id },
                            onCheck = { onDone(task, it) },
                        )
                        if (expanded) {
                            TaskDetails(task, onTimeChange = {
                                onReschedule(task, it)
                                expandedId = null
                            }, onDelete = { deletingId = task.id })
                        }
                        if (!last) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }

    tasks.firstOrNull { it.id == deletingId }?.let { task ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("删除这条待办？") },
            text = { Text("“${task.title}”和保存的来源原文将从本机删除。") },
            confirmButton = {
                TextButton(onClick = {
                    deletingId = null
                    onDelete(task)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingId = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun TaskDetails(task: TaskEntity, onTimeChange: (Long?) -> Unit, onDelete: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (task.timeHint != null) Text("时间待确认  ${task.timeHint}", color = MaterialTheme.colorScheme.primary)
        if (task.detail.isNotBlank()) Text(task.detail)
        if (task.sourceText.isNotBlank()) Text("来源原文  ${task.sourceText}", style = MaterialTheme.typography.bodyMedium)
        if (task.referenceTime.isNotBlank()) Text("参考日期或时间  ${task.referenceTime}", style = MaterialTheme.typography.bodySmall)
        Text("调整待办时间", style = MaterialTheme.typography.titleSmall)
        ScheduleField(task.scheduledAt, onTimeChange)
        TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.End)) {
            Text("删除待办", color = MaterialTheme.colorScheme.error)
        }
    }
}
