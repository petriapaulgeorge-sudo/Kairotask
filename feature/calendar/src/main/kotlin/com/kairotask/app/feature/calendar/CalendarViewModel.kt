package com.kairotask.app.feature.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.BirthdaySyncManager
import com.kairotask.app.core.engine.FreeTimeGap
import com.kairotask.app.core.engine.RecurrenceCalculator
import com.kairotask.app.core.engine.TimelineGapCalculator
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

    data class FreeGapBlock(
        override val sortMinuteOfDay: Int,
        val gap: FreeTimeGap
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
    val displayPrefs: TabDisplayPreferences = TabDisplayPreferences(layout = DisplayLayoutMode.CALENDAR),
    val selectedDate: LocalDate = LocalDate.now(),
    val visibleMonth: YearMonth = YearMonth.now(),
    val allTasks: List<Task> = emptyList(),
    val places: List<SmartPlace> = emptyList(),
    val anytimeTodayTasks: List<Task> = emptyList(),
    val myDayTimelineSlots: List<TimelineSlotItem> = emptyList(),
    val completedTodayIds: Set<String> = emptySet(),
    val projectedTasksByDate: Map<LocalDate, List<Task>> = emptyMap(),
    val birthdaysByDate: Map<LocalDate, List<Birthday>> = emptyMap(),
    val dayDotsByDate: Map<LocalDate, CalendarDayDots> = emptyMap(),
    val completionRatioByDate: Map<LocalDate, Float> = emptyMap(),
    val contextOnlyTasks: List<Task> = emptyList(),
    val completions: List<TaskCompletionRecord> = emptyList(),
    val snackbarMessage: String? = null
)

