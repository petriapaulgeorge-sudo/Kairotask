package com.kairotask.app.core.engine

import com.kairotask.app.core.model.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class RuleActionOutcome(
    val mutatedTask: Task,
    val summary: String
)

/**
 * Deterministic post-trigger automated task mutation executor for [TriggerEvaluationEngine].
 * Supports:
 * - [RuleActionType.AUTO_RESCHEDULE_NEXT_WORKDAY]: moves incomplete task to next weekday (Mon-Fri) at 09:00
 * - [RuleActionType.AUTO_MOVE_TO_TODAY]: moves task onto today's schedule (`ALL_DAY` if currently `INBOX`)
 * - [RuleActionType.UPDATE_PRIORITY_HIGH]: promotes priority to `HIGH` (preserves `URGENT`)
 * - [RuleActionType.APPEND_TAG]: appends `actionPayload` tag into notes cleanly without duplicating
 */
object RuleActionExecutor {

    private val shortDayFormatter = DateTimeFormatter.ofPattern("EEE MMM d")
    const val WORKDAY_START_MINUTE = 9 * 60 // 09:00

    fun applyAction(
        task: Task,
        rule: TriggerRule,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): RuleActionOutcome? {
        return when (rule.postTriggerAction) {
            RuleActionType.NOTIFY_ONLY -> null

            RuleActionType.AUTO_RESCHEDULE_NEXT_WORKDAY -> {
                val currentDate = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
                val nextWorkday = nextWorkdayAfter(currentDate)
                val nextStartEpochMs = nextWorkday
                    .atTime(LocalTime.of(9, 0))
                    .atZone(zoneId)
                    .toInstant()
                    .toEpochMilli()

                val mutated = task.copy(
                    status = TaskStatus.ACTIVE,
                    schedulingMode = TaskSchedulingMode.PLANNED,
                    scheduledStartMinute = WORKDAY_START_MINUTE,
                    dueAtEpochMs = nextStartEpochMs,
                    snoozedUntilEpochMs = null,
                    snoozeTargetPlaceId = null,
                    snoozeUntilCar = false,
                    lastTriggeredAtEpochMs = nowEpochMs,
                    updatedAtEpochMs = nowEpochMs
                )
                RuleActionOutcome(
                    mutatedTask = mutated,
                    summary = "Auto-rescheduled to ${nextWorkday.format(shortDayFormatter)} 09:00"
                )
            }

            RuleActionType.AUTO_MOVE_TO_TODAY -> {
                val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
                val targetTime = task.scheduledStartMinute?.let {
                    LocalTime.of((it / 60).coerceIn(0, 23), (it % 60).coerceIn(0, 59))
                } ?: LocalTime.of(17, 0)
                val todayEpochMs = today.atTime(targetTime).atZone(zoneId).toInstant().toEpochMilli()
                val nextMode = if (task.schedulingMode == TaskSchedulingMode.INBOX) {
                    TaskSchedulingMode.ALL_DAY
                } else {
                    task.schedulingMode
                }

                val mutated = task.copy(
                    status = TaskStatus.ACTIVE,
                    schedulingMode = nextMode,
                    dueAtEpochMs = todayEpochMs,
                    snoozedUntilEpochMs = null,
                    snoozeTargetPlaceId = null,
                    snoozeUntilCar = false,
                    lastTriggeredAtEpochMs = nowEpochMs,
                    updatedAtEpochMs = nowEpochMs
                )
                RuleActionOutcome(
                    mutatedTask = mutated,
                    summary = "Auto-moved to Today (${nextMode.displayName})"
                )
            }

            RuleActionType.UPDATE_PRIORITY_HIGH -> {
                val nextPriority = if (task.priority == TaskPriority.URGENT) {
                    TaskPriority.URGENT
                } else {
                    TaskPriority.HIGH
                }
                val mutated = task.copy(
                    priority = nextPriority,
                    lastTriggeredAtEpochMs = nowEpochMs,
                    updatedAtEpochMs = nowEpochMs
                )
                RuleActionOutcome(
                    mutatedTask = mutated,
                    summary = "Auto-updated priority to ${nextPriority.displayName}"
                )
            }

            RuleActionType.APPEND_TAG -> {
                val rawTag = rule.actionPayload?.trim().orEmpty().ifBlank { "#auto" }
                val normalizedTag = if (rawTag.startsWith("#") || rawTag.startsWith("@")) rawTag else "#$rawTag"
                val nextNotes = if (task.notes.contains(normalizedTag, ignoreCase = true)) {
                    task.notes
                } else if (task.notes.isBlank()) {
                    normalizedTag
                } else {
                    "${task.notes.trimEnd()} $normalizedTag"
                }
                val mutated = task.copy(
                    notes = nextNotes,
                    lastTriggeredAtEpochMs = nowEpochMs,
                    updatedAtEpochMs = nowEpochMs
                )
                RuleActionOutcome(
                    mutatedTask = mutated,
                    summary = "Auto-appended tag $normalizedTag"
                )
            }
        }
    }

    /**
     * Advances [date] to the next business weekday (Monday–Friday).
     * Friday -> Monday, Saturday -> Monday, Sunday -> Monday, Mon–Thu -> next day.
     */
    fun nextWorkdayAfter(date: LocalDate): LocalDate {
        var candidate = date.plusDays(1)
        while (candidate.dayOfWeek == DayOfWeek.SATURDAY || candidate.dayOfWeek == DayOfWeek.SUNDAY) {
            candidate = candidate.plusDays(1)
        }
        return candidate
    }
}
