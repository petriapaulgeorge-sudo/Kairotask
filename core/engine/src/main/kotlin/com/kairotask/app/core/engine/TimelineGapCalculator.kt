package com.kairotask.app.core.engine

import com.kairotask.app.core.model.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class FreeTimeGap(
    val startMinute: Int,
    val endMinute: Int,
    val durationMinutes: Int,
    val formattedDuration: String,
    val startTimeLabel: String,
    val endTimeLabel: String,
    val suggestedInboxTasks: List<Task> = emptyList()
)

/**
 * Pure offline free-time gap detector and Inbox Smart-Fill recommender for Tab 2 ("My Day").
 *
 * - Sorts all active `PLANNED` blocks for the selected date by `scheduledStartMinute` and `estimatedMinutes`
 * - Merges overlapping intervals cleanly
 * - Emits every free gap >= [minGapMinutes] (default 20 min) between consecutive blocks or
 *   between [currentMinuteOfDay] and the next upcoming block
 * - Recommends unscheduled `INBOX` tasks whose `estimatedMinutes` fit inside the gap,
 *   prioritizing tasks aligned with the user's current Smart Place or Car Bluetooth context.
 */
object TimelineGapCalculator {

    private const val DEFAULT_DAY_START_MINUTE = 8 * 60 // 08:00
    private const val DEFAULT_DAY_END_MINUTE = 22 * 60  // 22:00
    const val DEFAULT_MIN_GAP_MINUTES = 20

    fun findFreeGaps(
        tasks: List<Task>,
        selectedDate: LocalDate,
        currentMinuteOfDay: Int? = null,
        activePlaceIds: Set<String> = emptySet(),
        isInCar: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault(),
        minGapMinutes: Int = DEFAULT_MIN_GAP_MINUTES,
        dayStartMinute: Int = DEFAULT_DAY_START_MINUTE,
        dayEndMinute: Int = DEFAULT_DAY_END_MINUTE
    ): List<FreeTimeGap> {
        // 1. Collect all PLANNED blocks belonging to selectedDate
        val plannedIntervals = tasks
            .asSequence()
            .filter { it.status == TaskStatus.ACTIVE || it.status == TaskStatus.SNOOZED }
            .filter { it.schedulingMode == TaskSchedulingMode.PLANNED }
            .filter { task -> belongsToDate(task, selectedDate, zoneId) }
            .mapNotNull { task ->
                val startMin = resolveStartMinute(task, zoneId) ?: return@mapNotNull null
                val dur = task.estimatedMinutes.coerceAtLeast(5)
                val endMin = (startMin + dur).coerceAtMost(24 * 60)
                startMin.coerceIn(0, 24 * 60 - 1) to endMin
            }
            .sortedWith(compareBy<Pair<Int, Int>> { it.first }.thenBy { it.second })
            .toList()

        if (plannedIntervals.isEmpty()) return emptyList()

        // 2. Merge overlapping or touching intervals
        val merged = mutableListOf<Pair<Int, Int>>()
        for ((s, e) in plannedIntervals) {
            if (merged.isEmpty()) {
                merged += s to e
            } else {
                val last = merged.last()
                if (s <= last.second) {
                    merged[merged.lastIndex] = last.first to maxOf(last.second, e)
                } else {
                    merged += s to e
                }
            }
        }

        // 3. Collect candidate unscheduled INBOX tasks
        val inboxCandidates = tasks.filter {
            it.status == TaskStatus.ACTIVE &&
                it.schedulingMode == TaskSchedulingMode.INBOX
        }

        val rawGaps = mutableListOf<Pair<Int, Int>>()

        // Gap between current time (or day start) and the first upcoming planned block
        if (currentMinuteOfDay != null) {
            val nextBlock = merged.firstOrNull { it.first > currentMinuteOfDay }
            val insideBlock = merged.any { currentMinuteOfDay in it.first until it.second }
            if (!insideBlock && nextBlock != null) {
                val gapStart = currentMinuteOfDay.coerceAtLeast(dayStartMinute)
                if (nextBlock.first - gapStart >= minGapMinutes) {
                    rawGaps += gapStart to nextBlock.first
                }
            }
        }

        // Gaps between consecutive planned blocks
        for (i in 0 until merged.size - 1) {
            val gapStart = merged[i].second
            val gapEnd = merged[i + 1].first
            val duration = gapEnd - gapStart
            if (duration >= minGapMinutes) {
                // Skip gaps completely in the past if currentMinuteOfDay is provided
                if (currentMinuteOfDay != null && gapEnd <= currentMinuteOfDay) continue
                val effectiveStart = if (currentMinuteOfDay != null && currentMinuteOfDay in gapStart until gapEnd) {
                    currentMinuteOfDay
                } else {
                    gapStart
                }
                if (gapEnd - effectiveStart >= minGapMinutes) {
                    rawGaps += effectiveStart to gapEnd
                }
            }
        }

        // Deduplicate & sort chronologically
        return rawGaps
            .distinct()
            .sortedBy { it.first }
            .map { (startMin, endMin) ->
                val dur = (endMin - startMin).coerceAtMost(dayEndMinute.coerceAtLeast(endMin) - startMin)
                val suggestions = recommendInboxTasksForGap(
                    inboxTasks = inboxCandidates,
                    availableMinutes = endMin - startMin,
                    activePlaceIds = activePlaceIds,
                    isInCar = isInCar
                )
                FreeTimeGap(
                    startMinute = startMin,
                    endMinute = endMin,
                    durationMinutes = endMin - startMin,
                    formattedDuration = formatFreeDuration(endMin - startMin),
                    startTimeLabel = formatClockMinute(startMin),
                    endTimeLabel = formatClockMinute(endMin),
                    suggestedInboxTasks = suggestions
                )
            }
    }

