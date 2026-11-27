package com.kairotask.app.feature.system

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kairotask.app.core.billing.BillingManager
import com.kairotask.app.core.billing.BillingState
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.*
import com.kairotask.app.core.model.*
import com.kairotask.app.core.security.*
import com.kairotask.app.core.sync.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

data class SystemHealthCheck(
    val id: String,
    val title: String,
    val detail: String,
    val isGranted: Boolean
)

data class DryRunSimulationInput(
    val placeId: String? = null,
    val speedKmh: Float = 0f,
    val activity: DetectedActivityType = DetectedActivityType.STILL,
    val wifiBssidMatched: Boolean = false,
    val dwellSeconds: Int = 180,
    val carConnected: Boolean = false,
    val testMessageBody: String = ""
)

data class SystemUiState(
    val billingState: BillingState = BillingState(),
    val securityState: SecurityUiState = SecurityUiState(),
    val driveSyncState: DriveSyncUiState = DriveSyncUiState(),
    val currentLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val biometricAvailable: Boolean = false,
    val settings: GlobalAutomationSettings = GlobalAutomationSettings(),
    val tasks: List<Task> = emptyList(),
    val places: List<SmartPlace> = emptyList(),
    val auditLogs: List<TriggerAuditEntry> = emptyList(),
    val healthChecks: List<SystemHealthCheck> = emptyList(),
    val dryRunResults: List<TriggerEvaluationResult> = emptyList(),
    val vaultFilesCount: Int = 0,
    val vaultTotalKb: Long = 0L,
    val statusMessage: String? = null
)

