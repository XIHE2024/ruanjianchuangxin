package com.xihe.daylens.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskScheduleTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val day = LocalDate.of(2026, 12, 31)

    private fun task(id: String, at: Long?, created: Long = 0, done: Boolean = false) =
        TaskEntity(id, id, "", "", "2026-12-01 08:00", done, created, at)

    @Test fun ordersByScheduledTimeAcrossMidnightAndYearBoundary() {
        val morning = scheduledMillis(day, 9, 5, zone)
        val evening = scheduledMillis(day, 23, 59, zone)
        val tomorrow = scheduledMillis(day.plusDays(1), 0, 0, zone)
        val tasks = listOf(task("next", tomorrow), task("pm", evening), task("am", morning))
        assertEquals(listOf("am", "pm", "next"), tasks.chronological().map { it.id })
        assertEquals(60_000L, tomorrow - evening)
        assertEquals(day.plusDays(1), tomorrow.inZone(zone).toLocalDate())
    }

    @Test fun completionDoesNotReorderTasks() {
        val early = task("early", 100, done = true)
        val late = task("late", 200)
        assertEquals(listOf(early, late), listOf(late, early).chronological())
    }

    @Test fun breaksTiesByCreationThenId() {
        val tasks = listOf(task("b", 100, 2), task("a", 100, 2), task("c", 100, 1))
        assertEquals(listOf("c", "a", "b"), tasks.chronological().map { it.id })
    }

    @Test fun unscheduledTasksStayLastRegardlessOfMessageTime() {
        val tasks = listOf(task("b", null, 2), task("a", null, 1), task("timed", 5, 3))
        assertEquals(listOf("timed", "a", "b"), tasks.chronological().map { it.id })
    }

    @Test fun changingAndClearingTimeMovesTheSameTask() {
        val other = task("other", 200)
        val edited = task("edit", null).copy(scheduledAt = 100)
        assertEquals("edit", listOf(other, edited).chronological().first().id)
        assertEquals("other", listOf(edited.copy(scheduledAt = null), other).chronological().first().id)
    }
}
