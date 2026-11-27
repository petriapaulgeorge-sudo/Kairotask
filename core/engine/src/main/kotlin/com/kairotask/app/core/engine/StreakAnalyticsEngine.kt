package com.kairotask.app.core.engine

import com.kairotask.app.core.model.Task
import com.kairotask.app.core.model.TaskCompletionRecord
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

enum class StatsTimeRange(val label: String) {
    WEEK_7D("Week (7D)"),
    MONTH_30D("Month (30D)"),
    YEAR_12M("Year (12M)")
}

data class ChartBarPoint(
    val label: String,
    val detailLabel: String,
    val count: Int,
    val isFreezeDay: Boolean = false
)

data class MostProductiveDayInsight(
    val dayOfWeekName: String,
    val averageCompletions: Double,
    val totalCompletions: Int
)

data class MostProductiveWeekInsight(
    val weekRangeLabel: String,
    val completionCount: Int
)

data class ContextBreakdownItem(
    val contextLabel: String,
    val count: Int,
    val percentage: Int
)

data class ProductivityAnalytics(
    val currentStreakDays: Int,
    val bestStreakDays: Int,
    val freezeDaysUsedInCurrentStreak: Int,
    val totalCompleted: Int,
    val completedThisWeek: Int,
    val totalFocusMinutes: Int = 0,
    val focusedTaskCount: Int = 0,
    val weekSeries: List<ChartBarPoint>,
    val monthSeries: List<ChartBarPoint>,
    val yearSeries: List<ChartBarPoint>,
    val mostProductiveDay: MostProductiveDayInsight?,
    val mostProductiveWeek: MostProductiveWeekInsight?,
    val contextBreakdown: List<ContextBreakdownItem>
)

/**
 * Context-Fair Streak & Motivational Analytics Engine.
 *
 * Streak Freeze Fairness Rules:
 * - Days with >= 1 completed task extend the active streak.
 * - Days with 0 completed tasks act as neutral "Streak Freeze" days (preserving streak without breaking)
 *   whenever EITHER:
 *     1) Vacation / Focus Mode was enabled on that day (`date in vacationDays`), OR
 *     2) The user had ZERO scheduled due tasks on that day (fair for context-driven routines).
 * - Only a day with >= 1 due scheduled task, 0 completions, and Vacation Mode OFF breaks a streak.
 */
object StreakAnalyticsEngine {

    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val monthLabelFormatter = DateTimeFormatter.ofPattern("MMM", Locale.US)
    private val monthYearFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

