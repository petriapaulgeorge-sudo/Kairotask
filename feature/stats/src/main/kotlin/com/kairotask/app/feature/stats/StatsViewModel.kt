package com.kairotask.app.feature.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.ProductivityAnalytics
import com.kairotask.app.core.engine.StatsTimeRange
import com.kairotask.app.core.engine.StreakAnalyticsEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import javax.inject.Inject

data class StatsUiState(
    val selectedRange: StatsTimeRange = StatsTimeRange.WEEK_7D,
    val selectedBarIndex: Int? = null,
    val analytics: ProductivityAnalytics = StreakAnalyticsEngine.analyze(emptyList(), emptyList()),
    val isVacationModeActive: Boolean = false
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    repository: KairotaskRepository
) : ViewModel() {

    private val selectedRange = MutableStateFlow(StatsTimeRange.WEEK_7D)
    private val selectedBarIndex = MutableStateFlow<Int?>(null)

    val uiState: StateFlow<StatsUiState> = combine(
        repository.completionsFlow,
        repository.tasksFlow,
        repository.settingsFlow,
        selectedRange,
        selectedBarIndex
    ) { completions, tasks, settings, range, barIdx ->
        val parsedVacationDays = settings.vacationModeDatesIso
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .toMutableSet()
        if (settings.vacationFocusModeEnabled) {
            parsedVacationDays += LocalDate.now()
        }

        val analytics = StreakAnalyticsEngine.analyze(
            completions = completions,
            tasks = tasks,
            vacationDays = parsedVacationDays
        )
        StatsUiState(
            selectedRange = range,
            selectedBarIndex = barIdx,
            analytics = analytics,
            isVacationModeActive = settings.vacationFocusModeEnabled
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    fun selectRange(range: StatsTimeRange) {
        selectedRange.value = range
        selectedBarIndex.value = null
    }

    fun selectBar(index: Int?) {
        selectedBarIndex.value = index
    }
}
