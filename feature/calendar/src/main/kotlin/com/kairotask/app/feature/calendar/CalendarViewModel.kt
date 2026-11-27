package com.kairotask.app.feature.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.BirthdaySyncManager
import com.kairotask.app.core.engine.RecurrenceCalculator
import com.kairotask.app.core.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject

enum class CalendarViewMode(val label: String) {
    MY_DAY("My Day"),
    MONTH("Month"),
    WEEK("Week"),
    AGENDA("Agenda")
}

data class CalendarDayDots(
    val hasTimeReminder: Boolean = false,
    val hasBirthday: Boolean = false,
    val hasContextOrRecurring: Boolean = false
)

sealed interface TimelineSlotItem {
    val sortMinuteOfDay: Int

    data class ExactTimeBlock(
        override val sortMinuteOfDay: Int,
        val timeLabel: String,
        val task: Task
    ) : TimelineSlotItem

    data class ContextGroupBlock(
        override val sortMinuteOfDay: Int,
        val timeLabel: String,
        val groupTitle: String,
        val contextGlyph: String,
        val tasks: List<Task>
    ) : TimelineSlotItem
}

data class CalendarUiState(
    val viewMode: CalendarViewMode = CalendarViewMode.MY_DAY,
    val selectedDate: LocalDate = LocalDate.now(),
    val visibleMonth: YearMonth = YearMonth.now(),
    val anytimeTodayTasks: List<Task> = emptyList(),
    val myDayTimelineSlots: List<TimelineSlotItem> = emptyList(),
    val completedTodayIds: Set<String> = emptySet(),
    val projectedTasksByDate: Map<LocalDate, List<Task>> = emptyMap(),
    val birthdaysByDate: Map<LocalDate, List<Birthday>> = emptyMap(),
    val dayDotsByDate: Map<LocalDate, CalendarDayDots> = emptyMap(),
    val contextOnlyTasks: List<Task> = emptyList(),
    val completions: List<TaskCompletionRecord> = emptyList()
)

