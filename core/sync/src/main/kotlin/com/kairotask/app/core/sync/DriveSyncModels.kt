package com.kairotask.app.core.sync

import com.kairotask.app.core.security.VaultBackupPayload
import kotlinx.serialization.Serializable

@Serializable
data class DriveSyncManifest(
    val deviceId: String,
    val schemaVersion: Int = 3,
    val updatedAtMillis: Long,
    val vaultFileCount: Int = 0
)

/**
 * Full zero-knowledge sync bundle encrypted client-side with AES-256-GCM
 * before upload to Google Drive hidden `appDataFolder` (`kairotask_sync_vault.enc`).
 */
@Serializable
data class DriveEncryptedVaultBundle(
    val manifest: DriveSyncManifest,
    val payload: VaultBackupPayload,
    val sqlCipherDbSnapshotBase64: String? = null,
    val encryptedVaultFilesBase64: Map<String, String> = emptyMap()
)

enum class SyncConflictDecision {
    UPLOAD_LOCAL,
    PROMPT_REMOTE_NEWER,
    UP_TO_DATE
}

sealed interface DriveSyncResult {
    data class Uploaded(val manifest: DriveSyncManifest, val encryptedSizeBytes: Int) : DriveSyncResult
    data class Restored(val manifest: DriveSyncManifest, val restoredTaskCount: Int) : DriveSyncResult
    data class UpToDate(val manifest: DriveSyncManifest) : DriveSyncResult
    data class ConflictRemoteNewer(
        val remoteManifest: DriveSyncManifest,
        val localUpdatedAtMillis: Long
    ) : DriveSyncResult
    data object ProRequired : DriveSyncResult
    data class Error(val message: String) : DriveSyncResult
}

data class DriveSyncUiState(
    val isEnabled: Boolean = false,
    val isAuthorized: Boolean = false,
    val connectedEmail: String? = null,
    val hasSyncPassphrase: Boolean = false,
    val allowMobileData: Boolean = false,
    val isSyncing: Boolean = false,
    val lastSyncedAtMillis: Long? = null,
    val pendingConflict: DriveSyncResult.ConflictRemoteNewer? = null,
    val statusMessage: String? = null
)
