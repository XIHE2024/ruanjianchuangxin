package com.xihe.daylens.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val checkWidth = 48.dp
private val arrowWidth = 20.dp
private const val EVENT_WEIGHT = 1.3f

@Composable
private fun timeWidth() = (62 * LocalDensity.current.fontScale.coerceAtMost(1.35f)).dp

@Composable
internal fun TaskTableHeader(preview: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.labelMedium
        Text(if (preview) "选择" else "完成", Modifier.width(checkWidth), textAlign = TextAlign.Center, style = style)
        Text("时间", Modifier.width(timeWidth()), style = style)
        Text("事项", Modifier.weight(EVENT_WEIGHT), style = style)
        Text("地点", Modifier.weight(1f), style = style)
        Spacer(Modifier.width(arrowWidth))
    }
}

/** 预览与清单共用列宽。勾选在预览中表示保存，在清单中表示完成。 */
@Composable
internal fun TaskTableRow(
    time: String,
    title: String,
    location: String,
    checked: Boolean,
    expanded: Boolean,
    onExpand: () -> Unit,
    onCheck: (Boolean) -> Unit,
    preview: Boolean = false,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val done = !preview && checked
    val maxLines = if (expanded) Int.MAX_VALUE else 2
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = if (expanded) "收起" else if (preview) "修改识别结果" else "展开详情",
                onClick = onExpand)
            .padding(end = 10.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheck,
            modifier = Modifier.width(checkWidth).semantics {
                contentDescription = if (preview) "选择$title" else "完成$title"
            },
        )
        Text(
            time, modifier = Modifier.width(timeWidth()).padding(end = 4.dp),
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            color = if (done || time == "待定") muted else MaterialTheme.colorScheme.primary,
            maxLines = if (preview) 3 else maxLines, overflow = TextOverflow.Ellipsis,
        )
        Text(
            title.ifBlank { "补充事项" }, Modifier.weight(EVENT_WEIGHT).padding(end = 8.dp),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
            color = when {
                title.isBlank() -> MaterialTheme.colorScheme.error
                done -> muted
                else -> MaterialTheme.colorScheme.onSurface
            },
            textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        )
        Text(
            location.ifBlank { "—" }, Modifier.weight(1f).padding(end = 4.dp),
            style = MaterialTheme.typography.bodyMedium, color = muted,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        )
        Icon(
            if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = null, tint = muted, modifier = Modifier.size(arrowWidth),
        )
    }
}
