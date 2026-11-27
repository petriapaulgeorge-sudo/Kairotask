package com.kairotask.app.feature.dashboard

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.engine.DashboardFilterChip
import com.kairotask.app.core.engine.PrioritizedTask
import com.kairotask.app.core.engine.TaskKindFilter
import com.kairotask.app.core.model.*
import com.kairotask.app.core.security.PinSetupResult
import com.kairotask.app.core.security.PinVerificationResult
import com.kairotask.app.core.ui.R as UiR
import com.kairotask.app.core.ui.components.LinkifiedNotesText
import com.kairotask.app.core.ui.components.LiveEmojiSuggestionBar
import com.kairotask.app.core.ui.security.PinDialogMode
import com.kairotask.app.core.ui.security.PinEntryDialog
import com.kairotask.app.core.ui.theme.KairotaskColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    showQuickAddTrigger: Boolean,
    onQuickAddHandled: () -> Unit,
    onOpenProPaywall: () -> Unit,
    onOpenStats: () -> Unit = {},
    onOpenBirthdays: () -> Unit = {},
    onLaunchVoiceCapture: () -> Unit = {},
    onOpenWalkToCar: () -> Unit = {},
    onSensitiveScreenChanged: (Boolean) -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current

    var showQuickAddSheet by remember { mutableStateOf(false) }
    var showDisplaySettings by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<Task?>(null) }
    var snoozingTask by remember { mutableStateOf<Task?>(null) }
    var promotingTodoTask by remember { mutableStateOf<Task?>(null) }
    var pendingStepUpTask by remember { mutableStateOf<Task?>(null) }
    var pendingStepUpAttachment by remember { mutableStateOf<VaultAttachment?>(null) }
    var viewingAttachment by remember { mutableStateOf<Pair<VaultAttachment, ByteArray>?>(null) }
    var showStepUpPinDialog by remember { mutableStateOf(false) }
    var stepUpPinError by remember { mutableStateOf<String?>(null) }
    var showSetupPinForPrivateDialog by remember { mutableStateOf(false) }
    var setupPinError by remember { mutableStateOf<String?>(null) }
    var pendingPrivateEnableCallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Track when the user completes their final active task of the day for the Kairos celebration banner
    var sawActiveTasksBefore by remember { mutableStateOf(false) }
    var showAllClearCelebration by remember { mutableStateOf(false) }
    val totalActiveNow = state.todoCount + state.reminderCount
    LaunchedEffect(totalActiveNow, state.completedTodayCount) {
        if (totalActiveNow > 0) {
            sawActiveTasksBefore = true
            showAllClearCelebration = false
        } else if (sawActiveTasksBefore && state.completedTodayCount > 0) {
            showAllClearCelebration = true
        }
    }

    LaunchedEffect(showQuickAddTrigger) {
        if (showQuickAddTrigger) {
            showQuickAddSheet = true
            onQuickAddHandled()
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    // Activate FLAG_SECURE whenever viewing a private task or decrypted vault attachment
    DisposableEffect(editingTask?.isPrivate, viewingAttachment) {
        val sensitive = (editingTask?.isPrivate == true) || viewingAttachment != null
        onSensitiveScreenChanged(sensitive)
        onDispose { onSensitiveScreenChanged(false) }
    }

    fun requestStepUpAuth(reason: String, onAuthorized: () -> Unit) {
        if (!state.securityState.isAppLockEnabled) {
            onAuthorized()
            return
        }
        if (state.securityState.isBiometricEnabled &&
            activity != null &&
            viewModel.biometricAuthManager.isStrongBiometricAvailable()
        ) {
            viewModel.biometricAuthManager.authenticate(
                activity = activity,
                title = "Step-Up Verification",
                subtitle = reason,
                negativeButtonText = "Use PIN",
                onSuccess = onAuthorized,
                onError = {
                    stepUpPinError = null
                    showStepUpPinDialog = true
                }
            )
        } else {
            stepUpPinError = null
            showStepUpPinDialog = true
        }
    }

    fun openTaskWithPrivacyGuard(task: Task) {
        if (task.isPrivate && state.securityState.isAppLockEnabled) {
            pendingStepUpTask = task
            requestStepUpAuth("Verify identity to open private task '${task.title}'") {
                pendingStepUpTask = null
                editingTask = task
            }
        } else {
            editingTask = task
        }
    }

    fun handleActionLink(link: TaskActionLink) {
        when (link.type) {
            ActionLinkType.DIAL_CONTACT -> {
                val uri = Uri.parse("tel:${Uri.encode(link.targetValue)}")
                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, uri)) }
            }
            ActionLinkType.NAVIGATE_TO_PLACE -> {
                val uri = Uri.parse("geo:${link.targetValue}?q=${link.targetValue}(${Uri.encode(link.label)})")
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            }
            ActionLinkType.NONE -> Unit
        }
    }

    Scaffold(
        containerColor = surfaces.canvas,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.ScreenHorizontalMargin,
                end = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.ScreenHorizontalMargin,
                top = 12.dp,
                bottom = 104.dp
            ),
            verticalArrangement = Arrangement.spacedBy(com.kairotask.app.core.ui.theme.KairotaskDesignTokens.BentoGridGap)
        ) {
            // 1. Top Context Hero Bento Card (Live Pulse Dot + Daily Circular Progress Ring)
            item(key = "bento_context_hero") {
                BentoContextHeroCard(
                    currentPlaceLabel = state.currentPlaceLabel,
                    isInCar = state.isInCar,
                    wifiAnchored = state.activePlaceWifiAnchored,
                    activeCount = totalActiveNow,
                    completedToday = state.completedTodayCount,
                    vacationModeEnabled = state.settings.vacationFocusModeEnabled,
                    layoutLabel = state.displayPrefs.layout.displayName,
                    onToggleVacationMode = viewModel::toggleVacationFocusMode,
                    onOpenDisplaySettings = { showDisplaySettings = true },
                    onOpenStats = onOpenStats,
                    onOpenBirthdays = onOpenBirthdays,
                    onOpenNewTask = { editingTask = Task(title = "") }
                )
            }

            // 2. Dynamic 2-Column Contextual Quick-Glance Bento Row (Parking Pin OR Next Task <= 2h)
            if (state.activeParkingPin != null || state.nextScheduledTaskWithin2Hours != null) {
                item(key = "bento_quick_glance_row") {
                    ContextualQuickGlanceBentoRow(
                        parkingPin = state.activeParkingPin,
                        nextScheduledTask = state.nextScheduledTaskWithin2Hours,
                        selectedFilter = state.selectedFilter,
                        selectedKindFilter = state.selectedKindFilter,
                        onOpenWalkToCar = onOpenWalkToCar,
                        onOpenTask = ::openTaskWithPrivacyGuard,
                        onSelectFilter = viewModel::selectFilter,
                        onSelectKindFilter = viewModel::selectKindFilter
                    )
                }
            }

            // 3. Live Ticking Built-In Focus Timer Bento Banner (Tabular Numerals)
            val focusSession = state.activeFocusSession
            if (focusSession != null) {
                item(key = "active_focus_timer_banner") {
                    com.kairotask.app.core.ui.components.BentoCard(
                        containerColor = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(KairotaskColors.ElectricIndigo),
                        borderColor = KairotaskColors.ElectricIndigo.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = KairotaskColors.ElectricIndigo)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${focusSession.taskEmoji} ${focusSession.taskTitle}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Elapsed ${focusSession.elapsedFormatted} • Remaining ${focusSession.remainingFormatted}" +
                                        if (focusSession.isPaused) " (Paused)" else "",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = surfaces.mutedInk
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (focusSession.isPaused) viewModel.resumeFocusTimer() else viewModel.pauseFocusTimer()
                                }
                            ) {
                                Icon(
                                    if (focusSession.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = "Pause or Resume Focus Timer"
                                )
                            }
                            FilledTonalButton(
                                onClick = viewModel::stopFocusTimer,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Finish")
                            }
                        }
                    }
                }
            }

            // 4. Tasteful Kairos Particle Celebration Banner when final task of the day is cleared
            if (showAllClearCelebration) {
                item(key = "all_clear_celebration") {
                    com.kairotask.app.core.ui.components.AllClearCelebrationBanner(
                        completedCount = state.completedTodayCount
                    )
                }
            }

            // 5. Subtle Founder's 48h Pro Banner for non-Pro users
            if (!state.billingState.isProUnlocked && state.billingState.isFounderOfferEligible) {
                item(key = "founder_offer_bento") {
                    val hrs = (state.billingState.founderOfferRemainingMs / 3_600_000L).coerceAtLeast(1L)
                    com.kairotask.app.core.ui.components.BentoCard(
                        onClick = onOpenProPaywall,
                        containerColor = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(KairotaskColors.KairosAmber),
                        borderColor = KairotaskColors.KairosAmber.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = KairotaskColors.KairosAmber)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Founder's 48h Offer • ${state.billingState.founderPrice} Lifetime",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${hrs}h left — Unlimited Places, Car BT, Compound Rules & Vault",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                    color = surfaces.mutedInk
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }

            // 6. Clean Separation Pill Bar: All | To-Do | Reminders + Energy/Time Filter Chips
            item(key = "filter_pills_bar") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        TaskKindFilter.entries.forEachIndexed { idx, kind ->
                            val label = when (kind) {
                                TaskKindFilter.ALL -> "All ($totalActiveNow)"
                                TaskKindFilter.TODO_ONLY -> "To-Do (${state.todoCount})"
                                TaskKindFilter.REMINDERS_ONLY -> "Reminders (${state.reminderCount})"
                            }
                            SegmentedButton(
                                selected = state.selectedKindFilter == kind,
                                onClick = { viewModel.selectKindFilter(kind) },
                                shape = SegmentedButtonDefaults.itemShape(idx, TaskKindFilter.entries.size)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DashboardFilterChip.entries.forEach { chip ->
                            FilterChip(
                                selected = state.selectedFilter == chip,
                                onClick = { viewModel.selectFilter(chip) },
                                shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                                label = { Text(chip.label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }
            }

            // 7. 3-Way Layout Switcher: Board (Kanban) / Calendar Preview / Tactile Bento List
            when (state.displayPrefs.layout) {
                DisplayLayoutMode.BOARD -> {
                    item(key = "dashboard_kanban_board") {
                        val scoreMap = remember(state.prioritizedTasks) {
                            state.prioritizedTasks.associate { it.task.id to it.score }
                        }
                        val sourceTasks = if (state.displayPrefs.grouping == TaskGroupingMode.STATUS) {
                            state.allTasks
                        } else {
                            state.prioritizedTasks.map { it.task }
                        }
                        val columns = remember(sourceTasks, state.places, state.displayPrefs, scoreMap) {
                            com.kairotask.app.core.ui.components.buildKanbanColumns(
                                tasks = sourceTasks,
                                places = state.places,
                                grouping = state.displayPrefs.grouping,
                                sortBy = state.displayPrefs.sortBy,
                                scoreLookup = scoreMap
                            )
                        }
                        com.kairotask.app.core.ui.components.KanbanBoardView(
                            columns = columns,
                            onTaskClick = ::openTaskWithPrivacyGuard,
                            onToggleComplete = { t ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.completeTask(t)
                            },
                            onMoveTaskToColumn = { task, targetKey ->
                                viewModel.moveTaskToKanbanColumn(task, targetKey, state.displayPrefs.grouping)
                            }
                        )
                    }
                }

                DisplayLayoutMode.CALENDAR -> {
                    val plannedToday = state.prioritizedTasks
                        .filter { it.task.schedulingMode == TaskSchedulingMode.PLANNED || it.task.dueAtEpochMs != null }
                        .sortedBy { it.task.scheduledStartMinute ?: Int.MAX_VALUE }
                    item(key = "dashboard_calendar_preview_hdr") {
                        com.kairotask.app.core.ui.components.BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = KairotaskColors.ElectricIndigo)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Scheduled Agenda View", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${plannedToday.size} timed / scheduled tasks • Switch to Calendar tab for full Month & Free-Time Gaps",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                        color = surfaces.mutedInk
                                    )
                                }
                            }
                        }
                    }
                    items(plannedToday, key = { "cal_prev_${it.task.id}" }) { item ->
                        TactileSwipeableTaskCard(
                            prioritized = item,
                            onComplete = { viewModel.completeTask(item.task) },
                            onOpenContextSnooze = { snoozingTask = item.task },
                            onOpenDetail = { openTaskWithPrivacyGuard(item.task) },
                            onMakeReminderClick = { promotingTodoTask = item.task },
                            onActionLinkClick = ::handleActionLink,
                            onDecayReschedule = { viewModel.rescheduleDecayedTask(item.task) },
                            onDecayChangeContext = { openTaskWithPrivacyGuard(item.task) },
                            onDecayArchive = { viewModel.archiveTask(item.task) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }

                DisplayLayoutMode.LIST -> {
                    if (state.prioritizedTasks.isEmpty() && !showAllClearCelebration) {
                        item(key = "empty_filter_bento") {
                            com.kairotask.app.core.ui.components.BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.CheckCircleOutline,
                                        contentDescription = null,
                                        tint = KairotaskColors.EmeraldMint,
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Text("All clear for this filter", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Tap + New Task to capture a calm To-Do or attach @Home / @Car for context automation.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = surfaces.mutedInk
                                    )
                                }
                            }
                        }
                    }

                    items(state.prioritizedTasks, key = { it.task.id }) { item ->
                        TactileSwipeableTaskCard(
                            prioritized = item,
                            onComplete = { viewModel.completeTask(item.task) },
                            onOpenContextSnooze = { snoozingTask = item.task },
                            onOpenDetail = { openTaskWithPrivacyGuard(item.task) },
                            onMakeReminderClick = { promotingTodoTask = item.task },
                            onActionLinkClick = ::handleActionLink,
                            onDecayReschedule = { viewModel.rescheduleDecayedTask(item.task) },
                            onDecayChangeContext = { openTaskWithPrivacyGuard(item.task) },
                            onDecayArchive = { viewModel.archiveTask(item.task) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }

    // Quick Context Snooze Bottom Sheet (triggered via End -> Start swipe)
    snoozingTask?.let { target ->
        QuickContextSnoozeSheet(
            task = target,
            onSnooze1Hour = {
                viewModel.snoozeTaskOneHour(target)
                snoozingTask = null
            },
            onSnoozeTonight = {
                viewModel.snoozeTaskTonight(target)
                snoozingTask = null
            },
            onSnoozeTomorrowMorning = {
                viewModel.snoozeTaskTomorrowMorning(target)
                snoozingTask = null
            },
            onSnoozeUntilCar = {
                viewModel.snoozeTaskUntilCar(target)
                snoozingTask = null
            },
            onSnoozeUntilHome = {
                viewModel.snoozeTaskUntilHome(target)
                snoozingTask = null
            },
            onDismiss = { snoozingTask = null }
        )
    }

    if (showDisplaySettings) {
        com.kairotask.app.core.ui.components.DisplaySettingsBottomSheet(
            title = "Here & Now Display",
            prefs = state.displayPrefs,
            onUpdatePrefs = viewModel::updateDisplayPrefs,
            onDismiss = { showDisplaySettings = false }
        )
    }

    // 1-Tap "Make Reminder / Add Trigger" Quick Dialog for To-Do items
    promotingTodoTask?.let { todo ->
        QuickPromoteReminderDialog(
            task = todo,
            places = state.places,
            carProfiles = state.carProfiles,
            onPromote = { rule, dueMs ->
                viewModel.promoteTodoToReminder(todo, rule, dueMs)
                promotingTodoTask = null
            },
            onOpenFullEditor = {
                promotingTodoTask = null
                editingTask = todo
            },
            onDismiss = { promotingTodoTask = null }
        )
    }

    // Streamlined Quick-Capture Sheet (Title + Live 5-Emoji Bar + 3 Mode Pills + 1-Tap Context Chips)
    if (showQuickAddSheet) {
        QuickCaptureBottomSheet(
            knownPlaces = state.places,
            knownNfcTags = state.nfcTags,
            onDismiss = { showQuickAddSheet = false },
            onOpenFullEditor = { draftTitle, draftEmoji, draftLocked, draftMode ->
                showQuickAddSheet = false
                editingTask = Task(
                    title = draftTitle.trim(),
                    emoji = draftEmoji,
                    isEmojiUserLocked = draftLocked,
                    schedulingMode = draftMode
                )
            },
            onSubmit = { raw, emoji, locked, mode ->
                viewModel.createQuickTask(raw, emoji, locked, mode)
                showQuickAddSheet = false
            }
        )
    }

    // Rich Task Editor & Detail Sheet (3-mode switcher, Color Picker, Copy Task, Focus Timer)
    editingTask?.let { taskToEdit ->
        TaskEditorBottomSheet(
            initialTask = taskToEdit,
            places = state.places,
            carProfiles = state.carProfiles,
            nfcTags = state.nfcTags,
            isAppLockEnabled = state.securityState.isAppLockEnabled,
            isProUnlocked = state.billingState.isProUnlocked,
            canAddVaultAttachment = viewModel.canAddVaultAttachment(),
            vaultEncryptionManager = viewModel.vaultEncryptionManager,
            appLockLifecycleObserver = viewModel.appLockLifecycleObserver,
            activeFocusSession = state.activeFocusSession,
            onRequestEnablePinFirst = { onPinReady ->
                pendingPrivateEnableCallback = onPinReady
                setupPinError = null
                showSetupPinForPrivateDialog = true
            },
            onOpenProPaywall = onOpenProPaywall,
            onEncryptUriAttachment = viewModel::encryptUriAttachment,
            onIngestCameraAttachment = viewModel::ingestPrivateCameraCapture,
            onCreateNoteAttachment = viewModel::createEncryptedVoiceOrNoteAttachment,
            onViewAttachment = { attachment ->
                pendingStepUpAttachment = attachment
                requestStepUpAuth("Decrypt '${attachment.fileName}' strictly in RAM") {
                    pendingStepUpAttachment = null
                    scope.launch {
                        val bytes = viewModel.decryptAttachmentToMemory(attachment.vaultFileName)
                        if (bytes != null) {
                            viewingAttachment = attachment to bytes
                        }
                    }
                }
            },
            onDuplicate = { toCopy ->
                viewModel.duplicateTask(toCopy)
                editingTask = null
            },
            onStartFocusTimer = { viewModel.startFocusTimer(it) },
            onPauseFocusTimer = viewModel::pauseFocusTimer,
            onResumeFocusTimer = viewModel::resumeFocusTimer,
            onStopFocusTimer = viewModel::stopFocusTimer,
            onSave = { updated ->
                viewModel.saveTask(updated)
                editingTask = null
            },
            onDelete = { toDelete ->
                viewModel.deleteTask(toDelete)
                editingTask = null
            },
            onDismiss = { editingTask = null }
        )
    }

    // Step-Up PIN Verification Dialog
    if (showStepUpPinDialog) {
        PinEntryDialog(
            mode = PinDialogMode.STEP_UP_VERIFY,
            stepUpReason = "Confirm your PIN to access this private task or encrypted vault file.",
            errorMessage = stepUpPinError,
            onDismiss = {
                showStepUpPinDialog = false
                pendingStepUpTask = null
                pendingStepUpAttachment = null
            },
            onConfirmPin = { pin ->
                when (val res = viewModel.pinSecurityManager.verifyPin(pin, unlockAppOnSuccess = true)) {
                    is PinVerificationResult.Success -> {
                        showStepUpPinDialog = false
                        stepUpPinError = null
                        pendingStepUpTask?.let {
                            editingTask = it
                            pendingStepUpTask = null
                        }
                        pendingStepUpAttachment?.let { att ->
                            pendingStepUpAttachment = null
                            scope.launch {
                                val bytes = viewModel.decryptAttachmentToMemory(att.vaultFileName)
                                if (bytes != null) viewingAttachment = att to bytes
                            }
                        }
                    }
                    is PinVerificationResult.Invalid -> {
                        stepUpPinError = "Incorrect PIN (${res.remainingAttemptsBeforeLockout} left)."
                    }
                    is PinVerificationResult.LockedOut -> {
                        stepUpPinError = "Locked out for ${(res.lockoutRemainingMs / 1000L).coerceAtLeast(1L)}s."
                    }
                }
            }
        )
    }

    if (showSetupPinForPrivateDialog) {
        PinEntryDialog(
            mode = PinDialogMode.SET_PRIMARY_PIN,
            errorMessage = setupPinError,
            onDismiss = {
                showSetupPinForPrivateDialog = false
                pendingPrivateEnableCallback = null
            },
            onConfirmPin = { pin ->
                val bio = viewModel.biometricAuthManager.isStrongBiometricAvailable()
                when (val res = viewModel.pinSecurityManager.setPrimaryPin(pin, bio)) {
                    is PinSetupResult.Success -> {
                        showSetupPinForPrivateDialog = false
                        setupPinError = null
                        pendingPrivateEnableCallback?.invoke()
                        pendingPrivateEnableCallback = null
                    }
                    is PinSetupResult.Error -> {
                        setupPinError = res.message
                    }
                }
            }
        )
    }

    // In-Memory Decrypted Vault Attachment Viewer (FLAG_SECURE active)
    viewingAttachment?.let { (attachment, bytes) ->
        AlertDialog(
            onDismissRequest = { viewingAttachment = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = KairotaskColors.EmeraldMint)
                    Text(attachment.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Decrypted strictly in-memory via CipherInputStream • Screenshots blocked",
                        style = MaterialTheme.typography.labelSmall,
                        color = KairotaskColors.EmeraldMint
                    )
                    if (attachment.mimeType.startsWith("image/")) {
                        val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = attachment.fileName,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp)
                            )
                        } else {
                            Text("Encrypted image (${bytes.size} bytes)")
                        }
                    } else if (attachment.mimeType.startsWith("audio/") || attachment.fileName.endsWith(".m4a", ignoreCase = true)) {
                        InMemoryAudioPlayerRow(bytes = bytes)
                    } else if (attachment.mimeType.startsWith("text/")) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = String(bytes, Charsets.UTF_8),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        Text("Decrypted ${attachment.attachmentType.name} (${bytes.size} bytes in RAM).")
                    }
                    attachment.expiresAtEpochMs?.let { exp ->
                        val fmt = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(exp))
                        Text(
                            text = "Expiration reminder: $fmt",
                            style = MaterialTheme.typography.labelMedium,
                            color = KairotaskColors.KairosAmber
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewingAttachment = null }) { Text("Close & Wipe RAM") }
            }
        )
    }
}

