package com.kairotask.app.core.engine

import com.kairotask.app.core.model.*

enum class TaskKindFilter(val label: String) {
    ALL("All"),
    TODO_ONLY("To-Do"),
    REMINDERS_ONLY("Reminders")
}

enum class DashboardFilterChip(val label: String) {
    ALL("All"),
    UNDER_15_MIN("< 15 min"),
    LOW_ENERGY("Low Energy"),
    DEEP_FOCUS("Deep Focus"),
    CALLS_MESSAGES("Calls / Messages")
}

data class PrioritizedTask(
    val task: Task,
    val score: Int,
    val contextBadges: List<String>
)

/**
 * Dynamically prioritizes active tasks for Tab 1 ("Here & Now")
 * based on live location/Wi-Fi, Car Bluetooth, overdue status, due today, and priority.
 */
object DashboardPrioritizer {

    fun rank(
        tasks: List<Task>,
        snapshot: ContextSnapshot,
        filter: DashboardFilterChip = DashboardFilterChip.ALL,
        kindFilter: TaskKindFilter = TaskKindFilter.ALL
    ): List<PrioritizedTask> {
        val activePlaceIds = snapshot.placePresence
            .filterValues { it.isInside }
            .keys
        val inCar = snapshot.carState.connectedProfileId != null

        return tasks
            .asSequence()
            .filter { it.status == TaskStatus.ACTIVE || it.status == TaskStatus.SNOOZED }
            .filter { task ->
                when (kindFilter) {
                    TaskKindFilter.ALL -> true
                    TaskKindFilter.TODO_ONLY -> task.isTodo
                    TaskKindFilter.REMINDERS_ONLY -> task.isReminder
                }
            }
            .filter { task ->
                if (snapshot.globalSettings.vacationFocusModeEnabled &&
                    (task.isWorkRelated || task.isCommuteOrSchool)
                ) {
                    false
                } else {
                    true
                }
            }
            .filter { matchesFilter(it, filter) }
            .map { task ->
                var score = task.priority.weight * 10
                val badges = mutableListOf<String>()

                val conditions = task.triggerRule?.allConditions().orEmpty()
                for (cond in conditions) {
                    when (cond) {
                        is TriggerCondition.LocationArrive -> {
                            if (cond.placeId in activePlaceIds) {
                                score += 100
                                val name = snapshot.places[cond.placeId]?.name ?: cond.placeNameHint.ifBlank { "Here" }
                                badges += "At $name"
                            }
                        }
                        is TriggerCondition.LocationDwell -> {
                            if (cond.placeId in activePlaceIds) {
                                score += 90
                                badges += "Here Now"
                            }
                        }
                        is TriggerCondition.CarEnter, is TriggerCondition.CarExit -> {
                            if (inCar) {
                                score += 95
                                badges += "In Car"
                            }
                        }
                        is TriggerCondition.EnRouteCorridor -> {
                            if (inCar) {
                                score += 70
                                badges += "En-Route"
                            }
                        }
                        else -> Unit
                    }
                }

                val due = task.dueAtEpochMs
                if (due != null) {
                    when {
                        due < snapshot.nowEpochMs -> {
                            score += 85
                            badges += "Overdue"
                        }
                        due - snapshot.nowEpochMs <= 24 * 3_600_000L -> {
                            score += 60
                            badges += "Due Today"
                        }
                    }
                }

                if (task.needsDecayPrompt) {
                    badges += "Ignored ${task.ignoredCount}×"
                }

                PrioritizedTask(
                    task = task,
                    score = score,
                    contextBadges = badges.distinct()
                )
            }
            .sortedWith(compareByDescending<PrioritizedTask> { it.score }.thenBy { it.task.dueAtEpochMs ?: Long.MAX_VALUE })
            .toList()
    }

    private fun matchesFilter(task: Task, filter: DashboardFilterChip): Boolean = when (filter) {
        DashboardFilterChip.ALL -> true
        DashboardFilterChip.UNDER_15_MIN -> task.estimatedMinutes <= 15
        DashboardFilterChip.LOW_ENERGY -> task.energyLevel == EnergyLevel.LOW
        DashboardFilterChip.DEEP_FOCUS -> task.energyLevel == EnergyLevel.DEEP_FOCUS
        DashboardFilterChip.CALLS_MESSAGES -> task.isCallOrMessageTask
    }
}
