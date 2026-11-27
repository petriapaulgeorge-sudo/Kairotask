package com.kairotask.app.core.sync

import com.kairotask.app.core.billing.BillingManager
import com.kairotask.app.core.database.DatabaseSessionManager
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.security.SecureMetaStore
import com.kairotask.app.core.security.VaultEncryptionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure client-side Zero-Knowledge AES-256-GCM encryption & conflict evaluator for Google Drive Sync.
 *
 * Key derivation: PBKDF2WithHmacSHA256, 150,000 iterations, 16-byte random salt, 256-bit key.
 * Envelope format (`kairotask_sync_vault.enc`):
 *   [4 bytes: "KTSV"] [1 byte: version = 1] [16 bytes: salt] [12 bytes: GCM IV] [ciphertext + 16-byte GCM tag]
 */
object DriveSyncCrypto {

    private val MAGIC = byteArrayOf('K'.code.toByte(), 'T'.code.toByte(), 'S'.code.toByte(), 'V'.code.toByte())
    private const val VERSION: Byte = 0x01
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    const val PBKDF2_ITERATIONS = 150_000
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encryptBundle(bundle: DriveEncryptedVaultBundle, syncPassphrase: String): ByteArray {
        require(syncPassphrase.length >= 8) { "Sync encryption passphrase must be at least 8 characters." }
        val plaintext = json.encodeToString(bundle).toByteArray(Charsets.UTF_8)
        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }
        val key = deriveSyncKey(syncPassphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        val ciphertext = cipher.doFinal(plaintext)

        return ByteArrayOutputStream().apply {
            write(MAGIC)
            write(VERSION.toInt())
            write(salt)
            write(iv)
            write(ciphertext)
        }.toByteArray()
    }

    fun decryptBundle(encryptedBlob: ByteArray, syncPassphrase: String): DriveEncryptedVaultBundle {
        val headerLen = MAGIC.size + 1 + SALT_BYTES + IV_BYTES
        require(encryptedBlob.size > headerLen + 16) { "Truncated or invalid Drive sync vault blob." }
        for (i in MAGIC.indices) {
            require(encryptedBlob[i] == MAGIC[i]) { "Invalid Kairotask Drive sync header signature." }
        }
        require(encryptedBlob[MAGIC.size] == VERSION) { "Unsupported Drive sync blob version." }

        var cursor = MAGIC.size + 1
        val salt = encryptedBlob.copyOfRange(cursor, cursor + SALT_BYTES)
        cursor += SALT_BYTES
        val iv = encryptedBlob.copyOfRange(cursor, cursor + IV_BYTES)
        cursor += IV_BYTES
        val ciphertext = encryptedBlob.copyOfRange(cursor, encryptedBlob.size)

        val key = deriveSyncKey(syncPassphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        }
        val plaintext = cipher.doFinal(ciphertext)
        return json.decodeFromString(String(plaintext, Charsets.UTF_8))
    }

    /**
     * Evaluates remote vs. local manifest timestamps before overwriting Drive.
     * Prompts the user whenever a newer snapshot from another device is detected.
     */
    fun evaluateConflict(
        remoteManifest: DriveSyncManifest?,
        localDeviceId: String,
        localUpdatedAtMillis: Long,
        lastSyncedAtMillis: Long?
    ): SyncConflictDecision {
        if (remoteManifest == null) return SyncConflictDecision.UPLOAD_LOCAL

        val remoteIsFromAnotherDevice = remoteManifest.deviceId != localDeviceId
        val remoteNewerThanLocal = remoteManifest.updatedAtMillis > localUpdatedAtMillis
        val remoteNewerThanLastSync = lastSyncedAtMillis == null || remoteManifest.updatedAtMillis > lastSyncedAtMillis

        return when {
            remoteIsFromAnotherDevice && remoteNewerThanLocal -> SyncConflictDecision.PROMPT_REMOTE_NEWER
            remoteIsFromAnotherDevice && remoteNewerThanLastSync && localUpdatedAtMillis <= (lastSyncedAtMillis ?: 0L) ->
                SyncConflictDecision.PROMPT_REMOTE_NEWER
            remoteManifest.updatedAtMillis == localUpdatedAtMillis && !remoteIsFromAnotherDevice ->
                SyncConflictDecision.UP_TO_DATE
            else -> SyncConflictDecision.UPLOAD_LOCAL
        }
    }

    private fun deriveSyncKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            val encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}

/**
 * Coordinates opt-in Zero-Knowledge Google Drive Sync (`drive.appdata` hidden folder).
 * Gated strictly under Kairotask Pro (`billingManager.entitlementState.value.isPro`).
 */