@Composable
private fun InMemoryAudioPlayerRow(bytes: ByteArray) {
    var isPlaying by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    val playerHolder = remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(bytes) {
        onDispose {
            runCatching {
                playerHolder.value?.stop()
                playerHolder.value?.release()
            }
            playerHolder.value = null
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalIconButton(
                    onClick = {
                        if (isPlaying) {
                            runCatching { playerHolder.value?.pause() }
                            isPlaying = false
                        } else {
                            runCatching {
                                val player = playerHolder.value ?: MediaPlayer().apply {
                                    setDataSource(object : MediaDataSource() {
                                        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                                            if (position >= bytes.size) return -1
                                            val remaining = (bytes.size - position.toInt()).coerceAtMost(size)
                                            System.arraycopy(bytes, position.toInt(), buffer, offset, remaining)
                                            return remaining
                                        }
                                        override fun getSize(): Long = bytes.size.toLong()
                                        override fun close() = Unit
                                    })
                                    prepare()
                                    setOnCompletionListener { isPlaying = false }
                                    playerHolder.value = this
                                }
                                player.start()
                                isPlaying = true
                                playbackError = null
                            }.onFailure { err ->
                                playbackError = "In-memory playback unavailable: ${err.message}"
                            }
                        }
                    }
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play"
                    )
                }
                Column {
                    Text("Encrypted Voice Audio (.m4a)", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "${(bytes.size / 1024).coerceAtLeast(1)} KB • Plays directly from RAM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (playbackError != null) {
                Text(playbackError!!, style = MaterialTheme.typography.labelSmall, color = KairotaskColors.DangerRed)
            }
        }
    }
}