@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val repository: KairotaskRepository
) : ViewModel() {

    private val viewMode = MutableStateFlow(CalendarViewMode.MY_DAY)
    private val selectedDate = MutableStateFlow(LocalDate.now())
    private val visibleMonth = MutableStateFlow(YearMonth.now())
    private val snackbarMessage = MutableStateFlow<String?>(null)

    private val repoFlow = combine(
        repository.tasksFlow,
        repository.placesFlow,
        repository.completionsFlow,
        repository.birthdaysFlow,
        repository.carProfilesFlow
    ) { tasks, places, completions, birthdays, cars ->
        CalendarDataBundle(tasks, places, completions, birthdays, cars)
    }

    private val metaFlow = combine(
        repository.settingsFlow,
        snackbarMessage
    ) { settings, msg ->
        settings to msg
    }

    val uiState: StateFlow<CalendarUiState> = combine(
        repoFlow,
        metaFlow,
        viewMode,
        selectedDate,
        visibleMonth
    ) { bundle, (settings, snackbar), mode, date, month ->
        val zone = ZoneId.systemDefault()
        val start = month.atDay(1).minusDays(7)
        val end = month.atEndOfMonth().plusDays(14)
        val projected = RecurrenceCalculator.projectTasksByDate(bundle.tasks, start, end, zone)
        val contextOnly = bundle.tasks.filter { it.dueAtEpochMs == null && it.triggerRule != null }

        // Map birthdays onto effective dates across the visible range (handles Feb 29 leap year safely)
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
            val hasTime = dayTasks.any {
                it.schedulingMode == TaskSchedulingMode.PLANNED ||
                    (it.dueAtEpochMs != null && it.triggerRule == null)
            } || dayTasks.any { t ->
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

        val completionsByDate = bundle.completions.groupBy {
            Instant.ofEpochMilli(it.completedAtEpochMs).atZone(zone).toLocalDate()
        }
        val completedForDateIds = completionsByDate[date].orEmpty().map { it.taskId }.toSet()

        // Compute completion progress ring ratio for each visible date (for the interactive 7-day strip)
        val ratioMap = mutableMapOf<LocalDate, Float>()
        val stripStart = date.minusDays(7)
        val stripEnd = date.plusDays(7)
        var cursor = stripStart
        while (!cursor.isAfter(stripEnd)) {
            val doneIds = completionsByDate[cursor].orEmpty().map { it.taskId }.toSet()
            val scheduledForDay = projected[cursor].orEmpty()
            val totalForDay = (scheduledForDay.map { it.id }.toSet() + doneIds).size
            val doneCount = doneIds.size + scheduledForDay.count { it.status == TaskStatus.COMPLETED && it.id !in doneIds }
            ratioMap[cursor] = if (totalForDay > 0) (doneCount.toFloat() / totalForDay.toFloat()).coerceIn(0f, 1f) else 0f
            cursor = cursor.plusDays(1)
        }

        val activePlaceIds = bundle.places.filter { it.isCurrentlyInside }.map { it.id }.toSet()
        val isInCar = bundle.cars.any { it.isConnected }
        val (anytimeToday, timelineSlots) = buildMyDayHybridTimeline(
            tasks = bundle.tasks,
            placesById = bundle.places.associateBy { it.id },
            targetDate = date,
            activePlaceIds = activePlaceIds,
            isInCar = isInCar,
            zone = zone
        )

        CalendarUiState(
            viewMode = mode,
            displayPrefs = settings.tab2DisplayPrefs,
            selectedDate = date,
            visibleMonth = month,
            allTasks = bundle.tasks,
            places = bundle.places,
            anytimeTodayTasks = anytimeToday,
            myDayTimelineSlots = timelineSlots,
            completedTodayIds = completedForDateIds,
            projectedTasksByDate = projected,
            birthdaysByDate = birthdaysByDate,
            dayDotsByDate = dotsMap,
            completionRatioByDate = ratioMap,
            contextOnlyTasks = contextOnly,
            completions = bundle.completions,
            snackbarMessage = snackbar
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun setViewMode(mode: CalendarViewMode) {
        viewMode.value = mode
    }

    fun updateDisplayPrefs(prefs: TabDisplayPreferences) {
        viewModelScope.launch {
            repository.updateTab2DisplayPrefs(prefs)
        }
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

    fun clearSnackbar() {
        snackbarMessage.value = null
    }

    /**
     * 1-tap "Fit from Inbox": slots an unscheduled INBOX task directly into the selected free-time gap.
     */
    fun slotInboxTaskIntoGap(task: Task, date: LocalDate, startMinute: Int) {
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val dueEpoch = date.atTime(LocalTime.of((startMinute / 60).coerceIn(0, 23), (startMinute % 60).coerceIn(0, 59)))
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
            repository.upsertTask(
                task.copy(
                    schedulingMode = TaskSchedulingMode.PLANNED,
                    scheduledStartMinute = startMinute,
                    dueAtEpochMs = dueEpoch,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            )
            snackbarMessage.value = "Slotted ${task.emoji} '${task.title}' at ${TimelineGapCalculator.formatClockMinute(startMinute)}"
        }
    }

    /**
     * Creates a new task directly from a free-time gap card pre-filled with exact date, start time, and duration.
     */
    fun createTaskFromGap(
        title: String,
        emoji: String,
        isEmojiLocked: Boolean,
        date: LocalDate,
        startMinute: Int,
        durationMinutes: Int,
        schedulingMode: TaskSchedulingMode,
        colorHex: String
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val dueEpoch = when (schedulingMode) {
                TaskSchedulingMode.PLANNED -> date
                    .atTime(LocalTime.of((startMinute / 60).coerceIn(0, 23), (startMinute % 60).coerceIn(0, 59)))
                    .atZone(zone).toInstant().toEpochMilli()
                TaskSchedulingMode.ALL_DAY -> date
                    .atTime(LocalTime.MIDNIGHT)
                    .atZone(zone).toInstant().toEpochMilli()
                TaskSchedulingMode.INBOX -> null
            }
            val task = Task(
                title = title.trim(),
                emoji = emoji,
                isEmojiUserLocked = isEmojiLocked,
                estimatedMinutes = durationMinutes.coerceIn(5, 480),
                schedulingMode = schedulingMode,
                scheduledStartMinute = if (schedulingMode == TaskSchedulingMode.PLANNED) startMinute else null,
                colorHex = colorHex,
                dueAtEpochMs = dueEpoch
            )
            repository.upsertTask(task)
            snackbarMessage.value = "Scheduled ${task.emoji} '${task.title}' (${schedulingMode.displayName})"
        }
    }

    fun moveTaskToKanbanColumn(task: Task, targetColumnKey: String, grouping: TaskGroupingMode) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val places = repository.getAllPlaces()
            val updated = when (grouping) {
                TaskGroupingMode.STATUS -> when (targetColumnKey) {
                    "INBOX" -> task.copy(
                        status = TaskStatus.ACTIVE,
                        schedulingMode = TaskSchedulingMode.INBOX,
                        scheduledStartMinute = null,
                        dueAtEpochMs = null,
                        updatedAtEpochMs = now
                    )
                    "TODAY" -> task.copy(
                        status = TaskStatus.ACTIVE,
                        schedulingMode = if (task.schedulingMode == TaskSchedulingMode.INBOX) TaskSchedulingMode.ALL_DAY else task.schedulingMode,
                        dueAtEpochMs = LocalDate.now().atTime(17, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                        updatedAtEpochMs = now
                    )
                    "COMPLETED" -> RecurrenceCalculator.completeTask(task, now)
                    else -> task
                }

                TaskGroupingMode.CONTEXT_PLACE -> when (targetColumnKey) {
                    "HOME" -> {
                        val home = places.firstOrNull { it.category == PlaceCategory.HOME }
                        task.copy(
                            triggerRule = TriggerRule(
                                rootNode = RuleNode.Leaf(
                                    TriggerCondition.LocationArrive(home?.id ?: "place_home", home?.name ?: "Home")
                                )
                            ),
                            updatedAtEpochMs = now
                        )
                    }
                    "CAR" -> task.copy(
                        triggerRule = TriggerRule(rootNode = RuleNode.Leaf(TriggerCondition.CarEnter())),
                        updatedAtEpochMs = now
                    )
                    "WORK" -> {
                        val work = places.firstOrNull { it.category == PlaceCategory.WORK }
                        task.copy(
                            isWorkRelated = true,
                            triggerRule = TriggerRule(
                                rootNode = RuleNode.Leaf(
                                    TriggerCondition.LocationArrive(work?.id ?: "place_work", work?.name ?: "Work")
                                )
                            ),
                            updatedAtEpochMs = now
                        )
                    }
                    "MARKET" -> {
                        val market = places.firstOrNull { it.category == PlaceCategory.SUPERMARKET }
                        task.copy(
                            triggerRule = TriggerRule(
                                rootNode = RuleNode.Leaf(
                                    TriggerCondition.LocationArrive(market?.id ?: "place_supermarket", market?.name ?: "Market")
                                )
                            ),
                            updatedAtEpochMs = now
                        )
                    }
                    else -> task.copy(triggerRule = null, isWorkRelated = false, updatedAtEpochMs = now)
                }
            }
            repository.upsertTask(updated)
            snackbarMessage.value = "Moved '${task.title}' to $targetColumnKey"
        }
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
        activePlaceIds: Set<String>,
        isInCar: Boolean,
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
            // 1. Explicit PLANNED blocks always anchor cleanly onto the timeline spine
            if (task.schedulingMode == TaskSchedulingMode.PLANNED && task.scheduledStartMinute != null) {
                val dueMs = task.dueAtEpochMs
                val matchesDate = dueMs == null ||
                    Instant.ofEpochMilli(dueMs).atZone(zone).toLocalDate() == targetDate ||
                    (targetDate == LocalDate.now(zone) && Instant.ofEpochMilli(dueMs).atZone(zone).toLocalDate().isBefore(targetDate))
                if (matchesDate) {
                    val startMin = task.scheduledStartMinute!!
                    slots += TimelineSlotItem.ExactTimeBlock(
                        sortMinuteOfDay = startMin,
                        timeLabel = TimelineGapCalculator.formatClockMinute(startMin),
                        task = task
                    )
                }
                continue
            }

            if (task.schedulingMode == TaskSchedulingMode.ALL_DAY) {
                val dueMs = task.dueAtEpochMs
                val matchesDate = dueMs == null || Instant.ofEpochMilli(dueMs).atZone(zone).toLocalDate() == targetDate
                if (matchesDate) {
                    anytimeToday += task
                }
                continue
            }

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

        // 2. Interleave Free-Time Gap cards (>= 20 min) computed from PLANNED timeline blocks
        val nowLocal = LocalTime.now(zone)
        val currentMinuteForCalc = if (targetDate == LocalDate.now(zone)) {
            nowLocal.hour * 60 + nowLocal.minute
        } else {
            null
        }
        val freeGaps = TimelineGapCalculator.findFreeGaps(
            tasks = visibleTasks,
            selectedDate = targetDate,
            currentMinuteOfDay = currentMinuteForCalc,
            activePlaceIds = activePlaceIds,
            isInCar = isInCar,
            zoneId = zone
        )
        for (gap in freeGaps) {
            slots += TimelineSlotItem.FreeGapBlock(
                sortMinuteOfDay = gap.startMinute,
                gap = gap
            )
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
        val birthdays: List<Birthday>,
        val cars: List<CarBluetoothProfile>
    )
}