    fun recommendInboxTasksForGap(
        inboxTasks: List<Task>,
        availableMinutes: Int,
        activePlaceIds: Set<String> = emptySet(),
        isInCar: Boolean = false,
        maxSuggestions: Int = 3
    ): List<Task> = inboxTasks
        .asSequence()
        .filter { it.estimatedMinutes in 1..availableMinutes }
        .map { task ->
            var score = task.priority.weight * 10
            val conditions = task.triggerRule?.allConditions().orEmpty()
            val matchesPlace = conditions.any { cond ->
                when (cond) {
                    is TriggerCondition.LocationArrive -> cond.placeId in activePlaceIds
                    is TriggerCondition.LocationDwell -> cond.placeId in activePlaceIds
                    else -> false
                }
            }
            val matchesCar = isInCar && conditions.any {
                it is TriggerCondition.CarEnter || it is TriggerCondition.CarExit || it is TriggerCondition.EnRouteCorridor
            }
            if (matchesPlace) score += 100
            if (matchesCar) score += 90
            // Slight bonus for tasks that make good use of the window without exceeding it
            val utilizationRatio = task.estimatedMinutes.toDouble() / availableMinutes.coerceAtLeast(1)
            score += (utilizationRatio * 15).toInt()
            task to score
        }
        .sortedWith(compareByDescending<Pair<Task, Int>> { it.second }.thenBy { it.first.estimatedMinutes })
        .take(maxSuggestions)
        .map { it.first }
        .toList()

    fun formatFreeDuration(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}min free"
            h > 0 -> "${h}h free"
            else -> "${m}min free"
        }
    }

    fun formatClockMinute(minuteOfDay: Int): String =
        "%02d:%02d".format((minuteOfDay / 60) % 24, minuteOfDay % 60)

    private fun belongsToDate(task: Task, targetDate: LocalDate, zoneId: ZoneId): Boolean {
        val due = task.dueAtEpochMs
        return if (due != null) {
            Instant.ofEpochMilli(due).atZone(zoneId).toLocalDate() == targetDate
        } else {
            // Planned tasks with scheduledStartMinute and no explicit date belong to today/selected view
            task.scheduledStartMinute != null
        }
    }

    private fun resolveStartMinute(task: Task, zoneId: ZoneId): Int? {
        task.scheduledStartMinute?.let { return it }
        val due = task.dueAtEpochMs ?: return null
        val lt = Instant.ofEpochMilli(due).atZone(zoneId).toLocalTime()
        return lt.hour * 60 + lt.minute
    }
}
