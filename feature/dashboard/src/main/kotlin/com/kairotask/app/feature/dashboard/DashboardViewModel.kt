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
    val nextScheduledTaskWithin2Hours: Task? = null,
    val selectedFilter: DashboardFilterChip = DashboardFilterChip.ALL,
    val selectedKindFilter: TaskKindFilter = TaskKindFilter.ALL,
    val displayPrefs: TabDisplayPreferences = TabDisplayPreferences(layout = DisplayLayoutMode.LIST),
    val activeFocusSession: com.kairotask.app.core.database.FocusTimerSession? = null,
    val currentPlaceLabel: String = "✨ Anytime & Focus",
    val activePlaceWifiAnchored: Boolean = false,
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
        val zone = ZoneId.systemDefault()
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
            timezoneOffsetHours = zone.rules.getOffset(java.time.Instant.now()).totalSeconds / 3600.0,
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
        val firstActivePlace = activePlaces.firstOrNull()
        val wifiAnchored = firstActivePlace != null && (!firstActivePlace.wifiBssid.isNullOrBlank() || !firstActivePlace.wifiSsid.isNullOrBlank())
        val currentPlaceLabel = when {
            activeCar != null -> "🚗 In Car • Hands-Free Mode"
            firstActivePlace != null && wifiAnchored -> "📍 At ${firstActivePlace.name} • Wi-Fi Anchored"
            firstActivePlace != null -> "📍 At ${firstActivePlace.name}"
            else -> "✨ Anytime & Focus"
        }

        // Detect any time-scheduled task starting within the next 2 hours for the 2-column Bento row
        val twoHoursFromNow = now + 2 * 3_600_000L
        val nextScheduledWithin2h = activeTasks
            .filter { t ->
                val startMs = t.dueAtEpochMs ?: return@filter false
                startMs in (now - 15 * 60_000L)..twoHoursFromNow &&
                    (t.schedulingMode == TaskSchedulingMode.PLANNED || t.dueAtEpochMs != null)
            }
            .minByOrNull { it.dueAtEpochMs ?: Long.MAX_VALUE }

        val dayStart = ldt.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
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
            nextScheduledTaskWithin2Hours = nextScheduledWithin2h,
            selectedFilter = filter,
            selectedKindFilter = kindFilter,
            displayPrefs = settings.tab1DisplayPrefs,
            currentPlaceLabel = currentPlaceLabel,
            activePlaceWifiAnchored = wifiAnchored,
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
        isEmojiUserLocked: Boolean = false,
        schedulingMode: TaskSchedulingMode = TaskSchedulingMode.INBOX,
        scheduledStartMinute: Int? = null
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
            val zone = ZoneId.systemDefault()
            val today = java.time.LocalDate.now()
            val resolvedStartMin = if (schedulingMode == TaskSchedulingMode.PLANNED) {
                scheduledStartMinute ?: ((LocalDateTime.now().hour + 1).coerceAtMost(22) * 60)
            } else {
                null
            }
            val dueEpoch = when (schedulingMode) {
                TaskSchedulingMode.PLANNED -> {
                    val m = resolvedStartMin ?: 540
                    today.atTime((m / 60).coerceIn(0, 23), (m % 60).coerceIn(0, 59))
                        .atZone(zone).toInstant().toEpochMilli()
                }
                TaskSchedulingMode.ALL_DAY -> today.atStartOfDay(zone).toInstant().toEpochMilli()
                TaskSchedulingMode.INBOX -> null
            }
            val task = Task(
                title = parsed.title,
                emoji = resolvedEmoji,
                isEmojiUserLocked = isEmojiUserLocked,
                priority = parsed.priority,
                estimatedMinutes = parsed.estimatedMinutes,
                energyLevel = parsed.energyLevel,
                schedulingMode = schedulingMode,
                scheduledStartMinute = resolvedStartMin,
                dueAtEpochMs = dueEpoch,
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
                "Added $resolvedEmoji '${task.title}' (${schedulingMode.displayName})"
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

    fun snoozeTaskTonight(task: Task) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val nowLdt = LocalDateTime.now()
            val targetDate = if (nowLdt.hour >= 20) nowLdt.toLocalDate().plusDays(1) else nowLdt.toLocalDate()
            val tonightMs = targetDate.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
            repository.upsertTask(
                task.copy(
                    status = TaskStatus.SNOOZED,
                    snoozedUntilEpochMs = tonightMs,
                    snoozeTargetPlaceId = null,
                    snoozeUntilCar = false,
                    updatedAtEpochMs = now
                )
            )
            snackbarMessage.value = "Snoozed '${task.title}' until Tonight 20:00"
        }
    }

    fun snoozeTaskTomorrowMorning(task: Task) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val tomorrowMs = java.time.LocalDate.now().plusDays(1)
                .atTime(8, 30)
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
            repository.upsertTask(
                task.copy(
                    status = TaskStatus.SNOOZED,
                    snoozedUntilEpochMs = tomorrowMs,
                    snoozeTargetPlaceId = null,
                    snoozeUntilCar = false,
                    updatedAtEpochMs = now
                )
            )
            snackbarMessage.value = "Snoozed '${task.title}' until Tomorrow 08:30"
        }
    }

    fun snoozeTaskUntilCar(task: Task) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            repository.upsertTask(
                task.copy(
                    status = TaskStatus.SNOOZED,
                    snoozedUntilEpochMs = null,
                    snoozeTargetPlaceId = null,
                    snoozeUntilCar = true,
                    updatedAtEpochMs = now
                )
            )
            snackbarMessage.value = "Snoozed '${task.title}' until you enter your Car"
        }
    }

    fun snoozeTaskUntilHome(task: Task) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val homePlace = uiState.value.places.firstOrNull { it.category == PlaceCategory.HOME }
            repository.upsertTask(
                task.copy(
                    status = TaskStatus.SNOOZED,
                    snoozedUntilEpochMs = null,
                    snoozeTargetPlaceId = homePlace?.id ?: "place_home",
                    snoozeUntilCar = false,
                    updatedAtEpochMs = now
                )
            )
            snackbarMessage.value = "Snoozed '${task.title}' until you arrive Home"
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
