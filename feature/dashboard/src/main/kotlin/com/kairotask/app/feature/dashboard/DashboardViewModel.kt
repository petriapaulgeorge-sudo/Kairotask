package com.kairotask.app.feature.dashboard

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kairotask.app.core.billing.BillingManager
import com.kairotask.app.core.billing.BillingState
import com.kairotask.app.core.database.KairotaskRepository
import com.kairotask.app.core.engine.*
import com.kairotask.app.core.model.*
import com.kairotask.app.core.security.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

data class DashboardUiState(
    val prioritizedTasks: List<PrioritizedTask> = emptyList(),
    val allTasks: List<Task> = emptyList(),
    val completedTodayCount: Int = 0,
    val todoCount: Int = 0,
    val reminderCount: Int = 0,
    val places: List<SmartPlace> = emptyList(),
    val carProfiles: List<CarBluetoothProfile> = emptyList(),
    val nfcTags: List<NfcTagAnchor> = emptyList(),
    val activeParkingPin: ParkingPin? = null,
    val selectedFilter: DashboardFilterChip = DashboardFilterChip.ALL,
    val selectedKindFilter: TaskKindFilter = TaskKindFilter.ALL,
    val displayPrefs: TabDisplayPreferences = TabDisplayPreferences(layout = DisplayLayoutMode.LIST),
    val activeFocusSession: com.kairotask.app.core.database.FocusTimerSession? = null,
    val currentPlaceLabel: String = "Evaluating context...",
    val isInCar: Boolean = false,
    val settings: GlobalAutomationSettings = GlobalAutomationSettings(),
    val billingState: BillingState = BillingState(),
    val securityState: SecurityUiState = SecurityUiState(),
    val totalVaultAttachments: Int = 0,
    val snackbarMessage: String? = null
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: KairotaskRepository,
    val focusTimerManager: com.kairotask.app.core.database.TaskFocusTimerManager,
    val billingManager: BillingManager,
    val pinSecurityManager: PinSecurityManager,
    val biometricAuthManager: BiometricAuthManager,
    val appLockLifecycleObserver: AppLockLifecycleObserver,
    val vaultEncryptionManager: VaultEncryptionManager,
    val languageManager: LanguageManager
) : ViewModel() {

    private val selectedFilter = MutableStateFlow(DashboardFilterChip.ALL)
    private val selectedKindFilter = MutableStateFlow(TaskKindFilter.ALL)
    private val snackbarMessage = MutableStateFlow<String?>(null)

    private val coreDataFlow = combine(
        repository.tasksFlow,
        repository.placesFlow,
        repository.carProfilesFlow,
        repository.nfcTagsFlow,
        repository.activeParkingPinFlow
    ) { tasks, places, cars, nfc, pin ->
        CoreSnapshot(tasks, places, cars, nfc, pin)
    }

    private val filterPairFlow = combine(selectedFilter, selectedKindFilter) { f, k -> f to k }

    private val baseUiStateFlow = combine(
        coreDataFlow,
        repository.settingsFlow,
        filterPairFlow,
        billingManager.state,
        pinSecurityManager.state
    ) { core, settings, (filter, kindFilter), billing, security ->
        val now = System.currentTimeMillis()
        val ldt = LocalDateTime.now()
        val presenceMap = core.places.associate { place ->
            place.id to PlacePresenceState(
                placeId = place.id,
                isInside = place.isCurrentlyInside,
                enteredAtEpochMs = place.lastEnteredAtEpochMs,
                exitedAtEpochMs = place.lastExitedAtEpochMs,
                confirmedByWifiBssid = place.isCurrentlyInside && !place.wifiBssid.isNullOrBlank(),
                visitCount = place.visitCount
            )
        }
        val activeCar = core.cars.firstOrNull { it.isConnected }
        val snapshot = ContextSnapshot(
            nowEpochMs = now,
            minuteOfDay = ldt.hour * 60 + ldt.minute,
            dayOfWeekIso = ldt.dayOfWeek.value,
            dayOfYear = ldt.dayOfYear,
            timezoneOffsetHours = ZoneId.systemDefault().rules.getOffset(java.time.Instant.now()).totalSeconds / 3600.0,
            places = core.places.associateBy { it.id },
            placePresence = presenceMap,
            carState = CarSessionState(connectedProfileId = activeCar?.id),
            globalSettings = settings
        )

        val baseRanked = DashboardPrioritizer.rank(core.tasks, snapshot, filter, kindFilter)
        val ranked = when (settings.tab1DisplayPrefs.sortBy) {
            TaskSortMode.SMART_CONTEXT_SCORE -> baseRanked
            TaskSortMode.PRIORITY -> baseRanked.sortedWith(
                compareByDescending<PrioritizedTask> { it.task.priority.weight }
                    .thenByDescending { it.score }
            )
            TaskSortMode.DEADLINE -> baseRanked.sortedWith(
                compareBy<PrioritizedTask> { it.task.dueAtEpochMs ?: Long.MAX_VALUE }
                    .thenByDescending { it.score }
            )
            TaskSortMode.DURATION -> baseRanked.sortedWith(
                compareBy<PrioritizedTask> { it.task.estimatedMinutes }
                    .thenByDescending { it.score }
            )
        }

        val activeTasks = core.tasks.filter { it.status == TaskStatus.ACTIVE || it.status == TaskStatus.SNOOZED }
        val activePlaces = core.places.filter { it.isCurrentlyInside }
        val currentPlaceLabel = when {
            activeCar != null -> "Driving • ${activeCar.name}"
            activePlaces.isNotEmpty() -> {
                val p = activePlaces.first()
                val anchor = if (!p.wifiSsid.isNullOrBlank()) " (${p.wifiSsid})" else ""
                "At ${p.name}$anchor"
            }
            else -> "On the move • Zero-cloud active"
        }

        val dayStart = ldt.toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val completedToday = core.tasks.count { (it.lastCompletedAtEpochMs ?: 0L) >= dayStart }
        val totalAttachments = core.tasks.sumOf { it.attachments.size }

        DashboardUiState(
            prioritizedTasks = ranked,
            allTasks = core.tasks,
            completedTodayCount = completedToday,
            todoCount = activeTasks.count { it.isTodo },
            reminderCount = activeTasks.count { it.isReminder },
            places = core.places,
            carProfiles = core.cars,
            nfcTags = core.nfc,
            activeParkingPin = core.pin,
            selectedFilter = filter,
            selectedKindFilter = kindFilter,
            displayPrefs = settings.tab1DisplayPrefs,
            currentPlaceLabel = currentPlaceLabel,
            isInCar = activeCar != null,
            settings = settings,
            billingState = billing,
            securityState = security,
            totalVaultAttachments = totalAttachments,
            snackbarMessage = snackbarMessage.value
        )
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        baseUiStateFlow,
        focusTimerManager.activeSession,
        snackbarMessage
    ) { ui, focusSession, msg ->
        ui.copy(activeFocusSession = focusSession, snackbarMessage = msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    fun selectFilter(chip: DashboardFilterChip) {
        selectedFilter.value = chip
    }

    fun selectKindFilter(kind: TaskKindFilter) {
        selectedKindFilter.value = kind
    }

    fun updateDisplayPrefs(prefs: TabDisplayPreferences) {
        viewModelScope.launch {
            repository.updateTab1DisplayPrefs(prefs)
        }
    }

    fun duplicateTask(task: Task) {
        viewModelScope.launch {
            val cloned = repository.duplicateTask(task.id)
            if (cloned != null) {
                snackbarMessage.value = "Copied '${cloned.title}'"
            }
        }
    }

    fun startFocusTimer(task: Task) {
        focusTimerManager.start(task)
        snackbarMessage.value = "Focus timer started for '${task.title}'"
    }

    fun pauseFocusTimer() = focusTimerManager.pause()

    fun resumeFocusTimer() = focusTimerManager.resume()

    fun stopFocusTimer() {
        viewModelScope.launch {
            val minutes = focusTimerManager.stopAndCommit()
            snackbarMessage.value = if (minutes > 0) {
                "Logged ${minutes}m focused time"
            } else {
                "Focus timer stopped"
            }
        }
    }

    fun moveTaskToKanbanColumn(task: Task, targetColumnKey: String, grouping: TaskGroupingMode) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val places = repository.getAllPlaces()
            val updated = when (grouping) {
                TaskGroupingMode.STATUS -> when (targetColumnKey) {
                    "INBOX" -> task.copy(
                        status = TaskStatus.ACTIVE,
                        schedulingMode = TaskSchedulingMode.INBOX,
                        scheduledStartMinute = null,
                        dueAtEpochMs = null,
                        updatedAtEpochMs = now
                    )
                    "TODAY" -> task.copy(
                        status = TaskStatus.ACTIVE,
                        schedulingMode = if (task.schedulingMode == TaskSchedulingMode.INBOX) TaskSchedulingMode.ALL_DAY else task.schedulingMode,
                        dueAtEpochMs = java.time.LocalDate.now().atTime(17, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                        updatedAtEpochMs = now
                    )
                    "COMPLETED" -> RecurrenceCalculator.completeTask(task, now)
                    else -> task
                }
                TaskGroupingMode.CONTEXT_PLACE -> when (targetColumnKey) {
                    "HOME" -> {
                        val home = places.firstOrNull { it.category == PlaceCategory.HOME }
                        task.copy(
                            triggerRule = TriggerRule(RuleNode.Leaf(TriggerCondition.LocationArrive(home?.id ?: "place_home", home?.name ?: "Home"))),
                            updatedAtEpochMs = now
                        )
                    }
                    "CAR" -> task.copy(
                        triggerRule = TriggerRule(RuleNode.Leaf(TriggerCondition.CarEnter())),
                        updatedAtEpochMs = now
                    )
                    "WORK" -> {
                        val work = places.firstOrNull { it.category == PlaceCategory.WORK }
                        task.copy(
                            isWorkRelated = true,
                            triggerRule = TriggerRule(RuleNode.Leaf(TriggerCondition.LocationArrive(work?.id ?: "place_work", work?.name ?: "Work"))),
                            updatedAtEpochMs = now
                        )
                    }
                    "MARKET" -> {
                        val market = places.firstOrNull { it.category == PlaceCategory.SUPERMARKET }
                        task.copy(
                            triggerRule = TriggerRule(RuleNode.Leaf(TriggerCondition.LocationArrive(market?.id ?: "place_supermarket", market?.name ?: "Market"))),
                            updatedAtEpochMs = now
                        )
                    }
                    else -> task.copy(triggerRule = null, isWorkRelated = false, updatedAtEpochMs = now)
                }
            }
            repository.upsertTask(updated)
            snackbarMessage.value = "Moved '${task.title}' to $targetColumnKey"
        }
    }

    fun toggleVacationFocusMode() {
        viewModelScope.launch {
            val todayIso = java.time.LocalDate.now().toString()
            repository.updateSettings { current ->
                val enabling = !current.vacationFocusModeEnabled
                val updatedDates = if (enabling) current.vacationModeDatesIso + todayIso else current.vacationModeDatesIso
                current.copy(
                    vacationFocusModeEnabled = enabling,
                    vacationModeDatesIso = updatedDates
                )
            }
        }
    }

    fun createQuickTask(
        rawInput: String,
        chosenEmoji: String? = null,
        isEmojiUserLocked: Boolean = false
    ) {
        if (rawInput.isBlank()) return
        viewModelScope.launch {
            val state = uiState.value
            val parsed = QuickAddParser.parse(
                input = rawInput,
                knownPlaces = state.places,
                knownNfcTags = state.nfcTags
            )
            val resolvedEmoji = chosenEmoji
                ?: MultilingualEmojiSuggester.suggest(
                    input = parsed.title,
                    preferredLanguageTag = languageManager.currentLanguageTag.value
                ).primaryEmoji
            val task = Task(
                title = parsed.title,
                emoji = resolvedEmoji,
                isEmojiUserLocked = isEmojiUserLocked,
                priority = parsed.priority,
                estimatedMinutes = parsed.estimatedMinutes,
                energyLevel = parsed.energyLevel,
                isPrivate = parsed.isPrivate,
                isWorkRelated = parsed.isWorkRelated,
                triggerRule = parsed.triggerRule,
                actionLink = parsed.actionLink
            )
            repository.upsertTask(task)
            val kindLabel = if (task.isReminder) "Reminder" else "To-Do"
            snackbarMessage.value = if (parsed.recognizedTokens.isNotEmpty()) {
                "Added $resolvedEmoji '${task.title}' as $kindLabel"
            } else {
                "Added $resolvedEmoji '${task.title}' to To-Do Inbox"
            }
        }
    }

    fun promoteTodoToReminder(task: Task, triggerRule: TriggerRule?, dueAtEpochMs: Long? = null) {
        viewModelScope.launch {
            val updated = task.copy(
                triggerRule = triggerRule ?: task.triggerRule,
                dueAtEpochMs = dueAtEpochMs ?: task.dueAtEpochMs,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            repository.upsertTask(updated)
            snackbarMessage.value = "Promoted '${task.title}' to Smart Reminder"
        }
    }

    fun saveTask(task: Task) {
        viewModelScope.launch {
            repository.upsertTask(task.copy(updatedAtEpochMs = System.currentTimeMillis()))
            snackbarMessage.value = "Saved '${task.title}'"
        }
    }

    fun deleteTask(task: Task) {
        viewModelScope.launch {
            task.attachments.forEach { vaultEncryptionManager.secureDeleteVaultFile(it.vaultFileName) }
            repository.deleteTask(task.id)
            snackbarMessage.value = "Deleted '${task.title}'"
        }
    }

    fun completeTask(task: Task) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val updated = RecurrenceCalculator.completeTask(task, now)
            repository.upsertTask(updated)
            repository.recordCompletion(
                TaskCompletionRecord(
                    taskId = task.id,
                    taskTitle = task.title,
                    completedAtEpochMs = now,
                    contextSummary = uiState.value.currentPlaceLabel
                )
            )
            snackbarMessage.value = if (task.recurrence != null && task.recurrence?.mode != RecurrenceMode.NONE) {
                "Completed & scheduled next recurrence"
            } else {
                "Completed '${task.title}'"
            }
        }
    }

    fun toggleChecklistItem(task: Task, itemId: String) {
        viewModelScope.launch {
            val updatedChecklist = task.checklist.map { item ->
                if (item.id == itemId) item.copy(isCompleted = !item.isCompleted) else item
            }
            repository.upsertTask(task.copy(checklist = updatedChecklist, updatedAtEpochMs = System.currentTimeMillis()))
        }
    }

    fun snoozeTaskOneHour(task: Task) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            repository.upsertTask(
                task.copy(
                    status = TaskStatus.SNOOZED,
                    snoozedUntilEpochMs = now + 3_600_000L,
                    snoozeTargetPlaceId = null,
                    snoozeUntilCar = false,
                    updatedAtEpochMs = now
                )
            )
            snackbarMessage.value = "Snoozed '${task.title}' for 1 hour"
        }
    }

    fun rescheduleDecayedTask(task: Task) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            repository.upsertTask(
                task.copy(
                    dueAtEpochMs = now + 24 * 3_600_000L,
                    ignoredCount = 0,
                    updatedAtEpochMs = now
                )
            )
            snackbarMessage.value = "Rescheduled '${task.title}' for tomorrow"
        }
    }

    fun archiveTask(task: Task) {
        viewModelScope.launch {
            repository.upsertTask(
                task.copy(
                    status = TaskStatus.ARCHIVED,
                    ignoredCount = 0,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            )
            snackbarMessage.value = "Archived '${task.title}'"
        }
    }

    fun canAddVaultAttachment(): Boolean =
        billingManager.canAddVaultAttachment(uiState.value.totalVaultAttachments)

    suspend fun encryptUriAttachment(
        taskId: String,
        uri: Uri,
        displayName: String,
        mimeType: String,
        attachmentType: AttachmentType,
        expiresAtEpochMs: Long?
    ): VaultAttachment? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val ext = displayName.substringAfterLast('.', "bin")
                val encrypted = vaultEncryptionManager.encryptStreamToVault(stream, ext)
                VaultAttachment(
                    taskId = taskId,
                    fileName = displayName,
                    mimeType = mimeType,
                    attachmentType = attachmentType,
                    vaultFileName = encrypted.vaultFileName,
                    fileSizeBytes = encrypted.plainSizeBytes,
                    expiresAtEpochMs = expiresAtEpochMs
                )
            }
        }.getOrNull()
    }

    suspend fun ingestPrivateCameraCapture(
        taskId: String,
        tempFile: File,
        label: String,
        expiresAtEpochMs: Long?
    ): VaultAttachment? = withContext(Dispatchers.IO) {
        runCatching {
            val encrypted = vaultEncryptionManager.ingestAndWipeTempFile(tempFile, "jpg")
            VaultAttachment(
                taskId = taskId,
                fileName = label.ifBlank { "Vault_Scan_${System.currentTimeMillis()}.jpg" },
                mimeType = "image/jpeg",
                attachmentType = AttachmentType.PHOTO,
                vaultFileName = encrypted.vaultFileName,
                fileSizeBytes = encrypted.plainSizeBytes,
                expiresAtEpochMs = expiresAtEpochMs
            )
        }.getOrNull()
    }

    suspend fun createEncryptedVoiceOrNoteAttachment(
        taskId: String,
        title: String,
        textBody: String,
        attachmentType: AttachmentType,
        expiresAtEpochMs: Long?
    ): VaultAttachment = withContext(Dispatchers.IO) {
        val bytes = textBody.toByteArray(Charsets.UTF_8)
        val ext = if (attachmentType == AttachmentType.VOICE_MEMO) "memo" else "txt"
        val encrypted = vaultEncryptionManager.encryptBytesToVault(bytes, ext)
        VaultAttachment(
            taskId = taskId,
            fileName = title.ifBlank { "Encrypted_Vault_Note.$ext" },
            mimeType = "text/plain",
            attachmentType = attachmentType,
            vaultFileName = encrypted.vaultFileName,
            fileSizeBytes = encrypted.plainSizeBytes,
            expiresAtEpochMs = expiresAtEpochMs
        )
    }

    suspend fun decryptAttachmentToMemory(vaultFileName: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { vaultEncryptionManager.decryptToMemory(vaultFileName) }.getOrNull()
    }

    fun clearSnackbar() {
        snackbarMessage.value = null
    }

    private data class CoreSnapshot(
        val tasks: List<Task>,
        val places: List<SmartPlace>,
        val cars: List<CarBluetoothProfile>,
        val nfc: List<NfcTagAnchor>,
        val pin: ParkingPin?
    )
}