    fun analyze(
        completions: List<TaskCompletionRecord>,
        tasks: List<Task>,
        vacationDays: Set<LocalDate> = emptySet(),
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ProductivityAnalytics {
        val completionsByDate: Map<LocalDate, List<TaskCompletionRecord>> = completions
            .groupBy { Instant.ofEpochMilli(it.completedAtEpochMs).atZone(zoneId).toLocalDate() }

        val scheduledDueDates: Set<LocalDate> = tasks
            .mapNotNull { it.dueAtEpochMs }
            .map { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
            .toSet()

        fun isFreezeDay(date: LocalDate): Boolean {
            if (date in vacationDays) return true
            return date !in scheduledDueDates
        }

        val earliestCompletionDate = completionsByDate.keys.minOrNull()

        // 1. Best Streak (forward pass from earliest completion through today)
        var bestStreak = 0
        if (earliestCompletionDate != null && !earliestCompletionDate.isAfter(today)) {
            var running = 0
            var cursor: LocalDate = earliestCompletionDate
            while (!cursor.isAfter(today)) {
                val count = completionsByDate[cursor]?.size ?: 0
                when {
                    count > 0 -> {
                        running++
                        if (running > bestStreak) bestStreak = running
                    }
                    isFreezeDay(cursor) -> {
                        // Neutral Streak Freeze: preserves running streak without incrementing or resetting
                    }
                    else -> {
                        running = 0
                    }
                }
                cursor = cursor.plusDays(1)
            }
        }

        // 2. Current Streak (backward pass from today — if today has 0 so far, day isn't over yet)
        var currentStreak = 0
        var freezeDaysInCurrent = 0
        if (earliestCompletionDate != null) {
            var cursor = if ((completionsByDate[today]?.size ?: 0) > 0) today else today.minusDays(1)
            while (!cursor.isBefore(earliestCompletionDate)) {
                val count = completionsByDate[cursor]?.size ?: 0
                when {
                    count > 0 -> currentStreak++
                    isFreezeDay(cursor) -> freezeDaysInCurrent++
                    else -> break
                }
                cursor = cursor.minusDays(1)
            }
            if (currentStreak == 0) {
                freezeDaysInCurrent = 0
            }
        }

        // 3. Chart Series: Week (7D), Month (30D), Year (12M)
        val weekSeries = (6 downTo 0).map { offset ->
            val d = today.minusDays(offset.toLong())
            val count = completionsByDate[d]?.size ?: 0
            ChartBarPoint(
                label = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US),
                detailLabel = d.format(shortDateFormatter),
                count = count,
                isFreezeDay = count == 0 && isFreezeDay(d)
            )
        }

        val monthSeries = (29 downTo 0).map { offset ->
            val d = today.minusDays(offset.toLong())
            val count = completionsByDate[d]?.size ?: 0
            ChartBarPoint(
                label = if (offset % 5 == 0 || offset == 0) "${d.dayOfMonth}" else "",
                detailLabel = d.format(shortDateFormatter),
                count = count,
                isFreezeDay = count == 0 && isFreezeDay(d)
            )
        }

        val currentYm = YearMonth.from(today)
        val completionsByMonth = completions.groupBy {
            YearMonth.from(Instant.ofEpochMilli(it.completedAtEpochMs).atZone(zoneId).toLocalDate())
        }
        val yearSeries = (11 downTo 0).map { offset ->
            val ym = currentYm.minusMonths(offset.toLong())
            val count = completionsByMonth[ym]?.size ?: 0
            ChartBarPoint(
                label = ym.format(monthLabelFormatter),
                detailLabel = ym.format(monthYearFormatter),
                count = count,
                isFreezeDay = false
            )
        }

        val completedThisWeek = weekSeries.sumOf { it.count }

        // 4. Insight: Most Productive Day of Week
        val mostProductiveDay = computeMostProductiveDay(completionsByDate)

        // 5. Insight: Most Productive Week
        val mostProductiveWeek = computeMostProductiveWeek(completionsByDate)

        // 6. Insight: Most Productive Context / Place Breakdown
        val contextBreakdown = computeContextBreakdown(completions)

        val totalFocusMinutes = tasks.sumOf { it.actualMinutesSpent.coerceAtLeast(0) }
        val focusedTaskCount = tasks.count { it.actualMinutesSpent > 0 }

        return ProductivityAnalytics(
            currentStreakDays = currentStreak,
            bestStreakDays = bestStreak,
            freezeDaysUsedInCurrentStreak = freezeDaysInCurrent,
            totalCompleted = completions.size,
            completedThisWeek = completedThisWeek,
            totalFocusMinutes = totalFocusMinutes,
            focusedTaskCount = focusedTaskCount,
            weekSeries = weekSeries,
            monthSeries = monthSeries,
            yearSeries = yearSeries,
            mostProductiveDay = mostProductiveDay,
            mostProductiveWeek = mostProductiveWeek,
            contextBreakdown = contextBreakdown
        )
    }

    private fun computeMostProductiveDay(
        completionsByDate: Map<LocalDate, List<TaskCompletionRecord>>
    ): MostProductiveDayInsight? {
        if (completionsByDate.isEmpty()) return null
        val groupedByDow = completionsByDate.entries.groupBy { it.key.dayOfWeek }
        val best = groupedByDow.entries.maxByOrNull { (_, dayEntries) ->
            dayEntries.sumOf { it.value.size }.toDouble() / dayEntries.size.coerceAtLeast(1)
        } ?: return null

        val total = best.value.sumOf { it.value.size }
        val avg = total.toDouble() / best.value.size.coerceAtLeast(1)
        return MostProductiveDayInsight(
            dayOfWeekName = best.key.getDisplayName(TextStyle.FULL, Locale.US),
            averageCompletions = avg,
            totalCompletions = total
        )
    }

    private fun computeMostProductiveWeek(
        completionsByDate: Map<LocalDate, List<TaskCompletionRecord>>
    ): MostProductiveWeekInsight? {
        if (completionsByDate.isEmpty()) return null
        val byWeekStart = mutableMapOf<LocalDate, Int>()
        completionsByDate.forEach { (date, recs) ->
            val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            byWeekStart[monday] = (byWeekStart[monday] ?: 0) + recs.size
        }
        val best = byWeekStart.entries.maxByOrNull { it.value } ?: return null
        val weekStart = best.key
        val weekEnd = weekStart.plusDays(6)
        return MostProductiveWeekInsight(
            weekRangeLabel = "${weekStart.format(shortDateFormatter)} – ${weekEnd.format(shortDateFormatter)}",
            completionCount = best.value
        )
    }

    private fun computeContextBreakdown(
        completions: List<TaskCompletionRecord>
    ): List<ContextBreakdownItem> {
        if (completions.isEmpty()) return emptyList()
        val counts = mutableMapOf<String, Int>()
        for (rec in completions) {
            val normalized = normalizeContextLabel(rec.contextSummary)
            counts[normalized] = (counts[normalized] ?: 0) + 1
        }
        val total = completions.size.toDouble()
        return counts.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { (label, cnt) ->
                ContextBreakdownItem(
                    contextLabel = label,
                    count = cnt,
                    percentage = ((cnt / total) * 100.0).roundToInt().coerceIn(1, 100)
                )
            }
    }

    private fun normalizeContextLabel(raw: String): String {
        val lower = raw.lowercase()
        return when {
            lower.contains("home") -> "@Home"
            lower.contains("car") || lower.contains("driving") || lower.contains("civic") -> "@Car"
            lower.contains("market") || lower.contains("supermarket") || lower.contains("grocery") -> "@Market"
            lower.contains("work") || lower.contains("office") -> "@Work"
            lower.contains("gym") -> "@Gym"
            lower.contains("pharmacy") -> "@Pharmacy"
            lower.contains("parents") -> "@Parents"
            raw.startsWith("@") -> raw.substringBefore(" ")
            raw.startsWith("At ") -> "@${raw.removePrefix("At ").substringBefore(" (")}"
            raw.isBlank() -> "General / Anytime"
            else -> raw.take(18)
        }
    }
}
