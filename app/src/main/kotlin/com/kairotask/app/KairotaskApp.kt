package com.kairotask.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.kairotask.app.core.billing.BillingManager
import com.kairotask.app.core.security.AppLockLifecycleObserver
import com.kairotask.app.notification.KairotaskNotificationManager
import com.kairotask.app.worker.ContextSyncWorker
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class KairotaskApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var appLockLifecycleObserver: AppLockLifecycleObserver
    @Inject lateinit var billingManager: BillingManager
    @Inject lateinit var notificationManager: KairotaskNotificationManager

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Initialize SQLCipher native library once on process startup
        runCatching { System.loadLibrary("sqlcipher") }

        // Attach configurable auto-lock observer to ProcessLifecycleOwner
        ProcessLifecycleOwner.get().lifecycle.addObserver(appLockLifecycleObserver)

        // Create notification channels for context triggers and background monitor
        notificationManager.ensureChannelsCreated()

        // Connect Google Play Billing v7 (offline cache remains active if offline)
        billingManager.startConnection()

        // Schedule resilient periodic background context evaluation via WorkManager
        scheduleContextSyncWorker()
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