@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val repository: KairotaskRepository
) : ViewModel() {

    private val viewMode = MutableStateFlow(CalendarViewMode.MY_DAY)
    private val selectedDate = MutableStateFlow(LocalDate.now())
    private val visibleMonth = MutableStateFlow(YearMonth.now())

    private val repoFlow = combine(
        repository.tasksFlow,
        repository.placesFlow,
        repository.completionsFlow,
        repository.birthdaysFlow
    ) { tasks, places, completions, birthdays ->
        CalendarDataBundle(tasks, places, completions, birthdays)
    }

    val uiState: StateFlow<CalendarUiState> = combine(
        repoFlow,
        viewMode,
        selectedDate,
        visibleMonth
    ) { bundle, mode, date, month ->
        val zone = ZoneId.systemDefault()
        val start = month.atDay(1).minusDays(7)
        val end = month.atEndOfMonth().plusDays(14)
        val projected = RecurrenceCalculator.projectTasksByDate(bundle.tasks, start, end, zone)
        val contextOnly = bundle.tasks.filter { it.dueAtEpochMs == null && it.triggerRule != null }

        // Map birthdays onto effective dates across the visible range (handles Feb 29 leap year safely!)
        val birthdaysByDate = mutableMapOf<LocalDate, MutableList<Birthday>>()
        val years = setOf(start.year, end.year)
        for (b in bundle.birthdays) {
            for (y in years) {
                val eff = BirthdaySyncManager.effectiveBirthdayInYear(b.birthMonth, b.birthDay, y)
                if (!eff.isBefore(start) && !eff.isAfter(end)) {
                    birthdaysByDate.getOrPut(eff) { mutableListOf() }.add(b)
                }
            }
        }

        // Compute up to 3 color-coded indicator dots per date:
        // Sapphire = time reminders, Emerald = birthdays, Amber-Gold = location/car context & projected recurrences
        val dotsMap = mutableMapOf<LocalDate, CalendarDayDots>()
        val allDates = (projected.keys + birthdaysByDate.keys).toSet()
        for (d in allDates) {
            val dayTasks = projected[d].orEmpty()
            val hasTime = dayTasks.any { it.dueAtEpochMs != null && it.triggerRule == null } ||
                dayTasks.any { t ->
                    t.triggerRule?.allConditions().orEmpty().any {
                        it is TriggerCondition.ExactTime || it is TriggerCondition.TimeWindow
                    }
                }
            val hasContext = dayTasks.any { t ->
                t.recurrence != null || t.triggerRule?.allConditions().orEmpty().any {
                    it is TriggerCondition.LocationArrive ||
                        it is TriggerCondition.LocationLeave ||
                        it is TriggerCondition.LocationDwell ||
                        it is TriggerCondition.CarEnter ||
                        it is TriggerCondition.CarExit ||
                        it is TriggerCondition.EnRouteCorridor ||
                        it is TriggerCondition.SolarEvent
                }
            }
            val hasBday = !birthdaysByDate[d].isNullOrEmpty()
            dotsMap[d] = CalendarDayDots(
                hasTimeReminder = hasTime,
                hasBirthday = hasBday,
                hasContextOrRecurring = hasContext
            )
        }

        val completedForDateIds = bundle.completions
            .filter { Instant.ofEpochMilli(it.completedAtEpochMs).atZone(zone).toLocalDate() == date }
            .map { it.taskId }
            .toSet()

        val (anytimeToday, timelineSlots) = buildMyDayHybridTimeline(
            tasks = bundle.tasks,
            placesById = bundle.places.associateBy { it.id },
            targetDate = date,
            zone = zone
        )

        CalendarUiState(
            viewMode = mode,
            selectedDate = date,
            visibleMonth = month,
            anytimeTodayTasks = anytimeToday,
            myDayTimelineSlots = timelineSlots,
            completedTodayIds = completedForDateIds,
            projectedTasksByDate = projected,
            birthdaysByDate = birthdaysByDate,
            dayDotsByDate = dotsMap,
            contextOnlyTasks = contextOnly,
            completions = bundle.completions
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun setViewMode(mode: CalendarViewMode) {
        viewMode.value = mode
    }

    fun selectDate(date: LocalDate) {
        selectedDate.value = date
        visibleMonth.value = YearMonth.from(date)
    }

    fun openDayTimeline(date: LocalDate) {
        selectedDate.value = date
        visibleMonth.value = YearMonth.from(date)
        viewMode.value = CalendarViewMode.MY_DAY
    }

    fun shiftMonth(delta: Long) {
        val next = visibleMonth.value.plusMonths(delta)
        visibleMonth.value = next
        selectedDate.value = next.atDay(1)
    }

    fun toggleTaskCompletedInline(task: Task) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            if (task.status == TaskStatus.COMPLETED) {
                repository.upsertTask(task.copy(status = TaskStatus.ACTIVE, updatedAtEpochMs = now))
            } else {
                val updated = RecurrenceCalculator.completeTask(task, now)
                repository.upsertTask(updated)
                repository.recordCompletion(
                    TaskCompletionRecord(
                        taskId = task.id,
                        taskTitle = task.title,
                        completedAtEpochMs = now,
                        contextSummary = deriveContextTag(task)
                    )
                )
            }
        }
    }

    private fun deriveContextTag(task: Task): String {
        val conds = task.triggerRule?.allConditions().orEmpty()
        for (c in conds) {
            when (c) {
                is TriggerCondition.LocationArrive -> return "@${c.placeNameHint.ifBlank { "Place" }}"
                is TriggerCondition.LocationLeave -> return "@${c.placeNameHint.ifBlank { "Place" }}"
                is TriggerCondition.CarEnter, is TriggerCondition.CarExit -> return "@Car"
                is TriggerCondition.PhoneCall -> return "@Call"
                else -> Unit
            }
        }
        return "My Day"
    }

    private fun buildMyDayHybridTimeline(
        tasks: List<Task>,
        placesById: Map<String, SmartPlace>,
        targetDate: LocalDate,
        zone: ZoneId
    ): Pair<List<Task>, List<TimelineSlotItem>> {
        val visibleTasks = tasks.filter { it.status != TaskStatus.ARCHIVED }
        val anytimeToday = mutableListOf<Task>()
        val slots = mutableListOf<TimelineSlotItem>()

        val morningHome = mutableListOf<Task>()
        val commuteCar = mutableListOf<Task>()
        val atWork = mutableListOf<Task>()
        val enRouteErrands = mutableListOf<Task>()
        val eveningHome = mutableListOf<Task>()

        for (task in visibleTasks) {
            val dueMs = task.dueAtEpochMs
            val conds = task.triggerRule?.allConditions().orEmpty()

            if (task.isTodo) {
                anytimeToday += task
                continue
            }

            val placedInContext = when {
                conds.any { it is TriggerCondition.CarEnter || it is TriggerCondition.CarExit } -> {
                    commuteCar += task
                    true
                }
                conds.any {
                    it is TriggerCondition.LocationArrive &&
                        (placesById[it.placeId]?.category == PlaceCategory.WORK || it.placeNameHint.contains("Office", true) || it.placeNameHint.contains("Work", true))
                } -> {
                    atWork += task
                    true
                }
                conds.any {
                    (it is TriggerCondition.LocationArrive || it is TriggerCondition.EnRouteCorridor) &&
                        (placesById[if (it is TriggerCondition.LocationArrive) it.placeId else (it as TriggerCondition.EnRouteCorridor).placeId]?.category in setOf(
                            PlaceCategory.SUPERMARKET,
                            PlaceCategory.PHARMACY,
                            PlaceCategory.GYM,
                            PlaceCategory.PARENTS
                        ))
                } -> {
                    enRouteErrands += task
                    true
                }
                conds.any { it is TriggerCondition.SolarEvent } -> {
                    eveningHome += task
                    true
                }
                conds.any {
                    it is TriggerCondition.LocationArrive &&
                        (placesById[it.placeId]?.category == PlaceCategory.HOME || it.placeNameHint.equals("Home", true))
                } -> {
                    morningHome += task
                    true
                }
                else -> false
            }

            if (!placedInContext && dueMs != null) {
                val zdt = Instant.ofEpochMilli(dueMs).atZone(zone)
                if (zdt.toLocalDate() == targetDate || (targetDate == LocalDate.now(zone) && zdt.toLocalDate().isBefore(targetDate))) {
                    val time = zdt.toLocalTime()
                    if (time == LocalTime.MIDNIGHT) {
                        anytimeToday += task
                    } else {
                        val minOfDay = time.hour * 60 + time.minute
                        slots += TimelineSlotItem.ExactTimeBlock(
                            sortMinuteOfDay = minOfDay,
                            timeLabel = "%02d:%02d".format(time.hour, time.minute),
                            task = task
                        )
                    }
                }
            } else if (!placedInContext) {
                anytimeToday += task
            }
        }

        if (morningHome.isNotEmpty()) {
            slots += TimelineSlotItem.ContextGroupBlock(8 * 60, "08:00", "Morning @Home", "🏠", morningHome)
        }
        if (commuteCar.isNotEmpty()) {
            slots += TimelineSlotItem.ContextGroupBlock(8 * 60 + 45, "08:45", "Commute @Car", "🚗", commuteCar)
        }
        if (atWork.isNotEmpty()) {
            slots += TimelineSlotItem.ContextGroupBlock(10 * 60, "10:00", "At @Work", "💼", atWork)
        }
        if (enRouteErrands.isNotEmpty()) {
            slots += TimelineSlotItem.ContextGroupBlock(17 * 60 + 30, "17:30", "En-Route @Market & Errands", "📍", enRouteErrands)
        }
        if (eveningHome.isNotEmpty()) {
            slots += TimelineSlotItem.ContextGroupBlock(19 * 60, "19:00", "Evening @Home • Sunset", "🌅", eveningHome)
        }

        return anytimeToday to slots.sortedBy { it.sortMinuteOfDay }
    }

    private data class CalendarDataBundle(
        val tasks: List<Task>,
        val places: List<SmartPlace>,
        val completions: List<TaskCompletionRecord>,
        val birthdays: List<Birthday>
    )
}
