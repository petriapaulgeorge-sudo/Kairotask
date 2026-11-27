package com.kairotask.app.core.engine

import com.kairotask.app.core.model.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Handles task completion transitions, Smart Checklist auto-reset,
 * Relative-to-Completion recurrence, Visit-Counter Modulo recurrence,
 * and Calendar projection of recurring tasks.
 */
object RecurrenceCalculator {

    fun completeTask(task: Task, completedAtEpochMs: Long): Task {
        val spec = task.recurrence
        if (spec == null || spec.mode == RecurrenceMode.NONE) {
            return task.copy(
                status = TaskStatus.COMPLETED,
                lastCompletedAtEpochMs = completedAtEpochMs,
                updatedAtEpochMs = completedAtEpochMs,
                ignoredCount = 0
            )
        }

        val resetChecklist = if (task.autoResetChecklistOnRecur) {
            task.checklist.map { item ->
                if (item.resetOnRecurrence) item.copy(isCompleted = false) else item
            }
        } else {
            task.checklist
        }

        val nextDue = computeNextDueEpochMs(task, spec, completedAtEpochMs)

        return task.copy(
            status = TaskStatus.ACTIVE,
            dueAtEpochMs = nextDue,
            snoozedUntilEpochMs = null,
            snoozeTargetPlaceId = null,
            snoozeUntilCar = false,
            checklist = resetChecklist,
            lastCompletedAtEpochMs = completedAtEpochMs,
            updatedAtEpochMs = completedAtEpochMs,
            ignoredCount = 0
        )
    }

    fun computeNextDueEpochMs(
        task: Task,
        spec: RecurrenceSpec,
        completedAtEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val stepMs = spec.intervalValue.coerceAtLeast(1) * spec.intervalUnit.millis
        return when (spec.mode) {
            RecurrenceMode.NONE -> null
            RecurrenceMode.FIXED_INTERVAL -> {
                val base = task.dueAtEpochMs ?: completedAtEpochMs
                var next = base + stepMs
                while (next <= completedAtEpochMs) {
                    next += stepMs
                }
                next
            }
            RecurrenceMode.RELATIVE_TO_COMPLETION -> {
                // Strictly relative to when user actually completed the task
                completedAtEpochMs + stepMs
            }
            RecurrenceMode.DAYS_OF_WEEK -> {
                if (spec.daysOfWeekIso.isEmpty()) return completedAtEpochMs + IntervalUnit.DAYS.millis
                val baseZoned = Instant.ofEpochMilli(completedAtEpochMs).atZone(zoneId)
                for (offsetDays in 1..7) {
                    val candidate = baseZoned.plusDays(offsetDays.toLong())
                    if (candidate.dayOfWeek.value in spec.daysOfWeekIso) {
                        return candidate.toInstant().toEpochMilli()
                    }
                }
                completedAtEpochMs + IntervalUnit.DAYS.millis
            }
            RecurrenceMode.VISIT_COUNTER_MODULO -> {
                // Context-driven; stays active without fixed calendar due timestamp
                null
            }
            RecurrenceMode.SOLAR_DAILY -> {
                completedAtEpochMs + IntervalUnit.DAYS.millis
            }
        }
    }

    /**
     * Projects scheduled and recurring tasks onto calendar dates within [startDate, endDate].
     */
    fun projectTasksByDate(
        tasks: List<Task>,
        startDate: LocalDate,
        endDate: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Map<LocalDate, List<Task>> {
        val byDate = mutableMapOf<LocalDate, MutableList<Task>>()

        for (task in tasks) {
            if (task.status == TaskStatus.ARCHIVED) continue

            val dueMs = task.dueAtEpochMs
            if (dueMs != null) {
                val dueDate = Instant.ofEpochMilli(dueMs).atZone(zoneId).toLocalDate()
                if (!dueDate.isBefore(startDate) && !dueDate.isAfter(endDate)) {
                    byDate.getOrPut(dueDate) { mutableListOf() }.add(task)
                }
            }

            val spec = task.recurrence ?: continue
            when (spec.mode) {
                RecurrenceMode.DAYS_OF_WEEK -> {
                    var cursor = startDate
                    while (!cursor.isAfter(endDate)) {
                        if (cursor.dayOfWeek.value in spec.daysOfWeekIso) {
                            val list = byDate.getOrPut(cursor) { mutableListOf() }
                            if (list.none { it.id == task.id }) list.add(task)
                        }
                        cursor = cursor.plusDays(1)
                    }
                }
                RecurrenceMode.FIXED_INTERVAL -> {
                    if (dueMs != null && spec.intervalUnit != IntervalUnit.HOURS) {
                        var cursorMs = dueMs
                        val stepMs = spec.intervalValue.coerceAtLeast(1) * spec.intervalUnit.millis
                        val limitMs = endDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                        var guard = 0
                        while (cursorMs < limitMs && guard < 90) {
                            val d = Instant.ofEpochMilli(cursorMs).atZone(zoneId).toLocalDate()
                            if (!d.isBefore(startDate) && !d.isAfter(endDate)) {
                                val list = byDate.getOrPut(d) { mutableListOf() }
                                if (list.none { it.id == task.id }) list.add(task)
                            }
                            cursorMs += stepMs
                            guard++
                        }
                    }
                }
                else -> Unit
            }
        }
        return byDate
    }
}
