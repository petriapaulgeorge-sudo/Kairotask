package com.kairotask.app.feature.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.RecurrenceCalculator
import com.kairotask.app.core.model.Task
import com.kairotask.app.core.model.TaskCompletionRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

enum class CalendarViewMode(val label: String) {
    MONTH("Month"),
    WEEK("Week"),
    AGENDA("Agenda")
}

data class CalendarUiState(
    val viewMode: CalendarViewMode = CalendarViewMode.MONTH,
    val selectedDate: LocalDate = LocalDate.now(),
    val visibleMonth: YearMonth = YearMonth.now(),
    val projectedTasksByDate: Map<LocalDate, List<Task>> = emptyMap(),
    val contextOnlyTasks: List<Task> = emptyList(),
    val completions: List<TaskCompletionRecord> = emptyList()
)

@HiltViewModel
class CalendarViewModel @Inject constructor(
    repository: KairotaskRepository
) : ViewModel() {

    private val viewMode = MutableStateFlow(CalendarViewMode.MONTH)
    private val selectedDate = MutableStateFlow(LocalDate.now())
    private val visibleMonth = MutableStateFlow(YearMonth.now())

    val uiState: StateFlow<CalendarUiState> = combine(
        repository.tasksFlow,
        repository.completionsFlow,
        viewMode,
        selectedDate,
        visibleMonth
    ) { tasks, completions, mode, date, month ->
        val start = month.atDay(1).minusDays(7)
        val end = month.atEndOfMonth().plusDays(14)
        val projected = RecurrenceCalculator.projectTasksByDate(tasks, start, end)
        val contextOnly = tasks.filter { it.dueAtEpochMs == null && it.triggerRule != null }

        CalendarUiState(
            viewMode = mode,
            selectedDate = date,
            visibleMonth = month,
            projectedTasksByDate = projected,
            contextOnlyTasks = contextOnly,
            completions = completions
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun setViewMode(mode: CalendarViewMode) {
        viewMode.value = mode
    }

    fun selectDate(date: LocalDate) {
        selectedDate.value = date
        visibleMonth.value = YearMonth.from(date)
    }

    fun shiftMonth(delta: Long) {
        val next = visibleMonth.value.plusMonths(delta)
        visibleMonth.value = next
        selectedDate.value = next.atDay(1)
    }
}
