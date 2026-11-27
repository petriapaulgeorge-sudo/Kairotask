package com.kairotask.app.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.kairotask.app.core.billing.BillingManager
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.sync.DriveEncryptedSyncManager
import com.kairotask.app.core.sync.DriveSyncResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager worker performing opt-in client-side encrypted Google Drive Sync
 * (`drive.appdata` hidden folder) strictly when Kairotask Pro is unlocked.
 * Defaults to Wi-Fi only (`NetworkType.UNMETERED`), with optional mobile data override.
 */
@HiltWorker
class DriveSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: KairotaskRepository,
    private val billingManager: BillingManager,
    private val syncManager: DriveEncryptedSyncManager
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!billingManager.entitlementState.value.isPro) return Result.success()
        val settings = repository.getSettings()
        if (!settings.driveSyncEnabled) return Result.success()

        return when (syncManager.syncNow(forceOverwriteRemote = false)) {
            is DriveSyncResult.Uploaded,
            is DriveSyncResult.UpToDate,
            is DriveSyncResult.Restored,
            is DriveSyncResult.ConflictRemoteNewer,
            is DriveSyncResult.ProRequired -> Result.success()
            is DriveSyncResult.Error -> Result.retry()
        }
    }

    companion object {
        const val DEBOUNCED_WORK_NAME = "kairotask_drive_sync_debounced"

        fun enqueueDebounced(context: Context, allowMobileData: Boolean) {
            val networkType = if (allowMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(networkType)
                .build()

            val request = OneTimeWorkRequestBuilder<DriveSyncWorker>()
                .setConstraints(constraints)
                .setInitialDelay(15, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                DEBOUNCED_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
