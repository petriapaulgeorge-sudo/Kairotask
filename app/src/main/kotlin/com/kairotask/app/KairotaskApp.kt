package com.kairotask.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.kairotask.app.core.billing.BillingManager
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.database.TaskFocusTimerManager
import com.kairotask.app.core.security.AppLockLifecycleObserver
import com.kairotask.app.notification.KairotaskNotificationManager
import com.kairotask.app.wear.WearDataLayerBridge
import com.kairotask.app.widget.WidgetRefreshHelper
import com.kairotask.app.worker.ContextSyncWorker
import com.kairotask.app.worker.DriveSyncWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class KairotaskApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var appLockLifecycleObserver: AppLockLifecycleObserver
    @Inject lateinit var billingManager: BillingManager
    @Inject lateinit var notificationManager: KairotaskNotificationManager
    @Inject lateinit var repository: KairotaskRepository
    @Inject lateinit var focusTimerManager: TaskFocusTimerManager
    @Inject lateinit var wearDataLayerBridge: WearDataLayerBridge
    @Inject lateinit var languageManager: com.kairotask.app.core.security.LanguageManager

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Initialize SQLCipher native library once on process startup
        runCatching { System.loadLibrary("sqlcipher") }

        // Restore persisted per-app locale and sync widgets & Wear OS whenever language changes
        languageManager.applyPersistedLocaleOnStartup()
        languageManager.setOnLanguageChangedListener {
            appScope.launch {
                WidgetRefreshHelper.refreshAll(this@KairotaskApp)
                wearDataLayerBridge.syncHereNowToWatch()
            }
        }

        // Attach configurable auto-lock observer to ProcessLifecycleOwner
        ProcessLifecycleOwner.get().lifecycle.addObserver(appLockLifecycleObserver)

        // Create notification channels for context triggers and background monitor
        notificationManager.ensureChannelsCreated()

        // Bind ongoing Focus Timer notification updates
        focusTimerManager.setNotificationListener { session ->
            if (session == null) {
                notificationManager.cancelFocusTimerNotification()
            } else {
                notificationManager.showFocusTimerNotification(
                    taskTitle = session.taskTitle,
                    emoji = session.taskEmoji,
                    elapsedFormatted = session.elapsedFormatted,
                    remainingFormatted = session.remainingFormatted,
                    isPaused = session.isPaused
                )
            }
        }

        // Connect Google Play Billing v7 (offline cache remains active if offline)
        billingManager.startConnection()

        // Schedule resilient periodic background context evaluation via WorkManager
        scheduleContextSyncWorker()

        // Observe all local SQLCipher mutations to keep Glance widgets & Wear OS watch fresh
        // and enqueue debounced Zero-Knowledge Google Drive Sync when opted in under Pro.
        observeLocalMutations()
    }

    private fun observeLocalMutations() {
        appScope.launch {
            repository.localMutationsFlow.collect {
                WidgetRefreshHelper.refreshAll(this@KairotaskApp)
                wearDataLayerBridge.syncHereNowToWatch()

                if (billingManager.entitlementState.value.isPro) {
                    val settings = runCatching { repository.getSettings() }.getOrNull()
                    if (settings?.driveSyncEnabled == true) {
                        DriveSyncWorker.enqueueDebounced(
                            context = this@KairotaskApp,
                            allowMobileData = settings.driveSyncAllowMobileData
                        )
                    }
                }
            }
        }
    }

    private fun scheduleContextSyncWorker() {
        val workRequest = PeriodicWorkRequestBuilder<ContextSyncWorker>(15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            ContextSyncWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }
}