@Singleton
class DriveEncryptedSyncManager @Inject constructor(
    private val repository: KairotaskRepository,
    private val databaseSessionManager: DatabaseSessionManager,
    private val vaultEncryptionManager: VaultEncryptionManager,
    private val secureMetaStore: SecureMetaStore,
    private val billingManager: BillingManager,
    private val driveClient: DriveAppDataClient,
    private val driveAuthManager: DriveAuthManager
) {
    private val _syncState = MutableStateFlow(loadInitialUiState())
    val syncState: StateFlow<DriveSyncUiState> = _syncState.asStateFlow()

    private fun loadInitialUiState(): DriveSyncUiState = DriveSyncUiState(
        hasSyncPassphrase = !getSavedSyncPassphrase().isNullOrBlank(),
        isAuthorized = !getCachedAccessToken().isNullOrBlank(),
        connectedEmail = secureMetaStore.prefs.getString(KEY_CONNECTED_EMAIL, null)
    )

    fun getOrCreateDeviceId(): String {
        val existing = secureMetaStore.prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "kt_dev_${UUID.randomUUID().toString().take(12)}"
        secureMetaStore.prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun setSyncPassphrase(passphrase: String): Result<Unit> = runCatching {
        require(passphrase.length >= 8) { "Sync passphrase must be at least 8 characters." }
        secureMetaStore.prefs.edit().putString(KEY_SYNC_PASSPHRASE, passphrase).apply()
        _syncState.value = _syncState.value.copy(
            hasSyncPassphrase = true,
            statusMessage = "Zero-knowledge sync passphrase saved locally in Keystore prefs"
        )
    }

    fun clearSyncPassphrase() {
        secureMetaStore.prefs.edit().remove(KEY_SYNC_PASSPHRASE).apply()
        _syncState.value = _syncState.value.copy(hasSyncPassphrase = false)
    }

    fun getSavedSyncPassphrase(): String? = secureMetaStore.prefs.getString(KEY_SYNC_PASSPHRASE, null)

    fun saveAuthorization(accessToken: String, email: String?) {
        secureMetaStore.prefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .apply {
                if (email != null) putString(KEY_CONNECTED_EMAIL, email)
            }
            .apply()
        _syncState.value = _syncState.value.copy(
            isAuthorized = true,
            connectedEmail = email ?: _syncState.value.connectedEmail,
            statusMessage = "Connected Google Drive hidden appDataFolder"
        )
    }

    fun disconnectAccount() {
        secureMetaStore.prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_CONNECTED_EMAIL)
            .apply()
        _syncState.value = _syncState.value.copy(
            isAuthorized = false,
            connectedEmail = null,
            pendingConflict = null,
            statusMessage = "Disconnected Google Drive Sync"
        )
    }

    private fun getCachedAccessToken(): String? = secureMetaStore.prefs.getString(KEY_ACCESS_TOKEN, null)

    /**
     * Executes end-to-end client-side encrypted sync against hidden `drive.appdata`.
     */
    suspend fun syncNow(
        forceOverwriteRemote: Boolean = false,
        overrideAccessToken: String? = null
    ): DriveSyncResult = withContext(Dispatchers.IO) {
        if (!billingManager.entitlementState.value.isPro) {
            return@withContext DriveSyncResult.ProRequired
        }

        val passphrase = getSavedSyncPassphrase()
            ?: return@withContext DriveSyncResult.Error("Set a Sync Encryption Passphrase first.")

        val accessToken = overrideAccessToken ?: resolveFreshAccessToken()
            ?: return@withContext DriveSyncResult.Error("Connect your Google account (drive.appdata) first.")

        _syncState.value = _syncState.value.copy(isSyncing = true, statusMessage = "Checking remote manifest...")
        return@withContext try {
            val deviceId = getOrCreateDeviceId()
            val settings = repository.getSettings()
            val localUpdatedAt = repository.lastLocalMutationEpochMs.takeIf { it > 0L }
                ?: System.currentTimeMillis()

            val remoteManifest = driveClient.fetchRemoteManifest(accessToken)
            if (!forceOverwriteRemote) {
                val decision = DriveSyncCrypto.evaluateConflict(
                    remoteManifest = remoteManifest,
                    localDeviceId = deviceId,
                    localUpdatedAtMillis = localUpdatedAt,
                    lastSyncedAtMillis = settings.driveSyncLastSyncedAtMs
                )
                if (decision == SyncConflictDecision.PROMPT_REMOTE_NEWER && remoteManifest != null) {
                    val conflict = DriveSyncResult.ConflictRemoteNewer(remoteManifest, localUpdatedAt)
                    _syncState.value = _syncState.value.copy(
                        isSyncing = false,
                        pendingConflict = conflict,
                        statusMessage = "Newer encrypted snapshot detected from another device."
                    )
                    return@withContext conflict
                }
                if (decision == SyncConflictDecision.UP_TO_DATE && remoteManifest != null) {
                    _syncState.value = _syncState.value.copy(
                        isSyncing = false,
                        statusMessage = "Encrypted Drive vault is already up to date."
                    )
                    return@withContext DriveSyncResult.UpToDate(remoteManifest)
                }
            }

            // Package SQLCipher DB snapshot + encrypted filesDir/vault + VaultBackupPayload + manifest
            databaseSessionManager.checkpointPrimaryDatabase()
            val dbFile = databaseSessionManager.getPrimaryDatabaseFile()
            val dbSnapshotB64 = if (dbFile.exists()) {
                Base64.getEncoder().encodeToString(dbFile.readBytes())
            } else {
                null
            }
            val vaultFilesMap = vaultEncryptionManager.readEncryptedVaultFiles()
                .mapValues { (_, bytes) -> Base64.getEncoder().encodeToString(bytes) }

            val now = System.currentTimeMillis()
            val manifest = DriveSyncManifest(
                deviceId = deviceId,
                schemaVersion = 3,
                updatedAtMillis = now,
                vaultFileCount = vaultFilesMap.size
            )
            val bundle = DriveEncryptedVaultBundle(
                manifest = manifest,
                payload = repository.exportBackupPayload(),
                sqlCipherDbSnapshotBase64 = dbSnapshotB64,
                encryptedVaultFilesBase64 = vaultFilesMap
            )

            val encryptedBytes = DriveSyncCrypto.encryptBundle(bundle, passphrase)
            driveClient.uploadEncryptedVaultAndManifest(accessToken, manifest, encryptedBytes)

            repository.updateSettings {
                it.copy(
                    driveSyncLastSyncedAtMs = now,
                    driveSyncConnectedEmail = _syncState.value.connectedEmail
                )
            }
            _syncState.value = _syncState.value.copy(
                isSyncing = false,
                lastSyncedAtMillis = now,
                pendingConflict = null,
                statusMessage = "Uploaded encrypted vault (${encryptedBytes.size / 1024} KB AES-256-GCM)"
            )
            DriveSyncResult.Uploaded(manifest, encryptedBytes.size)
        } catch (t: Throwable) {
            val msg = t.message ?: "Google Drive sync failed."
            _syncState.value = _syncState.value.copy(isSyncing = false, statusMessage = msg)
            DriveSyncResult.Error(msg)
        }
    }

    suspend fun restoreFromRemote(overrideAccessToken: String? = null): DriveSyncResult =
        withContext(Dispatchers.IO) {
            if (!billingManager.entitlementState.value.isPro) {
                return@withContext DriveSyncResult.ProRequired
            }
            val passphrase = getSavedSyncPassphrase()
                ?: return@withContext DriveSyncResult.Error("Enter your Sync Encryption Passphrase first.")
            val accessToken = overrideAccessToken ?: resolveFreshAccessToken()
                ?: return@withContext DriveSyncResult.Error("Connect your Google account first.")

            _syncState.value = _syncState.value.copy(isSyncing = true, statusMessage = "Downloading encrypted vault...")
            return@withContext try {
                val blob = driveClient.downloadEncryptedVault(accessToken)
                    ?: return@withContext DriveSyncResult.Error("No remote encrypted vault found in drive.appdata.")
                val bundle = DriveSyncCrypto.decryptBundle(blob, passphrase)

                val decodedVaultFiles = bundle.encryptedVaultFilesBase64.mapValues { (_, b64) ->
                    Base64.getDecoder().decode(b64)
                }
                vaultEncryptionManager.writeEncryptedVaultFiles(decodedVaultFiles)
                repository.importBackupPayload(bundle.payload)
                repository.updateSettings {
                    it.copy(driveSyncLastSyncedAtMs = bundle.manifest.updatedAtMillis)
                }

                _syncState.value = _syncState.value.copy(
                    isSyncing = false,
                    lastSyncedAtMillis = bundle.manifest.updatedAtMillis,
                    pendingConflict = null,
                    statusMessage = "Restored ${bundle.payload.tasks.size} tasks from encrypted Drive vault"
                )
                DriveSyncResult.Restored(bundle.manifest, bundle.payload.tasks.size)
            } catch (t: Throwable) {
                val msg = "Restore failed (verify sync passphrase): ${t.message}"
                _syncState.value = _syncState.value.copy(isSyncing = false, statusMessage = msg)
                DriveSyncResult.Error(msg)
            }
        }

    fun dismissConflict() {
        _syncState.value = _syncState.value.copy(pendingConflict = null)
    }

    private suspend fun resolveFreshAccessToken(): String? {
        return when (val auth = driveAuthManager.requestDriveAppDataAuthorization()) {
            is DriveAuthOutcome.Authorized -> {
                saveAuthorization(auth.accessToken, auth.accountEmail)
                auth.accessToken
            }
            else -> getCachedAccessToken()
        }
    }

    companion object {
        private const val KEY_DEVICE_ID = "drive_sync_device_id_v1"
        private const val KEY_SYNC_PASSPHRASE = "drive_sync_passphrase_v1"
        private const val KEY_ACCESS_TOKEN = "drive_sync_access_token_v1"
        private const val KEY_CONNECTED_EMAIL = "drive_sync_connected_email_v1"
    }
}
