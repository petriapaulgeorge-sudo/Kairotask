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
    @ApplicationContext private val context: Context,
    private val languageManager: com.kairotask.app.core.security.LanguageManager
) {
    private fun localizedContext(): Context {
        val tag = languageManager.currentLanguageTag.value
        val locale = java.util.Locale.forLanguageTag(if (tag == "in") "id" else tag)
        val config = android.content.res.Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }

    fun ensureChannelsCreated() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val loc = localizedContext()

        val triggersChannel = NotificationChannel(
            CHANNEL_TRIGGERS,
            loc.getString(UiR.string.notif_channel_triggers_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = loc.getString(UiR.string.notif_channel_triggers_desc)
            enableVibration(true)
        }

        val monitorChannel = NotificationChannel(
            CHANNEL_MONITOR,
            loc.getString(UiR.string.notif_channel_monitor_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = loc.getString(UiR.string.notif_channel_monitor_desc)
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
        val loc = localizedContext()
        val notifId = task.id.hashCode()

        val openAppIntent = PendingIntent.getActivity(
            context,
            notifId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val displayTitle = if (task.isPrivate) loc.getString(UiR.string.notif_private_title) else "${task.emoji} ${task.title}"
        val displayBody = if (task.isPrivate) {
            loc.getString(UiR.string.notif_private_body)
        } else {
            buildString {
                append(triggerReason)
                if (task.checklist.isNotEmpty()) {
                    val remaining = task.checklist.count { !it.isCompleted }
                    append(" • $remaining")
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
                loc.getString(UiR.string.action_complete),
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_COMPLETE, notifId + 1)
            )
            .addAction(
                0,
                loc.getString(UiR.string.action_snooze_1h),
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_SNOOZE_1H, notifId + 2)
            )
            .addAction(
                0,
                loc.getString(UiR.string.action_until_home),
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_SNOOZE_HOME, notifId + 3)
            )
            .addAction(
                0,
                loc.getString(UiR.string.action_until_car),
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_SNOOZE_CAR, notifId + 4)
            )
            .addAction(
                0,
                if (sticky) loc.getString(UiR.string.action_unpin) else loc.getString(UiR.string.action_pin),
                actionPendingIntent(task.id, NotificationActionReceiver.ACTION_TOGGLE_STICKY, notifId + 5)
            )

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        }
    }

    fun cancelTaskNotification(taskId: String) {
        NotificationManagerCompat.from(context).cancel(taskId.hashCode())
    }

    /**
     * Posts a context-aware Birthday notification with actionable 1-tap buttons:
     * - 📞 Call [Name]
     * - 💬 WhatsApp
     * - Mark Wished
     */
    fun showBirthdayNotification(birthday: com.kairotask.app.core.model.Birthday, turningAge: Int?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannelsCreated()
        val notifId = birthdayNotificationId(birthday.id)
        val openAppIntent = PendingIntent.getActivity(
            context,
            notifId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val agePart = if (turningAge != null) " (turning $turningAge)" else ""
        val title = "🎂 ${birthday.personName}'s Birthday$agePart!"
        val body = birthday.notes.ifBlank {
            "Send warm birthday wishes to ${birthday.personName} today."
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_TRIGGERS)
            .setSmallIcon(UiR.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

        val phone = birthday.phoneNumber?.trim().orEmpty()
        if (phone.isNotBlank()) {
            val callIntent = Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$phone")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val callPi = PendingIntent.getActivity(
                context,
                notifId + 1,
                callIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "📞 Call ${birthday.personName}", callPi)

            val waDigits = phone.filter { it.isDigit() }
            if (waDigits.isNotBlank()) {
                val waIntent = Intent(
                    Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://wa.me/$waDigits")
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                val waPi = PendingIntent.getActivity(
                    context,
                    notifId + 2,
                    waIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, "💬 WhatsApp", waPi)
            }
        }

        val markWishedIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_MARK_BIRTHDAY_WISHED
            putExtra(NotificationActionReceiver.EXTRA_BIRTHDAY_ID, birthday.id)
        }
        val markWishedPi = PendingIntent.getBroadcast(
            context,
            notifId + 3,
            markWishedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(0, "Mark Wished", markWishedPi)

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        }
    }

    fun cancelBirthdayNotification(birthdayId: String) {
        NotificationManagerCompat.from(context).cancel(birthdayNotificationId(birthdayId))
    }

    fun showFocusTimerNotification(
        taskTitle: String,
        emoji: String,
        elapsedFormatted: String,
        remainingFormatted: String,
        isPaused: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        ensureChannelsCreated()
        val openAppIntent = PendingIntent.getActivity(
            context,
            FOCUS_TIMER_NOTIF_ID,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val statusLabel = if (isPaused) "Paused" else "Focusing"
        val builder = NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(UiR.drawable.ic_launcher_monochrome)
            .setContentTitle("$emoji $statusLabel • $elapsedFormatted")
            .setContentText("$taskTitle • Remaining $remainingFormatted")
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        runCatching {
            NotificationManagerCompat.from(context).notify(FOCUS_TIMER_NOTIF_ID, builder.build())
        }
    }

    fun cancelFocusTimerNotification() {
        NotificationManagerCompat.from(context).cancel(FOCUS_TIMER_NOTIF_ID)
    }

    private fun birthdayNotificationId(birthdayId: String): Int =
        ("bday_$birthdayId").hashCode()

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
        private const val FOCUS_TIMER_NOTIF_ID = 90_441
    }
}
