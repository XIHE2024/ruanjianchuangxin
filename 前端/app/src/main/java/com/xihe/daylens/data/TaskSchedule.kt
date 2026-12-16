package com.xihe.daylens.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

// 同一时刻按录入顺序稳定排列。勾选完成或恢复不应让一行跳到别处。
private val chronologicalOrder = compareBy<TaskEntity> { it.scheduledAt == null }
    .thenBy { it.scheduledAt }
    .thenBy { it.createdAt }
    .thenBy { it.id }

fun List<TaskEntity>.chronological(): List<TaskEntity> = sortedWith(chronologicalOrder)

fun Long.inZone(zone: ZoneId) = Instant.ofEpochMilli(this).atZone(zone)

fun scheduledMillis(date: LocalDate, hour: Int, minute: Int, zone: ZoneId): Long =
    date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()