@Composable
private fun ContextHeroCard(
    currentPlaceLabel: String,
    isInCar: Boolean,
    activeCount: Int,
    completedToday: Int,
    vacationModeEnabled: Boolean,
    layoutLabel: String = "List",
    onToggleVacationMode: () -> Unit,
    onOpenDisplaySettings: () -> Unit = {},
    onOpenStats: () -> Unit,
    onOpenBirthdays: () -> Unit,
    onLaunchVoiceCapture: () -> Unit,
    onOpenNewTask: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(UiR.string.tab_here_now), style = MaterialTheme.typography.headlineMedium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            if (isInCar) Icons.Rounded.DirectionsCar else Icons.Rounded.MyLocation,
                            contentDescription = null,
                            tint = KairotaskColors.KairosAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = currentPlaceLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    IconButton(onClick = onOpenDisplaySettings) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ViewQuilt,
                            contentDescription = stringResource(UiR.string.cd_display_layout),
                            tint = KairotaskColors.ElectricIndigo
                        )
                    }
                    IconButton(onClick = onLaunchVoiceCapture) {
                        Icon(
                            Icons.Rounded.Mic,
                            contentDescription = stringResource(UiR.string.cd_instant_voice),
                            tint = KairotaskColors.KairosAmber
                        )
                    }
                    IconButton(onClick = onOpenBirthdays) {
                        Icon(
                            Icons.Rounded.Cake,
                            contentDescription = stringResource(UiR.string.cd_smart_birthdays),
                            tint = KairotaskColors.EmeraldMint
                        )
                    }
                    IconButton(onClick = onOpenStats) {
                        Icon(
                            Icons.Rounded.EmojiEvents,
                            contentDescription = stringResource(UiR.string.cd_productivity_stats),
                            tint = KairotaskColors.KairosAmber
                        )
                    }
                    FilledTonalIconButton(onClick = onOpenNewTask) {
                        Icon(Icons.Rounded.EditNote, contentDescription = "Full Task Editor")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                ) {
                    Text(
                        text = "$activeCount Active • $completedToday Done",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                AssistChip(
                    onClick = onOpenDisplaySettings,
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Rounded.ViewQuilt, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = { Text(layoutLabel) }
                )

                FilterChip(
                    selected = vacationModeEnabled,
                    onClick = onToggleVacationMode,
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.BeachAccess,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(if (vacationModeEnabled) "Vacation ON" else "Vacation")
                    }
                )
            }
        }
    }
}

