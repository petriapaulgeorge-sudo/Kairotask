package com.kairotask.app.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.kairotask.app.core.engine.IncomingMessageEvent
import com.kairotask.app.core.model.TriggerCondition
import com.kairotask.app.engine.ContextRuntimeCoordinator
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Strictly on-device NotificationListenerService (ZERO network permission / transmission).
 * Matches sender names or keywords across SMS, WhatsApp, Telegram, and Signal purely in RAM.
 */
@AndroidEntryPoint
class LocalNotificationListenerService : NotificationListenerService() {

    @Inject lateinit var runtimeCoordinator: ContextRuntimeCoordinator

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg !in TriggerCondition.MessagingKeyword.DEFAULT_MESSAGING_PACKAGES) return

        val extras = sbn.notification?.extras ?: return
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString()?.trim().orEmpty()

        if (sender.isEmpty() && body.isEmpty()) return

        val event = IncomingMessageEvent(
            packageName = pkg,
            senderName = sender,
            messageBody = body,
            timestampEpochMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
        scope.launch {
            runtimeCoordinator.onLocalMessageReceived(event)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
