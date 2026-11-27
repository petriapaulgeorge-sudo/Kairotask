package com.kairotask.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.RecurrenceCalculator
import com.kairotask.app.core.model.PlaceCategory
import com.kairotask.app.core.model.TaskCompletionRecord
import com.kairotask.app.core.model.TaskStatus
import com.kairotask.app.notification.KairotaskNotificationManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Handles all actionable notification buttons:
 * - Complete (supports recurrence + checklist auto-reset)
 * - Snooze 1h
 * - Snooze until Home (dynamically converts to one-time Home arrival trigger)
 * - Snooze until Car (dynamically converts to one-time Car BT trigger)
 * - Toggle Sticky/Pin
 * - Dismissed (increments ignoredCount for Smart Task Decay >= 3)
 */
@AndroidEntryPoint
class NotificationActionReceiver : BroadcastReceiver() {

    @Inject lateinit var repository: KairotaskRepository
    @Inject lateinit var notificationManager: KairotaskNotificationManager

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == ACTION_MARK_BIRTHDAY_WISHED) {
            val birthdayId = intent.getStringExtra(EXTRA_BIRTHDAY_ID) ?: return
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    repository.markBirthdayWished(birthdayId, java.time.LocalDate.now().year)
                    notificationManager.cancelBirthdayNotification(birthdayId)
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val task = repository.getTaskById(taskId) ?: return@launch
                val now = System.currentTimeMillis()
                when (action) {
                    ACTION_COMPLETE -> {
                        val updated = RecurrenceCalculator.completeTask(task, now)
                        repository.upsertTask(updated)
                        repository.recordCompletion(
                            TaskCompletionRecord(
                                taskId = task.id,
                                taskTitle = task.title,
                                completedAtEpochMs = now,
                                contextSummary = "Completed from notification"
                            )
                        )
                        notificationManager.cancelTaskNotification(taskId)
                    }

                    ACTION_SNOOZE_1H -> {
                        repository.upsertTask(
                            task.copy(
                                status = TaskStatus.SNOOZED,
                                snoozedUntilEpochMs = now + 3_600_000L,
                                snoozeTargetPlaceId = null,
                                snoozeUntilCar = false,
                                updatedAtEpochMs = now
                            )
                        )
                        notificationManager.cancelTaskNotification(taskId)
                    }

                    ACTION_SNOOZE_HOME -> {
                        val homePlace = repository.getAllPlaces()
                            .firstOrNull { it.category == PlaceCategory.HOME }
                        repository.upsertTask(
                            task.copy(
                                status = TaskStatus.SNOOZED,
                                snoozedUntilEpochMs = null,
                                snoozeTargetPlaceId = homePlace?.id ?: "place_home",
                                snoozeUntilCar = false,
                                updatedAtEpochMs = now
                            )
                        )
                        notificationManager.cancelTaskNotification(taskId)
                    }

                    ACTION_SNOOZE_CAR -> {
                        repository.upsertTask(
                            task.copy(
                                status = TaskStatus.SNOOZED,
                                snoozedUntilEpochMs = null,
                                snoozeTargetPlaceId = null,
                                snoozeUntilCar = true,
                                updatedAtEpochMs = now
                            )
                        )
                        notificationManager.cancelTaskNotification(taskId)
                    }

                    ACTION_TOGGLE_STICKY -> {
                        val nextSticky = !task.isStickyNotification
                        val updated = task.copy(isStickyNotification = nextSticky, updatedAtEpochMs = now)
                        repository.upsertTask(updated)
                        notificationManager.showTriggeredTaskNotification(
                            task = updated,
                            triggerReason = if (nextSticky) "Pinned reminder" else "Unpinned reminder",
                            sticky = nextSticky
                        )
                    }

                    ACTION_DISMISSED -> {
                        repository.upsertTask(
                            task.copy(
                                ignoredCount = task.ignoredCount + 1,
                                updatedAtEpochMs = now
                            )
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_BIRTHDAY_ID = "extra_birthday_id"
        const val ACTION_COMPLETE = "com.kairotask.app.action.COMPLETE"
        const val ACTION_SNOOZE_1H = "com.kairotask.app.action.SNOOZE_1H"
        const val ACTION_SNOOZE_HOME = "com.kairotask.app.action.SNOOZE_HOME"
        const val ACTION_SNOOZE_CAR = "com.kairotask.app.action.SNOOZE_CAR"
        const val ACTION_TOGGLE_STICKY = "com.kairotask.app.action.TOGGLE_STICKY"
        const val ACTION_DISMISSED = "com.kairotask.app.action.DISMISSED"
        const val ACTION_MARK_BIRTHDAY_WISHED = "com.kairotask.app.action.MARK_BIRTHDAY_WISHED"
    }
}