@Composable
private fun PrioritizedTaskCard(
    prioritized: PrioritizedTask,
    onComplete: () -> Unit,
    onOpenDetail: () -> Unit,
    onToggleChecklist: (String) -> Unit,
    onMakeReminderClick: () -> Unit,
    onActionLinkClick: (TaskActionLink) -> Unit,
    onSnooze1h: () -> Unit,
    onDecayReschedule: () -> Unit,
    onDecayChangeContext: () -> Unit,
    onDecayArchive: () -> Unit
) {
    val task = prioritized.task
    val taskAccentColor = com.kairotask.app.core.ui.components.parseTaskColorHex(task.colorHex)
    val priorityColor = when (task.priority) {
        TaskPriority.URGENT -> KairotaskColors.DangerRed
        TaskPriority.HIGH -> KairotaskColors.KairosAmber
        TaskPriority.MEDIUM -> taskAccentColor
        TaskPriority.LOW -> KairotaskColors.EmeraldMint
    }

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Surface(
                color = taskAccentColor,
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
            ) {}
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onComplete,
                    shape = CircleShape,
                    color = priorityColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.5.dp, priorityColor),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Complete Task",
                            tint = priorityColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Prominent leading Emoji badge tinted with task colorHex (or Lock for private vault tasks)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = taskAccentColor.copy(alpha = 0.16f),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (task.isPrivate) "🔒" else task.emoji,
                            fontSize = 18.sp
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (task.isPrivate) "Private Task • Tap to Verify" else task.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }

                    // Clear To-Do vs Smart Reminder distinction badge + context badges
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (task.isTodo) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = "To-Do • Calm Inbox",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        } else {
                            val glyph = task.primaryTriggerGlyph ?: "⏰"
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = KairotaskColors.ElectricIndigo.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, KairotaskColors.ElectricIndigo.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "$glyph Reminder",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        prioritized.contextBadges.forEach { badge ->
                            SuggestionChip(
                                onClick = onOpenDetail,
                                label = { Text(badge, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        AssistChip(
                            onClick = onOpenDetail,
                            label = { Text("~${task.estimatedMinutes}m • ${task.energyLevel.displayName}", style = MaterialTheme.typography.labelSmall) }
                        )
                        if (task.attachments.isNotEmpty()) {
                            AssistChip(
                                onClick = onOpenDetail,
                                leadingIcon = { Icon(Icons.Rounded.AttachFile, null, modifier = Modifier.size(14.dp)) },
                                label = { Text("${task.attachments.size} Vault", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    if (!task.isPrivate && task.triggerRule != null) {
                        Text(
                            text = "Trigger: ${task.triggerRule!!.describeHumanReadable()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                IconButton(onClick = onSnooze1h, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Snooze, contentDescription = "Snooze 1h", modifier = Modifier.size(18.dp))
                }
            }

            // Interactive Rich Notes preview (linkified URLs, phones, street addresses)
            if (!task.isPrivate && task.notes.isNotBlank()) {
                LinkifiedNotesText(
                    notes = task.notes,
                    maxLines = 2
                )
            }

            // Subtasks Visual Progress Bar + inline checklist preview (hidden if private)
            if (!task.isPrivate && task.checklist.isNotEmpty()) {
                val doneCount = task.checklist.count { it.isCompleted }
                val totalCount = task.checklist.size
                val progress = doneCount.toFloat() / totalCount.toFloat()

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Subtasks • $doneCount/$totalCount completed",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (doneCount == totalCount) KairotaskColors.EmeraldMint else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                        if (task.autoResetChecklistOnRecur && task.recurrence != null) {
                            Text(
                                text = "Auto-resets",
                                style = MaterialTheme.typography.labelSmall,
                                color = KairotaskColors.SoftIndigo
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        color = if (doneCount == totalCount) KairotaskColors.EmeraldMint else KairotaskColors.ElectricIndigo,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    task.checklist.take(3).forEach { ci ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleChecklist(ci.id) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                if (ci.isCompleted) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (ci.isCompleted) KairotaskColors.EmeraldMint else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = ci.text,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDecoration = if (ci.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                ),
                                color = if (ci.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (totalCount > 3) {
                        Text(
                            text = "+${totalCount - 3} more subtasks",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Bottom quick action bar: 1-tap "Make Reminder" on To-Dos OR 1-tap Action Link
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (task.isTodo) {
                    FilledTonalButton(
                        onClick = onMakeReminderClick,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Rounded.AddAlert, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Trigger / Make Reminder", style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (!task.isPrivate && task.actionLink != null && task.actionLink!!.type != ActionLinkType.NONE) {
                    val link = task.actionLink!!
                    FilledTonalButton(
                        onClick = { onActionLinkClick(link) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            if (link.type == ActionLinkType.DIAL_CONTACT) Icons.Rounded.Call else Icons.Rounded.Navigation,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(link.label.ifBlank { link.targetValue }, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Smart Task Decay Prompt (ignoredCount >= 3)
            if (task.needsDecayPrompt) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = KairotaskColors.KairosAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, KairotaskColors.KairosAmber.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Smart Decay: Dismissed ${task.ignoredCount}× — want to adjust?",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onDecayReschedule) { Text("Tomorrow") }
                            TextButton(onClick = onDecayChangeContext) { Text("Edit Trigger") }
                            TextButton(onClick = onDecayArchive) { Text("Archive") }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun QuickPromoteReminderDialog(
    task: Task,
    places: List<SmartPlace>,
    carProfiles: List<CarBluetoothProfile>,
    onPromote: (TriggerRule?, Long?) -> Unit,
    onOpenFullEditor: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Promote to Smart Reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Attach a Smart Place, Vehicle, or Time trigger to '${task.emoji} ${task.title}':",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    places.forEach { p ->
                        AssistChip(
                            onClick = {
                                onPromote(
                                    TriggerRule(
                                        RuleNode.Leaf(
                                            TriggerCondition.LocationArrive(
                                                placeId = p.id,
                                                placeNameHint = p.name
                                            )
                                        )
                                    ),
                                    null
                                )
                            },
                            label = { Text("📍 @${p.name}") }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (carProfiles.isNotEmpty()) {
                        AssistChip(
                            onClick = {
                                onPromote(
                                    TriggerRule(RuleNode.Leaf(TriggerCondition.CarEnter(carProfiles.first().id))),
                                    null
                                )
                            },
                            label = { Text("🚗 Enter Car") }
                        )
                    }
                    AssistChip(
                        onClick = {
                            onPromote(null, System.currentTimeMillis() + 3 * 3_600_000L)
                        },
                        label = { Text("⏰ In 3 Hours") }
                    )
                    AssistChip(
                        onClick = {
                            onPromote(
                                TriggerRule(RuleNode.Leaf(TriggerCondition.SolarEvent(SolarEventType.SUNSET))),
                                null
                            )
                        },
                        label = { Text("🌅 At Sunset") }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenFullEditor) { Text("Custom Trigger...") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickCaptureBottomSheet(
    knownPlaces: List<SmartPlace>,
    knownNfcTags: List<NfcTagAnchor>,
    onDismiss: () -> Unit,
    onOpenFullEditor: (title: String, emoji: String, isUserLocked: Boolean, mode: TaskSchedulingMode) -> Unit,
    onSubmit: (rawText: String, emoji: String, isUserLocked: Boolean, mode: TaskSchedulingMode) -> Unit
) {
    val surfaces = com.kairotask.app.core.ui.theme.LocalKairotaskSurfaces.current
    var text by remember { mutableStateOf("") }
    var selectedEmoji by remember { mutableStateOf(Task.DEFAULT_EMOJI) }
    var isEmojiLocked by remember { mutableStateOf(false) }
    var selectedMode by remember { mutableStateOf(TaskSchedulingMode.INBOX) }

    val activeLocaleTag = LocalConfiguration.current.locales[0]?.toLanguageTag()
    val preview = remember(text, knownPlaces, knownNfcTags) {
        QuickAddParser.parse(text, knownPlaces, knownNfcTags)
    }
    val emojiResult = remember(preview.title, activeLocaleTag) {
        MultilingualEmojiSuggester.suggest(preview.title, preferredLanguageTag = activeLocaleTag)
    }

    // Live auto-update leading emoji as user types unless manually locked
    LaunchedEffect(emojiResult.primaryEmoji, isEmojiLocked) {
        if (!isEmojiLocked) {
            selectedEmoji = emojiResult.primaryEmoji
        }
    }

    fun toggleContextToken(token: String) {
        val trimmed = text.trim()
        text = if (trimmed.contains(token, ignoreCase = true)) {
            trimmed.replace(Regex("(?i)\\s*${Regex.escape(token)}"), "").trim()
        } else if (trimmed.isEmpty()) {
            "$token "
        } else {
            "$trimmed $token"
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.BottomSheetShape,
        containerColor = surfaces.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("New Task", style = MaterialTheme.typography.titleLarge)
                TextButton(
                    onClick = { onOpenFullEditor(preview.title.ifBlank { text }, selectedEmoji, isEmojiLocked, selectedMode) }
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("More Options", style = MaterialTheme.typography.labelLarge)
                }
            }

            // 1. Clean Title Field with leading Emoji badge
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                leadingIcon = { Text(selectedEmoji, fontSize = 20.sp) },
                placeholder = { Text("Buy milk @Market  or  Call Dad @Car") },
                shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                singleLine = false,
                minLines = 1,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            // 2. Live 5-Emoji Multilingual Suggestion Strip
            LiveEmojiSuggestionBar(
                selectedEmoji = selectedEmoji,
                isUserLocked = isEmojiLocked,
                suggestions = emojiResult.candidates,
                onSelectAndLockEmoji = { picked ->
                    selectedEmoji = picked
                    isEmojiLocked = true
                },
                onUnlockAutoSuggest = {
                    isEmojiLocked = false
                    selectedEmoji = emojiResult.primaryEmoji
                }
            )

            // 3. 3 Mode Pills: Inbox / All-day / Planned
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    TaskSchedulingMode.INBOX,
                    TaskSchedulingMode.ALL_DAY,
                    TaskSchedulingMode.PLANNED
                )
                modes.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = selectedMode == mode,
                        onClick = { selectedMode = mode },
                        shape = SegmentedButtonDefaults.itemShape(idx, modes.size)
                    ) {
                        Text(mode.displayName, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // 4. 1-Tap Context Chips (@Home, @Car, @Market, @Call)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val quickContexts = listOf(
                    "@Home" to "🏠 @Home",
                    "@Car" to "🚗 @Car",
                    "@Market" to "🛒 @Market",
                    "@Call:Dad" to "📞 @Call"
                )
                quickContexts.forEach { (token, label) ->
                    val active = text.contains(token, ignoreCase = true)
                    FilterChip(
                        selected = active,
                        onClick = { toggleContextToken(token) },
                        shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            if (text.isNotBlank() && preview.triggerRule != null) {
                Surface(
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                    color = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(KairotaskColors.ElectricIndigo)
                ) {
                    Text(
                        text = "⚡ ${preview.triggerRule!!.describeHumanReadable()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = KairotaskColors.ElectricIndigo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Primary Thumb-Zone Save CTA
            Button(
                enabled = text.isNotBlank(),
                onClick = { onSubmit(text, selectedEmoji, isEmojiLocked, selectedMode) },
                shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = if (preview.triggerRule != null || selectedMode == TaskSchedulingMode.PLANNED) {
                        "Save $selectedEmoji Reminder"
                    } else {
                        "Add $selectedEmoji to ${selectedMode.displayName}"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
