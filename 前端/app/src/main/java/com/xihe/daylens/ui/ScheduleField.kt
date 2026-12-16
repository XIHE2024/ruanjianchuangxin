package com.xihe.daylens.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.xihe.daylens.data.inZone
import com.xihe.daylens.data.scheduledMillis
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
private val dateFormat = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)

// 日期只是中间选择，按下时间对话框的确定后才更新草稿或已保存的待办。
@Composable
internal fun ScheduleField(value: Long?, onChange: (Long?) -> Unit) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val selected = value?.inZone(zone)
    val currentOnChange by rememberUpdatedState(onChange)
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pendingDay by rememberSaveable { mutableStateOf<Long?>(null) }

    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(selected?.format(dateFormat) ?: "选择日期和时间")
                }
            }
            if (selected != null) {
                OutlinedButton(onClick = { pendingDay = selected.toLocalDate().toEpochDay() }) {
                    Text(selected.format(clockFormat))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { pendingDay = LocalDate.now(zone).toEpochDay() }) { Text("今天") }
            TextButton(onClick = { pendingDay = LocalDate.now(zone).plusDays(1).toEpochDay() }) { Text("明天") }
            if (value != null) {
                TextButton(onClick = { onChange(null) }) { Text("清除时间") }
            } else {
                Text("可稍后安排", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (pickingDate) {
        DisposableEffect(context) {
            val initial = selected?.toLocalDate() ?: LocalDate.now(zone)
            val dialog = DatePickerDialog(context, { _, year, month, day ->
                pickingDate = false
                pendingDay = LocalDate.of(year, month + 1, day).toEpochDay()
            }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
            dialog.setOnCancelListener { pickingDate = false }
            dialog.show()
            onDispose { dialog.dismiss() }
        }
    }
    pendingDay?.let { day ->
        DisposableEffect(context, day) {
            val initial = selected ?: ZonedDateTime.now(zone)
            val dialog = TimePickerDialog(context, { _, hour, minute ->
                pendingDay = null
                currentOnChange(scheduledMillis(LocalDate.ofEpochDay(day), hour, minute, zone))
            }, initial.hour, initial.minute, true)
            dialog.setOnCancelListener { pendingDay = null }
            dialog.show()
            onDispose { dialog.dismiss() }
        }
    }
}
