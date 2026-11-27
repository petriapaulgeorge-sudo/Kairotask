package com.kairotask.app.core.engine

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.model.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StreakAnalyticsEngineTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 27) // Friday

    private fun epochAtNoon(date: LocalDate): Long =
        date.atTime(12, 0).toInstant(zone).toEpochMilli()

    @Test
    fun `streak is fairly preserved across Vacation Mode days even when scheduled tasks were due`() {
        val mon = today.minusDays(4) // Nov 23
        val tue = today.minusDays(3) // Nov 24 -> Vacation Mode!
        val wed = today.minusDays(2) // Nov 25
        val thu = today.minusDays(1) // Nov 26 -> Vacation Mode!

        val completions = listOf(
            TaskCompletionRecord(taskId = "t1", taskTitle = "Task Mon", completedAtEpochMs = epochAtNoon(mon), contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "t2", taskTitle = "Task Wed", completedAtEpochMs = epochAtNoon(wed), contextSummary = "@Car"),
            TaskCompletionRecord(taskId = "t3", taskTitle = "Task Fri", completedAtEpochMs = epochAtNoon(today), contextSummary = "@Home")
        )

        // Scheduled tasks existed on Tue and Thu, but Vacation Mode was active both days!
        val scheduledTasks = listOf(
            Task(id = "due_tue", title = "Office sync", dueAtEpochMs = epochAtNoon(tue)),
            Task(id = "due_thu", title = "Deploy check", dueAtEpochMs = epochAtNoon(thu))
        )

        val analytics = StreakAnalyticsEngine.analyze(
            completions = completions,
            tasks = scheduledTasks,
            vacationDays = setOf(tue, thu),
            today = today,
            zoneId = zone
        )

        assertThat(analytics.currentStreakDays).isEqualTo(3)
        assertThat(analytics.bestStreakDays).isEqualTo(3)
        assertThat(analytics.freezeDaysUsedInCurrentStreak).isEqualTo(2)
    }

    @Test
    fun `streak is fairly preserved on zero-task days with no scheduled due tasks`() {
        val mon = today.minusDays(4)
        val thu = today.minusDays(1)

        // Tue and Wed had ZERO completions AND zero scheduled due tasks -> automatic Streak Freeze!
        val completions = listOf(
            TaskCompletionRecord(taskId = "c1", taskTitle = "Mon task", completedAtEpochMs = epochAtNoon(mon), contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "c2", taskTitle = "Thu task", completedAtEpochMs = epochAtNoon(thu), contextSummary = "@Market"),
            TaskCompletionRecord(taskId = "c3", taskTitle = "Fri task", completedAtEpochMs = epochAtNoon(today), contextSummary = "@Home")
        )

        val analytics = StreakAnalyticsEngine.analyze(
            completions = completions,
            tasks = emptyList(),
            vacationDays = emptySet(),
            today = today,
            zoneId = zone
        )

        assertThat(analytics.currentStreakDays).isEqualTo(3)
        assertThat(analytics.bestStreakDays).isEqualTo(3)
        assertThat(analytics.freezeDaysUsedInCurrentStreak).isEqualTo(2)
    }

    @Test
    fun `streak resets when a scheduled due task day is missed without Vacation Mode`() {
        val mon = today.minusDays(4)
        val tue = today.minusDays(3)
        val wed = today.minusDays(2) // Missed scheduled due task!
        val thu = today.minusDays(1)

        val completions = listOf(
            TaskCompletionRecord(taskId = "c1", taskTitle = "Mon", completedAtEpochMs = epochAtNoon(mon), contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "c2", taskTitle = "Tue", completedAtEpochMs = epochAtNoon(tue), contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "c3", taskTitle = "Thu", completedAtEpochMs = epochAtNoon(thu), contextSummary = "@Car")
        )
        val tasks = listOf(
            Task(id = "missed_wed", title = "Pay rent", dueAtEpochMs = epochAtNoon(wed))
        )

        val analytics = StreakAnalyticsEngine.analyze(
            completions = completions,
            tasks = tasks,
            vacationDays = emptySet(),
            today = today,
            zoneId = zone
        )

        // Best streak was Mon+Tue = 2; Wed broke it; current streak is Thu = 1 (today not ended yet)
        assertThat(analytics.bestStreakDays).isEqualTo(2)
        assertThat(analytics.currentStreakDays).isEqualTo(1)
    }

    @Test
    fun `computes 7D 30D 12M series, most productive day, most productive week, and context breakdown`() {
        val tue = LocalDate.of(2026, 11, 24) // Tuesday
        val wed = LocalDate.of(2026, 11, 25)
        val completions = listOf(
            TaskCompletionRecord(taskId = "1", taskTitle = "A", completedAtEpochMs = epochAtNoon(tue), contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "2", taskTitle = "B", completedAtEpochMs = epochAtNoon(tue), contextSummary = "@Home"),
            TaskCompletionRecord(taskId = "3", taskTitle = "C", completedAtEpochMs = epochAtNoon(tue), contextSummary = "@Car"),
            TaskCompletionRecord(taskId = "4", taskTitle = "D", completedAtEpochMs = epochAtNoon(wed), contextSummary = "@Market"),
            TaskCompletionRecord(taskId = "5", taskTitle = "E", completedAtEpochMs = epochAtNoon(today), contextSummary = "@Home")
        )

        val analytics = StreakAnalyticsEngine.analyze(
            completions = completions,
            tasks = emptyList(),
            today = today,
            zoneId = zone
        )

        assertThat(analytics.weekSeries).hasSize(7)
        assertThat(analytics.monthSeries).hasSize(30)
        assertThat(analytics.yearSeries).hasSize(12)
        assertThat(analytics.mostProductiveDay?.dayOfWeekName).isEqualTo("Tuesday")
        assertThat(analytics.mostProductiveDay?.averageCompletions).isWithin(0.01).of(3.0)
        assertThat(analytics.mostProductiveWeek?.completionCount).isEqualTo(5)
        assertThat(analytics.contextBreakdown.first().contextLabel).isEqualTo("@Home")
        assertThat(analytics.contextBreakdown.first().percentage).isEqualTo(60)
    }

    @Test
    fun `per-subtask resetOnRecurrence preserves pinned subtasks while resetting recurring ones`() {
        val task = Task(
            title = "Grocery Trip",
            autoResetChecklistOnRecur = true,
            checklist = listOf(
                ChecklistItem(text = "Oat milk", isCompleted = true, resetOnRecurrence = true),
                ChecklistItem(text = "One-time reusable bag check", isCompleted = true, resetOnRecurrence = false)
            ),
            recurrence = RecurrenceSpec(mode = RecurrenceMode.RELATIVE_TO_COMPLETION, intervalValue = 7, intervalUnit = IntervalUnit.DAYS)
        )

        val completed = RecurrenceCalculator.completeTask(task, completedAtEpochMs = 1_730_000_000_000L)
        assertThat(completed.checklist[0].isCompleted).isFalse()
        assertThat(completed.checklist[1].isCompleted).isTrue()
    }
}
