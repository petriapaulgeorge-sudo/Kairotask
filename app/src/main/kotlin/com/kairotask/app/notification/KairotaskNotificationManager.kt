package com.kairotask.app.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kairotask.app.MainActivity
import com.kairotask.app.core.model.Task
import com.kairotask.app.core.ui.R as UiR
import com.kairotask.app.receiver.NotificationActionReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KairotaskNotificationManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun ensureChannelsCreated() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val triggersChannel = NotificationChannel(
            CHANNEL_TRIGGERS,
            "Context Task Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Location, Car Bluetooth, Call, Messaging, and NFC task triggers"
            enableVibration(true)
        }

        val monitorChannel = NotificationChannel(
            CHANNEL_MONITOR,
            "Background Context Engine",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps local geofence & vehicle anchors accurate without cloud services"
        }

        manager.createNotificationChannels(listOf(triggersChannel, monitorChannel))
    }

    /**
     * Posts a rich actionable notification offering:
     * - Complete
     * - Snooze 1h
     * - Snooze until Home (dynamic one-time place trigger)
     * - Snooze until Car (dynamic one-time vehicle trigger)
     * - Sticky / Pin
     * Plus tracks dismissal via deleteIntent for Smart Task Decay (>= 3 dismissals).
     */
    fun showTriggeredTaskNotification(
        task: Task,
        triggerReason: String,
        sticky: Boolean = task.isStickyNotification
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannelsCreated()
        val notifId = task.id.hashCode()

        val openAppIntent = PendingIntent.getActivity(
            context,
            notifId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val displayTitle = if (task.isPrivate) "🔒 Private Kairotask Reminder" else "${task.emoji} ${task.title}"
        val displayBody = if (task.isPrivate) {
            "Unlock Kairotask Vault to inspect private task details."
        } else {
            buildString {
                append(triggerReason)
                if (task.checklist.isNotEmpty()) {
                    val remaining = task.checklist.count { !it.isCompleted }
                    append(" • $remaining checklist item(s)")
                }
            }
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_TRIGGERS)
            .setSmallIcon(UiR.drawable.ic_launcher_monochrome)
            .setContentTitle(displayTitle)
            .setContentText(displayBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(displayBody))
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(sticky)
            .setAutoCancel(!sticky)
            .setDeleteIntent(actionPendingIntent(task.id, NotificationActionReceiver.ACTION_DISMISSED, notifId + 10))
            .addAction(
                0,
                "Complete",
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_COMPLETE, notifId + 1)
            )
            .addAction(
                0,
                "Snooze 1h",
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_SNOOZE_1H, notifId + 2)
            )
            .addAction(
                0,
                "Until Home",
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_SNOOZE_HOME, notifId + 3)
            )
            .addAction(
                0,
                "Until Car",
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_SNOOZE_CAR, notifId + 4)
            )
            .addAction(
                0,
                if (sticky) "Unpin" else "Pin",
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_TOGGLE_STICKY, notifId + 5)
            )

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        }
    }

    fun cancelTaskNotification(taskId: String) {
        NotificationManagerCompat.from(context).cancel(taskId.hashCode())
    }

    private fun actionPendingIntent(taskId: String, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(NotificationActionReceiver.EXTRA_TASK_ID, taskId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_TRIGGERS = "kairotask_context_triggers"
        const val CHANNEL_MONITOR = "kairotask_context_monitor"
    }
}
