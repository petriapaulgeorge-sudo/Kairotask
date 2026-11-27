package com.kairotask.app.core.engine

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.model.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class TimelineGapCalculatorTest {

    private val date = LocalDate.of(2026, 11, 27)
    private val zone = ZoneOffset.UTC

    private fun plannedTask(id: String, title: String, startHour: Int, startMin: Int, durationMin: Int): Task {
        val dueMs = date.atTime(startHour, startMin).atZone(zone).toInstant().toEpochMilli()
        return Task(
            id = id,
            title = title,
            schedulingMode = TaskSchedulingMode.PLANNED,
            scheduledStartMinute = startHour * 60 + startMin,
            estimatedMinutes = durationMin,
            dueAtEpochMs = dueMs
        )
    }

    @Test
    fun findFreeGaps_detectsGapsOver20MinAndSkipsShortGaps() {
        val tasks = listOf(
            // 09:00 - 09:45 (45m)
            plannedTask("t1", "Morning RFC review", 9, 0, 45),
            // 13:00 - 13:30 (30m) -> 3h 15m free gap (09:45 - 13:00)!
            plannedTask("t2", "Lunch sync", 13, 0, 30),
            // 13:45 - 14:30 (45m) -> only 15m gap (13:30 - 13:45) -> MUST be skipped (< 20m)
            plannedTask("t3", "Design walkthrough", 13, 45, 45),
            // 15:15 - 16:00 (45m) -> 45m gap (14:30 - 15:15)
            plannedTask("t4", "Sprint retrospective", 15, 15, 45)
        )

        val gaps = TimelineGapCalculator.findFreeGaps(
            tasks = tasks,
            selectedDate = date,
            currentMinuteOfDay = null,
            zoneId = zone
        )

        assertThat(gaps).hasSize(2)
        assertThat(gaps[0].startMinute).isEqualTo(9 * 60 + 45)
        assertThat(gaps[0].endMinute).isEqualTo(13 * 60)
        assertThat(gaps[0].durationMinutes).isEqualTo(195)
        assertThat(gaps[0].formattedDuration).isEqualTo("3h 15min free")

        assertThat(gaps[1].startMinute).isEqualTo(14 * 60 + 30)
        assertThat(gaps[1].endMinute).isEqualTo(15 * 60 + 15)
        assertThat(gaps[1].durationMinutes).isEqualTo(45)
        assertThat(gaps[1].formattedDuration).isEqualTo("45min free")
    }

    @Test
    fun findFreeGaps_matchesDurationFittingInboxTasksAndPrioritizesActiveContext() {
        val tasks = listOf(
            plannedTask("p1", "Morning standup", 9, 0, 30), // 09:00-09:30
            plannedTask("p2", "Client call", 10, 0, 30),     // 10:00-10:30 -> 30min free gap
            // Unscheduled Inbox tasks:
            Task(
                id = "inbox_too_long",
                title = "Deep refactor",
                schedulingMode = TaskSchedulingMode.INBOX,
                estimatedMinutes = 60, // > 30m -> must NOT be recommended
                priority = TaskPriority.URGENT
            ),
            Task(
                id = "inbox_home_fit",
                title = "Water balcony herbs",
                schedulingMode = TaskSchedulingMode.INBOX,
                estimatedMinutes = 15, // fits 30m AND matches @Home
                priority = TaskPriority.LOW,
                triggerRule = TriggerRule(
                    RuleNode.Leaf(TriggerCondition.LocationArrive("place_home", "Home"))
                )
            ),
            Task(
                id = "inbox_general_fit",
                title = "Pay utility bill",
                schedulingMode = TaskSchedulingMode.INBOX,
                estimatedMinutes = 20, // fits 30m
                priority = TaskPriority.HIGH
            )
        )

        val gaps = TimelineGapCalculator.findFreeGaps(
            tasks = tasks,
            selectedDate = date,
            currentMinuteOfDay = null,
            activePlaceIds = setOf("place_home"),
            zoneId = zone
        )

        assertThat(gaps).hasSize(1)
        val suggestions = gaps.first().suggestedInboxTasks
        assertThat(suggestions.map { it.id }).containsExactly("inbox_home_fit", "inbox_general_fit").inOrder()
        assertThat(suggestions.map { it.id }).doesNotContain("inbox_too_long")
    }

    @Test
    fun findFreeGaps_detectsGapBetweenCurrentTimeAndNextBlock() {
        val tasks = listOf(
            plannedTask("p1", "Afternoon dentist", 14, 0, 45)
        )

        val gaps = TimelineGapCalculator.findFreeGaps(
            tasks = tasks,
            selectedDate = date,
            currentMinuteOfDay = 12 * 60 + 30, // 12:30 -> 1h 30m before 14:00
            zoneId = zone
        )

        assertThat(gaps).hasSize(1)
        assertThat(gaps.first().startTimeLabel).isEqualTo("12:30")
        assertThat(gaps.first().endTimeLabel).isEqualTo("14:00")
        assertThat(gaps.first().formattedDuration).isEqualTo("1h 30min free")
    }
}