@HiltViewModel
class SystemViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: KairotaskRepository,
    val billingManager: BillingManager,
    val pinSecurityManager: PinSecurityManager,
    val biometricAuthManager: BiometricAuthManager,
    val appLockLifecycleObserver: AppLockLifecycleObserver,
    val driveSyncManager: DriveEncryptedSyncManager,
    val driveAuthManager: DriveAuthManager,
    val languageManager: LanguageManager,
    private val vaultEncryptionManager: VaultEncryptionManager
) : ViewModel() {

    private val engine = TriggerEvaluationEngine()
    private val healthChecks = MutableStateFlow(computeSystemHealth())
    private val dryRunResults = MutableStateFlow<List<TriggerEvaluationResult>>(emptyList())
    private val statusMessage = MutableStateFlow<String?>(null)

    private val repoBundle = combine(
        repository.tasksFlow,
        repository.placesFlow,
        repository.auditLogsFlow,
        repository.settingsFlow
    ) { tasks, places, logs, settings ->
        RepoBundle(tasks, places, logs, settings)
    }

    val uiState: StateFlow<SystemUiState> = combine(
        billingManager.state,
        pinSecurityManager.state,
        repoBundle,
        healthChecks,
        combine(dryRunResults, driveSyncManager.syncState, languageManager.currentLanguage) { sim, sync, lang ->
            Triple(sim, sync, lang)
        }
    ) { billing, security, bundle, checks, (sim, driveSync, currentLang) ->
        SystemUiState(
            billingState = billing,
            securityState = security,
            driveSyncState = driveSync.copy(
                isEnabled = bundle.settings.driveSyncEnabled,
                allowMobileData = bundle.settings.driveSyncAllowMobileData,
                connectedEmail = driveSync.connectedEmail ?: bundle.settings.driveSyncConnectedEmail,
                lastSyncedAtMillis = driveSync.lastSyncedAtMillis ?: bundle.settings.driveSyncLastSyncedAtMs
            ),
            currentLanguage = currentLang,
            biometricAvailable = biometricAuthManager.isStrongBiometricAvailable(),
            settings = bundle.settings,
            tasks = bundle.tasks,
            places = bundle.places,
            auditLogs = bundle.logs,
            healthChecks = checks,
            dryRunResults = sim,
            vaultFilesCount = vaultEncryptionManager.countVaultFiles(),
            vaultTotalKb = vaultEncryptionManager.totalVaultSizeBytes() / 1024L,
            statusMessage = statusMessage.value
        )
    }.combine(statusMessage) { ui, msg ->
        ui.copy(statusMessage = msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SystemUiState())

    fun selectLanguage(tag: String) {
        val chosen = languageManager.selectLanguage(tag)
        statusMessage.value = "${chosen.nativeName} (${chosen.englishName})"
    }

    fun refreshHealthChecks() {
        healthChecks.value = computeSystemHealth()
    }

    private fun computeSystemHealth(): List<SystemHealthCheck> {
        fun hasPerm(p: String) =
            ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

        val fineLoc = hasPerm(Manifest.permission.ACCESS_FINE_LOCATION)
        val bgLoc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hasPerm(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            fineLoc
        }
        val activityRec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hasPerm(Manifest.permission.ACTIVITY_RECOGNITION)
        } else {
            true
        }
        val btConnect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPerm(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            true
        }
        val phoneState = hasPerm(Manifest.permission.READ_PHONE_STATE)
        val notifListeners = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
        val hasNotifListener = notifListeners.contains(context.packageName)
        val hasOverlay = Settings.canDrawOverlays(context)
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryExempt = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true

        return listOf(
            SystemHealthCheck("bg_loc", "Background GPS & Geofencing", if (bgLoc) "Active all the time" else "Grant 'Allow all the time' for background arrivals", bgLoc),
            SystemHealthCheck("activity", "Activity Recognition", if (activityRec) "Drive-by protection ready" else "Needed to suppress arrivals while driving > 15 km/h", activityRec),
            SystemHealthCheck("bt", "Car Bluetooth Monitor", if (btConnect) "Head-unit tracking active" else "Needed for Enter/Exit Car & Auto-Parking Pin", btConnect),
            SystemHealthCheck("phone", "Phone Call State", if (phoneState) "In-call triggers active" else "Optional: enables call reminders & talking points", phoneState),
            SystemHealthCheck("notif_listener", "Local Messaging Listener", if (hasNotifListener) "100% on-device matching active" else "Optional: SMS/WhatsApp/Telegram/Signal keywords", hasNotifListener),
            SystemHealthCheck("overlay", "In-Call Floating Overlay", if (hasOverlay) "Draggable call card enabled" else "Optional: display talking points during calls", hasOverlay),
            SystemHealthCheck("battery", "OEM Battery Optimization", if (batteryExempt) "Unrestricted background engine" else "Exempt Kairotask to prevent OEM sleep kills", batteryExempt)
        )
    }

    fun runDryRunSimulation(input: DryRunSimulationInput) {
        viewModelScope.launch {
            val state = uiState.value
            val now = System.currentTimeMillis()
            val ldt = LocalDateTime.now()
            val selectedPlace = state.places.firstOrNull { it.id == input.placeId } ?: state.places.firstOrNull()

            val presenceMap = state.places.associate { place ->
                val isTarget = place.id == selectedPlace?.id
                place.id to PlacePresenceState(
                    placeId = place.id,
                    isInside = isTarget,
                    enteredAtEpochMs = if (isTarget) now - input.dwellSeconds * 1000L else place.lastEnteredAtEpochMs,
                    exitedAtEpochMs = place.lastExitedAtEpochMs,
                    previousExitBeforeArrivalEpochMs = if (isTarget) now - 48 * 3_600_000L else null,
                    confirmedByWifiBssid = isTarget && input.wifiBssidMatched,
                    visitCount = if (isTarget) place.visitCount.coerceAtLeast(3) else place.visitCount
                )
            }

            val incomingMsg = input.testMessageBody.trim().takeIf { it.isNotEmpty() }?.let { body ->
                IncomingMessageEvent(
                    packageName = "com.whatsapp",
                    senderName = "Simulated Contact",
                    messageBody = body,
                    timestampEpochMs = now
                )
            }

            val snapshot = ContextSnapshot(
                nowEpochMs = now,
                minuteOfDay = ldt.hour * 60 + ldt.minute,
                dayOfWeekIso = ldt.dayOfWeek.value,
                dayOfYear = ldt.dayOfYear,
                timezoneOffsetHours = ZoneId.systemDefault().rules.getOffset(java.time.Instant.now()).totalSeconds / 3600.0,
                currentLocation = selectedPlace?.let {
                    LocationFix(
                        latitude = it.latitude,
                        longitude = it.longitude,
                        speedKmh = input.speedKmh,
                        bearingDegrees = 45f,
                        timestampEpochMs = now
                    )
                },
                detectedActivity = input.activity,
                connectedWifiBssid = if (input.wifiBssidMatched) selectedPlace?.wifiBssid else null,
                connectedWifiSsid = if (input.wifiBssidMatched) selectedPlace?.wifiSsid else null,
                places = state.places.associateBy { it.id },
                placePresence = presenceMap,
                justArrivedPlaceIds = selectedPlace?.id?.let { setOf(it) } ?: emptySet(),
                carState = CarSessionState(connectedProfileId = if (input.carConnected) "car_primary_civic" else null),
                carJustConnectedProfileId = if (input.carConnected) "car_primary_civic" else null,
                incomingMessage = incomingMsg,
                globalSettings = state.settings
            )

            val results = engine.evaluateBatch(state.tasks, snapshot, isDryRun = true)
            dryRunResults.value = results
            results.take(5).forEach { repository.recordAuditEntry(it.auditEntry) }
            val firedCount = results.count { it.shouldFire }
            statusMessage.value = "Dry Run complete: $firedCount fired, ${results.size - firedCount} suppressed"
        }
    }

    fun clearAuditLogs() {
        viewModelScope.launch {
            repository.clearAuditLogs()
            statusMessage.value = "Trigger audit log cleared"
        }
    }

    fun toggleQuietHours(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(quietHours = it.quietHours.copy(enabled = enabled)) }
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(themeMode = mode) }
            statusMessage.value = "Theme set to ${mode.displayName}"
        }
    }

    fun setAmoledPitchBlack(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(amoledPitchBlack = enabled) }
            statusMessage.value = if (enabled) "AMOLED Pitch Black enabled" else "Vault Obsidian dark surface restored"
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(dynamicColorEnabled = enabled) }
            statusMessage.value = if (enabled) "Material You Dynamic Color enabled" else "Kairotask Sapphire/Amber palette restored"
        }
    }

    fun setMaskPrivateTasksOnWidgets(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(maskPrivateTasksOnWidgets = enabled) }
            statusMessage.value = if (enabled) "Private tasks masked on home widgets" else "Widget privacy masking disabled"
        }
    }

    fun setDriveSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(driveSyncEnabled = enabled) }
            statusMessage.value = if (enabled) "Zero-Knowledge Google Drive Sync enabled" else "Google Drive Sync paused"
        }
    }

    fun setDriveSyncAllowMobileData(allow: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(driveSyncAllowMobileData = allow) }
            statusMessage.value = if (allow) "Drive sync allowed over Wi-Fi & mobile data" else "Drive sync restricted to Wi-Fi only"
        }
    }

    fun setDriveSyncPassphrase(passphrase: String) {
        val res = driveSyncManager.setSyncPassphrase(passphrase)
        statusMessage.value = res.fold(
            onSuccess = { "Sync encryption passphrase configured (PBKDF2 150k + AES-256-GCM)" },
            onFailure = { it.message ?: "Invalid passphrase" }
        )
    }

    fun triggerDriveSyncNow(forceOverwriteRemote: Boolean = false) {
        viewModelScope.launch {
            when (val res = driveSyncManager.syncNow(forceOverwriteRemote = forceOverwriteRemote)) {
                is DriveSyncResult.Uploaded -> statusMessage.value = "Encrypted vault synced to Google Drive (${res.encryptedSizeBytes / 1024} KB)"
                is DriveSyncResult.UpToDate -> statusMessage.value = "Google Drive vault already up to date"
                is DriveSyncResult.ConflictRemoteNewer -> statusMessage.value = "Newer remote snapshot found — choose how to resolve"
                is DriveSyncResult.ProRequired -> statusMessage.value = "Zero-Knowledge Google Drive Sync requires Kairotask Pro"
                is DriveSyncResult.Error -> statusMessage.value = res.message
                is DriveSyncResult.Restored -> statusMessage.value = "Restored ${res.restoredTaskCount} tasks"
            }
        }
    }

    fun restoreFromDriveRemote() {
        viewModelScope.launch {
            when (val res = driveSyncManager.restoreFromRemote()) {
                is DriveSyncResult.Restored -> statusMessage.value = "Restored ${res.restoredTaskCount} tasks & vault files from Google Drive"
                is DriveSyncResult.ProRequired -> statusMessage.value = "Kairotask Pro required"
                is DriveSyncResult.Error -> statusMessage.value = res.message
                else -> Unit
            }
        }
    }

    fun disconnectDriveSync() {
        viewModelScope.launch {
            driveSyncManager.disconnectAccount()
            repository.updateSettings { it.copy(driveSyncEnabled = false, driveSyncConnectedEmail = null) }
            statusMessage.value = "Disconnected Google Drive Sync"
        }
    }

    fun exportEncryptedBackupToUri(uri: Uri, password: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val payload = repository.exportBackupPayload()
                    val encrypted = BackupCrypto.encryptBackup(payload, password)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(encrypted)
                    } ?: error("Unable to open destination file")
                }
            }
            statusMessage.value = result.fold(
                onSuccess = { "Encrypted .kairotask vault backup exported successfully" },
                onFailure = { "Export failed: ${it.message}" }
            )
        }
    }

    fun importEncryptedBackupFromUri(uri: Uri, password: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Unable to read backup file")
                    val payload = BackupCrypto.decryptBackup(bytes, password)
                    repository.importBackupPayload(payload)
                    payload.tasks.size
                }
            }
            statusMessage.value = result.fold(
                onSuccess = { "Restored $it tasks from encrypted .kairotask archive" },
                onFailure = { "Import failed (check password): ${it.message}" }
            )
        }
    }

    fun buildEncryptedShareQr(task: Task, passphrase: String): Result<String> = runCatching {
        val placeId = task.triggerRule?.allConditions()
            ?.filterIsInstance<TriggerCondition.LocationArrive>()
            ?.firstOrNull()?.placeId
        val place = uiState.value.places.firstOrNull { it.id == placeId }
        val snippet = SharedTaskSnippet(
            title = task.title,
            notes = task.notes,
            priority = task.priority,
            checklistItems = task.checklist.map { it.text },
            placeName = place?.name,
            placeLatitude = place?.latitude,
            placeLongitude = place?.longitude,
            placeRadiusMeters = place?.entryRadiusMeters ?: 100f
        )
        BackupCrypto.encryptSnippetForQr(snippet, passphrase)
    }

    fun importEncryptedShareSnippet(qrPayload: String, passphrase: String) {
        viewModelScope.launch {
            val res = runCatching { BackupCrypto.decryptSnippetFromQr(qrPayload.trim(), passphrase) }
            res.fold(
                onSuccess = { snippet ->
                    var linkedPlaceId: String? = null
                    val sPlaceName = snippet.placeName
                    val sLat = snippet.placeLatitude
                    val sLon = snippet.placeLongitude
                    if (sPlaceName != null && sLat != null && sLon != null) {
                        val place = SmartPlace(
                            name = sPlaceName,
                            latitude = sLat,
                            longitude = sLon,
                            entryRadiusMeters = snippet.placeRadiusMeters
                        )
                        repository.upsertPlace(place)
                        linkedPlaceId = place.id
                    }
                    val task = Task(
                        title = snippet.title,
                        notes = snippet.notes,
                        priority = snippet.priority,
                        checklist = snippet.checklistItems.mapIndexed { i, t -> ChecklistItem(text = t, sortOrder = i) },
                        triggerRule = linkedPlaceId?.let { pid ->
                            TriggerRule(
                                RuleNode.Leaf(
                                    TriggerCondition.LocationArrive(
                                        placeId = pid,
                                        placeNameHint = snippet.placeName ?: ""
                                    )
                                )
                            )
                        }
                    )
                    repository.upsertTask(task)
                    statusMessage.value = "Imported P2P encrypted task '${snippet.title}'"
                },
                onFailure = {
                    statusMessage.value = "Could not decrypt snippet: ${it.message}"
                }
            )
        }
    }

    fun reloadDemoData() {
        viewModelScope.launch {
            repository.loadDemoSeedData()
            statusMessage.value = "Demo seed data loaded"
        }
    }

    fun clearAllDemoData() {
        viewModelScope.launch {
            repository.clearAllUserData()
            statusMessage.value = "Vault data cleared"
        }
    }

    fun setStatus(message: String) {
        statusMessage.value = message
    }

    fun clearStatus() {
        statusMessage.value = null
    }

    private data class RepoBundle(
        val tasks: List<Task>,
        val places: List<SmartPlace>,
        val logs: List<TriggerAuditEntry>,
        val settings: GlobalAutomationSettings
    )
}
